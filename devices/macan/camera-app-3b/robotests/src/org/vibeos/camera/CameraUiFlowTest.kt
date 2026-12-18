/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.camera.core.CameraServiceLifecycle
import org.vibeos.camera.core.ShutterGatingController
import org.vibeos.camera.ui.CameraCapabilities
import org.vibeos.camera.ui.CameraContent
import org.vibeos.camera.ui.CameraFlashMode
import org.vibeos.camera.ui.CameraSettingsState
import org.vibeos.camera.ui.CameraUiCallbacks
import org.vibeos.camera.ui.CameraUiMode
import org.vibeos.camera.ui.CameraUiState
import org.vibeos.camera.ui.CameraVolumeKeyAction
import org.vibeos.camera.ui.CameraZoomScale

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CameraUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private open class StubCallbacks : CameraUiCallbacks {
        override fun onSelectMode(mode: CameraUiMode) {}
        override fun onFlipCamera() {}
        override fun onCycleFlash() {}
        override fun onCycleTimer() {}
        override fun onCycleAspectRatio() {}
        override fun onZoomChanged(zoomRatio: Float) {}
        override fun onOpenSettings() {}
        override fun onCloseSettings() {}
        override fun onOpenPhotos() {}
        override fun onPrimaryAction() {}
        override fun onToggleRecordingPause() {}
        override fun onTakeVideoSnapshot() {}
        override fun onRequestPermission() {}
        override fun onClose() {}
        override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        override fun onSetGridLines(enabled: Boolean) {}
        override fun onSetFramingHints(enabled: Boolean) {}
        override fun onSetMirrorFront(enabled: Boolean) {}
        override fun onSetUltraHdr(enabled: Boolean) {}
        override fun onCycleVideoResolution() {}
        override fun onCycleVideoFrameRate() {}
        override fun onSetStabilization(enabled: Boolean) {}
        override fun onSetSpeechEnhancement(enabled: Boolean) {}
        override fun onSetSaveLocation(enabled: Boolean) {}
        override fun onSetCameraSounds(enabled: Boolean) {}
        override fun onCycleVolumeKeys() {}
        override fun onSetQuickOpenCamera(enabled: Boolean) {}
    }

    @Test
    fun productionViewfinderShowsOnlySupportedModesAndControls() {
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraUiMode.Photo,
                supportedModes = listOf(CameraUiMode.Photo, CameraUiMode.Video),
                frontFacing = false,
                canFlipCamera = true,
                hasFlash = true,
                flashMode = CameraFlashMode.Auto,
                timerSeconds = 0,
                zoomRatio = 1f,
                minZoom = 0.6f,
                maxZoom = 10f,
                capabilities = CameraCapabilities.Production,
            ),
        )
        var openedPhotos = false
        var closedCount = 0
        var photoCaptureCount = 0

        val callbacks = object : StubCallbacks() {
            override fun onSelectMode(mode: CameraUiMode) {
                if (state.isRecording) return
                state = state.copy(
                    mode = mode,
                    flashMode = if (mode.isVideo) CameraFlashMode.Off else CameraFlashMode.Auto,
                )
            }

            override fun onFlipCamera() {
                val nextFront = !state.frontFacing
                state = state.copy(
                    frontFacing = nextFront,
                    hasFlash = !nextFront,
                    minZoom = 1f,
                    maxZoom = if (nextFront) 1f else 10f,
                    zoomRatio = 1f,
                )
            }

            override fun onCycleFlash() {
                if (!state.hasFlash) return
                val next = if (state.mode.isVideo) {
                    if (state.flashMode == CameraFlashMode.On) CameraFlashMode.Off else CameraFlashMode.On
                } else {
                    when (state.flashMode) {
                        CameraFlashMode.Off -> CameraFlashMode.Auto
                        CameraFlashMode.Auto -> CameraFlashMode.On
                        CameraFlashMode.On -> CameraFlashMode.Off
                    }
                }
                state = state.copy(flashMode = next)
            }

            override fun onCycleTimer() {
                val next = when (state.timerSeconds) {
                    0 -> 3
                    3 -> 10
                    else -> 0
                }
                state = state.copy(timerSeconds = next)
            }

            override fun onOpenPhotos() {
                openedPhotos = true
            }

            override fun onPrimaryAction() {
                if (state.mode.isVideo) {
                    state = state.copy(
                        isRecording = !state.isRecording,
                        recordingElapsedSeconds = if (!state.isRecording) 42L else 0L,
                    )
                } else {
                    photoCaptureCount++
                }
            }

            override fun onClose() {
                closedCount++
            }
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Data-driven mode strip: only Photo and Video appear on device (no dead Night/Portrait/Pano).
        composeRule.onNodeWithText("Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Video").assertIsDisplayed()
        composeRule.onNodeWithText("Night").assertDoesNotExist()
        composeRule.onNodeWithText("Portrait").assertDoesNotExist()
        composeRule.onNodeWithText("Pano").assertDoesNotExist()

        // Aspect ratio pill is omitted when unsupported (no dead control).
        composeRule.onNodeWithText("4:3").assertDoesNotExist()

        // Rear SAT zoom ruler exposes 0.6x ultra-wide through 5x.
        composeRule.onNodeWithText("0.6×").assertIsDisplayed()
        composeRule.onNodeWithText("1×").assertIsDisplayed()
        composeRule.onNodeWithText("5×").assertIsDisplayed()

        // Flash cycles Auto -> On -> Off.
        composeRule.onNodeWithContentDescription("Flash, Auto").performClick()
        assertEquals(CameraFlashMode.On, state.flashMode)
        composeRule.onNodeWithContentDescription("Flash, On").performClick()
        assertEquals(CameraFlashMode.Off, state.flashMode)

        // Timer cycles Off -> 3 s -> 10 s -> Off.
        composeRule.onNodeWithContentDescription("Timer, Off").performClick()
        assertEquals(3, state.timerSeconds)
        composeRule.onNodeWithContentDescription("Timer, 3 s").performClick()
        assertEquals(10, state.timerSeconds)
        composeRule.onNodeWithContentDescription("Timer, 10 s").performClick()
        assertEquals(0, state.timerSeconds)

        // Take photo via shutter.
        composeRule.onNodeWithContentDescription("Take photo").performClick()
        assertEquals(1, photoCaptureCount)

        // Flip to front camera: Flash and fixed-zoom ruler disappear (no dead controls).
        composeRule.onNodeWithContentDescription("Switch to front camera").performClick()
        assertTrue(state.frontFacing)
        composeRule.onNodeWithContentDescription("Flash, Off").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Zoom").assertDoesNotExist()

        // Flip back to rear, switch to Video, start recording.
        composeRule.onNodeWithContentDescription("Switch to back camera").performClick()
        composeRule.onNodeWithText("Video").performClick()
        composeRule.onNodeWithContentDescription("Torch, Off").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Start recording").performClick()
        assertTrue(state.isRecording)

        // Recording state: shows timer pill and Stop, omits unsupported Pause and video snapshot.
        composeRule.onNodeWithContentDescription("Recording · 00:42").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop recording").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause recording").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Take a photo while recording").assertDoesNotExist()

        // Stop recording restores viewfinder and thumbnail opens Photos.
        composeRule.onNodeWithContentDescription("Stop recording").performClick()
        assertFalse(state.isRecording)
        composeRule.onNodeWithContentDescription("Last photo").performClick()
        assertTrue(openedPhotos)

        composeRule.onNodeWithContentDescription("Home").performClick()
        assertEquals(1, closedCount)
    }

    @Test
    fun productionSettingsHidesUnsupportedRowsAndWiresRealSettings() {
        var state by mutableStateOf(
            CameraUiState(
                showSettingsScreen = true,
                capabilities = CameraCapabilities.Production,
                settings = CameraSettingsState(
                    gridLines = true,
                    framingHints = true,
                    video4k = false,
                    videoFps = 30,
                    stabilization = false,
                    cameraSounds = true,
                    volumeKeys = CameraVolumeKeyAction.Shutter,
                    quickOpenCamera = true,
                ),
            ),
        )
        var closedSettings = false

        val callbacks = object : StubCallbacks() {
            override fun onCloseSettings() {
                closedSettings = true
            }
            override fun onSetGridLines(enabled: Boolean) {
                state = state.copy(settings = state.settings.copy(gridLines = enabled))
            }
            override fun onSetFramingHints(enabled: Boolean) {
                state = state.copy(settings = state.settings.copy(framingHints = enabled))
            }
            override fun onCycleVideoResolution() {
                state = state.copy(settings = state.settings.copy(video4k = !state.settings.video4k))
            }
            override fun onCycleVideoFrameRate() {
                val fps = if (state.settings.videoFps == 30) 60 else 30
                state = state.copy(settings = state.settings.copy(videoFps = fps))
            }
            override fun onSetStabilization(enabled: Boolean) {
                state = state.copy(settings = state.settings.copy(stabilization = enabled))
            }
            override fun onSetCameraSounds(enabled: Boolean) {
                state = state.copy(settings = state.settings.copy(cameraSounds = enabled))
            }
            override fun onCycleVolumeKeys() {
                state = state.copy(
                    settings = state.settings.copy(volumeKeys = state.settings.volumeKeys.next()),
                )
            }
            override fun onSetQuickOpenCamera(enabled: Boolean) {
                state = state.copy(settings = state.settings.copy(quickOpenCamera = enabled))
            }
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Unsupported rows & empty Photos section are omitted on device.
        composeRule.onNodeWithText("Camera settings").assertIsDisplayed()
        composeRule.onNodeWithText("Photos").assertDoesNotExist()
        composeRule.onNodeWithText("Mirror front camera").assertDoesNotExist()
        composeRule.onNodeWithText("Aspect ratio").assertDoesNotExist()
        composeRule.onNodeWithText("Format").assertDoesNotExist()
        composeRule.onNodeWithText("Ultra HDR").assertDoesNotExist()
        composeRule.onNodeWithText("Speech enhancement").assertDoesNotExist()
        composeRule.onNodeWithText("Save location").assertDoesNotExist()

        // Wired rows work end-to-end.
        composeRule.onNodeWithContentDescription("Grid lines").performClick()
        assertFalse(state.settings.gridLines)

        composeRule.onNodeWithText("1080p").performClick()
        assertTrue(state.settings.video4k)
        composeRule.onNodeWithText("4K").assertIsDisplayed()

        composeRule.onNodeWithText("30 fps").performClick()
        assertEquals(60, state.settings.videoFps)

        composeRule.onNodeWithContentDescription("Stabilization").performClick()
        assertTrue(state.settings.stabilization)

        composeRule.onNodeWithText("Shutter").performClick()
        assertEquals(CameraVolumeKeyAction.Zoom, state.settings.volumeKeys)

        composeRule.onNodeWithContentDescription("Quickly open camera").performClick()
        assertFalse(state.settings.quickOpenCamera)

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(closedSettings)
    }

    @Test
    fun lockedFullStoragePermissionAndErrorStatesEnforceRules() {
        var primaryCalls = 0
        var permissionCalls = 0
        var state by mutableStateOf(
            CameraUiState(
                isLocked = true,
                canFlipCamera = true,
            ),
        )
        val callbacks = object : StubCallbacks() {
            override fun onPrimaryAction() {
                primaryCalls++
            }
            override fun onRequestPermission() {
                permissionCalls++
            }
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Locked: Thumbnail and Settings hidden; quiet status visible.
        composeRule.onNodeWithContentDescription("Last photo").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Camera settings").assertDoesNotExist()
        composeRule.onNodeWithText("Unlock to see the photos you take").assertIsDisplayed()

        // Full storage: warning visible, shutter disabled.
        state = CameraUiState(isStorageFull = true, canFlipCamera = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No room left · Make room in Photos or Files").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Take photo").performClick()
        assertEquals(0, primaryCalls)

        // Missing permission: prompt visible and invokes permission request.
        state = CameraUiState(permissionMissing = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Allow Camera to take photos").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Allow Camera").performClick()
        assertEquals(1, permissionCalls)

        // Visible SDK error & service restart recovery.
        val lifecycle = CameraServiceLifecycle()
        lifecycle.setActiveCameraFacing(false)
        val restartText = lifecycle.onSessionError(
            CameraServiceLifecycle.CAMERA_ERROR_DEVICE,
            "Camera error",
            true,
        )
        state = CameraUiState(statusError = restartText)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Camera service restarted").assertIsDisplayed()
        assertTrue(lifecycle.isWaitingForService())
        assertTrue(lifecycle.onCameraAvailable("0", true, true))
        lifecycle.onPreviewStarted()
        state = state.copy(statusError = lifecycle.statusError)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Camera service restarted").assertDoesNotExist()
    }

    @Test
    fun shutterGatingIgnoresPrematureTapsWithoutErrorBanner() {
        val gate = ShutterGatingController()
        var submitted = 0
        var state by mutableStateOf(CameraUiState())
        val callbacks = object : StubCallbacks() {
            override fun onPrimaryAction() {
                val res = gate.checkReadyToCapture(true)
                if (!res.allowed) return
                gate.onCaptureSubmitted(1L)
                submitted++
                state = state.copy(isCapturing = true)
            }
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        gate.onSessionOpening()
        gate.onSessionConfigured()
        gate.onPreviewStarted()
        composeRule.onNodeWithContentDescription("Take photo").performClick()
        assertEquals(0, submitted)
        assertNull(state.statusError)

        gate.onFirstPreviewFrameDrawn()
        gate.onApsConnected()
        gate.onApsPreviewDecision(true, false, 0)
        composeRule.onNodeWithContentDescription("Take photo").performClick()
        assertEquals(1, submitted)
    }

    @Test
    fun zoomScaleHandlesSatUltraWideStandardAndFixedBounds() {
        assertNull(CameraZoomScale.fromBounds(1f, 1f))

        val sat = CameraZoomScale.fromBounds(0.6f, 10f)
        assertNotNull(sat)
        assertEquals(listOf("0.6×", "1×", "2×", "3×", "5×"), sat!!.labels)
        assertEquals(0.6f, sat.sliderToZoom(0f), 0.01f)
        assertEquals(1.0f, sat.sliderToZoom(1f), 0.01f)
        assertEquals(5.0f, sat.sliderToZoom(4f), 0.01f)
        assertEquals(0f, sat.zoomToSlider(0.6f), 0.01f)
        assertEquals(1f, sat.zoomToSlider(1.0f), 0.01f)

        val standard = CameraZoomScale.fromBounds(1f, 5f)
        assertNotNull(standard)
        assertEquals(listOf("1×", "2×", "3×", "4×", "5×"), standard!!.labels)
        assertEquals(1.0f, standard.sliderToZoom(0f), 0.01f)
        assertEquals(3.0f, standard.sliderToZoom(2f), 0.01f)
        assertEquals(5.0f, standard.sliderToZoom(4f), 0.01f)
    }
}
