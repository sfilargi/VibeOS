/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherCatalogSpecTest {

    @Test
    fun allSixteenSystemToolsMapBothRamsAndLegacyPackages() {
        val expected = mapOf(
            "org.vibeos.phone" to KnownTool.Phone,
            "com.android.dialer" to KnownTool.Phone,
            "org.vibeos.messages" to KnownTool.Messages,
            "com.android.messaging" to KnownTool.Messages,
            "org.vibeos.people" to KnownTool.People,
            "com.android.contacts" to KnownTool.People,
            "org.vibeos.mail" to KnownTool.Mail,
            "com.oplus.camera" to KnownTool.Camera,
            "com.android.camera2" to KnownTool.Camera,
            "org.vibeos.photos" to KnownTool.Photos,
            "com.android.gallery3d" to KnownTool.Photos,
            "org.vibeos.listen" to KnownTool.Listen,
            "com.android.music" to KnownTool.Listen,
            "org.vibeos.calendar" to KnownTool.Calendar,
            "com.android.calendar" to KnownTool.Calendar,
            "org.vibeos.notes" to KnownTool.Notes,
            "org.vibeos.clock" to KnownTool.Clock,
            "com.android.deskclock" to KnownTool.Clock,
            "org.vibeos.calculator" to KnownTool.Calculator,
            "com.android.calculator2" to KnownTool.Calculator,
            "org.vibeos.maps" to KnownTool.Maps,
            "org.vibeos.browser" to KnownTool.Browser,
            "org.vibeos.files" to KnownTool.Files,
            "com.android.documentsui" to KnownTool.Files,
            "org.vibeos.settings" to KnownTool.Settings,
            "com.android.settings" to KnownTool.Settings,
            "org.vibeos.appstore" to KnownTool.AppStore,
            "org.fdroid.fdroid" to KnownTool.AppStore,
        )
        for ((pkg, tool) in expected) {
            assertEquals("Package $pkg should map to $tool", tool, LauncherCatalogSpec.resolveTool(pkg))
        }
    }

    @Test
    fun thirdPartyPackagesFallBackToMonogramWithUppercaseInitial() {
        assertEquals(KnownTool.Monogram, LauncherCatalogSpec.resolveTool("org.thoughtcrime.securesms"))
        assertEquals(KnownTool.Monogram, LauncherCatalogSpec.resolveTool("com.example.bank"))
        assertEquals('S', LauncherCatalogSpec.monogramChar("Signal"))
        assertEquals('B', LauncherCatalogSpec.monogramChar("  bank"))
        assertEquals('1', LauncherCatalogSpec.monogramChar("1Password"))
        assertEquals('?', LauncherCatalogSpec.monogramChar("   "))
    }

    @Test
    fun workProfileAppsCarryWorkWordSuffixNotPersonal() {
        assertNull(LauncherCatalogSpec.profileWord(isWorkProfile = false))
        assertEquals("Work", LauncherCatalogSpec.profileWord(isWorkProfile = true))

        val personal = AppEntrySpec("com.example.mail", ".Main", 0L, "Fastmail", isWorkProfile = false)
        val work = AppEntrySpec("com.example.mail", ".Main", 10L, "Fastmail", isWorkProfile = true)
        assertNull(personal.profileWord)
        assertEquals("Work", work.profileWord)

        val sorted = LauncherCatalogSpec.sortAllApps(listOf(work, personal))
        assertEquals(listOf(personal, work), sorted)
    }

    @Test
    fun sortAllAppsExcludesRamsLauncherAndOrdersAlphabetically() {
        val entries = listOf(
            AppEntrySpec(LauncherCatalogSpec.LAUNCHER_PACKAGE, ".MainActivity", 0L, "RamsOS", false),
            AppEntrySpec("com.example.transit", ".Main", 0L, "Transit", false),
            AppEntrySpec("com.example.auth", ".Main", 0L, "authenticator", false),
            AppEntrySpec("com.oplus.camera", ".Camera", 0L, "Camera", false),
        )
        val sorted = LauncherCatalogSpec.sortAllApps(entries)
        assertEquals(listOf("authenticator", "Camera", "Transit"), sorted.map { it.label })
    }

    @Test
    fun primaryToolsFollowFixedDefaultOrderPreferVibeosAndOmitUninstalled() {
        val dialer = AppEntrySpec("com.android.dialer", ".Dialtacts", 0L, "Phone", false)
        val ramsPhone = AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 0L, "Phone", false)
        val workPhone = AppEntrySpec("org.vibeos.phone", ".PhoneActivity", 10L, "Phone", true)
        val messages = AppEntrySpec("com.android.messaging", ".Main", 0L, "Messages", false)
        val camera = AppEntrySpec("com.oplus.camera", ".Camera", 0L, "Camera", false)
        val notes = AppEntrySpec("org.vibeos.notes", ".NotesActivity", 0L, "Notes", false)
        val maps = AppEntrySpec("org.vibeos.maps", ".MapsActivity", 0L, "Maps", false)
        val browser = AppEntrySpec("org.vibeos.browser", ".Main", 0L, "Browser", false)

        // Full 5-tool set prefers personal org.vibeos.phone over legacy dialer and work profile.
        val resolvedFull = LauncherCatalogSpec.resolvePrimaryEntries(
            listOf(maps, browser, workPhone, dialer, camera, messages, notes, ramsPhone),
        )
        assertEquals(listOf(ramsPhone, messages, camera, notes, maps), resolvedFull)

        // Phase 2 partial install (Notes and Maps absent): omits uninstalled tools, never invents.
        val resolvedPartial = LauncherCatalogSpec.resolvePrimaryEntries(
            listOf(browser, camera, dialer, messages),
        )
        assertEquals(listOf(dialer, messages, camera), resolvedPartial)
    }

    @Test
    fun customPrimaryToolsCodecAndResolutionPreserveUserOrder() {
        val browser = AppEntrySpec("org.vibeos.browser", ".Main", 0L, "Browser", false)
        val camera = AppEntrySpec("com.oplus.camera", ".Camera", 0L, "Camera", false)
        val bank = AppEntrySpec("com.example.bank", ".Main", 0L, "Bank", false)

        val encoded = LauncherCatalogSpec.encodePrimaryKeys(
            listOf(bank.storageKey, camera.storageKey, bank.storageKey, "99/missing/.Gone", browser.storageKey),
        )
        val decoded = LauncherCatalogSpec.decodePrimaryKeys(encoded)
        assertEquals(listOf(bank.storageKey, camera.storageKey, "99/missing/.Gone", browser.storageKey), decoded)

        val resolved = LauncherCatalogSpec.resolvePrimaryEntries(
            allApps = listOf(browser, camera, bank),
            configuredKeys = decoded,
        )
        assertEquals(listOf(bank, camera, browser), resolved)
    }

    @Test
    fun homeIntentClassifierAndLayerStateResetAllOpenLayers() {
        assertTrue(
            HomeIntentClassifier.isHomeResetIntent(
                action = HomeIntentClassifier.ACTION_MAIN,
                categories = setOf(HomeIntentClassifier.CATEGORY_HOME, "android.intent.category.DEFAULT"),
            ),
        )
        assertFalse(
            HomeIntentClassifier.isHomeResetIntent(
                action = HomeIntentClassifier.ACTION_ALL_APPS,
                categories = setOf("android.intent.category.DEFAULT"),
            ),
        )
        assertTrue(HomeIntentClassifier.isAllAppsIntent(HomeIntentClassifier.ACTION_ALL_APPS))

        val opened = LauncherLayerState(
            drawerOpen = true,
            ledgerOpen = true,
            controlsOpen = true,
            activePlaceName = "Tools",
            searchQuery = "cam",
            keyboardVisible = true,
        )
        assertFalse(opened.isAtHome)

        val reset = opened.resetToHome()
        assertTrue(reset.isAtHome)
        assertFalse(reset.drawerOpen)
        assertFalse(reset.ledgerOpen)
        assertFalse(reset.controlsOpen)
        assertNull(reset.activePlaceName)
        assertEquals("", reset.searchQuery)
        assertFalse(reset.keyboardVisible)
    }

    @Test
    fun homeLayoutModeDefaultsToFiveToolsPerDecision1OptionA() {
        assertEquals(HomeLayoutMode.FiveTools, HomeLayoutMode.fromStorage(null))
        assertEquals(HomeLayoutMode.FiveTools, HomeLayoutMode.fromStorage("unknown"))
        assertEquals(HomeLayoutMode.FiveTools, HomeLayoutMode.fromStorage("five_tools"))
        assertEquals(HomeLayoutMode.FourPlaces, HomeLayoutMode.fromStorage("four_places"))
    }

    @Test
    fun allAppsSearchOrdersPrefixMatchesFirstAndGroupsByLetterSection() {
        val apps = LauncherCatalogSpec.sortAllApps(
            listOf(
                AppEntrySpec("org.vibeos.appstore", ".Main", 0L, "App store", false),
                AppEntrySpec("org.vibeos.browser", ".Main", 0L, "Browser", false),
                AppEntrySpec("org.vibeos.calculator", ".Main", 0L, "Calculator", false),
                AppEntrySpec("org.vibeos.calendar", ".Main", 0L, "Calendar", false),
                AppEntrySpec("com.oplus.camera", ".Main", 0L, "Camera", false),
                AppEntrySpec("com.example.art", ".Main", 0L, "Art", false),
                AppEntrySpec("com.example.one", ".Main", 0L, "1Password", false),
            ),
        )

        // Unfiltered browse groups alphabetically with "#" for leading digits.
        val allSections = AllAppsSearchSpec.groupIntoSections(apps) { it.label }
        assertEquals(listOf("#", "A", "B", "C"), allSections.map { it.letter })
        assertEquals(listOf("Calculator", "Calendar", "Camera"), allSections[3].apps.map { it.label })

        // "ca" matches Calculator, Calendar, Camera in a single "C" section (KeyboardSearchMockup).
        val caResults = AllAppsSearchSpec.filterAndOrder(apps, "ca") { it.label }
        assertEquals(listOf("Calculator", "Calendar", "Camera"), caResults.map { it.label })
        val caSections = AllAppsSearchSpec.groupIntoSections(caResults) { it.label }
        assertEquals(1, caSections.size)
        assertEquals("C", caSections[0].letter)

        // Prefix match ("Art") ranks strictly before non-prefix match ("Calendar") for "ar".
        val arResults = AllAppsSearchSpec.filterAndOrder(apps, "ar") { it.label }
        assertEquals(listOf("Art", "Calendar"), arResults.map { it.label })
        val arSections = AllAppsSearchSpec.groupIntoSections(arResults) { it.label }
        assertEquals(listOf("A", "C"), arSections.map { it.letter })
    }

    @Test
    fun allAppsSearchEmptyMessageAndQueryEditing() {
        assertEquals("No apps installed.", AllAppsSearchSpec.emptyMessage(""))
        assertEquals("No apps installed.", AllAppsSearchSpec.emptyMessage("   "))
        assertEquals("No app called “xyz”.", AllAppsSearchSpec.emptyMessage("xyz"))
        assertEquals("No app called “ca”.", AllAppsSearchSpec.emptyMessage("  ca  "))

        assertEquals("ca", AllAppsSearchSpec.appendQuery("c", "a"))
        assertEquals("app store", AllAppsSearchSpec.appendQuery("app", " \t\n store"))
        assertEquals("c", AllAppsSearchSpec.backspaceQuery("ca"))
        assertEquals("", AllAppsSearchSpec.backspaceQuery(""))
    }
}
