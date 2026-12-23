// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.HlcClock
import org.vibeos.vibepass.vault.MemoryRecordStore
import org.vibeos.vibepass.vault.Passkey
import org.vibeos.vibepass.vault.SavePasskey
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultItem
import org.vibeos.vibepass.webauthn.AuthData
import org.vibeos.vibepass.webauthn.Authenticator
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import org.vibeos.vibepass.webauthn.PasskeyError
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The vault passkey authenticator. Keys are made and used with Conscrypt (the phone's provider); every signature is
 * checked with OpenJDK's own implementations (SunEC for ES256, the JDK 25 "SUN" provider's ML-DSA, JEP 497), from the
 * public key as a site gets it (the COSE key in the attestation object → SubjectPublicKeyInfo).
 */
class PasskeyTest {
    private val conscrypt = org.conscrypt.Conscrypt.newProvider()
    private val auth = Authenticator(conscrypt)
    private val rpId = "example.com"
    private val clientData = ClientData.fromBrowser(sha256("client data".toByteArray()))

    private fun createOptions(algs: List<Long>, extra: JSONObject.() -> Unit = {}): CreateOptions = CreateOptions(
        JSONObject()
            .put("rp", JSONObject().put("id", rpId).put("name", "Example"))
            .put("user", JSONObject().put("id", B64.enc(byteArrayOf(1, 2, 3, 4))).put("name", "alice@example.com").put("displayName", "Alice"))
            .put("challenge", B64.enc(ByteArray(32) { it.toByte() }))
            .put("pubKeyCredParams", JSONArray(algs.map { JSONObject().put("type", "public-key").put("alg", it) }))
            .apply(extra),
    )

    private fun getOptions(extra: JSONObject.() -> Unit = {}) = GetOptions(
        JSONObject().put("rpId", rpId).put("challenge", B64.enc(ByteArray(32) { (it * 3).toByte() })).apply(extra),
    )

    /** The attestation object's authData and the public key in it, parsed as a relying party would. */
    private fun registration(json: String): Pair<AuthData, JSONObject> {
        val r = JSONObject(json)
        val att = Cbor.decode(B64.dec(r.getJSONObject("response").getString("attestationObject"))) as Map<*, *>
        assertEquals("none", att["fmt"])
        assertEquals(0, (att["attStmt"] as Map<*, *>).size)
        return AuthData(att["authData"] as ByteArray) to r
    }

    /** Independent verification: OpenJDK providers only, never Conscrypt. */
    private fun verify(spki: ByteArray, alg: Long, message: ByteArray, sig: ByteArray): Boolean {
        val (kfName, sigName, provider) = if (alg == Cose.ES256) Triple("EC", "SHA256withECDSA", "SunEC") else Triple("ML-DSA", "ML-DSA", "SUN")
        val pub = KeyFactory.getInstance(kfName, provider).generatePublic(X509EncodedKeySpec(spki))
        return Signature.getInstance(sigName, provider).run { initVerify(pub); update(message); verify(sig) }
    }

    private fun roundTrip(algs: List<Long>, want: Long) {
        val reg = auth.create(createOptions(algs), rpId, clientData, emptyList(), uv = true, now = 1000)
        assertEquals(want, reg.passkey.alg)
        val (authData, json) = registration(reg.json)
        assertArrayEquals(sha256(rpId.toByteArray()), authData.rpIdHash)
        val want0 = AuthData.FLAG_UP or AuthData.FLAG_UV or Authenticator.FLAG_BE or Authenticator.FLAG_BS or AuthData.FLAG_AT
        assertEquals(want0, authData.flags)
        assertEquals(0L, authData.signCount)
        assertArrayEquals(Authenticator.AAGUID, authData.aaguid)
        assertArrayEquals(reg.passkey.credentialId, authData.credentialId)
        assertEquals(want, Cose.algorithm(authData.coseKey!!))
        val spki = Cose.spki(authData.coseKey!!)!!
        assertEquals(B64.enc(spki), json.getJSONObject("response").getString("publicKey"))
        assertEquals(want, json.getJSONObject("response").getLong("publicKeyAlgorithm"))
        assertEquals("platform", json.getString("authenticatorAttachment"))
        assertEquals(B64.enc(reg.passkey.credentialId), json.getString("id"))

        val assertion = JSONObject(auth.get(getOptions(), rpId, clientData, reg.passkey, uv = true))
        val resp = assertion.getJSONObject("response")
        val ad = B64.dec(resp.getString("authenticatorData"))
        val parsed = AuthData(ad)
        assertEquals(AuthData.FLAG_UP or AuthData.FLAG_UV or Authenticator.FLAG_BE or Authenticator.FLAG_BS, parsed.flags)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), B64.dec(resp.getString("userHandle")))
        val sig = B64.dec(resp.getString("signature"))
        assertTrue("signature verifies", verify(spki, want, ad + clientData.hash, sig))
        assertFalse("other message fails", verify(spki, want, ad + sha256("other".toByteArray()), sig))
    }

    @Test fun es256() = roundTrip(listOf(Cose.ES256), Cose.ES256)
    @Test fun mlDsa44() = roundTrip(listOf(Authenticator.ML_DSA_44), Authenticator.ML_DSA_44)
    @Test fun mlDsa65() = roundTrip(listOf(Authenticator.ML_DSA_65, Cose.ES256), Authenticator.ML_DSA_65)
    @Test fun mlDsa87() = roundTrip(listOf(Authenticator.ML_DSA_87), Authenticator.ML_DSA_87)

    /** WebAuthn L3 §6.3.2 step 2: the site's order decides; unsupported entries are skipped. */
    @Test fun siteOrderChoosesAlgorithm() {
        fun chosen(vararg algs: Long) = auth.create(createOptions(algs.toList()), rpId, clientData, emptyList(), true, 1).passkey.alg
        assertEquals(Cose.ES256, chosen(Cose.ES256, Authenticator.ML_DSA_65))
        assertEquals(Authenticator.ML_DSA_65, chosen(Cose.RS256, Authenticator.ML_DSA_65, Cose.ES256))
        assertEquals(Authenticator.ML_DSA_87, chosen(-8, Authenticator.ML_DSA_87))
        try {
            chosen(Cose.RS256, -8)
            fail("no supported algorithm")
        } catch (_: PasskeyError.NoAlgorithm) {}
    }

    @Test fun mlDsaPublicKeyIsCoseAkp() {
        val reg = auth.create(createOptions(listOf(Authenticator.ML_DSA_65)), rpId, clientData, emptyList(), true, 1)
        val key = registration(reg.json).first.coseKey!!
        // RFC 9964 §3: kty 7 (AKP), alg, pub (-1) = the 1952-byte ML-DSA-65 public key, nothing else.
        assertEquals(setOf(1L, 3L, -1L), key.keys.map { (it as Number).toLong() }.toSet())
        assertEquals(7L, (key[1L] ?: key[1]) .let { (it as Number).toLong() })
        assertEquals(1952, ((key[-1L] ?: key[-1]) as ByteArray).size)
        // The private key is kept as the 32-byte seed (RFC 9964 §4) inside PKCS#8.
        assertEquals(54, reg.passkey.privateKey.size)
    }

    @Test fun excludedCredentialIsRefused() {
        val first = auth.create(createOptions(listOf(Cose.ES256)), rpId, clientData, emptyList(), true, 1).passkey
        val o = createOptions(listOf(Cose.ES256)) {
            put("excludeCredentials", JSONArray().put(JSONObject().put("type", "public-key").put("id", B64.enc(first.credentialId))))
        }
        try {
            auth.create(o, rpId, clientData, listOf(first), true, 2)
            fail("excluded")
        } catch (_: PasskeyError.Excluded) {}
        // A passkey for another site does not count.
        val other = Passkey(first.credentialId, first.alg, first.privateKey, "other.com", "", first.userHandle, "", "", created = 1, prfSecret = null)
        auth.create(o, rpId, clientData, listOf(other), true, 2)
    }

    @Test fun credPropsReportsResidentKey() {
        val reg = auth.create(createOptions(listOf(Cose.ES256)) { put("extensions", JSONObject().put("credProps", true)) }, rpId, clientData, emptyList(), true, 1)
        assertTrue(JSONObject(reg.json).getJSONObject("clientExtensionResults").getJSONObject("credProps").getBoolean("rk"))
        val plain = auth.create(createOptions(listOf(Cose.ES256)), rpId, clientData, emptyList(), true, 1)
        assertFalse(JSONObject(plain.json).getJSONObject("clientExtensionResults").has("credProps"))
    }

    /** WebAuthn L3 §10.1.4 PRF: HMAC-SHA-256(CredRandom, SHA-256("WebAuthn PRF" || 0x00 || input)), stable per passkey. */
    @Test fun prf() {
        val in1 = "salt one".toByteArray(); val in2 = "salt two".toByteArray()
        val ext = JSONObject().put("prf", JSONObject().put("eval", JSONObject().put("first", B64.enc(in1)).put("second", B64.enc(in2))))
        val reg = auth.create(createOptions(listOf(Authenticator.ML_DSA_44)) { put("extensions", ext) }, rpId, clientData, emptyList(), true, 1)
        val created = JSONObject(reg.json).getJSONObject("clientExtensionResults").getJSONObject("prf")
        assertTrue(created.getBoolean("enabled"))
        val secret = reg.passkey.prfSecret!!
        assertEquals(32, secret.size)
        fun expected(input: ByteArray): String {
            val salt = java.security.MessageDigest.getInstance("SHA-256").run {
                update("WebAuthn PRF".toByteArray()); update(0); update(input); digest()
            }
            return B64.enc(Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(secret, "HmacSHA256")); doFinal(salt) })
        }
        assertEquals(expected(in1), created.getJSONObject("results").getString("first"))
        assertEquals(expected(in2), created.getJSONObject("results").getString("second"))

        // Sign-in: the same inputs give the same values; evalByCredential wins over eval for its passkey.
        val got = JSONObject(auth.get(getOptions { put("extensions", ext) }, rpId, clientData, reg.passkey, true))
        assertEquals(expected(in1), got.getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results").getString("first"))
        val byCred = JSONObject().put("prf", JSONObject()
            .put("eval", JSONObject().put("first", B64.enc(in1)))
            .put("evalByCredential", JSONObject().put(B64.enc(reg.passkey.credentialId), JSONObject().put("first", B64.enc(in2)))))
        val got2 = JSONObject(auth.get(getOptions { put("extensions", byCred) }, rpId, clientData, reg.passkey, true))
        assertEquals(expected(in2), got2.getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results").getString("first"))
        // No PRF asked: no PRF output.
        val none = JSONObject(auth.get(getOptions(), rpId, clientData, reg.passkey, true))
        assertFalse(none.getJSONObject("clientExtensionResults").has("prf"))
    }

    @Test fun appClientDataIsReturned() {
        val cd = ClientData.forApp("webauthn.get", byteArrayOf(9), "android:apk-key-hash:abc", "com.example.app")
        val reg = auth.create(createOptions(listOf(Cose.ES256)), rpId, cd, emptyList(), true, 1)
        val got = JSONObject(auth.get(getOptions(), rpId, cd, reg.passkey, true))
        val cdj = JSONObject(String(B64.dec(got.getJSONObject("response").getString("clientDataJSON"))))
        assertEquals("android:apk-key-hash:abc", cdj.getString("origin"))
        assertEquals("com.example.app", cdj.getString("androidPackageName"))
    }

    @Test fun signingForAnotherSiteIsRefused() {
        val reg = auth.create(createOptions(listOf(Cose.ES256)), rpId, clientData, emptyList(), true, 1)
        try {
            auth.get(getOptions(), "evil.com", clientData, reg.passkey, true)
            fail("other rpId")
        } catch (_: IllegalArgumentException) {}
    }
}

/** Passkeys stored in the vault. */
class PasskeyVaultTest {
    private val key = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
    private fun clock(): HlcClock { var t = 1_000_000L; return HlcClock("d") { t++ } }
    private val auth = Authenticator(org.conscrypt.Conscrypt.newProvider())

    private fun passkey(rp: String = "example.com", user: String = "alice", handle: ByteArray = byteArrayOf(7)): Passkey {
        val o = CreateOptions(
            JSONObject().put("rp", JSONObject().put("id", rp).put("name", "Example"))
                .put("user", JSONObject().put("id", B64.enc(handle)).put("name", user).put("displayName", user))
                .put("challenge", B64.enc(byteArrayOf(1)))
                .put("pubKeyCredParams", JSONArray().put(JSONObject().put("type", "public-key").put("alg", Authenticator.ML_DSA_65))),
        )
        return auth.create(o, rp, ClientData.fromBrowser(ByteArray(32)), emptyList(), true, 1234).passkey
    }

    @Test fun storedPasskeySurvivesReopenAndEdits() {
        val store = MemoryRecordStore()
        val v = Vault(store, key, clock())
        val p = passkey()
        val item = SavePasskey.save(v, p)
        assertEquals("Example", item.name)
        assertEquals(listOf("https://example.com"), item.uris)

        val reopened = Vault(store, key, clock())
        val back = reopened.item(item.id)!!.passkeys.single()
        assertArrayEquals(p.credentialId, back.credentialId)
        assertArrayEquals(p.privateKey, back.privateKey)
        assertArrayEquals(p.prfSecret, back.prfSecret)
        assertArrayEquals(p.userHandle, back.userHandle)
        assertEquals(p.alg, back.alg)
        assertTrue(back.backupEligible && back.backupState)

        // An edit made from a copy without passkeys keeps the passkey (only removePasskey deletes one).
        reopened.put(reopened.item(item.id)!!.copy(password = "new", passkeys = emptyList()))
        assertEquals(1, reopened.item(item.id)!!.passkeys.size)
        assertEquals(1, reopened.passkeys("example.com").size)
        assertEquals(0, reopened.passkeys("other.com").size)

        reopened.removePasskey(item.id, p.credentialId)
        assertTrue(reopened.item(item.id)!!.passkeys.isEmpty())
        assertTrue(Vault(store, key, clock()).item(item.id)!!.passkeys.isEmpty())
    }

    @Test fun passkeyJoinsTheMatchingLogin() {
        val v = Vault(MemoryRecordStore(), key, clock())
        val login = v.put(VaultItem(name = "Example", username = "Alice", password = "pw", uris = listOf("https://www.example.com/login")))
        val other = v.put(VaultItem(name = "Example", username = "bob", uris = listOf("https://example.com")))
        val saved = SavePasskey.save(v, passkey(user = "alice"))
        assertEquals(login.id, saved.id)
        assertEquals("pw", saved.password)
        assertTrue(v.item(other.id)!!.passkeys.isEmpty())
        // Another site, or no login: a new login.
        assertNull(SavePasskey.target(v.items(), passkey(rp = "example.org", user = "alice")))
        assertNotNull(SavePasskey.target(v.items(), passkey(user = "bob")))
    }

    @Test fun reRegisteringTheAccountReplacesItsPasskey() {
        val v = Vault(MemoryRecordStore(), key, clock())
        val first = SavePasskey.save(v, passkey())
        val again = SavePasskey.save(v, passkey())
        assertEquals(first.id, again.id)
        assertEquals(1, v.item(first.id)!!.passkeys.size)
        // A second account (other user handle) on the same login is kept next to it.
        SavePasskey.save(v, passkey(handle = byteArrayOf(8)))
        assertEquals(2, v.item(first.id)!!.passkeys.size)
    }

    @Test fun deletedLoginTakesItsPasskeys() {
        val v = Vault(MemoryRecordStore(), key, clock())
        val item = SavePasskey.save(v, passkey())
        v.delete(item.id)
        assertTrue(v.passkeys("example.com").isEmpty())
    }
}
