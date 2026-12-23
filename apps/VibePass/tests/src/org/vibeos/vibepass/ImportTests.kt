// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import org.bouncycastle.asn1.nist.NISTNamedCurves
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.vibeos.vibepass.importer.BitwardenCrypto
import org.vibeos.vibepass.importer.BitwardenImport
import org.vibeos.vibepass.importer.Csv
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.hex
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.vault.HlcClock
import org.vibeos.vibepass.vault.MemoryRecordStore
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.webauthn.Authenticator
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.webauthn.GetOptions
import java.io.File
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The sample exports in tests/data/bitwarden (KeePassXC's; README there). */
private fun sample(name: String): String =
    File(System.getProperty("vibepass.testdata") ?: "tests/data", "bitwarden/$name").readText()

private val NOW = Instant.parse("2026-12-23T12:00:00Z").toEpochMilli()

/**
 * A password-protected export written the way Bitwarden writes one (sdk-internal encrypted_json.rs), so the reader is
 * also checked against data it did not come with, and with the KDF settings Bitwarden accounts use.
 */
fun bitwardenProtectedExport(plain: String, password: String, kdf: BitwardenCrypto.Kdf, random: SecureRandom = SecureRandom()): String {
    val salt = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))
    val keys = BitwardenCrypto.deriveKeys(password, salt, kdf)
    fun enc(data: ByteArray): String {
        val iv = ByteArray(16).also(random::nextBytes)
        val ct = Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.enc, "AES"), IvParameterSpec(iv)); doFinal(data)
        }
        val mac = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(keys.mac, "HmacSHA256")); update(iv); doFinal(ct) }
        val b = Base64.getEncoder()
        return "2.${b.encodeToString(iv)}|${b.encodeToString(ct)}|${b.encodeToString(mac)}"
    }
    val o = JSONObject().put("encrypted", true).put("passwordProtected", true).put("salt", salt)
    when (kdf) {
        is BitwardenCrypto.Kdf.Pbkdf2 -> o.put("kdfType", 0).put("kdfIterations", kdf.iterations).put("kdfMemory", JSONObject.NULL).put("kdfParallelism", JSONObject.NULL)
        is BitwardenCrypto.Kdf.Argon2id -> o.put("kdfType", 1).put("kdfIterations", kdf.iterations).put("kdfMemory", kdf.memoryMiB).put("kdfParallelism", kdf.parallelism)
    }
    return o.put("encKeyValidation_DO_NOT_EDIT", enc(java.util.UUID.randomUUID().toString().toByteArray()))
        .put("data", enc(plain.toByteArray()))
        .toString(2)
}

class BitwardenCryptoTest {

    /** RFC 9106 §5.3: the Argon2id test vector, through the Bouncy Castle files VibePass ships. */
    @Test
    fun argon2idMatchesRfc9106() {
        val out = ByteArray(32)
        Argon2BytesGenerator().apply {
            init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withIterations(3).withMemoryAsKB(32).withParallelism(4)
                    .withSalt(ByteArray(16) { 2 }).withSecret(ByteArray(8) { 3 }).withAdditional(ByteArray(12) { 4 })
                    .build(),
            )
        }.generateBytes(ByteArray(32) { 1 }, out)
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", out.hex())
    }

    /** RFC 5869 is HKDF; one Expand block of A.1's PRK with info "" must equal the RFC's first 32 bytes of OKM. */
    @Test
    fun hkdfExpandMatchesRfc5869() {
        val prk = hexBytes("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5")
        val info = hexBytes("f0f1f2f3f4f5f6f7f8f9")
        // RFC 5869 A.1 OKM, first 32 bytes (T(1)).
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf",
            BitwardenCrypto.hkdfExpand32(prk, info).hex())
    }

    @Test
    fun keepassxcPbkdf2ExportOpens() {
        val k = BitwardenImport.kind(sample("bitwarden_encrypted_export.json")) as BitwardenImport.Kind.PasswordProtected
        assertEquals(BitwardenCrypto.Kdf.Pbkdf2(100_000), k.kdf)
        val plain = BitwardenCrypto.open(k.json, k.kdf, "a")
        val e = BitwardenImport.readJson((BitwardenImport.kind(plain) as BitwardenImport.Kind.Plain).json, NOW)
        assertTrue(e.logins.isNotEmpty())
    }

    @Test
    fun keepassxcArgon2idExportOpens() {
        val k = BitwardenImport.kind(sample("bitwarden_encrypted_argon2id_export.json")) as BitwardenImport.Kind.PasswordProtected
        assertEquals(BitwardenCrypto.Kdf.Argon2id(3, 64, 4), k.kdf)
        assertEquals(64L shl 20, BitwardenCrypto.memoryNeeded(k.kdf))
        val plain = BitwardenCrypto.open(k.json, k.kdf, "a")
        assertTrue(BitwardenImport.kind(plain) is BitwardenImport.Kind.Plain)
    }

    @Test
    fun wrongPasswordIsRefused() {
        val k = BitwardenImport.kind(sample("bitwarden_encrypted_export.json")) as BitwardenImport.Kind.PasswordProtected
        for (pw in listOf("b", "A", "a ", "", "   ")) {
            try {
                BitwardenCrypto.open(k.json, k.kdf, pw)
                fail("opened with '$pw'")
            } catch (e: BitwardenCrypto.WrongPassword) {
                // expected
            }
        }
    }

    @Test
    fun alteredDataDoesNotDecrypt() {
        val o = JSONObject(sample("bitwarden_encrypted_export.json"))
        val parts = o.getString("data").removePrefix("2.").split('|')
        val ct = Base64.getDecoder().decode(parts[1]).also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        o.put("data", "2." + parts[0] + "|" + Base64.getEncoder().encodeToString(ct) + "|" + parts[2])
        try {
            BitwardenCrypto.open(o, BitwardenCrypto.kdf(o)!!, "a")
            fail("altered data decrypted")
        } catch (e: BitwardenCrypto.WrongPassword) {
            fail("the password is right; the data is what changed")
        } catch (e: GeneralSecurityException) {
            assertEquals("EncString MAC mismatch", e.message)
        }
    }

    @Test
    fun kdfSettingsOutsideBitwardensBoundsAreRefused() {
        fun kind(vararg kv: Pair<String, Any?>): BitwardenImport.Kind {
            val o = JSONObject(sample("bitwarden_encrypted_argon2id_export.json"))
            for ((k, v) in kv) o.put(k, v ?: JSONObject.NULL)
            return BitwardenImport.kind(o.toString())
        }
        assertTrue(kind("kdfMemory" to 1025) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfMemory" to 15) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfIterations" to 1) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfIterations" to 11) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfParallelism" to 0) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfParallelism" to 17) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfMemory" to null) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfType" to 2) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfType" to 0, "kdfIterations" to 4_999) is BitwardenImport.Kind.UnsupportedKdf)
        assertTrue(kind("kdfType" to 0, "kdfIterations" to 2_000_001) is BitwardenImport.Kind.UnsupportedKdf)
        assertEquals(BitwardenCrypto.Kdf.Pbkdf2(600_000), (kind("kdfType" to 0, "kdfIterations" to 600_000) as BitwardenImport.Kind.PasswordProtected).kdf)
        assertEquals(BitwardenCrypto.Kdf.Argon2id(10, 1024, 16),
            (kind("kdfIterations" to 10, "kdfMemory" to 1024, "kdfParallelism" to 16) as BitwardenImport.Kind.PasswordProtected).kdf)
    }

    @Test
    fun ownExportsOpenWithBothKdfs() {
        val plain = sample("bitwarden_passkey_export.json")
        for (kdf in listOf(BitwardenCrypto.Kdf.Pbkdf2(5_000), BitwardenCrypto.Kdf.Argon2id(2, 16, 1))) {
            val file = bitwardenProtectedExport(plain, "correct horse ☃", kdf)
            val k = BitwardenImport.kind(file) as BitwardenImport.Kind.PasswordProtected
            assertEquals(kdf, k.kdf)
            assertEquals(plain, BitwardenCrypto.open(k.json, k.kdf, "correct horse ☃"))
        }
    }

    @Test
    fun otherFilesAreRecognised() {
        assertTrue(BitwardenImport.kind("{\"encrypted\":true,\"encKeyValidation_DO_NOT_EDIT\":\"2.a|b|c\",\"items\":[]}") is BitwardenImport.Kind.AccountRestricted)
        assertTrue(BitwardenImport.kind("{\"encrypted\":true,\"passwordProtected\":false,\"items\":[]}") is BitwardenImport.Kind.AccountRestricted)
        assertTrue(BitwardenImport.kind("{\"accounts\":[]}") is BitwardenImport.Kind.NotBitwarden)
        assertTrue(BitwardenImport.kind("{not json") is BitwardenImport.Kind.NotBitwarden)
        assertTrue(BitwardenImport.kind("url,username,password\nhttps://a,b,c\n") is BitwardenImport.Kind.NotBitwarden)
        assertTrue(BitwardenImport.kind("﻿" + sample("bitwarden_export.json")) is BitwardenImport.Kind.Plain)
        assertTrue(BitwardenImport.kind("{\"encrypted\":true,\"passwordProtected\":true,\"kdfType\":0,\"kdfIterations\":5000}") is BitwardenImport.Kind.NotBitwarden)
    }
}

class BitwardenImportTest {

    @Test
    fun keepassxcPlainExportMapsAsBitwardenMeansIt() {
        val e = BitwardenImport.readJson(JSONObject(sample("bitwarden_export.json")), NOW)
        assertEquals(1, e.logins.size)
        assertEquals(BitwardenImport.Skipped(notes = 1, cards = 1, identities = 1), e.skipped)
        val l = e.logins.single()
        val i = l.item
        assertEquals("bitwarden-dddddddd-dddd-dddd-dddd-dddddddddddd", i.id)
        assertEquals("Login Name", i.name)
        assertEquals("myusername@gmail.com", i.username)
        assertEquals("mypassword", i.password)
        assertEquals(listOf("https://mail.google.com", "https://google.com", "https://gmail.com"), i.uris)
        assertEquals("otpauth://totp/Google:myusername%40gmail.com?secret=DFDFDEF%3D&period=30&digits=6&issuer=Google", i.totp)
        assertTrue(i.favorite)
        assertEquals(
            "1st line of note text\n2nd Line of note text\n\nText Field: text-field-value\nHidden Field: hidden-field-value\nBoolean Field: true",
            i.notes,
        )
        assertEquals(Instant.parse("2024-12-01T12:00:00Z").toEpochMilli(), l.created)
        assertEquals(Instant.parse("2024-12-25T12:00:00Z").toEpochMilli(), l.revised)
        assertEquals(listOf("oldpassword" to Instant.parse("2024-12-01T12:00:00Z").toEpochMilli()), l.history)
        assertEquals(1, e.withCodes)
    }

    @Test
    fun keepassxcPasskeyIsImportedAndSigns() {
        val e = BitwardenImport.readJson(JSONObject(sample("bitwarden_passkey_export.json")), NOW)
        val p = e.logins.single().item.passkeys.single()
        // KeePassXC TestImports::testBitwardenPasskey expects these.
        assertEquals("o-FfiyfBQq6Qz6YVrYeFTw", B64.enc(p.credentialId))
        assertArrayEquals(B64.dec("aTFtdmFnOHYtS2dxVEJ0by1rSFpLWGg0enlTVC1iUVJReDZ5czJXa3c2aw"), p.userHandle)
        assertEquals("webauthn.io", p.rpId)
        assertEquals("KPXC_BITWARDEN", p.userName)
        assertEquals(Cose.ES256, p.alg)
        assertEquals(0, p.counter)
        assertTrue(p.backupEligible && p.backupState && p.discoverable)
        assertNull(p.prfSecret)
        assertEquals(1, e.passkeys)

        // Sign in with it and check the signature with the public key of its private key (SunEC).
        val auth = Authenticator(org.conscrypt.Conscrypt.newProvider())
        val clientData = ClientData.fromBrowser(sha256("webauthn.io sign-in".toByteArray()))
        val o = GetOptions(JSONObject().put("rpId", "webauthn.io").put("challenge", B64.enc(ByteArray(32) { 9 })))
        val r = JSONObject(auth.get(o, "webauthn.io", clientData, p, uv = true)).getJSONObject("response")
        val authData = B64.dec(r.getString("authenticatorData"))
        val priv = KeyFactory.getInstance("EC", "SunEC").generatePrivate(PKCS8EncodedKeySpec(p.privateKey)) as ECPrivateKey
        val q = NISTNamedCurves.getByName("P-256").g.multiply(priv.s).normalize()
        val pub = KeyFactory.getInstance("EC", "SunEC").generatePublic(
            ECPublicKeySpec(ECPoint(q.affineXCoord.toBigInteger(), q.affineYCoord.toBigInteger()), priv.params),
        )
        val ok = Signature.getInstance("SHA256withECDSA", "SunEC").run {
            initVerify(pub); update(authData + clientData.hash); verify(B64.dec(r.getString("signature")))
        }
        assertTrue(ok)
        assertArrayEquals(sha256("webauthn.io".toByteArray()), authData.copyOfRange(0, 32))
        assertEquals(0x1d, authData[32].toInt() and 0xff) // UP | UV | BE | BS
    }

    @Test
    fun credentialIdsReadAsBitwardenReadsThem() {
        // bitwarden-fido lib.rs tests: "b64." + base64url, else a GUID.
        assertArrayEquals(B64.dec("1UiCbnm020Cj2BERb36DSQ"), BitwardenImport.credentialIdBytes("b64.1UiCbnm020Cj2BERb36DSQ"))
        assertEquals("a3e15f8b27c142ae90cfa615ad87854f", BitwardenImport.credentialIdBytes("a3e15f8b-27c1-42ae-90cf-a615ad87854f")!!.hex())
        assertEquals("a3e15f8b27c142ae90cfa615ad87854f", BitwardenImport.credentialIdBytes("A3E15F8B-27C1-42AE-90CF-A615AD87854F")!!.hex())
        assertNull(BitwardenImport.credentialIdBytes("not-a-guid"))
        assertNull(BitwardenImport.credentialIdBytes("1-2-3-4-5"))
        assertNull(BitwardenImport.credentialIdBytes("b64."))
    }

    private fun login(extra: JSONObject.() -> Unit = {}, l: JSONObject.() -> Unit = {}) = JSONObject()
        .put("id", "11111111-1111-1111-1111-111111111111").put("type", 1).put("name", "Site")
        .put("revisionDate", "2025-01-02T03:04:05.000Z").put("creationDate", "2025-01-01T00:00:00.000Z")
        .put("login", JSONObject().put("username", "u").put("password", JSONObject.NULL).put("uris", JSONObject.NULL).apply(l))
        .apply(extra)

    private fun export(vararg items: JSONObject) = JSONObject().put("encrypted", false).put("items", JSONArray(items.toList()))

    @Test
    fun passkeysVibePassCannotUseAreCountedNotLost() {
        val good = JSONObject(sample("bitwarden_passkey_export.json")).getJSONArray("items").getJSONObject(0)
            .getJSONObject("login").getJSONArray("fido2Credentials").getJSONObject(0)
        val ed = JSONObject(good.toString()).put("keyAlgorithm", "EdDSA").put("keyCurve", "Ed25519")
        val badKey = JSONObject(good.toString()).put("keyValue", "AAAA")
        val e = BitwardenImport.readJson(export(login(l = { put("fido2Credentials", JSONArray().put(good).put(ed).put(badKey)) })), NOW)
        assertEquals(1, e.logins.single().item.passkeys.size)
        assertEquals(2, e.skipped.passkeys)
    }

    @Test
    fun nullsTrashAndFutureDates() {
        val e = BitwardenImport.readJson(
            export(
                login(),
                login({ put("id", "22222222-2222-2222-2222-222222222222").put("deletedDate", "2025-02-01T00:00:00.000Z") }),
                login({ put("id", "33333333-3333-3333-3333-333333333333").put("revisionDate", "2099-01-01T00:00:00.000Z") }),
                JSONObject().put("type", 5).put("name", "key"),
            ),
            NOW,
        )
        assertEquals(2, e.logins.size)
        assertEquals(1, e.skipped.trashed)
        assertEquals(1, e.skipped.sshKeys)
        val first = e.logins[0].item
        assertEquals("", first.password)
        assertEquals(emptyList<String>(), first.uris)
        assertEquals("", first.notes)
        assertEquals(NOW, e.logins[1].revised)
    }

    @Test
    fun appLinksStayAppLinks() {
        val e = BitwardenImport.readJson(
            export(login(l = { put("uris", JSONArray().put(JSONObject().put("uri", "androidapp://com.example.app").put("match", JSONObject.NULL)).put(JSONObject().put("uri", JSONObject.NULL))) })),
            NOW,
        )
        assertEquals(listOf("androidapp://com.example.app"), e.logins.single().item.uris)
        assertTrue(e.logins.single().item.appCerts.isEmpty())
    }

    @Test
    fun csvExport() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\r\n" +
            ",1,login,Mail,\"two\nlines\",\"PIN: 1234\nQ: \"\"what\"\"\",0,\"https://mail.example.com,androidapp://com.example.mail\",me@example.com,\"pa,ss\",JBSWY3DPEHPK3PXP\r\n" +
            "Work,,note,A note,secret note,,0,,,,\r\n" +
            ",,login,,,,0,https://x.example,,pw,\r\n"
        val k = BitwardenImport.kind(csv) as BitwardenImport.Kind.Csv
        val e = BitwardenImport.readCsv(k.text, NOW)
        assertEquals(2, e.logins.size)
        assertEquals(1, e.skipped.notes)
        val m = e.logins[0].item
        assertEquals("Mail", m.name)
        assertEquals("me@example.com", m.username)
        assertEquals("pa,ss", m.password)
        assertEquals(listOf("https://mail.example.com", "androidapp://com.example.mail"), m.uris)
        assertEquals("JBSWY3DPEHPK3PXP", m.totp)
        assertTrue(m.favorite)
        assertEquals("two\nlines\n\nPIN: 1234\nQ: \"what\"", m.notes)
        assertEquals("--", e.logins[1].item.name)
        // No ids in a .csv: the same file gives the same items, so importing it again updates them.
        assertEquals(e.logins.map { it.item.id }, BitwardenImport.readCsv(csv, NOW + 1).logins.map { it.item.id })
        assertTrue(m.id.startsWith("bitwarden-csv-"))
    }

    @Test
    fun csvFollowsRfc4180() {
        assertEquals(listOf(listOf("a", "b", "c"), listOf("d", "", "f")), Csv.parse("a,b,c\nd,,f"))
        assertEquals(listOf(listOf("x\r\ny", "q\"q", "")), Csv.parse("\"x\r\ny\",\"q\"\"q\",\r\n"))
        assertEquals(listOf(listOf("", "")), Csv.parse(","))
        assertEquals(emptyList<List<String>>(), Csv.parse(""))
    }
}

class ImportVaultTest {
    private val key = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
    private fun vault(): Vault { var t = 1_000_000L; return Vault(MemoryRecordStore(), key, HlcClock("d") { t++ }) }
    private fun keepassxc() = BitwardenImport.readJson(JSONObject(sample("bitwarden_export.json")), NOW).logins.single()

    private fun Vault.import(l: BitwardenImport.Login) = import(l.item, l.created, l.revised, l.history)

    @Test
    fun importingTwiceChangesNothing() {
        val v = vault()
        val l = keepassxc()
        assertEquals(Vault.Imported.NEW, v.import(l))
        val records = v.records().map { it.item to it.field to it.hlc }
        assertEquals(Vault.Imported.UNCHANGED, v.import(l))
        assertEquals(records, v.records().map { it.item to it.field to it.hlc })
        assertEquals(1, v.history(l.item.id).size)
    }

    @Test
    fun datesAndHistoryAreKept() {
        val v = vault()
        val l = keepassxc()
        v.import(l)
        val i = v.item(l.item.id)!!
        assertEquals(Instant.parse("2024-12-01T12:00:00Z").toEpochMilli(), i.created)
        assertEquals(Instant.parse("2024-12-25T12:00:00Z").toEpochMilli(), i.updated)
        val h = v.history(l.item.id).single()
        assertEquals(Vault.F_PASSWORD to "oldpassword", h.field to h.value)
        assertEquals(Instant.parse("2024-12-01T12:00:00Z").toEpochMilli(), h.millis)
        assertEquals(l.item.copy(created = i.created, updated = i.updated), i)
    }

    @Test
    fun aChangeMadeInVibePassAfterTheExportStays() {
        val v = vault()
        val l = keepassxc()
        v.import(l)
        v.put(v.item(l.item.id)!!.copy(password = "changed here"))
        assertEquals(Vault.Imported.UNCHANGED, v.import(l))
        assertEquals("changed here", v.item(l.item.id)!!.password)
    }

    @Test
    fun aNewerExportUpdatesAndKeepsTheOldPassword() {
        val v = vault()
        val l = keepassxc()
        v.import(l)
        val later = l.revised + 86_400_000
        assertEquals(Vault.Imported.UPDATED, v.import(l.item.copy(password = "newer in bitwarden"), l.created, later, l.history))
        assertEquals("newer in bitwarden", v.item(l.item.id)!!.password)
        assertTrue(v.history(l.item.id).any { it.value == "mypassword" && it.millis == l.revised })
    }

    @Test
    fun aLoginDeletedHereStaysDeleted() {
        val v = vault()
        val l = keepassxc()
        v.import(l)
        v.delete(l.item.id)
        assertEquals(Vault.Imported.UNCHANGED, v.import(l))
        assertNull(v.item(l.item.id))
    }

    @Test
    fun importedPasskeysAreFoundForTheirSite() {
        val v = vault()
        val l = BitwardenImport.readJson(JSONObject(sample("bitwarden_passkey_export.json")), NOW).logins.single()
        v.import(l)
        val (item, p) = v.passkeys("webauthn.io").single()
        assertEquals("KPXC_BITWARDEN", item.username)
        assertEquals("o-FfiyfBQq6Qz6YVrYeFTw", B64.enc(p.credentialId))
        assertFalse(v.items().isEmpty())
    }
}

private fun hexBytes(s: String): ByteArray = BigInteger(s, 16).toByteArray().let { b ->
    val n = s.length / 2
    if (b.size == n) b else if (b.size > n) b.copyOfRange(b.size - n, b.size) else ByteArray(n - b.size) + b
}
