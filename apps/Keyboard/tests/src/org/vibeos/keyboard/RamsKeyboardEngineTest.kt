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
 * Pure-JVM host tests running the real production RamsKeyboard engine classes:
 * [Dictionary], [KeyboardLanguage], [KeyboardSettingsCore], [ClipboardHistoryCore],
 * [InputPolicy], and [ComposingController].
 */
class RamsKeyboardEngineTest {

    companion object {
        private lateinit var enDict: Dictionary
        private lateinit var elDict: Dictionary

        @JvmStatic
        @BeforeClass
        fun loadDictionaries() {
            val dictDir = File(System.getProperty("rams.keyboard.dictDir") ?: "assets/dict")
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
    fun inputPolicyBitConstantsMatchAndroidSdk() {
        assertEquals(android.text.InputType.TYPE_MASK_CLASS, InputPolicy.TYPE_MASK_CLASS)
        assertEquals(android.text.InputType.TYPE_MASK_VARIATION, InputPolicy.TYPE_MASK_VARIATION)
        assertEquals(android.text.InputType.TYPE_CLASS_TEXT, InputPolicy.TYPE_CLASS_TEXT)
        assertEquals(android.text.InputType.TYPE_CLASS_NUMBER, InputPolicy.TYPE_CLASS_NUMBER)
        assertEquals(android.text.InputType.TYPE_CLASS_PHONE, InputPolicy.TYPE_CLASS_PHONE)
        assertEquals(android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, InputPolicy.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_URI, InputPolicy.TYPE_TEXT_VARIATION_URI)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputPolicy.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_PASSWORD)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputPolicy.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputPolicy.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        assertEquals(android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD, InputPolicy.TYPE_NUMBER_VARIATION_PASSWORD)
        assertEquals(android.view.inputmethod.EditorInfo.IME_MASK_ACTION, InputPolicy.IME_MASK_ACTION)
        assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED, InputPolicy.IME_ACTION_UNSPECIFIED)
        assertEquals(android.view.inputmethod.EditorInfo.IME_ACTION_NONE, InputPolicy.IME_ACTION_NONE)
        assertEquals(android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION, InputPolicy.IME_FLAG_NO_ENTER_ACTION)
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

    /**
     * Faithful in-memory implementation of Android's [InputPort] / [android.view.inputmethod.InputConnection]
     * semantics for composing spans, selection ranges, and surrounding text edits.
     */
    private class FakeInputPort : InputPort {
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
}
