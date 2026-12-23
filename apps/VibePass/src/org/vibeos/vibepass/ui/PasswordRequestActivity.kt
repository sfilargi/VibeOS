// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePasswordResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.PendingIntentHandler
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Trust
import org.vibeos.vibepass.provider.PasskeyProvider
import org.vibeos.vibepass.provider.PasswordProvider
import org.vibeos.vibepass.provider.VibePassCredentialService
import org.vibeos.vibepass.vault.SaveLogins
import org.vibeos.vibepass.vault.UnlockFailure
import org.vibeos.vibepass.vault.VaultSession
import org.vibeos.vibepass.vault.VaultUnlock

/**
 * Credential Manager password requests after the owner picked VibePass in the system sheet: unlock if needed, then
 * answer through [PendingIntentHandler] (provider docs, "Handle user selection"). No screen of its own: the system
 * authentication prompt is the only thing shown.
 */
class PasswordRequestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (VaultSession.vault(this) != null) {
            answer()
        } else {
            VaultUnlock.start(this) { f -> if (f == null) answer() else fail(f) }
        }
    }

    private fun answer() {
        val vault = VaultSession.vault(this) ?: return fail(UnlockFailure.ERROR)
        val result = Intent()
        when (intent.action) {
            ACTION_UNLOCK -> {
                val req = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent) ?: return fail(UnlockFailure.ERROR)
                // The unlocked answer replaces the locked one: security-key, passkey and password entries.
                val entries = VibePassCredentialService.securityKeyEntries(this, req) +
                    PasskeyProvider.entries(this, vault, req) + PasswordProvider.entries(this, vault, req)
                PendingIntentHandler.setBeginGetCredentialResponse(result, BeginGetCredentialResponse.Builder().setCredentialEntries(entries).build())
            }
            ACTION_GET -> {
                val req = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) ?: return fail(UnlockFailure.ERROR)
                val origin = PasswordProvider.origin(this, req.callingAppInfo) ?: return fail(UnlockFailure.ERROR)
                val item = vault.item(intent.getStringExtra(EXTRA_ITEM) ?: "") ?: return fail(UnlockFailure.ERROR)
                // Checked again here: the entry was built before the owner chose it.
                if (Matching.matches(listOf(item), origin).none { it.trust == Trust.VERIFIED }) return fail(UnlockFailure.ERROR)
                PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PasswordCredential(item.username, item.password)))
            }
            ACTION_CREATE -> {
                val req = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent) ?: return fail(UnlockFailure.ERROR)
                val create = req.callingRequest as? CreatePasswordRequest ?: return fail(UnlockFailure.ERROR)
                val origin = PasswordProvider.origin(this, req.callingAppInfo) ?: return fail(UnlockFailure.ERROR)
                val name = (origin as? org.vibeos.vibepass.match.Origin.App)?.let { org.vibeos.vibepass.autofill.AutofillParse.label(this, it) }.orEmpty()
                SaveLogins.save(vault, SaveLogins.Pending(origin, create.id, create.password, name))
                VaultSession.changed()
                PendingIntentHandler.setCreateCredentialResponse(result, CreatePasswordResponse())
            }
            else -> return fail(UnlockFailure.ERROR)
        }
        setResult(RESULT_OK, result)
        finish()
    }

    private fun fail(f: UnlockFailure) {
        Log.i(TAG, "request ended: $f")
        val result = Intent()
        when (intent.action) {
            ACTION_CREATE -> PendingIntentHandler.setCreateCredentialException(
                result,
                if (f == UnlockFailure.CANCELLED) CreateCredentialCancellationException() else CreateCredentialUnknownException(f.name),
            )
            ACTION_GET -> PendingIntentHandler.setGetCredentialException(
                result,
                if (f == UnlockFailure.CANCELLED) GetCredentialCancellationException() else GetCredentialUnknownException(f.name),
            )
            else -> {
                setResult(RESULT_CANCELED)
                finish()
                return
            }
        }
        setResult(RESULT_OK, result)
        finish()
    }

    companion object {
        private const val TAG = "VibePassPasswords"
        const val ACTION_GET = "org.vibeos.vibepass.password.GET"
        const val ACTION_CREATE = "org.vibeos.vibepass.password.CREATE"
        const val ACTION_UNLOCK = "org.vibeos.vibepass.password.UNLOCK"
        const val EXTRA_ITEM = "item"
    }
}
