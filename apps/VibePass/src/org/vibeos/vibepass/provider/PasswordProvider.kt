// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.provider

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Log
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.PasswordCredentialEntry
import org.vibeos.vibepass.R
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Origin
import org.vibeos.vibepass.match.Trust
import org.vibeos.vibepass.ui.PasswordRequestActivity
import org.vibeos.vibepass.vault.Vault
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

/**
 * Passwords through Credential Manager (developer.android.com/identity/sign-in/credential-provider, "Handle
 * password credential queries"): one entry per matching login while unlocked; an "Unlock VibePass" authentication
 * action while locked. The caller is identified as for passkeys ([CallerVerifier]): a browser on the privileged
 * list speaks for its web origin, any other app for itself (package + signing certificate).
 */
object PasswordProvider {
    private const val TAG = "VibePassPasswords"
    private val codes = AtomicInteger((System.nanoTime() and 0xFFFF).toInt() + 0x10000)

    fun origin(context: Context, info: CallingAppInfo): Origin? = try {
        when (val c = CallerVerifier.identify(context, info)) {
            is Caller.Browser -> URI(c.origin).host?.lowercase()?.let { Origin.Web(it, c.packageName) }
            is Caller.App -> Origin.App(c.packageName, setOf(Matching.hex(c.certSha256)))
        }
    } catch (e: CallerRejected) {
        Log.w(TAG, "caller rejected: ${e.message}")
        null
    }

    /** Entries for the password options in [request]; only logins whose origin is confirmed are listed. */
    fun entries(context: Context, vault: Vault, request: BeginGetCredentialRequest): List<CredentialEntry> {
        val options = request.beginGetCredentialOptions.filterIsInstance<BeginGetPasswordOption>()
        if (options.isEmpty()) return emptyList()
        val info = request.callingAppInfo ?: return emptyList()
        val origin = origin(context, info) ?: return emptyList()
        val matches = Matching.matches(vault.items(), origin).filter { it.trust == Trust.VERIFIED && it.item.password.isNotEmpty() }
        val out = ArrayList<CredentialEntry>()
        for (option in options) {
            for (m in matches) {
                if (option.allowedUserIds.isNotEmpty() && m.item.username !in option.allowedUserIds) continue
                out += PasswordCredentialEntry.Builder(
                    context, m.item.username.ifEmpty { m.item.title },
                    pendingIntent(context, PasswordRequestActivity.ACTION_GET) { putExtra(PasswordRequestActivity.EXTRA_ITEM, m.item.id) },
                    option,
                ).setDisplayName(m.item.title).setIcon(Icon.createWithResource(context, R.drawable.ic_key)).build()
            }
        }
        return out
    }

    /** "Unlock VibePass" while locked, when [request] asks for passwords or passkeys (both live in the vault). */
    fun lockedResponse(context: Context, request: BeginGetCredentialRequest): BeginGetCredentialResponse? {
        if (request.beginGetCredentialOptions.none { it is BeginGetPasswordOption } && !PasskeyProvider.wanted(request)) return null
        return BeginGetCredentialResponse.Builder()
            .addAuthenticationAction(
                androidx.credentials.provider.AuthenticationAction(
                    context.getString(R.string.app_name),
                    pendingIntent(context, PasswordRequestActivity.ACTION_UNLOCK),
                ),
            ).build()
    }

    /** FLAG_MUTABLE (the framework attaches the request), unique request code per entry (provider docs). */
    fun pendingIntent(context: Context, action: String, extras: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getActivity(
        context, codes.incrementAndGet(),
        Intent(context, PasswordRequestActivity::class.java).setAction(action).apply(extras),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
