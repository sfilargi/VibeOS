/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.audio

import android.content.Context
import android.graphics.Bitmap
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class AudioV5RoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureAndVerifyAudioFeaturesDefaultAndAllEnabled() {
        var volumeTypeSelected: Int? = null
        var multiSoundsToggled: Boolean? = null
        var ringBtOnlyToggled: Boolean? = null
        var muteOnCallToggled: Boolean? = null
        var thermalSafetyToggled: Boolean? = null
        var backClicked = false

        // 1. Default macan state (Clear Voice delegated to VibeOSMacanCallVoice, mute-on-call on).
        val defaultState = AudioSettingsUiState(
            defaultVolumeIsRing = false,
            multiSoundsPlay = false,
            showVoiceIsolation = false,
            voiceIsolationEnabled = false,
            ringBtOnly = false,
            muteOnCall = true,
            thermalSafetyMode = false,
        )

        val defaultBitmap = screenshotRule.captureV5Screen("AudioFeaturesDefault") {
            AudioSettingsScreen(
                state = defaultState,
                onBack = { backClicked = true },
                onSelectDefaultVolumeType = { volumeTypeSelected = it },
                onToggleMultiSoundsPlay = { multiSoundsToggled = it },
                onToggleRingBtOnly = { ringBtOnlyToggled = it },
                onToggleMuteOnCall = { muteOnCallToggled = it },
                onToggleThermalSafetyMode = { thermalSafetyToggled = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(defaultBitmap)
            assertNoRamsPaper(defaultBitmap)
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(defaultBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            assertTrue(
                "Default active Mute media during calls switch should render v5 orange (#F26B1F)",
                containsColor(defaultBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )

            screenshotRule.composeRule.onNodeWithText("Audio features").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Volume button function").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Media volume").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Ringtone volume").assertIsDisplayed().performClick()
            assertEquals(1, volumeTypeSelected)

            screenshotRule.composeRule.onNodeWithText("Multi-app audio playback").assertIsDisplayed().performClick()
            assertEquals(true, multiSoundsToggled)

            screenshotRule.composeRule.onNodeWithText("Clear Voice").assertDoesNotExist()

            screenshotRule.composeRule.onNodeWithText("Ringtone on Bluetooth only").assertIsDisplayed().performClick()
            assertEquals(true, ringBtOnlyToggled)

            screenshotRule.composeRule.onNodeWithText("Mute media during calls").assertIsDisplayed().performClick()
            assertEquals(false, muteOnCallToggled)

            screenshotRule.composeRule
                .onNodeWithText("Extended thermal volume protection")
                .assertIsDisplayed()
                .performClick()
            assertEquals(true, thermalSafetyToggled)

            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should invoke onBack", backClicked)
        } finally {
            defaultBitmap.recycle()
        }

        // 2. Standalone state with Clear Voice visible and all controls active.
        var voiceIsolationToggled: Boolean? = null
        var mediaSelected: Int? = null
        val allEnabledState = AudioSettingsUiState(
            defaultVolumeIsRing = true,
            multiSoundsPlay = true,
            showVoiceIsolation = true,
            voiceIsolationEnabled = true,
            ringBtOnly = true,
            muteOnCall = true,
            thermalSafetyMode = true,
        )

        val activeBitmap = screenshotRule.captureV5Screen("AudioFeaturesAllEnabled") {
            AudioSettingsScreen(
                state = allEnabledState,
                onSelectDefaultVolumeType = { mediaSelected = it },
                onToggleVoiceIsolation = { voiceIsolationToggled = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(activeBitmap)
            assertNoRamsPaper(activeBitmap)
            assertTrue(
                "Active screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(activeBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            assertTrue(
                "Active switches should render VibeOS v5 orange (#F26B1F)",
                containsColor(activeBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Clear Voice").assertIsDisplayed().performClick()
            assertEquals(false, voiceIsolationToggled)
            screenshotRule.composeRule.onNodeWithText("Media volume").assertIsDisplayed().performClick()
            assertEquals(0, mediaSelected)
        } finally {
            activeBitmap.recycle()
        }
    }

    @Test
    fun verifySettingsKeyContracts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cr = context.contentResolver

        // Defaults match stock OxygenOS / AudioSettingsActivity contract.
        val initial = AudioSettingsActivity.readUiState(cr, showVoiceIsolation = true)
        assertFalse(initial.defaultVolumeIsRing)
        assertFalse(initial.multiSoundsPlay)
        assertTrue(initial.showVoiceIsolation)
        assertFalse(initial.voiceIsolationEnabled)
        assertFalse(initial.ringBtOnly)
        assertTrue(initial.muteOnCall)
        assertFalse(initial.thermalSafetyMode)

        // Writes persist to the exact stock Settings keys and namespaces.
        AudioSettingsActivity.writeDefaultVolumeType(cr, 1)
        AudioSettingsActivity.writeMultiSoundsPlay(cr, true)
        AudioSettingsActivity.writeVoiceIsolation(cr, true)
        AudioSettingsActivity.writeRingBtOnly(cr, true)
        AudioSettingsActivity.writeMuteOnCall(cr, false)
        AudioSettingsActivity.writeThermalSafetyMode(cr, true)

        assertEquals(
            1,
            Settings.Secure.getIntForUser(
                cr,
                Keys.SECURE_DEFAULT_VOLUME_TYPE,
                0,
                UserHandle.USER_CURRENT,
            ),
        )
        assertEquals(
            1,
            Settings.System.getIntForUser(
                cr,
                Keys.SYS_MULTI_SOUNDS_PLAY,
                0,
                UserHandle.USER_CURRENT,
            ),
        )
        assertEquals(
            1,
            Settings.System.getIntForUser(
                cr,
                Keys.SYS_VOICE_CALL_NC_ENABLED,
                0,
                UserHandle.USER_CURRENT,
            ),
        )
        assertEquals(
            1,
            Settings.Global.getInt(cr, Keys.GLOBAL_RING_NOT_DUPLICATE_OUTPUT, 0),
        )
        assertEquals(
            0,
            Settings.System.getIntForUser(
                cr,
                Keys.SYS_MUTE_ON_CALL,
                1,
                UserHandle.USER_CURRENT,
            ),
        )
        assertEquals(
            1,
            Settings.Secure.getIntForUser(
                cr,
                Keys.SECURE_THERMAL_SAFETY_MODE,
                0,
                UserHandle.USER_CURRENT,
            ),
        )

        val updated = AudioSettingsActivity.readUiState(cr, showVoiceIsolation = false)
        assertTrue(updated.defaultVolumeIsRing)
        assertTrue(updated.multiSoundsPlay)
        assertFalse(updated.showVoiceIsolation)
        assertTrue(updated.voiceIsolationEnabled)
        assertTrue(updated.ringBtOnly)
        assertFalse(updated.muteOnCall)
        assertTrue(updated.thermalSafetyMode)
    }

    private fun assertDimensionsAndV5BlackSurface(bitmap: Bitmap) {
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
        val sample = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.92f).toInt())
        assertEquals(0xFF000000.toInt(), sample)
    }

    private fun assertNoRamsPaper(bitmap: Bitmap) {
        assertFalse(
            "Surface must not contain legacy RamsOS Paper (#F2F2F0)",
            containsColor(bitmap, 0xFFF2F2F0.toInt(), tolerance = 4),
        )
    }

    private fun containsColor(
        bitmap: Bitmap,
        argb: Int,
        tolerance: Int,
    ): Boolean {
        val tr = (argb shr 16) and 0xFF
        val tg = (argb shr 8) and 0xFF
        val tb = argb and 0xFF
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if (kotlin.math.abs(r - tr) <= tolerance &&
                    kotlin.math.abs(g - tg) <= tolerance &&
                    kotlin.math.abs(b - tb) <= tolerance
                ) {
                    return true
                }
            }
        }
        return false
    }
}
