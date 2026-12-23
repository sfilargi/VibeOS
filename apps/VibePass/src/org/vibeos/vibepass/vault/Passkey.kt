// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.vault

import org.json.JSONObject
import org.vibeos.vibepass.util.B64

/**
 * A passkey kept in the vault (owner decision 2026-12-23: passkeys live in the vault, synced later, backup eligible).
 * The fields are Bitwarden's `Fido2Credential` (credentialId, keyAlgorithm/keyValue, rpId, rpName, userHandle,
 * userName, userDisplayName, counter, discoverable, creationDate) so a Bitwarden import is a copy, plus the PRF secret
 * KeePassDX keeps (`Passkey.prfSecret`) and the BE/BS flags it keeps per passkey.
 *
 * [privateKey] is PKCS#8: for ES256 the EC key, for ML-DSA the 32-byte seed form (RFC 9964 §4; what Conscrypt encodes).
 */
class Passkey(
    val credentialId: ByteArray,
    /** COSE algorithm: -7 ES256, -48/-49/-50 ML-DSA-44/65/87 (webauthn/Authenticator.kt). */
    val alg: Long,
    val privateKey: ByteArray,
    val rpId: String,
    val rpName: String,
    val userHandle: ByteArray,
    val userName: String,
    val userDisplayName: String,
    val counter: Long = 0,
    val discoverable: Boolean = true,
    val created: Long,
    /** CTAP hmac-secret CredRandom for the WebAuthn PRF extension (32 bytes). */
    val prfSecret: ByteArray?,
    val backupEligible: Boolean = true,
    val backupState: Boolean = true,
) {
    /** Vault field that stores this passkey: one field per passkey, so passkeys merge one by one in a sync. */
    val field: String get() = fieldFor(credentialId)

    fun toJson(): String = JSONObject()
        .put("credentialId", B64.enc(credentialId))
        .put("alg", alg)
        .put("privateKey", B64.enc(privateKey))
        .put("rpId", rpId)
        .put("rpName", rpName)
        .put("userHandle", B64.enc(userHandle))
        .put("userName", userName)
        .put("userDisplayName", userDisplayName)
        .put("counter", counter)
        .put("discoverable", discoverable)
        .put("created", created)
        .apply { prfSecret?.let { put("prfSecret", B64.enc(it)) } }
        .put("be", backupEligible)
        .put("bs", backupState)
        .toString()

    companion object {
        const val FIELD_PREFIX = "passkey:"

        fun fieldFor(credentialId: ByteArray) = FIELD_PREFIX + B64.enc(credentialId)

        fun fromJson(s: String): Passkey {
            val o = JSONObject(s)
            return Passkey(
                credentialId = B64.dec(o.getString("credentialId")),
                alg = o.getLong("alg"),
                privateKey = B64.dec(o.getString("privateKey")),
                rpId = o.getString("rpId"),
                rpName = o.optString("rpName", ""),
                userHandle = B64.dec(o.getString("userHandle")),
                userName = o.optString("userName", ""),
                userDisplayName = o.optString("userDisplayName", ""),
                counter = o.optLong("counter", 0),
                discoverable = o.optBoolean("discoverable", true),
                created = o.getLong("created"),
                prfSecret = o.optString("prfSecret", "").takeIf { it.isNotEmpty() }?.let { B64.dec(it) },
                backupEligible = o.optBoolean("be", true),
                backupState = o.optBoolean("bs", true),
            )
        }
    }
}
