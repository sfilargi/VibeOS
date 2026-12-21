/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.camera.core.CameraLogic.AvailableExtensions
import org.vibeos.camera.core.CameraLogic.CaptureMode
import org.vibeos.camera.core.CameraLogic.DeviceVideoCapabilities
import org.vibeos.camera.core.CameraLogic.VideoResolution

class CameraLogicTest {

    @Test
    fun supportedModesShowOnlyAvailableExtensions() {
        assertEquals(
            listOf(CaptureMode.PHOTO, CaptureMode.VIDEO),
            CameraLogic.buildSupportedModes(AvailableExtensions()),
        )
        assertEquals(
            listOf(CaptureMode.NIGHT, CaptureMode.PORTRAIT, CaptureMode.PHOTO, CaptureMode.VIDEO),
            CameraLogic.buildSupportedModes(AvailableExtensions(night = true, bokeh = true)),
        )
        assertEquals(
            listOf(
                CaptureMode.NIGHT,
                CaptureMode.PORTRAIT,
                CaptureMode.HDR,
                CaptureMode.AUTO,
                CaptureMode.PHOTO,
                CaptureMode.VIDEO,
            ),
            CameraLogic.buildSupportedModes(
                AvailableExtensions(night = true, bokeh = true, hdr = true, auto = true),
            ),
        )
    }

    @Test
    fun captureIntentsRestrictModeStrip() {
        val allExt = AvailableExtensions(night = true, bokeh = true, hdr = true, auto = true)
        assertEquals(
            listOf(CaptureMode.PHOTO),
            CameraLogic.buildSupportedModes(allExt, isImageCaptureIntent = true),
        )
        assertEquals(
            listOf(CaptureMode.VIDEO),
            CameraLogic.buildSupportedModes(allExt, isVideoCaptureIntent = true),
        )
    }

    @Test
    fun coerceModeFallsBackToPhotoWhenExtensionUnavailableAfterLensFlip() {
        val frontModes = listOf(CaptureMode.NIGHT, CaptureMode.PHOTO, CaptureMode.VIDEO)
        assertEquals(CaptureMode.PHOTO, CameraLogic.coerceMode(CaptureMode.PORTRAIT, frontModes))
        assertEquals(CaptureMode.NIGHT, CameraLogic.coerceMode(CaptureMode.NIGHT, frontModes))
        assertEquals(CaptureMode.VIDEO, CameraLogic.coerceMode(CaptureMode.VIDEO, frontModes))
    }

    @Test
    fun deviceVideoCapabilitiesCycleReportedQualitiesAndFps() {
        val caps = DeviceVideoCapabilities(
            supportedResolutions = listOf(VideoResolution.HD, VideoResolution.FHD, VideoResolution.UHD),
            supportedFps = listOf(30, 60),
            stabilizationSupported = true,
        )
        assertEquals(VideoResolution.UHD, caps.resolveResolution(VideoResolution.UHD))
        assertEquals(VideoResolution.UHD, caps.cycleResolution(VideoResolution.FHD))
        assertEquals(VideoResolution.HD, caps.cycleResolution(VideoResolution.UHD))
        assertEquals(VideoResolution.FHD, caps.cycleResolution(VideoResolution.HD))

        assertEquals(60, caps.cycleFps(30))
        assertEquals(30, caps.cycleFps(60))

        val fhdOnly = DeviceVideoCapabilities(
            supportedResolutions = listOf(VideoResolution.FHD),
            supportedFps = listOf(30),
        )
        assertEquals(VideoResolution.FHD, fhdOnly.resolveResolution(VideoResolution.UHD))
        assertEquals(30, fhdOnly.resolveFps(60))
    }

    @Test
    fun extractSupportedFpsHandlesSensorRanges() {
        assertEquals(listOf(30), CameraLogic.extractSupportedFps(listOf(15 to 30, 30 to 30)))
        assertEquals(listOf(30, 60), CameraLogic.extractSupportedFps(listOf(30 to 30, 60 to 60)))
        assertEquals(listOf(30), CameraLogic.extractSupportedFps(emptyList()))
    }

    @Test
    fun frontCameraIntentExtrasMatchStandardAndroidContracts() {
        assertFalse(CameraLogic.requestsFrontCamera(false, false, -1, -1))
        assertTrue(CameraLogic.requestsFrontCamera(true, false, -1, -1))
        assertTrue(CameraLogic.requestsFrontCamera(false, true, -1, -1))
        assertTrue(CameraLogic.requestsFrontCamera(false, false, 1, -1))
        assertTrue(CameraLogic.requestsFrontCamera(false, false, -1, 0))
        assertFalse(CameraLogic.requestsFrontCamera(false, false, 0, 1))
    }

    @Test
    fun timerAndRecordingFormatting() {
        assertEquals(3, CameraLogic.nextTimerSeconds(0))
        assertEquals(10, CameraLogic.nextTimerSeconds(3))
        assertEquals(0, CameraLogic.nextTimerSeconds(10))
        assertEquals("4K · 60 fps", CameraLogic.formatRecordingHeader(VideoResolution.UHD, 60))
        assertEquals("Stabilization on", CameraLogic.formatRecordingStatus(true, true))
        assertEquals("Stabilization on · Muted", CameraLogic.formatRecordingStatus(true, false))
        assertEquals("Audio off", CameraLogic.formatRecordingStatus(false, false))
        assertEquals("", CameraLogic.formatRecordingStatus(false, true))
    }
}
