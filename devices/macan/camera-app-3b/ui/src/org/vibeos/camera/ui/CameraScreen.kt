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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.snapBorderWidth
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import org.vibeos.camera.core.CameraStorageEstimator

/** Bottom inset matching PanelDialog (clears macan's 24 dp gesture bar by 16 dp). */
private val CameraBottomPadding = 40.dp

private val RecordingTitleStyle = vibeTextStyle(
    size = 19.sp,
    weight = FontWeight.Light,
    lineHeight = 24.sp,
    tabularNumbers = true,
)

private val CounterTextStyle = vibeTextStyle(
    size = 15.sp,
    weight = FontWeight.Light,
    lineHeight = 20.sp,
    tabularNumbers = true,
)

/**
 * Production VibeOS v5 Camera screen inside [VibeTheme], hosting a live [SurfaceView]
 * viewfinder rendered by [org.vibeos.camera.HardwareBufferPresenter] on the stock
 * Oplus CameraUnit SDK / APS pipeline.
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

    VibeTheme {
        val bg = VibeTheme.colors.background
        CameraContent(
            state = state,
            callbacks = callbacks,
            videoVeilAlpha = 1f,
            viewfinderContent = {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(bg),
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
 * VibeOS v5 Camera screen content following the closest v5 mockup patterns:
 * - [ScreenHeader] with `HeaderNav.close` (main-screen header pattern)
 * - `3:4` framed rectangular viewfinder with `VibeTheme.colors.line` border (`PhotoView`)
 * - `60 dp` outlined `SegmentedTabs`-style mode selector (`Photo` / `Video`)
 * - `48 dp` `Chip`/`PillButton` physical lens selector (`Main` / `Wide` / `Front`)
 * - Outlined toggle pill with orange [AccentDot] (`Flash` / `Torch`, `VibeSwitch`/`CallToggle` pattern)
 * - Outlined `Photos` pill and filled cream / orange-stop primary `PillButton` (`PanelDialog`/`PhoneVideoCall`)
 *
 * Usable inside [CameraScreen] (production) or [VibeTheme] in Robolectric screenshot/flow tests.
 */
@Composable
fun CameraContent(
    state: CameraUiState,
    callbacks: CameraUiCallbacks = CameraUiCallbacks.NoOp,
    videoVeilAlpha: Float = 0.78f,
    viewfinderContent: @Composable BoxScope.() -> Unit = {
        Box(
            Modifier
                .fillMaxSize()
                .background(VibeTheme.colors.content.copy(alpha = VibeAlpha.Tint)),
        )
    },
) {
    val isVideo = state.mode == CameraCaptureMode.Video
    val d = VibeTheme.dimens
    val colors = VibeTheme.colors

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = CameraBottomPadding),
        ) {
            ScreenHeader(
                title = "Camera",
                nav = HeaderNav.close(onClick = { callbacks.onClose() }),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = d.pageMargin),
            ) {
                // 3:4 viewfinder, margin to margin, square corners, zero controls over the image.
                // In Video mode, black side veils + quiet hairline edges frame the centered 9:16
                // recording window without moving the box.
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
                    Canvas(Modifier.fillMaxSize()) {
                        if (isVideo) {
                            val frame = size.height * 9f / 16f
                            val side = (size.width - frame) / 2f
                            val veil = colors.background.copy(alpha = videoVeilAlpha)
                            drawRect(veil, Offset.Zero, Size(side, size.height))
                            drawRect(veil, Offset(size.width - side, 0f), Size(side, size.height))
                            val guideW = d.divider.toPx()
                            drawLine(
                                color = colors.line,
                                start = Offset(side, 0f),
                                end = Offset(side, size.height),
                                strokeWidth = guideW,
                            )
                            drawLine(
                                color = colors.line,
                                start = Offset(size.width - side, 0f),
                                end = Offset(size.width - side, size.height),
                                strokeWidth = guideW,
                            )
                        }
                        val strokeW = snapBorderWidth(d.outline.toPx())
                        val half = strokeW / 2f
                        drawRect(
                            color = colors.line,
                            topLeft = Offset(half, half),
                            size = Size(size.width - strokeW, size.height - strokeW),
                            style = Stroke(strokeW),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (state.isRecording) {
                    RecordingNotice(elapsedSeconds = state.recordingElapsedSeconds)
                } else {
                    ModeSegmentedRow(
                        isVideo = isVideo,
                        canSwitchMode = state.canSwitchMode,
                        onSelectMode = callbacks::onSelectMode,
                    )
                    if (state.lenses.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LensChoiceRow(
                            lenses = state.lenses,
                            selectedIndex = state.selectedLensIndex,
                            onSelectLens = callbacks::onSelectLens,
                        )
                    }
                    val quietLine = resolveQuietLine(state)
                    if (quietLine != null) {
                        Spacer(Modifier.height(10.dp))
                        VibeText(
                            text = quietLine,
                            style = VibeTheme.type.supporting,
                            alpha = VibeAlpha.Muted,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // Secondary action row: Flash / Torch toggle at left, Photos at right.
                // Empty weight(1f) spacer preserves slot stability when the lens has no light.
                val lightWord = if (isVideo) "Torch" else "Flash"
                val showPhotos = state.showPhotosButton && !state.isRecording && !state.isLocked
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(d.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.light == CameraLightState.None) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        LightTogglePill(
                            text = lightWord,
                            on = state.light == CameraLightState.On,
                            onClick = { callbacks.onToggleLight() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (showPhotos) {
                        PillButton(
                            text = "Photos",
                            onClick = { callbacks.onOpenPhotos() },
                            modifier = Modifier.weight(1f),
                            filled = false,
                            height = d.button,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            icon = VibeIcons.Image,
                            iconSize = 18.dp,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(d.gap))

                // Footer row: live storage counter at left, primary capture/stop action at right.
                val primaryAct = when {
                    state.permissionMissing -> "Allow"
                    state.isRecording -> "Stop"
                    isVideo -> "Record"
                    else -> "Take photo"
                }
                val primaryDisabled = !state.permissionMissing &&
                    !state.isRecording &&
                    (state.isStorageFull || state.isCapturing)
                val counterText = when {
                    state.permissionMissing -> ""
                    state.isStorageFull -> CameraStorageEstimator.NO_ROOM_LEFT
                    else -> state.storageCounter
                }
                val primaryIcon: ImageVector? = when {
                    state.permissionMissing || state.isRecording -> null
                    isVideo -> VibeIcons.Video
                    else -> VibeIcons.Camera
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(d.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (counterText.isNotEmpty()) {
                            VibeTextLine(
                                text = counterText,
                                style = CounterTextStyle,
                                color = if (state.isStorageFull) colors.accent else colors.content,
                                alpha = if (state.isStorageFull) 1f else VibeAlpha.Muted,
                            )
                        }
                    }
                    PrimaryActionPill(
                        text = primaryAct,
                        icon = primaryIcon,
                        isStop = state.isRecording,
                        disabled = primaryDisabled,
                        onClick = {
                            if (state.permissionMissing) {
                                callbacks.onRequestPermission()
                            } else {
                                callbacks.onPrimaryAction()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingNotice(elapsedSeconds: Long) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentDot(size = 10.dp)
            VibeText(
                text = "Recording  ${CameraStorageEstimator.formatRecordingDuration(elapsedSeconds)}",
                style = RecordingTitleStyle,
            )
        }
        VibeText(
            text = "Close stops the recording and keeps it.",
            style = VibeTheme.type.supporting,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(start = 20.dp),
        )
    }
}

/**
 * Mode selector following `SegmentedTabs` (`Controls.kt:91-125`): a `60 dp` outlined capsule
 * housing `48 dp` equal-width pills; the active mode fills cream with black ink.
 */
@Composable
private fun ModeSegmentedRow(
    isVideo: Boolean,
    canSwitchMode: Boolean,
    onSelectMode: (Boolean) -> Unit,
) {
    val outerShape = RoundedCornerShape(30.dp)
    val innerShape = RoundedCornerShape(24.dp)
    val tabTextStyle = VibeTheme.type.bodySmall.copy(lineHeight = TextStyle.Default.lineHeight)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .vibeOutline(outerShape)
            // CSS border-box: 1.5 border + 4.5 padding = 6 dp, leaving 48 dp inner touch targets.
            .padding(6.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeSegmentItem(
            label = "Photo",
            selected = !isVideo,
            enabled = canSwitchMode || !isVideo,
            shape = innerShape,
            textStyle = tabTextStyle,
            onClick = { onSelectMode(false) },
            modifier = Modifier.weight(1f),
        )
        ModeSegmentItem(
            label = "Video",
            selected = isVideo,
            enabled = canSwitchMode || isVideo,
            shape = innerShape,
            textStyle = tabTextStyle,
            onClick = { onSelectMode(true) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeSegmentItem(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    shape: RoundedCornerShape,
    textStyle: TextStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(colors.content) else Modifier)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(
            text = label,
            style = textStyle,
            color = if (selected) colors.onContent else colors.content,
            alpha = if (enabled) 1f else VibeAlpha.Line,
        )
    }
}

/**
 * Physical lens selector (`Main` / `Wide` / `Front`) following `Chip` / `PillButton`
 * (`Buttons.kt:191-242`) at full `48 dp` touch height.
 */
@Composable
private fun LensChoiceRow(
    lenses: List<CameraLensOption>,
    selectedIndex: Int,
    onSelectLens: (Int) -> Unit,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(24.dp)
    val labelStyle = VibeTheme.type.bodySmall.copy(lineHeight = TextStyle.Default.lineHeight)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lenses.forEachIndexed { index, lens ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(VibeTheme.dimens.button)
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier.background(colors.content)
                        } else {
                            Modifier.vibeOutline(shape)
                        },
                    )
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { onSelectLens(index) },
                    )
                    .padding(cssBorderInset()),
                contentAlignment = Alignment.Center,
            ) {
                VibeTextLine(
                    text = lens.label,
                    style = labelStyle,
                    color = if (selected) colors.onContent else colors.content,
                )
            }
        }
    }
}

/**
 * Flash / Torch toggle pill following `VibeSwitch` (`Controls.kt:38-62`) and `CallToggle`
 * (`PhoneVideoCallScreen.kt:181-197`): outlined cream pill, with the orange [AccentDot]
 * when strictly On (never Auto).
 */
@Composable
private fun LightTogglePill(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .height(VibeTheme.dimens.button)
            .clip(shape)
            .vibeOutline(shape)
            .toggleable(
                value = on,
                role = Role.Switch,
                onValueChange = { onClick() },
            )
            .padding(cssBorderInset())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(VibeIcons.Flashlight, 18.dp)
        VibeTextLine(text, VibeTheme.type.label)
        if (on) {
            AccentDot(size = 8.dp)
        }
    }
}

/**
 * Primary shutter/record/stop/allow action pill:
 * - Enabled photo/video/allow: filled cream pill with black ink (`PanelDialog` "Done" pattern).
 * - Active recording "Stop": filled orange accent pill with black ink (`PhoneVideoCall` End pattern).
 * - Disabled (full storage or capturing): quiet `colors.line` outline at [VibeAlpha.Placeholder].
 */
@Composable
private fun PrimaryActionPill(
    text: String,
    icon: ImageVector?,
    isStop: Boolean,
    disabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(24.dp)
    val borderWidth = cssBorderInset()
    val containerModifier = when {
        disabled -> Modifier.border(borderWidth, colors.line, shape)
        isStop -> Modifier.background(colors.accent, shape)
        else -> Modifier.background(colors.content, shape)
    }
    val ink = if (disabled) colors.content else colors.onContent

    Row(
        modifier = modifier
            .height(VibeTheme.dimens.button)
            .clip(shape)
            .then(containerModifier)
            .clickable(
                enabled = !disabled,
                role = Role.Button,
                onClick = onClick,
            )
            .then(if (disabled) Modifier.padding(borderWidth) else Modifier)
            .padding(horizontal = 16.dp)
            .alpha(if (disabled) VibeAlpha.Placeholder else 1f),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isStop) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(ink, RoundedCornerShape(2.dp)),
            )
        } else if (icon != null) {
            VibeIcon(icon, 18.dp, tint = ink)
        }
        VibeTextLine(text, VibeTheme.type.label, color = ink)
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
