/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.search.ContactSearchResult
import org.vibeos.launcher.search.HomeSearchSpec
import org.vibeos.launcher.search.SettingsSearchResult

class HomeSearchSpecTest {

    @Test
    fun filtersContactsByPrefixThenSubstringAndPhoneNumber() {
        val contacts = listOf(
            ContactSearchResult("1", "Alex Rivera", "Mobile · 555-0101", "555-0101"),
            ContactSearchResult("2", "Elena", "Mobile · 555-0199", "555-0199"),
            ContactSearchResult("3", "Malia", "Work · 555-0123", "555-0123"),
        )
        val byName = HomeSearchSpec.filterContacts(contacts, "al")
        assertEquals(listOf("Alex Rivera", "Malia"), byName.map { it.name })

        val byDigits = HomeSearchSpec.filterContacts(contacts, "0199")
        assertEquals(listOf("Elena"), byDigits.map { it.name })

        assertTrue(HomeSearchSpec.filterContacts(contacts, "   ").isEmpty())
    }

    @Test
    fun filtersAndMergesSettingsPagesWithoutDuplicates() {
        val vibeOs = HomeSearchSpec.defaultSettingsPages()
        val indexed = listOf(
            SettingsSearchResult(
                id = "idx:battery",
                title = "Battery",
                subtitle = "AOSP duplicate",
                intentAction = "android.intent.action.POWER_USAGE_SUMMARY",
            ),
            SettingsSearchResult(
                id = "idx:nfc",
                title = "NFC",
                subtitle = "Contactless payments",
                keywords = "tap pay",
                intentAction = "android.settings.NFC_SETTINGS",
            ),
        )
        val merged = HomeSearchSpec.mergeSettingsPages(vibeOs, indexed)
        assertEquals(1, merged.count { it.title == "Battery" })
        assertEquals(
            "org.vibeos.settings.ACTION_BATTERY",
            merged.first { it.title == "Battery" }.intentAction,
        )

        val wifiMatches = HomeSearchSpec.filterSettings(merged, "wi-fi")
        assertTrue(wifiMatches.any { it.title == "Network and internet" })

        val nfcMatches = HomeSearchSpec.filterSettings(merged, "nfc")
        assertEquals("NFC", nfcMatches.first().title)
    }
}
