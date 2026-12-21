/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.search

import java.util.Locale
import org.vibeos.launcher.AllAppsSearchSpec
import org.vibeos.launcher.workspace.WorkspaceConstants

/** One on-device contact returned by `ContactsContract` search. */
data class ContactSearchResult(
    val id: String,
    val name: String,
    val detail: String,
    val phoneNumber: String? = null,
    val contactUriString: String? = null,
)

/** One on-device Settings page discovered from `SearchIndexablesContract` or VibeOS Settings routes. */
data class SettingsSearchResult(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val keywords: String = "",
    val intentAction: String,
    val targetPackage: String? = null,
    val targetClass: String? = null,
)

/**
 * Pure-Kotlin on-device search filter and VibeOS Settings catalog shared between
 * [HomeSearchScreen] and fast host JVM tests (`./vos test`).
 */
object HomeSearchSpec {

    /**
     * Direct VibeOS Settings (`org.vibeos.settings`) and AOSP Settings (`android.settings.*`)
     * pages matching `vendor/vibeos/apps/Settings/src/org/vibeos/settings/SettingsScreens.kt:1007-1039`
     * and `SettingsActivity.kt:717-745`. Merged with live `SearchIndexablesContract` results on device.
     */
    fun defaultSettingsPages(): List<SettingsSearchResult> = listOf(
        SettingsSearchResult(
            id = "vibeos:internet",
            title = "Network and internet",
            subtitle = "Wi-Fi, mobile, airplane mode, DNS",
            keywords = "wifi wireless network internet data sim hotspot",
            intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_INTERNET,
            targetPackage = WorkspaceConstants.PACKAGE_VIBEOS_SETTINGS,
        ),
        SettingsSearchResult(
            id = "vibeos:bluetooth",
            title = "Connected devices",
            subtitle = "Bluetooth, NFC, pairing",
            keywords = "bluetooth nfc pair headphones cast",
            intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BLUETOOTH,
            targetPackage = WorkspaceConstants.PACKAGE_VIBEOS_SETTINGS,
        ),
        SettingsSearchResult(
            id = "vibeos:battery",
            title = "Battery",
            subtitle = "Battery level, saver, usage",
            keywords = "power charging battery saver usage",
            intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BATTERY,
            targetPackage = WorkspaceConstants.PACKAGE_VIBEOS_SETTINGS,
        ),
        SettingsSearchResult(
            id = "vibeos:hardware",
            title = "Hardware",
            subtitle = "Charging limit, Plus key, touch, haptics",
            keywords = "charging limit bypass plus key haptics glove rain touch",
            intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_HARDWARE,
            targetPackage = WorkspaceConstants.PACKAGE_VIBEOS_SETTINGS,
        ),
        SettingsSearchResult(
            id = "android:apps",
            title = "Apps",
            subtitle = "Installed apps, default apps",
            keywords = "applications permissions uninstall defaults",
            intentAction = "android.settings.APPLICATION_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:notifications",
            title = "Notifications",
            subtitle = "App notifications, Do Not Disturb",
            keywords = "alerts dnd silent badges",
            intentAction = "android.settings.ALL_APPS_NOTIFICATION_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:storage",
            title = "Storage",
            subtitle = "Used and free space",
            keywords = "disk space memory files cleanup",
            intentAction = "android.settings.INTERNAL_STORAGE_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:sound",
            title = "Sound and vibration",
            subtitle = "Volume sliders, haptics, ringtone",
            keywords = "audio volume media ring alarm vibration",
            intentAction = "android.settings.SOUND_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:display",
            title = "Display",
            subtitle = "Brightness, night light, timeout",
            keywords = "screen brightness refresh rate font text dark",
            intentAction = "android.settings.DISPLAY_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:wallpaper",
            title = "Wallpaper and style",
            subtitle = "Wallpaper, accent color",
            keywords = "background theme style",
            intentAction = "android.intent.action.SET_WALLPAPER",
        ),
        SettingsSearchResult(
            id = "android:accessibility",
            title = "Accessibility",
            subtitle = "Animations, audio, interaction",
            keywords = "talkback magnification captions color",
            intentAction = "android.settings.ACCESSIBILITY_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:security",
            title = "Security and privacy",
            subtitle = "Device unlock, fingerprint, permissions",
            keywords = "pin lock screen fingerprint biometrics privacy",
            intentAction = "android.settings.SECURITY_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:location",
            title = "Location",
            subtitle = "GPS, Wi-Fi and Bluetooth scanning",
            keywords = "gps position maps location",
            intentAction = "android.settings.LOCATION_SOURCE_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:languages",
            title = "Languages",
            subtitle = "System languages, regional preferences",
            keywords = "locale language english greek",
            intentAction = "android.settings.LOCALE_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:keyboard",
            title = "Keyboard",
            subtitle = "Input methods, suggestions, clipboard",
            keywords = "ime typing keyboard",
            intentAction = "android.settings.INPUT_METHOD_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:datetime",
            title = "Date and time",
            subtitle = "Automatic time, time zone, 24-hour",
            keywords = "clock timezone 24h time date",
            intentAction = "android.settings.DATE_SETTINGS",
        ),
        SettingsSearchResult(
            id = "android:about",
            title = "About phone",
            subtitle = "Device name, version, legal",
            keywords = "model build version os device",
            intentAction = "android.settings.DEVICE_INFO_SETTINGS",
        ),
    )

    /** Filters contacts by case/diacritic-insensitive name or phone number, prefix matches first. */
    fun filterContacts(
        contacts: List<ContactSearchResult>,
        query: String,
        limit: Int = 8,
    ): List<ContactSearchResult> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val qDigits = q.filter { it.isDigit() }
        val prefix = mutableListOf<ContactSearchResult>()
        val substring = mutableListOf<ContactSearchResult>()
        for (contact in contacts) {
            val normName = normalize(contact.name)
            val phoneDigits = contact.phoneNumber?.filter { it.isDigit() }.orEmpty()
            when {
                normName.startsWith(q) -> prefix.add(contact)
                normName.contains(q) -> substring.add(contact)
                qDigits.length >= 2 && phoneDigits.contains(qDigits) -> substring.add(contact)
            }
        }
        return (prefix + substring).take(limit)
    }

    /** Filters settings pages by title (prefix first), subtitle, or keywords, deduplicated by title. */
    fun filterSettings(
        pages: List<SettingsSearchResult>,
        query: String,
        limit: Int = 10,
    ): List<SettingsSearchResult> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val prefix = mutableListOf<SettingsSearchResult>()
        val titleContains = mutableListOf<SettingsSearchResult>()
        val secondary = mutableListOf<SettingsSearchResult>()
        val seenTitles = HashSet<String>()

        for (page in pages) {
            val normTitle = normalize(page.title)
            if (normTitle.isEmpty()) continue
            val normSub = normalize(page.subtitle)
            val normKw = normalize(page.keywords)
            when {
                normTitle.startsWith(q) -> if (seenTitles.add(normTitle)) prefix.add(page)
                normTitle.contains(q) -> if (seenTitles.add(normTitle)) titleContains.add(page)
                normSub.contains(q) || normKw.contains(q) -> if (seenTitles.add(normTitle)) secondary.add(page)
            }
        }
        return (prefix + titleContains + secondary).take(limit)
    }

    /** Merges VibeOS direct pages with live `SearchIndexablesContract` results, deduplicating by title. */
    fun mergeSettingsPages(
        vibeOsPages: List<SettingsSearchResult>,
        indexedPages: List<SettingsSearchResult>,
    ): List<SettingsSearchResult> {
        val seen = HashSet<String>()
        val out = mutableListOf<SettingsSearchResult>()
        for (page in vibeOsPages) {
            if (seen.add(normalize(page.title))) {
                out.add(page)
            }
        }
        for (page in indexedPages) {
            val key = normalize(page.title)
            if (key.isNotEmpty() && seen.add(key)) {
                out.add(page)
            }
        }
        return out
    }

    fun emptyMessage(query: String): String {
        val q = query.trim()
        return if (q.isEmpty()) {
            "Search apps, contacts, and settings on this phone."
        } else {
            "No results for “$q”."
        }
    }

    private fun normalize(text: String): String =
        AllAppsSearchSpec.stripDiacritics(text.trim()).lowercase(Locale.ROOT)
}
