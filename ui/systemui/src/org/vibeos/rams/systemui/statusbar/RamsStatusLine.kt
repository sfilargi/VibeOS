/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.statusbar

import android.content.Context
import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.rams.design.Device
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsSpec
import org.vibeos.rams.design.rememberTopDisplayCutoutRect

/** Semantics test tags for [RamsStatusLine] instrumentation and host Robolectric tests. */
object RamsStatusLineTags {
    const val ROOT = "rams_status_line_root"
    const val CONTROLS_TARGET = "rams_status_line_controls"
    const val CALL_TARGET = "rams_status_line_call"
}

/**
 * RamsOS SystemUI status line (`StatusBarRoot` replacement).
 *
 * Replaces stock Android status bar icons across the OS with two calm text halves
 * flanking the top camera punch-hole (`displayCutout.boundingRectTop` + 8 dp clearance
 * each side, 24 dp horizontal margins):
 *
 * - **Left half:** `14 sp` Medium tabular time (`20:10`) + `14 sp` Regular [Rams.QuietInk]
 *   date (`Sun 13 Dec`, auto-shortening to `13 Dec` -> `13` under `font_scale = 1.3`),
 *   replaced by [Rams.Ink] `"Flight mode"` or `"No connection"` when applicable (under
 *   large type, the notice keeps its full words and the time gives way). Time and date are
 *   omitted on Lockscreen and Home (`inputs.showTime == false`).
 * - **Right half:** empty when normal; `"Battery 18%"` in [Rams.QuietInk] when `<= 20%`
 *   and not charging, `"Battery 7%"` in [Rams.Red] when `<= 10%` and not charging; or
 *   `"On a call  06:02"` in [Rams.Green] (`14 sp` Medium tabular) when a call continues
 *   in the background (tapping invokes [onReturnToCall]).
 * - **Interaction:** tapping anywhere (except the green call notice) or pulling down
 *   anywhere on the line opens Controls (`Scenes.QuickSettings`).
 */
@Composable
fun RamsStatusLine(
    inputs: RamsStatusLineInputs,
    modifier: Modifier = Modifier,
    cutoutRectPx: Rect? = null,
    bandHeight: Dp = Device.HoleCentre * 2,
    horizontalMargin: Dp = Grid.Margin,
    backgroundColor: Color = Color.Unspecified,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    textShadow: Shadow? = null,
    onOpenControls: (() -> Unit)? = null,
    onPullDownControls: (() -> Unit)? = onOpenControls,
    onReturnToCall: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val connection = RamsStatusLineLogic.connectionNotice(
        flightMode = inputs.flightMode,
        online = inputs.online,
    )
    val right = RamsStatusLineLogic.rightNotice(
        batteryPercent = inputs.batteryPercent,
        charging = inputs.charging,
        ongoingCall = inputs.ongoingCall,
    )
    val hasCallTarget = right != null && right.isCall && onReturnToCall != null

    val resolvedCutout = cutoutRectPx ?: rememberTopDisplayCutoutRect()

    val pullDownModifier = if (onPullDownControls != null) {
        Modifier.detectPullDownGesture(
            touchSlop = touchSlop,
            onPullDown = onPullDownControls,
        )
    } else {
        Modifier
    }

    val openControlsClickable = if (onOpenControls != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClickLabel = "Open Controls",
        ) { onOpenControls() }
    } else {
        Modifier
    }

    val backgroundModifier = if (backgroundColor != Color.Unspecified && backgroundColor != Color.Transparent) {
        Modifier.background(backgroundColor)
    } else {
        Modifier
    }

    val containerModifier = if (hasCallTarget) {
        modifier
            .fillMaxWidth()
            .height(bandHeight)
            .then(backgroundModifier)
            .then(pullDownModifier)
            .semantics { testTag = RamsStatusLineTags.ROOT }
    } else {
        modifier
            .fillMaxWidth()
            .height(bandHeight)
            .then(backgroundModifier)
            .then(pullDownModifier)
            .then(openControlsClickable)
            .semantics(mergeDescendants = true) {
                testTag = RamsStatusLineTags.ROOT
                liveRegion = LiveRegionMode.Polite
            }
    }

    BoxWithConstraints(
        modifier = containerModifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        val marginPx = with(density) { horizontalMargin.roundToPx() }
        val clearancePx = with(density) { Device.HoleClearance.roundToPx() }
        val fallbackHolePx = with(density) { Device.Hole.roundToPx() }
        val split = RamsStatusLineLogic.computeCutoutSplitPx(
            totalWidthPx = constraints.maxWidth,
            marginPx = marginPx,
            clearancePx = clearancePx,
            cutoutLeftPx = if (resolvedCutout != null && !resolvedCutout.isEmpty) resolvedCutout.left else 0,
            cutoutRightPx = if (resolvedCutout != null && !resolvedCutout.isEmpty) resolvedCutout.right else 0,
            fallbackCutoutWidthPx = fallbackHolePx,
        )

        val leftWidthDp = with(density) { split.leftWidthPx.toDp() }
        val gapWidthDp = with(density) { split.gapWidthPx.toDp() }
        val rightWidthDp = with(density) { split.rightWidthPx.toDp() }
        val spacingPx = with(density) { RamsStatusLineLogic.TIME_DATE_GAP_DP.dp.roundToPx() }

        val measurer = rememberTextMeasurer()
        val leftSlot = RamsStatusLineLogic.resolveLeftSlot(
            showTime = inputs.showTime,
            timeText = inputs.timeText,
            dateCandidates = inputs.dateCandidates,
            connection = connection,
            maxWidthPx = split.leftWidthPx,
            spacingPx = spacingPx,
            measureWidthPx = { text, mediumWeight ->
                measurer.measure(
                    text = text,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = if (mediumWeight) FontWeight.Medium else FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    density = density,
                ).size.width
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = horizontalMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val leftAndGapModifier = if (hasCallTarget) {
                Modifier
                    .width(leftWidthDp + gapWidthDp)
                    .fillMaxHeight()
                    .then(openControlsClickable)
                    .semantics(mergeDescendants = true) {
                        testTag = RamsStatusLineTags.CONTROLS_TARGET
                        liveRegion = LiveRegionMode.Polite
                    }
            } else {
                Modifier
                    .width(leftWidthDp + gapWidthDp)
                    .fillMaxHeight()
            }

            Row(
                modifier = leftAndGapModifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(leftWidthDp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (!leftSlot.isEmpty) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!leftSlot.timeText.isNullOrEmpty()) {
                                Label(
                                    text = leftSlot.timeText,
                                    size = 14.sp,
                                    weight = FontWeight.Medium,
                                    color = textColor,
                                    tabular = true,
                                    maxLines = 1,
                                    shadow = textShadow,
                                )
                                if (!leftSlot.secondaryText.isNullOrEmpty()) {
                                    Spacer(Modifier.width(RamsStatusLineLogic.TIME_DATE_GAP_DP.dp))
                                }
                            }
                            if (!leftSlot.secondaryText.isNullOrEmpty()) {
                                val resolvedSecondaryColor = when (leftSlot.secondaryColorArgb) {
                                    RamsSpec.INK -> textColor
                                    RamsSpec.QUIET_INK -> quietColor
                                    else -> Color(leftSlot.secondaryColorArgb)
                                }
                                Label(
                                    text = leftSlot.secondaryText,
                                    size = 14.sp,
                                    weight = FontWeight.Normal,
                                    color = resolvedSecondaryColor,
                                    tabular = true,
                                    maxLines = 1,
                                    ellipsis = leftSlot.secondaryIsNotice,
                                    shadow = textShadow,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(gapWidthDp))
            }

            val rightModifier = if (hasCallTarget) {
                Modifier
                    .width(rightWidthDp)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Return to call",
                    ) { onReturnToCall!!() }
                    .semantics(mergeDescendants = true) {
                        testTag = RamsStatusLineTags.CALL_TARGET
                        liveRegion = LiveRegionMode.Polite
                    }
            } else {
                Modifier
                    .width(rightWidthDp)
                    .fillMaxHeight()
            }

            Box(
                modifier = rightModifier,
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (right != null) {
                    val resolvedRightColor = when (right.colorArgb) {
                        RamsSpec.INK -> textColor
                        RamsSpec.QUIET_INK -> quietColor
                        else -> Color(right.colorArgb)
                    }
                    Label(
                        text = right.text,
                        size = 14.sp,
                        weight = if (right.mediumWeight) FontWeight.Medium else FontWeight.Normal,
                        color = resolvedRightColor,
                        tabular = true,
                        maxLines = 1,
                        ellipsis = true,
                        shadow = textShadow,
                    )
                }
            }
        }
    }
}

/**
 * Stateful SystemUI-ready [RamsStatusLine] backed by [RamsStatusLineController].
 *
 * Designed for direct mounting inside `StatusBarRootFactory.create(...)` in P3.7:
 * - Suppresses clock/date on Lockscreen (`isLockscreenVisible`) and Home (`isHomeFaceVisible`).
 * - Ticks elapsed call seconds ONLY while an ongoing backgrounded call with a known start
 *   time is active (zero background timers when idle).
 * - Uses [ongoingCall] from SystemUI's `OngoingCallInteractor` when supplied, falling back
 *   to `TelecomManager.isInCall` otherwise.
 * - Defaults tap/pull-down to `StatusBarManager.expandSettingsPanel()` and call-tap to
 *   `TelecomManager.showInCallScreen(false)` when explicit Flexiglass callbacks are not given.
 */
@Composable
fun LiveRamsStatusLine(
    modifier: Modifier = Modifier,
    isLockscreenVisible: Boolean = false,
    isHomeFaceVisible: Boolean = false,
    ongoingCall: OngoingCallBridgeState? = null,
    cutoutRectPx: Rect? = null,
    bandHeight: Dp = Device.HoleCentre * 2,
    backgroundColor: Color = Rams.Paper,
    textColor: Color = Rams.Ink,
    quietColor: Color = Rams.QuietInk,
    textShadow: Shadow? = null,
    locale: Locale = Locale.getDefault(),
    onOpenControls: (() -> Unit)? = null,
    onPullDownControls: (() -> Unit)? = null,
    onReturnToCall: (() -> Unit)? = null,
    controller: RamsStatusLineController? = null,
) {
    val activeController = controller ?: rememberRamsStatusLineController()
    val systemState by activeController.state.collectAsStateWithLifecycle()

    val isCallActive = if (ongoingCall != null) {
        ongoingCall.isInCall && !ongoingCall.isCallUiVisible
    } else {
        systemState.telecomInCall
    }
    val activeStartTimeMs = if (ongoingCall != null) {
        ongoingCall.startTimeMs
    } else {
        systemState.telecomCallStartTimeMs ?: 0L
    }

    var callClockMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isCallActive, activeStartTimeMs) {
        if (isCallActive && activeStartTimeMs > 0L) {
            while (true) {
                val nowMs = System.currentTimeMillis()
                callClockMs = nowMs
                val waitMs = (1000L - ((nowMs - activeStartTimeMs).coerceAtLeast(0L) % 1000L))
                    .coerceIn(50L, 1000L)
                delay(waitMs)
            }
        }
    }

    val resolvedCall = RamsStatusLineLogic.resolveOngoingCallState(
        externalInCall = ongoingCall?.isInCall,
        externalStartTimeMs = ongoingCall?.startTimeMs ?: 0L,
        externalCallUiVisible = ongoingCall?.isCallUiVisible ?: false,
        telecomInCall = systemState.telecomInCall,
        telecomStartTimeMs = systemState.telecomCallStartTimeMs,
        nowEpochMs = callClockMs,
    )

    val inputs = RamsStatusLineLogic.buildInputs(
        now = systemState.now,
        isLockscreenVisible = isLockscreenVisible,
        isHomeFaceVisible = isHomeFaceVisible,
        flightMode = systemState.flightMode,
        online = systemState.online,
        batteryPercent = systemState.batteryPercent,
        charging = systemState.charging,
        ongoingCall = resolvedCall,
        locale = locale,
    )

    val effectiveOpenControls = onOpenControls ?: activeController::openControls
    val effectivePullDown = onPullDownControls ?: effectiveOpenControls
    val effectiveReturnToCall = onReturnToCall ?: ongoingCall?.onReturnToCall ?: activeController::returnToCall

    RamsStatusLine(
        inputs = inputs,
        modifier = modifier,
        cutoutRectPx = cutoutRectPx,
        bandHeight = bandHeight,
        backgroundColor = backgroundColor,
        textColor = textColor,
        quietColor = quietColor,
        textShadow = textShadow,
        onOpenControls = effectiveOpenControls,
        onPullDownControls = effectivePullDown,
        onReturnToCall = effectiveReturnToCall,
    )
}

/**
 * Convenience factory for P3.7 `StatusBarRootFactory` when `R.bool.config_vibeosRamsUiEnabled`
 * is true: creates a [ComposeView] hosting [LiveRamsStatusLine] wired to reactive SystemUI
 * flows without introducing any dependency from `RamsSystemUILib` back onto `SystemUI-core`.
 */
object RamsStatusLineViewFactory {
    fun create(
        context: Context,
        isLockscreenVisible: StateFlow<Boolean>,
        isHomeFaceVisible: StateFlow<Boolean>,
        ongoingCall: StateFlow<OngoingCallBridgeState?>,
        onOpenControls: () -> Unit,
        onPullDownControls: (() -> Unit)? = null,
        backgroundColor: Color = Rams.Paper,
        rootModifier: Modifier = Modifier,
    ): ComposeView = ComposeView(context).apply {
        setContent {
            val locked by isLockscreenVisible.collectAsStateWithLifecycle()
            val home by isHomeFaceVisible.collectAsStateWithLifecycle()
            val call by ongoingCall.collectAsStateWithLifecycle()
            LiveRamsStatusLine(
                modifier = rootModifier,
                isLockscreenVisible = locked,
                isHomeFaceVisible = home,
                ongoingCall = call,
                backgroundColor = backgroundColor,
                onOpenControls = onOpenControls,
                onPullDownControls = onPullDownControls ?: onOpenControls,
            )
        }
    }
}

/**
 * Detects a downward vertical pull exceeding [touchSlop] anywhere on the status line
 * and invokes [onPullDown], consuming the rest of the gesture so child `clickable`
 * targets do not also fire a tap.
 */
private fun Modifier.detectPullDownGesture(
    touchSlop: Float,
    onPullDown: () -> Unit,
): Modifier = pointerInput(touchSlop, onPullDown) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var triggered = false
        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
            if (triggered) {
                event.changes.forEach { it.consume() }
            } else {
                val dy = change.position.y - down.position.y
                val dx = abs(change.position.x - down.position.x)
                if (dy > touchSlop && dy > dx) {
                    triggered = true
                    event.changes.forEach { it.consume() }
                    onPullDown()
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
