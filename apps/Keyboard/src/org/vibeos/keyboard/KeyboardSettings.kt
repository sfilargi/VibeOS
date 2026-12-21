/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keyboard settings persisted in Device-Protected (DE) storage via
 * [Context.createDeviceProtectedStorageContext] so language selection works during
 * Direct Boot (before FBE CE unlock) on the Lockscreen Bouncer, and synced live with
 * `Settings.Secure` keys written by `VibeSettings` (`org.vibeos.settings`).
 */
class KeyboardSettings private constructor(context: Context) {

    private val appContext: Context = context.applicationContext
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

    var languages by mutableStateOf(core.languages)
        private set

    var language by mutableStateOf(core.language)
        private set

    var wordSuggestionsEnabled by mutableStateOf(core.wordSuggestionsEnabled)
        private set

    var clipboardHistoryEnabled by mutableStateOf(core.clipboardHistoryEnabled)
        private set

    /** The language the switch key goes to: the next enabled one. */
    val next: KeyboardLanguage get() = core.next

    private val secureObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            syncFromSecureSettings()
        }
    }

    init {
        syncFromSecureSettings()
        try {
            val cr = appContext.contentResolver
            cr.registerContentObserver(
                Settings.Secure.getUriFor(KeyboardSettingsCore.SECURE_LANGUAGES),
                false,
                secureObserver,
            )
            cr.registerContentObserver(
                Settings.Secure.getUriFor(KeyboardSettingsCore.SECURE_WORD_SUGGESTIONS),
                false,
                secureObserver,
            )
            cr.registerContentObserver(
                Settings.Secure.getUriFor(KeyboardSettingsCore.SECURE_CLIPBOARD_HISTORY),
                false,
                secureObserver,
            )
        } catch (_: Throwable) {
            // Best-effort under minimal test environments.
        }
    }

    fun syncFromSecureSettings() {
        try {
            val cr = appContext.contentResolver
            Settings.Secure.getString(cr, KeyboardSettingsCore.SECURE_LANGUAGES)?.let { raw ->
                core.setEnabledLanguages(raw)
                languages = core.languages
                language = core.language
            }
            val words = Settings.Secure.getInt(cr, KeyboardSettingsCore.SECURE_WORD_SUGGESTIONS, -1)
            if (words == 0 || words == 1) {
                core.setWordSuggestions(words == 1)
                wordSuggestionsEnabled = core.wordSuggestionsEnabled
            }
            val clips = Settings.Secure.getInt(cr, KeyboardSettingsCore.SECURE_CLIPBOARD_HISTORY, -1)
            if (clips == 0 || clips == 1) {
                core.setClipboardHistory(clips == 1)
                clipboardHistoryEnabled = core.clipboardHistoryEnabled
            }
        } catch (_: Throwable) {
            // Keep DE SharedPreferences values if SettingsProvider is unavailable.
        }
    }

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
