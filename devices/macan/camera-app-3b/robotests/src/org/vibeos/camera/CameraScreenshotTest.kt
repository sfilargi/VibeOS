/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.camera.core.CameraLens
import org.vibeos.camera.core.CameraStorageEstimator
import org.vibeos.camera.ui.CameraCaptureMode
import org.vibeos.camera.ui.CameraContent
import org.vibeos.camera.ui.CameraLensOption
import org.vibeos.camera.ui.CameraLightState
import org.vibeos.camera.ui.CameraUiState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (RNG) VibeOS v5 screenshot tests capturing all 9 Camera states
 * at OnePlus 15R (`macan`) resolution (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi` / DPR 3).
 *
 * There are no HTML mockups for Camera; every state is captured through `captureV5Screen`
 * under `VibeTheme` and verified for exact `macan` geometry, pure OLED black (`#000000`)
 * background, cream/orange v5 foreground pixels, and expected accent-dot/orange presence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CameraScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private enum class TestScene { Room, Face }

    private data class CameraScreenSpec(
        val name: String,
        val state: CameraUiState,
        val scene: TestScene = TestScene.Room,
        val expectAccentPixels: Boolean = false,
    )

    private val testLenses = listOf(
        CameraLensOption(CameraLens.MAIN),
        CameraLensOption(CameraLens.WIDE),
        CameraLensOption(CameraLens.FRONT),
    )

    private val captureEpochSeconds =
        ZonedDateTime.of(2026, 12, 17, 20, 10, 0, 0, ZoneId.of("UTC")).toInstant().epochSecond

    private fun photoBytesFor(count: Long): Long =
        CameraStorageEstimator.SAFETY_RESERVE_BYTES +
            count * CameraStorageEstimator.ESTIMATED_PHOTO_BYTES

    private fun videoBytesForMinutes(minutes: Long): Long =
        CameraStorageEstimator.SAFETY_RESERVE_BYTES +
            minutes * CameraStorageEstimator.ESTIMATED_VIDEO_BYTES_PER_MINUTE

    private fun allScreens(): List<CameraScreenSpec> {
        val photoEst = CameraStorageEstimator.estimatePhoto(photoBytesFor(4200L))
        val videoEst = CameraStorageEstimator.estimateVideo(videoBytesForMinutes(110L))
        val recEst = CameraStorageEstimator.estimateVideo(videoBytesForMinutes(109L))
        val fullEst = CameraStorageEstimator.estimatePhoto(0L)

        return listOf(
            CameraScreenSpec(
                name = "CameraPhoto",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    storageCounter = photoEst.counterText,
                    isStorageFull = photoEst.isFull,
                ),
            ),
            CameraScreenSpec(
                name = "CameraFlash",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.On,
                    storageCounter = photoEst.counterText,
                    isStorageFull = photoEst.isFull,
                ),
                expectAccentPixels = true,
            ),
            CameraScreenSpec(
                name = "CameraFront",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 2,
                    light = CameraLightState.None,
                    storageCounter = photoEst.counterText,
                    isStorageFull = photoEst.isFull,
                ),
                scene = TestScene.Face,
            ),
            CameraScreenSpec(
                name = "CameraVideo",
                state = CameraUiState(
                    mode = CameraCaptureMode.Video,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    storageCounter = videoEst.counterText,
                    isStorageFull = videoEst.isFull,
                ),
            ),
            CameraScreenSpec(
                name = "CameraRecording",
                state = CameraUiState(
                    mode = CameraCaptureMode.Video,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.On,
                    isRecording = true,
                    recordingElapsedSeconds = 42L,
                    storageCounter = recEst.counterText,
                    isStorageFull = recEst.isFull,
                ),
                expectAccentPixels = true,
            ),
            CameraScreenSpec(
                name = "CameraLocked",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    isLocked = true,
                    storageCounter = photoEst.counterText,
                    isStorageFull = photoEst.isFull,
                ),
            ),
            CameraScreenSpec(
                name = "CameraFull",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    storageCounter = fullEst.counterText,
                    isStorageFull = fullEst.isFull,
                ),
                expectAccentPixels = true,
            ),
            CameraScreenSpec(
                name = "CameraPermission",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    permissionMissing = true,
                ),
            ),
            CameraScreenSpec(
                name = "CameraError",
                state = CameraUiState(
                    mode = CameraCaptureMode.Photo,
                    lenses = testLenses,
                    selectedLensIndex = 0,
                    light = CameraLightState.Off,
                    storageCounter = photoEst.counterText,
                    statusError = "Camera service restarted",
                ),
            ),
        )
    }

    @Test
    fun captureAllV5CameraScreensAtMacanResolution() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            allScreens().filter { it.name in filter }
        } else {
            allScreens()
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0

        for (spec in selected) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(
                name = spec.name,
                outputDir = outDir,
                epochSeconds = captureEpochSeconds,
                timezoneId = "UTC",
            ) {
                VibeTheme {
                    CameraContent(
                        state = spec.state,
                        viewfinderContent = { TestViewfinderScene(spec.scene) },
                    )
                }
            }
            try {
                assertV5Frame(spec, bmp)
            } finally {
                bmp.recycle()
            }
            captured++
        }
        assertEquals(selected.size, captured)
    }

    private fun assertV5Frame(spec: CameraScreenSpec, bmp: Bitmap) {
        assertEquals("${spec.name} width", RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
        assertEquals("${spec.name} height", RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
        assertEquals(
            "${spec.name} top-left background must be pure OLED black (#000000), not RamsOS paper",
            AndroidColor.BLACK,
            bmp.getPixel(4, 4),
        )
        assertEquals(
            "${spec.name} bottom-left background must be pure OLED black (#000000)",
            AndroidColor.BLACK,
            bmp.getPixel(4, bmp.height - 4),
        )

        var nonBlack = 0
        var accentPixels = 0
        for (y in 0 until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                val px = bmp.getPixel(x, y)
                val r = AndroidColor.red(px)
                val g = AndroidColor.green(px)
                val b = AndroidColor.blue(px)
                if (r > 16 || g > 16 || b > 16) {
                    nonBlack++
                }
                // VibePalette.Orange (#F26B1F): high red, medium green, low blue.
                if (r >= 200 && g in 70..145 && b <= 65) {
                    accentPixels++
                }
            }
        }
        assertTrue(
            "${spec.name} rendered too few foreground pixels ($nonBlack); screen may be blank",
            nonBlack > 1000,
        )
        if (spec.expectAccentPixels) {
            assertTrue(
                "${spec.name} expected VibeOS v5 orange accent pixels, found $accentPixels",
                accentPixels > 5,
            )
        }
    }

    @Composable
    private fun TestViewfinderScene(scene: TestScene) {
        Canvas(Modifier.fillMaxSize()) {
            when (scene) {
                TestScene.Room -> drawRoom()
                TestScene.Face -> drawFace()
            }
        }
    }

    private fun tone(t: Float): Color = lerp(VibePalette.Black, VibePalette.Cream, t)

    private fun DrawScope.drawRoom() {
        val w = size.width
        val h = size.height
        drawRect(tone(0.14f))
        drawRect(tone(0.32f), Offset(w * 0.08f, h * 0.10f), Size(w * 0.40f, h * 0.42f))
        drawRect(tone(0.14f), Offset(w * 0.275f, h * 0.10f), Size(w * 0.025f, h * 0.42f))
        drawRect(tone(0.14f), Offset(w * 0.08f, h * 0.30f), Size(w * 0.40f, h * 0.018f))
        drawRect(tone(0.22f), Offset(w * 0.06f, h * 0.52f), Size(w * 0.44f, h * 0.02f))
        drawRect(tone(0.24f), Offset(w * 0.62f, h * 0.18f), Size(w * 0.22f, h * 0.20f))
        drawRect(tone(0.18f), Offset(w * 0.64f, h * 0.20f), Size(w * 0.18f, h * 0.16f))
        drawRect(tone(0.20f), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
        drawRect(tone(0.28f), Offset(0f, h * 0.70f), Size(w, h * 0.018f))
        val rx = w * 0.50f
        val ry = h * 0.555f
        val rw = w * 0.40f
        val rh = h * 0.145f
        drawRoundRect(tone(0.34f), Offset(rx, ry), Size(rw, rh), CornerRadius(w * 0.012f))
        for (i in 0..6) {
            val y = ry + rh * (0.18f + i * 0.11f)
            drawRect(tone(0.18f), Offset(rx + rw * 0.07f, y), Size(rw * 0.46f, h * 0.006f))
        }
        drawCircle(tone(0.22f), rw * 0.10f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
        drawCircle(tone(0.36f), rw * 0.035f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
        drawRect(tone(0.30f), Offset(w * 0.18f, h * 0.62f), Size(w * 0.11f, h * 0.08f))
        drawOval(tone(0.24f), Offset(w * 0.18f, h * 0.61f), Size(w * 0.11f, h * 0.022f))
    }

    private fun DrawScope.drawFace() {
        val w = size.width
        val h = size.height
        drawRect(tone(0.12f))
        drawRect(tone(0.18f), Offset(w * 0.74f, 0f), Size(w * 0.26f, h))
        drawRect(tone(0.24f), Offset(w * 0.74f, 0f), Size(w * 0.02f, h))
        val body = tone(0.28f)
        drawRoundRect(body, Offset(w * 0.12f, h * 0.72f), Size(w * 0.76f, h * 0.40f), CornerRadius(w * 0.20f))
        drawRect(body, Offset(w * 0.44f, h * 0.56f), Size(w * 0.12f, h * 0.18f))
        drawOval(tone(0.36f), Offset(w * 0.31f, h * 0.20f), Size(w * 0.38f, h * 0.34f))
        drawOval(body, Offset(w * 0.34f, h * 0.26f), Size(w * 0.32f, h * 0.33f))
    }
}
