/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTopExtraInsets
import org.vibeos.camera.core.CameraStorageEstimator

/**
 * Production VibeOS v5.1 Camera screen inside [VibeTheme], hosting a single persistent
 * CameraX viewfinder slot across Photo, Extensions, Video, and Recording states.
 */
@Composable
fun CameraScreen(
    state: CameraUiState,
    callbacks: CameraUiCallbacks,
    viewfinderContent: @Composable BoxScope.() -> Unit,
) {
    BackHandler(enabled = state.showSettingsScreen || state.isRecording) {
        if (state.showSettingsScreen) {
            callbacks.onCloseSettings()
        } else {
            callbacks.onClose()
        }
    }

    VibeTheme {
        CameraContent(
            state = state,
            callbacks = callbacks,
            viewfinderContent = viewfinderContent,
        )
    }
}

/**
 * Root v5.1 Camera UI routing between [CameraSettingsContent] and the shared viewfinder layout
 * (`CameraPhoto` idle + `CameraVideo` active recording).
 *
 * Keeping [CameraFinder] at a single composition slot across Photo/Video/Recording ensures the
 * live CameraX viewfinder surface is never torn down when recording starts or stops.
 */
@Composable
fun CameraContent(
    state: CameraUiState,
    callbacks: CameraUiCallbacks = CameraUiCallbacks.NoOp,
    viewfinderContent: @Composable BoxScope.() -> Unit = {
        MockupFinderScene(front = state.frontFacing, zoom = state.zoomRatio)
    },
) {
    if (state.showSettingsScreen) {
        CameraSettingsContent(
            settings = state.settings,
            capabilities = state.capabilities,
            showPhotosLink = state.showThumbnail && !state.isLocked,
            callbacks = callbacks,
        )
        return
    }

    val colors = VibeTheme.colors
    val dimens = VibeTheme.dimens
    val type = VibeTheme.type

    // All vertical bands sit relative to mockup headerTop; the inner Box shifts the entire
    // viewfinder column down by vibeTopExtraInsets() in the layout phase while VibeScreen keeps
    // its pure black surface full-bleed to the top edge.
    val topBarY = dimens.headerTop
    val finderY = topBarY + 60.dp
    val zoomY = topBarY + 596.dp
    val middleY = topBarY + 676.dp
    val actionsY = topBarY + 754.dp

    val zoomScale = remember(state.minZoom, state.maxZoom) {
        CameraZoomScale.fromBounds(state.minZoom, state.maxZoom)
    }

    val squareMask = state.capabilities.aspectRatio &&
        state.settings.aspectRatio == "1:1" &&
        !state.mode.isVideo &&
        !state.isRecording

    VibeScreen {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(vibeTopExtraInsets()),
        ) {
        if (state.isRecording) {
            RecordingTopBar(
                top = topBarY,
                formatLabel = state.recordingFormatLabel,
                elapsedSeconds = state.recordingElapsedSeconds,
                paused = state.isRecordingPaused,
                stillsCount = state.recordingStillsCount,
            )
        } else {
            ViewfinderTopBar(
                top = topBarY,
                state = state,
                callbacks = callbacks,
            )
        }

        CameraFinder(
            top = finderY,
            showGrid = state.settings.gridLines,
            squareMask = squareMask,
            tiltDegrees = if (state.settings.framingHints) state.tiltDegrees else null,
            flashOverlaySeq = state.flashOverlaySeq,
            initialFocusXdp = state.initialFocusXdp,
            initialFocusYdp = state.initialFocusYdp,
            onTapToFocusPx = callbacks::onTapToFocusPx,
            viewfinderContent = viewfinderContent,
        ) {
            val statusNotice = resolveStatusNotice(state)
            if (statusNotice != null && !state.isRecording) {
                val hintShape = RoundedCornerShape(18.dp)
                val borderInset = cssBorderInset()
                val clickableModifier = if (state.permissionMissing) {
                    Modifier.vibeClickable(callbacks::onRequestPermission, label = statusNotice)
                } else {
                    Modifier
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp)
                        .height(36.dp)
                        .clip(hintShape)
                        .background(colors.background, hintShape)
                        .vibeOutline(hintShape)
                        .then(clickableModifier)
                        .padding(horizontal = 16.dp + borderInset)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    contentAlignment = Alignment.Center,
                ) {
                    VibeTextLine(
                        text = statusNotice,
                        style = type.cameraLabel,
                        color = if (state.isStorageFull) colors.accent else colors.content,
                    )
                }
            }
            if (state.countdownRemaining > 0 && !state.isRecording) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    contentAlignment = Alignment.Center,
                ) {
                    VibeText(state.countdownRemaining.toString(), type.cameraCountdown)
                }
            }
        }

        if (zoomScale != null) {
            CameraZoom(
                top = zoomY,
                zoomRatio = state.zoomRatio,
                scale = zoomScale,
                scaleWidthDp = state.zoomScaleWidthDp,
                onZoomChanged = callbacks::onZoomChanged,
            )
        }

        if (state.isRecording) {
            Box(
                modifier = Modifier
                    .offset(y = middleY)
                    .padding(horizontal = dimens.pageMargin)
                    .fillMaxWidth()
                    .height(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.recordingStatusLabel.isNotEmpty()) {
                    VibeText(
                        text = state.recordingStatusLabel,
                        style = type.cameraLabel,
                        alpha = VibeAlpha.Quiet,
                    )
                }
            }
        } else {
            ModeStrip(
                top = middleY,
                modes = state.supportedModes,
                activeMode = state.mode,
                onSelectMode = callbacks::onSelectMode,
            )
        }

        if (state.isRecording) {
            RecordingBottomActions(
                top = actionsY,
                paused = state.isRecordingPaused,
                canPause = state.capabilities.recordingPause,
                canSnapshot = state.capabilities.videoSnapshot,
                callbacks = callbacks,
            )
        } else {
            ViewfinderBottomActions(
                top = actionsY,
                state = state,
                callbacks = callbacks,
            )
        }
        }
    }
}

@Composable
private fun ViewfinderTopBar(
    top: Dp,
    state: CameraUiState,
    callbacks: CameraUiCallbacks,
) {
    val dimens = VibeTheme.dimens
    val type = VibeTheme.type
    val timerText = if (state.timerSeconds > 0) "${state.timerSeconds} s" else "Off"
    val lightKind = if (state.mode.isVideo) "Torch" else "Flash"

    Row(
        modifier = Modifier
            .offset(y = top)
            .padding(horizontal = dimens.pageMargin)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            icon = VibeIcons.ArrowLeft,
            contentDescription = "Home",
            onClick = callbacks::onClose,
            size = 44.dp,
            iconSize = 18.dp,
        )
        Spacer(Modifier.weight(1f))
        if (state.hasFlash) {
            PillButton(
                text = state.flashMode.label,
                onClick = callbacks::onCycleFlash,
                height = 44.dp,
                contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
                textStyle = type.cameraControl,
                icon = VibeIcons.Zap,
                iconSize = 18.dp,
                contentDescription = "$lightKind, ${state.flashMode.label}",
                iconGap = 6.dp,
            )
        }
        if (!state.mode.isVideo) {
            PillButton(
                text = timerText,
                onClick = callbacks::onCycleTimer,
                height = 44.dp,
                contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
                textStyle = type.cameraControl,
                icon = VibeIcons.Clock,
                iconSize = 18.dp,
                contentDescription = "Timer, $timerText",
                iconGap = 6.dp,
            )
            if (state.capabilities.aspectRatio) {
                PillButton(
                    text = state.settings.aspectRatio,
                    onClick = callbacks::onCycleAspectRatio,
                    height = 44.dp,
                    contentPadding = PaddingValues(start = 12.dp, end = 14.dp),
                    textStyle = type.cameraControl,
                    contentDescription = "Aspect ratio, ${state.settings.aspectRatio}",
                    iconGap = 6.dp,
                )
            }
        }
        if (state.showSettingsButton && !state.isLocked) {
            CircleIconButton(
                icon = VibeIcons.Gear,
                contentDescription = "Camera settings",
                onClick = callbacks::onOpenSettings,
                size = 44.dp,
                iconSize = 18.dp,
            )
        }
    }
}

@Composable
private fun RecordingTopBar(
    top: Dp,
    formatLabel: String,
    elapsedSeconds: Long,
    paused: Boolean,
    stillsCount: Int,
) {
    val dimens = VibeTheme.dimens
    val type = VibeTheme.type
    val time = CameraStorageEstimator.formatRecordingDuration(elapsedSeconds)
    val status = if (paused) "Paused · $time" else "Recording · $time"
    val stillsText = if (stillsCount == 1) "1 photo" else "$stillsCount photos"

    Row(
        modifier = Modifier
            .offset(y = top)
            .padding(horizontal = dimens.pageMargin)
            .fillMaxWidth()
            .height(44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeText(
            text = formatLabel,
            style = type.cameraLabel,
            alpha = VibeAlpha.Quiet,
            modifier = Modifier.width(92.dp),
        )

        val pillShape = RoundedCornerShape(20.dp)
        Row(
            modifier = Modifier
                .height(40.dp)
                .vibeOutline(pillShape)
                .padding(horizontal = 16.dp + cssBorderInset())
                .clearAndSetSemantics { contentDescription = status },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (paused) {
                VibeIcon(VibeIcons.Pause, 14.dp)
            } else {
                AccentDot(size = 8.dp)
            }
            VibeText(time, type.cameraRecordingTime)
        }

        Box(Modifier.width(92.dp), contentAlignment = Alignment.CenterEnd) {
            if (stillsCount > 0) {
                VibeText(
                    text = stillsText,
                    style = type.cameraLabel,
                    alpha = VibeAlpha.Quiet,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun ModeStrip(
    top: Dp,
    modes: List<CameraUiMode>,
    activeMode: CameraUiMode,
    onSelectMode: (CameraUiMode) -> Unit,
) {
    val arrangement = if (modes.size > 3) {
        Arrangement.SpaceBetween
    } else {
        Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
    }

    Row(
        modifier = Modifier
            .offset(y = top)
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .semantics { contentDescription = "Camera mode" },
        horizontalArrangement = arrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        modes.forEach { mode ->
            val active = mode == activeMode
            PillButton(
                text = mode.label,
                onClick = { onSelectMode(mode) },
                modifier = Modifier.semantics { selected = active },
                filled = active,
                bordered = false,
                height = 40.dp,
                contentPadding = PaddingValues(horizontal = 14.dp),
                textStyle = VibeTheme.type.cameraMode,
            )
        }
    }
}

@Composable
private fun ViewfinderBottomActions(
    top: Dp,
    state: CameraUiState,
    callbacks: CameraUiCallbacks,
) {
    val colors = VibeTheme.colors
    val borderInset = cssBorderInset()
    val thumbShape = RoundedCornerShape(16.dp)
    val innerThumbShape = RoundedCornerShape(16.dp - borderInset)
    val dotShift = 4.dp - borderInset
    val thumbLabel = if (state.sessionShotCount > 0) {
        "Last photo, ${state.sessionShotCount} new"
    } else {
        "Last photo"
    }
    val flipLabel = if (state.frontFacing) "Switch to back camera" else "Switch to front camera"
    val shutterLabel = when {
        state.permissionMissing -> "Allow Camera"
        state.mode.isVideo -> "Start recording"
        state.timerSeconds > 0 -> "${state.mode.shutterBaseLabel}, ${state.timerSeconds} second timer"
        else -> state.mode.shutterBaseLabel
    }
    val shutterEnabled = state.permissionMissing || (!state.isStorageFull && !state.isCapturing)

    CameraActions(top = top) {
        if (state.showThumbnail && !state.isLocked) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(colors.content.copy(alpha = VibeAlpha.Artwork), thumbShape)
                    .vibeOutline(thumbShape)
                    .vibeClickable(callbacks::onOpenPhotos, label = thumbLabel),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = state.latestThumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(borderInset)
                            .clip(innerThumbShape),
                    )
                } else {
                    VibeIcon(VibeIcons.Image, 20.dp)
                }
                if (state.sessionShotCount > 0) {
                    AccentDot(
                        size = 10.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = dotShift, y = -dotShift),
                    )
                }
            }
        } else {
            Spacer(Modifier.size(56.dp))
        }

        if (state.mode.isVideo && !state.permissionMissing) {
            CameraShutter(
                label = shutterLabel,
                onClick = callbacks::onPrimaryAction,
                enabled = shutterEnabled,
            ) {
                AccentDot(size = 22.dp)
            }
        } else {
            CameraShutter(
                label = shutterLabel,
                onClick = if (state.permissionMissing) {
                    callbacks::onRequestPermission
                } else {
                    callbacks::onPrimaryAction
                },
                enabled = shutterEnabled,
            )
        }

        if (state.canFlipCamera) {
            CircleIconButton(
                icon = VibeIcons.RotateCw,
                contentDescription = flipLabel,
                onClick = callbacks::onFlipCamera,
                size = 56.dp,
                iconSize = 22.dp,
            )
        } else {
            Spacer(Modifier.size(56.dp))
        }
    }
}

@Composable
private fun RecordingBottomActions(
    top: Dp,
    paused: Boolean,
    canPause: Boolean,
    canSnapshot: Boolean,
    callbacks: CameraUiCallbacks,
) {
    val colors = VibeTheme.colors
    val pauseLabel = if (paused) "Resume recording" else "Pause recording"

    CameraActions(top = top) {
        if (canPause) {
            CircleIconButton(
                icon = if (paused) VibeIcons.Play else VibeIcons.Pause,
                contentDescription = pauseLabel,
                onClick = callbacks::onToggleRecordingPause,
                size = 56.dp,
                iconSize = 22.dp,
            )
        } else {
            Spacer(Modifier.size(56.dp))
        }

        CameraShutter(
            label = "Stop recording",
            onClick = callbacks::onPrimaryAction,
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .background(colors.onContent, RoundedCornerShape(6.dp)),
            )
        }

        if (canSnapshot) {
            CircleIconButton(
                icon = VibeIcons.Camera,
                contentDescription = "Take a photo while recording",
                onClick = callbacks::onTakeVideoSnapshot,
                size = 56.dp,
                iconSize = 22.dp,
            )
        } else {
            Spacer(Modifier.size(56.dp))
        }
    }
}

private fun resolveStatusNotice(state: CameraUiState): String? = when {
    state.permissionMissing -> "Allow Camera to take photos"
    state.isStorageFull -> "${CameraStorageEstimator.NO_ROOM_LEFT} · Make room in Photos or Files"
    !state.statusError.isNullOrEmpty() -> state.statusError
    state.isLocked -> "Unlock to see the photos you take"
    else -> state.mode.hint
}
