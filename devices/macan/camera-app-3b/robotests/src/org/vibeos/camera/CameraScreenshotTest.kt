/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.camera.ui.CameraCapabilities
import org.vibeos.camera.ui.CameraContent
import org.vibeos.camera.ui.CameraFlashMode
import org.vibeos.camera.ui.CameraSettingsState
import org.vibeos.camera.ui.CameraUiMode
import org.vibeos.camera.ui.CameraUiState
import org.vibeos.camera.ui.CameraVolumeKeyAction
import org.vibeos.camera.ui.MockupFinderScene
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (RNG) VibeOS v5.1 screenshot tests capturing all 3 Camera mockups
 * (`CameraPhoto`, `CameraVideo`, `CameraSettings`) at OnePlus 15R (`macan`) resolution
 * (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi` / DPR 3) for `pixelmatch/score.sh`.
 *
 * Uses test-only full capability states (`CameraCapabilities.MockupFull`, all 5 mode pills, and
 * `MockupFinderScene`) to score against the v5.1 HTML mockups; on-device production omits
 * unsupported controls via `CameraCapabilities.Production` and `supportedModes = [Photo, Video]`
 * (verified in [CameraUiFlowTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CameraScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private data class CameraScreenSpec(
        val name: String,
        val state: CameraUiState,
        val expectAccentPixels: Boolean = true,
    )

    private val captureEpochSeconds =
        ZonedDateTime.of(2026, 12, 18, 20, 10, 0, 0, ZoneId.of("UTC")).toInstant().epochSecond

    private fun mockupScreens(): List<CameraScreenSpec> = listOf(
        CameraScreenSpec(
            name = "CameraPhoto",
            state = CameraUiState(
                mode = CameraUiMode.Photo,
                supportedModes = CameraUiMode.entries,
                frontFacing = false,
                canFlipCamera = true,
                hasFlash = true,
                flashMode = CameraFlashMode.Auto,
                timerSeconds = 0,
                zoomRatio = 1f,
                minZoom = 1f,
                maxZoom = 5f,
                isRecording = false,
                sessionShotCount = 0,
                showThumbnail = true,
                showSettingsScreen = false,
                showSettingsButton = true,
                settings = CameraSettingsState(
                    gridLines = true,
                    framingHints = true,
                    aspectRatio = "4:3",
                ),
                capabilities = CameraCapabilities.MockupFull,
                initialFocusXdp = 158,
                initialFocusYdp = 222,
            ),
        ),
        CameraScreenSpec(
            name = "CameraVideo",
            state = CameraUiState(
                mode = CameraUiMode.Video,
                supportedModes = CameraUiMode.entries,
                frontFacing = false,
                canFlipCamera = true,
                hasFlash = true,
                zoomRatio = 1f,
                minZoom = 1f,
                maxZoom = 5f,
                isRecording = true,
                isRecordingPaused = false,
                recordingElapsedSeconds = 12L,
                recordingStillsCount = 0,
                recordingFormatLabel = "4K · 30 fps",
                recordingStatusLabel = "Stabilization on · Speech enhancement on",
                settings = CameraSettingsState(
                    gridLines = true,
                    framingHints = true,
                ),
                capabilities = CameraCapabilities.MockupFull,
                initialFocusXdp = 158,
                initialFocusYdp = 222,
            ),
        ),
        CameraScreenSpec(
            name = "CameraSettings",
            state = CameraUiState(
                showSettingsScreen = true,
                showThumbnail = true,
                settings = CameraSettingsState(
                    gridLines = true,
                    framingHints = true,
                    mirrorFront = true,
                    aspectRatio = "4:3",
                    photoResolution = "50 MP",
                    photoFormat = "JPEG",
                    ultraHdr = true,
                    video4k = true,
                    videoFps = 30,
                    stabilization = true,
                    speechEnhancement = true,
                    saveLocation = false,
                    cameraSounds = true,
                    volumeKeys = CameraVolumeKeyAction.Shutter,
                    quickOpenCamera = true,
                ),
                capabilities = CameraCapabilities.MockupFull,
            ),
        ),
    )

    @Test
    fun captureAllV51CameraScreensAtMacanResolution() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val selected = if (filter != null) {
            mockupScreens().filter { it.name in filter }
        } else {
            mockupScreens()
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
                        viewfinderContent = {
                            MockupFinderScene(
                                front = spec.state.frontFacing,
                                zoom = spec.state.zoomRatio,
                            )
                        },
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
            "${spec.name} top-left background must be pure OLED black (#000000)",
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
}
