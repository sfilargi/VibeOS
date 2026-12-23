/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.util.TypedValue
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.inline.InlineContentView
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.icons.VibeIcons
import java.util.TreeMap
import java.util.concurrent.Executors

/**
 * Inline autofill in the keyboard strip: the password manager (Bitwarden, the autofill service)
 * puts its logins for the focused field into our strip as chips; tapping one fills the field.
 * Owner 2026-12-22: "we need bitwarden integrated in our keyboard ... click on a 'key' to insert
 * the value from bitwarden ... like apple has for its password manager".
 *
 * This is the platform's IME inline suggestion API, written the way AOSP's sample keyboard does
 * it (`development/samples/AutofillKeyboard/.../AutofillImeService.java`): the IME sends an
 * [InlineSuggestionsRequest] with its chip style, the autofill service answers with
 * [InlineSuggestion]s, the IME inflates each into an [InlineContentView] (rendered by the
 * service, so the keyboard never sees the password) and shows them in its strip.
 */
internal class InlineAutofill(
    private val context: Context,
    private val onChips: (List<InlineContentView>) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val inflateExecutor = Executors.newSingleThreadExecutor()
    private var responseState = ResponseState.RESET
    private var pendingResponse: Runnable? = null
    private var delayedDeletion: Runnable? = null

    /** Sample's ResponseState: a response can arrive just before the new field's start. */
    private enum class ResponseState { RESET, RECEIVE_RESPONSE, START_INPUT }

    /** [android.inputmethodservice.InputMethodService.onCreateInlineSuggestionsRequest]. */
    fun createRequest(): InlineSuggestionsRequest {
        val chipBackground = Icon.createWithResource(context, org.vibeos.keyboard.lib.R.drawable.vibe_autofill_chip)
        val cream = Color.parseColor("#FFF4ECDB")
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBackground)
                    .setPadding(0, 0, 0, 0)
                    .build(),
            )
            .setChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBackground)
                    .setPadding(px(12), 0, px(12), 0)
                    .build(),
            )
            .setStartIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, px(8), 0).build())
            .setTitleStyle(
                TextViewStyle.Builder()
                    .setLayoutMargin(0, 0, px(6), 0)
                    .setTextColor(cream)
                    .setTextSize(15f)
                    .build(),
            )
            .setSubtitleStyle(
                TextViewStyle.Builder()
                    .setLayoutMargin(0, 0, px(6), 0)
                    .setTextColor(Color.argb(0x99, 0xF4, 0xEC, 0xDB)) // 60 % cream
                    .setTextSize(15f)
                    .build(),
            )
            .setEndIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).build())
            .build()
        val styles = UiVersions.newStylesBuilder().addStyle(style).build()
        val height = px(VibeKeyboardMetrics.StripButtonHeight.value.toInt())
        val maxWidth = context.resources.displayMetrics.widthPixels
        val spec = InlinePresentationSpec.Builder(Size(px(48), height), Size(maxWidth, height))
            .setStyle(styles)
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(MAX_CHIPS)
            .build()
    }

    /** [android.inputmethodservice.InputMethodService.onInlineSuggestionsResponse]. */
    fun onResponse(response: InlineSuggestionsResponse): Boolean {
        cancelDelayedDeletion()
        pendingResponse?.let(handler::removeCallbacks)
        val suggestions = response.inlineSuggestions
        responseState = ResponseState.RECEIVE_RESPONSE
        val pending = Runnable {
            pendingResponse = null
            if (responseState == ResponseState.START_INPUT && suggestions.isEmpty()) {
                scheduleDelayedDeletion()
            } else {
                inflateThenShow(suggestions)
            }
            responseState = ResponseState.RESET
        }
        pendingResponse = pending
        handler.post(pending)
        return true
    }

    /** [android.inputmethodservice.InputMethodService.onStartInput]. */
    fun onStartInput() {
        responseState = if (responseState == ResponseState.RECEIVE_RESPONSE) {
            ResponseState.START_INPUT
        } else {
            ResponseState.RESET
        }
    }

    /** [android.inputmethodservice.InputMethodService.onFinishInputView]. */
    fun onFinishInputView(finishingInput: Boolean) {
        if (!finishingInput) onChips(emptyList())
    }

    fun destroy() {
        pendingResponse?.let(handler::removeCallbacks)
        cancelDelayedDeletion()
        inflateExecutor.shutdown()
    }

    private fun inflateThenShow(suggestions: List<InlineSuggestion>) {
        if (suggestions.isEmpty()) {
            onChips(emptyList())
            return
        }
        val ready = TreeMap<Int, InlineContentView?>()
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        suggestions.forEachIndexed { index, suggestion ->
            suggestion.inflate(context, size, inflateExecutor) { view ->
                handler.post {
                    if (view == null) Log.w(TAG, "Autofill chip $index did not inflate")
                    ready[index] = view
                    if (ready.size == suggestions.size) {
                        onChips(ready.values.filterNotNull())
                    }
                }
            }
        }
    }

    private fun scheduleDelayedDeletion() {
        if (delayedDeletion != null) return
        val deletion = Runnable {
            delayedDeletion = null
            onChips(emptyList())
        }
        delayedDeletion = deletion
        handler.postDelayed(deletion, DELETION_DELAY_MS)
    }

    private fun cancelDelayedDeletion() {
        delayedDeletion?.let(handler::removeCallbacks)
        delayedDeletion = null
    }

    private fun px(dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

    private companion object {
        const val TAG = "VibeInlineAutofill"
        const val MAX_CHIPS = 6

        /** Sample's 200 ms grace before an empty response clears the strip. */
        const val DELETION_DELAY_MS = 200L
    }
}

/**
 * The strip while the password manager has chips: a key icon, then the chips (scrolling
 * sideways when they don't fit). Each chip is the service's own [InlineContentView].
 */
@Composable
fun RowScope.AutofillStrip(chips: List<InlineContentView>) {
    Box(
        Modifier
            .fillMaxHeight()
            .padding(end = 8.dp)
            .semantics { contentDescription = "Saved passwords" },
        contentAlignment = Alignment.Center,
    ) {
        VibeIcon(VibeIcons.Key, 20.dp)
    }
    Row(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            key(chip) {
                AndroidView(factory = { chip.also { (it.parent as? ViewGroup)?.removeView(it) } })
            }
        }
    }
}
