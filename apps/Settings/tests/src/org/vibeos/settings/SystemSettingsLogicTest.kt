/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM unit tests for [SystemSettingsLogic] (`v36-native-system`). */
class SystemSettingsLogicTest {

    @Test
    fun batterySaverScheduleClampingAndSharePercents() {
        assertEquals(20, SystemSettingsLogic.clampBatterySaverTriggerLevel(5))
        assertEquals(75, SystemSettingsLogic.clampBatterySaverTriggerLevel(95))
        assertEquals(25, SystemSettingsLogic.clampBatterySaverTriggerLevel(24))
        assertEquals(30, SystemSettingsLogic.clampBatterySaverTriggerLevel(28))

        val slider = SystemSettingsLogic.batterySaverTriggerToSliderPercent(50)
        assertEquals(50, SystemSettingsLogic.sliderPercentToBatterySaverTrigger(slider))
        assertEquals(
            "Turns on at 35%",
            SystemSettingsLogic.formatBatterySaverScheduleSummary(
                SystemSettingsLogic.BatterySaverScheduleMode.PERCENTAGE,
                34,
            ),
        )
        assertEquals(
            "Off",
            SystemSettingsLogic.formatBatterySaverScheduleSummary(
                SystemSettingsLogic.BatterySaverScheduleMode.NONE,
                35,
            ),
        )

        val shares = SystemSettingsLogic.computeBatterySharePercents(listOf(60.0, 30.0, 10.0), 100.0)
        assertEquals(listOf(60, 30, 10), shares)
        assertEquals(listOf(0, 0), SystemSettingsLogic.computeBatterySharePercents(listOf(0.0, 0.0), 0.0))
    }

    @Test
    fun storageSizeFormattingAndTemporaryFilesFormula() {
        assertEquals("0 B", SystemSettingsLogic.formatByteSize(0L))
        assertEquals("512 B", SystemSettingsLogic.formatByteSize(512L))
        assertEquals("45 KB", SystemSettingsLogic.formatByteSize(45_000L))
        assertEquals("4.5 MB", SystemSettingsLogic.formatByteSize(4_500_000L))
        assertEquals("25 MB", SystemSettingsLogic.formatByteSize(25_000_000L))
        assertEquals("3.2 GB", SystemSettingsLogic.formatByteSize(3_200_000_000L))
        assertEquals("42 GB", SystemSettingsLogic.formatByteSize(42_000_000_000L))

        assertEquals(0L, SystemSettingsLogic.computeTemporaryFilesBytes(10_000L, 12_000L))
        assertEquals(
            SystemSettingsLogic.ONE_GIB_BYTES,
            SystemSettingsLogic.computeTemporaryFilesBytes(2_000_000_000L, 1_900_000_000L),
        )
        assertEquals(
            3_000_000_000L,
            SystemSettingsLogic.computeTemporaryFilesBytes(5_000_000_000L, 2_000_000_000L),
        )
    }

    @Test
    fun displayNightLightTimeoutAndNavigationMappings() {
        // Night light intensity is inverted Kelvin: 100% = minK (warmest), 0% = maxK (coolest).
        assertEquals(100, SystemSettingsLogic.nightTempToIntensityPercent(2596, 2596, 4082))
        assertEquals(0, SystemSettingsLogic.nightTempToIntensityPercent(4082, 2596, 4082))
        assertEquals(2596, SystemSettingsLogic.intensityPercentToNightTemp(100, 2596, 4082))
        assertEquals(4082, SystemSettingsLogic.intensityPercentToNightTemp(0, 2596, 4082))

        // Screen timeout & navigation sensitivity
        assertEquals("2 minutes", SystemSettingsLogic.screenTimeoutLabelForMs(120_000L))
        assertEquals("30 minutes", SystemSettingsLogic.screenTimeoutLabelForMs(1_800_000L))
        assertEquals(1, SystemSettingsLogic.sensitivityScaleToIndex(1.0f))
        assertEquals(3, SystemSettingsLogic.sensitivityScaleToIndex(1.5f))
    }

    @Test
    fun accessibilityBalanceServicesAndLocationRelativeTime() {
        assertEquals(50, SystemSettingsLogic.audioBalanceToSliderPercent(0f))
        assertEquals(0f, SystemSettingsLogic.sliderPercentToAudioBalance(50), 1e-4f)
        assertEquals(-1f, SystemSettingsLogic.sliderPercentToAudioBalance(0), 1e-4f)
        assertEquals(1f, SystemSettingsLogic.sliderPercentToAudioBalance(100), 1e-4f)
        assertEquals("Centered", SystemSettingsLogic.formatAudioBalanceLabel(0f))
        assertEquals("Left 50%", SystemSettingsLogic.formatAudioBalanceLabel(-0.5f))
        assertEquals("Right 40%", SystemSettingsLogic.formatAudioBalanceLabel(0.4f))

        val added = SystemSettingsLogic.toggleColonSeparatedComponent("pkg.a/.SvcA", "pkg.b/.SvcB", true)
        assertEquals("pkg.a/.SvcA:pkg.b/.SvcB", added)
        val removed = SystemSettingsLogic.toggleColonSeparatedComponent(added, "pkg.a/.SvcA", false)
        assertEquals("pkg.b/.SvcB", removed)

        val now = 10_000_000L
        assertEquals("Just now", SystemSettingsLogic.formatRelativeLocationTime(now - 20_000L, now))
        assertEquals("1 min ago", SystemSettingsLogic.formatRelativeLocationTime(now - 60_000L, now))
        assertEquals("15 min ago", SystemSettingsLogic.formatRelativeLocationTime(now - 900_000L, now))
        assertEquals("2 hr ago", SystemSettingsLogic.formatRelativeLocationTime(now - 7_200_000L, now))
    }

    @Test
    fun regionalPreferencesTtsKeyboardsAndTimeZoneHelpers() {
        assertEquals(
            "und-u-mu-celsius-fw-mon-ms-metric",
            SystemSettingsLogic.buildRegionalPreferenceTag("celsius", "mon", "metric"),
        )
        assertEquals("", SystemSettingsLogic.buildRegionalPreferenceTag("", "", ""))
        assertEquals(listOf("el-GR", "en-US"), SystemSettingsLogic.moveListItem(listOf("en-US", "el-GR"), 1, 0))

        // TTS rate & pitch round-trip around 1.0x default (50%)
        assertEquals(50, SystemSettingsLogic.ttsRateToSliderPercent(100))
        assertEquals(100, SystemSettingsLogic.sliderPercentToTtsRate(50))
        assertEquals(50, SystemSettingsLogic.ttsPitchToSliderPercent(100))
        assertEquals(100, SystemSettingsLogic.sliderPercentToTtsPitch(50))

        // Virtual keyboards ENABLED_INPUT_METHODS preserving subtype hashes
        val imes = "org.vibeos.keyboard/.VibeImeService;12345:com.other/.Ime"
        assertEquals(
            "org.vibeos.keyboard/.VibeImeService;12345",
            SystemSettingsLogic.updateEnabledInputMethods(imes, "com.other/.Ime", false),
        )
        assertEquals(
            "org.vibeos.keyboard/.VibeImeService;12345:com.third/.Ime",
            SystemSettingsLogic.updateEnabledInputMethods(
                "org.vibeos.keyboard/.VibeImeService;12345",
                "com.third/.Ime",
                true,
            ),
        )

        // Time zone offset & search query
        assertEquals("GMT+02:00", SystemSettingsLogic.formatGmtOffset(2 * 3_600_000))
        assertEquals("GMT−08:00", SystemSettingsLogic.formatGmtOffset(-8 * 3_600_000))
        assertTrue(
            SystemSettingsLogic.matchesTimeZoneQuery(
                "Europe/Athens",
                "Athens",
                "Eastern European Time · Europe",
                "GMT+02:00",
                "athens",
            ),
        )
        assertFalse(
            SystemSettingsLogic.matchesTimeZoneQuery(
                "Europe/Athens",
                "Athens",
                "Eastern European Time · Europe",
                "GMT+02:00",
                "tokyo",
            ),
        )
    }

    @Test
    fun resolveSystemIntentCoversAllMigratedPublicActions() {
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.BatteryUsage,
            SystemSettingsLogic.resolveSystemIntent("android.intent.action.POWER_USAGE_SUMMARY"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.BatterySaver,
            SystemSettingsLogic.resolveSystemIntent("android.settings.BATTERY_SAVER_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Storage,
            SystemSettingsLogic.resolveSystemIntent("android.settings.INTERNAL_STORAGE_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Sound,
            SystemSettingsLogic.resolveSystemIntent("android.settings.SOUND_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Display,
            SystemSettingsLogic.resolveSystemIntent("android.settings.DISPLAY_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.NightLight,
            SystemSettingsLogic.resolveSystemIntent("android.settings.NIGHT_DISPLAY_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.ScreenTimeout,
            SystemSettingsLogic.resolveSystemIntent("android.settings.SCREEN_TIMEOUT_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.SystemNavigation,
            SystemSettingsLogic.resolveSystemIntent("com.android.settings.NAVIGATION_MODE_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Accessibility,
            SystemSettingsLogic.resolveSystemIntent("android.settings.ACCESSIBILITY_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.PrivacyDashboard,
            SystemSettingsLogic.resolveSystemIntent("android.settings.PRIVACY_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Backup,
            SystemSettingsLogic.resolveSystemIntent("com.android.settings.BACKUP_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.Location,
            SystemSettingsLogic.resolveSystemIntent("android.settings.LOCATION_SOURCE_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.MultipleUsers,
            SystemSettingsLogic.resolveSystemIntent("android.settings.USER_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.PasswordsAccounts,
            SystemSettingsLogic.resolveSystemIntent("android.settings.SYNC_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.AddAccount,
            SystemSettingsLogic.resolveSystemIntent("android.settings.ADD_ACCOUNT_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.SystemLanguages,
            SystemSettingsLogic.resolveSystemIntent("android.settings.LOCALE_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.RegionalPreferences,
            SystemSettingsLogic.resolveSystemIntent("android.settings.REGIONAL_PREFERENCES_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.TextToSpeech,
            SystemSettingsLogic.resolveSystemIntent("com.android.settings.TTS_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.ManageKeyboards,
            SystemSettingsLogic.resolveSystemIntent("android.settings.INPUT_METHOD_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.DateTime,
            SystemSettingsLogic.resolveSystemIntent("android.settings.DATE_SETTINGS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.TrustedCredentials,
            SystemSettingsLogic.resolveSystemIntent("com.android.settings.TRUSTED_CREDENTIALS"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.TrustedCredentials,
            SystemSettingsLogic.resolveSystemIntent("com.android.settings.TRUSTED_CREDENTIALS_USER"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.ClearCredentials,
            SystemSettingsLogic.resolveSystemIntent("com.android.credentials.RESET"),
        )
        assertEquals(
            SystemSettingsLogic.ResolvedSystemDestination.PrivacyDashboard,
            SystemSettingsLogic.resolveSystemIntent("android.settings.PRIVACY_CONTROLS"),
        )
        assertNull(SystemSettingsLogic.resolveSystemIntent("android.settings.UNKNOWN_ACTION"))
    }

    @Test
    fun trustedCredentialFormattingAndUserNameValidationMatchAosp() {
        assertEquals(
            "ISRG" to "ISRG Root X1",
            SystemSettingsLogic.formatCertSubject("ISRG Root X1", "ISRG", "Security", "CN=ISRG"),
        )
        assertEquals(
            "ISRG" to "Security",
            SystemSettingsLogic.formatCertSubject("", "ISRG", "Security", "O=ISRG"),
        )
        assertEquals(
            "My Local CA" to "",
            SystemSettingsLogic.formatCertSubject("My Local CA", "", "", "CN=My Local CA"),
        )
        assertEquals(
            "0A:FF:10",
            SystemSettingsLogic.formatSha256Fingerprint(byteArrayOf(0x0A, 0xFF.toByte(), 0x10)),
        )
        assertNull(SystemSettingsLogic.validateUserName("Alex"))
        assertTrue(SystemSettingsLogic.validateUserName("   ") != null)
        assertTrue(SystemSettingsLogic.validateUserName("a".repeat(101)) != null)
    }
}
