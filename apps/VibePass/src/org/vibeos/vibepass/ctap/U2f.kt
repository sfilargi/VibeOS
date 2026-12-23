// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ctap

import org.vibeos.vibepass.nfc.ApduException
import org.vibeos.vibepass.nfc.ApduResponse
import org.vibeos.vibepass.nfc.FramingException
import org.vibeos.vibepass.nfc.NfcFramer
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.cbor.Cbor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * CTAP1 / U2F raw messages over NFC (U2F raw message formats v1.2 §4–5, U2F NFC v1.2) and their mapping to WebAuthn
 * structures (CTAP 2.3 §10.2 / §10.3 `#u2f-interoperability`; python-fido2 webauthn.py L320–341, ctap2/base.py L199–218).
 */
class U2fClient(private val exchange: (cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray) -> ApduResponse) {

    constructor(framer: NfcFramer) : this(framer::exchange)

    class RegisterResult(val publicKey: ByteArray, val keyHandle: ByteArray, val certificate: ByteArray, val signature: ByteArray)
    class SignResult(val userPresence: Int, val counter: Long, val signature: ByteArray)

    private fun call(ins: Int, p1: Int, data: ByteArray): ByteArray {
        // Over NFC the tap is user presence; a key that still answers 6985 gets a few retries.
        repeat(MAX_UP_RETRIES) {
            val r = exchange(0x00, ins, p1, 0x00, data)
            when (r.sw) {
                NfcFramer.SW_OK -> return r.data
                NfcFramer.SW_CONDITIONS_NOT_SATISFIED -> if (p1 == P1_CHECK_ONLY) throw ApduException(r.sw) else Thread.sleep(100)
                else -> throw ApduException(r.sw)
            }
        }
        throw ApduException(NfcFramer.SW_CONDITIONS_NOT_SATISFIED)
    }

    /** U2F_REGISTER: challenge parameter (32) || application parameter (32). */
    fun register(challenge: ByteArray, application: ByteArray): RegisterResult {
        val r = call(INS_REGISTER, 0x00, challenge + application)
        try {
            if (r[0].toInt() != 0x05) throw FramingException("bad U2F register reserved byte")
            val pub = r.copyOfRange(1, 66)
            val khLen = r[66].toInt() and 0xFF
            val kh = r.copyOfRange(67, 67 + khLen)
            val certStart = 67 + khLen
            val certLen = derLength(r, certStart)
            val cert = r.copyOfRange(certStart, certStart + certLen)
            val sig = r.copyOfRange(certStart + certLen, r.size)
            return RegisterResult(pub, kh, cert, sig)
        } catch (e: IndexOutOfBoundsException) {
            throw FramingException("truncated U2F register response")
        }
    }

    /** U2F_AUTHENTICATE with [p1] (0x03 enforce-user-presence-and-sign, 0x07 check-only). */
    fun authenticate(challenge: ByteArray, application: ByteArray, keyHandle: ByteArray, p1: Int = P1_ENFORCE): SignResult {
        val r = call(INS_AUTHENTICATE, p1, challenge + application + byteArrayOf(keyHandle.size.toByte()) + keyHandle)
        if (r.size < 5) throw FramingException("truncated U2F authenticate response")
        val counter = ByteBuffer.wrap(r, 1, 4).int.toLong() and 0xFFFFFFFFL
        return SignResult(r[0].toInt() and 0xFF, counter, r.copyOfRange(5, r.size))
    }

    /** True when the key recognises [keyHandle] for [application] (check-only answers 6985). */
    fun isRegistered(application: ByteArray, keyHandle: ByteArray): Boolean = try {
        authenticate(ByteArray(32), application, keyHandle, P1_CHECK_ONLY)
        true // a key must not sign on check-only; treat success as "known" too
    } catch (e: ApduException) {
        e.sw == NfcFramer.SW_CONDITIONS_NOT_SATISFIED
    }

    companion object {
        const val INS_REGISTER = 0x01
        const val INS_AUTHENTICATE = 0x02
        const val P1_ENFORCE = 0x03
        const val P1_CHECK_ONLY = 0x07
        private const val MAX_UP_RETRIES = 20

        /** Total length (header + content) of the DER element at [off]. */
        fun derLength(b: ByteArray, off: Int): Int {
            val l = b[off + 1].toInt() and 0xFF
            if (l < 0x80) return 2 + l
            val n = l and 0x7F
            if (n == 0 || n > 3) throw FramingException("bad DER length")
            var len = 0
            for (i in 0 until n) len = (len shl 8) or (b[off + 2 + i].toInt() and 0xFF)
            return 2 + n + len
        }

        /** authData for a U2F registration: rpIdHash || 0x41 || counter 0 || AAGUID 0 || L || keyHandle || COSE ES256 (CTAP 2.3 §10.2). */
        fun registrationAuthData(rpIdHash: ByteArray, reg: RegisterResult): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(rpIdHash)
            out.write(0x41)
            out.write(ByteArray(4))
            out.write(ByteArray(16))
            out.write(reg.keyHandle.size shr 8); out.write(reg.keyHandle.size and 0xFF)
            out.write(reg.keyHandle)
            out.write(Cbor.encode(Cose.es256FromUncompressed(reg.publicKey)))
            return out.toByteArray()
        }

        /** attestationObject `{"fmt":"fido-u2f","attStmt":{"sig","x5c"},"authData"}`. */
        fun attestationObject(authData: ByteArray, reg: RegisterResult): ByteArray = Cbor.encode(
            mapOf("fmt" to "fido-u2f", "attStmt" to mapOf("sig" to reg.signature, "x5c" to listOf(reg.certificate)), "authData" to authData)
        )

        /** authData for a U2F assertion: rpIdHash || flags (UP bit copied) || counter (CTAP 2.3 §10.3). */
        fun assertionAuthData(rpIdHash: ByteArray, sign: SignResult): ByteArray =
            rpIdHash + byteArrayOf((sign.userPresence and 0x01).toByte()) + ByteBuffer.allocate(4).putInt(sign.counter.toInt()).array()
    }
}
