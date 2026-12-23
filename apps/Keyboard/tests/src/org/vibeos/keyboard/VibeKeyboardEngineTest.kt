/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Pure-JVM host tests running the real production VibeKeyboard engine classes:
 * [Dictionary], [KeyboardLanguage], [KeyboardSettingsCore], [ClipboardHistoryCore],
 * [InputPolicy], and [ComposingController].
 */
class VibeKeyboardEngineTest {

    companion object {
        private lateinit var enDict: Dictionary
        private lateinit var elDict: Dictionary

        @JvmStatic
        @BeforeClass
        fun loadDictionaries() {
            val dictDir = File(System.getProperty("vibe.keyboard.dictDir") ?: "assets/dict")
            enDict = File(dictDir, "en.txt").bufferedReader().use {
                Dictionary.fromReader(KeyboardLanguage.English, it)
            }
            elDict = File(dictDir, "el.txt").bufferedReader().use {
                Dictionary.fromReader(KeyboardLanguage.Greek, it)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Dictionary: EN/EL spelling, accents, apostrophes, case shaping, latency
    // -------------------------------------------------------------------------

    @Test
    fun englishApostropheAndSpellingProposals() {
        val dont = enDict.propose("dont")
        assertFalse("dont without apostrophe is not an exact known word", dont.known)
        assertEquals("don't", dont.suggestions.firstOrNull())

        val capDont = enDict.propose("Dont")
        assertEquals("Don't", capDont.suggestions.firstOrNull())

        val upperDont = enDict.propose("DONT")
        assertEquals("DON'T", upperDont.suggestions.firstOrNull())

        val wrld = enDict.propose("wrld")
        assertFalse(wrld.known)
        assertEquals("world", wrld.suggestions.firstOrNull())

        val tehre = enDict.propose("tehre")
        assertFalse(tehre.known)
        assertEquals("there", tehre.suggestions.firstOrNull())

        val photogrph = enDict.propose("photogrph")
        assertEquals("photograph", photogrph.suggestions.firstOrNull())

        // Known word is marked known and never repeated in suggestions.
        val hello = enDict.propose("hello")
        assertTrue(hello.known)
        assertFalse(hello.suggestions.contains("hello"))
    }

    @Test
    fun greekAccentFoldingAndProposals() {
        val thanks = elDict.propose("ευχαριστω")
        assertFalse("unaccented Greek word should not be marked exact-known", thanks.known)
        assertEquals("ευχαριστώ", thanks.suggestions.firstOrNull())

        val goodMorning = elDict.propose("καλημερα")
        assertEquals("καλημέρα", goodMorning.suggestions.firstOrNull())

        val phone = elDict.propose("τηλεφωνο")
        assertEquals("τηλέφωνο", phone.suggestions.firstOrNull())

        // Two-edit typo on a 9-letter Greek word still recovers the accented word.
        val typo = elDict.propose("ευχαρσιτβ")
        assertEquals("ευχαριστώ", typo.suggestions.firstOrNull())

        // All-caps Greek suggestion strips tonos per Greek orthography.
        val caps = elDict.propose("ΚΑΛΗΜΕΡΑ")
        assertFalse(caps.suggestions.contains("ΚΑΛΗΜΈΡΑ"))

        // Known accented Greek word is marked known and never repeated.
        val exact = elDict.propose("είναι")
        assertTrue(exact.known)
        assertFalse(exact.suggestions.contains("είναι"))
    }

    @Test
    fun dictionaryLookupLatencyUnderFiveMillisecondsP95() {
        val enInputs = listOf(
            "hello", "tehre", "becuse", "tmoerow", "importnt", "difficlt",
            "photogrph", "governmnt", "understand", "congratul", "phtogrpah",
            "govrnmnet", "definately", "accomodate", "xzqwkjhgfd",
        )
        val elInputs = listOf(
            "ευχαριστω", "καλημερα", "παρακαλω", "συγγνωμη", "τηλεφωνο",
            "ελληνικα", "υπολογιστ", "καληνυχτα", "μεσημερι", "διευθυνση",
            "ευχαρσιτβ", "τηλεφωον", "διευθνση", "ξψωβνμζχψω",
        )

        // Warm up JIT on both dictionaries.
        repeat(5) {
            enInputs.forEach { enDict.propose(it) }
            elInputs.forEach { elDict.propose(it) }
        }

        val samplesMs = ArrayList<Double>(enInputs.size * 10 + elInputs.size * 10)
        repeat(10) {
            for (word in enInputs) {
                val t0 = System.nanoTime()
                enDict.propose(word)
                samplesMs += (System.nanoTime() - t0) / 1_000_000.0
            }
            for (word in elInputs) {
                val t0 = System.nanoTime()
                elDict.propose(word)
                samplesMs += (System.nanoTime() - t0) / 1_000_000.0
            }
        }
        samplesMs.sort()
        val p50 = samplesMs[samplesMs.size / 2]
        val p95 = samplesMs[(samplesMs.size * 0.95).toInt().coerceAtMost(samplesMs.lastIndex)]
        val max = samplesMs.last()
        println("Dictionary latency (5-10 letters EN+EL, n=${samplesMs.size}): P50=%.3f ms, P95=%.3f ms, Max=%.3f ms".format(p50, p95, max))
        assertTrue("Expected P95 < 5.0 ms, got %.3f ms".format(p95), p95 < 5.0)
    }

    // -------------------------------------------------------------------------
    // ComposingController: zero autocorrect + backspace re-composition
    // -------------------------------------------------------------------------

    @Test
    fun zeroAutocorrectOnSpacePunctuationAndEnter() {
        val port = FakeInputPort()
        var lastSuggested: String? = null
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = { lastSuggested = it },
            onClearSuggestions = { lastSuggested = null },
        )
        controller.reset(wordsAllowed = true)

        // Type "dont" -> proposals include "don't", then press Space -> MUST write "dont " verbatim.
        "dont".forEach { controller.commit(port, it.toString()) }
        assertEquals("dont", controller.composing)
        assertEquals("dont", lastSuggested)
        assertEquals("don't", enDict.propose(lastSuggested!!).suggestions.first())

        controller.commit(port, " ")
        assertEquals("dont ", port.text)
        assertEquals("", controller.composing)
        assertNull(lastSuggested)
        assertNull(port.composingRange)

        // Type "tehre" then "." -> MUST write "tehre." verbatim.
        "tehre".forEach { controller.commit(port, it.toString()) }
        controller.commit(port, ".")
        assertEquals("dont tehre.", port.text)
        assertEquals("", controller.composing)

        // Type "wrld" then finishAsTyped (Enter / language switch) -> MUST remain "wrld".
        controller.commit(port, " ")
        "wrld".forEach { controller.commit(port, it.toString()) }
        controller.finishAsTyped(port)
        assertEquals("dont tehre. wrld", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)
    }

    @Test
    fun explicitPickReplacesComposingWordWithSpace() {
        val port = FakeInputPort()
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = {},
            onClearSuggestions = {},
        )
        controller.reset(wordsAllowed = true)

        "dont".forEach { controller.commit(port, it.toString()) }
        controller.pick(port, "don't")
        assertEquals("don't ", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)
    }

    @Test
    fun backspaceRecomposesImmediatelyPrecedingWord() {
        val port = FakeInputPort()
        val suggestionsHistory = mutableListOf<String>()
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = { suggestionsHistory += it },
            onClearSuggestions = {},
        )
        controller.reset(wordsAllowed = true)

        // Type "hello " (finished word followed by space).
        "hello".forEach { controller.commit(port, it.toString()) }
        controller.commit(port, " ")
        assertEquals("hello ", port.text)
        assertEquals("", controller.composing)
        suggestionsHistory.clear()

        // First backspace deletes the space and re-composes "hello".
        controller.delete(port)
        assertEquals("hello", port.text)
        assertEquals("hello", controller.composing)
        assertEquals(0..5, port.composingRange)
        assertEquals(listOf("hello"), suggestionsHistory)

        // Second backspace shrinks composing to "hell".
        controller.delete(port)
        assertEquals("hell", port.text)
        assertEquals("hell", controller.composing)
        assertEquals(0..4, port.composingRange)
        assertEquals(listOf("hello", "hell"), suggestionsHistory)
    }

    @Test
    fun backspaceRecompositionHandlesEnglishApostrophesAndGuards() {
        val port = FakeInputPort()
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = {},
            onClearSuggestions = {},
        )
        controller.reset(wordsAllowed = true)

        // Preceding contraction "don't " -> backspace deletes space and recomposes "don't".
        port.setTextAndCursor("I don't ", cursor = 8)
        controller.delete(port)
        assertEquals("I don't", port.text)
        assertEquals("don't", controller.composing)
        assertEquals(2..7, port.composingRange)

        // Cursor in the middle of a word ("hel|lo"): backspace deletes 'l', does NOT recompose mid-word.
        controller.reset(wordsAllowed = true)
        port.setTextAndCursor("hello", cursor = 3)
        controller.delete(port)
        assertEquals("helo", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)

        // Selected text: backspace deletes selection without recomposing adjacent word.
        controller.reset(wordsAllowed = true)
        port.setTextAndSelection("hello world", selStart = 5, selEnd = 11)
        controller.delete(port)
        assertEquals("hello", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)

        // Password / no-suggestions field: backspace NEVER recomposes.
        controller.reset(wordsAllowed = false)
        port.setTextAndCursor("secret ", cursor = 7)
        controller.delete(port)
        assertEquals("secret", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)
    }

    // -------------------------------------------------------------------------
    // InputPolicy: password clipboard suppression & input mode detection
    // -------------------------------------------------------------------------

    @Test
    fun passwordFieldsSuppressClipboardAndWordSuggestions() {
        val textPassword = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_PASSWORD
        val visiblePassword = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        val webPassword = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_WEB_PASSWORD
        val numberPassword = InputPolicy.TYPE_CLASS_NUMBER or InputPolicy.TYPE_NUMBER_VARIATION_PASSWORD

        for (type in listOf(textPassword, visiblePassword, webPassword, numberPassword)) {
            assertTrue("Expected password for 0x${type.toString(16)}", InputPolicy.isPasswordField(type))
            assertFalse("Clipboard must be hidden for 0x${type.toString(16)}", InputPolicy.allowsClipboard(type))
            assertFalse("Word suggestions must be off for 0x${type.toString(16)}", InputPolicy.allowsWords(type))
        }

        // Plain text allows both clipboard and words.
        assertFalse(InputPolicy.isPasswordField(InputPolicy.TYPE_CLASS_TEXT))
        assertTrue(InputPolicy.allowsClipboard(InputPolicy.TYPE_CLASS_TEXT))
        assertTrue(InputPolicy.allowsWords(InputPolicy.TYPE_CLASS_TEXT))

        // URI / Email / No-suggestions suppress words but still allow clipboard paste.
        val uriType = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_URI
        val emailType = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val noSugType = InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        for (type in listOf(uriType, emailType, noSugType)) {
            assertFalse(InputPolicy.isPasswordField(type))
            assertTrue(InputPolicy.allowsClipboard(type))
            assertFalse(InputPolicy.allowsWords(type))
        }

        // Number and phone modes map cleanly for P2.2 Keypad integration.
        assertEquals(InputMode.Number, InputPolicy.inputModeFor(InputPolicy.TYPE_CLASS_NUMBER))
        assertEquals(InputMode.Number, InputPolicy.inputModeFor(numberPassword))
        assertEquals(InputMode.Phone, InputPolicy.inputModeFor(InputPolicy.TYPE_CLASS_PHONE))
        assertEquals(InputMode.Text, InputPolicy.inputModeFor(InputPolicy.TYPE_CLASS_TEXT))
    }

    @Test
    fun emailAndWebAddressFieldsSwapTheKeyLeftOfSpace() {
        val text = InputPolicy.TYPE_CLASS_TEXT
        assertEquals("@", InputPolicy.commaKeyFor(text or InputPolicy.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertEquals("@", InputPolicy.commaKeyFor(text or InputPolicy.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertEquals("/", InputPolicy.commaKeyFor(text or InputPolicy.TYPE_TEXT_VARIATION_URI))
        assertEquals(",", InputPolicy.commaKeyFor(text))
        assertEquals(",", InputPolicy.commaKeyFor(text or InputPolicy.TYPE_TEXT_VARIATION_PASSWORD))
        assertEquals(",", InputPolicy.commaKeyFor(text or InputPolicy.TYPE_TEXT_FLAG_CAP_SENTENCES))
        // 0x10 is TYPE_NUMBER_VARIATION_PASSWORD in the number class, not a web address.
        assertEquals(",", InputPolicy.commaKeyFor(InputPolicy.TYPE_CLASS_NUMBER or InputPolicy.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test
    fun inputPolicyBitConstantsMatchAndroidSdk() {
        assertEquals(android.text.InputType.TYPE_MASK_CLASS, InputPolicy.TYPE_MASK_CLASS)
        assertEquals(android.text.InputType.TYPE_MASK_VARIATION, InputPolicy.TYPE_MASK_VARIATION)
        assertEquals(android.text.InputType.TYPE_CLASS_TEXT, InputPolicy.TYPE_CLASS_TEXT)
        assertEquals(android.text.InputType.TYPE_CLASS_NUMBER, InputPolicy.TYPE_CLASS_NUMBER)
        assertEquals(android.text.InputType.TYPE_CLASS_PHONE, InputPolicy.TYPE_CLASS_PHONE)
        assertEquals(android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, InputPolicy.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        assertEquals(android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS, InputPolicy.TYPE_TEXT_FLAG_CAP_WORDS)
        assertEquals(android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, InputPolicy.TYPE_TEXT_FLAG_CAP_SENTENCES)
        assertEquals(android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, InputPolicy.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_URI, InputPolicy.TYPE_TEXT_VARIATION_URI)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputPolicy.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_PASSWORD)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputPolicy.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        assertEquals(android.text.InputType.TYPE_NUMBER_FLAG_SIGNED, InputPolicy.TYPE_NUMBER_FLAG_SIGNED)
        assertEquals(android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL, InputPolicy.TYPE_NUMBER_FLAG_DECIMAL)
        assertEquals(android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD, InputPolicy.TYPE_NUMBER_VARIATION_PASSWORD)
        assertEquals(android.view.inputmethod.EditorInfo.IME_MASK_ACTION, InputPolicy.IME_MASK_ACTION)
        assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED, InputPolicy.IME_ACTION_UNSPECIFIED)
        assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_NONE, InputPolicy.IME_ACTION_NONE)
        assertEquals(android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION, InputPolicy.IME_FLAG_NO_ENTER_ACTION)
        assertEquals(android.R.id.selectAll, InputPolicy.ID_SELECT_ALL)
        assertEquals(android.R.id.cut, InputPolicy.ID_CUT)
        assertEquals(android.R.id.copy, InputPolicy.ID_COPY)
    }

    // -------------------------------------------------------------------------
    // B-1 / B-12: Printable ASCII + EUR/GBP reachability & Greek accents
    // -------------------------------------------------------------------------

    @Test
    fun everyPrintableAsciiAndCurrencySymbolIsReachable() {
        val reachableEn = mutableSetOf(' ', ',', '.')
        KeyboardLanguage.English.rows.forEach { row ->
            row.forEach { c ->
                reachableEn += c
                reachableEn += c.uppercaseChar()
            }
        }
        KeyboardLayouts.SYMBOLS_ROWS.forEach { row -> row.forEach { reachableEn += it } }
        KeyboardLayouts.SYMBOLS_MORE_ROWS.forEach { row -> row.forEach { reachableEn += it } }

        val missingAscii = (0x20..0x7E).map { it.toChar() }.filter { it !in reachableEn }
        assertEquals("Every printable ASCII char (0x20..0x7E) must be reachable", emptyList<Char>(), missingAscii)
        assertTrue("Euro sign (€) must be reachable", '€' in reachableEn)
        assertTrue("Pound sign (£) must be reachable", '£' in reachableEn)
        // Owner 2026-12-22: the dollar is the currency key on the first symbols page, the euro
        // moves to the second (AOSP LatinIME key_styles_currency_dollar.xml).
        assertTrue("Dollar on ?123", KeyboardLayouts.SYMBOLS_ROWS.any { '$' in it })
        assertFalse("Euro not on ?123", KeyboardLayouts.SYMBOLS_ROWS.any { '€' in it })
        assertTrue("Euro on =\\<", KeyboardLayouts.SYMBOLS_MORE_ROWS.any { "£¢€¥" in it })

        // 10-column tray geometry invariants for both symbols pages (row 3 has 1 command + 7 keys + 2 Erase).
        for (page in listOf(KeyboardLayouts.SYMBOLS_ROWS, KeyboardLayouts.SYMBOLS_MORE_ROWS)) {
            assertEquals(3, page.size)
            assertTrue(page[0].length <= 10)
            assertTrue(page[1].length <= 10)
            assertEquals(7, page[2].length)
        }

        // Greek mode shares both symbol pages and uses ΑΒΓ to return to letters.
        assertEquals("ΑΒΓ", KeyboardLanguage.Greek.lettersLabel)
        assertEquals("ABC", KeyboardLanguage.English.lettersLabel)
        val greekSymbols = mutableSetOf(' ', ',', '.')
        KeyboardLayouts.SYMBOLS_ROWS.forEach { row -> row.forEach { greekSymbols += it } }
        KeyboardLayouts.SYMBOLS_MORE_ROWS.forEach { row -> row.forEach { greekSymbols += it } }
        val nonLetterAscii = (0x20..0x7E).map { it.toChar() }.filter { !it.isLetter() }
        assertEquals(emptyList<Char>(), nonLetterAscii.filter { it !in greekSymbols })
        assertTrue('€' in greekSymbols && '£' in greekSymbols)
    }

    @Test
    fun greekAccentStatesIncludeDialytikaTonos() {
        assertEquals('ά', KeyboardLayouts.accented('α', AccentState.Tonos))
        assertEquals('ώ', KeyboardLayouts.accented('ω', AccentState.Tonos))
        assertEquals('ϊ', KeyboardLayouts.accented('ι', AccentState.Dialytika))
        assertEquals('ϋ', KeyboardLayouts.accented('υ', AccentState.Dialytika))
        assertEquals('ΐ', KeyboardLayouts.accented('ι', AccentState.DialytikaTonos))
        assertEquals('ΰ', KeyboardLayouts.accented('υ', AccentState.DialytikaTonos))
        assertNull(KeyboardLayouts.accented('α', AccentState.DialytikaTonos))
        assertEquals("Ϊ", KeyboardLayouts.applyCase("ΐ", caps = true))
        assertEquals("Ϋ", KeyboardLayouts.applyCase("ΰ", caps = true))
        assertEquals("ΐ", KeyboardLayouts.applyCase("ΐ", caps = false))
    }

    // -------------------------------------------------------------------------
    // B-2 / B-13: Password Cut/Copy suppression & Compose non-double-fire edit
    // -------------------------------------------------------------------------

    @Test
    fun performEditBlocksCutCopyOnPasswordsAndAvoidsComposeDoubleFire() {
        // 1. Password field: Cut and Copy are strictly blocked; SelectAll still works.
        val pwPort = FakeEditPort(selected = "S3cr3t!", textLen = 7, menuReturn = false)
        InputPolicy.performEdit(EditAction.Copy, isPasswordField = true, port = pwPort)
        InputPolicy.performEdit(EditAction.Cut, isPasswordField = true, port = pwPort)
        assertEquals(0, pwPort.menuCalls)
        assertEquals(0, pwPort.clipWrites.size)
        assertEquals(0, pwPort.commitEmptyCalls)
        InputPolicy.performEdit(EditAction.SelectAll, isPasswordField = true, port = pwPort)
        assertEquals(0 to 7, pwPort.lastSelection)

        // 2. Standard TextView (performContextMenuAction returns true): single execution, no fallback.
        val tvPort = FakeEditPort(selected = "hello", textLen = 5, menuReturn = true)
        InputPolicy.performEdit(EditAction.Cut, isPasswordField = false, port = tvPort)
        assertEquals(1, tvPort.menuCalls)
        assertEquals(0, tvPort.clipWrites.size)
        assertEquals(0, tvPort.commitEmptyCalls)

        // 3. Jetpack Compose BasicTextField: performContextMenuAction(cut) mutates selection &
        //    clipboard via synthesized KEYCODE_CUT and returns false -> fallback MUST NOT double-fire.
        val composeCutPort = FakeEditPort(
            selected = "world",
            textLen = 11,
            menuReturn = false,
            onMenuAction = { id ->
                if (id == InputPolicy.ID_CUT) {
                    selected = ""
                    clipTimestamp += 100L
                }
            },
        )
        InputPolicy.performEdit(EditAction.Cut, isPasswordField = false, port = composeCutPort)
        assertEquals(1, composeCutPort.menuCalls)
        assertEquals(0, composeCutPort.clipWrites.size)
        assertEquals(0, composeCutPort.commitEmptyCalls)

        // Compose Copy: performContextMenuAction(copy) updates clipboard timestamp & returns false.
        val composeCopyPort = FakeEditPort(
            selected = "world",
            textLen = 11,
            menuReturn = false,
            onMenuAction = { id ->
                if (id == InputPolicy.ID_COPY) {
                    clipTimestamp += 100L
                }
            },
        )
        InputPolicy.performEdit(EditAction.Copy, isPasswordField = false, port = composeCopyPort)
        assertEquals(1, composeCopyPort.menuCalls)
        assertEquals(0, composeCopyPort.clipWrites.size)

        // 4. Bare BaseInputConnection that ignores performContextMenuAction: fallback runs once.
        val barePort = FakeEditPort(selected = "fallback", textLen = 8, menuReturn = false)
        InputPolicy.performEdit(EditAction.Cut, isPasswordField = false, port = barePort)
        assertEquals(listOf("fallback"), barePort.clipWrites)
        assertEquals(1, barePort.commitEmptyCalls)
    }

    // -------------------------------------------------------------------------
    // B-3: Deferred-batch InputConnection (Compose RecordingInputConnection)
    // -------------------------------------------------------------------------

    @Test
    fun deferredBatchBackspaceRecomposesWithoutCorruptingText() {
        val port = DeferredBatchInputPort()
        val suggestions = mutableListOf<String>()
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = { suggestions += it },
            onClearSuggestions = {},
        )
        controller.reset(wordsAllowed = true)

        // Regression test from B-3: "hi hello" (not composing) + Erase must produce "hi hell"
        // with "hell" composing, NOT "hihello".
        port.setTextAndCursor("hi hello", cursor = 8)
        controller.delete(port)
        assertEquals("hi hell", port.text)
        assertEquals("hell", controller.composing)
        assertEquals(3..7, port.composingRange)
        assertEquals(listOf("hell"), suggestions)

        // "hello " (trailing space) + Erase deletes space and recomposes "hello".
        controller.reset(wordsAllowed = true)
        port.setTextAndCursor("hello ", cursor = 6)
        controller.delete(port)
        assertEquals("hello", port.text)
        assertEquals("hello", controller.composing)
        assertEquals(0..5, port.composingRange)

        // Surrogate pair (emoji, 2 UTF-16 code units) after word: deletes full code point & recomposes.
        controller.reset(wordsAllowed = true)
        port.setTextAndCursor("hello\uD83D\uDE00", cursor = 7)
        controller.delete(port)
        assertEquals("hello", port.text)
        assertEquals("hello", controller.composing)
        assertEquals(0..5, port.composingRange)

        // Mid-word cursor ("hel|lo"): deletes 'l', does NOT recompose.
        controller.reset(wordsAllowed = true)
        port.setTextAndCursor("hello", cursor = 3)
        controller.delete(port)
        assertEquals("helo", port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)

        // Overlong word (> MAX_RECOMPOSE_CHARS) + space: deletes space without recomposing.
        controller.reset(wordsAllowed = true)
        val overlong = "a".repeat(InputPolicy.MAX_RECOMPOSE_CHARS + 1)
        port.setTextAndCursor("$overlong ", cursor = overlong.length + 1)
        controller.delete(port)
        assertEquals(overlong, port.text)
        assertEquals("", controller.composing)
        assertNull(port.composingRange)

        // Single character at start of field: deletes cleanly.
        controller.reset(wordsAllowed = true)
        port.setTextAndCursor("a", cursor = 1)
        controller.delete(port)
        assertEquals("", port.text)
        assertEquals("", controller.composing)
    }

    // -------------------------------------------------------------------------
    // B-4: Numeric & phone row-4 slot policy and landscape height cap
    // -------------------------------------------------------------------------

    @Test
    fun numericPolicyAndLandscapeHeightCap() {
        val plainNum = InputPolicy.TYPE_CLASS_NUMBER
        val decNum = InputPolicy.TYPE_CLASS_NUMBER or InputPolicy.TYPE_NUMBER_FLAG_DECIMAL
        val signedNum = InputPolicy.TYPE_CLASS_NUMBER or InputPolicy.TYPE_NUMBER_FLAG_SIGNED
        val bothNum = decNum or InputPolicy.TYPE_NUMBER_FLAG_SIGNED
        val pinNum = InputPolicy.TYPE_CLASS_NUMBER or InputPolicy.TYPE_NUMBER_VARIATION_PASSWORD

        assertFalse(InputPolicy.allowsDecimal(plainNum))
        assertFalse(InputPolicy.allowsSigned(plainNum))
        assertTrue(InputPolicy.allowsDecimal(decNum))
        assertFalse(InputPolicy.allowsSigned(decNum))
        assertFalse(InputPolicy.allowsDecimal(signedNum))
        assertTrue(InputPolicy.allowsSigned(signedNum))
        assertTrue(InputPolicy.allowsDecimal(bothNum))
        assertTrue(InputPolicy.allowsSigned(bothNum))
        assertFalse(InputPolicy.allowsDecimal(pinNum))
        assertFalse(InputPolicy.allowsSigned(pinNum))
        assertFalse(InputPolicy.allowsClipboard(pinNum))

        // Row 4 slots: '.' (or '+' in Phone) left of 0, '-' right of 0 only when allowed.
        assertNull(InputPolicy.numericRow4Left(InputMode.Number, allowDecimal = false))
        assertEquals(".", InputPolicy.numericRow4Left(InputMode.Number, allowDecimal = true))
        assertEquals("+", InputPolicy.numericRow4Left(InputMode.Phone, allowDecimal = false))

        assertNull(InputPolicy.numericRow4Right(InputMode.Number, allowSigned = false))
        assertEquals("-", InputPolicy.numericRow4Right(InputMode.Number, allowSigned = true))
        assertEquals("-", InputPolicy.numericRow4Right(InputMode.Phone, allowSigned = false))

        // Portrait (933 dp) uses 79 dp keys (+10% keypad height over 414 dp baseline);
        // landscape (424 dp) caps total height well below 424 dp.
        val portraitNoStrip = InputPolicy.numericLayoutMetrics(screenHeightDp = 933, showStrip = false)
        assertFalse(portraitNoStrip.compact)
        assertEquals(79, portraitNoStrip.keyHeightDp)
        assertEquals(455, portraitNoStrip.totalMinHeightDp)

        val landscapeNoStrip = InputPolicy.numericLayoutMetrics(screenHeightDp = 424, showStrip = false)
        assertTrue(landscapeNoStrip.compact)
        assertTrue("Landscape keypad without strip must fit comfortably: ${landscapeNoStrip.totalMinHeightDp}dp", landscapeNoStrip.totalMinHeightDp <= 220)

        val landscapeWithStrip = InputPolicy.numericLayoutMetrics(screenHeightDp = 424, showStrip = true)
        assertTrue(landscapeWithStrip.compact)
        assertTrue("Landscape keypad with strip must leave field room: ${landscapeWithStrip.totalMinHeightDp}dp", landscapeWithStrip.totalMinHeightDp <= 245)
    }

    // -------------------------------------------------------------------------
    // B-16: Single-IPC selection sync & auto-caps gating
    // -------------------------------------------------------------------------

    @Test
    fun selectionChangeUsesPreFetchedBeforeWithoutExtraIpc() {
        var beforeCalls = 0
        val countingPort = object : FakeInputPort() {
            override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
                beforeCalls++
                return super.getTextBeforeCursor(n, flags)
            }
        }
        val controller = ComposingController(
            language = KeyboardLanguage.English,
            onComposingChanged = {},
            onClearSuggestions = {},
        )
        controller.reset(wordsAllowed = true)
        "hello".forEach { controller.commit(countingPort, it.toString()) }
        beforeCalls = 0

        // Supplying preFetchedBefore from getSurroundingText avoids getTextBeforeCursor IPC.
        controller.onSelectionChanged(countingPort, 5, 5, preFetchedBefore = "hello")
        assertEquals(0, beforeCalls)
        assertEquals("hello", controller.composing)

        // Cursor moved away: finishes composing without calling getTextBeforeCursor.
        controller.onSelectionChanged(countingPort, 2, 2, preFetchedBefore = "he")
        assertEquals(0, beforeCalls)
        assertEquals("", controller.composing)

        // Auto-caps gating skips getCursorCapsMode when no cap flags are set.
        assertFalse(InputPolicy.allowsAutoCaps(InputPolicy.TYPE_CLASS_TEXT))
        assertFalse(InputPolicy.allowsAutoCaps(InputPolicy.TYPE_CLASS_NUMBER))
        assertTrue(InputPolicy.allowsAutoCaps(InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertTrue(InputPolicy.allowsAutoCaps(InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_FLAG_CAP_WORDS))
        assertTrue(InputPolicy.allowsAutoCaps(InputPolicy.TYPE_CLASS_TEXT or InputPolicy.TYPE_TEXT_FLAG_CAP_CHARACTERS))
    }

    // -------------------------------------------------------------------------
    // Direct Boot (BFU -> AFU) & ClipboardHistoryCore expiry/pinning rules
    // -------------------------------------------------------------------------

    @Test
    fun directBootDefersCeClipboardStorageUntilUserUnlocked() {
        var unlocked = false
        var loadCalls = 0
        var saveCalls = 0
        val ceJson = """[{"text":"office@studio.example","time":1000}]"""
        val ceStore = object : PinnedClipStore {
            var data: String? = ceJson
            override fun loadJson(): String? {
                if (!unlocked) throw IllegalStateException("CE storage accessed before FBE unlock")
                loadCalls++
                return data
            }

            override fun saveJson(json: String) {
                if (!unlocked) throw IllegalStateException("CE storage written before FBE unlock")
                saveCalls++
                data = json
            }
        }

        var nowMs = 5_000L
        val history = ClipboardHistoryCore(
            store = ceStore,
            isUserUnlocked = { unlocked },
            clock = { nowMs },
        )

        // During Direct Boot (BFU): zero CE accesses, pinnedLoaded is false.
        assertFalse(history.pinnedLoaded)
        assertEquals(0, loadCalls)
        assertEquals(0, saveCalls)
        assertTrue(history.pinned.isEmpty())

        // Recording in RAM is safe, but pinning during BFU must not touch CE storage.
        history.record("temp-bfu", time = 5_000L, sensitive = false)
        assertFalse(history.togglePin(history.items.first()))
        assertEquals(0, saveCalls)

        // Once FBE unlocks (ACTION_USER_UNLOCKED): pinned clips load from CE exactly once.
        unlocked = true
        history.onUserUnlocked()
        assertTrue(history.pinnedLoaded)
        assertEquals(1, loadCalls)
        assertEquals(listOf("office@studio.example"), history.pinned.map { it.text })

        // Repeated onUserUnlocked is idempotent.
        history.onUserUnlocked()
        assertEquals(1, loadCalls)

        // Pinning now succeeds and persists to CE.
        val recentClip = history.recent.first { it.text == "temp-bfu" }
        assertTrue(history.togglePin(recentClip))
        assertEquals(1, saveCalls)
        assertEquals(2, history.pinned.size)
    }

    @Test
    fun sensitiveClipExpiresAtSixtySecondsAndCannotBePinned() {
        var nowMs = 1_000_000L
        var clearedSystemCount = 0
        val store = InMemoryPinnedStore()
        val history = ClipboardHistoryCore(
            store = store,
            isUserUnlocked = { true },
            clock = { nowMs },
            onClearSystemPrimary = { clearedSystemCount++ },
        )

        history.record("482910", time = nowMs, sensitive = true)
        history.record("Brick Lane 91", time = nowMs, sensitive = false)
        assertEquals(2, history.items.size)

        // Sensitive clip cannot be pinned.
        val otp = history.items.first { it.text == "482910" }
        assertFalse(history.togglePin(otp))
        assertTrue(history.pinned.isEmpty())

        // At +59.999s, sensitive clip is still present.
        nowMs = 1_000_000L + ClipboardHistoryCore.SENSITIVE_MS - 1L
        history.tick()
        assertTrue(history.items.any { it.text == "482910" })
        assertTrue(history.items.any { it.text == "Brick Lane 91" })

        // At +60.001s, sensitive clip expires while normal clip remains.
        nowMs = 1_000_000L + ClipboardHistoryCore.SENSITIVE_MS + 1L
        history.tick()
        assertFalse(history.items.any { it.text == "482910" })
        assertTrue(history.items.any { it.text == "Brick Lane 91" })

        // Pin the normal clip, add another recent clip, and verify clearRecent keeps pinned only.
        assertTrue(history.togglePin(history.items.first { it.text == "Brick Lane 91" }))
        history.record("ephemeral note", time = nowMs, sensitive = false)
        history.clearRecent()
        assertEquals(1, clearedSystemCount)
        assertEquals(listOf("Brick Lane 91"), history.items.map { it.text })

        // After 2 hours, pinned clip still survives while a new unpinned clip expires after 1 hour.
        history.record("hourly clip", time = nowMs, sensitive = false)
        nowMs += ClipboardHistoryCore.KEEP_MS + 1L
        history.tick()
        assertEquals(listOf("Brick Lane 91"), history.items.map { it.text })
    }

    @Test
    fun sensitiveClipFreshExpiryUnpinsOnCollisionCapsLengthAndSchedulesNextExpiry() {
        var nowMs = 2_000_000L
        var clearedSystemCount = 0
        val store = InMemoryPinnedStore()
        val history = ClipboardHistoryCore(
            store = store,
            isUserUnlocked = { true },
            clock = { nowMs },
            onClearSystemPrimary = { clearedSystemCount++ },
        )

        // Pin a normal clip, then re-copy the same text flagged sensitive: MUST unpin and persist CE store.
        history.record("shared-token", time = nowMs, sensitive = false)
        assertTrue(history.togglePin(history.items.first()))
        assertEquals(1, history.pinned.size)
        assertTrue(store.loadJson()!!.contains("shared-token"))

        nowMs += 5_000L
        history.record("shared-token", time = nowMs, sensitive = true)
        val sensitiveEntry = history.items.first { it.text == "shared-token" }
        assertTrue(sensitiveEntry.sensitive)
        assertFalse("Re-copying pinned text as sensitive must unpin it", sensitiveEntry.pinned)
        assertTrue("Unpinned sensitive text must be removed from CE JSON", store.loadJson() == "[]")

        // fresh MUST respect SENSITIVE_MS (60 s) against live clock even without calling tick().
        assertNotNull(history.fresh)
        assertEquals(nowMs + ClipboardHistoryCore.SENSITIVE_MS, history.nextExpiryAtMs())
        nowMs += ClipboardHistoryCore.SENSITIVE_MS - 1L
        assertNotNull(history.fresh)
        nowMs += 1L
        assertNull("Expired sensitive clip must never be returned by fresh", history.fresh)
        history.tick()
        assertTrue(history.items.isEmpty())
        assertNull(history.nextExpiryAtMs())

        // Oversized clip (> 16 KB) is skipped.
        val oversized = "x".repeat(ClipboardHistoryCore.MAX_CLIP_CHARS + 1)
        history.record(oversized, time = nowMs, sensitive = false)
        assertTrue(history.items.isEmpty())

        // Normal clip schedules FRESH_MS first, then KEEP_MS after FRESH_MS elapses.
        history.record("normal note", time = nowMs, sensitive = false)
        assertEquals(nowMs + ClipboardHistoryCore.FRESH_MS, history.nextExpiryAtMs())
        nowMs += ClipboardHistoryCore.FRESH_MS
        assertNull(history.fresh)
        assertEquals(nowMs - ClipboardHistoryCore.FRESH_MS + ClipboardHistoryCore.KEEP_MS, history.nextExpiryAtMs())

        // clearRamRecent clears unpinned RAM clips without clearing the system primary clipboard.
        history.clearRamRecent()
        assertTrue(history.items.isEmpty())
        assertEquals(0, clearedSystemCount)
    }

    // -------------------------------------------------------------------------
    // KeyboardLanguage & KeyboardSettingsCore: DE prefs + subtype mapping
    // -------------------------------------------------------------------------

    @Test
    fun subtypeLocaleMappingAndDeviceProtectedSettings() {
        assertEquals(KeyboardLanguage.English, KeyboardLanguage.fromLocale("en_US"))
        assertEquals(KeyboardLanguage.English, KeyboardLanguage.fromLocale("en-US"))
        assertEquals(KeyboardLanguage.English, KeyboardLanguage.fromLocale("en"))
        assertEquals(KeyboardLanguage.Greek, KeyboardLanguage.fromLocale("el_GR"))
        assertEquals(KeyboardLanguage.Greek, KeyboardLanguage.fromLocale("el-GR"))
        assertEquals(KeyboardLanguage.Greek, KeyboardLanguage.fromLocale("el"))
        assertNull(KeyboardLanguage.fromLocale("fr_FR"))

        // Adjacency sanity checks on both layouts.
        assertTrue(KeyboardLanguage.English.adjacent('q', 'w'))
        assertTrue(KeyboardLanguage.English.adjacent('f', 'g'))
        assertFalse(KeyboardLanguage.English.adjacent('q', 'm'))
        assertTrue(KeyboardLanguage.Greek.adjacent('α', 'σ'))
        assertFalse(KeyboardLanguage.Greek.adjacent('α', 'π'))

        // DE preference persistence works across restarts (Direct Boot BFU safe).
        val deStore = InMemoryPrefStore()
        val settings1 = KeyboardSettingsCore(deStore)
        assertEquals(KeyboardLanguage.English, settings1.language)
        assertEquals(KeyboardLanguage.Greek, settings1.switchLanguage())
        assertEquals(KeyboardLanguage.Greek, settings1.language)

        // New instance reading the same DE store starts in Greek.
        val settings2 = KeyboardSettingsCore(deStore)
        assertEquals(KeyboardLanguage.Greek, settings2.language)
        assertTrue(settings2.setLanguage(KeyboardLanguage.English))
        assertFalse(settings2.setLanguage(KeyboardLanguage.English))
    }

    // -------------------------------------------------------------------------
    // Test helpers
    // -------------------------------------------------------------------------

    private class InMemoryPinnedStore : PinnedClipStore {
        private var saved: String? = null
        override fun loadJson(): String? = saved
        override fun saveJson(json: String) {
            saved = json
        }
    }

    private class InMemoryPrefStore : KeyboardPrefStore {
        private val strings = HashMap<String, String>()
        private val bools = HashMap<String, Boolean>()
        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = bools[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) {
            bools[key] = value
        }
    }

    private class FakeEditPort(
        var selected: String?,
        private val textLen: Int,
        private val menuReturn: Boolean,
        private val onMenuAction: (FakeEditPort.(Int) -> Unit)? = null,
    ) : EditPort {
        var menuCalls = 0
        var commitEmptyCalls = 0
        var clipTimestamp = 10_000L
        var lastSelection: Pair<Int, Int>? = null
        val clipWrites = mutableListOf<String>()

        override fun performContextMenuAction(id: Int): Boolean {
            menuCalls++
            onMenuAction?.invoke(this, id)
            return menuReturn
        }

        override fun getSelectedText(): String? = selected
        override fun getExtractedLengthAndSelection(): Triple<Int, Int, Int> = Triple(textLen, 0, 0)
        override fun setSelection(start: Int, end: Int) {
            lastSelection = start to end
        }

        override fun commitEmpty() {
            commitEmptyCalls++
            selected = ""
        }

        override fun currentClipTimestamp(): Long = clipTimestamp
        override fun writePlainClip(text: String) {
            clipWrites += text
            clipTimestamp += 1L
        }
    }

    /**
     * Faithful in-memory implementation of Android's [InputPort] / [android.view.inputmethod.InputConnection]
     * semantics for composing spans, selection ranges, and surrounding text edits.
     */
    private open class FakeInputPort : InputPort {
        private val buf = StringBuilder()
        var selStart: Int = 0
            private set
        var selEnd: Int = 0
            private set
        var composingRange: IntRange? = null
            private set

        val text: String get() = buf.toString()

        fun setTextAndCursor(initial: String, cursor: Int) {
            buf.setLength(0)
            buf.append(initial)
            selStart = cursor
            selEnd = cursor
            composingRange = null
        }

        fun setTextAndSelection(initial: String, selStart: Int, selEnd: Int) {
            buf.setLength(0)
            buf.append(initial)
            this.selStart = selStart
            this.selEnd = selEnd
            composingRange = null
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int) {
            val range = composingRange
            val start: Int
            val end: Int
            if (range != null) {
                start = range.first
                end = range.last
                composingRange = null
            } else {
                start = selStart
                end = selEnd
            }
            buf.replace(start, end, text.toString())
            val pos = start + text.length
            selStart = pos
            selEnd = pos
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int) {
            val range = composingRange
            val start = range?.first ?: selStart
            val end = range?.last ?: selEnd
            buf.replace(start, end, text.toString())
            val newEnd = start + text.length
            composingRange = if (text.isEmpty()) null else start..newEnd
            selStart = newEnd
            selEnd = newEnd
        }

        override fun finishComposingText() {
            composingRange = null
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
            val delStart = (selStart - beforeLength).coerceAtLeast(0)
            val delEnd = (selEnd + afterLength).coerceAtMost(buf.length)
            buf.delete(selEnd, delEnd)
            buf.delete(delStart, selStart)
            selStart = delStart
            selEnd = delStart
            composingRange = null
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) {
            var delStart = selStart
            var remaining = beforeLength
            while (remaining > 0 && delStart > 0) {
                delStart = buf.toString().offsetByCodePoints(delStart, -1)
                remaining--
            }
            deleteSurroundingText(selStart - delStart, afterLength)
        }

        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
            val start = (selStart - n).coerceAtLeast(0)
            return buf.substring(start, selStart)
        }

        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence {
            val end = (selEnd + n).coerceAtMost(buf.length)
            return buf.substring(selEnd, end)
        }

        override fun getSelectedText(flags: Int): CharSequence? =
            if (selStart == selEnd) null else buf.substring(selStart, selEnd)

        override fun beginBatchEdit() {}
        override fun endBatchEdit() {}
    }

    /**
     * Simulates Jetpack Compose's `RecordingInputConnection`: edit commands issued inside
     * [beginBatchEdit]..[endBatchEdit] are queued and applied only when the outermost batch ends,
     * while reads (`getTextBeforeCursor`, `getTextAfterCursor`, `getSelectedText`) observe the
     * pre-batch buffer.
     */
    private class DeferredBatchInputPort : FakeInputPort() {
        private var batchDepth = 0
        private val queued = mutableListOf<() -> Unit>()

        override fun beginBatchEdit() {
            batchDepth++
        }

        override fun endBatchEdit() {
            if (batchDepth > 0) batchDepth--
            if (batchDepth == 0 && queued.isNotEmpty()) {
                val ops = queued.toList()
                queued.clear()
                ops.forEach { it() }
            }
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int) {
            if (batchDepth > 0) queued += { super.commitText(text, newCursorPosition) }
            else super.commitText(text, newCursorPosition)
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int) {
            if (batchDepth > 0) queued += { super.setComposingText(text, newCursorPosition) }
            else super.setComposingText(text, newCursorPosition)
        }

        override fun finishComposingText() {
            if (batchDepth > 0) queued += { super.finishComposingText() }
            else super.finishComposingText()
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
            if (batchDepth > 0) queued += { super.deleteSurroundingText(beforeLength, afterLength) }
            else super.deleteSurroundingText(beforeLength, afterLength)
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) {
            if (batchDepth > 0) queued += { super.deleteSurroundingTextInCodePoints(beforeLength, afterLength) }
            else super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        }
    }
}
