/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

/**
 * The words the strip offers for the word being written. Words appear there only while a word is
 * being written; the rest of the time the strip holds its commands. [known] is whether the typed
 * word is a word as it stands; [suggestions] are the likeliest words, most likely first.
 */
data class WordStrip(val typed: String, val known: Boolean, val suggestions: List<String>)

/** Editing commands the field being typed into may support. */
enum class EditAction { Cut, Copy, SelectAll }

/**
 * Keyboard surface mode inferred from [android.view.inputmethod.EditorInfo.inputType].
 * P2.2 renders the 5-row round-ended Keypad for [Number] and [Phone] (`starHash = true`).
 */
enum class InputMode { Text, Number, Phone }

/**
 * Pure policy functions over Android `InputType` and `EditorInfo.imeOptions` bitmasks.
 * Constants mirror `android.text.InputType` and `android.view.inputmethod.EditorInfo`
 * verbatim so this policy runs directly in pure-JVM tests without Android stubs.
 */
object InputPolicy {
    // android.text.InputType bit constants
    const val TYPE_MASK_CLASS = 0x0000000f
    const val TYPE_MASK_VARIATION = 0x00000ff0
    const val TYPE_CLASS_TEXT = 0x00000001
    const val TYPE_CLASS_NUMBER = 0x00000002
    const val TYPE_CLASS_PHONE = 0x00000003
    const val TYPE_TEXT_FLAG_CAP_CHARACTERS = 0x00001000
    const val TYPE_TEXT_FLAG_CAP_WORDS = 0x00002000
    const val TYPE_TEXT_FLAG_CAP_SENTENCES = 0x00004000
    const val TYPE_TEXT_FLAG_NO_SUGGESTIONS = 0x00080000
    const val TYPE_TEXT_VARIATION_URI = 0x00000010
    const val TYPE_TEXT_VARIATION_EMAIL_ADDRESS = 0x00000020
    const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    const val TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS = 0x000000d0
    const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    const val TYPE_NUMBER_FLAG_SIGNED = 0x00001000
    const val TYPE_NUMBER_FLAG_DECIMAL = 0x00002000
    const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010

    // android.view.inputmethod.EditorInfo bit constants
    const val IME_MASK_ACTION = 0x000000ff
    const val IME_ACTION_UNSPECIFIED = 0x00000000
    const val IME_ACTION_NONE = 0x00000001
    const val IME_FLAG_NO_ENTER_ACTION = 0x40000000

    // android.R.id context-menu action IDs
    const val ID_SELECT_ALL = 0x0102001f
    const val ID_CUT = 0x01020020
    const val ID_COPY = 0x01020021

    const val CAP_FLAGS_MASK =
        TYPE_TEXT_FLAG_CAP_CHARACTERS or TYPE_TEXT_FLAG_CAP_WORDS or TYPE_TEXT_FLAG_CAP_SENTENCES

    const val MAX_RECOMPOSE_CHARS = 64
    const val COMPACT_HEIGHT_THRESHOLD_DP = 500

    /**
     * True for all Android password variations: text password, visible password, web password,
     * and numeric password. Used to suppress clipboard history and the Paste strip.
     */
    fun isPasswordField(inputType: Int): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return when (inputClass) {
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            TYPE_CLASS_NUMBER -> variation == TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /** Whether the clipboard history and Paste strip may be offered for this field. */
    fun allowsClipboard(inputType: Int): Boolean = !isPasswordField(inputType)

    /** Whether word suggestions may be offered: not passwords, URIs, emails, or no-suggestions fields. */
    fun allowsWords(inputType: Int): Boolean {
        if ((inputType and TYPE_MASK_CLASS) != TYPE_CLASS_TEXT) return false
        if ((inputType and TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return false
        return when (inputType and TYPE_MASK_VARIATION) {
            TYPE_TEXT_VARIATION_PASSWORD,
            TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TYPE_TEXT_VARIATION_WEB_PASSWORD,
            TYPE_TEXT_VARIATION_URI,
            TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            -> false
            else -> true
        }
    }

    /**
     * The key left of space on the letter pages: `@` in email fields, `/` in web address fields,
     * `,` elsewhere (owner 2026-12-22; Gboard does the same, without a `.com` key). As AOSP
     * LatinIME: KeyboardLayoutSet.getKeyboardMode (MODE_EMAIL for EMAIL_ADDRESS and
     * WEB_EMAIL_ADDRESS, MODE_URL for URI) and res/xml/key_comma.xml. The symbol pages keep the
     * comma, as LatinIME's row_symbols4.xml does.
     */
    fun commaKeyFor(inputType: Int): String {
        if ((inputType and TYPE_MASK_CLASS) != TYPE_CLASS_TEXT) return ","
        return when (inputType and TYPE_MASK_VARIATION) {
            TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            -> "@"
            TYPE_TEXT_VARIATION_URI -> "/"
            else -> ","
        }
    }

    /** Determines whether to show letters, numeric Keypad, or phone Keypad. */
    fun inputModeFor(inputType: Int): InputMode = when (inputType and TYPE_MASK_CLASS) {
        TYPE_CLASS_PHONE -> InputMode.Phone
        TYPE_CLASS_NUMBER -> InputMode.Number
        else -> InputMode.Text
    }

    /** True when a numeric field explicitly allows a decimal separator (`.`). */
    fun allowsDecimal(inputType: Int): Boolean =
        (inputType and TYPE_MASK_CLASS) == TYPE_CLASS_NUMBER &&
            (inputType and TYPE_NUMBER_FLAG_DECIMAL) != 0

    /** True when a numeric field explicitly allows a sign (`-`). */
    fun allowsSigned(inputType: Int): Boolean =
        (inputType and TYPE_MASK_CLASS) == TYPE_CLASS_NUMBER &&
            (inputType and TYPE_NUMBER_FLAG_SIGNED) != 0

    /** True only when a text field requests any auto-capitalisation mode. */
    fun allowsAutoCaps(inputType: Int): Boolean =
        (inputType and TYPE_MASK_CLASS) == TYPE_CLASS_TEXT &&
            (inputType and CAP_FLAGS_MASK) != 0

    /** Row 4 left-of-zero key on the numeric/phone keypad, or null when the slot stays empty. */
    fun numericRow4Left(inputMode: InputMode, allowDecimal: Boolean): String? = when (inputMode) {
        InputMode.Phone -> "+"
        InputMode.Number -> if (allowDecimal) "." else null
        InputMode.Text -> null
    }

    /** Row 4 right-of-zero key on the numeric/phone keypad, or null when the slot stays empty. */
    fun numericRow4Right(inputMode: InputMode, allowSigned: Boolean): String? = when (inputMode) {
        InputMode.Phone -> "-"
        InputMode.Number -> if (allowSigned) "-" else null
        InputMode.Text -> null
    }

    /**
     * Responsive vertical metrics for [NumericKeyboard]: 79 dp portrait keys (~10% taller keypad
     * with 6 dp row gaps matching the letter keyboard), capped compact height in landscape
     * (`screenHeightDp < 500`) so the input field stays visible.
     */
    fun numericLayoutMetrics(screenHeightDp: Int, showStrip: Boolean): NumericLayoutMetrics {
        val compact = screenHeightDp in 1 until COMPACT_HEIGHT_THRESHOLD_DP
        return if (compact) {
            val keyHeight = if (showStrip) 34 else 36
            val rowGap = 4
            val stripHeight = 36
            val topPadding = 6
            val bottomMin = 8
            val stripExtra = if (showStrip) stripHeight + rowGap else 0
            NumericLayoutMetrics(
                compact = true,
                keyHeightDp = keyHeight,
                rowGapDp = rowGap,
                stripHeightDp = stripHeight,
                topPaddingDp = topPadding,
                bottomMinDp = bottomMin,
                digitSp = 22,
                commandSp = 14,
                totalMinHeightDp = topPadding + stripExtra + keyHeight * 5 + rowGap * 4 + bottomMin,
            )
        } else {
            val keyHeight = 79
            val rowGap = 6
            val stripHeight = 48
            val topPadding = if (showStrip) 12 else 14
            val bottomMin = 22
            val stripExtra = if (showStrip) stripHeight + rowGap else 0
            NumericLayoutMetrics(
                compact = false,
                keyHeightDp = keyHeight,
                rowGapDp = rowGap,
                stripHeightDp = stripHeight,
                topPaddingDp = topPadding,
                bottomMinDp = bottomMin,
                digitSp = 32,
                commandSp = 17,
                totalMinHeightDp = topPadding + stripExtra + keyHeight * 5 + rowGap * 4 + bottomMin,
            )
        }
    }

    /**
     * Executes Cut / Copy / Select all cleanly across AOSP `TextView`, Jetpack Compose
     * `BasicTextField`, and custom `BaseInputConnection` implementations:
     * - Password fields NEVER execute Cut or Copy (blocking both `TextView` `VISIBLE_PASSWORD`
     *   bypasses and raw `getSelectedText()` clipboard leaks).
     * - Offers the field's own context-menu command first. When `performContextMenuAction` returns
     *   `false` (as Compose `RecordingInputConnection` / `StatelessInputConnection` do after
     *   dispatching synthesized `KEYCODE_CUT`/`KEYCODE_COPY`), checks whether selection cleared or
     *   the clipboard timestamp advanced before running the manual fallback so Cut/Copy never fires twice.
     */
    fun performEdit(action: EditAction, isPasswordField: Boolean, port: EditPort) {
        if (isPasswordField && (action == EditAction.Cut || action == EditAction.Copy)) return
        val id = when (action) {
            EditAction.Cut -> ID_CUT
            EditAction.Copy -> ID_COPY
            EditAction.SelectAll -> ID_SELECT_ALL
        }
        val prevClipTime = if (action == EditAction.Cut || action == EditAction.Copy) {
            port.currentClipTimestamp()
        } else {
            null
        }
        if (port.performContextMenuAction(id)) return
        when (action) {
            EditAction.SelectAll -> {
                val (length, selStart, selEnd) = port.getExtractedLengthAndSelection() ?: return
                if (selStart != 0 || selEnd != length) {
                    port.setSelection(0, length)
                }
            }
            EditAction.Cut -> {
                val remaining = port.getSelectedText()
                if (remaining.isNullOrEmpty()) return
                val nowClipTime = port.currentClipTimestamp()
                if (nowClipTime == null || nowClipTime == prevClipTime) {
                    port.writePlainClip(remaining)
                }
                port.commitEmpty()
            }
            EditAction.Copy -> {
                val nowClipTime = port.currentClipTimestamp()
                if (nowClipTime != null && nowClipTime != prevClipTime) return
                val selected = port.getSelectedText()
                if (selected.isNullOrEmpty()) return
                port.writePlainClip(selected)
            }
        }
    }

    /** The field's own action for Enter, or null when Enter should write a new line. */
    fun enterAction(imeOptions: Int): Int? {
        val action = imeOptions and IME_MASK_ACTION
        val noAction = (imeOptions and IME_FLAG_NO_ENTER_ACTION) != 0
        return if (!noAction && action != IME_ACTION_NONE && action != IME_ACTION_UNSPECIFIED) action else null
    }

    fun isWordChar(c: Char, hasPrecedingLetter: Boolean, language: KeyboardLanguage): Boolean =
        c.isLetter() || (c == '\'' && hasPrecedingLetter && language == KeyboardLanguage.English)

    /**
     * Extracts the immediately preceding word at the end of [beforeCursor] for backspace
     * re-composition. Returns `""` if no word ends at the cursor or if the word exceeds
     * [maxLen] (truncation boundary).
     */
    fun extractTrailingWord(
        beforeCursor: String,
        language: KeyboardLanguage,
        maxLen: Int = MAX_RECOMPOSE_CHARS,
    ): String {
        if (beforeCursor.isEmpty()) return ""
        var start = beforeCursor.length
        while (start > 0) {
            val c = beforeCursor[start - 1]
            val keep = if (c.isLetter()) {
                true
            } else if (c == '\'' && language == KeyboardLanguage.English) {
                // Only treat apostrophe as part of an English word when preceded by a letter.
                start >= 2 && beforeCursor[start - 2].isLetter()
            } else {
                false
            }
            if (!keep) break
            start--
        }
        val len = beforeCursor.length - start
        if (len == 0) return ""
        // If we hit the start of an over-fetched buffer, the token is longer than maxLen: skip.
        if (start == 0 && beforeCursor.length > maxLen) return ""
        return beforeCursor.substring(start)
    }
}

/** Vertical layout dimensions for [NumericKeyboard] in portrait and compact landscape modes. */
data class NumericLayoutMetrics(
    val compact: Boolean,
    val keyHeightDp: Int,
    val rowGapDp: Int,
    val stripHeightDp: Int,
    val topPaddingDp: Int,
    val bottomMinDp: Int,
    val digitSp: Int,
    val commandSp: Int,
    val totalMinHeightDp: Int,
)

/** Minimal facade over [android.view.inputmethod.InputConnection] + [android.content.ClipboardManager] for [InputPolicy.performEdit]. */
interface EditPort {
    fun performContextMenuAction(id: Int): Boolean
    fun getSelectedText(): String?
    fun getExtractedLengthAndSelection(): Triple<Int, Int, Int>?
    fun setSelection(start: Int, end: Int)
    fun commitEmpty()
    fun currentClipTimestamp(): Long?
    fun writePlainClip(text: String)
}

/**
 * Minimal facade over [android.view.inputmethod.InputConnection] so [ComposingController]
 * executes identically in production [VibeImeService] and in pure-JVM host tests.
 */
interface InputPort {
    fun commitText(text: CharSequence, newCursorPosition: Int)
    fun setComposingText(text: CharSequence, newCursorPosition: Int)
    fun finishComposingText()
    fun deleteSurroundingText(beforeLength: Int, afterLength: Int)
    fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int)
    fun getTextBeforeCursor(n: Int, flags: Int): CharSequence?
    fun getTextAfterCursor(n: Int, flags: Int): CharSequence?
    fun getSelectedText(flags: Int): CharSequence?
    fun beginBatchEdit()
    fun endBatchEdit()
}

/**
 * Real composing, zero-autocorrect commit, suggestion pick, and backspace re-composition engine.
 *
 * Rules enforced:
 * - Never autocorrects: Space, punctuation, Enter, cursor move, and language switch finish
 *   the typed word verbatim.
 * - A suggestion replaces the composing word (plus a trailing space) only when explicitly picked.
 * - Backspace into an immediately preceding finished word re-takes it as composing text when
 *   [wordsAllowed] is true and the cursor is at the end of that word (not mid-word).
 */
class ComposingController(
    var language: KeyboardLanguage = KeyboardLanguage.English,
    private val onComposingChanged: (String) -> Unit,
    private val onClearSuggestions: () -> Unit,
) {
    var wordsAllowed: Boolean = false
        private set

    var composing: String = ""
        private set

    fun reset(wordsAllowed: Boolean) {
        this.wordsAllowed = wordsAllowed
        clearWord()
    }

    /** A key's text. Letters build the word being written; anything else finishes it, verbatim. */
    fun commit(port: InputPort, text: String) {
        val c = text.singleOrNull()
        if (!wordsAllowed) {
            port.commitText(text, 1)
            return
        }
        if (c != null && InputPolicy.isWordChar(c, composing.isNotEmpty(), language)) {
            composing += text
            port.setComposingText(composing, 1)
            onComposingChanged(composing)
            return
        }
        if (composing.isEmpty()) {
            port.commitText(text, 1)
            return
        }
        // Space or punctuation finishes the composing word verbatim — never autocorrects.
        port.beginBatchEdit()
        port.commitText(composing, 1)
        port.commitText(text, 1)
        port.endBatchEdit()
        clearWord()
    }

    /** A word tapped in the strip: replaces the composing word, followed by a space. */
    fun pick(port: InputPort, word: String) {
        if (composing.isEmpty()) return
        port.beginBatchEdit()
        port.commitText(word, 1)
        port.commitText(" ", 1)
        port.endBatchEdit()
        clearWord()
    }

    /** Leaves the word being written exactly as typed and clears suggestions. */
    fun finishAsTyped(port: InputPort?) {
        if (composing.isEmpty()) return
        port?.finishComposingText()
        clearWord()
    }

    /**
     * Handles Delete/Backspace:
     * 1. If composing, shrinks composing text by one code point and updates suggestions.
     * 2. If text is selected, deletes the selection without re-composing.
     * 3. Otherwise deletes one code point before the cursor; if [wordsAllowed] and the cursor now
     *    stands at the end of a preceding word, re-takes that word as composing text.
     */
    fun delete(port: InputPort) {
        if (composing.isNotEmpty()) {
            composing = composing.substring(0, composing.offsetByCodePoints(composing.length, -1))
            if (composing.isEmpty()) {
                port.setComposingText("", 1)
                port.finishComposingText()
                clearWord()
            } else {
                port.setComposingText(composing, 1)
                onComposingChanged(composing)
            }
            return
        }
        if (!port.getSelectedText(0).isNullOrEmpty()) {
            port.commitText("", 1)
            return
        }

        if (!wordsAllowed) {
            port.deleteSurroundingTextInCodePoints(1, 0)
            return
        }

        // Read surrounding text BEFORE beginBatchEdit(): deferred-batch InputConnections such as
        // Jetpack Compose's RecordingInputConnection do not apply queued edits until endBatchEdit(),
        // so querying getTextBeforeCursor() inside a batch returns the pre-delete buffer.
        val after = port.getTextAfterCursor(1, 0)?.toString()
        val blockedAfter = !after.isNullOrEmpty() && after[0].isLetter()
        if (blockedAfter) {
            port.deleteSurroundingTextInCodePoints(1, 0)
            return
        }

        // Fetch up to MAX_RECOMPOSE_CHARS + 1 plus up to 2 UTF-16 code units for one deleted code point.
        val before = port.getTextBeforeCursor(InputPolicy.MAX_RECOMPOSE_CHARS + 3, 0)?.toString() ?: ""
        if (before.isEmpty()) {
            port.deleteSurroundingTextInCodePoints(1, 0)
            return
        }
        val cutIndex = before.offsetByCodePoints(before.length, -1)
        val deletedUtf16Len = before.length - cutIndex
        val postDeleteBefore = before.substring(0, cutIndex)
        val word = InputPolicy.extractTrailingWord(postDeleteBefore, language, InputPolicy.MAX_RECOMPOSE_CHARS)
        if (word.isNotEmpty()) {
            port.beginBatchEdit()
            port.deleteSurroundingText(deletedUtf16Len + word.length, 0)
            port.setComposingText(word, 1)
            port.endBatchEdit()
            composing = word
            onComposingChanged(word)
        } else {
            port.deleteSurroundingTextInCodePoints(1, 0)
        }
    }

    /**
     * Syncs composing state when the field reports a cursor or selection movement.
     * When [preFetchedBefore] is supplied (from a single `getSurroundingText` IPC), avoids an
     * extra `getTextBeforeCursor` round-trip.
     */
    fun onSelectionChanged(
        port: InputPort?,
        newSelStart: Int,
        newSelEnd: Int,
        preFetchedBefore: String? = null,
    ) {
        if (composing.isEmpty()) return
        val stillThere = newSelStart == newSelEnd && if (preFetchedBefore != null) {
            preFetchedBefore.endsWith(composing)
        } else {
            port?.getTextBeforeCursor(composing.length, 0)?.toString() == composing
        }
        if (!stillThere) {
            port?.finishComposingText()
            clearWord()
        }
    }

    fun clearWord() {
        composing = ""
        onClearSuggestions()
    }
}
