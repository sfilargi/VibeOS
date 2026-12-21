/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.pluskey

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.screenshot.VibeScreenshotRule

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PlusKeyRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    @Test
    fun captureAndVerifySettingsScreenStates() {
        var pickedAction: String? = null
        var pickedMode: String? = null
        var backClicked = false

        // 1. Default state: "No action", Camera mode disabled.
        val defaultBitmap = screenshotRule.captureV5Screen("PlusKeySettingsDefault") {
            PlusKeySettingsScreen(
                state = PlusKeySettingsUiState(
                    action = PlusKeyLogic.ACTION_NOTHING,
                    cameraMode = Actions.MODE_PHOTO,
                ),
                onBack = { backClicked = true },
                onSelectAction = { pickedAction = it },
                onSelectCameraMode = { pickedMode = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(defaultBitmap)
            assertNoLegacyPaper(defaultBitmap)
            assertTrue(
                "Selected radio dot should render VibeOS v5 orange (#F26B1F)",
                containsColor(defaultBitmap, 0xFFF26B1F.toInt(), tolerance = 16),
            )
            assertTrue(
                "Screen should render VibeOS v5 cream (#F4ECDB)",
                containsColor(defaultBitmap, 0xFFF4ECDB.toInt(), tolerance = 16),
            )
            screenshotRule.composeRule.onNodeWithText("Plus Key").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Press and hold").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Sound & vibration").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Do Not Disturb").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Camera").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Flashlight").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Screenshot").assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("No action").assertIsSelected()
            screenshotRule.composeRule
                .onNodeWithText("Pressing and holding won't perform any action.")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Photo").assertIsNotEnabled()
            screenshotRule.composeRule.onNodeWithText("Selfie").assertIsNotEnabled()
            screenshotRule.composeRule.onNodeWithText("Video").assertIsNotEnabled()

            screenshotRule.composeRule.onNodeWithText("Camera").performClick()
            assertEquals(PlusKeyLogic.ACTION_CAMERA, pickedAction)
            screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
            assertTrue("Back button should trigger onBack", backClicked)
        } finally {
            defaultBitmap.recycle()
        }

        // 2. Ring mode selected: description updates, Camera mode remains disabled.
        val ringBitmap = screenshotRule.captureV5Screen("PlusKeySettingsRingMode") {
            PlusKeySettingsScreen(
                state = PlusKeySettingsUiState(
                    action = PlusKeyLogic.ACTION_RING_MODE,
                    cameraMode = Actions.MODE_PHOTO,
                ),
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(ringBitmap)
            assertNoLegacyPaper(ringBitmap)
            screenshotRule.composeRule.onNodeWithText("Sound & vibration").assertIsSelected()
            screenshotRule.composeRule
                .onNodeWithText("Press and hold to switch to Ring, Vibrate, or Silent mode.")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Photo").assertIsNotEnabled()
        } finally {
            ringBitmap.recycle()
        }

        // 3. Camera selected with Selfie mode: Camera mode chips enabled and clickable.
        val cameraBitmap = screenshotRule.captureV5Screen("PlusKeySettingsCamera") {
            PlusKeySettingsScreen(
                state = PlusKeySettingsUiState(
                    action = PlusKeyLogic.ACTION_CAMERA,
                    cameraMode = Actions.MODE_SELFIE,
                ),
                onSelectCameraMode = { pickedMode = it },
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(cameraBitmap)
            assertNoLegacyPaper(cameraBitmap)
            screenshotRule.composeRule.onNodeWithText("Camera").assertIsSelected()
            screenshotRule.composeRule
                .onNodeWithText("Press and hold to open Camera.")
                .assertIsDisplayed()
            screenshotRule.composeRule.onNodeWithText("Photo").assertIsEnabled()
            screenshotRule.composeRule.onNodeWithText("Selfie").assertIsEnabled()
            screenshotRule.composeRule.onNodeWithText("Video").assertIsEnabled()

            screenshotRule.composeRule.onNodeWithText("Video").performClick()
            assertEquals(Actions.MODE_VIDEO, pickedMode)
        } finally {
            cameraBitmap.recycle()
        }
    }

    @Test
    fun captureAndVerifyHintOverlays() {
        // 1. First tap: top status card only.
        val statusBitmap = screenshotRule.captureV5Screen("PlusKeyHintStatusCard") {
            PlusKeyHintOverlayPreview(
                capsuleText = "Ring",
                sideText = null,
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(statusBitmap)
            assertNoLegacyPaper(statusBitmap)
            assertTrue(
                "Status card should render v5 cream (#F4ECDB) outline and label",
                containsColor(statusBitmap, 0xFFF4ECDB.toInt(), tolerance = 16, maxY = 420),
            )
            screenshotRule.composeRule.onNodeWithText("Ring").assertIsDisplayed()
        } finally {
            statusBitmap.recycle()
        }

        // 2. Second tap within 5 s: top status card + left-edge orange bar & v5 instruction card.
        val leftEdgeBitmap = screenshotRule.captureV5Screen("PlusKeyHintEdgeLeft") {
            PlusKeyHintOverlayPreview(
                capsuleText = "Ring",
                sideText = "Press and hold to switch to Vibrate mode",
                right = false,
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(leftEdgeBitmap)
            assertNoLegacyPaper(leftEdgeBitmap)
            assertTrue(
                "Left edge hint should draw v5 orange (#F26B1F) signal bar at left edge",
                containsColor(
                    leftEdgeBitmap,
                    0xFFF26B1F.toInt(),
                    tolerance = 16,
                    minX = 0,
                    maxX = 24,
                    minY = 480,
                    maxY = 820,
                ),
            )
            screenshotRule.composeRule.onNodeWithText("Ring").assertIsDisplayed()
            screenshotRule.composeRule
                .onNodeWithText("Press and hold to switch to Vibrate mode")
                .assertIsDisplayed()
        } finally {
            leftEdgeBitmap.recycle()
        }

        // 3. Right-edge layout (action_button_position_direction = 1).
        val rightEdgeBitmap = screenshotRule.captureV5Screen("PlusKeyHintEdgeRight") {
            PlusKeyHintOverlayPreview(
                capsuleText = "Camera",
                sideText = "Press and hold to open Camera in Selfie mode",
                right = true,
            )
        }
        try {
            assertDimensionsAndV5BlackSurface(rightEdgeBitmap)
            assertNoLegacyPaper(rightEdgeBitmap)
            assertTrue(
                "Right edge hint should draw v5 orange (#F26B1F) signal bar at right edge",
                containsColor(
                    rightEdgeBitmap,
                    0xFFF26B1F.toInt(),
                    tolerance = 16,
                    minX = rightEdgeBitmap.width - 24,
                    maxX = rightEdgeBitmap.width,
                    minY = 480,
                    maxY = 820,
                ),
            )
            screenshotRule.composeRule.onNodeWithText("Camera").assertIsDisplayed()
            screenshotRule.composeRule
                .onNodeWithText("Press and hold to open Camera in Selfie mode")
                .assertIsDisplayed()
        } finally {
            rightEdgeBitmap.recycle()
        }
    }

    @Test
    fun cameraModeNormalizationAndHintViewFactoryLifecycle() {
        assertEquals(Actions.MODE_PHOTO, PlusKeySettingsActivity.normalizeCameraMode(null))
        assertEquals(Actions.MODE_PHOTO, PlusKeySettingsActivity.normalizeCameraMode(""))
        assertEquals(Actions.MODE_PHOTO, PlusKeySettingsActivity.normalizeCameraMode("unknown"))
        assertEquals(Actions.MODE_PHOTO, PlusKeySettingsActivity.normalizeCameraMode(Actions.MODE_PHOTO))
        assertEquals(Actions.MODE_SELFIE, PlusKeySettingsActivity.normalizeCameraMode(Actions.MODE_SELFIE))
        assertEquals(Actions.MODE_VIDEO, PlusKeySettingsActivity.normalizeCameraMode(Actions.MODE_VIDEO))

        // Verify PlusKeySettingsActivity settings keys stay identical to stock/controller contract.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = context.contentResolver
        assertTrue(
            Settings.System.putString(
                resolver,
                ActionKeyController.STATE_SETTING,
                PlusKeyLogic.ACTION_CAMERA,
            ),
        )
        assertEquals(
            PlusKeyLogic.ACTION_CAMERA,
            PlusKeyLogic.normalizeAction(
                Settings.System.getString(resolver, ActionKeyController.STATE_SETTING),
            ),
        )
        assertTrue(
            Settings.System.putString(resolver, Actions.CAMERA_MODE_SETTING, Actions.MODE_SELFIE),
        )
        assertEquals(
            Actions.MODE_SELFIE,
            PlusKeySettingsActivity.normalizeCameraMode(
                Settings.System.getString(resolver, Actions.CAMERA_MODE_SETTING),
            ),
        )

        val statusHandle = PlusKeyHintViewFactory.createStatusCard(context, "Ring")
        assertNotNull(statusHandle.view)
        statusHandle.onShow()
        statusHandle.onDestroy()

        val edgeHandle = PlusKeyHintViewFactory.createEdgeHint(
            context,
            "Hold to take screenshot",
            false,
            55f,
            300f,
        )
        assertNotNull(edgeHandle.view)
        edgeHandle.onShow()
        edgeHandle.onDestroy()
    }

    private fun assertDimensionsAndV5BlackSurface(bitmap: Bitmap) {
        assertEquals(VibeScreenshotRule.MACAN_WIDTH_PX, bitmap.width)
        assertEquals(VibeScreenshotRule.MACAN_HEIGHT_PX, bitmap.height)
        val sample = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.85f).toInt())
        assertEquals(0xFF000000.toInt(), sample)
    }

    private fun assertNoLegacyPaper(bitmap: Bitmap) {
        assertFalse(
            "Surface must not contain legacy VibeOS Paper (#F2F2F0)",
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

    @Test
    fun legacyActionKeySetting_migratesOncePreservesNewAndIsIdempotent() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver

        // Nothing present -> nothing created.
        Settings.System.putString(resolver, ActionKeyController.LEGACY_STATE_SETTING, null)
        Settings.System.putString(resolver, ActionKeyController.STATE_SETTING, null)
        assertFalse(ActionKeyController.migrateLegacyStateSetting(resolver))
        assertNull(Settings.System.getString(resolver, ActionKeyController.STATE_SETTING))

        // Legacy present, new unset -> copied to new and legacy deleted.
        Settings.System.putString(resolver, ActionKeyController.LEGACY_STATE_SETTING, "ring_mode")
        assertTrue(ActionKeyController.migrateLegacyStateSetting(resolver))
        assertEquals("ring_mode", Settings.System.getString(resolver, ActionKeyController.STATE_SETTING))
        assertNull(Settings.System.getString(resolver, ActionKeyController.LEGACY_STATE_SETTING))

        // Running twice is a pure no-op and preserves the migrated value.
        assertFalse(ActionKeyController.migrateLegacyStateSetting(resolver))
        assertEquals("ring_mode", Settings.System.getString(resolver, ActionKeyController.STATE_SETTING))

        // If new is already set, keep new and delete legacy.
        Settings.System.putString(resolver, ActionKeyController.STATE_SETTING, "camera")
        Settings.System.putString(resolver, ActionKeyController.LEGACY_STATE_SETTING, "no_disturb")
        assertFalse(ActionKeyController.migrateLegacyStateSetting(resolver))
        assertEquals("camera", Settings.System.getString(resolver, ActionKeyController.STATE_SETTING))
        assertNull(Settings.System.getString(resolver, ActionKeyController.LEGACY_STATE_SETTING))
    }
}
