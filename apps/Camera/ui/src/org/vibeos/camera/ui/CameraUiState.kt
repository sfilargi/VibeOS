/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Data-driven shooting modes rendered by the v5.1 Camera mode strip.
 *
 * Production [org.vibeos.camera.CameraActivity] populates [CameraUiState.supportedModes] with
 * only the modes supported by the active camera hardware and CameraX Extensions provider
 * (`NIGHT`, `BOKEH`, `HDR`, `AUTO`) so unavailable modes are never displayed.
 */
enum class CameraUiMode(
    val label: String,
    val hint: String?,
    val shutterBaseLabel: String,
    val isVideo: Boolean = false,
) {
    Night("Night", "Night Sight · hold still", "Take Night Sight photo"),
    Portrait("Portrait", "Portrait · stay 1 to 2 m away", "Take portrait"),
    Hdr("HDR", "HDR · hold still", "Take HDR photo"),
    Auto("Auto", "Auto · enhanced scene", "Take Auto photo"),
    Photo("Photo", null, "Take photo"),
    Video("Video", null, "Start recording", isVideo = true),
    Pano("Pano", "Panorama · move slowly to the right", "Start panorama");

    companion object {
        /** The 5-mode layout used by the v5.1 `CameraPhoto` visual specification. */
        val V5MockupModes: List<CameraUiMode> = listOf(Night, Portrait, Photo, Video, Pano)
    }
}

/** Flash / torch control state shown in the top bar pill. */
enum class CameraFlashMode(val label: String) {
    Off("Off"),
    Auto("Auto"),
    On("On"),
}

/** Action performed by the hardware volume keys while Camera is in the foreground. */
enum class CameraVolumeKeyAction(val label: String) {
    Shutter("Shutter"),
    Zoom("Zoom"),
    Volume("Volume");

    fun next(): CameraVolumeKeyAction {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * Capability flags declaring which optional controls and settings rows are backed by the active
 * camera hardware/platform. Every false flag omits its control so no dead UI appears on device.
 */
@Immutable
data class CameraCapabilities(
    val aspectRatio: Boolean = false,
    val recordingPause: Boolean = true,
    val videoSnapshot: Boolean = false,
    val mirrorFront: Boolean = true,
    val photoResolution: Boolean = false,
    val photoFormat: Boolean = false,
    val ultraHdr: Boolean = false,
    val videoStabilization: Boolean = true,
    val speechEnhancement: Boolean = false,
    val saveLocation: Boolean = false,
    val quickOpenCamera: Boolean = true,
) {
    companion object {
        @JvmField
        val Production = CameraCapabilities()

        @JvmField
        val MockupFull = CameraCapabilities(
            aspectRatio = true,
            recordingPause = true,
            videoSnapshot = true,
            mirrorFront = true,
            photoResolution = true,
            photoFormat = true,
            ultraHdr = true,
            videoStabilization = true,
            speechEnhancement = true,
            saveLocation = true,
            quickOpenCamera = true,
        )
    }
}

/** Persisted app & system camera settings rendered by [CameraSettingsContent]. */
@Immutable
data class CameraSettingsState(
    val gridLines: Boolean = true,
    val framingHints: Boolean = true,
    val mirrorFront: Boolean = true,
    val aspectRatio: String = "4:3",
    val photoResolution: String = "50 MP",
    val photoFormat: String = "JPEG",
    val ultraHdr: Boolean = true,
    val video4k: Boolean = false,
    val videoResolutionText: String? = null,
    val videoFps: Int = 30,
    val stabilization: Boolean = false,
    val speechEnhancement: Boolean = true,
    val saveLocation: Boolean = false,
    val cameraSounds: Boolean = true,
    val volumeKeys: CameraVolumeKeyAction = CameraVolumeKeyAction.Shutter,
    val quickOpenCamera: Boolean = true,
) {
    val videoResolutionLabel: String
        get() = videoResolutionText ?: if (video4k) "4K" else "1080p"

    val videoFrameRateLabel: String
        get() = "$videoFps fps"
}

/**
 * Mapping between hardware zoom ratios (`[minZoom, maxZoom]` from CameraX `ZoomState`) and the
 * 5-stop, 16-interval v5.1 [com.vibeos.ui.components.ScaleSlider] ruler.
 *
 * - On multi-lens rear cameras with ultra-wide (`minZoom < 0.95`, e.g. `0.5x` or `0.6x`), stops
 *   span `[minZoom, 1x, 2x, 3x, maxCap]` (including telephoto where reported) with piecewise-linear
 *   interpolation so every physical focal length is directly reachable on the ruler.
 * - On `1x..5x`, stops are `[1x, 2x, 3x, 4x, 5x]` linearly.
 */
@Immutable
data class CameraZoomScale(
    val stops: List<Float>,
    val labels: List<String>,
) {
    val sliderRange: ClosedFloatingPointRange<Float> = 0f..(stops.size - 1).toFloat()

    fun zoomToSlider(zoom: Float): Float {
        if (stops.size < 2) return 0f
        val clamped = zoom.coerceIn(stops.first(), stops.last())
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (clamped <= b || i == stops.size - 2) {
                val frac = if (b > a) (clamped - a) / (b - a) else 0f
                return (i + frac).coerceIn(0f, (stops.size - 1).toFloat())
            }
        }
        return 0f
    }

    fun sliderToZoom(position: Float): Float {
        if (stops.size < 2) return stops.firstOrNull() ?: 1f
        val clamped = position.coerceIn(0f, (stops.size - 1).toFloat())
        val idx = clamped.toInt().coerceIn(0, stops.size - 2)
        val frac = clamped - idx
        val raw = stops[idx] + (stops[idx + 1] - stops[idx]) * frac
        return (raw * 10f).roundToInt() / 10f
    }

    companion object {
        private const val MAX_RULER_ZOOM = 5f

        fun fromBounds(minZoom: Float, maxZoom: Float): CameraZoomScale? {
            if (!minZoom.isFinite() || !maxZoom.isFinite() || maxZoom <= minZoom + 0.05f) {
                return null
            }
            val top = maxZoom.coerceAtMost(MAX_RULER_ZOOM)
            val stops = when {
                minZoom < 0.95f && top >= 4.5f -> listOf(minZoom, 1f, 2f, 3f, top)
                minZoom < 0.95f && top >= 2.0f -> listOf(
                    minZoom,
                    1f,
                    1f + (top - 1f) / 3f,
                    1f + 2f * (top - 1f) / 3f,
                    top,
                )
                abs(minZoom - 1f) < 0.05f && abs(top - 5f) < 0.05f ->
                    listOf(1f, 2f, 3f, 4f, 5f)
                else -> List(5) { i -> minZoom + (top - minZoom) * (i / 4f) }
            }
            return CameraZoomScale(stops, stops.map(::formatStopLabel))
        }

        private fun formatStopLabel(value: Float): String {
            val rounded = value.roundToInt()
            return if (abs(value - rounded) < 0.05f) {
                "${rounded}×"
            } else {
                String.format(Locale.ROOT, "%.1f×", value)
            }
        }
    }
}

/** Complete immutable UI state rendered by [CameraContent]. */
@Immutable
data class CameraUiState(
    val mode: CameraUiMode = CameraUiMode.Photo,
    val supportedModes: List<CameraUiMode> = listOf(CameraUiMode.Photo, CameraUiMode.Video),
    val frontFacing: Boolean = false,
    val canFlipCamera: Boolean = false,
    val hasFlash: Boolean = false,
    val flashMode: CameraFlashMode = CameraFlashMode.Auto,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int = 0,
    val zoomRatio: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingElapsedSeconds: Long = 0L,
    val recordingStillsCount: Int = 0,
    val recordingFormatLabel: String = "1080p · 30 fps",
    val recordingStatusLabel: String = "Stabilization on",
    val sessionShotCount: Int = 0,
    val latestThumbnail: Bitmap? = null,
    val showThumbnail: Boolean = true,
    val showSettingsScreen: Boolean = false,
    val showSettingsButton: Boolean = true,
    val settings: CameraSettingsState = CameraSettingsState(),
    val capabilities: CameraCapabilities = CameraCapabilities.Production,
    val isLocked: Boolean = false,
    val isStorageFull: Boolean = false,
    val isCapturing: Boolean = false,
    val permissionMissing: Boolean = false,
    val statusError: String? = null,
    val tiltDegrees: Float? = null,
    val flashOverlaySeq: Int = 0,
    val initialFocusXdp: Int? = null,
    val initialFocusYdp: Int? = null,
    val zoomScaleWidthDp: Float? = null,
)

/** Observable holder bridging [org.vibeos.camera.CameraActivity] and Compose. */
class CameraUiStateHolder(initial: CameraUiState = CameraUiState()) {
    var state: CameraUiState by mutableStateOf(initial)

    fun update(newState: CameraUiState) {
        state = newState
    }
}

/** Callbacks from the v5.1 Camera screens to [org.vibeos.camera.CameraActivity]. */
interface CameraUiCallbacks {
    fun onSelectMode(mode: CameraUiMode)
    fun onFlipCamera()
    fun onCycleFlash()
    fun onCycleTimer()
    fun onCycleAspectRatio()
    fun onZoomChanged(zoomRatio: Float)
    fun onOpenSettings()
    fun onCloseSettings()
    fun onOpenPhotos()
    fun onPrimaryAction()
    fun onToggleRecordingPause()
    fun onTakeVideoSnapshot()
    fun onRequestPermission()
    fun onClose()
    fun onTapToFocus(normalizedX: Float, normalizedY: Float)
    fun onTapToFocusPx(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float) {
        if (widthPx > 0f && heightPx > 0f) {
            onTapToFocus((xPx / widthPx).coerceIn(0f, 1f), (yPx / heightPx).coerceIn(0f, 1f))
        }
    }

    // Settings callbacks
    fun onSetGridLines(enabled: Boolean)
    fun onSetFramingHints(enabled: Boolean)
    fun onSetMirrorFront(enabled: Boolean)
    fun onSetUltraHdr(enabled: Boolean)
    fun onCycleVideoResolution()
    fun onCycleVideoFrameRate()
    fun onSetStabilization(enabled: Boolean)
    fun onSetSpeechEnhancement(enabled: Boolean)
    fun onSetSaveLocation(enabled: Boolean)
    fun onSetCameraSounds(enabled: Boolean)
    fun onCycleVolumeKeys()
    fun onSetQuickOpenCamera(enabled: Boolean)

    companion object {
        val NoOp: CameraUiCallbacks = object : CameraUiCallbacks {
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
    }
}
