/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import java.util.Locale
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
            "org.vibeos.camera" to KnownTool.Camera,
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
    fun dynamicStillImageCameraPackageMapsToCameraTool() {
        assertEquals(KnownTool.Monogram, LauncherCatalogSpec.resolveTool("com.example.devicecamera"))
        assertEquals(
            KnownTool.Camera,
            LauncherCatalogSpec.resolveTool(
                packageName = "com.example.devicecamera",
                cameraPackages = setOf("com.example.devicecamera"),
            ),
        )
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
            AppEntrySpec("org.vibeos.camera", ".Camera", 0L, "Camera", false),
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
        val camera = AppEntrySpec("org.vibeos.camera", ".Camera", 0L, "Camera", false)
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
        val camera = AppEntrySpec("org.vibeos.camera", ".Camera", 0L, "Camera", false)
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
            controlsOpen = true,
            activePlaceName = "Tools",
            searchQuery = "cam",
            keyboardVisible = true,
        )
        assertFalse(opened.isAtHome)

        val reset = opened.resetToHome()
        assertTrue(reset.isAtHome)
        assertFalse(reset.drawerOpen)
        assertFalse(reset.controlsOpen)
        assertNull(reset.activePlaceName)
        assertEquals("", reset.searchQuery)
        assertFalse(reset.keyboardVisible)
    }

    @Test
    fun homeLayoutModeDefaultsToFourPlacesPerDecision1OptionA() {
        assertEquals(HomeLayoutMode.FourPlaces, HomeLayoutMode.fromStorage(null))
        assertEquals(HomeLayoutMode.FourPlaces, HomeLayoutMode.fromStorage("unknown"))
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
                AppEntrySpec("org.vibeos.camera", ".Main", 0L, "Camera", false),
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

    @Test
    fun workProfilePausedWordAndPrivateProfileHomeExclusion() {
        assertNull(LauncherCatalogSpec.profileWord(isWorkProfile = false, isProfilePaused = true))
        assertEquals("Work", LauncherCatalogSpec.profileWord(isWorkProfile = true, isProfilePaused = false))
        assertEquals(
            "Work · Paused",
            LauncherCatalogSpec.profileWord(isWorkProfile = true, isProfilePaused = true),
        )

        val personalPhone = AppEntrySpec("org.vibeos.phone", ".Main", 0L, "Phone", isWorkProfile = false)
        val privateNotes = AppEntrySpec(
            packageName = "org.vibeos.notes",
            className = ".Main",
            userSerialNumber = 20L,
            label = "Notes",
            isWorkProfile = false,
            isPrivateProfile = true,
        )
        val privateBank = AppEntrySpec(
            packageName = "com.example.secret",
            className = ".Main",
            userSerialNumber = 20L,
            label = "Secret Bank",
            isWorkProfile = false,
            isPrivateProfile = true,
        )

        // Private Space apps must never appear on Home, even as defaults or saved primary keys.
        val defaultPrimary = LauncherCatalogSpec.resolvePrimaryEntries(listOf(personalPhone, privateNotes))
        assertEquals(listOf(personalPhone), defaultPrimary)

        val configuredPrimary = LauncherCatalogSpec.resolvePrimaryEntries(
            allApps = listOf(personalPhone, privateNotes, privateBank),
            configuredKeys = listOf(privateBank.storageKey, personalPhone.storageKey, privateNotes.storageKey),
        )
        assertEquals(listOf(personalPhone), configuredPrimary)
    }

    @Test
    fun privateSpaceAppsRenderInBottomPrivateSectionAndOmitWhenLocked() {
        val alpha = AppEntrySpec("com.example.alpha", ".Main", 0L, "Alpha", isWorkProfile = false)
        val zeta = AppEntrySpec("com.example.zeta", ".Main", 0L, "Zeta", isWorkProfile = false)
        val privateVault = AppEntrySpec(
            "com.example.vault",
            ".Main",
            20L,
            "Vault",
            isWorkProfile = false,
            isPrivateProfile = true,
        )
        val privateChat = AppEntrySpec(
            "com.example.pchat",
            ".Main",
            20L,
            "Alpha Chat",
            isWorkProfile = false,
            isPrivateProfile = true,
        )

        // When Private Space is locked, no private entries are loaded -> no "Private" section.
        val lockedApps = LauncherCatalogSpec.sortAllApps(listOf(zeta, alpha))
        val lockedSections = AllAppsSearchSpec.buildSections(
            apps = lockedApps,
            query = "",
            labelOf = { it.label },
            isPrivate = { it.isPrivateProfile },
        )
        assertEquals(listOf("A", "Z"), lockedSections.map { it.letter })

        // When unlocked, Private Space entries sit in a dedicated "Private" section at the bottom.
        val unlockedApps = LauncherCatalogSpec.sortAllApps(listOf(privateVault, zeta, privateChat, alpha))
        val unlockedSections = AllAppsSearchSpec.buildSections(
            apps = unlockedApps,
            query = "",
            labelOf = { it.label },
            isPrivate = { it.isPrivateProfile },
        )
        assertEquals(listOf("A", "Z", "Private"), unlockedSections.map { it.letter })
        assertEquals(listOf("Alpha Chat", "Vault"), unlockedSections.last().apps.map { it.label })

        // Searching filters both regular and unlocked Private Space apps while keeping Private last.
        val searchSections = AllAppsSearchSpec.buildSections(
            apps = unlockedApps,
            query = "alpha",
            labelOf = { it.label },
            isPrivate = { it.isPrivateProfile },
        )
        assertEquals(listOf("A", "Private"), searchSections.map { it.letter })
        assertEquals(listOf("Alpha"), searchSections[0].apps.map { it.label })
        assertEquals(listOf("Alpha Chat"), searchSections[1].apps.map { it.label })
    }

    @Test
    fun enterLaunchGuardRequiresNonBlankQueryAndMatch() {
        assertFalse(AllAppsSearchSpec.shouldLaunchOnEnter("", hasTopMatch = true))
        assertFalse(AllAppsSearchSpec.shouldLaunchOnEnter("   \t", hasTopMatch = true))
        assertFalse(AllAppsSearchSpec.shouldLaunchOnEnter("ca", hasTopMatch = false))
        assertTrue(AllAppsSearchSpec.shouldLaunchOnEnter("ca", hasTopMatch = true))
    }

    @Test
    fun collatorSortingAndNfdSectioningHandleAccentedLatinAndGreekLabels() {
        val latin = LauncherCatalogSpec.sortAllApps(
            entries = listOf(
                AppEntrySpec("com.example.f", ".Main", 0L, "Files", false),
                AppEntrySpec("com.example.e", ".Main", 0L, "Éclair", false),
                AppEntrySpec("com.example.d", ".Main", 0L, "Dialer", false),
            ),
            locale = Locale.US,
        )
        assertEquals(listOf("Dialer", "Éclair", "Files"), latin.map { it.label })
        assertEquals("E", AllAppsSearchSpec.sectionLetter("Éclair"))
        assertEquals(
            listOf("Éclair"),
            AllAppsSearchSpec.filterAndOrder(latin, "ec") { it.label }.map { it.label },
        )

        val greekLocale = Locale.forLanguageTag("el-GR")
        val greek = LauncherCatalogSpec.sortAllApps(
            entries = listOf(
                AppEntrySpec("com.example.z", ".Main", 0L, "Ζωγραφική", false),
                AppEntrySpec("com.example.e", ".Main", 0L, "Έγγραφα", false),
                AppEntrySpec("com.example.a", ".Main", 0L, "Άλμπουμ", false),
                AppEntrySpec("com.example.d", ".Main", 0L, "Διαδρομές", false),
                AppEntrySpec("com.example.b", ".Main", 0L, "Βιβλία", false),
            ),
            locale = greekLocale,
        )
        assertEquals(
            listOf("Άλμπουμ", "Βιβλία", "Διαδρομές", "Έγγραφα", "Ζωγραφική"),
            greek.map { it.label },
        )
        val greekSections = AllAppsSearchSpec.groupIntoSections(greek) { it.label }
        assertEquals(listOf("Α", "Β", "Δ", "Ε", "Ζ"), greekSections.map { it.letter })
        assertEquals(
            listOf("Άλμπουμ"),
            AllAppsSearchSpec.filterAndOrder(greek, "αλ") { it.label }.map { it.label },
        )
    }

    @Test
    fun millisUntilNextMinuteAlignsToMinuteBoundary() {
        assertEquals(60_050L, AllAppsSearchSpec.millisUntilNextMinute(0L))
        assertEquals(30_050L, AllAppsSearchSpec.millisUntilNextMinute(30_000L))
        assertEquals(60L, AllAppsSearchSpec.millisUntilNextMinute(59_990L))
    }
}
