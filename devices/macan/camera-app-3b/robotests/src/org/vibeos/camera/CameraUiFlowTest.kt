/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.camera.core.CameraLens
import org.vibeos.camera.core.CameraServiceLifecycle
import org.vibeos.camera.core.CameraStorageEstimator
import org.vibeos.camera.core.ShutterGatingController
import org.vibeos.camera.ui.CameraCaptureMode
import org.vibeos.camera.ui.CameraContent
import org.vibeos.camera.ui.CameraLensOption
import org.vibeos.camera.ui.CameraLightState
import org.vibeos.camera.ui.CameraUiCallbacks
import org.vibeos.camera.ui.CameraUiState
import com.vibeos.ui.theme.VibeTheme

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CameraUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testLenses = listOf(
        CameraLensOption(CameraLens.MAIN),
        CameraLensOption(CameraLens.WIDE),
        CameraLensOption(CameraLens.FRONT),
    )

    @Test
    fun interactiveModeLensLightAndRecordingFlow() {
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraCaptureMode.Photo,
                lenses = testLenses,
                selectedLensIndex = 0,
                light = CameraLightState.Off,
                storageCounter = "4,200 photos left",
            ),
        )
        var openedPhotos = false
        var closedCount = 0
        var photoCaptureCount = 0

        val callbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {
                if (state.isRecording) return
                state = state.copy(
                    mode = if (video) CameraCaptureMode.Video else CameraCaptureMode.Photo,
                    light = if (state.lenses[state.selectedLensIndex].hasLight) {
                        CameraLightState.Off
                    } else {
                        CameraLightState.None
                    },
                    storageCounter = if (video) "1 h 50 min left" else "4,200 photos left",
                )
            }

            override fun onSelectLens(index: Int) {
                if (state.isRecording) return
                val hasLight = state.lenses[index].hasLight
                state = state.copy(
                    selectedLensIndex = index,
                    light = if (hasLight) CameraLightState.Off else CameraLightState.None,
                )
            }

            override fun onToggleLight() {
                if (state.light == CameraLightState.None) return
                state = state.copy(
                    light = if (state.light == CameraLightState.On) {
                        CameraLightState.Off
                    } else {
                        CameraLightState.On
                    },
                )
            }

            override fun onOpenPhotos() {
                openedPhotos = true
            }

            override fun onPrimaryAction() {
                if (state.mode == CameraCaptureMode.Video) {
                    state = state.copy(
                        isRecording = !state.isRecording,
                        recordingElapsedSeconds = if (!state.isRecording) 42L else 0L,
                    )
                } else {
                    photoCaptureCount++
                }
            }

            override fun onRequestPermission() {}

            override fun onClose() {
                closedCount++
            }

            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Initial Photo state + touch target sizes >= 48 dp.
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithText("Photo").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Video").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Main").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Wide").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Front").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Flash").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Photos").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Take photo").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Close").assertHeightIsAtLeast(48.dp)

        // Flash toggles strictly Off -> On -> Off (never Auto).
        composeRule.onNodeWithText("Flash").performClick()
        assertEquals(CameraLightState.On, state.light)
        composeRule.onNodeWithText("Flash").performClick()
        assertEquals(CameraLightState.Off, state.light)

        // Photo capture invokes primary action.
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(1, photoCaptureCount)

        // Switching to Front lens hides Flash while keeping Photos visible.
        composeRule.onNodeWithText("Front").performClick()
        assertEquals(2, state.selectedLensIndex)
        composeRule.onNodeWithText("Flash").assertDoesNotExist()
        composeRule.onNodeWithText("Photos").assertIsDisplayed()

        // Switch back to Wide -> Flash reappears, switch to Video -> becomes Torch + Record.
        composeRule.onNodeWithText("Wide").performClick()
        composeRule.onNodeWithText("Flash").assertIsDisplayed()
        composeRule.onNodeWithText("Video").performClick()
        composeRule.onNodeWithText("Torch").assertIsDisplayed()
        composeRule.onNodeWithText("Record").assertIsDisplayed()
        composeRule.onNodeWithText("1 h 50 min left").assertIsDisplayed()

        // Start recording: choices and Photos give way to Recording + Close note + Stop.
        composeRule.onNodeWithText("Record").performClick()
        assertTrue(state.isRecording)
        composeRule.onNodeWithText("Recording  00:42").assertIsDisplayed()
        composeRule.onNodeWithText("Close stops the recording and keeps it.").assertIsDisplayed()
        composeRule.onNodeWithText("Photo").assertDoesNotExist()
        composeRule.onNodeWithText("Main").assertDoesNotExist()
        composeRule.onNodeWithText("Photos").assertDoesNotExist()
        composeRule.onNodeWithText("Stop").assertIsDisplayed()

        // Close button during recording invokes onClose.
        composeRule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, closedCount)

        // Stop recording restores controls and Photos button.
        composeRule.onNodeWithText("Stop").performClick()
        assertFalse(state.isRecording)
        composeRule.onNodeWithText("Photos").performClick()
        assertTrue(openedPhotos)
    }

    @Test
    fun lockedAndFullStorageStatesEnforceRules() {
        var primaryCalls = 0
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraCaptureMode.Photo,
                lenses = testLenses,
                isLocked = true,
                storageCounter = "4,200 photos left",
            ),
        )
        val callbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {}
            override fun onSelectLens(index: Int) {}
            override fun onToggleLight() {}
            override fun onOpenPhotos() {}
            override fun onPrimaryAction() {
                primaryCalls++
            }
            override fun onRequestPermission() {}
            override fun onClose() {}
            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Locked: Photos absent, quiet sentence visible.
        composeRule.onNodeWithText("Photos").assertDoesNotExist()
        composeRule.onNodeWithText("Unlock to see the photos you take.").assertIsDisplayed()

        // Full storage: red counter, quiet guidance, Take photo disabled.
        state = CameraUiState(
            mode = CameraCaptureMode.Photo,
            lenses = testLenses,
            isLocked = false,
            isStorageFull = true,
            storageCounter = CameraStorageEstimator.NO_ROOM_LEFT,
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No room left").assertIsDisplayed()
        composeRule.onNodeWithText("Make room in Photos or Files.").assertIsDisplayed()
        composeRule.onNodeWithText("Photos").assertIsDisplayed()
        composeRule.onNodeWithText("Take photo").assertIsNotEnabled()
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(0, primaryCalls)
    }

    @Test
    fun visibleSdkErrorAndServiceRestartRecovery() {
        val lifecycle = CameraServiceLifecycle()
        lifecycle.setActiveCameraFacing(false)
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraCaptureMode.Photo,
                lenses = testLenses,
                storageCounter = "4,200 photos left",
            ),
        )
        val callbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {}
            override fun onSelectLens(index: Int) {}
            override fun onToggleLight() {}
            override fun onOpenPhotos() {}
            override fun onPrimaryAction() {
                state = state.copy(isCapturing = true, statusError = null)
            }
            override fun onRequestPermission() {}
            override fun onClose() {}
            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Capture error surfaces real short message + error code with zero fallback.
        composeRule.onNodeWithText("Take photo").performClick()
        assertTrue(state.isCapturing)
        val errText = lifecycle.onCaptureError(
            CameraServiceLifecycle.ERROR_CAPTURE_FAILED,
            "Capture failed",
        )
        state = state.copy(isCapturing = false, statusError = errText)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Capture failed (code -4)").assertIsDisplayed()

        // Provider abort shows "Camera service restarted" until active camera returns.
        val restartText = lifecycle.onSessionError(
            CameraServiceLifecycle.CAMERA_ERROR_DEVICE,
            "Camera error",
            true,
        )
        state = state.copy(isCapturing = false, statusError = restartText)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Camera service restarted").assertIsDisplayed()
        assertTrue(lifecycle.isWaitingForService())

        // Camera 0 returns -> reopen via SDK and clear banner on preview start.
        assertTrue(lifecycle.onCameraAvailable("0", true, true))
        lifecycle.onPreviewStarted()
        state = state.copy(statusError = lifecycle.statusError)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Camera service restarted").assertDoesNotExist()
        composeRule.onNodeWithText("Take photo").assertIsDisplayed()
    }

    @Test
    fun shutterGatingIgnoresPrematureTapsWithoutErrorBannerAndRecoversAfterAbort() {
        val gate = ShutterGatingController()
        var submittedCaptures = 0
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraCaptureMode.Photo,
                lenses = testLenses,
                storageCounter = "4,200 photos left",
            ),
        )
        val callbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {}
            override fun onSelectLens(index: Int) {}
            override fun onToggleLight() {}
            override fun onOpenPhotos() {}
            override fun onPrimaryAction() {
                val res = gate.checkReadyToCapture(true)
                if (!res.allowed) {
                    // Stock CaptureProcessor.O() rejects early taps silently with no error banner.
                    state = state.copy(isCapturing = false)
                    return
                }
                gate.onCaptureSubmitted()
                submittedCaptures++
                state = state.copy(isCapturing = true, statusError = null)
            }
            override fun onRequestPermission() {}
            override fun onClose() {}
            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        // Before preview/APS ready: tap is ignored silently (no capture, no error banner).
        gate.onSessionOpening()
        gate.onSessionConfigured()
        gate.onPreviewStarted()
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(0, submittedCaptures)
        assertFalse(state.isCapturing)
        assertEquals(null, state.statusError)

        // First preview frame + APS connected + APS decision received -> capture proceeds.
        gate.onFirstPreviewFrameDrawn()
        gate.onApsConnected()
        gate.onApsPreviewDecision(true, false, 0)
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(1, submittedCaptures)
        assertTrue(state.isCapturing)

        // While capture is in progress, additional taps are gated out.
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(1, submittedCaptures)

        // Timeout abort (abortCaptures) unblocks the session for the next capture.
        gate.onCaptureAborted()
        state = state.copy(isCapturing = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Take photo").performClick()
        assertEquals(2, submittedCaptures)
    }

    @Test
    fun permissionMissingAndLockedModeConstraints() {
        var permissionRequests = 0
        var modeSwitches = 0
        var state by mutableStateOf(
            CameraUiState(
                mode = CameraCaptureMode.Photo,
                lenses = testLenses,
                permissionMissing = true,
                canSwitchMode = false,
            ),
        )
        val callbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {
                modeSwitches++
            }
            override fun onSelectLens(index: Int) {}
            override fun onToggleLight() {}
            override fun onOpenPhotos() {}
            override fun onPrimaryAction() {}
            override fun onRequestPermission() {
                permissionRequests++
            }
            override fun onClose() {}
            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }

        composeRule.setContent {
            VibeTheme {
                CameraContent(state = state, callbacks = callbacks)
            }
        }

        composeRule.onNodeWithText("Allow Camera to take photos.").assertIsDisplayed()
        composeRule.onNodeWithText("Allow").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Allow").performClick()
        assertEquals(1, permissionRequests)

        composeRule.onNodeWithText("Video").assertIsNotEnabled()
        composeRule.onNodeWithText("Video").performClick()
        assertEquals(0, modeSwitches)
    }
}
