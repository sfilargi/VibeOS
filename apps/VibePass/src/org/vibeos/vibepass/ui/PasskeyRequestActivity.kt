// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.domerrors.DomError
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import androidx.credentials.provider.PendingIntentHandler
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.vibepass.R
import org.vibeos.vibepass.provider.CallerRejected
import org.vibeos.vibepass.provider.WebAuthnRequest
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.vault.SavePasskey
import org.vibeos.vibepass.vault.UnlockFailure
import org.vibeos.vibepass.vault.VaultSession
import org.vibeos.vibepass.vault.VaultUnlock
import org.vibeos.vibepass.webauthn.Authenticator
import org.vibeos.vibepass.webauthn.PasskeyError

/**
 * A vault passkey request after the owner picked VibePass in the system sheet (provider docs, "Handle user selection";
 * KeePassDX PasskeyLauncherActivity, Bitwarden CredentialProviderProcessorImpl). The caller is checked as for security
 * keys ([WebAuthnRequest]: privileged browsers, Digital Asset Links for apps); then the system prompt asks for the
 * fingerprint or PIN every time (user verification, through the vault's StrongBox key), then the passkey is made or
 * used. No screen of its own: the prompt is the only thing shown.
 */
class PasskeyRequestActivity : ComponentActivity() {

    private var isCreate = false
    private var finished = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isCreate = intent.action == ACTION_CREATE
        val request = try {
            WebAuthnRequest.parse(this, intent, isCreate)
        } catch (e: CallerRejected) {
            Log.w(TAG, "caller rejected: ${e.message}")
            return fail(SecurityError(), e.message)
        } catch (e: Exception) {
            Log.w(TAG, "bad request", e)
            return fail(NotAllowedError(), "bad request")
        }
        lifecycleScope.launch {
            if (!withContext(Dispatchers.IO) { request.appLinked() }) {
                return@launch fail(SecurityError(), "the app is not linked to ${request.rpId}")
            }
            val title = getString(if (isCreate) R.string.passkey_prompt_create else R.string.passkey_prompt_get, request.rpId)
            val account = if (isCreate) request.createOptions!!.userName else intent.getStringExtra(EXTRA_ACCOUNT).orEmpty()
            VaultUnlock.start(this@PasskeyRequestActivity, title, account.ifEmpty { null }) { f ->
                if (f == null) answer(request) else if (f == UnlockFailure.CANCELLED) cancel() else fail(NotAllowedError(), f.name)
            }
        }
    }

    private fun answer(r: WebAuthnRequest) {
        val vault = VaultSession.vault(this) ?: return fail(NotAllowedError(), "vault locked")
        val result = Intent()
        try {
            if (isCreate) {
                val o = r.createOptions!!
                val existing = vault.passkeys(r.rpId).map { it.second }
                val reg = Authenticator().create(o, r.rpId, r.clientData, existing, uv = true, now = System.currentTimeMillis())
                SavePasskey.save(vault, reg.passkey)
                VaultSession.changed()
                PendingIntentHandler.setCreateCredentialResponse(result, CreatePublicKeyCredentialResponse(reg.json))
            } else {
                val o = r.getOptions!!
                val wanted = intent.getStringExtra(EXTRA_CREDENTIAL) ?: return fail(NotAllowedError(), "no passkey chosen")
                // Checked again here: the entry was made before the owner chose it.
                val passkey = vault.passkeys(r.rpId).map { it.second }.firstOrNull { B64.enc(it.credentialId) == wanted }
                    ?: return fail(NotAllowedError(), "passkey not found")
                if (o.allowCredentials.isNotEmpty() && o.allowCredentials.none { it.id.contentEquals(passkey.credentialId) }) {
                    return fail(NotAllowedError(), "passkey not allowed by the site")
                }
                val json = Authenticator().get(o, r.rpId, r.clientData, passkey, uv = true)
                PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(json)))
            }
        } catch (e: PasskeyError.Excluded) {
            return fail(InvalidStateError(), e.message)
        } catch (e: PasskeyError.NoAlgorithm) {
            return fail(NotSupportedError(), e.message)
        } catch (e: java.security.GeneralSecurityException) {
            Log.e(TAG, "passkey key operation failed", e)
            return fail(NotAllowedError(), e.message)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "bad passkey request", e)
            return fail(NotAllowedError(), e.message)
        }
        finished = true
        setResult(RESULT_OK, result)
        finish()
    }

    private fun cancel() {
        if (finished) return
        finished = true
        val result = Intent()
        if (isCreate) PendingIntentHandler.setCreateCredentialException(result, CreateCredentialCancellationException())
        else PendingIntentHandler.setGetCredentialException(result, GetCredentialCancellationException())
        setResult(RESULT_CANCELED, result)
        finish()
    }

    private fun fail(error: DomError, message: String?) {
        if (finished) return
        finished = true
        Log.i(TAG, "request ended: ${error.type} $message")
        val result = Intent()
        if (isCreate) PendingIntentHandler.setCreateCredentialException(result, CreatePublicKeyCredentialDomException(error, message))
        else PendingIntentHandler.setGetCredentialException(result, GetPublicKeyCredentialDomException(error, message))
        setResult(RESULT_OK, result)
        finish()
    }

    companion object {
        private const val TAG = "VibePassPasskeys"
        const val ACTION_CREATE = "org.vibeos.vibepass.passkey.CREATE"
        const val ACTION_GET = "org.vibeos.vibepass.passkey.GET"
        const val EXTRA_ITEM = "item"
        const val EXTRA_CREDENTIAL = "credential"
        const val EXTRA_ACCOUNT = "account"
    }
}
