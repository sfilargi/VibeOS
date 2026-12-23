// SPDX-License-Identifier: GPL-3.0-only
package org.vibeos.vibepass.autofill

import android.app.PendingIntent
import android.app.slice.Slice
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.graphics.drawable.Icon
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import org.vibeos.vibepass.R
import org.vibeos.vibepass.match.Match
import org.vibeos.vibepass.match.Matching
import org.vibeos.vibepass.match.Trust
import org.vibeos.vibepass.ui.AutofillActivity
import org.vibeos.vibepass.vault.Vault
import org.vibeos.vibepass.vault.VaultItem
import java.util.concurrent.atomic.AtomicInteger

/**
 * Builds autofill answers (structure as Bitwarden's FillResponseBuilderImpl / FilledDataBuilderImpl: one dataset per
 * login, a menu RemoteViews plus an inline chip per dataset, SaveInfo on password fields):
 *  - locked vault: one "Unlock VibePass" entry; [AutofillActivity] unlocks and returns the real answer;
 *  - a matching login with a confirmed origin: filled directly;
 *  - a login naming the app but with no confirmed certificate: behind [AutofillActivity]'s confirmation;
 *  - code fields: one entry per verified login with a code, computed when tapped so it is fresh;
 *  - always last: "Search VibePass", to pick any login (and link it to this app or site).
 */
object FillResponses {

    private val requestCodes = AtomicInteger(1)

    fun locked(context: Context, parsed: ParsedRequest, inline: InlineSuggestionsRequest?): FillResponse {
        val title = context.getString(R.string.autofill_unlock)
        val sender = sender(context, AutofillActivity.ACTION_UNLOCK)
        return FillResponse.Builder()
            .setAuthentication(parsed.allIds.toTypedArray(), sender, presentations(context, title, null, inline, 0, pinned = false))
            .apply { saveInfo(parsed)?.let(::setSaveInfo) }
            .build()
    }

    /** Null when there is nothing to offer and nothing to save. */
    fun build(context: Context, vault: Vault, parsed: ParsedRequest, inline: InlineSuggestionsRequest?): FillResponse? {
        val b = FillResponse.Builder()
        var n = 0
        val matches = Matching.matches(vault.items(), parsed.origin)
        val loginIds = parsed.ids(FieldKind.USERNAME, FieldKind.PASSWORD)
        if (loginIds.isNotEmpty()) {
            for (m in matches.filter { it.item.password.isNotEmpty() || it.item.username.isNotEmpty() }) {
                b.addDataset(loginDataset(context, parsed, m, inline, n++))
            }
        }
        val otpIds = parsed.ids(FieldKind.OTP)
        if (otpIds.isNotEmpty()) {
            for (m in matches.filter { it.item.totp.isNotEmpty() && it.trust == Trust.VERIFIED }) {
                b.addDataset(otpDataset(context, otpIds, m.item, inline, n++))
            }
        }
        val fillable = parsed.ids(FieldKind.USERNAME, FieldKind.PASSWORD, FieldKind.OTP)
        if (fillable.isNotEmpty()) {
            val search = Dataset.Builder(presentations(context, context.getString(R.string.autofill_search), null, inline, n++, pinned = false))
            for (id in fillable) search.setField(id, null)
            search.setAuthentication(sender(context, AutofillActivity.ACTION_PICK))
            b.addDataset(search.build())
        }
        val save = saveInfo(parsed)
        if (n == 0 && save == null) return null
        save?.let(b::setSaveInfo)
        return b.build()
    }

    /** A filled login dataset (also returned by [AutofillActivity] after a confirmation or a pick). */
    fun loginDataset(context: Context, parsed: ParsedRequest, m: Match, inline: InlineSuggestionsRequest?, index: Int): Dataset {
        val item = m.item
        val p = presentations(context, item.title, item.username.ifEmpty { null }, inline, index, pinned = false)
        val d = Dataset.Builder(p)
        if (m.trust == Trust.VERIFIED) {
            for (id in parsed.ids(FieldKind.USERNAME)) d.setField(id, field(item.username, filterable = true))
            for (id in parsed.ids(FieldKind.PASSWORD)) d.setField(id, field(item.password, filterable = false))
        } else {
            for (id in parsed.ids(FieldKind.USERNAME, FieldKind.PASSWORD)) d.setField(id, null)
            d.setAuthentication(sender(context, AutofillActivity.ACTION_CONFIRM) { putExtra(AutofillActivity.EXTRA_ITEM, item.id) })
        }
        return d.build()
    }

    /** Values for a login, for [AutofillActivity] results. */
    fun filledLogin(context: Context, parsed: ParsedRequest, item: VaultItem): Dataset {
        val d = Dataset.Builder(presentations(context, item.title, item.username.ifEmpty { null }, null, 0, pinned = false))
        for (id in parsed.ids(FieldKind.USERNAME)) d.setField(id, field(item.username, filterable = true))
        for (id in parsed.ids(FieldKind.PASSWORD)) d.setField(id, field(item.password, filterable = false))
        if (parsed.ids(FieldKind.USERNAME, FieldKind.PASSWORD).isEmpty()) {
            for (id in parsed.ids(FieldKind.OTP)) d.setField(id, null)
        }
        return d.build()
    }

    fun filledCode(context: Context, ids: List<AutofillId>, title: String, code: String): Dataset {
        val d = Dataset.Builder(presentations(context, title, null, null, 0, pinned = false))
        for (id in ids) d.setField(id, field(code, filterable = false))
        return d.build()
    }

    private fun otpDataset(context: Context, ids: List<AutofillId>, item: VaultItem, inline: InlineSuggestionsRequest?, index: Int): Dataset {
        val d = Dataset.Builder(presentations(context, context.getString(R.string.autofill_code_title), item.title, inline, index, pinned = false))
        for (id in ids) d.setField(id, null)
        d.setAuthentication(sender(context, AutofillActivity.ACTION_CODE) { putExtra(AutofillActivity.EXTRA_ITEM, item.id) })
        return d.build()
    }

    private fun saveInfo(parsed: ParsedRequest): SaveInfo? {
        val passwords = parsed.ids(FieldKind.PASSWORD, FieldKind.NEW_PASSWORD)
        if (passwords.isEmpty()) return null
        val users = parsed.ids(FieldKind.USERNAME)
        val type = SaveInfo.SAVE_DATA_TYPE_PASSWORD or (if (users.isEmpty()) 0 else SaveInfo.SAVE_DATA_TYPE_USERNAME)
        return SaveInfo.Builder(type, passwords.toTypedArray())
            .apply { if (users.isNotEmpty()) setOptionalIds(users.toTypedArray()) }
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            .build()
    }

    private fun field(value: String, filterable: Boolean): Field = Field.Builder()
        .setValue(AutofillValue.forText(value))
        .apply { if (!filterable) setFilter(null) }
        .build()

    private fun sender(context: Context, action: String, extras: Intent.() -> Unit = {}): IntentSender {
        val intent = Intent(context, AutofillActivity::class.java).setAction(action).apply(extras)
        return PendingIntent.getActivity(
            context, requestCodes.incrementAndGet(), intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
        ).intentSender
    }

    private fun presentations(context: Context, title: String, subtitle: String?, inline: InlineSuggestionsRequest?, index: Int, pinned: Boolean): Presentations {
        val menu = RemoteViews(context.packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(R.id.autofill_subtitle, subtitle.orEmpty())
            setViewVisibility(R.id.autofill_subtitle, if (subtitle == null) android.view.View.GONE else android.view.View.VISIBLE)
        }
        val b = Presentations.Builder().setMenuPresentation(menu)
        inlinePresentation(context, title, subtitle, inline, index, pinned)?.let(b::setInlinePresentation)
        return b.build()
    }

    /** InlineSuggestionUi v1 chip (the style our keyboard asks for, InlineAutofill.kt), as Bitwarden builds them. */
    private fun inlinePresentation(context: Context, title: String, subtitle: String?, inline: InlineSuggestionsRequest?, index: Int, pinned: Boolean): InlinePresentation? {
        inline ?: return null
        if (index >= inline.maxSuggestionCount) return null
        val specs = inline.inlinePresentationSpecs
        if (specs.isEmpty()) return null
        val spec: InlinePresentationSpec = specs[minOf(index, specs.size - 1)]
        if (!UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)) return null
        val attribution = PendingIntent.getActivity(
            context, 0, Intent(context, org.vibeos.vibepass.ui.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val content = InlineSuggestionUi.newContentBuilder(attribution)
            .setTitle(title)
            .apply { if (subtitle != null) setSubtitle(subtitle) }
            .setStartIcon(Icon.createWithResource(context, R.drawable.ic_key))
            .setContentDescription(listOfNotNull(title, subtitle).joinToString(", "))
            .build()
        val slice: Slice = content.slice
        return InlinePresentation(slice, spec, pinned)
    }
}
