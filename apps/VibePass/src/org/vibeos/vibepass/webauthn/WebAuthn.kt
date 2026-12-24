// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.webauthn

import org.json.JSONArray
import org.json.JSONObject
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256

enum class UserVerification { REQUIRED, PREFERRED, DISCOURAGED;
    companion object {
        /** WebAuthn L3 §5.4.6: unknown values are treated as the default "preferred". */
        fun of(s: String?) = when (s) { "required" -> REQUIRED; "discouraged" -> DISCOURAGED; else -> PREFERRED }
    }
}

enum class ResidentKey { REQUIRED, PREFERRED, DISCOURAGED }

class CredentialDescriptor(val id: ByteArray, val transports: List<String>) {
    fun toCtap(): Map<String, Any?> = mapOf("id" to id, "type" to "public-key")
}

/**
 * Client data for one request. Browsers pass [hash] (they build clientDataJSON themselves; Chromium
 * Fido2CredentialRequest.java L1990–2018) and [json] is null; for native apps we build clientDataJSON
 * (WebAuthn L3 §5.8.1, android:apk-key-hash origin; microG RequestHandling.kt L212–220).
 */
class ClientData(val hash: ByteArray, val json: ByteArray?) {
    companion object {
        fun fromBrowser(hash: ByteArray) = ClientData(hash, null)

        fun forApp(type: String, challenge: ByteArray, origin: String, packageName: String): ClientData {
            val json = JSONObject()
                .put("type", type)
                .put("challenge", B64.enc(challenge))
                .put("origin", origin)
                .put("crossOrigin", false)
                .put("androidPackageName", packageName)
                .toString().toByteArray(Charsets.UTF_8)
            return ClientData(sha256(json), json)
        }
    }
}

private fun JSONArray?.descriptors(): List<CredentialDescriptor> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i ->
        val o = optJSONObject(i) ?: return@mapNotNull null
        if (o.optString("type", "public-key") != "public-key") return@mapNotNull null
        val t = o.optJSONArray("transports")
        CredentialDescriptor(B64.dec(o.getString("id")), if (t == null) emptyList() else (0 until t.length()).map { t.getString(it) })
    }
}

/** PublicKeyCredentialCreationOptionsJSON (WebAuthn L3 §5.1.6 / `#dictdef-publickeycredentialcreationoptionsjson`). */
class CreateOptions(val json: JSONObject) {
    private val rp = json.getJSONObject("rp")
    private val user = json.getJSONObject("user")
    private val sel = json.optJSONObject("authenticatorSelection")
    private val ext = json.optJSONObject("extensions")

    val rpId: String? = rp.optString("id").takeIf { it.isNotEmpty() }
    val rpName: String = rp.optString("name", rpId ?: "")
    val userId: ByteArray = B64.dec(user.getString("id"))
    val userName: String = user.optString("name", "")
    val userDisplayName: String = user.optString("displayName", "")
    val challenge: ByteArray = B64.dec(json.getString("challenge"))
    val algorithms: List<Long> = json.optJSONArray("pubKeyCredParams").let { a ->
        if (a == null) listOf(Cose.ES256, Cose.RS256) // WebAuthn L3 §5.1.3 step 10: default when empty
        else (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            if (o.optString("type") == "public-key") o.getLong("alg") else null
        }.ifEmpty { if (a.length() == 0) listOf(Cose.ES256, Cose.RS256) else emptyList() }
    }
    val excludeCredentials = json.optJSONArray("excludeCredentials").descriptors()
    val userVerification = UserVerification.of(sel?.optString("userVerification"))
    val residentKey: ResidentKey = when (sel?.optString("residentKey")) {
        "required" -> ResidentKey.REQUIRED
        "preferred" -> ResidentKey.PREFERRED
        "discouraged" -> ResidentKey.DISCOURAGED
        // WebAuthn L3 §5.4.4: without residentKey, requireResidentKey=true means required, else discouraged.
        else -> if (sel?.optBoolean("requireResidentKey", false) == true) ResidentKey.REQUIRED else ResidentKey.DISCOURAGED
    }
    /** "none" when absent (WebAuthn L3 §5.4.7). */
    val attestation: String = json.optString("attestation", "none").ifEmpty { "none" }
    val credProps: Boolean = ext?.optBoolean("credProps", false) == true
    /** Chromium's names for the credProtect extension (value_conversions.cc L418–420); W3C names accepted too. */
    val credProtectPolicy: String? = (ext?.optString("credentialProtectionPolicy") ?: "").ifEmpty { null }
    val enforceCredProtect: Boolean = ext?.optBoolean("enforceCredentialProtectionPolicy", false) == true
    /** PRF extension requested (WebAuthn L3 §10.1.4); on a security key it becomes CTAP hmac-secret. */
    val prf: Boolean = ext?.has("prf") == true
}

/** PublicKeyCredentialRequestOptionsJSON (WebAuthn L3 `#dictdef-publickeycredentialrequestoptionsjson`). */
class GetOptions(val json: JSONObject) {
    private val ext = json.optJSONObject("extensions")
    val rpId: String? = json.optString("rpId").takeIf { it.isNotEmpty() }
    val challenge: ByteArray = B64.dec(json.getString("challenge"))
    val allowCredentials = json.optJSONArray("allowCredentials").descriptors()
    val userVerification = UserVerification.of(json.optString("userVerification"))
    val appId: String? = (ext?.optString("appid") ?: "").ifEmpty { null }
    /** PRF extension inputs (`eval`, `evalByCredential`), WebAuthn L3 §10.1.4. */
    val prf: JSONObject? = ext?.optJSONObject("prf")
}

/** Response JSON per WebAuthn L3 `#dictdef-registrationresponsejson` / `#dictdef-authenticationresponsejson`. */
object ResponseJson {

    fun registration(
        credentialId: ByteArray,
        attestationObject: ByteArray,
        authData: AuthData,
        clientDataJson: ByteArray?,
        transports: List<String>,
        extensionResults: JSONObject,
        attachment: String = "cross-platform",
    ): String {
        val key = authData.coseKey ?: throw IllegalArgumentException("no credential public key")
        val alg = Cose.algorithm(key) ?: throw IllegalArgumentException("no algorithm in credential public key")
        val response = JSONObject()
            .put("attestationObject", B64.enc(attestationObject))
            .put("authenticatorData", B64.enc(authData.raw))
            .put("publicKeyAlgorithm", alg)
            .put("transports", JSONArray(transports))
        Cose.spki(key)?.let { response.put("publicKey", B64.enc(it)) }
        clientDataJson?.let { response.put("clientDataJSON", B64.enc(it)) }
        return JSONObject()
            .put("id", B64.enc(credentialId))
            .put("rawId", B64.enc(credentialId))
            .put("type", "public-key")
            .put("authenticatorAttachment", attachment)
            .put("response", response)
            .put("clientExtensionResults", extensionResults)
            .toString()
    }

    fun assertion(
        credentialId: ByteArray,
        authData: ByteArray,
        signature: ByteArray,
        userHandle: ByteArray?,
        clientDataJson: ByteArray?,
        extensionResults: JSONObject,
        attachment: String = "cross-platform",
    ): String {
        val response = JSONObject()
            .put("authenticatorData", B64.enc(authData))
            .put("signature", B64.enc(signature))
        // userHandle omitted when absent: Chromium rejects JSON null (value_conversions.cc L75–90).
        userHandle?.let { response.put("userHandle", B64.enc(it)) }
        clientDataJson?.let { response.put("clientDataJSON", B64.enc(it)) }
        return JSONObject()
            .put("id", B64.enc(credentialId))
            .put("rawId", B64.enc(credentialId))
            .put("type", "public-key")
            .put("authenticatorAttachment", attachment)
            .put("response", response)
            .put("clientExtensionResults", extensionResults)
            .toString()
    }
}
