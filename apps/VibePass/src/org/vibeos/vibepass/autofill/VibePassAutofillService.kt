// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.util.Log
import org.vibeos.vibepass.ui.AutofillActivity
import org.vibeos.vibepass.vault.SaveLogins
import org.vibeos.vibepass.vault.VaultSession

/**
 * VibePass as the Android autofill service (AOSP AutofillService; Bitwarden's BitwardenAutofillService and
 * AutofillProcessorImpl do the same steps): parse the screen, answer with logins and codes for the verified
 * origin, and offer to save what was typed into password fields. Answers go to the keyboard's strip as chips
 * when the keyboard asks for inline suggestions, otherwise to the dropdown.
 */
class VibePassAutofillService : AutofillService() {

    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        val parsed = structure?.let { AutofillParse.parse(this, it) }
        if (parsed == null) {
            callback.onSuccess(null)
            return
        }
        val vault = VaultSession.vault(this)
        val response = if (vault == null) {
            if (!VaultSession.isSetUp(this)) null else FillResponses.locked(this, parsed, request.inlineSuggestionsRequest)
        } else {
            FillResponses.build(this, vault, parsed, request.inlineSuggestionsRequest)
        }
        callback.onSuccess(response)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        val parsed = structure?.let { AutofillParse.parse(this, it) }
        val password = parsed?.value(FieldKind.PASSWORD, FieldKind.NEW_PASSWORD)
        if (parsed == null || password == null) {
            callback.onSuccess()
            return
        }
        // Username may be on an earlier screen (two-step sign-in): look through every context of this session.
        val username = parsed.value(FieldKind.USERNAME) ?: request.fillContexts.asReversed().firstNotNullOfOrNull { ctx ->
            AutofillParse.parse(this, ctx.structure)?.takeIf { it.origin == parsed.origin }?.value(FieldKind.USERNAME)
        }.orEmpty()
        val pending = SaveLogins.Pending(parsed.origin, username, password, AutofillParse.label(this, parsed.origin))
        val vault = VaultSession.vault(this)
        if (vault != null) {
            SaveLogins.save(vault, pending)
            VaultSession.changed()
            callback.onSuccess()
            return
        }
        // Locked: keep the values in this process only and let the unlock screen finish the save.
        val token = SaveLogins.hold(pending)
        val intent = Intent(this, AutofillActivity::class.java).setAction(AutofillActivity.ACTION_SAVE)
            .putExtra(AutofillActivity.EXTRA_TOKEN, token)
        val sender = PendingIntent.getActivity(this, token.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT).intentSender
        Log.i(TAG, "save waits for unlock")
        callback.onSuccess(sender)
    }

    companion object {
        private const val TAG = "VibePassAutofill"
    }
}
