// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.core.FidoEngine
import org.vibeos.vibepass.core.FidoError
import org.vibeos.vibepass.core.KeyConnection
import org.vibeos.vibepass.core.Prompts
import org.vibeos.vibepass.ctap.AssertionResult
import org.vibeos.vibepass.nfc.NfcFramer
import org.vibeos.vibepass.nfc.TagGoneException
import org.vibeos.vibepass.nfc.guardTag
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.webauthn.AuthData
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

class EngineTest {

    private val rpId = "example.com"

    class ScriptedPrompts(vararg pins: String?, private val choice: Int? = 0, private val onPin: () -> Unit = {}) : Prompts {
        private val pins = ArrayDeque(pins.toList())
        val pinCalls = mutableListOf<String>()
        var accountsOffered = 0

        override suspend fun pin(retries: Int?, wrong: Boolean, tooShort: Boolean, minLength: Int): String? {
            pinCalls += "retries=$retries wrong=$wrong tooShort=$tooShort"
            if (pins.isEmpty()) fail("unexpected PIN prompt #${pinCalls.size}")
            onPin()
            return pins.removeFirst()
        }

        override suspend fun chooseAccount(accounts: List<AssertionResult>): Int? {
            accountsOffered = accounts.size
            return choice
        }
    }

    private fun connect(key: FakeKey): KeyConnection {
        val framer = NfcFramer(guardTag(key), extendedSupported = key.extendedApdus, maxTransceive = if (key.extendedApdus) 65546 else 261, sleeper = {})
        return KeyConnection(framer, framer.select())
    }

    private fun createJson(
        userId: String = "user-1", name: String = "alice",
        residentKey: String? = null, uv: String? = null, exclude: List<ByteArray> = emptyList(), attestation: String? = null,
    ): CreateOptions {
        val sel = JSONObject()
        residentKey?.let { sel.put("residentKey", it) }
        uv?.let { sel.put("userVerification", it) }
        val j = JSONObject()
            .put("rp", JSONObject().put("id", rpId).put("name", "Example"))
            .put("user", JSONObject().put("id", B64.enc(userId.toByteArray())).put("name", name).put("displayName", name.uppercase()))
            .put("challenge", B64.enc(ByteArray(32) { 7 }))
            .put("pubKeyCredParams", JSONArray().put(JSONObject().put("type", "public-key").put("alg", -7)))
            .put("authenticatorSelection", sel)
            .put("excludeCredentials", JSONArray().apply { exclude.forEach { put(JSONObject().put("type", "public-key").put("id", B64.enc(it))) } })
        attestation?.let { j.put("attestation", it) }
        return CreateOptions(j)
    }

    private fun getJson(allow: List<ByteArray> = emptyList(), uv: String? = null, appId: String? = null): GetOptions {
        val j = JSONObject().put("rpId", rpId).put("challenge", B64.enc(ByteArray(32) { 9 }))
            .put("allowCredentials", JSONArray().apply { allow.forEach { put(JSONObject().put("type", "public-key").put("id", B64.enc(it))) } })
        uv?.let { j.put("userVerification", it) }
        appId?.let { j.put("extensions", JSONObject().put("appid", it)) }
        return GetOptions(j)
    }

    private val cdCreate = ClientData.fromBrowser(sha256("create".toByteArray()))
    private val cdGet = ClientData.fromBrowser(sha256("get".toByteArray()))

    /** Checks the fields Chromium requires (value_conversions.cc L611–797) and returns (credentialId, public key). */
    private fun checkRegistration(json: String): Pair<ByteArray, PublicKey> {
        val o = JSONObject(json)
        assertEquals("public-key", o.getString("type"))
        assertEquals(o.getString("id"), o.getString("rawId"))
        assertFalse(o.getString("id").contains('='))
        assertEquals("cross-platform", o.getString("authenticatorAttachment"))
        assertTrue(o.has("clientExtensionResults"))
        val r = o.getJSONObject("response")
        val att = Cbor.decode(B64.dec(r.getString("attestationObject"))) as Map<*, *>
        val authData = att["authData"] as ByteArray
        assertArrayEquals(authData, B64.dec(r.getString("authenticatorData")))
        val ad = AuthData(authData)
        assertArrayEquals(sha256(rpId.toByteArray()), ad.rpIdHash)
        assertEquals(-7L, r.getLong("publicKeyAlgorithm"))
        assertTrue(r.getJSONArray("transports").toString().contains("nfc"))
        assertFalse(r.has("clientDataJSON"))
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(B64.dec(r.getString("publicKey"))))
        assertArrayEquals(ad.credentialId, B64.dec(o.getString("id")))
        return ad.credentialId!! to pub
    }

    private fun checkAssertion(json: String, pub: PublicKey, cd: ClientData): JSONObject {
        val o = JSONObject(json)
        val r = o.getJSONObject("response")
        val authData = B64.dec(r.getString("authenticatorData"))
        assertArrayEquals(sha256(rpId.toByteArray()), authData.copyOf(32))
        val ok = Signature.getInstance("SHA256withECDSA").run {
            initVerify(pub); update(authData); update(cd.hash); verify(B64.dec(r.getString("signature")))
        }
        assertTrue("assertion signature verifies", ok)
        return o
    }

    private fun withPrf(o: CreateOptions) = CreateOptions(JSONObject(o.json.toString()).put("extensions", JSONObject().put("prf", JSONObject())))

    private fun prfGet(allow: ByteArray, first: String, second: String? = null, byCredential: Boolean = false, uv: String? = null): GetOptions {
        val values = JSONObject().put("first", B64.enc(first.toByteArray()))
        second?.let { values.put("second", B64.enc(it.toByteArray())) }
        val prf = if (byCredential) JSONObject().put("evalByCredential", JSONObject().put(B64.enc(allow), values)) else JSONObject().put("eval", values)
        return GetOptions(JSONObject(getJson(listOf(allow), uv = uv).json.toString()).put("extensions", JSONObject().put("prf", prf)))
    }

    private fun prfFirst(json: String): ByteArray =
        B64.dec(JSONObject(json).getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results").getString("first"))

    /** PRF over hmac-secret (WebAuthn L3 §10.1.4, CTAP 2.1 §12.5): stable per input, different per input, both protocols. */
    @Test fun prf_hmacSecret_protocols() = runBlocking<Unit> {
        for (protocols in listOf(listOf(2, 1), listOf(1))) {
            val key = FakeKey(protocols = protocols)
            val engine = FidoEngine(ScriptedPrompts())
            val reg = engine.create(connect(key), withPrf(createJson()), rpId, cdCreate)
            assertTrue(JSONObject(reg).getJSONObject("clientExtensionResults").getJSONObject("prf").getBoolean("enabled"))
            val (id, pub) = checkRegistration(reg)
            val a = engine.get(connect(key), prfGet(id, "vault"), rpId, cdGet)
            checkAssertion(a, pub, cdGet)
            val b = engine.get(connect(key), prfGet(id, "vault", byCredential = true), rpId, cdGet)
            val c = engine.get(connect(key), prfGet(id, "other"), rpId, cdGet)
            assertEquals(32, prfFirst(a).size)
            assertArrayEquals(prfFirst(a), prfFirst(b))
            assertFalse(prfFirst(a).contentEquals(prfFirst(c)))
            val two = JSONObject(engine.get(connect(key), prfGet(id, "vault", second = "other"), rpId, cdGet))
                .getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results")
            assertArrayEquals(prfFirst(a), B64.dec(two.getString("first")))
            assertArrayEquals(prfFirst(c), B64.dec(two.getString("second")))
            // The salt is SHA-256("WebAuthn PRF" 0 input): independent check against the key's own secret.
            val salt = sha256("WebAuthn PRF".toByteArray() + byteArrayOf(0) + "vault".toByteArray())
            val want = javax.crypto.Mac.getInstance("HmacSHA256").run {
                init(javax.crypto.spec.SecretKeySpec(key.creds.single().credRandom!!.second, "HmacSHA256")); doFinal(salt)
            }
            assertArrayEquals(want, prfFirst(a))
        }
    }

    /** With the PIN (UV) the key uses its other secret: PRF outputs with and without UV differ (CTAP 2.1 §12.5). */
    @Test fun prf_withPin_usesUvSecret() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val engine = FidoEngine(ScriptedPrompts("1234"))
        val (id, _) = checkRegistration(engine.create(connect(key), withPrf(createJson(uv = "required")), rpId, cdCreate))
        val withUv = prfFirst(engine.get(connect(key), prfGet(id, "vault", uv = "required"), rpId, cdGet))
        val salt = sha256("WebAuthn PRF".toByteArray() + byteArrayOf(0) + "vault".toByteArray())
        val want = javax.crypto.Mac.getInstance("HmacSHA256").run {
            init(javax.crypto.spec.SecretKeySpec(key.creds.single().credRandom!!.first, "HmacSHA256")); doFinal(salt)
        }
        assertArrayEquals(want, withUv)
    }

    /** A key without hmac-secret: the registration says prf enabled = false and an assertion has no PRF results. */
    @Test fun prf_keyWithoutHmacSecret() = runBlocking<Unit> {
        val key = FakeKey(hmacSecret = false)
        val engine = FidoEngine(ScriptedPrompts())
        val reg = engine.create(connect(key), withPrf(createJson()), rpId, cdCreate)
        assertFalse(JSONObject(reg).getJSONObject("clientExtensionResults").getJSONObject("prf").getBoolean("enabled"))
        assertNull(key.lastExtensions?.get("hmac-secret"))
        val (id, _) = checkRegistration(reg)
        assertFalse(JSONObject(engine.get(connect(key), prfGet(id, "vault"), rpId, cdGet)).getJSONObject("clientExtensionResults").has("prf"))
    }

    @Test fun noPin_nonDiscoverable_createThenGet() = runBlocking<Unit> {
        val key = FakeKey()
        val engine = FidoEngine(ScriptedPrompts())
        val (id, pub) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        val o = checkAssertion(engine.get(connect(key), getJson(listOf(id)), rpId, cdGet), pub, cdGet)
        assertFalse(o.getJSONObject("response").has("userHandle"))
    }

    @Test fun pinKey_protocol2_discoverable_createThenGet() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("1234", "1234")
        val (_, pub) = checkRegistration(FidoEngine(prompts).create(connect(key), createJson(residentKey = "required"), rpId, cdCreate))
        val o = checkAssertion(FidoEngine(prompts).get(connect(key), getJson(), rpId, cdGet), pub, cdGet)
        assertArrayEquals("user-1".toByteArray(), B64.dec(o.getJSONObject("response").getString("userHandle")))
        assertEquals(2, prompts.pinCalls.size)
        assertEquals(2, key.tokenProtocol)
        // UV flag set by the key after PIN authentication.
        assertTrue(B64.dec(o.getJSONObject("response").getString("authenticatorData"))[32].toInt() and 0x04 != 0)
    }

    @Test fun pinKey_protocol1_withoutPermissionsToken() = runBlocking<Unit> {
        val key = FakeKey(pin = "123456", protocols = listOf(1), permissionsToken = false)
        val engine = FidoEngine(ScriptedPrompts("123456"))
        val (id, pub) = checkRegistration(engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        // Same engine on a new tap: the PIN is remembered, no second prompt.
        checkAssertion(engine.get(connect(key), getJson(listOf(id), uv = "required"), rpId, cdGet), pub, cdGet)
        assertEquals(1, key.tokenProtocol)
    }

    @Test fun wrongPin_thenRight_showsRetries() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("9999", "1234")
        checkRegistration(FidoEngine(prompts).create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertEquals("retries=8 wrong=false tooShort=false", prompts.pinCalls[0])
        assertEquals("retries=7 wrong=true tooShort=false", prompts.pinCalls[1])
        assertEquals(8, key.retries)
    }

    @Test fun tooShortPin_doesNotSpendRetry() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("12", "1234")
        checkRegistration(FidoEngine(prompts).create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertTrue(prompts.pinCalls[1].contains("tooShort=true"))
        assertEquals(8, key.retries)
    }

    @Test fun threeWrongPins_pinAuthBlocked() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val engine = FidoEngine(ScriptedPrompts("0000", "1111", "2222"))
        try {
            engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected PinAuthBlocked")
        } catch (_: FidoError.PinAuthBlocked) {}
        assertEquals(5, key.retries)
    }

    @Test fun pinCancelled() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        try {
            FidoEngine(ScriptedPrompts(null)).create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected Cancelled")
        } catch (_: FidoError.Cancelled) {}
    }

    @Test fun uvDiscouraged_discoverable_keyDemandsPin() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("1234")
        checkRegistration(FidoEngine(prompts).create(connect(key), createJson(residentKey = "required", uv = "discouraged"), rpId, cdCreate))
        assertEquals(1, prompts.pinCalls.size)
    }

    @Test fun uvDiscouraged_nonDiscoverable_noPinPrompt() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        checkRegistration(FidoEngine(ScriptedPrompts()).create(connect(key), createJson(uv = "discouraged"), rpId, cdCreate))
    }

    @Test fun uvRequired_keyWithoutPin_notAllowed() = runBlocking<Unit> {
        try {
            FidoEngine(ScriptedPrompts()).create(connect(FakeKey()), createJson(uv = "required"), rpId, cdCreate)
            fail("expected NotAllowed")
        } catch (_: FidoError.NotAllowed) {}
    }

    @Test fun twoAccounts_userChooses() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val engine = FidoEngine(ScriptedPrompts("1234"))
        engine.create(connect(key), createJson(userId = "u-a", name = "a", residentKey = "required"), rpId, cdCreate)
        val (_, pubB) = checkRegistration(engine.create(connect(key), createJson(userId = "u-b", name = "b", residentKey = "required"), rpId, cdCreate))
        val prompts = ScriptedPrompts("1234", choice = 1)
        val o = checkAssertion(FidoEngine(prompts).get(connect(key), getJson(), rpId, cdGet), pubB, cdGet)
        assertEquals(2, prompts.accountsOffered)
        assertArrayEquals("u-b".toByteArray(), B64.dec(o.getJSONObject("response").getString("userHandle")))
    }

    @Test fun excludedCredential() = runBlocking<Unit> {
        val key = FakeKey()
        val engine = FidoEngine(ScriptedPrompts())
        val (id, _) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        try {
            engine.create(connect(key), createJson(exclude = listOf(id)), rpId, cdCreate)
            fail("expected Excluded")
        } catch (_: FidoError.Excluded) {}
    }

    @Test fun excludeListLongerThanKeyLimit_preflight() = runBlocking<Unit> {
        val key = FakeKey(maxCredInList = 2)
        val engine = FidoEngine(ScriptedPrompts())
        val (id, _) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        val others = List(4) { ByteArray(48) { i -> (i + it).toByte() } }
        try {
            engine.create(connect(key), createJson(exclude = others + listOf(id)), rpId, cdCreate)
            fail("expected Excluded")
        } catch (_: FidoError.Excluded) {}
        checkRegistration(engine.create(connect(key), createJson(exclude = others), rpId, cdCreate))
    }

    @Test fun allowListLongerThanKeyLimit_batches() = runBlocking<Unit> {
        val key = FakeKey(maxCredInList = 2)
        val engine = FidoEngine(ScriptedPrompts())
        val (id, pub) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        val others = List(5) { ByteArray(48) { i -> (i * it).toByte() } }
        checkAssertion(engine.get(connect(key), getJson(others + listOf(id)), rpId, cdGet), pub, cdGet)
    }

    @Test fun noMatchingCredential() = runBlocking<Unit> {
        try {
            FidoEngine(ScriptedPrompts()).get(connect(FakeKey()), getJson(listOf(ByteArray(48))), rpId, cdGet)
            fail("expected NoCredentials")
        } catch (_: FidoError.NoCredentials) {}
    }

    @Test fun shortApduOnlyKey_commandAndResponseChaining() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234", extendedApdus = false)
        val engine = FidoEngine(ScriptedPrompts("1234"))
        // Long exclude list pushes the makeCredential request over 255 bytes; packed attestation response is > 256 bytes.
        val others = List(4) { ByteArray(48) { i -> (i + 3 * it).toByte() } }
        val (id, pub) = checkRegistration(engine.create(connect(key), createJson(exclude = others, attestation = "direct"), rpId, cdCreate))
        assertTrue("command chaining used", key.log.any { it[0].toInt() and 0xFF == 0x90 })
        assertTrue("GET RESPONSE used", key.log.any { it[1].toInt() and 0xFF == 0xC0 })
        assertTrue("no extended APDU", key.log.none { it.size > 6 && it[4].toInt() == 0 })
        checkAssertion(engine.get(connect(key), getJson(listOf(id)), rpId, cdGet), pub, cdGet)
    }

    @Test fun keepAlivePolling_andP1Fallback() = runBlocking<Unit> {
        val k1 = FakeKey(keepAlivePolls = 3)
        val (id, pub) = checkRegistration(FidoEngine(ScriptedPrompts()).create(connect(k1), createJson(), rpId, cdCreate))
        assertTrue(k1.log.count { it[1].toInt() == 0x11 } >= 3)
        checkAssertion(FidoEngine(ScriptedPrompts()).get(connect(k1), getJson(listOf(id)), rpId, cdGet), pub, cdGet)
        val k2 = FakeKey(rejectP1x80 = true)
        checkRegistration(FidoEngine(ScriptedPrompts()).create(connect(k2), createJson(), rpId, cdCreate))
    }

    @Test fun attestationNone_stripsStatement_directKeepsIt() = runBlocking<Unit> {
        val key = FakeKey()
        val none = JSONObject(FidoEngine(ScriptedPrompts()).create(connect(key), createJson(), rpId, cdCreate))
        val att = Cbor.decode(B64.dec(none.getJSONObject("response").getString("attestationObject"))) as Map<*, *>
        assertEquals("none", att["fmt"]); assertEquals(0, (att["attStmt"] as Map<*, *>).size)
        val direct = JSONObject(FidoEngine(ScriptedPrompts()).create(connect(key), createJson(attestation = "direct"), rpId, cdCreate))
        val att2 = Cbor.decode(B64.dec(direct.getJSONObject("response").getString("attestationObject"))) as Map<*, *>
        assertEquals("packed", att2["fmt"])
    }

    @Test fun u2fOnlyKey_createThenGet() = runBlocking<Unit> {
        val key = FakeKey(u2fOnly = true)
        val engine = FidoEngine(ScriptedPrompts())
        val reg = JSONObject(engine.create(connect(key), createJson(attestation = "direct"), rpId, cdCreate))
        val att = Cbor.decode(B64.dec(reg.getJSONObject("response").getString("attestationObject"))) as Map<*, *>
        assertEquals("fido-u2f", att["fmt"])
        val (id, pub) = checkRegistration(reg.toString())
        checkAssertion(engine.get(connect(key), getJson(listOf(id)), rpId, cdGet), pub, cdGet)
    }

    @Test fun u2fOnlyKey_appIdExtension() = runBlocking<Unit> {
        val key = FakeKey(u2fOnly = true)
        val engine = FidoEngine(ScriptedPrompts())
        val appId = "https://example.com/appid.json"
        // Register directly under the AppID (legacy U2F registration).
        val framer = NfcFramer(key, true, 65546, sleeper = {}); framer.select()
        val reg = org.vibeos.vibepass.ctap.U2fClient(framer).register(ByteArray(32), sha256(appId.toByteArray()))
        val o = JSONObject(engine.get(connect(key), getJson(listOf(reg.keyHandle), appId = appId), rpId, cdGet))
        assertTrue(o.getJSONObject("clientExtensionResults").getBoolean("appid"))
        val authData = B64.dec(o.getJSONObject("response").getString("authenticatorData"))
        assertArrayEquals(sha256(appId.toByteArray()), authData.copyOf(32))
    }

    @Test fun u2fOnlyKey_uvRequired_notSupported() = runBlocking<Unit> {
        try {
            FidoEngine(ScriptedPrompts()).create(connect(FakeKey(u2fOnly = true)), createJson(uv = "required"), rpId, cdCreate)
            fail("expected NotSupported")
        } catch (_: FidoError.NotSupported) {}
    }

    @Test fun credPropsAndCredProtect() = runBlocking<Unit> {
        val key = FakeKey()
        val j = createJson(residentKey = "preferred").json
        j.put("extensions", JSONObject().put("credProps", true).put("credentialProtectionPolicy", "userVerificationOptionalWithCredentialIDList"))
        val o = JSONObject(FidoEngine(ScriptedPrompts()).create(connect(key), CreateOptions(j), rpId, cdCreate))
        assertTrue(o.getJSONObject("clientExtensionResults").getJSONObject("credProps").getBoolean("rk"))
        assertEquals(2L, key.lastExtensions!!["credProtect"])
        val k2 = FakeKey(credProtect = false)
        j.put("extensions", JSONObject().put("credentialProtectionPolicy", "userVerificationRequired").put("enforceCredentialProtectionPolicy", true))
        try {
            FidoEngine(ScriptedPrompts()).create(connect(k2), CreateOptions(j), rpId, cdCreate)
            fail("expected NotAllowed")
        } catch (_: FidoError.NotAllowed) {}
    }

    @Test fun nativeApp_clientDataJsonReturned() = runBlocking<Unit> {
        val cd = ClientData.forApp("webauthn.create", ByteArray(32) { 7 }, "android:apk-key-hash:abc", "com.example")
        val o = JSONObject(FidoEngine(ScriptedPrompts()).create(connect(FakeKey()), createJson(), rpId, cd))
        val cdj = JSONObject(String(B64.dec(o.getJSONObject("response").getString("clientDataJSON"))))
        assertEquals("webauthn.create", cdj.getString("type"))
        assertEquals("android:apk-key-hash:abc", cdj.getString("origin"))
        assertEquals(B64.enc(ByteArray(32) { 7 }), cdj.getString("challenge"))
    }

    // ------------------------------------------------------------------ review round 1 additions

    @Test fun wrongPin_tagLostAfterCheck_reasksInsteadOfResending() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("9999", "1234")
        val engine = FidoEngine(prompts)
        key.loseTagAfterPinCheck = true
        try {
            engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected tag loss")
        } catch (_: java.io.IOException) {}
        assertEquals(7, key.retries)
        checkRegistration(engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertEquals(2, prompts.pinCalls.size)
        assertEquals("retries=7 wrong=true tooShort=false", prompts.pinCalls[1])
        assertEquals(8, key.retries)
    }

    @Test fun rightPin_tagLostAfterCheck_resentWithoutPrompt() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("1234")
        val engine = FidoEngine(prompts)
        key.loseTagAfterPinCheck = true
        try {
            engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected tag loss")
        } catch (_: java.io.IOException) {}
        checkRegistration(engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertEquals(1, prompts.pinCalls.size)
    }

    @Test fun pinAuthBlocked_thenPowerCycle_recovers() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val engine = FidoEngine(ScriptedPrompts("0000", "1111", "2222", "1234"))
        try {
            engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected PinAuthBlocked")
        } catch (_: FidoError.PinAuthBlocked) {}
        key.powerCycle()
        checkRegistration(engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate))
    }

    @Test fun pinBlocked_noPrompt() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        key.retries = 0
        try {
            FidoEngine(ScriptedPrompts()).create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected PinBlocked")
        } catch (_: FidoError.PinBlocked) {}
    }

    @Test fun makeCredUvNotRqdFalse_nonDiscoverable_asksPin() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234", makeCredUvNotRqd = false)
        val prompts = ScriptedPrompts("1234")
        checkRegistration(FidoEngine(prompts).create(connect(key), createJson(uv = "discouraged"), rpId, cdCreate))
        assertEquals(1, prompts.pinCalls.size)
    }

    @Test fun minPinLengthFromKey() = runBlocking<Unit> {
        val key = FakeKey(pin = "123456", minPinLength = 6)
        val prompts = ScriptedPrompts("1234", "123456")
        checkRegistration(FidoEngine(prompts).create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertTrue(prompts.pinCalls[1].contains("tooShort=true"))
        assertEquals(8, key.retries)
    }

    @Test fun forcePinChange_notAllowedWithoutPrompt() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234", forcePinChange = true)
        try {
            FidoEngine(ScriptedPrompts()).create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected NotAllowed")
        } catch (_: FidoError.NotAllowed) {}
    }

    @Test fun credProtect3_excludeFoundOnlyWithPinToken() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val engine = FidoEngine(ScriptedPrompts("1234"))
        val j = createJson(residentKey = "required").json
        j.put("extensions", JSONObject().put("credentialProtectionPolicy", "userVerificationRequired"))
        val (id, _) = checkRegistration(engine.create(connect(key), CreateOptions(j), rpId, cdCreate))
        try {
            engine.create(connect(key), createJson(exclude = listOf(ByteArray(48), id), residentKey = "required"), rpId, cdCreate)
            fail("expected Excluded")
        } catch (_: FidoError.Excluded) {}
    }

    @Test fun keyWithoutCountLimit_preflightOneByOne() = runBlocking<Unit> {
        val key = FakeKey(maxCredInList = null)
        val engine = FidoEngine(ScriptedPrompts())
        val (id, pub) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        val others = List(3) { ByteArray(48) { i -> (i + 5 * it).toByte() } }
        checkAssertion(engine.get(connect(key), getJson(others + listOf(id)), rpId, cdGet), pub, cdGet)
    }

    @Test fun malformedGetInfo_isKeyErrorNotCrash() = runBlocking<Unit> {
        try {
            FidoEngine(ScriptedPrompts()).create(connect(FakeKey(malformedGetInfo = true)), createJson(), rpId, cdCreate)
            fail("expected KeyError")
        } catch (_: FidoError.KeyError) {}
    }

    @Test fun u2fOnlyKey_excluded() = runBlocking<Unit> {
        val key = FakeKey(u2fOnly = true)
        val engine = FidoEngine(ScriptedPrompts())
        val (id, _) = checkRegistration(engine.create(connect(key), createJson(), rpId, cdCreate))
        try {
            engine.create(connect(key), createJson(exclude = listOf(id)), rpId, cdCreate)
            fail("expected Excluded")
        } catch (_: FidoError.Excluded) {}
    }

    // ------------------------------------------------------------------ bring-up 2026-12-05

    @Test fun keyLiftedDuringPinEntry_create_tapAgainReusesPin() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val prompts = ScriptedPrompts("1234", onPin = { key.removed = true })
        val engine = FidoEngine(prompts)
        try {
            engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate)
            fail("expected the tag to be gone")
        } catch (e: TagGoneException) {}
        assertTrue(engine.pinPending)
        assertEquals(8, key.retries)
        key.removed = false // tapped again
        checkRegistration(engine.create(connect(key), createJson(uv = "required"), rpId, cdCreate))
        assertEquals(1, prompts.pinCalls.size)
        assertFalse(engine.pinPending)
    }

    @Test fun keyLiftedDuringPinEntry_get_tapAgainReusesPin() = runBlocking<Unit> {
        val key = FakeKey(pin = "1234")
        val (id, pub) = checkRegistration(FidoEngine(ScriptedPrompts("1234")).create(connect(key), createJson(), rpId, cdCreate))
        val prompts = ScriptedPrompts("1234", onPin = { key.removed = true })
        val engine = FidoEngine(prompts)
        try {
            engine.get(connect(key), getJson(listOf(id), uv = "required"), rpId, cdGet)
            fail("expected the tag to be gone")
        } catch (e: TagGoneException) {}
        key.removed = false
        checkAssertion(engine.get(connect(key), getJson(listOf(id), uv = "required"), rpId, cdGet), pub, cdGet)
        assertEquals(1, prompts.pinCalls.size)
    }
}
