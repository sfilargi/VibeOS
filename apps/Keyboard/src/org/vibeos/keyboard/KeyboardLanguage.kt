/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import kotlin.math.abs

/**
 * A language the keyboard writes: its letters, as laid out on the keys, its system IME
 * subtype locale/tag, and its fast key-adjacency table.
 *
 * [rows] are the three letter rows; [offsets] how far each row is set in, in keys, so the
 * dictionary knows which letters are neighbours (a slip of the finger lands on a neighbour
 * and costs 0.6 instead of 1.0). [alphabet] is every letter a word can have, accents aside.
 */
enum class KeyboardLanguage(
    val code: String,
    /** Android IME subtype locale (`imeSubtypeLocale`). */
    val subtypeLocale: String,
    /** BCP-47 language tag (`languageTag`). */
    val languageTag: String,
    /** Its short name, on the key that switches to it. */
    val shortName: String,
    /** Its own name, shown while it is in use. */
    val nativeName: String,
    /** The label of the key that returns from numbers to letters. */
    val lettersLabel: String,
    val rows: List<String>,
    private val offsets: List<Float>,
    val alphabet: String,
) {
    English(
        code = "en",
        subtypeLocale = "en_US",
        languageTag = "en-US",
        shortName = "EN",
        nativeName = "English",
        lettersLabel = "ABC",
        rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"),
        offsets = listOf(0f, 0.5f, 1.5f),
        alphabet = "abcdefghijklmnopqrstuvwxyz",
    ),
    Greek(
        code = "el",
        subtypeLocale = "el_GR",
        languageTag = "el-GR",
        shortName = "ΕΛ",
        nativeName = "Ελληνικά",
        lettersLabel = "ΑΒΓ",
        // ";" is the Greek question mark; the accent key ends the second row.
        rows = listOf(";ςερτυθιοπ", "ασδφγηξκλ", "ζχψωβνμ"),
        offsets = listOf(0f, 0f, 1.5f),
        alphabet = "αβγδεζηθικλμνξοπρστυφχψω",
    );

    private val minChar: Char = alphabet.min()
    private val charIndex: IntArray
    private val adjacentMask: LongArray

    init {
        val positions: Map<Char, Pair<Float, Int>> =
            rows.flatMapIndexed { r, row -> row.mapIndexed { i, c -> c to (offsets[r] + i to r) } }.toMap()
        val span = alphabet.max() - minChar + 1
        charIndex = IntArray(span) { -1 }
        adjacentMask = LongArray(span)
        for ((idx, c) in alphabet.withIndex()) {
            charIndex[c - minChar] = idx
        }
        for (a in alphabet) {
            val pa = positions[a] ?: continue
            var mask = 0L
            for ((idx, b) in alphabet.withIndex()) {
                if (a == b) continue
                val pb = positions[b] ?: continue
                val dy = abs(pa.second - pb.second)
                val dx = abs(pa.first - pb.first)
                if (dy <= 1 && dx <= if (dy == 0) 1f else 1.01f) {
                    mask = mask or (1L shl idx)
                }
            }
            adjacentMask[a - minChar] = mask
        }
    }

    /** Whether two letters sit side by side, or touch across a row. O(1) bitmask lookup. */
    fun adjacent(a: Char, b: Char): Boolean {
        val ai = a - minChar
        val bi = b - minChar
        if (ai < 0 || ai >= adjacentMask.size || bi < 0 || bi >= charIndex.size) return false
        val bBit = charIndex[bi]
        return bBit >= 0 && ((adjacentMask[ai] ushr bBit) and 1L) != 0L
    }

    companion object {
        fun fromCode(code: String?): KeyboardLanguage? {
            if (code.isNullOrBlank()) return null
            val lower = code.trim().lowercase()
            return entries.firstOrNull { it.code == lower }
        }

        /**
         * Maps an Android IME subtype locale (`en_US`, `el_GR`, `el`) or BCP-47 language tag
         * (`en-US`, `el-GR`) to a [KeyboardLanguage], or null if unsupported.
         */
        fun fromLocale(localeOrTag: String?): KeyboardLanguage? {
            if (localeOrTag.isNullOrBlank()) return null
            val normalized = localeOrTag.trim().replace('-', '_').lowercase()
            val primary = normalized.substringBefore('_')
            return entries.firstOrNull {
                it.subtypeLocale.lowercase() == normalized || it.code == primary
            }
        }
    }
}

/**
 * Pure key-value storage abstraction so [KeyboardSettingsCore] can run unchanged on JVM
 * tests and on Android Device-Protected (`createDeviceProtectedStorageContext`) preferences.
 */
interface KeyboardPrefStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

/**
 * Pure-logic keyboard preferences backed by [KeyboardPrefStore].
 *
 * Stored in Device-Protected (DE) storage on Android so language switching works on the
 * Lockscreen Bouncer during Direct Boot before FBE CE storage unlocks.
 */
class KeyboardSettingsCore(
    private val store: KeyboardPrefStore,
) {
    val languages: List<KeyboardLanguage> = KeyboardLanguage.entries

    var language: KeyboardLanguage =
        KeyboardLanguage.fromCode(store.getString(KEY_LANGUAGE)) ?: KeyboardLanguage.English
        private set

    var wordSuggestionsEnabled: Boolean = store.getBoolean(KEY_WORD_SUGGESTIONS, true)
        private set

    var clipboardHistoryEnabled: Boolean = store.getBoolean(KEY_CLIPBOARD_HISTORY, true)
        private set

    /** The language the switch key goes to: the next one. */
    val next: KeyboardLanguage
        get() = languages[(languages.indexOf(language) + 1) % languages.size]

    fun setLanguage(target: KeyboardLanguage): Boolean {
        if (language == target) return false
        language = target
        store.putString(KEY_LANGUAGE, target.code)
        return true
    }

    fun switchLanguage(): KeyboardLanguage {
        val target = next
        setLanguage(target)
        return target
    }

    fun setWordSuggestions(enabled: Boolean) {
        if (wordSuggestionsEnabled == enabled) return
        wordSuggestionsEnabled = enabled
        store.putBoolean(KEY_WORD_SUGGESTIONS, enabled)
    }

    fun setClipboardHistory(enabled: Boolean) {
        if (clipboardHistoryEnabled == enabled) return
        clipboardHistoryEnabled = enabled
        store.putBoolean(KEY_CLIPBOARD_HISTORY, enabled)
    }

    companion object {
        const val PREFS_NAME = "keyboard"
        const val KEY_LANGUAGE = "language"
        const val KEY_WORD_SUGGESTIONS = "word_suggestions"
        const val KEY_CLIPBOARD_HISTORY = "clipboard_history"
    }
}
