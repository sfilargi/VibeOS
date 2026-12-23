/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.inline.InlineContentView
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.design.ComposeViewOwner

/**
 * VibeOS system input method (`org.vibeos.keyboard/.VibeImeService`), replacing `LatinIME`.
 *
 * Production guarantees:
 * - Direct Boot aware: `KeyboardSettings` uses Device-Protected (DE) storage; `ClipboardHistory`
 *   defers Credential-Encrypted (CE) pinned-clip storage until `UserManager.isUserUnlocked`.
 * - Dual system subtypes (`en_US` and `el_GR`) kept in sync via [onCurrentInputMethodSubtypeChanged]
 *   and the keyboard's language key.
 * - Offline trie-indexed EN/EL dictionaries with zero autocorrect and zero learning.
 * - Backspace re-composition into an immediately preceding finished word via [ComposingController].
 * - Clipboard history and the Paste strip are hidden on all password fields.
 */
class VibeImeService : InputMethodService() {

    private val viewOwner = ComposeViewOwner()

    private lateinit var clipboard: ClipboardHistory
    private lateinit var settings: KeyboardSettings

    /** Whether the field has text selected: Cut and Copy are offered only then. */
    private var hasSelection by mutableStateOf(false)
    /** Whether the field holds any text: Select all is offered only then. */
    private var hasText by mutableStateOf(false)
    /** Whether the field asks for a capital at the cursor, such as at the start of a sentence. */
    private var autoCaps by mutableStateOf(false)
    /** Whether Enter performs the field's action (Search, Send…) rather than writing a new line. */
    private var enterIsAction by mutableStateOf(true)
    /** Whether clipboard history and Paste may be shown (false on all password variations). */
    private var clipboardAllowed by mutableStateOf(true)
    /** Whether the current field is any password variation (suppresses Cut, Copy, and Clipboard). */
    private var isPasswordField by mutableStateOf(false)
    /** Text vs Number vs Phone input mode. */
    private var inputMode by mutableStateOf(InputMode.Text)
    /** Whether numeric keypad offers `.` (`TYPE_NUMBER_FLAG_DECIMAL`). */
    private var allowDecimal by mutableStateOf(false)
    private var commaKey by mutableStateOf(",")
    /** Whether numeric keypad offers `-` (`TYPE_NUMBER_FLAG_SIGNED`). */
    private var allowSigned by mutableStateOf(false)
    /** Monotonic session counter incremented on non-restarting field switches to reset transient key state. */
    private var inputSessionId by mutableIntStateOf(0)
    private var words by mutableStateOf<WordStrip?>(null)

    /** Password manager chips for the focused field ([InlineAutofill]). */
    private var autofillChips by mutableStateOf<List<InlineContentView>>(emptyList())
    private val inlineAutofill by lazy { InlineAutofill(this) { autofillChips = it } }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var suggesting: Job? = null

    private val controller = ComposingController(
        onComposingChanged = { typed -> suggest(typed) },
        onClearSuggestions = {
            suggesting?.cancel()
            words = null
        },
    )

    override fun onCreate() {
        super.onCreate()
        viewOwner.onCreate()
        clipboard = ClipboardHistory.get(this)
        settings = KeyboardSettings.get(this)
        clipboard.setEnabled(settings.clipboardHistoryEnabled)

        // Align initial language with Android's active subtype if this IME is already bound to one.
        val imm = getSystemService(InputMethodManager::class.java)
        subtypeToLanguage(imm?.currentInputMethodSubtype)?.let { settings.setLanguage(it) }
        controller.language = settings.language

        // Keep clipboard listener & RAM buffer in sync with settings.
        scope.launch {
            snapshotFlow { settings.clipboardHistoryEnabled }.collect { enabled ->
                clipboard.setEnabled(enabled)
            }
        }

        // Load each language's dictionary once off the main thread; switching finishes composing verbatim.
        scope.launch {
            snapshotFlow { settings.language }.collect { language ->
                controller.finishAsTyped(inputPort())
                controller.language = language
                Dictionary.load(this@VibeImeService, language)
            }
        }
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decor -> viewOwner.attachTo(decor) }
        return viewOwner.createComposeView(this) {
            VibeTheme {
                VibeImeKeyboard(
                    onText = { commit(it) },
                    onDelete = { delete() },
                    onEnter = { enter() },
                    modifier = Modifier,
                    clipboard = if (clipboardAllowed) clipboard else null,
                    hasSelection = hasSelection,
                    hasText = hasText,
                    allowCopyCut = !isPasswordField,
                    onEdit = { edit(it) },
                    autoCaps = autoCaps,
                    enterIsAction = enterIsAction,
                    words = words,
                    onWord = { pick(it) },
                    inputMode = inputMode,
                    allowDecimal = allowDecimal,
                    commaKey = commaKey,
                    allowSigned = allowSigned,
                    inputSessionId = inputSessionId,
                    onSwitchLanguage = { switchLanguage() },
                    autofillStrip = autofillChips.takeIf { it.isNotEmpty() }?.let { chips ->
                        { AutofillStrip(chips) }
                    },
                )
            }
        }.apply {
            // Consume applied window insets at the IME input view boundary (MockIme.java:1113-1119;
            // WindowInsets.android.kt:114-118, 703).
            consumeWindowInsets = true
        }
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val lang = subtypeToLanguage(newSubtype) ?: return
        if (settings.setLanguage(lang)) {
            controller.finishAsTyped(inputPort())
            controller.language = lang
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val inputType = info?.inputType ?: 0
        isPasswordField = InputPolicy.isPasswordField(inputType)
        hasSelection = info != null && info.initialSelStart >= 0 && info.initialSelStart != info.initialSelEnd
        hasText = fieldHasText()
        enterIsAction = info != null && InputPolicy.enterAction(info.imeOptions) != null
        clipboard.setEnabled(settings.clipboardHistoryEnabled)
        clipboardAllowed = InputPolicy.allowsClipboard(inputType) && settings.clipboardHistoryEnabled
        inputMode = InputPolicy.inputModeFor(inputType)
        allowDecimal = InputPolicy.allowsDecimal(inputType)
        commaKey = InputPolicy.commaKeyFor(inputType)
        allowSigned = InputPolicy.allowsSigned(inputType)

        val allowWords = InputPolicy.allowsWords(inputType) && settings.wordSuggestionsEnabled
        controller.language = settings.language
        controller.reset(allowWords)
        words = null
        autoCaps = !hasSelection && capsAtCursor()
        if (!restarting) {
            inputSessionId++
        }
        // Always tick before rendering so expired sensitive clips never flash on first open.
        clipboard.tick()
        if (clipboardAllowed) {
            clipboard.capture()
        }
        viewOwner.onResume()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val ic = currentInputConnection
        val port = ic?.let { AndroidInputPort(it) }
        val selected = newSelStart != newSelEnd
        val beforeLen = maxOf(1, controller.composing.length)
        val surrounding = ic?.getSurroundingText(beforeLen, 1, 0)
        if (surrounding != null) {
            val preBefore = if (controller.composing.isNotEmpty()) {
                val t = surrounding.text
                val selMin = minOf(surrounding.selectionStart, surrounding.selectionEnd).coerceIn(0, t.length)
                t.subSequence(0, selMin).toString()
            } else {
                null
            }
            controller.onSelectionChanged(port, newSelStart, newSelEnd, preFetchedBefore = preBefore)
            hasSelection = selected
            hasText = selected || surrounding.text.isNotEmpty()
        } else {
            controller.onSelectionChanged(port, newSelStart, newSelEnd)
            hasSelection = selected
            hasText = fieldHasText()
        }
        autoCaps = !hasSelection && capsAtCursor()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        inlineAutofill.onStartInput()
    }

    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest =
        inlineAutofill.createRequest()

    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean =
        inlineAutofill.onResponse(response)

    override fun onFinishInputView(finishingInput: Boolean) {
        inlineAutofill.onFinishInputView(finishingInput)
        controller.finishAsTyped(inputPort())
        clipboard.tick()
        super.onFinishInputView(finishingInput)
        viewOwner.onPause()
        viewOwner.onStop()
    }

    override fun onDestroy() {
        inlineAutofill.destroy()
        scope.cancel()
        window?.window?.decorView?.let { decor -> viewOwner.detachFrom(decor) }
        viewOwner.onDestroy()
        super.onDestroy()
    }

    /** Never take over the whole screen in landscape: the text being written stays visible. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun switchLanguage() {
        val target = settings.switchLanguage()
        syncSystemSubtype(target)
    }

    /** Keeps Android's current IME subtype in step when the user taps the in-keyboard language key. */
    private fun syncSystemSubtype(target: KeyboardLanguage) {
        val imm = getSystemService(InputMethodManager::class.java) ?: return
        val selfInfo = imm.inputMethodList.firstOrNull { it.packageName == packageName } ?: return
        for (i in 0 until selfInfo.subtypeCount) {
            val subtype = selfInfo.getSubtypeAt(i)
            if (subtypeToLanguage(subtype) == target) {
                runCatching { switchInputMethod(selfInfo.id, subtype) }
                return
            }
        }
    }

    private fun subtypeToLanguage(subtype: InputMethodSubtype?): KeyboardLanguage? {
        if (subtype == null) return null
        @Suppress("DEPRECATION")
        val legacyLocale = subtype.locale
        return KeyboardLanguage.fromLocale(subtype.languageTag)
            ?: KeyboardLanguage.fromLocale(legacyLocale)
    }

    private fun capsAtCursor(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        if (!InputPolicy.allowsAutoCaps(type)) return false
        return (currentInputConnection?.getCursorCapsMode(type) ?: 0) != 0
    }

    private fun fieldHasText(): Boolean {
        if (hasSelection) return true
        val ic = currentInputConnection ?: return false
        val surrounding = ic.getSurroundingText(1, 1, 0)
        if (surrounding != null) return surrounding.text.isNotEmpty()
        return !ic.getTextBeforeCursor(1, 0).isNullOrEmpty() || !ic.getTextAfterCursor(1, 0).isNullOrEmpty()
    }

    private fun inputPort(): InputPort? {
        val ic = currentInputConnection ?: return null
        return AndroidInputPort(ic)
    }

    private fun commit(text: String) {
        val port = inputPort() ?: return
        controller.commit(port, text)
    }

    private fun suggest(typed: String) {
        val dictionary = Dictionary.cached(settings.language) ?: return
        suggesting?.cancel()
        suggesting = scope.launch {
            val p = withContext(Dispatchers.Default) { dictionary.propose(typed) }
            if (controller.composing == typed) {
                words = WordStrip(p.typed, p.known, p.suggestions)
            }
        }
    }

    private fun pick(word: String) {
        val port = inputPort() ?: return
        controller.pick(port, word)
    }

    private fun delete() {
        val port = inputPort() ?: return
        controller.delete(port)
    }

    /**
     * Cut, Copy and Select all are delegated via [InputPolicy.performEdit], which blocks Cut/Copy
     * on password fields and prevents Compose `RecordingInputConnection` double-firing.
     */
    private fun edit(action: EditAction) {
        if (isPasswordField && (action == EditAction.Cut || action == EditAction.Copy)) return
        controller.finishAsTyped(inputPort())
        val ic = currentInputConnection ?: return
        val cm = getSystemService(ClipboardManager::class.java)
        InputPolicy.performEdit(
            action = action,
            isPasswordField = isPasswordField,
            port = object : EditPort {
                override fun performContextMenuAction(id: Int): Boolean =
                    ic.performContextMenuAction(id)

                override fun getSelectedText(): String? =
                    ic.getSelectedText(0)?.toString()

                override fun getExtractedLengthAndSelection(): Triple<Int, Int, Int>? {
                    val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return null
                    val length = extracted.text?.length ?: return null
                    return Triple(length, extracted.selectionStart, extracted.selectionEnd)
                }

                override fun setSelection(start: Int, end: Int) {
                    ic.setSelection(start, end)
                }

                override fun commitEmpty() {
                    ic.commitText("", 1)
                }

                override fun currentClipTimestamp(): Long? = try {
                    cm?.primaryClipDescription?.timestamp?.takeIf { it > 0L }
                } catch (_: SecurityException) {
                    null
                }

                override fun writePlainClip(text: String) {
                    cm?.setPrimaryClip(ClipData.newPlainText("Text", text))
                }
            },
        )
    }

    /** Enter does what the field asks (Search, Send, Go…); otherwise it is a new line. */
    private fun enter() {
        controller.finishAsTyped(inputPort())
        val ic = currentInputConnection ?: return
        val action = InputPolicy.enterAction(currentInputEditorInfo?.imeOptions ?: 0)
        if (action != null) ic.performEditorAction(action) else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private class AndroidInputPort(private val ic: InputConnection) : InputPort {
        override fun commitText(text: CharSequence, newCursorPosition: Int) {
            ic.commitText(text, newCursorPosition)
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int) {
            ic.setComposingText(text, newCursorPosition)
        }

        override fun finishComposingText() {
            ic.finishComposingText()
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
            ic.deleteSurroundingText(beforeLength, afterLength)
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) {
            ic.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? =
            ic.getTextBeforeCursor(n, flags)

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? =
            ic.getTextAfterCursor(n, flags)

        override fun getSelectedText(flags: Int): CharSequence? =
            ic.getSelectedText(flags)

        override fun beginBatchEdit() {
            ic.beginBatchEdit()
        }

        override fun endBatchEdit() {
            ic.endBatchEdit()
        }
    }
}
