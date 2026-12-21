/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

/**
 * Pure-Kotlin CameraX domain logic shared between production `org.vibeos.camera` and host tests:
 * - Dynamic shooting mode strip derived solely from hardware/CameraX Extension availability
 *   (`NIGHT`, `BOKEH`, `HDR`, `AUTO`) so unavailable modes are never shown.
 * - Device-reported video quality (`4K`/`1080p`/`720p`) and frame rate (`30`/`60 fps`) selection.
 * - Standard Android camera launch intent parsing (including front-camera extras).
 */
object CameraLogic {

    /** Video resolution tiers backed by CameraX `Quality.UHD`, `Quality.FHD`, `Quality.HD`. */
    enum class VideoResolution(val label: String, val heightPx: Int) {
        HD("720p", 720),
        FHD("1080p", 1080),
        UHD("4K", 2160),
    }

    /** Hardware/extension modes reported available by CameraX `ExtensionsManager` for the active lens. */
    data class AvailableExtensions(
        val night: Boolean = false,
        val bokeh: Boolean = false,
        val hdr: Boolean = false,
        val auto: Boolean = false,
    )

    /**
     * Device-reported video capabilities for the active camera, mapped from
     * `Recorder.getVideoCapabilities(cameraInfo)` and `cameraInfo.supportedFrameRateRanges`.
     */
    data class DeviceVideoCapabilities(
        val supportedResolutions: List<VideoResolution> = listOf(VideoResolution.FHD),
        val supportedFps: List<Int> = listOf(30),
        val stabilizationSupported: Boolean = false,
    ) {
        fun resolveResolution(preferred: VideoResolution): VideoResolution {
            if (preferred in supportedResolutions) return preferred
            if (VideoResolution.FHD in supportedResolutions) return VideoResolution.FHD
            return supportedResolutions.firstOrNull() ?: VideoResolution.FHD
        }

        fun cycleResolution(current: VideoResolution): VideoResolution {
            if (supportedResolutions.size <= 1) return resolveResolution(current)
            val ordered = listOf(
                VideoResolution.HD,
                VideoResolution.FHD,
                VideoResolution.UHD,
            ).filter { it in supportedResolutions }
            val idx = ordered.indexOf(resolveResolution(current))
            return ordered[(idx + 1) % ordered.size]
        }

        fun resolveFps(preferredFps: Int): Int {
            if (preferredFps in supportedFps) return preferredFps
            if (30 in supportedFps) return 30
            return supportedFps.firstOrNull() ?: 30
        }

        fun cycleFps(currentFps: Int): Int {
            if (supportedFps.size <= 1) return resolveFps(currentFps)
            val ordered = supportedFps.sorted()
            val idx = ordered.indexOf(resolveFps(currentFps))
            return ordered[(idx + 1) % ordered.size]
        }
    }

    /** Mode identifiers decoupled from Compose UI so pure-JVM tests run without Android runtime. */
    enum class CaptureMode {
        NIGHT,
        PORTRAIT,
        HDR,
        AUTO,
        PHOTO,
        VIDEO,
    }

    /**
     * Builds the ordered mode strip for the active lens.
     *
     * Extension modes (`NIGHT`, `PORTRAIT`/`BOKEH`, `HDR`, `AUTO`) are included ONLY when
     * `ExtensionsManager.isExtensionAvailable(selector, mode)` returned `true` for this camera.
     * `VIDEO` is omitted for still-image-only capture intents; extension/photo modes are omitted
     * for video-only capture intents.
     */
    fun buildSupportedModes(
        extensions: AvailableExtensions,
        isImageCaptureIntent: Boolean = false,
        isVideoCaptureIntent: Boolean = false,
    ): List<CaptureMode> {
        if (isVideoCaptureIntent) {
            return listOf(CaptureMode.VIDEO)
        }
        val modes = ArrayList<CaptureMode>(6)
        if (!isImageCaptureIntent) {
            if (extensions.night) modes.add(CaptureMode.NIGHT)
            if (extensions.bokeh) modes.add(CaptureMode.PORTRAIT)
            if (extensions.hdr) modes.add(CaptureMode.HDR)
            if (extensions.auto) modes.add(CaptureMode.AUTO)
        }
        modes.add(CaptureMode.PHOTO)
        if (!isImageCaptureIntent) {
            modes.add(CaptureMode.VIDEO)
        }
        return modes
    }

    /** Falls back cleanly to `PHOTO` (or first supported mode) if the active mode is unavailable. */
    fun coerceMode(current: CaptureMode, supported: List<CaptureMode>): CaptureMode {
        if (current in supported) return current
        if (CaptureMode.PHOTO in supported) return CaptureMode.PHOTO
        return supported.firstOrNull() ?: CaptureMode.PHOTO
    }

    /** Extracts standard frame rates (30, 60) supported as fixed ranges by the camera sensor. */
    fun extractSupportedFps(frameRateRanges: Collection<Pair<Int, Int>>): List<Int> {
        val result = ArrayList<Int>(2)
        val has30 = frameRateRanges.any { (lo, hi) -> lo <= 30 && hi >= 30 }
        val has60 = frameRateRanges.any { (lo, hi) -> lo <= 60 && hi >= 60 }
        if (has30) result.add(30)
        if (has60) result.add(60)
        if (result.isEmpty()) result.add(30)
        return result
    }

    /**
     * Parses standard Android camera launch extras requesting front camera (used by Assistant,
     * shortcut launchers, and hardware action keys).
     */
    fun requestsFrontCamera(
        useFrontCameraExtra: Boolean,
        assistantFrontExtra: Boolean,
        cameraFacingExtra: Int,
        lensFacingExtra: Int,
    ): Boolean =
        useFrontCameraExtra || assistantFrontExtra || cameraFacingExtra == 1 || lensFacingExtra == 0

    fun formatRecordingHeader(resolution: VideoResolution, fps: Int): String =
        "${resolution.label} · $fps fps"

    fun formatRecordingStatus(stabilizationOn: Boolean, audioEnabled: Boolean): String = when {
        stabilizationOn && !audioEnabled -> "Stabilization on · Muted"
        stabilizationOn -> "Stabilization on"
        !audioEnabled -> "Audio off"
        else -> ""
    }

    fun nextTimerSeconds(current: Int): Int = when (current) {
        0 -> 3
        3 -> 10
        else -> 0
    }
}
