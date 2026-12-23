// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.app.PendingIntent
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Credential Manager provider (https://developer.android.com/identity/sign-in/credential-provider).
 * Query phase only: offers one "Security key (NFC)" entry per passkey option / create request. All work happens in
 * [NfcRequestActivity] after the user picks the entry. Credentials live on the key; nothing is stored here.
 */
class VibePassCredentialService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        if (request !is BeginCreatePublicKeyCredentialRequest) {
            callback.onError(CreateCredentialUnknownException("unsupported credential type"))
            return
        }
        val entry = CreateEntry.Builder(getString(R.string.entry_title), pendingIntent(NfcRequestActivity.ACTION_CREATE))
            .setDescription(getString(R.string.entry_create_description))
            .build()
        callback.onResult(BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build())
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val entries = mutableListOf<CredentialEntry>()
        for (option in request.beginGetCredentialOptions) {
            if (option !is BeginGetPublicKeyCredentialOption) continue
            try {
                entries += PublicKeyCredentialEntry.Builder(
                    this, getString(R.string.entry_title), pendingIntent(NfcRequestActivity.ACTION_GET), option,
                )
                    .setDisplayName(getString(R.string.entry_get_description))
                    .setIcon(Icon.createWithResource(this, R.drawable.ic_key))
                    .build()
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "skipping option", e)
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

    /** FLAG_MUTABLE (the framework attaches the request), unique request code per entry (Android provider docs). */
    private fun pendingIntent(action: String): PendingIntent = PendingIntent.getActivity(
        this,
        requestCodes.incrementAndGet(),
        Intent(this, NfcRequestActivity::class.java).setAction(action),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "VibePassCredentialService"
        private val requestCodes = AtomicInteger((System.nanoTime() and 0xFFFF).toInt())
    }
}
