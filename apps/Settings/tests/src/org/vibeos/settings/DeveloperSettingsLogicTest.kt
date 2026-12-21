/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM JUnit 4 unit tests for [DeveloperSettingsLogic] (`v37-settings-all`). */
class DeveloperSettingsLogicTest {

    @Test
    fun buildNumberSevenTapCountdownMatchesAosp() {
        var remaining = DeveloperSettingsLogic.TAPS_TO_BE_A_DEVELOPER
        // Tap 1: 6 remaining -> silent
        val t1 = DeveloperSettingsLogic.onBuildNumberTap(false, true, false, remaining)
        assertEquals(6, t1.remainingTaps)
        assertNull(t1.message)
        assertFalse(t1.shouldRequestUnlock)
        remaining = t1.remainingTaps

        // Tap 2..6: countdown 5..1 shown
        for (expected in 5 downTo 1) {
            val r = DeveloperSettingsLogic.onBuildNumberTap(false, true, false, remaining)
            assertEquals(expected, r.remainingTaps)
            assertNotNull(r.message)
            assertTrue(r.message!!.contains(expected.toString()))
            assertFalse(r.shouldRequestUnlock)
            remaining = r.remainingTaps
        }

        // Tap 7: triggers unlock request
        val t7 = DeveloperSettingsLogic.onBuildNumberTap(false, true, false, remaining)
        assertTrue(t7.shouldRequestUnlock)

        // Already enabled
        val already = DeveloperSettingsLogic.onBuildNumberTap(true, true, false, 0)
        assertFalse(already.shouldRequestUnlock)
        assertEquals("No need, you are already a developer.", already.message)

        // Non-admin or admin-disallowed blocked
        val nonAdmin = DeveloperSettingsLogic.onBuildNumberTap(false, false, false, 7)
        assertFalse(nonAdmin.shouldRequestUnlock)
        assertNotNull(nonAdmin.message)

        val blocked = DeveloperSettingsLogic.onBuildNumberTap(false, true, true, 7)
        assertFalse(blocked.shouldRequestUnlock)
        assertEquals("Blocked by your admin", blocked.message)
    }

    @Test
    fun deviceNameValidationEnforcesNonEmptyAnd32Utf8Bytes() {
        assertNotNull(DeveloperSettingsLogic.validateDeviceName(""))
        assertNotNull(DeveloperSettingsLogic.validateDeviceName("   "))
        assertNull(DeveloperSettingsLogic.validateDeviceName("My Phone"))
        assertNull(DeveloperSettingsLogic.validateDeviceName("a".repeat(32)))
        assertNotNull(DeveloperSettingsLogic.validateDeviceName("a".repeat(33)))
        // Multi-byte UTF-8 characters count by UTF-8 byte length (matching WifiDeviceNameTextValidator).
        assertNotNull(DeveloperSettingsLogic.validateDeviceName("Ω".repeat(17)))
    }

    @Test
    fun smallestWidthValidationAndDensityFormulaMatchAosp() {
        assertNotNull(DeveloperSettingsLogic.validateSmallestWidthDp("").second)
        assertNotNull(DeveloperSettingsLogic.validateSmallestWidthDp("319").second)
        assertNotNull(DeveloperSettingsLogic.validateSmallestWidthDp("1001").second)
        assertEquals(424 to null, DeveloperSettingsLogic.validateSmallestWidthDp("424"))
        // 1272 px / 424 dp * 160 = 480 dpi
        assertEquals(480, DeveloperSettingsLogic.densityDpiForSmallestWidth(1272, 424))
        // Clamps to 320 dp minimum
        assertEquals(636, DeveloperSettingsLogic.densityDpiForSmallestWidth(1272, 200))
    }

    @Test
    fun emergencyNumberOverrideValidationAllowsBlankOrDialable() {
        assertNull(DeveloperSettingsLogic.validateEmergencyNumberOverride(""))
        assertNull(DeveloperSettingsLogic.validateEmergencyNumberOverride("   "))
        assertNull(DeveloperSettingsLogic.validateEmergencyNumberOverride("112"))
        assertNull(DeveloperSettingsLogic.validateEmergencyNumberOverride("+1-911"))
        assertNotNull(DeveloperSettingsLogic.validateEmergencyNumberOverride("call-help"))
        assertNotNull(DeveloperSettingsLogic.validateEmergencyNumberOverride("---"))
    }

    @Test
    fun animationScaleAndProcessLimitAndFreezerLabelsMatchAosp() {
        assertEquals("Animation off", DeveloperSettingsLogic.animationScaleLabel(0f))
        assertEquals("Animation scale .5x", DeveloperSettingsLogic.animationScaleLabel(0.5f))
        assertEquals("Animation scale 1x", DeveloperSettingsLogic.animationScaleLabel(1.0f))
        assertEquals("Standard limit", DeveloperSettingsLogic.backgroundProcessLimitLabel(-1))
        assertEquals("No background processes", DeveloperSettingsLogic.backgroundProcessLimitLabel(0))
        assertEquals("At most 4 processes", DeveloperSettingsLogic.backgroundProcessLimitLabel(4))
        assertEquals("Device default", DeveloperSettingsLogic.cachedAppsFreezerLabel("device_default"))
        assertEquals("Enabled", DeveloperSettingsLogic.cachedAppsFreezerLabel("enabled"))
        assertEquals("Disabled", DeveloperSettingsLogic.cachedAppsFreezerLabel("disabled"))

        // Sysprop-backed controls (logd_prop, debug_prop, bluetooth_prop)
        assertEquals("Off", DeveloperSettingsLogic.loggerBufferSizeLabel("32768"))
        assertEquals("256K per log buffer", DeveloperSettingsLogic.loggerBufferSizeLabel("262144"))
        assertEquals("8M per log buffer", DeveloperSettingsLogic.loggerBufferSizeLabel("8388608"))
        assertEquals("Off", DeveloperSettingsLogic.profileHwuiLabel("false"))
        assertEquals("On screen as bars", DeveloperSettingsLogic.profileHwuiLabel("visual_bars"))
        assertEquals("In adb shell dumpsys gfxinfo", DeveloperSettingsLogic.profileHwuiLabel("true"))
        assertEquals("Disabled", DeveloperSettingsLogic.btSnoopLogLabel("disabled"))
        assertEquals("Enabled Filtered", DeveloperSettingsLogic.btSnoopLogLabel("filtered"))
        assertEquals("Enabled", DeveloperSettingsLogic.btSnoopLogLabel("full"))
        assertEquals("AVRCP 1.6", DeveloperSettingsLogic.btAvrcpVersionLabel("avrcp16"))
        assertEquals("MAP 1.4 (Default)", DeveloperSettingsLogic.btMapVersionLabel("map14"))
        assertEquals("Use System Default: 5", DeveloperSettingsLogic.btMaxConnectedAudioLabel("", 5))
        assertEquals("3", DeveloperSettingsLogic.btMaxConnectedAudioLabel("3", 5))
    }

    @Test
    fun migratedPublicAndInternalActionsResolveToNativeDestinations() {
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.Main,
            DeveloperSettingsLogic.resolveDestinationForAction("android.settings.SETTINGS"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.DeveloperOptions,
            DeveloperSettingsLogic.resolveDestinationForAction("android.settings.APPLICATION_DEVELOPMENT_SETTINGS"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.DeveloperOptions,
            DeveloperSettingsLogic.resolveDestinationForAction("com.android.settings.APPLICATION_DEVELOPMENT_SETTINGS"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.EmergencySos,
            DeveloperSettingsLogic.resolveDestinationForAction("android.settings.EMERGENCY_SETTINGS"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.About,
            DeveloperSettingsLogic.resolveDestinationForAction("android.settings.DEVICE_INFO_SETTINGS"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.About,
            DeveloperSettingsLogic.resolveDestinationForAction("android.settings.DEVICE_NAME"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.ResetOptions,
            DeveloperSettingsLogic.resolveDestinationForAction("com.android.settings.action.FACTORY_RESET"),
        )
        assertEquals(
            DeveloperSettingsLogic.ResolvedMoreDestination.SandboxedGooglePlay,
            DeveloperSettingsLogic.resolveDestinationForAction(DeveloperSettingsLogic.ACTION_SANDBOXED_GOOGLE_PLAY),
        )
        assertNull(DeveloperSettingsLogic.resolveDestinationForAction("android.settings.UNKNOWN"))
    }
}
