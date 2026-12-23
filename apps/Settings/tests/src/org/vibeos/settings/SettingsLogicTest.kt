/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SettingsLogicTest {

    @Test
    fun brightnessLinearAndHlgRoundTrip() {
        for (pct in listOf(0, 10, 25, 50, 65, 80, 100)) {
            val lin = SettingsLogic.percentToBrightnessFloat(pct, linear = true)
            assertEquals(pct, SettingsLogic.brightnessFloatToPercent(lin, linear = true))
            val hlg = SettingsLogic.percentToBrightnessFloat(pct, linear = false)
            val back = SettingsLogic.brightnessFloatToPercent(hlg, linear = false)
            assertTrue("HLG round-trip drift for $pct -> $back", abs(back - pct) <= 1)
        }
    }

    @Test
    fun steplessVolumeMathPreservesFineStepRange() {
        assertEquals(0, SettingsLogic.percentToVolumeIndex(0, 0, 160))
        assertEquals(80, SettingsLogic.percentToVolumeIndex(50, 0, 160))
        assertEquals(160, SettingsLogic.percentToVolumeIndex(100, 0, 160))
        assertEquals(33, SettingsLogic.volumeIndexToPercent(53, 0, 160))
    }

    @Test
    fun displayAndLockChoicesMapCleanly() {
        assertEquals(0, SettingsLogic.screenOffChoiceForTimeoutMs(30_000))
        assertEquals(1, SettingsLogic.screenOffChoiceForTimeoutMs(60_000))
        assertEquals(2, SettingsLogic.screenOffChoiceForTimeoutMs(300_000))
        assertEquals(3, SettingsLogic.screenOffChoiceForTimeoutMs(Int.MAX_VALUE))
        assertEquals("Screen off after 1 minute", SettingsLogic.screenOffSummary(1))

        assertEquals(0, SettingsLogic.textSizeChoiceForFontScale(1.0f))
        assertEquals(1, SettingsLogic.textSizeChoiceForFontScale(1.15f))
        assertEquals(2, SettingsLogic.textSizeChoiceForFontScale(1.30f))

        assertEquals(0, SettingsLogic.lockAfterChoiceForMs(0))
        assertEquals(1, SettingsLogic.lockAfterChoiceForMs(60_000))
        assertEquals(2, SettingsLogic.lockAfterChoiceForMs(300_000))
        assertEquals("PIN asked at once", SettingsLogic.lockAfterSummary(0))
    }

    @Test
    fun keyboardLanguagesNeverDisableLastLanguage() {
        assertEquals(Pair(true, true), VibeKeyboardSettingsContract.parseEnabledLanguages(null))
        assertEquals(Pair(true, false), VibeKeyboardSettingsContract.parseEnabledLanguages("en"))
        assertEquals(Pair(false, true), VibeKeyboardSettingsContract.parseEnabledLanguages("el"))

        // Disabling Greek when English is on succeeds
        assertEquals(
            Pair(true, false),
            VibeKeyboardSettingsContract.toggleLanguage(true, true, "el", false),
        )
        // Disabling the sole remaining language is refused
        assertNull(VibeKeyboardSettingsContract.toggleLanguage(true, false, "en", false))
        assertNull(VibeKeyboardSettingsContract.toggleLanguage(false, true, "el", false))

        assertEquals("English and Ελληνικά", VibeKeyboardSettingsContract.summary(true, true))
        assertEquals("English", VibeKeyboardSettingsContract.summary(true, false))
        assertEquals("Ελληνικά", VibeKeyboardSettingsContract.summary(false, true))
    }

    @Test
    fun aospHapticsIntensityAndDeviceHardwareDiscoverySorting() {
        assertEquals(0, AospHapticsContract.percentToIntensity(0))
        assertEquals(1, AospHapticsContract.percentToIntensity(33))
        assertEquals(2, AospHapticsContract.percentToIntensity(67))
        assertEquals(3, AospHapticsContract.percentToIntensity(100))
        assertEquals(0, AospHapticsContract.intensityToPercent(0))
        assertEquals(67, AospHapticsContract.intensityToPercent(2))
        assertEquals(100, AospHapticsContract.intensityToPercent(3))
        assertEquals("Medium", AospHapticsContract.intensityLabel(2))

        val entries = listOf(
            DeviceSettingsEntry("org.example.b", ".ActB", "Zeta", order = 20),
            DeviceSettingsEntry("org.example.a", ".ActA", "Alpha", order = 10),
            DeviceSettingsEntry("org.example.a", ".ActA", "Alpha dup", order = 5),
            DeviceSettingsEntry("org.example.c", ".ActC", "Beta", category = "network", order = 10),
        )
        val sorted = DeviceHardwareSettingsContract.sortEntries(entries)
        assertEquals(listOf("Alpha", "Beta", "Zeta"), sorted.map { it.title })
        assertEquals("Alpha, Beta, Zeta", DeviceHardwareSettingsContract.hardwareSummary(entries))
        assertEquals(
            listOf("Beta"),
            DeviceHardwareSettingsContract.entriesForCategory(entries, "network").map { it.title },
        )
    }

    @Test
    fun launcherMigrationPolicyIsGatedAndNeverOverridesUserChoice() {
        // Gate off -> SKIP
        assertEquals(
            SettingsLauncherMigrationPolicy.Action.SKIP,
            SettingsLauncherMigrationPolicy.decide(
                vibeUiEnabled = false,
                markerAlreadySet = false,
                aospSettingsInstalled = true,
                currentComponentState = SettingsLauncherMigrationPolicy.STATE_DEFAULT,
            ),
        )
        // Marker already set -> SKIP (preserves later manual re-enable!)
        assertEquals(
            SettingsLauncherMigrationPolicy.Action.SKIP,
            SettingsLauncherMigrationPolicy.decide(
                vibeUiEnabled = true,
                markerAlreadySet = true,
                aospSettingsInstalled = true,
                currentComponentState = SettingsLauncherMigrationPolicy.STATE_ENABLED,
            ),
        )
        // Clean install / R18 -> R19 OTA with DEFAULT state -> DISABLE_AND_MARK
        assertEquals(
            SettingsLauncherMigrationPolicy.Action.DISABLE_AND_MARK,
            SettingsLauncherMigrationPolicy.decide(
                vibeUiEnabled = true,
                markerAlreadySet = false,
                aospSettingsInstalled = true,
                currentComponentState = SettingsLauncherMigrationPolicy.STATE_DEFAULT,
            ),
        )
        // User explicitly enabled before OTA -> MARK_ONLY (do not override)
        assertEquals(
            SettingsLauncherMigrationPolicy.Action.MARK_ONLY,
            SettingsLauncherMigrationPolicy.decide(
                vibeUiEnabled = true,
                markerAlreadySet = false,
                aospSettingsInstalled = true,
                currentComponentState = SettingsLauncherMigrationPolicy.STATE_ENABLED,
            ),
        )
    }

    @Test
    fun storageBatteryAndCopyMatchControls() {
        assertEquals("87 GB free of 128 GB", SettingsLogic.formatStorage(87_000_000_000L, 128_000_000_000L))
        assertEquals("100%, charging", SettingsLogic.formatBattery(100, true))
        assertEquals("42%", SettingsLogic.formatBattery(42, false))
        assertEquals("Adjusts to the light around you", SettingsLogic.autoBrightnessStateText(true))
        assertEquals("Set by hand", SettingsLogic.autoBrightnessStateText(false))
        assertEquals("Only people and alarms may interrupt", SettingsLogic.silenceStateText(true))
        assertEquals("Calls and messages arrive", SettingsLogic.flightModeStateText(false))
        assertEquals("All radios off", SettingsLogic.flightModeStateText(true))
    }

    @Test
    fun aospDisplayColorModeAndAdaptiveToneContracts() {
        assertEquals(
            "Adjusts warmth to the light around you",
            AospDisplayColorContract.adaptiveToneStateText(true),
        )
        assertEquals(
            "Off",
            AospDisplayColorContract.adaptiveToneStateText(false),
        )
        assertEquals("Natural", AospDisplayColorContract.colorModeLabel(AospDisplayColorContract.COLOR_MODE_NATURAL))
        assertEquals("Boosted", AospDisplayColorContract.colorModeLabel(AospDisplayColorContract.COLOR_MODE_BOOSTED))
        assertEquals("Saturated", AospDisplayColorContract.colorModeLabel(AospDisplayColorContract.COLOR_MODE_SATURATED))
        assertEquals("Adaptive", AospDisplayColorContract.colorModeLabel(AospDisplayColorContract.COLOR_MODE_AUTOMATIC))
        assertEquals(
            1,
            AospDisplayColorContract.nextColorMode(listOf(0, 1, 2), 0),
        )
        assertEquals(
            0,
            AospDisplayColorContract.nextColorMode(listOf(0, 1, 2), 2),
        )
        assertNull(AospDisplayColorContract.nextColorMode(emptyList(), 0))
    }

    @Test
    fun credentialProviderSummariesAndTargets() {

        assertEquals(
            "org.vibeos.vibepass",
            AospSettingsTargets.parsePrimaryCredentialProviderPackage(
                "org.vibeos.vibepass/org.vibeos.vibepass.provider.VibePassCredentialService",
            ),
        )
        assertEquals(
            listOf("org.vibeos.vibepass", "com.example.vault"),
            AospSettingsTargets.parseCredentialProviderPackages(
                "org.vibeos.vibepass/.provider.VibePassCredentialService:com.example.vault/.CredService",
            ),
        )
        assertEquals(
            "VibePass",
            AospSettingsTargets.credentialProviderSummary("VibePass", 1),
        )
        assertEquals(
            "Bitwarden and 1 more",
            AospSettingsTargets.credentialProviderSummary("Bitwarden", 2),
        )
        assertEquals(
            "Manage passkey and password services",
            AospSettingsTargets.credentialProviderSummary(null, 0),
        )

        // Launcher migration alias must never equal SettingsHomepageActivity or FallbackHome.
        assertEquals(
            "com.android.settings.Settings",
            SettingsLauncherMigrationPolicy.AOSP_SETTINGS_LAUNCHER_ALIAS,
        )
        assertTrue(
            SettingsLauncherMigrationPolicy.AOSP_SETTINGS_LAUNCHER_ALIAS != AospSettingsTargets.ACT_HOMEPAGE,
        )
        assertTrue(
            SettingsLauncherMigrationPolicy.AOSP_SETTINGS_LAUNCHER_ALIAS != AospSettingsTargets.ACT_FALLBACK_HOME,
        )
    }

    @Test
    fun wifiSecurityClassificationHandlesWpa3OweTransitionsAndEnterprise() {
        assertEquals(
            WifiSecuritySupport.AuthKind.OPEN,
            WifiSecuritySupport.classify(listOf(WifiSecuritySupport.TYPE_OPEN)),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.OWE,
            WifiSecuritySupport.classify(listOf(WifiSecuritySupport.TYPE_OWE)),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.OWE_TRANSITION,
            WifiSecuritySupport.classify(
                listOf(WifiSecuritySupport.TYPE_OPEN, WifiSecuritySupport.TYPE_OWE),
                enhancedOpenSupported = true,
            ),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.OPEN,
            WifiSecuritySupport.classify(
                listOf(WifiSecuritySupport.TYPE_OPEN, WifiSecuritySupport.TYPE_OWE),
                enhancedOpenSupported = false,
            ),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.SAE,
            WifiSecuritySupport.classify(listOf(WifiSecuritySupport.TYPE_SAE)),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION,
            WifiSecuritySupport.classify(
                listOf(WifiSecuritySupport.TYPE_PSK, WifiSecuritySupport.TYPE_SAE),
                wpa3SaeSupported = true,
            ),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.ENTERPRISE,
            WifiSecuritySupport.classify(listOf(WifiSecuritySupport.TYPE_EAP)),
        )
        assertEquals(
            WifiSecuritySupport.AuthKind.ENTERPRISE,
            WifiSecuritySupport.classify(listOf(WifiSecuritySupport.TYPE_EAP_WPA3_ENTERPRISE)),
        )

        assertEquals(
            WifiSecuritySupport.TYPE_SAE,
            WifiSecuritySupport.primarySecurityType(WifiSecuritySupport.AuthKind.SAE),
        )
        assertEquals(
            WifiSecuritySupport.TYPE_OWE,
            WifiSecuritySupport.primarySecurityType(WifiSecuritySupport.AuthKind.OWE),
        )
        assertEquals(
            WifiSecuritySupport.TYPE_OWE,
            WifiSecuritySupport.primarySecurityType(WifiSecuritySupport.AuthKind.OWE_TRANSITION),
        )
        assertEquals(
            WifiSecuritySupport.TYPE_PSK,
            WifiSecuritySupport.primarySecurityType(WifiSecuritySupport.AuthKind.PSK_SAE_TRANSITION),
        )
        assertTrue(WifiSecuritySupport.isEnterprise(WifiSecuritySupport.AuthKind.ENTERPRISE))
        assertTrue(!WifiSecuritySupport.requiresPassword(WifiSecuritySupport.AuthKind.OWE))
        assertTrue(!WifiSecuritySupport.requiresPassword(WifiSecuritySupport.AuthKind.ENTERPRISE))
        assertTrue(WifiSecuritySupport.requiresPassword(WifiSecuritySupport.AuthKind.SAE))
        assertTrue(WifiSecuritySupport.isPasswordValid(WifiSecuritySupport.AuthKind.PSK, "12345678"))
        assertTrue(!WifiSecuritySupport.isPasswordValid(WifiSecuritySupport.AuthKind.PSK, "short"))
        assertTrue(WifiSecuritySupport.isPasswordValid(WifiSecuritySupport.AuthKind.WEP, "12345"))
        assertTrue(WifiSecuritySupport.isPasswordValid(WifiSecuritySupport.AuthKind.WEP, "0123456789"))
    }

    @Test
    fun formatOsVersionCombinesRealReleaseAndBuildNeverMockupLiterals() {
        assertEquals("0.1.0 · 2026121801", SettingsLogic.formatOsVersion("0.1.0", "2026121801"))
        assertEquals("0.1.0", SettingsLogic.formatOsVersion("0.1.0", ""))
        assertEquals("2026121801", SettingsLogic.formatOsVersion("", "2026121801"))
        assertEquals("0.1.0", SettingsLogic.formatOsVersion("0.1.0", "0.1.0"))
        assertEquals("Unknown", SettingsLogic.formatOsVersion(" ", null))
    }

    @Test
    fun v35ValueMappingsMatchAospWording() {
        assertEquals("Off", SettingsLogic.formatHotspotSummary(hotspotOn = false, otherTetheringOn = false))
        assertEquals("Hotspot on", SettingsLogic.formatHotspotSummary(hotspotOn = true, otherTetheringOn = false))
        assertEquals("Tethering", SettingsLogic.formatHotspotSummary(hotspotOn = false, otherTetheringOn = true))
        assertEquals(
            "Hotspot on, tethering",
            SettingsLogic.formatHotspotSummary(hotspotOn = true, otherTetheringOn = true),
        )

        assertEquals("Off", SettingsLogic.formatPrintingSummary(activeJobCount = 0, enabledServiceCount = 0))
        assertEquals(
            "1 print service on",
            SettingsLogic.formatPrintingSummary(activeJobCount = 0, enabledServiceCount = 1),
        )
        assertEquals(
            "2 print services on",
            SettingsLogic.formatPrintingSummary(activeJobCount = 0, enabledServiceCount = 2),
        )
        assertEquals("1 print job", SettingsLogic.formatPrintingSummary(activeJobCount = 1, enabledServiceCount = 1))
        assertEquals("3 print jobs", SettingsLogic.formatPrintingSummary(activeJobCount = 3, enabledServiceCount = 0))

        assertEquals("Not connected", SettingsLogic.formatBluetoothDeviceSubtitle(connected = false, batteryPercent = 80))
        assertEquals("Connected", SettingsLogic.formatBluetoothDeviceSubtitle(connected = true, batteryPercent = -1))
        assertEquals(
            "Connected · 72% battery",
            SettingsLogic.formatBluetoothDeviceSubtitle(connected = true, batteryPercent = 72),
        )

        assertEquals("Celsius (°C)", SettingsLogic.formatTemperatureUnit("celsius"))
        assertEquals("Fahrenheit (°F)", SettingsLogic.formatTemperatureUnit("fahrenhe"))
        assertEquals("Kelvin (K)", SettingsLogic.formatTemperatureUnit("kelvin"))
        assertEquals("Use default", SettingsLogic.formatTemperatureUnit(""))
        assertEquals("Use default", SettingsLogic.formatTemperatureUnit(null))

        assertEquals("Sunday", SettingsLogic.formatFirstDayOfWeek("sun"))
        assertEquals("Monday", SettingsLogic.formatFirstDayOfWeek("mon"))
        assertEquals("Saturday", SettingsLogic.formatFirstDayOfWeek("sat"))
        assertEquals("Use default", SettingsLogic.formatFirstDayOfWeek(null))

        assertEquals("Power menu", SettingsLogic.formatPowerButtonLongPress(1))
        assertEquals("Digital assistant", SettingsLogic.formatPowerButtonLongPress(5))

        assertEquals("0 min", SettingsLogic.formatScreenTimeDuration(0L))
        assertEquals("45 min", SettingsLogic.formatScreenTimeDuration(45 * 60_000L))
        assertEquals("2 h", SettingsLogic.formatScreenTimeDuration(120 * 60_000L))
        assertEquals("2 h 14 min", SettingsLogic.formatScreenTimeDuration(134 * 60_000L))

        assertEquals("Screen time today", SettingsLogic.formatScreenTimeCaption(0))
        assertEquals("Screen time today · 1 unlock", SettingsLogic.formatScreenTimeCaption(1))
        assertEquals("Screen time today · 46 unlocks", SettingsLogic.formatScreenTimeCaption(46))

        val scaled = SettingsLogic.scaleWellbeingBarHeights(
            listOf(60_000L, 120_000L, 0L, null),
            minBarDp = 8,
            maxBarDp = 96,
        )
        assertEquals(listOf(52, 96, 8, null), scaled)

        assertEquals("Rate 1.0", SettingsLogic.formatTtsSummary(null, 100))
        assertEquals("eSpeak · Rate 1.5", SettingsLogic.formatTtsSummary("eSpeak", 150))

        assertEquals(
            "Temporarily turned on due to Battery Saver",
            SettingsLogic.formatDarkThemeSubtitle(darkThemeOn = true, powerSaveMode = true),
        )
        assertEquals(
            "On · third-party apps use dark theme",
            SettingsLogic.formatDarkThemeSubtitle(darkThemeOn = true, powerSaveMode = false),
        )
        assertEquals(
            "Off · third-party apps use light theme",
            SettingsLogic.formatDarkThemeSubtitle(darkThemeOn = false, powerSaveMode = false),
        )

        assertEquals("VibeOS 34 · 20261219", SettingsLogic.formatSystemUpdateSummary("34", "20261219"))
        assertEquals("System update", SettingsLogic.formatSystemUpdateSummary("", ""))

        val failed = SettingsActionResult.failed(
            "Couldn’t change Do Not Disturb",
            SecurityException("does not have STATUS_BAR_SERVICE"),
        )
        assertTrue(!failed.isOk)
        assertEquals("Couldn’t change Do Not Disturb: does not have STATUS_BAR_SERVICE", failed.message)
    }
}
