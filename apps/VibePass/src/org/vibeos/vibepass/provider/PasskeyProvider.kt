// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Log
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.PublicKeyCredentialEntry
import org.json.JSONObject
import org.vibeos.vibepass.R
import org.vibeos.vibepass.ui.PasskeyRequestActivity
import org.vibeos.vibepass.util.B64
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultSession
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

/**
 * Vault passkeys through Credential Manager, query phase (developer.android.com/identity/sign-in/credential-provider,
 * "Handle passkey queries"; Bitwarden CredentialProviderProcessorImpl, KeePassDX PasskeyProviderService): a "VibePass"
 * create entry, and one entry per stored passkey for the site while the vault is unlocked. The request is checked
 * again, fully, in [PasskeyRequestActivity] when the owner picks an entry.
 */
object PasskeyProvider {
    private const val TAG = "VibePassPasskeys"
    private val codes = AtomicInteger((System.nanoTime() and 0xFFFF).toInt() + 0x20000)

    /** The create entry, once the vault is set up (setting up happens in the app, not from a site). */
    fun createEntry(context: Context, request: BeginCreatePublicKeyCredentialRequest): CreateEntry? {
        if (!VaultSession.isSetUp(context)) return null
        val user = try {
            JSONObject(request.requestJson).getJSONObject("user").optString("name", "")
        } catch (e: Exception) {
            Log.w(TAG, "bad create request", e)
            return null
        }
        // Named after the vault it saves to, as Bitwarden (the account) and KeePassDX (the database name) do.
        // Last used "now", as Bitwarden's CredentialProviderProcessorImpl does, so the system sheet preselects the
        // vault rather than the security key (CredentialManager DataConverter.toActiveEntry: the default provider's
        // most recently used create entry).
        return CreateEntry.Builder(context.getString(R.string.entry_vault), pendingIntent(context, PasskeyRequestActivity.ACTION_CREATE) {})
            .setDescription(context.getString(R.string.entry_save_passkey, user))
            .setLastUsedTime(Instant.now())
            .build()
    }

    /** True when [request] asks for passkeys (the locked vault then offers "Unlock VibePass"). */
    fun wanted(request: BeginGetCredentialRequest) = request.beginGetCredentialOptions.any { it is BeginGetPublicKeyCredentialOption }

    /** Entries for the passkeys VibePass holds for the requested site. */
    fun entries(context: Context, vault: Vault, request: BeginGetCredentialRequest): List<CredentialEntry> {
        val options = request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>()
        if (options.isEmpty()) return emptyList()
        val info = request.callingAppInfo ?: return emptyList()
        val caller = try { CallerVerifier.identify(context, info) } catch (e: CallerRejected) {
            Log.w(TAG, "caller rejected: ${e.message}")
            return emptyList()
        }
        val out = ArrayList<CredentialEntry>()
        for (option in options) {
            val json = try { JSONObject(option.requestJson) } catch (e: Exception) { continue }
            val rpId = json.optString("rpId").ifEmpty { null }
                ?: (caller as? Caller.Browser)?.let { CallerVerifier.hostOf(it.origin) } ?: continue
            if (caller is Caller.Browser && !CallerVerifier.rpIdAllowedForOrigin(rpId, caller.origin)) continue
            val allowed = json.optJSONArray("allowCredentials")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("id")?.takeIf { s -> s.isNotEmpty() } }.toSet()
            }.orEmpty()
            for ((item, passkey) in vault.passkeys(rpId)) {
                val id = B64.enc(passkey.credentialId)
                if (allowed.isNotEmpty() && id !in allowed) continue
                val account = passkey.userName.ifEmpty { item.username }.ifEmpty { item.title }
                out += PublicKeyCredentialEntry.Builder(
                    context, account,
                    pendingIntent(context, PasskeyRequestActivity.ACTION_GET) {
                        putExtra(PasskeyRequestActivity.EXTRA_ITEM, item.id)
                        putExtra(PasskeyRequestActivity.EXTRA_CREDENTIAL, id)
                        putExtra(PasskeyRequestActivity.EXTRA_ACCOUNT, account)
                    },
                    option,
                ).setDisplayName(passkey.userDisplayName.ifEmpty { null })
                    .setIcon(Icon.createWithResource(context, R.drawable.ic_key))
                    .build()
            }
        }
        return out
    }

    /** FLAG_MUTABLE (the framework attaches the request), unique request code per entry (provider docs). */
    private fun pendingIntent(context: Context, action: String, extras: Intent.() -> Unit): PendingIntent = PendingIntent.getActivity(
        context, codes.incrementAndGet(),
        Intent(context, PasskeyRequestActivity::class.java).setAction(action).apply(extras),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
