// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.vibeos.vibepass.autofill.FieldKind
import org.vibeos.vibepass.autofill.FieldNode
import org.vibeos.vibepass.autofill.FieldParser
import org.vibeos.vibepass.gen.Generator
import org.vibeos.vibepass.match.BrowserList
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Origin
import org.vibeos.vibepass.match.Trust
import org.vibeos.vibepass.otp.Base32
import org.vibeos.vibepass.otp.Otp
import org.vibeos.vibepass.otp.OtpAlgorithm
import org.vibeos.vibepass.otp.OtpFormatException
import org.vibeos.vibepass.otp.OtpMigration
import org.vibeos.vibepass.otp.OtpParams
import org.vibeos.vibepass.otp.OtpType
import org.vibeos.vibepass.vault.FieldCrypto
import org.vibeos.vibepass.vault.Hlc
import org.vibeos.vibepass.vault.HlcClock
import org.vibeos.vibepass.vault.MemoryRecordStore
import org.vibeos.vibepass.vault.Record
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultItem
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.spec.SecretKeySpec

class OtpTest {
    private val sha1 = "12345678901234567890".toByteArray()
    private val sha256 = "12345678901234567890123456789012".toByteArray()
    private val sha512 = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray()

    /** RFC 4226 Appendix D. */
    @Test fun hotpRfc4226() {
        val want = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        want.forEachIndexed { c, code -> assertEquals(code, Otp.hotp(sha1, OtpAlgorithm.SHA1, 6, c.toLong())) }
    }

    /** RFC 6238 Appendix B (8 digits, 30 s). */
    @Test fun totpRfc6238() {
        val rows = listOf(
            59L to listOf("94287082", "46119246", "90693936"),
            1111111109L to listOf("07081804", "68084774", "25091201"),
            1111111111L to listOf("14050471", "67062674", "99943326"),
            1234567890L to listOf("89005924", "91819424", "93441116"),
            2000000000L to listOf("69279037", "90698825", "38618901"),
            20000000000L to listOf("65353130", "77737706", "47863826"),
        )
        for ((t, codes) in rows) {
            assertEquals(codes[0], OtpParams(OtpType.TOTP, sha1, OtpAlgorithm.SHA1, 8).code(t))
            assertEquals(codes[1], OtpParams(OtpType.TOTP, sha256, OtpAlgorithm.SHA256, 8).code(t))
            assertEquals(codes[2], OtpParams(OtpType.TOTP, sha512, OtpAlgorithm.SHA512, 8).code(t))
        }
    }

    /** Bitwarden sdk totp.rs test_generate_totp, at 2023-01-01T00:00:00Z: the strings Bitwarden accepts. */
    @Test fun bitwardenVectors() {
        val t = 1672531200L
        val cases = listOf(
            "WQIQ25BRKZYCJVYP" to "194506",
            "wqiq25brkzycjvyp" to "194506",
            "PIUDISEQYA" to "829846",
            "PIUDISEQYA======" to "829846",
            "PIUD1IS!EQYA=" to "829846",
            "steam://HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ" to "7W6CJ",
            "StEam://HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ" to "7W6CJ",
            "steam://ABCD123" to "N26DF",
            "ddfdf" to "932653",
            "HJSGFJHDFDJDJKSDFD" to "000034",
            "xvdsfasdfasdasdghsgsdfg" to "403786",
            "KAKFJWOSFJ12NWL" to "093430",
        )
        for ((key, code) in cases) assertEquals(key, code, OtpParams.parse(key).code(t))
        assertEquals(listOf(180, 17, 13, 116, 49, 86, 112, 36, 215, 15), Base32.decode("WQIQ25BRKZYCJVYP").map { it.toInt() and 0xff })
        assertEquals(listOf(0, 68, 61), Base32.decode("ABCD123").map { it.toInt() and 0xff })
    }

    @Test fun otpauthUri() {
        val p = OtpParams.parse("otpauth://totp/ACME%20Co:john.doe@email.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60")
        assertEquals(OtpType.TOTP, p.type)
        assertEquals("ACME Co", p.issuer)
        assertEquals("john.doe@email.com", p.account)
        assertEquals(OtpAlgorithm.SHA256, p.algorithm)
        assertEquals(8, p.digits)
        assertEquals(60, p.period)
        assertEquals(p, OtpParams.parse(p.toUri()))
        assertEquals(60, p.secondsLeft(120))
        assertEquals(1, p.secondsLeft(179))
    }

    @Test fun otpauthIssuerParameterWins() {
        val p = OtpParams.parse("otpauth://totp/Label:alice?secret=JBSWY3DPEHPK3PXP&issuer=Real")
        assertEquals("Real", p.issuer)
        assertEquals("alice", p.account)
        val q = OtpParams.parse("otpauth://totp/alice?secret=JBSWY3DPEHPK3PXP")
        assertNull(q.issuer)
        assertEquals("alice", q.account)
    }

    @Test fun hotpAndSteamUris() {
        val h = OtpParams.parse("otpauth://hotp/x?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&counter=3")
        assertEquals(OtpType.HOTP, h.type)
        assertEquals("969429", h.code(0))
        assertEquals(0, h.secondsLeft(5))
        val s = OtpParams.parse("otpauth://steam/Steam:me?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ")
        assertEquals(OtpType.STEAM, s.type)
        assertEquals("7W6CJ", s.code(1672531200L))
        assertEquals(s, OtpParams.parse(s.toUri()))
    }

    @Test fun lenientParametersLikeBitwarden() {
        val p = OtpParams.parse("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&digits=99&period=0&algorithm=MD5")
        assertEquals(10, p.digits)
        assertEquals(1, p.period)
        assertEquals(OtpAlgorithm.SHA1, p.algorithm)
    }

    @Test fun rejectsUnusable() {
        for (bad in listOf("", "   ", "otpauth://totp/x", "otpauth://totp/x?issuer=a", "otpauth://foo/x?secret=JBSWY3DP",
            "otpauth://hotp/x?secret=JBSWY3DP", "!!!!", "otpauth://totp/x?secret=1890")) {
            try {
                OtpParams.parse(bad)
                fail("accepted '$bad'")
            } catch (e: OtpFormatException) {
            }
        }
    }

    @Test fun strictBase32Check() {
        assertTrue(Base32.isStrict("jbsw y3dp-ehpk 3pxp"))
        assertFalse(Base32.isStrict("JBSW1"))
        assertFalse(Base32.isStrict(""))
    }
}

class MigrationTest {
    /** Encodes one MigrationPayload by hand (google_auth.proto field numbers) to check the reader. */
    private fun payload(vararg params: ByteArray, batchSize: Int = 1, batchIndex: Int = 0): String {
        val out = java.io.ByteArrayOutputStream()
        for (p in params) { out.write(0x0a); varint(out, p.size.toLong()); out.write(p) }
        out.write(0x10); varint(out, 1)
        out.write(0x18); varint(out, batchSize.toLong())
        out.write(0x20); varint(out, batchIndex.toLong())
        out.write(0x28); varint(out, 7)
        return "otpauth-migration://offline?data=" + java.net.URLEncoder.encode(Base64.getEncoder().encodeToString(out.toByteArray()), "UTF-8")
    }

    private fun params(secret: ByteArray, name: String, issuer: String, alg: Int, digits: Int, type: Int, counter: Long = 0): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        fun bytes(field: Int, b: ByteArray) { o.write(field shl 3 or 2); varint(o, b.size.toLong()); o.write(b) }
        fun num(field: Int, v: Long) { o.write(field shl 3); varint(o, v) }
        bytes(1, secret); bytes(2, name.toByteArray()); bytes(3, issuer.toByteArray())
        num(4, alg.toLong()); num(5, digits.toLong()); num(6, type.toLong()); num(7, counter)
        return o.toByteArray()
    }

    private fun varint(o: java.io.ByteArrayOutputStream, v: Long) {
        var x = v
        while (true) {
            if (x and 0x7f.inv().toLong() == 0L) { o.write(x.toInt()); return }
            o.write(((x and 0x7f) or 0x80).toInt()); x = x ushr 7
        }
    }

    @Test fun readsTransferCode() {
        val secret = "12345678901234567890".toByteArray()
        val uri = payload(
            params(secret, "alice@example.com", "Example", 1, 1, 2),
            params(secret, "Other:bob", "", 2, 2, 1, counter = 5),
            batchSize = 2, batchIndex = 1,
        )
        assertTrue(OtpMigration.isMigrationUri(uri))
        val b = OtpMigration.parse(uri)
        assertEquals(2, b.entries.size)
        assertEquals(1, b.batchIndex)
        assertEquals(2, b.batchSize)
        assertEquals(7, b.batchId)
        val a = b.entries[0]
        assertEquals(OtpType.TOTP, a.type)
        assertEquals("Example", a.issuer)
        assertEquals("alice@example.com", a.account)
        assertEquals("94287082".takeLast(6), a.code(59))
        val h = b.entries[1]
        assertEquals(OtpType.HOTP, h.type)
        assertEquals("Other", h.issuer)
        assertEquals("bob", h.account)
        assertEquals(8, h.digits)
        assertEquals(OtpAlgorithm.SHA256, h.algorithm)
        assertEquals(5L, h.counter)
    }

    @Test fun rejectsMd5AndGarbage() {
        val secret = "12345678901234567890".toByteArray()
        for (bad in listOf(payload(params(secret, "a", "b", 4, 1, 2)), "otpauth-migration://offline?data=%%%", "otpauth-migration://offline?data=CgVoZWxsbw")) {
            try {
                OtpMigration.parse(bad)
                fail("accepted $bad")
            } catch (e: OtpFormatException) {
            }
        }
    }
}

class VaultTest {
    private val key = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")

    private fun clock(device: String, start: Long = 1_000_000L): HlcClock {
        var t = start
        return HlcClock(device) { t++ }
    }

    @Test fun hlcOrderAndEncoding() {
        val a = Hlc(5, 0, "a")
        val b = Hlc(5, 1, "a")
        val c = Hlc(5, 1, "b")
        assertTrue(a < b && b < c)
        assertEquals(c, Hlc.decode(c.encode()))
        assertTrue(a.encode() < b.encode() && b.encode() < c.encode())
        var wall = 100L
        val clk = HlcClock("d") { wall }
        val t1 = clk.tick()
        wall = 50 // clock stepped back
        val t2 = clk.tick()
        assertTrue(t2 > t1)
        clk.observe(Hlc(1000, 4, "z"))
        assertTrue(clk.tick() > Hlc(1000, 4, "z"))
    }

    @Test fun sealedFieldsBindItemFieldAndTime() {
        val s = FieldCrypto.seal(key, "item", "password", "h1", "hunter2")
        assertEquals("hunter2", FieldCrypto.open(key, "item", "password", "h1", s))
        for ((i, f, h) in listOf(Triple("other", "password", "h1"), Triple("item", "username", "h1"), Triple("item", "password", "h2"))) {
            try { FieldCrypto.open(key, i, f, h, s); fail("opened under $i/$f/$h") } catch (e: FieldCrypto.Tampered) {}
        }
        val flipped = s.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        try { FieldCrypto.open(key, "item", "password", "h1", flipped); fail("opened a flipped record") } catch (e: FieldCrypto.Tampered) {}
        val other = SecretKeySpec(ByteArray(32), "AES")
        try { FieldCrypto.open(other, "item", "password", "h1", s); fail("opened with another key") } catch (e: FieldCrypto.Tampered) {}
        assertNotEquals(Base64.getEncoder().encodeToString(s), Base64.getEncoder().encodeToString(FieldCrypto.seal(key, "item", "password", "h1", "hunter2")))
    }

    @Test fun putStoresOnlyChangedFieldsAndKeepsPasswordHistory() {
        val store = MemoryRecordStore()
        val v = Vault(store, key, clock("A"))
        val item = v.put(VaultItem(name = "Example", username = "alice", password = "one", uris = listOf("https://example.com")))
        assertEquals(4, store.records().size)
        v.put(item.copy(password = "two"))
        assertEquals(4, store.records().size)
        v.put(item.copy(password = "three", notes = "n"))
        assertEquals(listOf("two", "one"), v.history(item.id).map { it.value })
        val reopened = Vault(store, key, clock("A", 9_000_000))
        val back = reopened.item(item.id)!!
        assertEquals("three", back.password)
        assertEquals(listOf("https://example.com"), back.uris)
        assertEquals("n", back.notes)
        assertTrue(back.created <= back.updated)
        assertTrue(store.records().none { String(it.sealed).contains("three") })
    }

    @Test fun deleteIsATombstone() {
        val v = Vault(MemoryRecordStore(), key, clock("A"))
        val i = v.put(VaultItem(name = "x", password = "p"))
        v.delete(i.id)
        assertNull(v.item(i.id))
        assertTrue(v.items().isEmpty())
    }

    @Test fun mergeIsLastWriterWinsPerFieldAndKeepsLosingPassword() {
        val sa = MemoryRecordStore()
        val a = Vault(sa, key, clock("A", 1_000))
        val base = a.put(VaultItem(name = "Bank", username = "u", password = "p0"))
        val sb = MemoryRecordStore()
        val b = Vault(sb, key, clock("B", 1_000))
        b.merge(a.records())
        assertEquals("p0", b.item(base.id)!!.password)
        // Concurrent edits: A changes the password (earlier), B changes the password later and the username.
        a.put(base.copy(password = "pA"))
        b.put(b.item(base.id)!!.copy(password = "pB", notes = "from B"))
        a.put(a.item(base.id)!!.copy(username = "u2"))
        val ra = a.records()
        val rb = b.records()
        a.merge(rb)
        b.merge(ra)
        val fa = a.item(base.id)!!
        val fb = b.item(base.id)!!
        assertEquals(fa, fb)
        assertEquals("u2", fa.username)
        assertEquals("from B", fa.notes)
        val winner = fa.password
        val loser = if (winner == "pA") "pB" else "pA"
        assertTrue(a.history(base.id).any { it.value == loser })
        assertTrue(b.history(base.id).any { it.value == loser })
        // Merging again changes nothing (idempotent).
        assertEquals(0, a.merge(rb))
        assertEquals(0, b.merge(ra))
    }

    @Test fun mergeRejectsForgedRecords() {
        val v = Vault(MemoryRecordStore(), key, clock("A"))
        val i = v.put(VaultItem(name = "x", password = "p"))
        val forged = Record(i.id, "password", Hlc(Long.MAX_VALUE / 2, 0, "evil").encode(), FieldCrypto.seal(SecretKeySpec(ByteArray(32), "AES"), i.id, "password", "x", "stolen"))
        try { v.merge(listOf(forged)); fail("merged a forged record") } catch (e: FieldCrypto.Tampered) {}
        assertEquals("p", v.item(i.id)!!.password)
    }
}

class MatchingTest {
    private val amazon = VaultItem(name = "Amazon", username = "a", uris = listOf("https://www.amazon.com/ap/signin", "androidapp://com.amazon.mShop.android.shopping"),
        appCerts = mapOf("com.amazon.mShop.android.shopping" to setOf("aa11")))
    private val bank = VaultItem(name = "Bank", uris = listOf("bank.co.uk", "androidapp://com.bank.app"))
    private val ip = VaultItem(name = "Router", uris = listOf("http://192.168.1.1:8080/"))

    @Test fun baseDomains() {
        assertEquals("amazon.com", Matching.baseDomain("www.amazon.com"))
        assertEquals("bank.co.uk", Matching.baseDomain("login.bank.co.uk"))
        assertEquals("192.168.1.1", Matching.baseDomain("192.168.1.1"))
        assertEquals("localhost", Matching.baseDomain("localhost"))
        assertEquals("www.amazon.com", Matching.hostOf("https://user@WWW.Amazon.com:443/x?y#z"))
        assertNull(Matching.hostOf("androidapp://com.x"))
        assertNull(Matching.hostOf("ftp://x.com"))
    }

    @Test fun websitesMatchByBaseDomainOnly() {
        val items = listOf(amazon, bank, ip)
        assertEquals(listOf("Amazon"), Matching.matches(items, Origin.Web("smile.amazon.com", "b")).map { it.item.name })
        assertEquals(listOf("Bank"), Matching.matches(items, Origin.Web("www.bank.co.uk", "b")).map { it.item.name })
        assertTrue(Matching.matches(items, Origin.Web("evil.co.uk", "b")).isEmpty())
        assertTrue(Matching.matches(items, Origin.Web("amazon.com.evil.net", "b")).isEmpty())
        assertTrue(Matching.matches(items, Origin.Web("amazon.co.uk", "b")).isEmpty())
        assertEquals(listOf("Router"), Matching.matches(items, Origin.Web("192.168.1.1", "b")).map { it.item.name })
        assertTrue(Matching.matches(items, Origin.Web("192.168.1.2", "b")).isEmpty())
    }

    @Test fun appsNeedAConfirmedCertificate() {
        val items = listOf(amazon, bank)
        val real = Matching.matches(items, Origin.App("com.amazon.mShop.android.shopping", setOf("aa11")))
        assertEquals(Trust.VERIFIED, real.single().trust)
        val fake = Matching.matches(items, Origin.App("com.amazon.mShop.android.shopping", setOf("ff00")))
        assertTrue(fake.isEmpty())
        val unconfirmed = Matching.matches(items, Origin.App("com.bank.app", setOf("bb22")))
        assertEquals(Trust.UNVERIFIED, unconfirmed.single().trust)
        val confirmed = Matching.remember(bank, Origin.App("com.bank.app", setOf("bb22")))
        assertEquals(Trust.VERIFIED, Matching.appTrust(confirmed, Origin.App("com.bank.app", setOf("bb22"))))
        assertTrue(Matching.matches(items, Origin.App("com.other", setOf("aa11"))).isEmpty())
        val web = Matching.remember(VaultItem(name = "n"), Origin.Web("www.example.com", "b"))
        assertEquals(listOf("https://www.example.com"), web.uris)
        assertEquals(web, Matching.remember(web, Origin.Web("login.example.com", "b")))
    }

    @Test fun browserList() {
        val json = """{"apps":[{"type":"android","info":{"package_name":"org.vibeos.browser","signatures":[{"build":"release","cert_fingerprint_sha256":"AB:CD"}]}}]}"""
        val l = BrowserList(json)
        assertTrue(l.isVerifiedBrowser("org.vibeos.browser", setOf("abcd")))
        assertFalse(l.isVerifiedBrowser("org.vibeos.browser", setOf("abce")))
        assertFalse(l.isVerifiedBrowser("com.evil", setOf("abcd")))
    }
}

class GeneratorTest {
    @Test fun passwordRules() {
        repeat(200) {
            val p = Generator.password(Generator.PasswordOptions(length = 14, special = true, avoidAmbiguous = true, minNumbers = 2, minSpecial = 3))
            assertEquals(14, p.length)
            assertTrue(p.any { it.isUpperCase() } && p.any { it.isLowerCase() })
            assertTrue(p.count { it.isDigit() } >= 2)
            assertTrue(p.count { it in "!@#$%^&*" } >= 3)
            assertTrue(p.none { it in "IOl01" })
        }
        val digits = Generator.password(Generator.PasswordOptions(length = 5, upper = false, lower = false))
        assertTrue(digits.all { it.isDigit() })
        try { Generator.password(Generator.PasswordOptions(upper = false, lower = false, numbers = false)); fail() } catch (e: IllegalArgumentException) {}
        try { Generator.password(Generator.PasswordOptions(length = 4)); fail() } catch (e: IllegalArgumentException) {}
    }

    @Test fun passphraseRules() {
        val words = listOf("alpha", "bravo", "char-lie", "delta")
        repeat(50) {
            val p = Generator.passphrase(Generator.PassphraseOptions(words = 4, separator = "_", capitalize = true, includeNumber = true), words)
            val parts = p.split("_")
            assertEquals(4, parts.size)
            assertTrue(parts.all { it[0].isUpperCase() })
            assertEquals(1, p.count { it.isDigit() })
            assertFalse(p.contains("Char"))
        }
    }
}

class FieldParserTest {
    private val TEXT = 0x1
    private val PASSWORD = 0x81
    private val WEB_EMAIL = 0xd1
    private val NUMBER = 0x2

    private fun n(id: Int, type: Int = TEXT, hints: List<String> = emptyList(), idEntry: String? = null, hint: String? = null,
        html: Map<String, String>? = null) =
        FieldNode(id, isTextField = html == null, inputType = type, autofillHints = hints, idEntry = idEntry, hint = hint,
            htmlTag = if (html != null) "input" else null, htmlAttributes = html.orEmpty())

    private fun kinds(vararg nodes: FieldNode<Int>) = FieldParser.classify(nodes.toList()).associate { it.node.id to it.kind }

    @Test fun nativeLogin() {
        assertEquals(mapOf(1 to FieldKind.USERNAME, 2 to FieldKind.PASSWORD), kinds(n(1, WEB_EMAIL), n(2, PASSWORD)))
        assertEquals(mapOf(1 to FieldKind.USERNAME, 2 to FieldKind.PASSWORD), kinds(n(1, idEntry = "login_username"), n(2, PASSWORD)))
    }

    @Test fun usernameBeforePasswordWhenNothingElseSays() {
        assertEquals(mapOf(2 to FieldKind.USERNAME, 3 to FieldKind.PASSWORD), kinds(n(1, idEntry = "title"), n(2), n(3, PASSWORD)))
        assertEquals(mapOf(2 to FieldKind.PASSWORD), kinds(n(1, idEntry = "search_box"), n(2, PASSWORD)))
    }

    @Test fun declaredHintsWin() {
        assertEquals(mapOf(1 to FieldKind.NEW_PASSWORD), kinds(n(1, PASSWORD, hints = listOf("newPassword"))))
        assertEquals(mapOf(1 to FieldKind.OTP), kinds(n(1, NUMBER, hints = listOf("2faAppOTPCode"))))
        assertEquals(mapOf(1 to FieldKind.OTP), kinds(n(1, NUMBER, hints = listOf("smsOTPCode3"))))
        assertEquals(mapOf(1 to FieldKind.OTP), kinds(n(1, NUMBER, hints = listOf("one-time-code"))))
    }

    @Test fun webFields() {
        val k = kinds(
            n(1, html = mapOf("type" to "email", "name" to "email")),
            n(2, html = mapOf("type" to "password", "name" to "pass")),
            n(3, html = mapOf("type" to "submit", "name" to "password_submit")),
            n(4, html = mapOf("type" to "text", "name" to "q", "id" to "search")),
        )
        assertEquals(mapOf(1 to FieldKind.USERNAME, 2 to FieldKind.PASSWORD), k)
        assertEquals(mapOf(1 to FieldKind.OTP), kinds(n(1, html = mapOf("type" to "text", "autocomplete" to "one-time-code"))))
        assertEquals(mapOf(1 to FieldKind.NEW_PASSWORD), kinds(n(1, html = mapOf("type" to "password", "autocomplete" to "new-password"))))
    }

    @Test fun codeFieldsByName() {
        assertEquals(FieldKind.OTP, FieldParser.kindOf(n(1, NUMBER, idEntry = "otpCode")))
        assertEquals(FieldKind.OTP, FieldParser.kindOf(n(1, html = mapOf("type" to "tel", "name" to "mfa_token"))))
        assertEquals(FieldKind.OTP, FieldParser.kindOf(n(1, hint = "Verification code")))
        assertEquals(null, FieldParser.kindOf(n(1, idEntry = "hotpink")))
        assertEquals(null, FieldParser.kindOf(n(1, idEntry = "promo_code")))
    }

    @Test fun wordSplit() {
        assertEquals(listOf("otp", "code"), FieldParser.words("otpCode"))
        assertEquals(listOf("two", "fa", "2fa"), FieldParser.words("two-fa_2fa"))
    }
}
