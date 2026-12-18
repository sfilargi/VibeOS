/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera.ui

import android.animation.ValueAnimator
import android.graphics.Outline
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vibeos.ui.components.KnobDisc
import com.vibeos.ui.components.ScaleSlider
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.dashedCircleOutline
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val FocusRadiusDp = 36
internal val FinderWidth = 388.dp
internal val FinderHeight = 517.dp
internal val FinderRadius = 28.dp

/**
 * Shared v5.1 rounded viewfinder box (`388 x 517 dp`, centered horizontally matching
 * `left: calc(50% - 194px)` in `CameraPhoto.dc.html` and `CameraVideo.dc.html`).
 *
 * Hosts either [LiveCameraSurface] in production or [MockupFinderScene] in Robolectric tests,
 * keeping a single persistent SurfaceView across Photo/Video/Recording state transitions.
 */
@Composable
internal fun BoxScope.CameraFinder(
    top: Dp,
    showGrid: Boolean,
    squareMask: Boolean,
    tiltDegrees: Float?,
    flashOverlaySeq: Int,
    initialFocusXdp: Int?,
    initialFocusYdp: Int?,
    onTapToFocus: (Float, Float) -> Unit,
    viewfinderContent: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val colors = VibeTheme.colors
    val borderInset = cssBorderInset()
    val shape = RoundedCornerShape(FinderRadius)
    val innerRadius = FinderRadius - borderInset

    var focusX by remember(initialFocusXdp) { mutableStateOf(initialFocusXdp) }
    var focusY by remember(initialFocusYdp) { mutableStateOf(initialFocusYdp) }
    var focusTapSeq by remember { mutableIntStateOf(0) }

    // Auto-clear transient live tap-to-focus ring after 2 s; keep persistent test-seeded ring.
    LaunchedEffect(focusTapSeq) {
        if (focusTapSeq > 0 && initialFocusXdp == null) {
            delay(2000)
            focusX = null
            focusY = null
        }
    }

    var flashing by remember { mutableStateOf(false) }
    LaunchedEffect(flashOverlaySeq) {
        if (flashOverlaySeq > 0 && ValueAnimator.areAnimatorsEnabled()) {
            flashing = true
            delay(120)
            flashing = false
        }
    }

    val latestTap by rememberUpdatedState(onTapToFocus)

    Box(
        Modifier
            .align(Alignment.TopCenter)
            .offset(y = top)
            .size(FinderWidth, FinderHeight)
            .clip(shape)
            .background(colors.content.copy(alpha = VibeAlpha.ViewfinderSurface))
            .vibeOutline(shape)
            .padding(borderInset)
            .clip(RoundedCornerShape(innerRadius)),
    ) {
        viewfinderContent()

        Canvas(Modifier.matchParentSize()) {
            if (showGrid) {
                val gridColor = colors.content.copy(alpha = VibeAlpha.ViewfinderGrid)
                for (third in listOf(0.33333f, 0.66666f)) {
                    drawRect(gridColor, Offset(size.width * third, 0f), Size(1.dp.toPx(), size.height))
                    drawRect(gridColor, Offset(0f, size.height * third), Size(size.width, 1.dp.toPx()))
                }
            }
            if (squareMask) {
                val mask = colors.background.copy(alpha = VibeAlpha.ViewfinderOverlay)
                val bandHeight = 64.dp.toPx()
                drawRect(mask, size = Size(size.width, bandHeight))
                drawRect(mask, Offset(0f, size.height - bandHeight), Size(size.width, bandHeight))
            }
            if (tiltDegrees != null && abs(tiltDegrees) <= 45f) {
                val isLevel = abs(tiltDegrees) <= 1.5f
                val lineColor = if (isLevel) {
                    colors.accent
                } else {
                    colors.content.copy(alpha = VibeAlpha.Muted)
                }
                val halfLen = 48.dp.toPx()
                val strokeW = 1.5.dp.toPx()
                rotate(degrees = -tiltDegrees, pivot = center) {
                    drawLine(
                        color = lineColor,
                        start = Offset(center.x - halfLen, center.y),
                        end = Offset(center.x + halfLen, center.y),
                        strokeWidth = strokeW,
                    )
                }
            }
        }

        val fx = focusX
        val fy = focusY
        if (fx != null && fy != null) {
            Box(
                Modifier
                    .offset(x = fx.dp, y = fy.dp)
                    .size((FocusRadiusDp * 2).dp)
                    .dashedCircleOutline(),
            )
        }

        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    detectTapGestures { position ->
                        focusX = (position.x / density).roundToInt() - FocusRadiusDp
                        focusY = (position.y / density).roundToInt() - FocusRadiusDp
                        focusTapSeq++
                        if (size.width > 0 && size.height > 0) {
                            latestTap(
                                (position.x / size.width).coerceIn(0f, 1f),
                                (position.y / size.height).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
                .semantics {
                    contentDescription = "Tap to focus"
                    role = Role.Button
                    onClick {
                        focusX = (FinderWidth / 2 - borderInset).value.roundToInt() - FocusRadiusDp
                        focusY = (FinderHeight / 2 - borderInset).value.roundToInt() - FocusRadiusDp
                        focusTapSeq++
                        latestTap(0.5f, 0.5f)
                        true
                    }
                }
                .onKeyEvent { event ->
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                            if (event.type == KeyEventType.KeyUp) {
                                focusX = (FinderWidth / 2 - borderInset).value.roundToInt() - FocusRadiusDp
                                focusY = (FinderHeight / 2 - borderInset).value.roundToInt() - FocusRadiusDp
                                focusTapSeq++
                                latestTap(0.5f, 0.5f)
                            }
                            true
                        }
                        else -> false
                    }
                }
                .focusable(),
        )

        overlay()

        if (flashing) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(colors.content.copy(alpha = VibeAlpha.ViewfinderOverlay)),
            )
        }
    }
}

/**
 * Live hardware [SurfaceView] clipped via [ViewOutlineProvider] to the viewfinder's inner rounded
 * corner radius so SurfaceFlinger hardware preview layers respect the v5.1 rounded frame.
 */
@Composable
internal fun LiveCameraSurface(
    onSurfaceReady: (SurfaceView) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val latestReady by rememberUpdatedState(onSurfaceReady)
    val latestDestroyed by rememberUpdatedState(onSurfaceDestroyed)
    val cornerRadiusPx = with(LocalDensity.current) { (FinderRadius - cssBorderInset()).toPx() }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceView(context).apply {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                    }
                }
                clipToOutline = true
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
            }
        },
    )

    DisposableEffect(Unit) {
        onDispose {
            latestDestroyed()
        }
    }
}

/**
 * Handover v5.1 vector viewfinder scene (`CameraParts.kt:190-244`) exposed for Robolectric
 * screenshot scoring against `CameraPhoto.dc.html` and `CameraVideo.dc.html`.
 */
@Composable
fun MockupFinderScene(front: Boolean = false, zoom: Float = 1f) {
    val ink = VibeTheme.colors.content
    val strokeWidth = VibeTheme.dimens.outline
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val upperHill = Path().apply {
                moveTo(0f, 352f)
                cubicTo(70f, 300f, 150f, 304f, 214f, 338f)
                cubicTo(278f, 372f, 330f, 318f, 388f, 290f)
                lineTo(388f, 517f)
                lineTo(0f, 517f)
                close()
            }
            val lowerHill = Path().apply {
                moveTo(0f, 420f)
                cubicTo(90f, 384f, 190f, 400f, 260f, 430f)
                cubicTo(330f, 460f, 360f, 420f, 388f, 404f)
                lineTo(388f, 517f)
                lineTo(0f, 517f)
                close()
            }
            val shoulders = Path().apply {
                moveTo(54f, 517f)
                cubicTo(60f, 400f, 120f, 330f, 194f, 330f)
                cubicTo(268f, 330f, 328f, 400f, 334f, 517f)
                close()
            }
            val stroke = Stroke(strokeWidth.value)
            val fill = ink.copy(alpha = VibeAlpha.KeyCap)
            val foreground = ink.copy(alpha = VibeAlpha.ViewfinderForeground)
            onDrawBehind {
                // Apply CSS zoom about the inner box's centre, then draw the SVG in CSS px.
                scale(zoom, zoom, pivot = center) {
                    scale(density, density, pivot = Offset.Zero) {
                        clipRect(right = FinderWidth.value, bottom = FinderHeight.value) {
                            if (front) {
                                val head = Offset(194f, 210f)
                                drawCircle(fill, 74f, head)
                                drawCircle(ink, 74f, head, style = stroke)
                                drawPath(shoulders, fill)
                                drawPath(shoulders, ink, style = stroke)
                            } else {
                                drawCircle(ink, 34f, Offset(282f, 164f), style = stroke)
                                drawPath(upperHill, fill)
                                drawPath(upperHill, ink, style = stroke)
                                drawPath(lowerHill, foreground)
                                drawPath(lowerHill, ink, style = stroke)
                            }
                        }
                    }
                }
            }
        },
    )
}

/** v5.1 zoom ruler wired to [CameraZoomScale] and [ScaleSlider]. */
@Composable
internal fun CameraZoom(
    top: Dp,
    zoomRatio: Float,
    scale: CameraZoomScale,
    scaleWidthDp: Float?,
    onZoomChanged: (Float) -> Unit,
) {
    val sliderPos = scale.zoomToSlider(zoomRatio)
    ScaleSlider(
        value = sliderPos,
        onValueChange = { pos -> onZoomChanged(scale.sliderToZoom(pos)) },
        labels = scale.labels,
        contentDescription = "Zoom",
        valueText = String.format(Locale.ROOT, "%.1f×", zoomRatio),
        modifier = Modifier
            .offset(y = top)
            .padding(horizontal = VibeTheme.dimens.pageMargin),
        valueRange = scale.sliderRange,
        step = 0.1f,
        labelWidth = 32.dp,
        labelStyle = VibeTheme.type.cameraZoom,
        tickIntervals = 16,
        scaleWidth = scaleWidthDp?.dp,
        roundTickPositions = false,
        keyboardEnabled = true,
    )
}

@Composable
internal fun CameraActions(
    top: Dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .offset(y = top)
            .padding(horizontal = 40.dp)
            .fillMaxWidth()
            .height(84.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun CameraShutter(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        Modifier
            .size(84.dp)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else VibeAlpha.Placeholder)
            .vibeClickable(if (enabled) onClick else null, label = label),
        contentAlignment = Alignment.Center,
    ) {
        KnobDisc(84.dp)
        content()
    }
}
