/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.vibeos.camera.core.CameraLens

/** Capture mode chosen by the user. */
enum class CameraCaptureMode {
    Photo,
    Video,
}

/**
 * Flash (in Photo mode) or Torch (in Video mode) state.
 * Strictly On, Off, or None (lens has no light) — never "Auto".
 */
enum class CameraLightState {
    Off,
    On,
    None,
}

/** Immutable descriptor of a real physical lens option shown in the lens Choice row. */
@Immutable
data class CameraLensOption(
    val lens: CameraLens,
    val label: String = lens.label,
    val hasLight: Boolean = lens.defaultHasLight,
)

/** Complete immutable UI state rendered by [CameraContent]. */
@Immutable
data class CameraUiState(
    val mode: CameraCaptureMode = CameraCaptureMode.Photo,
    val lenses: List<CameraLensOption> = defaultMacanLensOptions(),
    val selectedLensIndex: Int = 0,
    val light: CameraLightState = CameraLightState.Off,
    val isRecording: Boolean = false,
    val recordingElapsedSeconds: Long = 0L,
    val isLocked: Boolean = false,
    val storageCounter: String = "",
    val isStorageFull: Boolean = false,
    val isCapturing: Boolean = false,
    val showPhotosButton: Boolean = true,
    val canSwitchMode: Boolean = true,
    val permissionMissing: Boolean = false,
    val statusError: String? = null,
) {
    companion object {
        @JvmStatic
        fun defaultMacanLensOptions(): List<CameraLensOption> =
            CameraLens.macanLenses().map { CameraLensOption(lens = it) }
    }
}

/** Java-friendly observable holder bridging [org.vibeos.camera.CameraActivity] and Compose. */
class CameraUiStateHolder(initial: CameraUiState = CameraUiState()) {
    var state: CameraUiState by mutableStateOf(initial)

    fun update(newState: CameraUiState) {
        state = newState
    }
}

/** Callbacks from [CameraScreen] to the camera activity/engine controller. */
interface CameraUiCallbacks {
    fun onSelectMode(video: Boolean)
    fun onSelectLens(index: Int)
    fun onToggleLight()
    fun onOpenPhotos()
    fun onPrimaryAction()
    fun onRequestPermission()
    fun onClose()
    fun onTapToFocus(normalizedX: Float, normalizedY: Float)

    companion object {
        val NoOp: CameraUiCallbacks = object : CameraUiCallbacks {
            override fun onSelectMode(video: Boolean) {}
            override fun onSelectLens(index: Int) {}
            override fun onToggleLight() {}
            override fun onOpenPhotos() {}
            override fun onPrimaryAction() {}
            override fun onRequestPermission() {}
            override fun onClose() {}
            override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {}
        }
    }
}
