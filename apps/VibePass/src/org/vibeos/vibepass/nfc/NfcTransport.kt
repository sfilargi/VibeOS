// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.nfc

import android.nfc.Tag
import android.nfc.tech.IsoDep
import java.io.IOException

/**
 * IsoDep connection to a FIDO key. `IsoDep.connect()` / `transceive()` block: call from a background thread
 * (https://developer.android.com/reference/android/nfc/tech/IsoDep).
 */
class NfcTransport private constructor(private val isoDep: IsoDep) : AutoCloseable {

    val framer = NfcFramer(
        io = guardTag { apdu -> isoDep.transceive(apdu) },
        extendedSupported = isoDep.isExtendedLengthApduSupported,
        maxTransceive = isoDep.maxTransceiveLength,
    )

    /** Reply data of SELECT ("U2F_V2" or "FIDO_2_0"). */
    lateinit var selectReply: ByteArray
        private set

    override fun close() {
        try { isoDep.close() } catch (_: Exception) {}
    }

    companion object {
        /** 5 s per APDU, as Authnkey NfcTransport.kt L232 and microG CtapNfcConnection.kt L85. */
        const val TIMEOUT_MS = 5000

        class NotFidoException : IOException("not a FIDO key (no IsoDep or no FIDO applet)")

        @Throws(IOException::class)
        fun open(tag: Tag): NfcTransport {
            val isoDep = IsoDep.get(tag) ?: throw NotFidoException()
            try {
                isoDep.connect()
                isoDep.timeout = TIMEOUT_MS
            } catch (e: SecurityException) {
                throw TagGoneException(e) // removed between discovery and connect
            } catch (e: IllegalStateException) {
                throw TagGoneException(e)
            }
            val t = NfcTransport(isoDep)
            try {
                t.selectReply = t.framer.select()
            } catch (e: ApduException) {
                t.close()
                throw if (e.sw == NfcFramer.SW_FILE_NOT_FOUND) NotFidoException() else e
            } catch (e: IOException) {
                t.close()
                throw e
            }
            return t
        }
    }
}
