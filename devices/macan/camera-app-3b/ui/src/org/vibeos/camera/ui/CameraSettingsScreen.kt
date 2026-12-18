/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.icons.VibeIcons

/**
 * Camera › Camera settings (mockup `CameraSettings`).
 *
 * Every row shown on device is wired to a real persisted app setting or system API; rows backed
 * by engine capabilities not yet implemented are gated behind [CameraCapabilities] so zero dead
 * controls appear on device while keeping the layout ready for them (and allowing Robolectric
 * mockup scoring with [CameraCapabilities.MockupFull]).
 */
@Composable
fun CameraSettingsContent(
    settings: CameraSettingsState,
    capabilities: CameraCapabilities = CameraCapabilities.Production,
    showPhotosLink: Boolean = true,
    callbacks: CameraUiCallbacks = CameraUiCallbacks.NoOp,
) {
    val showPhotosSection = capabilities.aspectRatio ||
        capabilities.photoResolution ||
        capabilities.photoFormat ||
        capabilities.ultraHdr

    ListScreen(
        header = {
            ScreenHeader(
                title = "Camera settings",
                nav = HeaderNav.back(callbacks::onCloseSettings),
            )
        },
    ) {
        SectionLabel("Composition", top = 8.dp)
        SwitchRow(
            title = "Grid lines",
            subtitle = "Rule of thirds over the viewfinder",
            checked = settings.gridLines,
            onCheckedChange = callbacks::onSetGridLines,
            leading = { IconBadge(VibeIcons.Grid) },
        )
        SwitchRow(
            title = "Framing hints",
            subtitle = "A level line when the phone is tilted",
            checked = settings.framingHints,
            onCheckedChange = callbacks::onSetFramingHints,
        )
        if (capabilities.mirrorFront) {
            SwitchRow(
                title = "Mirror front camera",
                subtitle = "Save selfies the way you see them",
                checked = settings.mirrorFront,
                onCheckedChange = callbacks::onSetMirrorFront,
            )
        }

        if (showPhotosSection) {
            SectionLabel("Photos", top = 20.dp)
            if (capabilities.aspectRatio) {
                ListRow(
                    title = "Aspect ratio",
                    trailing = { RowValue(settings.aspectRatio) },
                    onClick = callbacks::onCycleAspectRatio,
                )
            }
            if (capabilities.photoResolution) {
                ListRow(
                    title = "Resolution",
                    trailing = { RowValue(settings.photoResolution) },
                    onClick = {},
                )
            }
            if (capabilities.photoFormat) {
                ListRow(
                    title = "Format",
                    trailing = { RowValue(settings.photoFormat) },
                    onClick = {},
                )
            }
            if (capabilities.ultraHdr) {
                SwitchRow(
                    title = "Ultra HDR",
                    subtitle = "Brighter highlights on supported screens",
                    checked = settings.ultraHdr,
                    onCheckedChange = callbacks::onSetUltraHdr,
                )
            }
        }

        SectionLabel("Videos", top = 20.dp)
        ListRow(
            title = "Resolution",
            trailing = { RowValue(settings.videoResolutionLabel) },
            onClick = callbacks::onCycleVideoResolution,
        )
        ListRow(
            title = "Frame rate",
            trailing = { RowValue(settings.videoFrameRateLabel) },
            onClick = callbacks::onCycleVideoFrameRate,
        )
        SwitchRow(
            title = "Stabilization",
            checked = settings.stabilization,
            onCheckedChange = callbacks::onSetStabilization,
        )
        if (capabilities.speechEnhancement) {
            SwitchRow(
                title = "Speech enhancement",
                checked = settings.speechEnhancement,
                onCheckedChange = callbacks::onSetSpeechEnhancement,
            )
        }

        SectionLabel("More", top = 20.dp)
        if (capabilities.saveLocation) {
            SwitchRow(
                title = "Save location",
                subtitle = "Add where photos were taken",
                checked = settings.saveLocation,
                onCheckedChange = callbacks::onSetSaveLocation,
                leading = { IconBadge(VibeIcons.MapPin) },
            )
        }
        SwitchRow(
            title = "Camera sounds",
            checked = settings.cameraSounds,
            onCheckedChange = callbacks::onSetCameraSounds,
            leading = { IconBadge(VibeIcons.Volume) },
        )
        ListRow(
            title = "Volume keys",
            trailing = { RowValue(settings.volumeKeys.label) },
            onClick = callbacks::onCycleVolumeKeys,
        )
        if (capabilities.quickOpenCamera) {
            SwitchRow(
                title = "Quickly open camera",
                subtitle = "Press the power button twice",
                checked = settings.quickOpenCamera,
                onCheckedChange = callbacks::onSetQuickOpenCamera,
                leading = { IconBadge(VibeIcons.Power) },
            )
        }
        if (showPhotosLink) {
            ListRow(
                title = "Photos and videos are saved to Photos",
                leading = { IconBadge(VibeIcons.Image) },
                onClick = callbacks::onOpenPhotos,
            )
        }
    }
}
