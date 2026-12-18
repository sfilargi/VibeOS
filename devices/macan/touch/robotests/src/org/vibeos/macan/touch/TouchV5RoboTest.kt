/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.touch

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
class TouchV5RoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun captureAndVerifyScreenOffGesturesStates() {
        var oToggled: Boolean? = null
        var vToggled: Boolean? = null
        var musicToggled: Boolean? = null
        var openedSlot: Int? = null
        var backClicked = false

        val defaultState = ScreenOffGesturesUiState(
            oEnabled = false,
            vEnabled = false,
            musicEnabled = false,
            customSlots = listOf(
                CustomGestureSlotState(
                    gestureType = TYPE_UP_V,
                    symbol = "\u2227",
                    title = "Draw \u2227",
                    summary = "Off \u00b7 Launch Calculator",
                    enabled = false,
                    bound = true,
                    boundDescription = "Launch Calculator",
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_M,
                    symbol = "M",
                    title = "Draw M",
                    summary = "No action added",
                    enabled = false,
                    bound = false,
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_W,
                    symbol = "W",
                    title = "Draw W",
                    summary = "No action added",
                    enabled = false,
                    bound = false,
                ),
            ),
        )

        val defaultBitmap = screenshotRule.captureV5Screen("ScreenOffGesturesDefault") {
            ScreenOffGesturesScreen(
                state = defaultState,
                onBack = { backClicked = true },
                onToggleO = { oToggled = it },
                onToggleV = { vToggled = it },
                onToggleMusic = { musicToggled = it },
                onOpenCustomSlot = { openedSlot = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(defaultBitmap)
            assertNoRamsPaper(defaultBitmap)
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(defaultBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Screen-off gestures").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Draw an O to open camera").assertIsDisplayed()
            screenshotRule.composeRule
                .onNodeWithText("Draw a V to turn flashlight on or off")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Music control").assertIsDisplayed()
            screenshotRule.composeRule
                .onNodeWithText(
                    "Use two fingers to draw \"||\" on the screen to stop or resume music playback " +
                        "and \"<\" or \">\" to play previous or next song even when the screen is off.",
                )
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("More").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Draw \u2227").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Off \u00b7 Launch Calculator").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Draw M").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Draw W").assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithText("Draw an O to open camera").performClick()
            assertEquals(true, oToggled)
            screenshotRule.composeRule
                .onNodeWithText("Draw a V to turn flashlight on or off")
                .performClick()
            assertEquals(true, vToggled)
            screenshotRule.composeRule.onNodeWithText("Music control").performClick()
            assertEquals(true, musicToggled)
            screenshotRule.composeRule.onNodeWithText("Draw M").performClick()
            assertEquals(TYPE_M, openedSlot)
            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should invoke onBack", backClicked)
        } finally {
            defaultBitmap.recycle()
        }

        // 2. Active state: switches enabled and custom gestures bound (orange AccentDots visible).
        val activeState = ScreenOffGesturesUiState(
            oEnabled = true,
            vEnabled = true,
            musicEnabled = true,
            customSlots = listOf(
                CustomGestureSlotState(
                    gestureType = TYPE_UP_V,
                    symbol = "\u2227",
                    title = "Draw \u2227",
                    summary = "Launch Calculator",
                    enabled = true,
                    bound = true,
                    boundDescription = "Launch Calculator",
                    unlockUsedByOther = true,
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_M,
                    symbol = "M",
                    title = "Draw M",
                    summary = "Unlock",
                    enabled = true,
                    bound = true,
                    boundDescription = "Unlock",
                    boundIsUnlock = true,
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_W,
                    symbol = "W",
                    title = "Draw W",
                    summary = "Off \u00b7 Making a call to Mom",
                    enabled = false,
                    bound = true,
                    boundDescription = "Making a call to Mom",
                    unlockUsedByOther = true,
                ),
            ),
        )

        val activeBitmap = screenshotRule.captureV5Screen("ScreenOffGesturesActive") {
            ScreenOffGesturesScreen(state = activeState)
        }
        try {
            assertDimensionsAndV5BlackSurface(activeBitmap)
            assertNoRamsPaper(activeBitmap)
            assertTrue(
                "Active switches and slots should render VibeOS v5 orange (#F26B1F)",
                containsColor(activeBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Launch Calculator").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Unlock").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Off \u00b7 Making a call to Mom").assertIsDisplayed()
        } finally {
            activeBitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyCustomActionSheetAndAppPicker() {
        var turnedOnSlot: Int? = null
        var unlockUsedTapped = false
        var callSlot: Int? = null
        var appPickerSlot: Int? = null
        var dismissed = false

        val sheetState = ScreenOffGesturesUiState(
            oEnabled = true,
            vEnabled = false,
            musicEnabled = true,
            activeSheetGestureType = TYPE_UP_V,
            customSlots = listOf(
                CustomGestureSlotState(
                    gestureType = TYPE_UP_V,
                    symbol = "\u2227",
                    title = "Draw \u2227",
                    summary = "Off \u00b7 Launch Calculator",
                    enabled = false,
                    bound = true,
                    boundDescription = "Launch Calculator",
                    unlockUsedByOther = true,
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_M,
                    symbol = "M",
                    title = "Draw M",
                    summary = "Unlock",
                    enabled = true,
                    bound = true,
                    boundDescription = "Unlock",
                    boundIsUnlock = true,
                ),
                CustomGestureSlotState(
                    gestureType = TYPE_W,
                    symbol = "W",
                    title = "Draw W",
                    summary = "No action added",
                    enabled = false,
                    bound = false,
                    unlockUsedByOther = true,
                ),
            ),
        )

        val sheetBitmap = screenshotRule.captureV5Screen("ScreenOffGesturesActionSheet") {
            ScreenOffGesturesScreen(
                state = sheetState,
                onDismissSheet = { dismissed = true },
                onTurnOnCustom = { turnedOnSlot = it },
                onUnlockAlreadyUsed = { unlockUsedTapped = true },
                onPickContact = { callSlot = it },
                onOpenAppPicker = { appPickerSlot = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(sheetBitmap)
            assertNoRamsPaper(sheetBitmap)
            assertTrue(
                "Action sheet should render VibeOS v5 orange (#F26B1F) indicator",
                containsColor(sheetBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule
                .onNodeWithText("Turn on (Launch Calculator)")
                .assertIsDisplayed()
                .performClick()
            assertEquals(TYPE_UP_V, turnedOnSlot)

            screenshotRule.composeRule
                .onNodeWithText("Unlock device (in use)")
                .assertIsDisplayed()
                .performClick()
            assertTrue(unlockUsedTapped)

            screenshotRule.composeRule.onNodeWithText("Call").assertIsDisplayed().performClick()
            assertEquals(TYPE_UP_V, callSlot)

            screenshotRule.composeRule
                .onNodeWithText("Open an app")
                .assertIsDisplayed()
                .performClick()
            assertEquals(TYPE_UP_V, appPickerSlot)

            screenshotRule.composeRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
            assertTrue(dismissed)
        } finally {
            sheetBitmap.recycle()
        }

        // App picker sub-screen.
        val sampleApps = listOf(
            TouchAppEntry("Calculator", "org.vibeos.calculator", ".MainActivity"),
            TouchAppEntry("Calendar", "org.vibeos.calendar", ".MainActivity"),
            TouchAppEntry("Camera", "org.vibeos.camera", ".CameraActivity"),
            TouchAppEntry("Clock", "org.vibeos.clock", ".MainActivity"),
            TouchAppEntry("Files", "org.vibeos.files", ".MainActivity"),
            TouchAppEntry("Messages", "org.vibeos.messages", ".MainActivity"),
            TouchAppEntry("Notes", "org.vibeos.notes", ".MainActivity"),
            TouchAppEntry("Phone", "org.vibeos.phone", ".MainActivity"),
        )
        var pickedApp: TouchAppEntry? = null
        var pickerBack = false

        val pickerBitmap = screenshotRule.captureV5Screen("ScreenOffGesturesAppPicker") {
            TouchAppPickerScreen(
                apps = sampleApps,
                onBack = { pickerBack = true },
                onSelectApp = { pickedApp = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(pickerBitmap)
            assertNoRamsPaper(pickerBitmap)
            assertTrue(
                "App picker should render VibeOS v5 cream (#F4ECDB)",
                containsColor(pickerBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Open an app").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Camera").assertIsDisplayed().performClick()
            assertEquals("org.vibeos.camera", pickedApp?.packageName)
            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue(pickerBack)
        } finally {
            pickerBitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyTouchModesScreen() {
        var membraneToggled: Boolean? = null
        var bagToggled: Boolean? = null
        var rainToggled: Boolean? = null
        var underwaterToggled: Boolean? = null
        var pickedEdgeLevel: Int? = null
        var backClicked = false

        val modesState = TouchModesUiState(
            smartTouchSupported = true,
            membraneEnabled = true,
            bagEnabled = true,
            rainstormSupported = true,
            rainstormEnabled = false,
            underwaterMasterSupported = true,
            underwaterMasterEnabled = false,
            edgeMultiGearSupported = true,
            edgeMistouchLevel = 3,
        )

        val bitmap = screenshotRule.captureV5Screen("TouchModesAssist") {
            TouchModesScreen(
                state = modesState,
                onBack = { backClicked = true },
                onToggleMembrane = { membraneToggled = it },
                onToggleBag = { bagToggled = it },
                onToggleRainstorm = { rainToggled = it },
                onToggleUnderwaterMaster = { underwaterToggled = it },
                onSelectEdgeMistouchLevel = { pickedEdgeLevel = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(bitmap)
            assertNoRamsPaper(bitmap)
            assertTrue(
                "Active touch modes should render VibeOS v5 orange (#F26B1F)",
                containsColor(bitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(bitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Touch assist").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Screen protector mode").assertIsDisplayed().performClick()
            assertEquals(false, membraneToggled)

            screenshotRule.composeRule.onNodeWithText("Waterproof pouch mode").assertIsDisplayed().performClick()
            assertEquals(false, bagToggled)
            screenshotRule.composeRule
                .onNodeWithText("This function will turn off automatically after it has been on for 12 hours.")
                .assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithText("Rain touch mode").assertIsDisplayed().performClick()
            assertEquals(true, rainToggled)

            screenshotRule.composeRule
                .onNodeWithText("Quick access to camera underwater")
                .assertIsDisplayed()
                .performClick()
            assertEquals(true, underwaterToggled)

            screenshotRule.composeRule.onNodeWithText("Edge mistouch prevention").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Off").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Weak").assertIsDisplayed().performClick()
            assertEquals(1, pickedEdgeLevel)
            screenshotRule.composeRule.onNodeWithText("Default").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Strong").assertIsDisplayed()

            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue(backClicked)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun verifyTouchSettingsKeyContractsAndHelpers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cr = context.contentResolver

        // Master screen-off gesture keys are initialized to 1 (stock OnePlus EXP behavior).
        ScreenOffGesturesActivity.ensureMasterGestureKeysEnabled(cr)
        assertEquals(
            1,
            Settings.Secure.getIntForUser(
                cr,
                TouchKeys.SECURE_GESTURE_OPEN_TYPE,
                0,
                UserHandle.USER_CURRENT,
            ),
        )
        assertEquals(
            1,
            Settings.Secure.getIntForUser(
                cr,
                TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX,
                0,
                UserHandle.USER_CURRENT,
            ),
        )

        // Custom gesture summary formatting preserves exact stock strings.
        assertEquals(
            "No action added",
            ScreenOffGesturesActivity.formatCustomSummary(context, false, false, ""),
        )
        assertEquals(
            "Off \u00b7 Launch Calculator",
            ScreenOffGesturesActivity.formatCustomSummary(context, false, true, "Launch Calculator"),
        )
        assertEquals(
            "Launch Calculator",
            ScreenOffGesturesActivity.formatCustomSummary(context, true, true, "Launch Calculator"),
        )

        // Custom gesture settings key mapping matches TouchKeys contract.
        assertEquals(
            TouchKeys.SECURE_UP_V_GESTURE,
            ScreenOffGesturesActivity.switchKeyFor(TYPE_UP_V),
        )
        assertEquals(
            TouchKeys.SECURE_M_GESTURE,
            ScreenOffGesturesActivity.switchKeyFor(TYPE_M),
        )
        assertEquals(
            TouchKeys.SECURE_W_GESTURE,
            ScreenOffGesturesActivity.switchKeyFor(TYPE_W),
        )
        assertEquals(
            TouchKeys.SECURE_UP_V_ACTION,
            ScreenOffGesturesActivity.actionKeyFor(TYPE_UP_V),
        )
        assertEquals(
            TouchKeys.SECURE_M_ACTION,
            ScreenOffGesturesActivity.actionKeyFor(TYPE_M),
        )
        assertEquals(
            TouchKeys.SECURE_W_ACTION,
            ScreenOffGesturesActivity.actionKeyFor(TYPE_W),
        )

        // Edge mistouch clamping preserves 0..3 and defaults out-of-range to 2.
        assertEquals(0, TouchModesActivity.clampEdgeMistouchLevel(0))
        assertEquals(1, TouchModesActivity.clampEdgeMistouchLevel(1))
        assertEquals(2, TouchModesActivity.clampEdgeMistouchLevel(2))
        assertEquals(3, TouchModesActivity.clampEdgeMistouchLevel(3))
        assertEquals(2, TouchModesActivity.clampEdgeMistouchLevel(-1))
        assertEquals(2, TouchModesActivity.clampEdgeMistouchLevel(4))

        // Verify macan stock feature disable flags remain false.
        assertFalse(TouchModes.ENABLE_SMART_TOUCH)
        assertFalse(TouchModes.ENABLE_RAINSTORM)
        assertFalse(TouchModes.ENABLE_UNDERWATER_MASTER)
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
        minX: Int = 0,
        maxX: Int = bitmap.width,
        minY: Int = 0,
        maxY: Int = bitmap.height,
    ): Boolean {
        val tr = (argb shr 16) and 0xFF
        val tg = (argb shr 8) and 0xFF
        val tb = argb and 0xFF
        val startX = minX.coerceIn(0, bitmap.width)
        val endX = maxX.coerceIn(startX, bitmap.width)
        val startY = minY.coerceIn(0, bitmap.height)
        val endY = maxY.coerceIn(startY, bitmap.height)
        for (y in startY until endY step 2) {
            for (x in startX until endX step 2) {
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

    companion object {
        private const val TYPE_UP_V = 3
        private const val TYPE_M = 12
        private const val TYPE_W = 13
    }
}
