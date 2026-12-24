// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.sync

import org.json.JSONObject
import org.vibeos.vibepass.cbor.Cbor
import org.vibeos.vibepass.webauthn.AuthData
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.Cose
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import org.vibeos.vibepass.webauthn.ResponseJson
import org.vibeos.vibepass.util.sha256
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.interfaces.ECPublicKey

/** This phone's sign-in key: P-256, held by StrongBox on the phone ([KeystoreSigner]) and in software in the tests. */
interface PhoneSigner {
    val credentialId: ByteArray
    val publicKey: ECPublicKey
    /** SHA256withECDSA over [message], DER encoded. */
    fun sign(message: ByteArray): ByteArray
}

/**
 * VibePass as its own WebAuthn client and authenticator for the sync server (PROTOCOL.md §5): clientDataJSON with the
 * android:apk-key-hash origin (WebAuthn L3 §5.8.1, as [ClientData.forApp] builds it for apps), authenticator data with
 * UP and UV (the key works only right after the owner's fingerprint or PIN), signature counter 0, attestation "none".
 * The same layout as [org.vibeos.vibepass.webauthn.Authenticator] (KeePassDX's AuthenticatorData.kt), without the
 * backup flags: this key never leaves the phone.
 */
class PhoneCredential(private val signer: PhoneSigner, private val origin: String, private val packageName: String) {

    class WrongServer(message: String) : Exception(message)

    /** RegistrationResponseJSON for the server's creation options. */
    fun register(options: JSONObject, rpId: String): String {
        val o = CreateOptions(options)
        if (o.rpId != rpId) throw WrongServer("the server asked for ${o.rpId}, not $rpId")
        if (Cose.ES256 !in o.algorithms) throw WrongServer("the server does not accept ES256")
        val cd = ClientData.forApp("webauthn.create", o.challenge, origin, packageName)
        val id = signer.credentialId
        val attested = ByteBuffer.allocate(18 + id.size).put(ByteArray(16)).putShort(id.size.toShort()).put(id).array() +
            Cbor.encode(Cose.es256FromUncompressed(uncompressed(signer.publicKey)))
        val authData = authData(rpId, attested)
        val attestation = Cbor.encode(mapOf("fmt" to "none", "attStmt" to emptyMap<String, Any>(), "authData" to authData))
        return ResponseJson.registration(id, attestation, AuthData(authData), cd.json, listOf("internal"), JSONObject(), "platform")
    }

    /** AuthenticationResponseJSON for the server's request options. */
    fun signIn(options: JSONObject, rpId: String): String {
        val o = GetOptions(options)
        if (o.rpId != rpId) throw WrongServer("the server asked for ${o.rpId}, not $rpId")
        if (o.allowCredentials.isNotEmpty() && o.allowCredentials.none { it.id.contentEquals(signer.credentialId) }) {
            throw WrongServer("the server does not know this phone")
        }
        val cd = ClientData.forApp("webauthn.get", o.challenge, origin, packageName)
        val authData = authData(rpId, null)
        val signature = signer.sign(authData + cd.hash)
        return ResponseJson.assertion(signer.credentialId, authData, signature, null, cd.json, JSONObject(), "platform")
    }

    private fun authData(rpId: String, attested: ByteArray?): ByteArray {
        var flags = AuthData.FLAG_UP or AuthData.FLAG_UV
        if (attested != null) flags = flags or AuthData.FLAG_AT
        val head = ByteBuffer.allocate(37).put(sha256(rpId.toByteArray())).put(flags.toByte()).putInt(0).array()
        return if (attested == null) head else head + attested
    }

    private fun uncompressed(k: ECPublicKey): ByteArray = byteArrayOf(4) + fixed32(k.w.affineX) + fixed32(k.w.affineY)

    private fun fixed32(v: BigInteger): ByteArray {
        val b = v.toByteArray()
        return when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }
}
