/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import android.view.RoundedCorner
import android.view.View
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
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
 * Production screen frame: full-bleed [Vibe.Paper] surface, live [WindowInsets.statusBarsIgnoringVisibility]
 * and [WindowInsets.displayCutout] safety, 24 dp margins, optional [StatusLine] in the top band,
 * content column, and bottom clearance (>= 34 dp / navigation inset).
 */
@Suppress("DEPRECATION")
@Deprecated("Replaced by com.vibeos.ui.components.VibeScreen / ListScreen")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VibeLegacyScreen(
    modifier: Modifier = Modifier,
    status: StatusLineState? = null,
    onStatusClick: (() -> Unit)? = null,
    onCallClick: (() -> Unit)? = null,
    includeBottomClearance: Boolean = true,
    background: Color = Vibe.Paper,
    statusTextColor: Color = Vibe.Ink,
    statusQuietColor: Color = Vibe.QuietInk,
    statusTextShadow: Shadow? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val statusTopDp = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(density).toDp() }
    val cutoutTopDp = with(density) { cutout.getTop(density).toDp() }
    val navBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(density).toDp() }
    val cutoutLeftDp = with(density) { cutout.getLeft(density, layoutDirection).toDp() }
    val cutoutRightDp = with(density) { cutout.getRight(density, layoutDirection).toDp() }

    val liveTopInsetDp = max(statusTopDp, cutoutTopDp)
    val topBandHeight = if (liveTopInsetDp > 0.dp) liveTopInsetDp + Grid.HeaderTopGap else Grid.Top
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
 * Live status bar / top display cutout height in dp from AOSP
 * [WindowInsets.statusBarsIgnoringVisibility] and [WindowInsets.displayCutout].
 *
 * When a headless host test has not dispatched window insets (both are 0), falls back to the
 * platform `android:dimen/status_bar_height` resource
 * (`frameworks/base/core/res/res/values/dimens.xml:44`, default 24 dp or the active device overlay).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberStatusBarHeightDp(): Dp {
    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBarsIgnoringVisibility.getTop(density)
    val cutoutTopPx = WindowInsets.displayCutout.getTop(density)
    val insetPx = maxOf(statusTopPx, cutoutTopPx)
    if (insetPx > 0) {
        return with(density) { insetPx.toDp() }
    }
    val resources = LocalContext.current.resources
    val resId = remember(resources) {
        resources.getIdentifier("status_bar_height", "dimen", "android")
    }
    val resPx = if (resId != 0) resources.getDimensionPixelSize(resId) else 0
    return with(density) { resPx.toDp() }
}

/**
 * Reactively observes the live physical display corner radius in dp from AOSP
 * [android.view.WindowInsets.getRoundedCorner] / [android.view.Display.getRoundedCorner]
 * (`frameworks/base/core/java/android/view/RoundedCorner.java:48,93,136`,
 * `frameworks/base/core/java/android/view/WindowInsets.java:648`).
 *
 * Returns `0.dp` on displays without rounded corners or when window insets are not attached.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberDisplayCornerRadiusDp(
    position: Int = RoundedCorner.POSITION_TOP_LEFT,
): Dp {
    val view = LocalView.current
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBarsIgnoringVisibility.getTop(density)
    val cutoutTop = WindowInsets.displayCutout.getTop(density)

    fun readRadiusPx(): Int =
        view.rootWindowInsets?.getRoundedCorner(position)?.radius
            ?: view.display?.getRoundedCorner(position)?.radius
            ?: 0

    var radiusPx by remember(view, position) { mutableStateOf(readRadiusPx()) }

    DisposableEffect(view, position, statusTop, cutoutTop) {
        fun refresh() {
            radiusPx = readRadiusPx()
        }
        refresh()
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = refresh()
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
    return with(density) { radiusPx.toDp() }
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
 *  - Left half: tabular Medium 14 sp time + Regular 14 sp [Vibe.QuietInk] date (shortening through
 *    [StatusLineState.shortDateCandidates] under large font scale), or full connection notice
 *    ("Flight mode" / "No connection") taking priority over date (and time if space is tight).
 *  - Right half: empty when normal; "On a call  MM:SS" in [Vibe.Green] when a call continues,
 *    or "Battery N%" when <= 20% and not charging (in [Vibe.Red] when <= 10%).
 */
@Deprecated("Replaced by VibeOS v5 lock/panel headers")
@Composable
fun StatusLine(
    state: StatusLineState,
    modifier: Modifier = Modifier,
    bandHeight: Dp = rememberStatusBarHeightDp(),
    cutoutWidthDp: Dp? = null,
    onStatusClick: (() -> Unit)? = null,
    onCallClick: (() -> Unit)? = null,
    textColor: Color = Vibe.Ink,
    quietColor: Color = Vibe.QuietInk,
    textShadow: Shadow? = null,
) {
    val density = LocalDensity.current
    val liveCutoutRect = if (cutoutWidthDp == null) rememberTopDisplayCutoutRect() else null
    val gap = when {
        cutoutWidthDp != null -> if (cutoutWidthDp > 0.dp) cutoutWidthDp + Grid.CutoutClearance * 2 else 0.dp
        liveCutoutRect != null && !liveCutoutRect.isEmpty ->
            with(density) { liveCutoutRect.width().toDp() + Grid.CutoutClearance * 2 }
        else -> 0.dp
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
            .height(bandHeight)
    } else {
        modifier
            .fillMaxWidth()
            .height(bandHeight)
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
                        color = if (connection.colorArgb == VibeSpec.QUIET_INK) quietColor else Color(connection.colorArgb),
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
    textColor: Color = Vibe.Ink,
    quietColor: Color = Vibe.QuietInk,
    hairlineColor: Color = Vibe.Hairline,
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
