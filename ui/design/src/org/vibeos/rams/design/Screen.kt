/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp

/**
 * Structured state rendered by [StatusLine].
 * Silent when all is well: only connection failures, flight mode, battery <= 20% (not charging),
 * or an ongoing backgrounded call appear alongside time and date.
 */
@Immutable
data class StatusLineState(
    val time: String? = null,
    val date: String? = null,
    val shortDateCandidates: List<String> = listOfNotNull(date),
    val flightMode: Boolean = false,
    val online: Boolean = true,
    val batteryPercent: Int = 100,
    val charging: Boolean = true,
    val ongoingCallDuration: String? = null,
)

/**
 * Production RamsOS screen frame: full-bleed [Rams.Paper] surface, live [WindowInsets] and
 * [WindowInsets.displayCutout] safety, 24 dp margins, optional [StatusLine] in the top 59 dp band,
 * content column, and bottom clearance (>= 34 dp / navigation inset).
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeScreen / ListScreen")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RamsScreen(
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
    onStatusClick: (() -> Unit)? = null,
    onCallClick: (() -> Unit)? = null,
    includeBottomClearance: Boolean = true,
    background: Color = Rams.Paper,
    statusTextColor: Color = Rams.Ink,
    statusQuietColor: Color = Rams.QuietInk,
    statusTextShadow: Shadow? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val statusTopDp = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() }
    val navBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toDp() }
    val cutoutLeftDp = with(density) { cutout.getLeft(density, layoutDirection).toDp() }
    val cutoutRightDp = with(density) { cutout.getRight(density, layoutDirection).toDp() }

    val topBandHeight = max(Grid.Top, statusTopDp)
    val startPadding = max(Grid.Margin, cutoutLeftDp)
    val endPadding = max(Grid.Margin, cutoutRightDp)
    val bottomClearance = if (includeBottomClearance) max(Grid.Bottom, navBottomDp) else 0.dp

    Column(
        modifier
            .fillMaxSize()
            .then(if (background != Color.Transparent) Modifier.background(background) else Modifier)
            .padding(start = startPadding, end = endPadding),
    ) {
        Box(Modifier.fillMaxWidth().height(topBandHeight)) {
            if (status != null) {
                StatusLine(
                    state = status,
                    onStatusClick = onStatusClick,
                    onCallClick = onCallClick,
                    textColor = statusTextColor,
                    quietColor = statusQuietColor,
                    textShadow = statusTextShadow,
                )
            }
        }
        content()
        if (bottomClearance > 0.dp) {
            Spacer(Modifier.height(bottomClearance))
        }
    }
}

/**
 * Storybook & golden-test screen frame: exact 424 x 933 dp grid with optional [StatusLine]
 * and verified macan [Glass] occlusion overlay.
 */
@Deprecated("Replaced by com.vibeos.ui.components.VibeScreen")
@Composable
fun MockScreen(
    status: String? = null,
    call: String? = null,
    drawGlass: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(Rams.Paper).padding(horizontal = Grid.Margin)) {
            Box(Modifier.fillMaxWidth().height(Grid.Top)) {
                if (status != null) StatusLine(time = status, call = call)
            }
            content()
            Spacer(Modifier.height(Grid.Bottom))
        }
        if (drawGlass) Glass()
    }
}

/**
 * Mockup-only glass mask showing verified OnePlus 15R (macan) rounded corners (45 dp) and
 * centred camera hole (25.33 dp wide, centre at 23.5 dp) in black so nothing is ever drawn there.
 */
@Composable
fun Glass(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val r = Device.Corner.toPx()
        val outside = Path().apply { addRect(Rect(Offset.Zero, size)) }
        val screen = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r))) }
        drawPath(Path.combine(PathOperation.Difference, outside, screen), Rams.Glass)
        drawCircle(
            color = Rams.Glass,
            radius = Device.Hole.toPx() / 2f,
            center = Offset(size.width / 2f, Device.HoleCentre.toPx()),
        )
    }
}

/**
 * Reactively observes the current view's top display cutout bounding rect across attach,
 * window-insets dispatch, rotation, and layout changes without clobbering Compose's internal
 * `OnApplyWindowInsetsListener`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberTopDisplayCutoutRect(): android.graphics.Rect? {
    val view = LocalView.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val insetTop = cutout.getTop(density)
    val insetLeft = cutout.getLeft(density, layoutDirection)
    val insetRight = cutout.getRight(density, layoutDirection)

    var topRect by remember(view) {
        mutableStateOf(
            view.rootWindowInsets?.displayCutout?.boundingRectTop
                ?.takeIf { !it.isEmpty }
                ?.let { android.graphics.Rect(it) },
        )
    }

    DisposableEffect(view, insetTop, insetLeft, insetRight) {
        fun refresh() {
            val rect = view.rootWindowInsets?.displayCutout?.boundingRectTop
            topRect = if (rect != null && !rect.isEmpty) android.graphics.Rect(rect) else null
        }
        refresh()
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                refresh()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            refresh()
        }
        view.addOnAttachStateChangeListener(attachListener)
        view.addOnLayoutChangeListener(layoutListener)
        onDispose {
            view.removeOnAttachStateChangeListener(attachListener)
            view.removeOnLayoutChangeListener(layoutListener)
        }
    }
    return topRect
}

/**
 * Live / structured one-line status bar flanking the camera punch-hole:
 *  - Left half: tabular Medium 14 sp time + Regular 14 sp [Rams.QuietInk] date (shortening through
 *    [StatusLineState.shortDateCandidates] under large font scale), or full connection notice
 *    ("Flight mode" / "No connection") taking priority over date (and time if space is tight).
 *  - Right half: empty when normal; "On a call  MM:SS" in [Rams.Green] when a call continues,
 *    or "Battery N%" when <= 20% and not charging (in [Rams.Red] when <= 10%).
 */
@Deprecated("Replaced by VibeOS v5 lock/panel headers")
@Composable
fun StatusLine(
    state: StatusLineState,
    modifier: Modifier = Modifier,
    cutoutWidthDp: Dp? = null,
    onStatusClick: (() -> Unit)? = null,
    onCallClick: (() -> Unit)? = null,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    textShadow: Shadow? = null,
) {
    val density = LocalDensity.current
    val liveCutoutRect = if (cutoutWidthDp == null) rememberTopDisplayCutoutRect() else null
    val gap = when {
        cutoutWidthDp != null -> cutoutWidthDp + Device.HoleClearance * 2
        liveCutoutRect != null && !liveCutoutRect.isEmpty ->
            with(density) { liveCutoutRect.width().toDp() + Device.HoleClearance * 2 }
        else -> Device.Hole + Device.HoleClearance * 2
    }

    val connection = StatusLineSpec.connectionNotice(state.flightMode, state.online)
    val right = StatusLineSpec.rightNotice(
        batteryPercent = state.batteryPercent,
        charging = state.charging,
        ongoingCallDuration = state.ongoingCallDuration,
    )

    val hasCallTarget = right != null && !state.ongoingCallDuration.isNullOrEmpty() && onCallClick != null

    val clickModifier = if (onStatusClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClickLabel = "Open Controls",
        ) { onStatusClick() }
    } else {
        Modifier
    }

    // When a clickable "Return to call" target sits on the right, keep click +
    // mergeDescendants on the left status container only so TalkBack can focus
    // and activate "Return to call" independently instead of absorbing it.
    val rowModifier = if (hasCallTarget) {
        modifier
            .fillMaxWidth()
            .height(Device.HoleCentre * 2)
    } else {
        modifier
            .fillMaxWidth()
            .height(Device.HoleCentre * 2)
            .then(clickModifier)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    }

    Row(
        rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val leftModifier = if (hasCallTarget) {
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(clickModifier)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
        } else {
            Modifier.weight(1f)
        }
        BoxWithConstraints(leftModifier, contentAlignment = Alignment.CenterStart) {
            val measurer = rememberTextMeasurer()
            fun measurePx(text: String, weight: FontWeight = FontWeight.Normal): Int =
                measurer.measure(
                    text = text,
                    style = TextStyle(fontSize = 14.sp, fontWeight = weight, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    density = density,
                ).size.width

            val showTime = !state.time.isNullOrEmpty()
            val spacingPx = with(density) { 10.dp.roundToPx() }
            val timeWidth = if (showTime) measurePx(state.time!!, FontWeight.Medium) + spacingPx else 0
            val remainingPx = (constraints.maxWidth - timeWidth).coerceAtLeast(0)
            val timeFits = connection == null || remainingPx >= measurePx(connection.text)

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showTime && timeFits) {
                    Label(
                        text = state.time!!,
                        size = 14.sp,
                        color = textColor,
                        weight = FontWeight.Medium,
                        tabular = true,
                        maxLines = 1,
                        shadow = textShadow,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                when {
                    connection != null -> Label(
                        text = connection.text,
                        size = 14.sp,
                        color = if (connection.colorArgb == RamsSpec.QUIET_INK) quietColor else Color(connection.colorArgb),
                        maxLines = 1,
                        ellipsis = true,
                        shadow = textShadow,
                    )
                    showTime -> {
                        val candidates = if (state.shortDateCandidates.isNotEmpty()) {
                            state.shortDateCandidates
                        } else {
                            listOfNotNull(state.date)
                        }
                        val fittingDate = candidates.firstOrNull { measurePx(it) <= remainingPx }
                        if (fittingDate != null) {
                            Label(
                                text = fittingDate,
                                size = 14.sp,
                                color = quietColor,
                                tabular = true,
                                maxLines = 1,
                                shadow = textShadow,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(gap))
        Row(
            Modifier.weight(1f).fillMaxHeight(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (right != null) {
                if (hasCallTarget) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Return to call",
                            ) { onCallClick!!() }
                            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Label(
                            text = right.text,
                            size = 14.sp,
                            weight = if (right.mediumWeight) FontWeight.Medium else FontWeight.Normal,
                            color = Color(right.colorArgb),
                            tabular = true,
                            maxLines = 1,
                            ellipsis = true,
                        )
                    }
                } else {
                    Label(
                        text = right.text,
                        size = 14.sp,
                        weight = if (right.mediumWeight) FontWeight.Medium else FontWeight.Normal,
                        color = Color(right.colorArgb),
                        tabular = true,
                        maxLines = 1,
                        ellipsis = true,
                    )
                }
            }
        }
    }
}

/**
 * Static preview overload of [StatusLine] matching `mockup/Parts.kt` (`StatusLine(time, call)`).
 */
@Deprecated("Replaced by VibeOS v5 lock/panel headers")
@Composable
fun StatusLine(
    time: String,
    modifier: Modifier = Modifier,
    date: String = "Sun 13 Dec",
    call: String? = null,
) {
    Row(
        modifier.fillMaxWidth().height(Device.HoleCentre * 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Label(time, size = 14.sp, weight = FontWeight.Medium, tabular = true, maxLines = 1)
            Spacer(Modifier.width(10.dp))
            Label(date, size = 14.sp, color = Rams.QuietInk, maxLines = 1)
        }
        Spacer(Modifier.width(Device.Hole + Device.HoleClearance * 2))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            if (call != null) {
                Label(
                    text = "On a call  $call",
                    size = 14.sp,
                    weight = FontWeight.Medium,
                    color = Rams.Green,
                    tabular = true,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The large clock face shared identically by Home and Lock (and echoed by the ringing alarm):
 * quiet date, Light 88 sp tabular clock shifted -4 dp left so its ink meets the margin,
 * optional "Next" calendar commitment (absent when null — nothing is invented), and hairline.
 */
@Deprecated("Replaced by VibeOS v5 lock/home clock composables")
@Composable
fun Face(
    time: String,
    modifier: Modifier = Modifier,
    date: String = "Sunday 13 December",
    nextEvent: String? = "Mon 09:30  Design review",
    showHairline: Boolean = true,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    hairlineColor: Color = Rams.Hairline,
    textShadow: Shadow? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Label(date, size = 15.sp, color = quietColor, shadow = textShadow)
        Label(
            text = time,
            modifier = Modifier
                .offset(x = (-4).dp)
                .semantics { contentDescription = "Time $time" },
            size = 88.sp,
            color = textColor,
            weight = FontWeight.Light,
            tabular = true,
            shadow = textShadow,
        )
        if (nextEvent != null) {
            Spacer(Modifier.height(8.dp))
            Row {
                Label("Next", Modifier.width(Grid.Text), size = 15.sp, color = quietColor, shadow = textShadow)
                Label(nextEvent, size = 15.sp, color = textColor, tabular = true, shadow = textShadow)
            }
        }
        Spacer(Modifier.height(24.dp))
        if (showHairline) Hairline(color = hairlineColor)
    }
}
