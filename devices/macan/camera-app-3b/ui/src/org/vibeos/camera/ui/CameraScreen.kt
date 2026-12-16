/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.vibeos.camera.core.CameraStorageEstimator
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen

/**
 * Production RamsOS Camera screen inside [RamsScreen], hosting a live [SurfaceView]
 * viewfinder (compatible with both [org.vibeos.camera.HardwareBufferPresenter] for the
 * Oplus CameraUnit SDK and direct Surface output for [org.vibeos.camera.PlainCamera2Engine]).
 */
@Composable
fun CameraScreen(
    state: CameraUiState,
    callbacks: CameraUiCallbacks,
    onSurfaceReady: (SurfaceView) -> Unit,
    onSurfaceDestroyed: () -> Unit,
) {
    BackHandler(enabled = state.isRecording) {
        callbacks.onClose()
    }

    val isVideo = state.mode == CameraCaptureMode.Video

    RamsScreen {
        CameraContent(
            state = state,
            callbacks = callbacks,
            videoVeilAlpha = 1f,
            viewfinderContent = {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Rams.Paper),
                    contentAlignment = Alignment.Center,
                ) {
                    LiveCameraSurface(
                        modifier = if (isVideo) {
                            Modifier.fillMaxHeight().aspectRatio(9f / 16f)
                        } else {
                            Modifier.fillMaxSize()
                        },
                        onSurfaceReady = onSurfaceReady,
                        onSurfaceDestroyed = onSurfaceDestroyed,
                        onTapToFocus = callbacks::onTapToFocus,
                    )
                }
            },
        )
    }
}

/**
 * RamsOS Camera screen content matching `mockup/apps/Camera.kt` and `DESIGN-RULES.md`.
 * Usable inside [RamsScreen] (production) or [org.vibeos.rams.design.MockScreen] (RNG tests).
 */
@Composable
fun ColumnScope.CameraContent(
    state: CameraUiState,
    callbacks: CameraUiCallbacks = CameraUiCallbacks.NoOp,
    videoVeilAlpha: Float = 0.78f,
    viewfinderContent: @Composable BoxScope.() -> Unit = {
        Box(Modifier.fillMaxSize().background(Rams.LightTone))
    },
) {
    val isVideo = state.mode == CameraCaptureMode.Video

    Header(title = "Camera", onClose = { callbacks.onClose() })
    Spacer(Modifier.height(16.dp))

    // 3:4 viewfinder, margin to margin, square corners, zero controls drawn over the image.
    // In Video mode, Paper masks frame the centered 9:16 recording window without moving the box.
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clipToBounds()
            .semantics {
                contentDescription = if (isVideo) "Video viewfinder" else "Photo viewfinder"
            },
    ) {
        viewfinderContent()
        if (isVideo) {
            Canvas(Modifier.fillMaxSize()) {
                val frame = size.height * 9f / 16f
                val side = (size.width - frame) / 2f
                val veil = Rams.Paper.copy(alpha = videoVeilAlpha)
                drawRect(veil, Offset.Zero, Size(side, size.height))
                drawRect(veil, Offset(size.width - side, 0f), Size(side, size.height))
            }
        }
    }
    Spacer(Modifier.height(16.dp))

    if (state.isRecording) {
        RecordingNotice(elapsedSeconds = state.recordingElapsedSeconds)
    } else {
        ModeChoiceRow(
            isVideo = isVideo,
            canSwitchMode = state.canSwitchMode,
            onSelectMode = callbacks::onSelectMode,
        )
        Spacer(Modifier.height(8.dp))
        LensChoiceRow(
            lenses = state.lenses,
            selectedIndex = state.selectedLensIndex,
            onSelectLens = callbacks::onSelectLens,
        )
        val quietLine = resolveQuietLine(state)
        if (quietLine != null) {
            Spacer(Modifier.height(16.dp))
            Label(quietLine, size = 15.sp, color = Rams.QuietInk)
        }
    }

    Spacer(Modifier.weight(1f))

    val lightWord = if (isVideo) "Torch" else "Flash"
    val showPhotos = state.showPhotosButton && !state.isRecording && !state.isLocked
    PairRow(
        left = {
            if (state.light == CameraLightState.None) {
                Spacer(Modifier.width(Grid.Button))
            } else {
                LightButton(
                    text = lightWord,
                    on = state.light == CameraLightState.On,
                    modifier = Modifier.width(Grid.Button),
                    onClick = { callbacks.onToggleLight() },
                    role = Role.Switch,
                )
            }
        },
        right = {
            if (showPhotos) {
                HairlineButton(
                    text = "Photos",
                    onClick = { callbacks.onOpenPhotos() },
                    modifier = Modifier.width(Grid.Button),
                )
            }
        },
    )

    val primaryAct = when {
        state.permissionMissing -> "Allow"
        state.isRecording -> "Stop"
        isVideo -> "Record"
        else -> "Take photo"
    }
    val primaryDisabled =
        !state.permissionMissing && !state.isRecording && (state.isStorageFull || state.isCapturing)
    val counterText = when {
        state.permissionMissing -> ""
        state.isStorageFull -> CameraStorageEstimator.NO_ROOM_LEFT
        else -> state.storageCounter
    }

    Footer {
        if (counterText.isNotEmpty()) {
            Label(
                text = counterText,
                size = 15.sp,
                color = if (state.isStorageFull) Rams.Red else Rams.QuietInk,
                tabular = true,
            )
        }
        Spacer(Modifier.weight(1f))
        HairlineButton(
            text = primaryAct,
            onClick = {
                if (state.permissionMissing) {
                    callbacks.onRequestPermission()
                } else {
                    callbacks.onPrimaryAction()
                }
            },
            modifier = Modifier.width(Grid.Button),
            color = if (primaryDisabled) Rams.QuietInk else Rams.Ink,
            enabled = !primaryDisabled,
        )
    }
}

@Composable
private fun RecordingNotice(elapsedSeconds: Long) {
    Spacer(Modifier.height(4.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Grid.Text)) { Light(on = true) }
        Label(
            text = "Recording  ${CameraStorageEstimator.formatRecordingDuration(elapsedSeconds)}",
            size = 17.sp,
            tabular = true,
        )
    }
    Spacer(Modifier.height(4.dp))
    Label(
        text = "Close stops the recording and keeps it.",
        modifier = Modifier.padding(start = Grid.Text),
        size = 15.sp,
        color = Rams.QuietInk,
    )
}

@Composable
private fun ModeChoiceRow(
    isVideo: Boolean,
    canSwitchMode: Boolean,
    onSelectMode: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LightButton(
            text = "Photo",
            on = !isVideo,
            modifier = Modifier.weight(1f),
            onClick = { onSelectMode(false) },
            role = Role.RadioButton,
            enabled = canSwitchMode || !isVideo,
        )
        LightButton(
            text = "Video",
            on = isVideo,
            modifier = Modifier.weight(1f),
            onClick = { onSelectMode(true) },
            role = Role.RadioButton,
            enabled = canSwitchMode || isVideo,
        )
    }
}

@Composable
private fun LensChoiceRow(
    lenses: List<CameraLensOption>,
    selectedIndex: Int,
    onSelectLens: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lenses.forEachIndexed { index, lens ->
            LightButton(
                text = lens.label,
                on = index == selectedIndex,
                modifier = Modifier.weight(1f),
                onClick = { onSelectLens(index) },
                role = Role.RadioButton,
            )
        }
    }
}

private fun resolveQuietLine(state: CameraUiState): String? = when {
    state.permissionMissing -> "Allow Camera to take photos."
    state.isStorageFull -> "Make room in Photos or Files."
    state.isLocked -> "Unlock to see the photos you take."
    !state.statusError.isNullOrEmpty() -> state.statusError
    else -> null
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun LiveCameraSurface(
    modifier: Modifier = Modifier.fillMaxSize(),
    onSurfaceReady: (SurfaceView) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onTapToFocus: (Float, Float) -> Unit,
) {
    val latestReady by rememberUpdatedState(onSurfaceReady)
    val latestDestroyed by rememberUpdatedState(onSurfaceDestroyed)
    val latestTap by rememberUpdatedState(onTapToFocus)

    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        latestReady(this@apply)
                    }

                    override fun surfaceChanged(
                        holder: SurfaceHolder,
                        format: Int,
                        width: Int,
                        height: Int,
                    ) {
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        latestDestroyed()
                    }
                })
                setOnTouchListener { v, event ->
                    if (event.actionMasked == MotionEvent.ACTION_UP && v.width > 0 && v.height > 0) {
                        latestTap(event.x / v.width, event.y / v.height)
                    }
                    true
                }
            }
        },
    )

    DisposableEffect(Unit) {
        onDispose {
            latestDestroyed()
        }
    }
}
