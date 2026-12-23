// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.ui

import android.app.assist.AssistStructure
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.view.inputmethod.InlineSuggestionsRequest
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import org.vibeos.vibepass.R
import org.vibeos.vibepass.autofill.AutofillParse
import org.vibeos.vibepass.autofill.FieldKind
import org.vibeos.vibepass.autofill.FillResponses
import org.vibeos.vibepass.autofill.ParsedRequest
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Origin
import org.vibeos.vibepass.otp.OtpFormatException
import org.vibeos.vibepass.otp.OtpParams
import org.vibeos.vibepass.otp.OtpType
import org.vibeos.vibepass.vault.SaveLogins
import org.vibeos.vibepass.vault.UnlockFailure
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultSession
import org.vibeos.vibepass.vault.VaultUnlock

/**
 * The screens autofill opens through its authentication IntentSenders (AOSP autofill "authentication" flow, as
 * Bitwarden's AutofillTotpCopyActivity / unlock flow and KeePassDX's AutofillLauncherActivity use it). Each answers
 * with EXTRA_AUTHENTICATION_RESULT and finishes:
 *  - UNLOCK: unlock, then the full answer for the screen;
 *  - CONFIRM: an app the login names but whose certificate the owner has not confirmed: show who is asking first;
 *  - CODE: the login's code, computed now (counter-based codes move their counter);
 *  - PICK: choose any login; it is filled and remembered for this app or site;
 *  - SAVE: unlock, then store what the owner typed (the values wait in [SaveLogins], never in the Intent).
 */
class AutofillActivity : ComponentActivity() {

    private sealed interface Ui {
        data object Waiting : Ui
        data class Pick(val forWhat: String) : Ui
        data class Confirm(val itemId: String, val appName: String, val pkg: String, val cert: String) : Ui
        data class Failed(val failure: UnlockFailure) : Ui
    }

    private var ui by mutableStateOf<Ui>(Ui.Waiting)
    private val search = TextFieldState()
    private var parsed: ParsedRequest? = null
    private var inline: InlineSuggestionsRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val structure = intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        parsed = structure?.let { AutofillParse.parse(this, it) }
        inline = intent.getParcelableExtra(AutofillManager.EXTRA_INLINE_SUGGESTIONS_REQUEST, InlineSuggestionsRequest::class.java)
        setContent {
            VibeTheme {
                when (val u = ui) {
                    Ui.Waiting -> Unit
                    is Ui.Pick -> {
                        val vault = VaultSession.vault(this)
                        if (vault != null) {
                            PickScreen(u.forWhat, VaultUiModel.loginRows(vault.items(), search.text.toString()), search, ::picked, ::cancel)
                        }
                    }
                    is Ui.Confirm -> {
                        val item = VaultSession.vault(this)?.item(u.itemId)
                        if (item != null) {
                            ConfirmAppScreen(u.appName, u.pkg, u.cert, LoginRow(item.id, item.title, item.username), ::confirmed, ::cancel)
                        }
                    }
                    is Ui.Failed -> LockedScreen(
                        setUp = true, failure = u.failure, onUnlock = ::start, onClose = ::cancel,
                        onOpenSecuritySettings = { startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) },
                        onErase = ::cancel,
                    )
                }
            }
        }
        start()
    }

    private fun start() {
        if (VaultSession.vault(this) != null) {
            proceed()
            return
        }
        VaultUnlock.start(this) { f ->
            when (f) {
                null -> proceed()
                UnlockFailure.CANCELLED -> cancel()
                else -> ui = Ui.Failed(f)
            }
        }
    }

    private fun proceed() {
        val vault = VaultSession.vault(this) ?: return cancel()
        when (intent.action) {
            ACTION_SAVE -> {
                SaveLogins.take(intent.getStringExtra(EXTRA_TOKEN))?.let { SaveLogins.save(vault, it); VaultSession.changed() }
                setResult(RESULT_OK)
                finish()
            }
            ACTION_UNLOCK -> {
                val p = parsed ?: return cancel()
                val response = FillResponses.build(this, vault, p, inline) ?: return cancel()
                done(response)
            }
            ACTION_CODE -> {
                val p = parsed ?: return cancel()
                val item = vault.item(intent.getStringExtra(EXTRA_ITEM) ?: "") ?: return cancel()
                if (Matching.matches(listOf(item), p.origin).none { it.trust == org.vibeos.vibepass.match.Trust.VERIFIED }) return cancel()
                val code = codeFor(vault, item) ?: return cancel()
                done(FillResponses.filledCode(this, p.ids(FieldKind.OTP), item.title, code))
            }
            ACTION_CONFIRM -> {
                val p = parsed ?: return cancel()
                val app = p.origin as? Origin.App ?: return cancel()
                val item = vault.item(intent.getStringExtra(EXTRA_ITEM) ?: "") ?: return cancel()
                ui = Ui.Confirm(item.id, AutofillParse.label(this, app).ifEmpty { app.pkg }, app.pkg, fingerprint(app.certs.sorted().first()))
            }
            ACTION_PICK -> {
                val p = parsed ?: return cancel()
                ui = Ui.Pick(
                    when (val o = p.origin) {
                        is Origin.Web -> o.host
                        is Origin.App -> AutofillParse.label(this, o).ifEmpty { o.pkg }
                    },
                )
            }
            else -> cancel()
        }
    }

    private fun confirmed() {
        val vault = VaultSession.vault(this) ?: return cancel()
        val p = parsed ?: return cancel()
        val u = ui as? Ui.Confirm ?: return cancel()
        val item = vault.item(u.itemId) ?: return cancel()
        val stored = vault.put(Matching.remember(item, p.origin))
        VaultSession.changed()
        done(FillResponses.filledLogin(this, p, stored))
    }

    private fun picked(id: String) {
        val vault = VaultSession.vault(this) ?: return cancel()
        val p = parsed ?: return cancel()
        val item = vault.item(id) ?: return cancel()
        val stored = vault.put(Matching.remember(item, p.origin))
        VaultSession.changed()
        if (p.has(FieldKind.USERNAME, FieldKind.PASSWORD)) {
            done(FillResponses.filledLogin(this, p, stored))
        } else {
            val code = codeFor(vault, stored) ?: return cancel()
            done(FillResponses.filledCode(this, p.ids(FieldKind.OTP), stored.title, code))
        }
    }

    private fun codeFor(vault: Vault, item: org.vibeos.vibepass.vault.VaultItem): String? = try {
        val params = OtpParams.parse(item.totp)
        val code = params.code(System.currentTimeMillis() / 1000)
        if (params.type == OtpType.HOTP) {
            vault.put(VaultUiModel.nextCounter(item))
            VaultSession.changed()
        }
        code
    } catch (e: OtpFormatException) {
        Log.w(TAG, "code setup unreadable for ${item.id}")
        null
    }

    private fun fingerprint(hex: String) = hex.chunked(2).take(8).joinToString(":").uppercase() + "…"

    private fun done(result: Parcelable) {
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, result))
        finish()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    companion object {
        private const val TAG = "VibePassAutofill"
        const val ACTION_UNLOCK = "org.vibeos.vibepass.autofill.UNLOCK"
        const val ACTION_CONFIRM = "org.vibeos.vibepass.autofill.CONFIRM"
        const val ACTION_CODE = "org.vibeos.vibepass.autofill.CODE"
        const val ACTION_PICK = "org.vibeos.vibepass.autofill.PICK"
        const val ACTION_SAVE = "org.vibeos.vibepass.autofill.SAVE"
        const val EXTRA_ITEM = "item"
        const val EXTRA_TOKEN = "token"
    }
}
