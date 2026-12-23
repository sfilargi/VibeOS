// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.nfc

import java.io.ByteArrayOutputStream
import java.io.IOException

/** One APDU exchange. Implemented by [NfcTransport] over IsoDep and by test fakes. */
fun interface ApduIo {
    @Throws(IOException::class)
    fun transceive(apdu: ByteArray): ByteArray
}

/**
 * The key left the NFC field. Android reports a removed tag not only as `TagLostException` but, once the presence
 * check has noticed the removal, as `SecurityException("Tag … is out of date")` (AOSP packages/modules/Nfc:
 * NfcService.java `onTagDisconnected()` sets `mCookieUpToDate = -1`; Tag.java `getTagService()` L369–387 then throws;
 * BasicTagTechnology.java `transceive()` L145–160 goes through it), or `IllegalStateException` from `checkConnected()`.
 */
class TagGoneException(cause: Throwable) : IOException("security key removed", cause)

/** Maps the runtime exceptions Android uses for a removed tag to [TagGoneException] (an [IOException]). */
fun guardTag(io: ApduIo): ApduIo = ApduIo { apdu ->
    try {
        io.transceive(apdu)
    } catch (e: SecurityException) {
        throw TagGoneException(e)
    } catch (e: IllegalStateException) {
        throw TagGoneException(e)
    }
}

class ApduException(val sw: Int) : IOException("APDU status 0x%04X".format(sw))

class FramingException(message: String) : IOException(message)

/** Data and status word of a complete (reassembled) response. */
class ApduResponse(val data: ByteArray, val sw: Int)

/**
 * ISO 7816-4 / CTAP NFC framing (CTAP 2.3 §11.3, ref/specs/ctap-2.3-ps-20260226.html `#nfc`):
 *  - short APDUs with ISO command chaining when a command exceeds 255 bytes and extended APDUs are unavailable
 *    (`#nfc-fragmentation`), extended APDUs when the reader supports them and they fit;
 *  - response chaining `61xx` → GET RESPONSE `00 C0 00 00 xx`;
 *  - NFCCTAP_MSG with P1 = 0x80 and NFCCTAP_GETRESPONSE polling on SW `9100` (`#nfc-ctap-msg`, `#nfc-ctap-response`).
 *
 * @param extendedSupported `IsoDep.isExtendedLengthApduSupported()`
 * @param maxTransceive `IsoDep.getMaxTransceiveLength()`
 */
class NfcFramer(
    private val io: ApduIo,
    private val extendedSupported: Boolean,
    private val maxTransceive: Int,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
) {
    /** Set from another thread to cancel a CTAP command that is waiting in keep-alive. */
    @Volatile
    var cancelRequested = false

    /** Called with the keep-alive status byte (1 = processing, 2 = user presence needed). */
    var onKeepAlive: ((Int) -> Unit)? = null

    /** Whether the key accepted P1 = 0x80 on NFCCTAP_MSG; cleared after a P1 rejection. */
    private var useGetResponseP1 = true

    /**
     * SELECT the FIDO applet. Short APDU with Le = 00 so that keys without extended-length SELECT work
     * (Authnkey NfcTransport.kt L206–211, README L11). Returns the reply data ("U2F_V2" / "FIDO_2_0").
     */
    fun select(): ByteArray {
        val r = exchange(0x00, 0xA4, 0x04, 0x00, FIDO_AID)
        if (r.sw != SW_OK) throw ApduException(r.sw)
        return r.data
    }

    /** Sends one CTAP2 message (command byte || CBOR) with NFCCTAP_MSG; returns the CTAP response (status || CBOR). */
    fun ctap(message: ByteArray): ByteArray {
        var r = exchange(0x80, 0x10, if (useGetResponseP1) 0x80 else 0x00, 0x00, message)
        if (useGetResponseP1 && (r.sw == SW_INCORRECT_P1P2 || r.sw == SW_WRONG_P1P2)) {
            // Own robustness choice: a key that rejects P1 = 0x80 is asked again without keep-alive support.
            useGetResponseP1 = false
            r = exchange(0x80, 0x10, 0x00, 0x00, message)
        }
        var polls = 0
        while (r.sw == SW_KEEPALIVE) {
            val status = if (r.data.isNotEmpty()) r.data[0].toInt() and 0xFF else 0
            onKeepAlive?.invoke(status)
            if (++polls > MAX_POLLS) throw FramingException("keep-alive did not end")
            sleeper(POLL_INTERVAL_MS)
            val p1 = if (cancelRequested) 0x11 else 0x00
            r = exchange(0x80, 0x11, p1, 0x00, ByteArray(0))
        }
        if (r.sw != SW_OK) throw ApduException(r.sw)
        if (r.data.isEmpty()) throw FramingException("empty CTAP response")
        return r.data
    }

    /** Deselect (NFCCTAP_CONTROL, end CTAP_MSG): `80 12 01 00` (CTAP 2.3 `#nfc-applet-deselect`). Errors ignored. */
    fun deselect() {
        // Cleanup only: the key may be gone; nothing may escape from here.
        try { io.transceive(byteArrayOf(0x80.toByte(), 0x12, 0x01, 0x00)) } catch (_: Exception) {}
    }

    /**
     * Sends a command APDU and reassembles the response. Short encoding when the data fits in 255 bytes, extended when
     * supported and it fits the reader's limit, ISO command chaining otherwise. Le requests the maximum.
     */
    fun exchange(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray): ApduResponse {
        val first: ByteArray = when {
            data.size <= SHORT_MAX -> io.transceive(shortApdu(cla, ins, p1, p2, data))
            extendedSupported && data.size + 9 <= maxTransceive -> io.transceive(extendedApdu(cla, ins, p1, p2, data))
            else -> sendChained(cla, ins, p1, p2, data)
        }
        return collect(first)
    }

    private fun sendChained(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray): ByteArray {
        var off = 0
        while (true) {
            val n = minOf(SHORT_MAX, data.size - off)
            val last = off + n == data.size
            val chunk = data.copyOfRange(off, off + n)
            // Le only on the last block (CTAP 2.3 §11.3.6 example: "90 10 00 00 F0 <data>").
            val resp = io.transceive(shortApdu(if (last) cla else cla or 0x10, ins, p1, p2, chunk, withLe = last))
            if (last) return resp
            if (resp.size < 2) throw FramingException("no status word")
            val sw = sw(resp)
            if (sw != SW_OK) return resp // e.g. 6884 chaining not supported: surfaced to the caller
            off += n
        }
    }

    private fun collect(first: ByteArray): ApduResponse {
        val out = ByteArrayOutputStream()
        var resp = first
        var rounds = 0
        while (true) {
            if (resp.size < 2) throw FramingException("response of ${resp.size} bytes has no status word")
            val sw = sw(resp)
            out.write(resp, 0, resp.size - 2)
            if (out.size() > MAX_RESPONSE) throw FramingException("response too large")
            if ((sw and 0xFF00) != SW1_MORE_DATA) return ApduResponse(out.toByteArray(), sw)
            if (++rounds > MAX_GET_RESPONSE) throw FramingException("too many GET RESPONSE rounds")
            resp = io.transceive(byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, (sw and 0xFF).toByte()))
        }
    }

    companion object {
        val FIDO_AID = byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x06, 0x47, 0x2F, 0x00, 0x01)
        const val SW_OK = 0x9000
        const val SW_KEEPALIVE = 0x9100
        const val SW1_MORE_DATA = 0x6100
        const val SW_INCORRECT_P1P2 = 0x6A86
        const val SW_WRONG_P1P2 = 0x6B00
        const val SW_CONDITIONS_NOT_SATISFIED = 0x6985
        const val SW_WRONG_DATA = 0x6A80
        const val SW_FILE_NOT_FOUND = 0x6A82
        const val SW_INS_NOT_SUPPORTED = 0x6D00
        const val SW_CLA_NOT_SUPPORTED = 0x6E00
        const val SHORT_MAX = 255
        const val MAX_RESPONSE = 0x10000
        const val MAX_GET_RESPONSE = 512
        const val POLL_INTERVAL_MS = 50L
        /** 50 ms × 1200 = 60 s upper bound on one CTAP operation. */
        const val MAX_POLLS = 1200

        fun sw(resp: ByteArray): Int =
            ((resp[resp.size - 2].toInt() and 0xFF) shl 8) or (resp[resp.size - 1].toInt() and 0xFF)

        /** Short APDU: header, Lc (if data), data, Le = 00 (256) unless [withLe] is false. */
        fun shortApdu(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray, withLe: Boolean = true): ByteArray {
            require(data.size <= SHORT_MAX)
            val out = ByteArrayOutputStream()
            out.write(cla); out.write(ins); out.write(p1); out.write(p2)
            if (data.isNotEmpty()) { out.write(data.size); out.write(data) }
            if (withLe) out.write(0x00)
            return out.toByteArray()
        }

        /** Extended APDU: header, 00 Lc(2), data, Le = 00 00 (65536). */
        fun extendedApdu(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray): ByteArray {
            require(data.size in 1..0xFFFF)
            val out = ByteArrayOutputStream()
            out.write(cla); out.write(ins); out.write(p1); out.write(p2)
            out.write(0x00); out.write(data.size shr 8); out.write(data.size and 0xFF)
            out.write(data)
            out.write(0x00); out.write(0x00)
            return out.toByteArray()
        }
    }
}
