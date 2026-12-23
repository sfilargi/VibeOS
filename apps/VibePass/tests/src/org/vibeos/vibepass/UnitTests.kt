// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.ctap.AuthenticatorInfo
import org.vibeos.vibepass.ctap.ClientPin
import org.vibeos.vibepass.ctap.PinUvAuthProtocol
import org.vibeos.vibepass.nfc.NfcFramer
import org.vibeos.vibepass.nfc.TagGoneException
import org.vibeos.vibepass.nfc.guardTag
import org.vibeos.vibepass.provider.AssetLinks
import org.vibeos.vibepass.provider.CallerVerifier
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.hex
import org.vibeos.vibepass.webauthn.AuthData
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.ResidentKey
import org.vibeos.vibepass.webauthn.ResponseJson
import org.vibeos.vibepass.webauthn.UserVerification
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec

/*
 * Vectors below copied from python-fido2 tests/test_ctap2.py (ref/src/python-fido2 @ 9d5991d6):
 *
 * Copyright (c) 2013 Yubico AB
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are permitted provided that the
 * following conditions are met:
 *
 *   1. Redistributions of source code must retain the above copyright notice, this list of conditions and the
 *      following disclaimer.
 *
 *   2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the
 *      following disclaimer in the documentation and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
 * INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
object PyFido2Vectors {
    val INFO = hex("a60182665532465f5632684649444f5f325f3002826375766d6b686d61632d7365637265740350f8a011f38c0a4d15800617111f9edc7d04a462726bf5627570f564706c6174f469636c69656e7450696ef4051904b0068101")
    val AUTH_DATA_MC = hex("0021F5FC0B85CD22E60623BCD7D1CA48948909249B4776EB515154E57B66AE12410000001CF8A011F38C0A4D15800617111F9EDC7D0040FE3AAC036D14C1E1C65518B698DD1DA8F596BC33E11072813466C6BF3845691509B80FB76D59309B8D39E0A93452688F6CA3A39A76F3FC52744FB73948B15783A5010203262001215820643566C206DD00227005FA5DE69320616CA268043A38F08BDE2E9DC45A5CAFAF225820171353B2932434703726AAE579FA6542432861FE591E481EA22D63997E1A5290")
    val EC_PRIV = BigInteger("7452E599FEE739D8A653F6A507343D12D382249108A651402520B72F24FE7684", 16)
    val EC_PUB_X = hex("44D78D7989B97E62EA993496C9EF6E8FD58B8B00715F9A89153DDD9C4657E47F")
    val EC_PUB_Y = hex("EC802EE7D22BD4E100F12E48537EB4E7E96ED3A47A0A3BD5F5EEAB65001664F9")
    val DEV_PUB_X = hex("0501D5BC78DA9252560A26CB08FCC60CBE0B6D3B8E1D1FCEE514FAC0AF675168")
    val DEV_PUB_Y = hex("D551B3ED46F665731F95B4532939C25D91DB7EB844BD96D4ABD4083785F8DF47")
    val SHARED = hex("c42a039d548100dfba521e487debcbbb8b66bb7496f8b1862a7a395ed83e1a1c")
    val TOKEN_ENC = hex("7A9F98E31B77BE90F9C64D12E9635040")
    val TOKEN = hex("aff12c6dcfbf9df52f7a09211e8865cd")
    val PIN_HASH_ENC = hex("afe8327ce416da8ee3d057589c2ce1a9")
}

class CborTest {
    @Test fun decodesGetInfoVector() {
        val info = AuthenticatorInfo(Cbor.decode(PyFido2Vectors.INFO) as Map<*, *>)
        assertEquals(listOf("U2F_V2", "FIDO_2_0"), info.versions)
        assertEquals(listOf("uvm", "hmac-secret"), info.extensions)
        assertEquals(1200, info.maxMsgSize)
        assertEquals(listOf(1), info.pinUvAuthProtocols)
        assertTrue(info.rk)
        assertEquals(false, info.clientPin)
        assertEquals(1, info.pinProtocol)
    }

    @Test fun canonicalReencodeOfVector() {
        // The python-fido2 getInfo vector is canonical: decode → encode must reproduce it byte for byte.
        assertArrayEquals(PyFido2Vectors.INFO, Cbor.encode(Cbor.decode(PyFido2Vectors.INFO)))
    }

    @Test fun canonicalKeyOrder() {
        // CTAP 2.3 §8: ints before strings; shorter encodings first; then bytewise.
        val enc = Cbor.encode(mapOf("b" to 1, "aa" to 2, 10 to 3, -1 to 4, 1 to 5, 256 to 6))
        val keys = (Cbor.decode(enc) as Map<*, *>).keys.toList()
        assertEquals(listOf(1L, 10L, 256L, -1L, "b", "aa"), keys)
    }

    @Test fun shortestIntegers() {
        assertArrayEquals(hex("17"), Cbor.encode(23))
        assertArrayEquals(hex("1818"), Cbor.encode(24))
        assertArrayEquals(hex("1901f4"), Cbor.encode(500))
        assertArrayEquals(hex("3818"), Cbor.encode(-25))
        assertArrayEquals(hex("390100"), Cbor.encode(-257))
    }

    @Test fun specMakeCredentialSampleRoundTrips() {
        // CTAP 2.3 §11.3.6 sample authenticatorMakeCredential request (command byte 01 + canonical CBOR).
        val sample = hex("01A8015820687134968222EC17202E42505F8ED2B16AE22F16BB05B88C25DB9E602645F14102A262696469746573742E63746170646E616D6569746573742E6374617003A362696458202B6689BB18F4169F069FBCDF50CB6EA3C60A861B9A7B63946983E0B577B78C70646E616D6571746573746374617040637461702E636F6D6B646973706C61794E616D65695465737420437461700483A263616C672664747970656A7075626C69632D6B6579A263616C6739010064747970656A7075626C69632D6B6579A263616C67382464747970656A7075626C69632D6B657906A16B686D61632D736563726574F507A162726BF50850FC43AAA411D948CC6C37068B8DA1D5080901")
        val body = sample.copyOfRange(1, sample.size)
        assertArrayEquals(body, Cbor.encode(Cbor.decode(body)))
    }

    @Test(expected = Cbor.CborException::class) fun rejectsIndefiniteLength() { Cbor.decode(hex("5f4101ff")) }
    @Test(expected = Cbor.CborException::class) fun rejectsTruncated() { Cbor.decode(hex("5820aabb")) }
    @Test(expected = Cbor.CborException::class) fun rejectsDuplicateKeys() { Cbor.decode(hex("a201010102")) }
}

class AuthDataTest {
    @Test fun parsesMakeCredentialAuthData() {
        val ad = AuthData(PyFido2Vectors.AUTH_DATA_MC)
        assertEquals(0x41, ad.flags)
        assertEquals(28L, ad.signCount)
        assertEquals(64, ad.credentialId!!.size)
        assertEquals(Cose.ES256, Cose.algorithm(ad.coseKey!!))
        val spki = Cose.spki(ad.coseKey!!)!!
        val pub = KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(spki)) as ECPublicKey
        assertEquals(BigInteger("643566C206DD00227005FA5DE69320616CA268043A38F08BDE2E9DC45A5CAFAF", 16), pub.w.affineX)
        assertArrayEquals(spki, pub.encoded) // our SPKI = JCA's canonical encoding
    }

    @Test fun parsesExtensionsFlag() {
        // authData with ED flag and {"credProtect": 2} extension map.
        val ext = Cbor.encode(mapOf("credProtect" to 2))
        val raw = ByteArray(32) + byteArrayOf(0x81.toByte(), 0, 0, 0, 1) + ext
        val ad = AuthData(raw)
        assertEquals(2L, ad.extensions!!["credProtect"])
    }

    @Test fun rsaSpkiMatchesJca() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pub = kp.public as java.security.interfaces.RSAPublicKey
        fun unsigned(b: BigInteger) = b.toByteArray().let { if (it[0].toInt() == 0) it.copyOfRange(1, it.size) else it }
        val cose = mapOf(1L to 3L, 3L to Cose.RS256, -1L to unsigned(pub.modulus), -2L to unsigned(pub.publicExponent))
        assertArrayEquals(pub.encoded, Cose.spki(cose))
    }
}

class PinProtocolTest {
    private fun fixedKeyPair(): KeyPair {
        val params = (KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public as ECPublicKey).params
        val kf = KeyFactory.getInstance("EC")
        val priv = kf.generatePrivate(ECPrivateKeySpec(PyFido2Vectors.EC_PRIV, params))
        val pub = kf.generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, PyFido2Vectors.EC_PUB_X), BigInteger(1, PyFido2Vectors.EC_PUB_Y)), params))
        return KeyPair(pub, priv)
    }

    @Test fun protocol1_sharedSecretVector() {
        val p = PinUvAuthProtocol.V1
        val saved = p.keyPairProvider
        try {
            p.keyPairProvider = { fixedKeyPair() }
            val (platform, shared) = p.encapsulate(mapOf(1L to 2L, 3L to -25L, -1L to 1L, -2L to PyFido2Vectors.DEV_PUB_X, -3L to PyFido2Vectors.DEV_PUB_Y))
            assertArrayEquals(PyFido2Vectors.SHARED, shared)
            assertArrayEquals(PyFido2Vectors.EC_PUB_X, platform[-2] as ByteArray)
            assertArrayEquals(PyFido2Vectors.EC_PUB_Y, platform[-3] as ByteArray)
        } finally {
            p.keyPairProvider = saved
        }
    }

    @Test fun protocol1_pinHashEncAndTokenVectors() {
        val p = PinUvAuthProtocol.V1
        assertArrayEquals(PyFido2Vectors.PIN_HASH_ENC, p.encrypt(PyFido2Vectors.SHARED, ClientPin.pinHash("1234")))
        assertArrayEquals(PyFido2Vectors.TOKEN, p.decrypt(PyFido2Vectors.SHARED, PyFido2Vectors.TOKEN_ENC))
        assertEquals(16, p.authenticate(PyFido2Vectors.TOKEN, ByteArray(32)).size)
    }

    @Test fun hkdf_rfc5869_testCase1() {
        // RFC 5869 A.1: IKM = 22×0x0b, salt = 000102…0c, info = f0…f9; OKM first 32 bytes.
        val okm = PinUvAuthProtocol.hkdf(hex("000102030405060708090a0b0c"), ByteArray(22) { 0x0b }, hex("f0f1f2f3f4f5f6f7f8f9"))
        assertArrayEquals(hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"), okm)
    }

    @Test fun protocol2_roundTripAndMacLength() {
        val p = PinUvAuthProtocol.V2
        val shared = p.kdf(ByteArray(32) { 5 })
        assertEquals(64, shared.size)
        val ct = p.encrypt(shared, ByteArray(16) { 1 })
        assertEquals(32, ct.size) // IV || one block
        assertArrayEquals(ByteArray(16) { 1 }, p.decrypt(shared, ct))
        assertEquals(32, p.authenticate(ByteArray(32), ByteArray(32)).size)
    }

    @Test fun pinNormalisationAndLength() {
        // "é" as e + combining acute (NFD) and as U+00E9 (NFC) hash the same (CTAP 2.3 §6.5.1).
        assertArrayEquals(ClientPin.pinHash("café"), ClientPin.pinHash("café"))
        assertFalse(ClientPin.pinAcceptable("123"))
        assertTrue(ClientPin.pinAcceptable("1234"))
        assertFalse(ClientPin.pinAcceptable("x".repeat(64)))
    }
}

class FramerTest {
    private class Recorder(val replies: ArrayDeque<ByteArray>) : org.vibeos.vibepass.nfc.ApduIo {
        val sent = mutableListOf<ByteArray>()
        override fun transceive(apdu: ByteArray): ByteArray { sent += apdu; return replies.removeFirst() }
    }

    @Test fun selectIsShortWithLe() {
        val r = Recorder(ArrayDeque(listOf("FIDO_2_0".toByteArray() + hex("9000"))))
        assertEquals("FIDO_2_0", String(NfcFramer(r, false, 261).select()))
        assertArrayEquals(hex("00A4040008A0000006472F000100"), r.sent[0])
    }

    @Test fun getResponseWith6100MeansMore() {
        // SW 6100 = 256 more bytes (fixes microG's "> 0x6100" check).
        val r = Recorder(ArrayDeque(listOf(hex("00") + hex("6100"), ByteArray(256) + hex("6105"), ByteArray(5) + hex("9000"))))
        val resp = NfcFramer(r, false, 261).ctap(hex("04"))
        assertEquals(1 + 256 + 5, resp.size)
        assertArrayEquals(hex("00C0000000"), r.sent[1])
        assertArrayEquals(hex("00C0000005"), r.sent[2])
    }

    @Test fun ctapMessageUsesP1x80() {
        val r = Recorder(ArrayDeque(listOf(hex("00") + hex("9000"))))
        NfcFramer(r, false, 261).ctap(hex("04"))
        assertArrayEquals(hex("8010800001" + "04" + "00"), r.sent[0])
    }

    @Test fun extendedWhenSupported() {
        val r = Recorder(ArrayDeque(listOf(hex("00") + hex("9000"))))
        NfcFramer(r, true, 1000).ctap(ByteArray(300))
        assertEquals(4 + 3 + 300 + 2, r.sent[0].size)
        assertEquals(0, r.sent[0][4].toInt())
    }

    @Test fun guardTagMapsRemovedTagToIoException() {
        for (ex in listOf(SecurityException("out of date"), IllegalStateException("Call connect() first!"))) {
            try { guardTag { throw ex }.transceive(ByteArray(1)); fail("expected TagGoneException") } catch (e: TagGoneException) {
                assertSame(ex, e.cause)
            }
        }
        try { guardTag { throw java.io.IOException("x") }.transceive(ByteArray(1)); fail() } catch (e: java.io.IOException) {
            assertFalse(e is TagGoneException)
        }
        assertArrayEquals(hex("9000"), guardTag { hex("9000") }.transceive(ByteArray(1)))
    }

    @Test fun deselectSwallowsEverything() {
        NfcFramer({ throw SecurityException("out of date") }, false, 261).deselect()
    }

    @Test fun chainedBlocksCarryLeOnlyOnLast() {
        val r = Recorder(ArrayDeque(listOf(hex("9000"), hex("00") + hex("9000"))))
        NfcFramer(r, false, 261).ctap(ByteArray(300))
        assertEquals(0x90, r.sent[0][0].toInt() and 0xFF)
        assertEquals(5 + 255, r.sent[0].size)          // no Le on the first block
        assertEquals(5 + 45 + 1, r.sent[1].size)       // Le = 00 on the last block
    }

    @Test fun cancelDuringKeepAlive() {
        val r = Recorder(ArrayDeque(listOf(hex("01") + hex("9100"), hex("2D") + hex("9000"))))
        val f = NfcFramer(r, false, 261, sleeper = {})
        f.cancelRequested = true
        assertArrayEquals(hex("2D"), f.ctap(hex("01")))
        assertArrayEquals(hex("8011110000"), r.sent[1])
    }
}

class OptionsTest {
    private fun create(sel: JSONObject?) = CreateOptions(JSONObject()
        .put("rp", JSONObject().put("id", "example.com"))
        .put("user", JSONObject().put("id", "AQ").put("name", "a"))
        .put("challenge", "AAAA")
        .apply { sel?.let { put("authenticatorSelection", it) } })

    @Test fun residentKeyDefaults() {
        // WebAuthn L3 §5.4.4: absent residentKey → requireResidentKey decides; absent selection → discouraged.
        assertEquals(ResidentKey.DISCOURAGED, create(null).residentKey)
        assertEquals(ResidentKey.REQUIRED, create(JSONObject().put("requireResidentKey", true)).residentKey)
        assertEquals(ResidentKey.PREFERRED, create(JSONObject().put("residentKey", "preferred")).residentKey)
        assertEquals(UserVerification.PREFERRED, create(null).userVerification)
        assertEquals(listOf(Cose.ES256, Cose.RS256), create(null).algorithms)
        assertEquals("none", create(null).attestation)
    }

    @Test fun assertionJsonOmitsNullUserHandleAndPadding() {
        val o = JSONObject(ResponseJson.assertion(ByteArray(5) { 1 }, ByteArray(37), ByteArray(70), null, null, JSONObject()))
        assertFalse(o.getJSONObject("response").has("userHandle"))
        assertFalse(o.toString().contains("="))
        assertEquals("AQEBAQE", o.getString("id"))
        assertTrue(o.has("clientExtensionResults"))
    }

    @Test fun base64urlAcceptsPadding() {
        assertArrayEquals(byteArrayOf(1), B64.dec("AQ=="))
        assertArrayEquals(byteArrayOf(1), B64.dec("AQ"))
    }

    @Test fun hostOfOrigin() {
        assertEquals("example.com", CallerVerifier.hostOf("https://example.com"))
        assertNull(CallerVerifier.hostOf("http://example.com"))
    }

    @Test fun rpIdMustMatchOrigin() {
        assertTrue(CallerVerifier.rpIdAllowedForOrigin("example.com", "https://example.com"))
        assertTrue(CallerVerifier.rpIdAllowedForOrigin("example.com", "https://login.example.com"))
        assertFalse(CallerVerifier.rpIdAllowedForOrigin("bank.com", "https://evil.com"))
        assertFalse(CallerVerifier.rpIdAllowedForOrigin("ample.com", "https://example.com"))
        assertFalse(CallerVerifier.rpIdAllowedForOrigin("com", "https://example.com"))
        assertFalse(CallerVerifier.rpIdAllowedForOrigin("example.com", "http://example.com"))
    }
}

class AssetLinksTest {
    private val cert = ByteArray(32) { it.toByte() }
    private val fp = cert.joinToString(":") { "%02X".format(it) }

    private fun statement(relation: String, pkg: String, fingerprint: String) =
        """[{"relation":["$relation"],"target":{"namespace":"android_app","package_name":"$pkg","sha256_cert_fingerprints":["$fingerprint"]}}]"""

    @Test fun matchesLoginCredsAndAllUrls() {
        assertTrue(AssetLinks.matches(statement("delegate_permission/common.get_login_creds", "com.example", fp), "com.example", cert))
        assertTrue(AssetLinks.matches(statement("delegate_permission/common.handle_all_urls", "com.example", fp.lowercase()), "com.example", cert))
    }

    @Test fun rejectsWrongPackageCertOrRelation() {
        assertFalse(AssetLinks.matches(statement("delegate_permission/common.get_login_creds", "com.evil", fp), "com.example", cert))
        assertFalse(AssetLinks.matches(statement("delegate_permission/common.get_login_creds", "com.example", fp.replace("00", "FF")), "com.example", cert))
        assertFalse(AssetLinks.matches(statement("delegate_permission/common.share_location", "com.example", fp), "com.example", cert))
        assertFalse(AssetLinks.matches("not json", "com.example", cert))
    }
}
