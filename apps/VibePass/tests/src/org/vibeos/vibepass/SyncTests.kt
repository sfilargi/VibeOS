// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.vibeos.vibepass.core.FidoEngine
import org.vibeos.vibepass.core.KeyConnection
import org.vibeos.vibepass.core.Prompts
import org.vibeos.vibepass.ctap.AssertionResult
import org.vibeos.vibepass.nfc.NfcFramer
import org.vibeos.vibepass.nfc.guardTag
import org.vibeos.vibepass.sync.Ceremony
import org.vibeos.vibepass.sync.EpochChanged
import org.vibeos.vibepass.sync.Entry
import org.vibeos.vibepass.sync.KeySignIn
import org.vibeos.vibepass.sync.PhoneCredential
import org.vibeos.vibepass.sync.PhoneSigner
import org.vibeos.vibepass.sync.SlotKem
import org.vibeos.vibepass.sync.SlotSealer
import org.vibeos.vibepass.sync.SyncApi
import org.vibeos.vibepass.sync.SyncApiException
import org.vibeos.vibepass.sync.SyncClient
import org.vibeos.vibepass.sync.SyncCrypto
import org.vibeos.vibepass.sync.SyncState
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.HlcClock
import org.vibeos.vibepass.vault.MemoryRecordStore
import org.vibeos.vibepass.vault.Record
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultItem
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import java.io.File
import java.net.ServerSocket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Provider
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec

/** X-Wing HPKE through Conscrypt's own HPKE, which `android.crypto.hpke.Hpke` runs on the phone. */
class ConscryptSlotKem(private val p: Provider = org.conscrypt.Conscrypt.newProvider()) : SlotKem {
    override fun generate(): Pair<ByteArray, ByteArray> {
        val kp = KeyPairGenerator.getInstance("XWING", p).generateKeyPair()
        return kp.public.encoded to kp.private.encoded
    }

    override fun seal(publicKey: ByteArray, info: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val pk = KeyFactory.getInstance("XWING", p).generatePublic(X509EncodedKeySpec(publicKey))
        val s = org.conscrypt.HpkeContextSender.getInstance(SlotKem.SUITE, p)
        s.init(pk, info)
        return s.encapsulated + s.seal(plaintext, aad)
    }

    override fun open(privateKey: ByteArray, info: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        val sk = KeyFactory.getInstance("XWING", p).generatePrivate(PKCS8EncodedKeySpec(privateKey))
        val r = org.conscrypt.HpkeContextRecipient.getInstance(SlotKem.SUITE, p)
        r.init(sealed.copyOf(SlotKem.ENC_LENGTH), sk, info)
        return r.open(sealed.copyOfRange(SlotKem.ENC_LENGTH, sealed.size), aad)
    }
}

class SyncCryptoTest {
    private val k = ByteArray(32) { it.toByte() }
    private val keys = SyncCrypto.Keys(k)
    private val kem = ConscryptSlotKem()
    private val record = Record("item-1", "password", "0000000000001-000000-aaaaaaaaaaaaaaaa", byteArrayOf(1, 2, 3))

    @Test fun envelopeRoundTrip() {
        val e = SyncCrypto.seal(keys, SyncCrypto.KIND_RECORD, record)
        assertArrayEquals(SyncCrypto.tag(keys, "item-1", "password"), e.tag)
        val back = SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, e)
        assertEquals(record.item, back.item); assertEquals(record.field, back.field); assertEquals(record.hlc, back.hlc)
        assertArrayEquals(record.sealed, back.sealed)
    }

    /** The server can only store and return envelopes: moving one to another tag, time or kind makes it fail. */
    @Test fun envelopeRefusesWhatTheServerCouldChange() {
        val e = SyncCrypto.seal(keys, SyncCrypto.KIND_RECORD, record)
        val other = SyncCrypto.tag(keys, "item-1", "username")
        refused { SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, Entry(other, e.hlc, e.blob)) }
        refused { SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, Entry(e.tag, "0000000000002-000000-aaaaaaaaaaaaaaaa", e.blob)) }
        refused { SyncCrypto.open(keys, SyncCrypto.KIND_HISTORY, e) }
        refused { SyncCrypto.open(SyncCrypto.Keys(ByteArray(32)), SyncCrypto.KIND_RECORD, e) }
        val flipped = e.blob.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        refused { SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, Entry(e.tag, e.hlc, flipped)) }
    }

    /** The tag is checked against what the envelope holds, so one record's envelope cannot answer for another tag. */
    @Test fun tagMustMatchContents() {
        val forged = SyncCrypto.seal(keys, SyncCrypto.KIND_RECORD, Record("item-2", "password", record.hlc, record.sealed))
        // Same envelope, but claimed for item-1: the aad binds the tag, so it does not even open.
        refused { SyncCrypto.open(keys, SyncCrypto.KIND_RECORD, Entry(SyncCrypto.tag(keys, "item-1", "password"), forged.hlc, forged.blob)) }
    }

    @Test fun slotRoundTripAndBindings() {
        val (pk, sk) = kem.generate()
        val u = ByteArray(32) { 9 }
        val cred = byteArrayOf(1, 2, 3, 4)
        val s = SyncCrypto.slot(kem, k, cred, 3, pk, SyncCrypto.sealPrivateKey(u, cred, sk))
        assertEquals(SlotKem.ENC_LENGTH + 32 + 16, s.encapsulatedKey.size)
        val sk2 = SyncCrypto.openPrivateKey(u, cred, s.encryptedPrivateKey)
        assertArrayEquals(k, SyncCrypto.openSlot(kem, s, sk2))
        // Another credential id or epoch in the aad: refused (the server cannot move slots around).
        refused { SyncCrypto.openSlot(kem, org.vibeos.vibepass.sync.Slot(byteArrayOf(9), s.epoch, s.encapsulatedKey, s.encryptedPublicKey, s.encryptedPrivateKey), sk2) }
        refused { SyncCrypto.openSlot(kem, org.vibeos.vibepass.sync.Slot(cred, 4, s.encapsulatedKey, s.encryptedPublicKey, s.encryptedPrivateKey), sk2) }
        refused { SyncCrypto.openPrivateKey(ByteArray(32), cred, s.encryptedPrivateKey) }
        // A slot whose sealed public key does not open with the K inside: refused.
        val (pk3, _) = kem.generate()
        val swapped = SyncCrypto.slot(kem, k, cred, 3, pk, ByteArray(0)).let {
            org.vibeos.vibepass.sync.Slot(cred, 3, it.encapsulatedKey, SyncCrypto.sealPublicKey(SyncCrypto.Keys(ByteArray(32) { 5 }), cred, pk3), it.encryptedPrivateKey)
        }
        refused { SyncCrypto.openSlot(kem, swapped, sk2) }
    }

    /** The hmac-secret salt is WebAuthn PRF's for the input "vibepass/sync/v1 slot" (PROTOCOL.md §3). */
    @Test fun prfSalt() {
        assertArrayEquals(sha256("WebAuthn PRF\u0000vibepass/sync/v1 slot".toByteArray()), SyncCrypto.prfSalt())
    }

    private fun refused(block: () -> Unit) {
        try { block(); fail("accepted") } catch (e: java.security.GeneralSecurityException) { }
    }
}

/**
 * VibePass's sync flows against the real server (services/vibepass-sync, built by tests/run.sh): two phones with
 * software stand-ins for their StrongBox keys, and a YubiKey played by [FakeKey] through the real [FidoEngine]
 * (CTAP2 over the NFC framing, PIN, hmac-secret).
 */
class SyncFlowTest {

    companion object {
        const val RP_ID = "vault.test"
        const val ORIGIN = "android:apk-key-hash:dGVzdC1rZXktaGFzaC1vZi12aWJlcGFzcy10ZXN0LWtleQ"
        private lateinit var server: Process
        private lateinit var dir: File
        lateinit var url: String
        lateinit var setupCode: String

        @BeforeClass @JvmStatic fun startServer() {
            val bin = System.getProperty("vibepass.syncserver") ?: error("-Dvibepass.syncserver is not set")
            dir = kotlin.io.path.createTempDirectory("vibepass-sync").toFile()
            val port = ServerSocket(0).use { it.localPort }
            url = "http://127.0.0.1:$port"
            val log = File(dir, "server.log")
            server = ProcessBuilder(bin).apply {
                environment().apply {
                    put("VAULT_RP_ID", RP_ID); put("VAULT_APP_ORIGINS", ORIGIN); put("VAULT_LISTEN", "127.0.0.1:$port")
                    put("VAULT_DB", File(dir, "vault.db").path); put("VAULT_BACKUP_DIR", File(dir, "backups").path)
                }
                redirectErrorStream(true)
                redirectOutput(log)
            }.start()
            val deadline = System.currentTimeMillis() + 20_000
            while (true) {
                val m = Regex("setup_code=(\\S+)").find(log.readText())
                if (m != null && runCatching { SyncApi(url).status() }.isSuccess) { setupCode = m.groupValues[1]; break }
                if (System.currentTimeMillis() > deadline || !server.isAlive) error("server did not start:\n" + log.readText())
                Thread.sleep(100)
            }
        }

        @AfterClass @JvmStatic fun stopServer() {
            server.destroy()
            server.waitFor(5, TimeUnit.SECONDS)
            dir.deleteRecursively()
        }
    }

    private val kem = ConscryptSlotKem()

    /** A phone: its vault, its sign-in key and slot key (StrongBox on a real phone), its sync state. */
    inner class Phone(val name: String) {
        private val rnd = SecureRandom()
        val store = MemoryRecordStore()
        var k: ByteArray = ByteArray(32).also(rnd::nextBytes)
        private var t = 1_000_000L
        val vault = Vault(store, SecretKeySpec(k, "AES"), HlcClock(name.padEnd(16, '0').take(16)) { t += 1000; t })
        val state = object : SyncState { override var epoch = 0L; override var seq = 0L }
        val client = SyncClient(SyncApi(url), RP_ID, kem, store, state)
        val signer = object : PhoneSigner {
            private val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            override val credentialId = ByteArray(16).also(rnd::nextBytes)
            override val publicKey = kp.public as ECPublicKey
            override fun sign(message: ByteArray): ByteArray =
                Signature.getInstance("SHA256withECDSA").run { initSign(kp.private); update(message); sign() }
        }
        val credential = PhoneCredential(signer, ORIGIN, "org.vibeos.vibepass")
        val sealer = object : SlotSealer {
            private val u = ByteArray(32).also(rnd::nextBytes)
            override fun seal(credential: ByteArray, privateKey: ByteArray) = SyncCrypto.sealPrivateKey(u, credential, privateKey)
            override fun open(credential: ByteArray, sealed: ByteArray) = SyncCrypto.openPrivateKey(u, credential, sealed)
        }

        fun clockAt(ms: Long) { t = ms }

        /** Stores the vault under a new key (VaultSession.replaceKey on the phone). */
        fun replaceKey(newK: ByteArray) { vault.rekey(SecretKeySpec(newK, "AES")); k = newK }

        fun sync() = client.engine.sync(vault, k)

        /** A sync as the app runs it: a new vault key from another phone is fetched from this phone's slot first. */
        fun syncFollowingEpoch() {
            try {
                sync()
            } catch (e: EpochChanged) {
                client.signInPhone(credential, signer.credentialId)
                val (k2, epoch) = client.vaultKeyFromOwnSlot(signer.credentialId, sealer)
                replaceKey(k2)
                client.newEpoch(epoch)
                sync()
            }
        }

        fun signIn() = client.signInPhone(credential, signer.credentialId)
    }

    /** The YubiKey: FakeKey with a PIN, tapped through FidoEngine as NfcRequestActivity runs it. */
    inner class YubiKey(pin: String, hmacSecret: Boolean = true) {
        val key = FakeKey(pin = pin, hmacSecret = hmacSecret)
        private val prompts = object : Prompts {
            override suspend fun pin(retries: Int?, wrong: Boolean, tooShort: Boolean, minLength: Int) = pin
            override suspend fun chooseAccount(accounts: List<AssertionResult>) = 0
        }

        private fun connect(): KeyConnection {
            val framer = NfcFramer(guardTag(key), extendedSupported = true, maxTransceive = 65546, sleeper = {})
            return KeyConnection(framer, framer.select())
        }

        fun create(c: Ceremony): String = runBlocking {
            val o = CreateOptions(c.publicKey)
            FidoEngine(prompts).create(connect(), o, o.rpId!!, ClientData.forApp("webauthn.create", o.challenge, ORIGIN, "org.vibeos.vibepass"))
        }

        fun get(c: Ceremony): String = runBlocking {
            val o = GetOptions(c.publicKey)
            FidoEngine(prompts).get(connect(), o, o.rpId!!, ClientData.forApp("webauthn.get", o.challenge, ORIGIN, "org.vibeos.vibepass"))
        }
    }

    private fun enrol(phone: Phone, yk: YubiKey, name: String): KeySignIn {
        val reg = phone.client.keyRegistration(name)
        phone.client.finishKeyRegistration(reg, yk.create(reg))
        val c = phone.client.keySignIn(yk.key.creds.single().id)
        val signIn = phone.client.finishKeySignIn(c, yk.get(c))
        phone.client.addKeySlot(signIn, phone.k)
        return signIn
    }

    private fun join(phone: Phone, yk: YubiKey) {
        val c = phone.client.keySignIn(null)
        val signIn = phone.client.finishKeySignIn(c, yk.get(c))
        val (k, _) = phone.client.vaultKeyFromKey(signIn)
        phone.replaceKey(k)
        phone.client.addThisPhone(phone.name, phone.credential, phone.signer.credentialId, phone.sealer, k)
        phone.sync()
    }

    private fun Phone.titles() = vault.items().map { it.title }.sorted()

    /**
     * The whole life of a synced vault: first phone with the setup code, a YubiKey, a second phone joining with it,
     * edits on both (newest wins, history kept), removing the second phone and replacing the vault key, a third phone
     * joining after that, and a phone following a key replacement made elsewhere.
     */
    @Test fun lifeOfASyncedVault() {
        val a = Phone("aaaa")
        a.vault.put(VaultItem(id = "mail", name = "Mail", username = "me", password = "one"))
        a.vault.put(VaultItem(id = "bank", name = "Bank", username = "me", password = "secret", totp = "JBSWY3DPEHPK3PXP"))

        // Wrong setup code: refused; then the right one.
        try {
            a.client.setUpFirstPhone("AAAA-AAAA-AAAA-AAAA", "phone A", a.credential, a.signer.credentialId, a.sealer, a.vault, a.k)
            fail("wrong setup code accepted")
        } catch (e: SyncApiException) { assertEquals("setup_code", e.code) }
        a.client.setUpFirstPhone(setupCode, "phone A", a.credential, a.signer.credentialId, a.sealer, a.vault, a.k)
        assertFalse(SyncApi(url).status().setup)
        assertEquals(1L, a.state.epoch)
        assertTrue(a.store.outbox(10).isEmpty())
        // The second half of set-up runs again after a failure part-way: no second slot, nothing queued twice.
        val slot = a.client.api.slots().second.single()
        assertEquals(1L, a.client.finishSetUp(a.credential, a.signer.credentialId, a.sealer, a.k))
        assertTrue(a.client.api.slots().second.single().encryptedPrivateKey.contentEquals(slot.encryptedPrivateKey))
        assertTrue(a.store.outbox(10).isEmpty())

        // A security key without hmac-secret cannot hold a slot: refused before the server stores it.
        val noPrf = YubiKey("123456", hmacSecret = false)
        val reg = a.client.keyRegistration("no prf")
        try { a.client.finishKeyRegistration(reg, noPrf.create(reg)); fail("key without PRF accepted") } catch (e: SyncApiException) { assertEquals("prf", e.code) }
        assertEquals(1, a.client.api.credentials().credentials.size)

        // A YubiKey with a PIN, enrolled from phone A (two operations, PRF on the second).
        val yk = YubiKey("123456")
        enrol(a, yk, "YubiKey 1")
        val creds = a.client.api.credentials().credentials
        assertEquals(listOf("key" to true, "phone" to true), creds.map { it.kind to it.hasSlot }.sortedBy { it.first })
        // Renaming (the name only lives on the server); a bad name is refused there too.
        val keyId = creds.single { it.kind == "key" }.id
        a.client.api.renameCredential(keyId, "YubiKey blue")
        a.client.api.renameCredential(a.signer.credentialId, "macan")
        assertEquals(setOf("YubiKey blue", "macan"), a.client.api.credentials().credentials.map { it.name }.toSet())
        try { a.client.api.renameCredential(keyId, ""); fail("empty name accepted") } catch (e: SyncApiException) { assertEquals("bad_request", e.code) }

        // Phone B, with an item of its own, joins with the YubiKey: it gets the vault key and both vaults merge.
        val b = Phone("bbbb")
        b.vault.put(VaultItem(id = "shop", name = "Shop", username = "b", password = "x"))
        join(b, yk)
        assertEquals(listOf("Bank", "Mail", "Shop"), b.titles())
        a.sync()
        assertEquals(listOf("Bank", "Mail", "Shop"), a.titles())
        assertArrayEquals(a.k, b.k)

        // Both edit Mail's password; B's edit is newer: both end with B's, and A's old value is in history.
        a.clockAt(5_000_000); a.vault.put(a.vault.item("mail")!!.copy(password = "from-a"))
        b.clockAt(6_000_000); b.vault.put(b.vault.item("mail")!!.copy(password = "from-b"))
        a.sync(); b.sync(); a.sync()
        assertEquals("from-b", a.vault.item("mail")!!.password)
        assertEquals("from-b", b.vault.item("mail")!!.password)
        for (p in listOf(a, b)) {
            val hist = p.vault.history("mail").map { it.value }
            assertTrue("${p.name} history $hist", hist.containsAll(listOf("one", "from-a")))
        }
        // A delete syncs as a tombstone.
        b.vault.delete("shop"); b.sync(); a.sync()
        assertEquals(listOf("Bank", "Mail"), a.titles())

        // A removes phone B and replaces the vault key; B is signed out and its slot is gone.
        val oldK = a.k
        a.client.remove(b.signer.credentialId)
        assertTrue(a.client.api.credentials().rotate)
        val (k2, epoch2) = a.client.engine.rotate(a.vault, a.k, kem)
        a.replaceKey(k2)
        assertEquals(2L, epoch2)
        assertFalse(oldK.contentEquals(a.k))
        assertFalse(a.client.api.credentials().rotate)
        try { b.sync(); fail("removed phone still syncs") } catch (e: SyncApiException) { assertEquals(401, e.status) }
        try { b.signIn(); fail("removed phone signed in") } catch (e: SyncApiException) { }
        a.vault.put(a.vault.item("bank")!!.copy(notes = "after rotation"))
        a.sync()

        // The YubiKey's slot was renewed by the rotation: phone C joins with it under the new key.
        val c = Phone("cccc")
        join(c, yk)
        assertArrayEquals(a.k, c.k)
        assertEquals(listOf("Bank", "Mail"), c.titles())
        assertEquals("after rotation", c.vault.item("bank")!!.notes)
        assertEquals("from-b", c.vault.item("mail")!!.password)
        assertTrue(c.vault.history("mail").map { it.value }.containsAll(listOf("one", "from-a")))

        // C replaces the key (as after removing a device); A follows from its own slot without help.
        val (k3, _) = c.client.engine.rotate(c.vault, c.k, kem)
        c.replaceKey(k3)
        c.vault.put(c.vault.item("mail")!!.copy(password = "from-c"))
        c.sync()
        a.syncFollowingEpoch()
        assertArrayEquals(c.k, a.k)
        assertEquals(3L, a.state.epoch)
        assertEquals("from-c", a.vault.item("mail")!!.password)
        assertNotEquals(0, a.vault.history("mail").size)
    }

    /** PRF results open a YubiKey's slot: they are removed from what the server receives. */
    @Test fun prfResultsNeverSent() {
        val json = JSONObject().put("id", "x").put("clientExtensionResults",
            JSONObject().put("prf", JSONObject().put("results", JSONObject().put("first", "c2VjcmV0"))).put("other", 1)).toString()
        val out = JSONObject(SyncClient.withoutPrf(json))
        assertFalse(out.getJSONObject("clientExtensionResults").has("prf"))
        assertFalse(out.toString().contains("c2VjcmV0"))
        assertEquals(1, out.getJSONObject("clientExtensionResults").getInt("other"))
    }

    /** The phone answers only for the server it was set up with (no signatures for another relying party). */
    @Test fun phoneRefusesOtherRelyingParty() {
        val p = Phone("eeee")
        val options = JSONObject().put("rpId", "evil.example").put("challenge", "AAAA")
        try { p.credential.signIn(options, RP_ID); fail("signed for another rp") } catch (e: PhoneCredential.WrongServer) { }
    }
}
