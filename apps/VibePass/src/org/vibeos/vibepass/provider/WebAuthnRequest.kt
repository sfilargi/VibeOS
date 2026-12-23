// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.provider.PendingIntentHandler
import org.json.JSONObject
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.util.sha256
import org.vibeos.vibepass.webauthn.ClientData
import org.vibeos.vibepass.webauthn.CreateOptions
import org.vibeos.vibepass.webauthn.GetOptions
import java.io.IOException

/**
 * A passkey request the owner chose in the Credential Manager sheet, read from the framework intent with the caller
 * identified and checked: the same rules for security keys ([org.vibeos.vibepass.ui.NfcRequestActivity]) and vault
 * passkeys ([org.vibeos.vibepass.ui.PasskeyRequestActivity]).
 */
class WebAuthnRequest private constructor(
    val isCreate: Boolean,
    val caller: Caller,
    val rpId: String,
    val clientData: ClientData,
    val createOptions: CreateOptions?,
    val getOptions: GetOptions?,
) {
    /**
     * Native apps only: true when https://<rpId>/.well-known/assetlinks.json links the calling app (Digital Asset
     * Links). Browsers speak for their origin and need no link. Network: call off the main thread.
     */
    fun appLinked(): Boolean {
        val app = caller as? Caller.App ?: return true
        return try {
            AssetLinks.matches(AssetLinks.fetch(rpId), app.packageName, app.certSha256)
        } catch (e: IOException) {
            Log.w(TAG, "assetlinks fetch failed", e)
            false
        }
    }

    companion object {
        private const val TAG = "VibePassRequest"

        /**
         * Reads the framework request, identifies the caller and prepares rpId / client data.
         * Throws [CallerRejected] for a caller that may not speak for the rpId, other exceptions for a bad request.
         */
        fun parse(context: Context, intent: Intent, isCreate: Boolean): WebAuthnRequest {
            val requestJson: String
            val hash: ByteArray?
            val callingAppInfo = if (isCreate) {
                val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent) ?: throw IllegalArgumentException("no request")
                val pk = req.callingRequest as? CreatePublicKeyCredentialRequest ?: throw IllegalArgumentException("not a passkey request")
                requestJson = pk.requestJson
                hash = pk.clientDataHash
                req.callingAppInfo
            } else {
                val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) ?: throw IllegalArgumentException("no request")
                val option = req.credentialOptions.filterIsInstance<GetPublicKeyCredentialOption>().firstOrNull()
                    ?: throw IllegalArgumentException("no passkey option")
                requestJson = option.requestJson
                hash = option.clientDataHash
                req.callingAppInfo
            }
            val json = JSONObject(requestJson)
            val caller = CallerVerifier.identify(context, callingAppInfo)
            // The appid extension is honoured only when a browser that hashes clientDataJSON itself (Chromium) passed it:
            // Chromium validates the AppID before calling Credential Manager (Fido2CredentialRequest.java L656–661). For
            // native apps and browsers without clientDataHash it is dropped (review round 1, F2).
            if (!(caller is Caller.Browser && hash != null)) json.optJSONObject("extensions")?.remove("appid")
            val type = if (isCreate) "webauthn.create" else "webauthn.get"
            val createOptions = if (isCreate) CreateOptions(json) else null
            val getOptions = if (isCreate) null else GetOptions(json)
            val challenge = createOptions?.challenge ?: getOptions!!.challenge
            val requestedRpId = if (isCreate) createOptions!!.rpId else getOptions!!.rpId
            return when (caller) {
                is Caller.Browser -> {
                    val rpId = requestedRpId ?: CallerVerifier.hostOf(caller.origin) ?: throw IllegalArgumentException("no rpId")
                    // Browsers that hash clientDataJSON themselves (Chromium) pass the hash and have checked the rpId;
                    // otherwise we are the WebAuthn client: rpId must be the origin's host or a parent domain of it
                    // (WebAuthn L3 §5.1.3 step 8 / §5.1.4.1 step 7; review round 1, F1).
                    if (hash == null && !CallerVerifier.rpIdAllowedForOrigin(rpId, caller.origin)) {
                        throw CallerRejected("rpId $rpId is not valid for ${caller.origin}")
                    }
                    val clientData = if (hash != null) ClientData.fromBrowser(hash) else {
                        val cdj = JSONObject().put("type", type).put("challenge", B64.enc(challenge))
                            .put("origin", caller.origin).put("crossOrigin", false).toString().toByteArray()
                        ClientData(sha256(cdj), cdj)
                    }
                    WebAuthnRequest(isCreate, caller, rpId, clientData, createOptions, getOptions)
                }
                is Caller.App -> {
                    val rpId = requestedRpId ?: throw IllegalArgumentException("no rpId")
                    WebAuthnRequest(
                        isCreate, caller, rpId, ClientData.forApp(type, challenge, caller.origin, caller.packageName),
                        createOptions, getOptions,
                    )
                }
            }
        }
    }
}
