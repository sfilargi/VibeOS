/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.charging

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File

/**
 * Host Robolectric Native Graphics (RNG) screenshot and behavior tests for all user-visible
 * VibeOS v5 surfaces of `VibeOSMacanCharging` at OnePlus 15R (`macan`) resolution
 * (`1272 x 2800 px` @ `480 dpi` / `424 x 933 dp`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class VibeChargingScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun healthyState(): BatteryHealthUiState = BatteryHealthUiState(
        title = "Battery health",
        capacityTitle = "Maximum capacity",
        capacityText = "98%",
        capacityPercent = 98,
        capacityTone = CapacityTone.NORMAL,
        capacityDescription = "The maximum capacity is an estimate of your device's current battery capacity compared to when it was new. A lower percentage means less usage time between charges.",
        warningText = null,
        boosterTitle = "Battery Booster",
        boosterSummary = "Battery Booster combines biomimetic electrolyte technology and an exclusive intelligent battery health algorithm to keep lithium ions active for an extended battery life.",
        smartTitle = "Smart charging",
        smartSummary = "When the battery level reaches 80%, charging pauses and resumes in time to finish charging by the time you set.",
        smartOn = false,
        readyByTitle = "Charged by",
        readyByText = "7:00 AM",
        limitTitle = "Custom charging limit",
        limitOn = true,
        limitSliderTitle = "Battery",
        limitLevel = 80,
        limitLevelText = "80%",
        limitDescription = "Set a charging limit based on your needs. It's recommended to set the charging limit between 80%–90% to slow down battery aging.",
        showResume = true,
        resumeTitle = "Resume charging at 95%",
        resumeSummary = "Charging automatically stops when the battery is fully charged and resumes when your battery level drops below 95%.",
        resumeOn = true,
    )

    private fun warningHealthState(): BatteryHealthUiState = healthyState().copy(
        capacityText = "74%",
        capacityPercent = 74,
        capacityTone = CapacityTone.ACCENT,
        warningText = "Your device's battery capacity is low. This will impact battery life.",
        smartOn = true,
        limitOn = false,
    )

    private fun chargeSettingsState(plugged: Boolean = true): ChargeSettingsUiState = ChargeSettingsUiState(
        title = "Charging settings",
        showRapid = true,
        rapidTitle = "Smart rapid charging",
        rapidSummary = "Charge your device faster using a genuine power adapter and cable. The device may get warmer during charging.",
        rapidOn = true,
        bypassTitle = "Bypass charging",
        bypassSummary = "Directly supply power to the system when the battery has been charged to the threshold. This will help reduce device heating. This feature will automatically turn off when the device has finished charging.",
        bypassOn = plugged,
        plugged = plugged,
        thresholdTitle = "Threshold",
        thresholdValue = 60,
        thresholdText = "60%",
        footerText = "Connect your phone to a wired charger before turning on bypass charging.",
    )

    private fun batteryInfoState(): BatteryInfoUiState = BatteryInfoUiState(
        title = "Battery information",
        capacityTitle = "Maximum capacity",
        capacityValue = "98%",
        manufacturedTitle = "Manufacture date",
        manufacturedValue = "2026-08-15",
        firstUseTitle = "First use",
        firstUseValue = "2026-10-02",
        firstUseIsNote = false,
        cyclesTitle = "Cycle count",
        cyclesValue = "42",
    )

    @Test
    fun captureAllChargingScreens() {
        val requested = RamsScreenshotRule.requestedV5Screens()
        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "BatteryHealth" to {
                VibeTheme { BatteryHealthScreen(state = healthyState()) }
            },
            "BatteryHealthWarning" to {
                VibeTheme { BatteryHealthScreen(state = warningHealthState()) }
            },
            "ChargedByTimePicker" to {
                VibeTheme {
                    ChargedByTimePickerScreen(
                        title = "Charged by",
                        buffer = ChargingTimeBuffer.fromMinuteOfDay(7 * 60),
                        previewText = "7:00 AM",
                    )
                }
            },
            "ChargeSettings" to {
                VibeTheme { ChargeSettingsScreen(state = chargeSettingsState(plugged = true)) }
            },
            "ChargeSettingsUnplugged" to {
                VibeTheme { ChargeSettingsScreen(state = chargeSettingsState(plugged = false)) }
            },
            "BatteryInfo" to {
                VibeTheme { BatteryInfoScreen(state = batteryInfoState()) }
            },
            "DialogLimitRecommend" to {
                VibeTheme {
                    ChargingAlertOverlay(
                        title = "Set charging limit to 80%",
                        message = "The device has been charging for too long while the battery level is still high. Set the charging limit to 80% to slow down battery aging.",
                        positiveLabel = "Settings",
                        negativeLabel = "Cancel",
                    )
                }
            },
            "DialogThermalShutdown" to {
                VibeTheme {
                    ChargingAlertOverlay(
                        title = null,
                        message = "The device is overheated. It will shut down automatically after 15 seconds. Please wait until the device is cooled before rebooting it.",
                        positiveLabel = "Power Off Now",
                        negativeLabel = "Got it",
                        urgent = true,
                    )
                }
            },
        )

        var captured = 0
        for ((name, content) in screens) {
            if (requested != null && name !in requested) continue
            val bitmap = screenshotRule.captureV5Screen(name = name, content = content)
            assertEquals("Unexpected width for $name", RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
            assertEquals("Unexpected height for $name", RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
            val png = File(RamsScreenshotRule.resolveV5CaptureDir(), "$name.png")
            assertTrue("Missing screenshot for $name", png.isFile && png.length() > 0L)
            captured++
        }
        assertTrue("Expected at least one screenshot", captured > 0)
    }

    @Test
    fun bypassSwitchRespectsPluggedEnabledState() {
        var toggled = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                ChargeSettingsScreen(
                    state = chargeSettingsState(plugged = false),
                    onToggleBypass = { toggled = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Bypass charging").performClick()
        assertFalse("Bypass charging must ignore clicks when unplugged", toggled)
    }

    @Test
    fun rapidSwitchInvokesCallback() {
        var rapidState: Boolean? = null
        screenshotRule.composeRule.setContent {
            VibeTheme {
                ChargeSettingsScreen(
                    state = chargeSettingsState(plugged = true),
                    onToggleRapid = { rapidState = it },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithContentDescription("Smart rapid charging").performClick()
        assertEquals(false, rapidState)
    }

    @Test
    fun readyByPickerValidatesAndSavesTime() {
        var buf = ChargingTimeBuffer.fromMinuteOfDay(7 * 60)
        assertTrue(buf.isValid)
        assertEquals(420, buf.minuteOfDay)

        // First digit replaces pristine value.
        buf = buf.append("0").append("6").append("3").append("0")
        assertTrue(buf.isValid)
        assertEquals(6, buf.hour)
        assertEquals(30, buf.minute)
        assertEquals(390, buf.minuteOfDay)

        // Out-of-range hour is invalid.
        val invalid = ChargingTimeBuffer(digits = "2599", pristine = false)
        assertFalse(invalid.isValid)

        var saved = false
        screenshotRule.composeRule.setContent {
            VibeTheme {
                ChargedByTimePickerScreen(
                    title = "Charged by",
                    buffer = buf,
                    previewText = "6:30 AM",
                    onSave = { saved = true },
                )
            }
        }
        screenshotRule.composeRule.onNodeWithText("Save").performClick()
        assertTrue("Valid time should trigger Save", saved)
    }
}
