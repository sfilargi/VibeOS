/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keyboard settings persisted in Device-Protected (DE) storage via
 * [Context.createDeviceProtectedStorageContext] so language selection works during
 * Direct Boot (before FBE CE unlock) on the Lockscreen Bouncer.
 */
class KeyboardSettings private constructor(context: Context) {

    private val deContext: Context = context.createDeviceProtectedStorageContext()
    private val prefs: SharedPreferences =
        deContext.getSharedPreferences(KeyboardSettingsCore.PREFS_NAME, Context.MODE_PRIVATE)

    private val core = KeyboardSettingsCore(
        object : KeyboardPrefStore {
            override fun getString(key: String): String? = prefs.getString(key, null)
            override fun putString(key: String, value: String) {
                prefs.edit().putString(key, value).apply()
            }

            override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
                prefs.getBoolean(key, defaultValue)

            override fun putBoolean(key: String, value: Boolean) {
                prefs.edit().putBoolean(key, value).apply()
            }
        },
    )

    val languages: List<KeyboardLanguage> get() = core.languages

    var language by mutableStateOf(core.language)
        private set

    var wordSuggestionsEnabled by mutableStateOf(core.wordSuggestionsEnabled)
        private set

    var clipboardHistoryEnabled by mutableStateOf(core.clipboardHistoryEnabled)
        private set

    /** The language the switch key goes to: the next one. */
    val next: KeyboardLanguage get() = core.next

    fun setLanguage(target: KeyboardLanguage): Boolean {
        val changed = core.setLanguage(target)
        language = core.language
        return changed
    }

    fun switchLanguage(): KeyboardLanguage {
        val target = core.switchLanguage()
        language = core.language
        return target
    }

    fun setWordSuggestions(enabled: Boolean) {
        core.setWordSuggestions(enabled)
        wordSuggestionsEnabled = core.wordSuggestionsEnabled
    }

    fun setClipboardHistory(enabled: Boolean) {
        core.setClipboardHistory(enabled)
        clipboardHistoryEnabled = core.clipboardHistoryEnabled
    }

    companion object {
        // Holds only the application's DE context, which lives as long as the process: no leak.
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: KeyboardSettings? = null

        /** Call on the main thread. */
        fun get(context: Context): KeyboardSettings =
            instance ?: KeyboardSettings(context.applicationContext).also { instance = it }
    }
}
