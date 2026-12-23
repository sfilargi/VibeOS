// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ctap

import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.cbor.bool
import org.vibeos.vibepass.cbor.bytes
import org.vibeos.vibepass.cbor.int
import org.vibeos.vibepass.cbor.list
import org.vibeos.vibepass.cbor.map
import org.vibeos.vibepass.cbor.str
import java.io.IOException

/** CTAP2 status codes (CTAP 2.3 §8.2 `#error-responses`). */
object CtapStatus {
    const val OK = 0x00
    const val INVALID_COMMAND = 0x01
    const val INVALID_PARAMETER = 0x02
    const val INVALID_LENGTH = 0x03
    const val CBOR_UNEXPECTED_TYPE = 0x11
    const val INVALID_CBOR = 0x12
    const val MISSING_PARAMETER = 0x14
    const val CREDENTIAL_EXCLUDED = 0x19
    const val UNSUPPORTED_ALGORITHM = 0x26
    const val OPERATION_DENIED = 0x27
    const val UNSUPPORTED_OPTION = 0x2B
    const val INVALID_OPTION = 0x2C
    const val KEEPALIVE_CANCEL = 0x2D
    const val NO_CREDENTIALS = 0x2E
    const val USER_ACTION_TIMEOUT = 0x2F
    const val NOT_ALLOWED = 0x30
    const val PIN_INVALID = 0x31
    const val PIN_BLOCKED = 0x32
    const val PIN_AUTH_INVALID = 0x33
    const val PIN_AUTH_BLOCKED = 0x34
    const val PIN_NOT_SET = 0x35
    /** PUAT_REQUIRED in CTAP 2.1+, PIN_REQUIRED in CTAP 2.0. */
    const val PUAT_REQUIRED = 0x36
    const val PIN_POLICY_VIOLATION = 0x37
    const val REQUEST_TOO_LARGE = 0x39
    const val ACTION_TIMEOUT = 0x3A
    const val UP_REQUIRED = 0x3B
    const val UV_BLOCKED = 0x3C
    const val UV_INVALID = 0x3F
    const val UNAUTHORIZED_PERMISSION = 0x40
    const val OTHER = 0x7F
}

class CtapException(val status: Int) : IOException("CTAP error 0x%02X".format(status))

/** authenticatorGetInfo response (CTAP 2.3 §6.4). */
class AuthenticatorInfo(val raw: Map<*, *>) {
    val versions: List<String> = raw.list(0x01)?.filterIsInstance<String>() ?: emptyList()
    val extensions: List<String> = raw.list(0x02)?.filterIsInstance<String>() ?: emptyList()
    val aaguid: ByteArray? = raw.bytes(0x03)
    private val options: Map<*, *> = raw.map(0x04) ?: emptyMap<Any, Any>()
    val maxMsgSize: Int = raw.int(0x05)?.toInt() ?: 1024
    val pinUvAuthProtocols: List<Int> = raw.list(0x06)?.filterIsInstance<Long>()?.map { it.toInt() } ?: emptyList()
    val maxCredentialCountInList: Int? = raw.int(0x07)?.toInt()
    val maxCredentialIdLength: Int? = raw.int(0x08)?.toInt()
    val transports: List<String> = raw.list(0x09)?.filterIsInstance<String>() ?: emptyList()
    /** forcePINChange (0x0C): the PIN must be changed before it can be used (CTAP 2.3 §6.4). */
    val forcePinChange: Boolean = raw.bool(0x0C) == true
    /** minPINLength (0x0D); 4 when absent (CTAP 2.3 §6.4). */
    val minPinLength: Int = raw.int(0x0D)?.toInt() ?: 4

    /** Option value: true / false when present, null when absent (CTAP 2.3 §6.4 option table). */
    fun option(id: String): Boolean? = options.bool(id)

    val rk get() = option("rk") == true
    /** clientPin: true = PIN set, false = supported but not set, null = not supported. */
    val clientPin get() = option("clientPin")
    val builtInUv get() = option("uv")
    val pinUvAuthToken get() = option("pinUvAuthToken") == true
    val supportsCtap21 get() = versions.any { it == "FIDO_2_1" || it == "FIDO_2_1_PRE" || it == "FIDO_2_2" || it == "FIDO_2_3" }

    /** PIN/UV protocol to use: 2 preferred, else 1 (CTAP 2.0 keys that list none use 1). */
    val pinProtocol: Int get() = when {
        2 in pinUvAuthProtocols -> 2
        1 in pinUvAuthProtocols || pinUvAuthProtocols.isEmpty() -> 1
        else -> pinUvAuthProtocols.first()
    }
}

/**
 * CTAP2 client over a message channel (`send(cmd || cbor)` → `status || cbor`), e.g. [org.vibeos.vibepass.nfc.NfcFramer.ctap].
 */
class CtapClient(private val send: (ByteArray) -> ByteArray) {

    fun call(cmd: Int, params: Map<Int, Any?>?): Map<*, *> {
        val body = if (params == null) ByteArray(0) else Cbor.encode(params.filterValues { it != null })
        val resp = send(byteArrayOf(cmd.toByte()) + body)
        if (resp.isEmpty()) throw CtapException(CtapStatus.INVALID_LENGTH)
        val status = resp[0].toInt() and 0xFF
        if (status != CtapStatus.OK) throw CtapException(status)
        if (resp.size == 1) return emptyMap<Any, Any>()
        val decoded = try {
            Cbor.decode(resp.copyOfRange(1, resp.size))
        } catch (e: Cbor.CborException) {
            throw CtapException(CtapStatus.INVALID_CBOR) // malformed response: treated like a CTAP error (review M3)
        }
        return decoded as? Map<*, *> ?: throw CtapException(CtapStatus.CBOR_UNEXPECTED_TYPE)
    }

    fun getInfo(): AuthenticatorInfo = AuthenticatorInfo(call(CMD_GET_INFO, null))

    /** authenticatorMakeCredential (CTAP 2.3 §6.1); parameter keys 0x01–0x09. */
    fun makeCredential(
        clientDataHash: ByteArray,
        rp: Map<String, Any?>,
        user: Map<String, Any?>,
        pubKeyCredParams: List<Map<String, Any?>>,
        excludeList: List<Map<String, Any?>>?,
        extensions: Map<String, Any?>?,
        options: Map<String, Boolean>?,
        pinUvAuthParam: ByteArray?,
        pinUvAuthProtocol: Int?,
    ): MakeCredentialResult {
        val r = call(
            CMD_MAKE_CREDENTIAL,
            mapOf(
                0x01 to clientDataHash,
                0x02 to rp.filterValues { it != null },
                0x03 to user.filterValues { it != null },
                0x04 to pubKeyCredParams,
                0x05 to excludeList?.takeIf { it.isNotEmpty() },
                0x06 to extensions?.takeIf { it.isNotEmpty() },
                0x07 to options?.takeIf { it.isNotEmpty() },
                0x08 to pinUvAuthParam,
                0x09 to pinUvAuthProtocol,
            )
        )
        return MakeCredentialResult(
            fmt = r.str(0x01) ?: throw CtapException(CtapStatus.MISSING_PARAMETER),
            authData = r.bytes(0x02) ?: throw CtapException(CtapStatus.MISSING_PARAMETER),
            attStmt = r.map(0x03) ?: emptyMap<Any, Any>(),
        )
    }

    /** authenticatorGetAssertion (CTAP 2.3 §6.2); parameter keys 0x01–0x07. */
    fun getAssertion(
        rpId: String,
        clientDataHash: ByteArray,
        allowList: List<Map<String, Any?>>?,
        extensions: Map<String, Any?>?,
        options: Map<String, Boolean>?,
        pinUvAuthParam: ByteArray?,
        pinUvAuthProtocol: Int?,
    ): AssertionResult = AssertionResult.parse(
        call(
            CMD_GET_ASSERTION,
            mapOf(
                0x01 to rpId,
                0x02 to clientDataHash,
                0x03 to allowList?.takeIf { it.isNotEmpty() },
                0x04 to extensions?.takeIf { it.isNotEmpty() },
                0x05 to options?.takeIf { it.isNotEmpty() },
                0x06 to pinUvAuthParam,
                0x07 to pinUvAuthProtocol,
            )
        )
    )

    /** authenticatorGetNextAssertion (CTAP 2.3 §6.3). */
    fun getNextAssertion(): AssertionResult = AssertionResult.parse(call(CMD_GET_NEXT_ASSERTION, null))

    fun clientPin(params: Map<Int, Any?>): Map<*, *> = call(CMD_CLIENT_PIN, params)

    companion object {
        const val CMD_MAKE_CREDENTIAL = 0x01
        const val CMD_GET_ASSERTION = 0x02
        const val CMD_GET_INFO = 0x04
        const val CMD_CLIENT_PIN = 0x06
        const val CMD_GET_NEXT_ASSERTION = 0x08
    }
}

class MakeCredentialResult(val fmt: String, val authData: ByteArray, val attStmt: Map<*, *>)

class AssertionResult(
    /** PublicKeyCredentialDescriptor map; may be absent when the allowList had exactly one entry (CTAP 2.3 §6.2.2). */
    val credentialId: ByteArray?,
    val authData: ByteArray,
    val signature: ByteArray,
    val user: Map<*, *>?,
    val numberOfCredentials: Int?,
) {
    val userHandle: ByteArray? get() = user?.bytes("id")
    val userName: String? get() = user?.str("name")
    val userDisplayName: String? get() = user?.str("displayName")

    companion object {
        fun parse(r: Map<*, *>) = AssertionResult(
            credentialId = r.map(0x01)?.bytes("id"),
            authData = r.bytes(0x02) ?: throw CtapException(CtapStatus.MISSING_PARAMETER),
            signature = r.bytes(0x03) ?: throw CtapException(CtapStatus.MISSING_PARAMETER),
            user = r.map(0x04),
            numberOfCredentials = r.int(0x05)?.toInt(),
        )
    }
}
