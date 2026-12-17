/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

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
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Rams
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CameraScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private enum class TestScene { Room, Face }

    private val testLenses = listOf(
        CameraLensOption(CameraLens.MAIN),
        CameraLensOption(CameraLens.WIDE),
        CameraLensOption(CameraLens.FRONT),
    )

    private fun photoBytesFor(count: Long): Long =
        CameraStorageEstimator.SAFETY_RESERVE_BYTES +
            count * CameraStorageEstimator.ESTIMATED_PHOTO_BYTES

    private fun videoBytesForMinutes(minutes: Long): Long =
        CameraStorageEstimator.SAFETY_RESERVE_BYTES +
            minutes * CameraStorageEstimator.ESTIMATED_VIDEO_BYTES_PER_MINUTE

    private fun assertCameraState(
        key: String,
        statusTime: String,
        state: CameraUiState,
        scene: TestScene = TestScene.Room,
    ) {
        screenshotRule.assertMatchesReferenceComposable(
            name = key,
            expectedContent = StorybookScreens.getValue(key),
            actualContent = {
                MockScreen(status = statusTime) {
                    CameraContent(
                        state = if (state.lenses.isEmpty()) state.copy(lenses = testLenses) else state,
                        viewfinderContent = { TestViewfinderScene(scene) },
                    )
                }
            },
        )
    }

    @Test
    fun cameraPhotoMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimatePhoto(photoBytesFor(4200L))
        assertCameraState(
            key = "camera-photo",
            statusTime = "20:10",
            state = CameraUiState(
                mode = CameraCaptureMode.Photo,
                selectedLensIndex = 0,
                light = CameraLightState.Off,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
    }

    @Test
    fun cameraFlashMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimatePhoto(photoBytesFor(4200L))
        assertCameraState(
            key = "camera-flash",
            statusTime = "20:10",
            state = CameraUiState(
                mode = CameraCaptureMode.Photo,
                selectedLensIndex = 0,
                light = CameraLightState.On,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
    }

    @Test
    fun cameraFrontMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimatePhoto(photoBytesFor(4200L))
        assertCameraState(
            key = "camera-front",
            statusTime = "20:10",
            state = CameraUiState(
                mode = CameraCaptureMode.Photo,
                selectedLensIndex = 2,
                light = CameraLightState.None,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
            scene = TestScene.Face,
        )
    }

    @Test
    fun cameraVideoMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimateVideo(videoBytesForMinutes(110L))
        assertCameraState(
            key = "camera-video",
            statusTime = "20:12",
            state = CameraUiState(
                mode = CameraCaptureMode.Video,
                selectedLensIndex = 0,
                light = CameraLightState.Off,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
    }

    @Test
    fun cameraRecordingMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimateVideo(videoBytesForMinutes(109L))
        assertCameraState(
            key = "camera-recording",
            statusTime = "20:13",
            state = CameraUiState(
                mode = CameraCaptureMode.Video,
                selectedLensIndex = 0,
                light = CameraLightState.On,
                isRecording = true,
                recordingElapsedSeconds = 42L,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
    }

    @Test
    fun cameraLockedMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimatePhoto(photoBytesFor(4200L))
        assertCameraState(
            key = "camera-locked",
            statusTime = "20:39",
            state = CameraUiState(
                mode = CameraCaptureMode.Photo,
                selectedLensIndex = 0,
                light = CameraLightState.Off,
                isLocked = true,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
    }

    @Test
    fun cameraFullMatchesStorybookGolden() {
        val est = CameraStorageEstimator.estimatePhoto(0L)
        assertCameraState(
            key = "camera-full",
            statusTime = "20:10",
            state = CameraUiState(
                mode = CameraCaptureMode.Photo,
                selectedLensIndex = 0,
                light = CameraLightState.Off,
                storageCounter = est.counterText,
                isStorageFull = est.isFull,
            ),
        )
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

    private fun tone(t: Float): Color = lerp(Rams.Paper, Rams.Ink, t)

    private fun DrawScope.drawRoom() {
        val w = size.width
        val h = size.height
        drawRect(tone(0.30f))
        drawRect(tone(0.10f), Offset(w * 0.08f, h * 0.10f), Size(w * 0.40f, h * 0.42f))
        drawRect(tone(0.30f), Offset(w * 0.275f, h * 0.10f), Size(w * 0.025f, h * 0.42f))
        drawRect(tone(0.30f), Offset(w * 0.08f, h * 0.30f), Size(w * 0.40f, h * 0.018f))
        drawRect(tone(0.22f), Offset(w * 0.06f, h * 0.52f), Size(w * 0.44f, h * 0.02f))
        drawRect(tone(0.40f), Offset(w * 0.62f, h * 0.18f), Size(w * 0.22f, h * 0.20f))
        drawRect(tone(0.24f), Offset(w * 0.64f, h * 0.20f), Size(w * 0.18f, h * 0.16f))
        drawRect(tone(0.48f), Offset(0f, h * 0.70f), Size(w, h * 0.30f))
        drawRect(tone(0.60f), Offset(0f, h * 0.70f), Size(w, h * 0.018f))
        val rx = w * 0.50f
        val ry = h * 0.555f
        val rw = w * 0.40f
        val rh = h * 0.145f
        drawRoundRect(tone(0.14f), Offset(rx, ry), Size(rw, rh), CornerRadius(w * 0.012f))
        for (i in 0..6) {
            val y = ry + rh * (0.18f + i * 0.11f)
            drawRect(tone(0.42f), Offset(rx + rw * 0.07f, y), Size(rw * 0.46f, h * 0.006f))
        }
        drawCircle(tone(0.55f), rw * 0.10f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
        drawCircle(tone(0.20f), rw * 0.035f, Offset(rx + rw * 0.78f, ry + rh * 0.52f))
        drawRect(tone(0.72f), Offset(w * 0.18f, h * 0.62f), Size(w * 0.11f, h * 0.08f))
        drawOval(tone(0.60f), Offset(w * 0.18f, h * 0.61f), Size(w * 0.11f, h * 0.022f))
    }

    private fun DrawScope.drawFace() {
        val w = size.width
        val h = size.height
        drawRect(tone(0.22f))
        drawRect(tone(0.32f), Offset(w * 0.74f, 0f), Size(w * 0.26f, h))
        drawRect(tone(0.40f), Offset(w * 0.74f, 0f), Size(w * 0.02f, h))
        val body = tone(0.56f)
        drawRoundRect(body, Offset(w * 0.12f, h * 0.72f), Size(w * 0.76f, h * 0.40f), CornerRadius(w * 0.20f))
        drawRect(body, Offset(w * 0.44f, h * 0.56f), Size(w * 0.12f, h * 0.18f))
        drawOval(tone(0.72f), Offset(w * 0.31f, h * 0.20f), Size(w * 0.38f, h * 0.34f))
        drawOval(body, Offset(w * 0.34f, h * 0.26f), Size(w * 0.32f, h * 0.33f))
    }
}
