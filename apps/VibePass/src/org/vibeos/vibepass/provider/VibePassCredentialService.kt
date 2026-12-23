// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.util.Log
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePasswordCredentialRequest
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import org.vibeos.vibepass.R
import org.vibeos.vibepass.ui.NfcRequestActivity
import org.vibeos.vibepass.ui.PasswordRequestActivity
import org.vibeos.vibepass.vault.VaultSession
import java.util.concurrent.atomic.AtomicInteger

/**
 * Credential Manager provider (https://developer.android.com/identity/sign-in/credential-provider).
 * Query phase only. Passkeys in the vault: a "VibePass" create entry and one entry per stored passkey
 * ([PasskeyProvider], answered by PasskeyRequestActivity). Passkeys on a security key: one "Security key (NFC)" entry
 * per passkey option / create request; the work happens in [NfcRequestActivity] and the credentials live on the key.
 * Passwords: entries from the vault ([PasswordProvider]), saved and returned by [PasswordRequestActivity].
 */
class VibePassCredentialService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (request is BeginCreatePasswordCredentialRequest) {
            val entry = CreateEntry.Builder(
                getString(R.string.entry_vault),
                PasswordProvider.pendingIntent(this, PasswordRequestActivity.ACTION_CREATE),
            ).setDescription(getString(R.string.entry_save_password)).build()
            callback.onResult(BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build())
            return
        }
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("unsupported credential type"))
            return
        }
        val response = BeginCreateCredentialResponse.Builder()
        PasskeyProvider.createEntry(this, request)?.let { response.addCreateEntry(it) }
        val nfcEntry = CreateEntry.Builder(getString(R.string.entry_title), pendingIntent(this, NfcRequestActivity.ACTION_CREATE))
            .setDescription(getString(R.string.entry_create_description))
            .build()
        callback.onResult(response.addCreateEntry(nfcEntry).build())
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val entries = securityKeyEntries(this, request).toMutableList()
        // Vault passwords and passkeys: real entries while unlocked; while locked, an "unlock" action next to the
        // security-key entries (PasswordRequestActivity.ACTION_UNLOCK answers with all of them).
        val vault = VaultSession.vault(this)
        if (vault != null) {
            entries += PasskeyProvider.entries(this, vault, request)
            entries += PasswordProvider.entries(this, vault, request)
        } else if (VaultSession.isSetUp(this)) {
            PasswordProvider.lockedResponse(this, request)?.let { locked ->
                callback.onResult(
                    BeginGetCredentialResponse.Builder()
                        .setCredentialEntries(entries)
                        .setAuthenticationActions(locked.authenticationActions)
                        .build(),
                )
                return
            }
        }
        callback.onResult(BeginGetCredentialResponse.Builder().setCredentialEntries(entries).build())
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null) // no state kept
    }

    companion object {
        private const val TAG = "VibePassCredentialService"
        private val requestCodes = AtomicInteger((System.nanoTime() and 0xFFFF).toInt())

        /** One "Security key (NFC)" entry per passkey option. */
        fun securityKeyEntries(context: Context, request: BeginGetCredentialRequest): List<CredentialEntry> {
            val entries = mutableListOf<CredentialEntry>()
            for (option in request.beginGetCredentialOptions) {
                if (option !is BeginGetPublicKeyCredentialOption) continue
                try {
                    entries += PublicKeyCredentialEntry.Builder(
                        context, context.getString(R.string.entry_title), pendingIntent(context, NfcRequestActivity.ACTION_GET), option,
                    )
                        .setDisplayName(context.getString(R.string.entry_get_description))
                        .setIcon(Icon.createWithResource(context, R.drawable.ic_key))
                        .build()
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "skipping option", e)
                }
            }
            return entries
        }

        /** FLAG_MUTABLE (the framework attaches the request), unique request code per entry (Android provider docs). */
        private fun pendingIntent(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
            context,
            requestCodes.incrementAndGet(),
            Intent(context, NfcRequestActivity::class.java).setAction(action),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
