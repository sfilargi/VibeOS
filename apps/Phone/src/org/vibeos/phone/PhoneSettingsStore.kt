/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.content.Context
import android.content.SharedPreferences

/**
 * Local settings store for Phone preferences (Display options, Quick responses, and
 * block-unknown preference). Uses device-protected storage so Direct Boot never crashes.
 */
interface PhoneSettingsStore {
    fun loadDisplayOptions(): PhoneDisplayOptions
    fun saveDisplayOptions(options: PhoneDisplayOptions)
    fun loadQuickResponses(): List<String>
    fun saveQuickResponses(responses: List<String>)
    fun loadBlockUnknown(): Boolean
    fun saveBlockUnknown(block: Boolean)
}

class AndroidPhoneSettingsStore(context: Context) : PhoneSettingsStore {
    private val prefs: SharedPreferences =
        context.applicationContext.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadDisplayOptions(): PhoneDisplayOptions = PhoneDisplayOptions(
        sortBy = ContactSortOrder.fromId(prefs.getString(KEY_SORT_BY, ContactSortOrder.FIRST_NAME.id)),
        nameFormat = ContactNameFormat.fromId(prefs.getString(KEY_NAME_FORMAT, ContactNameFormat.FIRST_FIRST.id)),
        theme = PhoneThemeOption.fromId(prefs.getString(KEY_THEME, PhoneThemeOption.SYSTEM.id)),
    )

    override fun saveDisplayOptions(options: PhoneDisplayOptions) {
        prefs.edit()
            .putString(KEY_SORT_BY, options.sortBy.id)
            .putString(KEY_NAME_FORMAT, options.nameFormat.id)
            .putString(KEY_THEME, options.theme.id)
            .apply()
    }

    override fun loadQuickResponses(): List<String> {
        return List(DEFAULT_QUICK_RESPONSES.size) { index ->
            prefs.getString("$KEY_QUICK_RESPONSE_PREFIX$index", DEFAULT_QUICK_RESPONSES[index])
                ?: DEFAULT_QUICK_RESPONSES[index]
        }
    }

    override fun saveQuickResponses(responses: List<String>) {
        val editor = prefs.edit()
        responses.take(DEFAULT_QUICK_RESPONSES.size).forEachIndexed { index, text ->
            editor.putString("$KEY_QUICK_RESPONSE_PREFIX$index", text)
        }
        editor.apply()
    }

    override fun loadBlockUnknown(): Boolean = prefs.getBoolean(KEY_BLOCK_UNKNOWN, false)

    override fun saveBlockUnknown(block: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_UNKNOWN, block).apply()
    }

    companion object {
        private const val PREFS_NAME = "vibe_phone_settings"
        private const val KEY_SORT_BY = "display_sort_by"
        private const val KEY_NAME_FORMAT = "display_name_format"
        private const val KEY_THEME = "display_theme"
        private const val KEY_QUICK_RESPONSE_PREFIX = "quick_response_"
        private const val KEY_BLOCK_UNKNOWN = "block_unknown_callers"

        val DEFAULT_QUICK_RESPONSES: List<String> = listOf(
            "Can\u2019t talk now. What\u2019s up?",
            "I\u2019ll call you right back.",
            "I\u2019ll call you later.",
            "Can\u2019t talk now. Call me later?",
        )
    }
}
