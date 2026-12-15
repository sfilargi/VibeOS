/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.rams.design.ComposeViewOwner

/**
 * RamsOS system input method (`org.vibeos.keyboard/.RamsImeService`), replacing `LatinIME`.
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
class RamsImeService : InputMethodService() {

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
    /** Text vs Number vs Phone input mode (consumed by P2.2 numeric Keypad). */
    private var inputMode by mutableStateOf(InputMode.Text)
    private var words by mutableStateOf<WordStrip?>(null)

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

        // Align initial language with Android's active subtype if this IME is already bound to one.
        val imm = getSystemService(InputMethodManager::class.java)
        subtypeToLanguage(imm?.currentInputMethodSubtype)?.let { settings.setLanguage(it) }
        controller.language = settings.language

        // Load each language's dictionary once off the main thread; switching finishes composing verbatim.
        scope.launch {
            snapshotFlow { settings.language }.collect { language ->
                controller.finishAsTyped(inputPort())
                controller.language = language
                Dictionary.load(this@RamsImeService, language)
            }
        }
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decor -> viewOwner.attachTo(decor) }
        return viewOwner.createComposeView(this) {
            RamsKeyboard(
                onText = { commit(it) },
                onDelete = { delete() },
                onEnter = { enter() },
                modifier = Modifier.navigationBarsPadding(),
                clipboard = if (clipboardAllowed) clipboard else null,
                hasSelection = hasSelection,
                hasText = hasText,
                onEdit = { edit(it) },
                autoCaps = autoCaps,
                enterIsAction = enterIsAction,
                words = words,
                onWord = { pick(it) },
                inputMode = inputMode,
                onSwitchLanguage = { switchLanguage() },
            )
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
        hasSelection = info != null && info.initialSelStart >= 0 && info.initialSelStart != info.initialSelEnd
        hasText = fieldHasText()
        enterIsAction = info != null && InputPolicy.enterAction(info.imeOptions) != null
        clipboardAllowed = InputPolicy.allowsClipboard(inputType) && settings.clipboardHistoryEnabled
        inputMode = InputPolicy.inputModeFor(inputType)

        val allowWords = InputPolicy.allowsWords(inputType) && settings.wordSuggestionsEnabled
        controller.language = settings.language
        controller.reset(allowWords)
        words = null
        autoCaps = capsAtCursor()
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
        controller.onSelectionChanged(inputPort(), newSelStart, newSelEnd)
        hasSelection = newSelStart != newSelEnd
        hasText = fieldHasText()
        autoCaps = !hasSelection && capsAtCursor()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        controller.finishAsTyped(inputPort())
        super.onFinishInputView(finishingInput)
        viewOwner.onPause()
    }

    override fun onDestroy() {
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
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return (currentInputConnection?.getCursorCapsMode(type) ?: 0) != 0
    }

    private fun fieldHasText(): Boolean {
        if (hasSelection) return true
        val ic = currentInputConnection ?: return false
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
     * Cut, Copy and Select all are first offered to the field as its own commands, so they behave
     * exactly as its menu would. A field that does not take them (Compose text fields, for one)
     * gets the same result done by hand through the input connection.
     */
    private fun edit(action: EditAction) {
        controller.finishAsTyped(inputPort())
        val ic = currentInputConnection ?: return
        val id = when (action) {
            EditAction.Cut -> android.R.id.cut
            EditAction.Copy -> android.R.id.copy
            EditAction.SelectAll -> android.R.id.selectAll
        }
        if (ic.performContextMenuAction(id)) return
        when (action) {
            EditAction.SelectAll -> {
                val length = ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.length ?: return
                ic.setSelection(0, length)
            }
            EditAction.Copy, EditAction.Cut -> {
                val selected = ic.getSelectedText(0)?.toString()
                if (selected.isNullOrEmpty()) return
                getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Text", selected))
                if (action == EditAction.Cut) ic.commitText("", 1)
            }
        }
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
