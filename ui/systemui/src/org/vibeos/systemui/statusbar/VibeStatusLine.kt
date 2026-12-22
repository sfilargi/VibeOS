/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.statusbar

import android.content.Context
import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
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
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.vibeos.design.Grid
import org.vibeos.design.VibeSpec
import org.vibeos.design.readTopDisplayCutoutRect
import org.vibeos.design.vibeStatusBarWindowInsets

/** Semantics test tags for [VibeStatusLine] instrumentation and host Robolectric tests. */
object VibeStatusLineTags {
    const val ROOT = "vibe_status_line_root"
    const val NOTIFICATIONS_TARGET = "vibe_status_line_notifications"
    const val CONTROLS_TARGET = "vibe_status_line_controls"
    const val CALL_TARGET = "vibe_status_line_call"
}

private val StatusTextStyle = vibeTextStyle(14.sp, FontWeight.Light, tabularNumbers = true)

/**
 * VibeOS v5 SystemUI status line (`StatusBarRoot` replacement).
 *
 * Renders two clean Inter 4.1 cream text halves flanking `displayCutout.boundingRectTop`
 * (`8 dp` clearance each side, `24 dp` horizontal margins, height derived from live status bar /
 * display cutout insets) on a pure `#000000` (or transparent over Lockscreen/Home) surface:
 *
 * - **Left half:** `14 sp` Inter Light tabular time (`20:10`) + muted cream date (`Sun 13 Dec`,
 *   auto-shortening to `13 Dec` -> `13` under `font_scale = 1.3`), replaced by `"Flight mode"`
 *   or `"No connection"` when applicable. Omitted on Lockscreen (`inputs.showTime == false`).
 * - **Right half:** empty when normal; muted `"Battery 18%"` (`<= 20%` and not charging),
 *   orange accent `"Battery 7%"` (`<= 10%` and not charging), or `"On a call  06:02"` with
 *   an orange [AccentDot] when a call continues in the background (tapping invokes [onReturnToCall]).
 * - **Interaction:** pulling down or tapping the start (left) half opens the Notifications shade;
 *   pulling down or tapping the end (right) half opens Control center (`VibeControlsSheet`),
 *   matching AOSP 17 Dual Shade (`config_invocationGestureSplitRatio = 0.5f`).
 *   Tapping the active call notice returns to the ongoing call.
 */
@Composable
fun VibeStatusLine(
    inputs: VibeStatusLineInputs,
    modifier: Modifier = Modifier,
    cutoutRectPx: Rect? = null,
    bandHeight: Dp = Dp.Unspecified,
    horizontalMargin: Dp = Grid.Margin,
    backgroundColor: Color = Color.Unspecified,
    textColor: Color = Color.Unspecified,
    quietColor: Color = Color.Unspecified,
    textShadow: Shadow? = null,
    onOpenNotifications: (() -> Unit)? = null,
    onPullDownNotifications: (() -> Unit)? = onOpenNotifications,
    onOpenControls: (() -> Unit)? = null,
    onPullDownControls: (() -> Unit)? = onOpenControls,
    onReturnToCall: (() -> Unit)? = null,
) {
    VibeTheme {
        val colors = VibeTheme.colors
        val resolvedTextColor = if (textColor == Color.Unspecified) colors.content else textColor
        val resolvedQuietColor =
            if (quietColor == Color.Unspecified) colors.content.copy(alpha = VibeAlpha.Muted) else quietColor
        val resolvedBg = if (backgroundColor == Color.Unspecified) Color.Transparent else backgroundColor
        val textStyle = if (textShadow != null) StatusTextStyle.copy(shadow = textShadow) else StatusTextStyle

        val density = LocalDensity.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val touchSlop = LocalViewConfiguration.current.touchSlop

        val connection = VibeStatusLineLogic.connectionNotice(
            flightMode = inputs.flightMode,
            online = inputs.online,
        )
        val right = VibeStatusLineLogic.rightNotice(
            batteryPercent = inputs.batteryPercent,
            charging = inputs.charging,
            ongoingCall = inputs.ongoingCall,
        )
        val hasCallTarget = right != null && right.isCall && onReturnToCall != null

        val view = LocalView.current
        val statusBarInsets = vibeStatusBarWindowInsets()
        val displayCutoutInsets = WindowInsets.displayCutout
        val explicitCutoutHeightPx = if (cutoutRectPx != null && !cutoutRectPx.isEmpty) cutoutRectPx.height() else 0
        val bandInsets = remember(statusBarInsets, explicitCutoutHeightPx) {
            if (explicitCutoutHeightPx > 0) {
                statusBarInsets.union(WindowInsets(top = explicitCutoutHeightPx))
            } else {
                statusBarInsets
            }
        }
        val heightModifier = if (bandHeight == Dp.Unspecified) {
            Modifier.windowInsetsTopHeight(bandInsets)
        } else {
            Modifier.height(bandHeight)
        }

        val hasPullDown = onPullDownControls != null || onPullDownNotifications != null
        val pullDownModifier = if (hasPullDown) {
            Modifier.detectPullDownGesture(
                touchSlop = touchSlop,
                isRtl = isRtl,
                onPullDown = { target ->
                    when (target) {
                        TopEdgeShadeTarget.Notifications ->
                            (onPullDownNotifications ?: onPullDownControls)?.invoke()
                        TopEdgeShadeTarget.Controls ->
                            (onPullDownControls ?: onPullDownNotifications)?.invoke()
                    }
                },
            )
        } else {
            Modifier
        }

        val leftClickTarget = onOpenNotifications ?: onOpenControls
        val rightClickTarget = onOpenControls ?: onOpenNotifications
        val hasSplitTapTargets = onOpenNotifications != null && onOpenControls != null

        val openNotificationsClickable = if (leftClickTarget != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = if (onOpenNotifications != null) "Open Notifications" else "Open Controls",
            ) { leftClickTarget() }
        } else {
            Modifier
        }

        val openControlsClickable = if (rightClickTarget != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Open Controls",
            ) { rightClickTarget() }
        } else {
            Modifier
        }

        val backgroundModifier = if (resolvedBg != Color.Transparent) {
            Modifier.background(resolvedBg)
        } else {
            Modifier
        }

        val containerModifier = if (hasCallTarget || hasSplitTapTargets) {
            modifier
                .fillMaxWidth()
                .then(heightModifier)
                .then(backgroundModifier)
                .then(pullDownModifier)
                .semantics { testTag = VibeStatusLineTags.ROOT }
        } else {
            modifier
                .fillMaxWidth()
                .then(heightModifier)
                .then(backgroundModifier)
                .then(pullDownModifier)
                .then(openControlsClickable)
                .semantics(mergeDescendants = true) {
                    testTag = VibeStatusLineTags.ROOT
                    liveRegion = LiveRegionMode.Polite
                }
        }

        val measurer = rememberTextMeasurer()

        SubcomposeLayout(modifier = containerModifier) { constraints ->
            // Subscribe this measure pass to live displayCutout changes so rotation / first-frame
            // dispatchApplyInsets re-measure synchronously before draw.
            displayCutoutInsets.getTop(this)
            displayCutoutInsets.getLeft(this, layoutDirection)
            displayCutoutInsets.getRight(this, layoutDirection)
            val resolvedCutout = cutoutRectPx ?: readTopDisplayCutoutRect(view)

            val marginPx = horizontalMargin.roundToPx()
            val clearancePx = Grid.CutoutClearance.roundToPx()
            val split = VibeStatusLineLogic.computeCutoutSplitPx(
                totalWidthPx = constraints.maxWidth,
                marginPx = marginPx,
                clearancePx = clearancePx,
                cutoutLeftPx = if (resolvedCutout != null && !resolvedCutout.isEmpty) resolvedCutout.left else 0,
                cutoutRightPx = if (resolvedCutout != null && !resolvedCutout.isEmpty) resolvedCutout.right else 0,
                fallbackCutoutWidthPx = 0,
            )

            val leftWidthDp = split.leftWidthPx.toDp()
            val gapWidthDp = split.gapWidthPx.toDp()
            val rightWidthDp = split.rightWidthPx.toDp()
            val spacingPx = VibeStatusLineLogic.TIME_DATE_GAP_DP.dp.roundToPx()

            val leftSlot = VibeStatusLineLogic.resolveLeftSlot(
                showTime = inputs.showTime,
                timeText = inputs.timeText,
                dateCandidates = inputs.dateCandidates,
                connection = connection,
                maxWidthPx = split.leftWidthPx,
                spacingPx = spacingPx,
                measureWidthPx = { text, _ ->
                    measurer.measure(
                        text = text,
                        style = StatusTextStyle,
                        maxLines = 1,
                        density = density,
                    ).size.width
                },
            )

            val placeables = subcompose("status_line_content") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .padding(horizontal = horizontalMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val leftAndGapModifier = when {
                        hasSplitTapTargets -> {
                            Modifier
                                .width(leftWidthDp + gapWidthDp)
                                .fillMaxHeight()
                                .then(openNotificationsClickable)
                                .semantics(mergeDescendants = true) {
                                    testTag = VibeStatusLineTags.NOTIFICATIONS_TARGET
                                    liveRegion = LiveRegionMode.Polite
                                }
                        }
                        hasCallTarget -> {
                            Modifier
                                .width(leftWidthDp + gapWidthDp)
                                .fillMaxHeight()
                                .then(openControlsClickable)
                                .semantics(mergeDescendants = true) {
                                    testTag = VibeStatusLineTags.CONTROLS_TARGET
                                    liveRegion = LiveRegionMode.Polite
                                }
                        }
                        else -> {
                            Modifier
                                .width(leftWidthDp + gapWidthDp)
                                .fillMaxHeight()
                        }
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
                                        VibeText(
                                            text = leftSlot.timeText,
                                            style = textStyle,
                                            color = resolvedTextColor,
                                            maxLines = 1,
                                        )
                                        if (!leftSlot.secondaryText.isNullOrEmpty()) {
                                            Spacer(Modifier.width(VibeStatusLineLogic.TIME_DATE_GAP_DP.dp))
                                        }
                                    }
                                    if (!leftSlot.secondaryText.isNullOrEmpty()) {
                                        val resolvedSecondaryColor = when (leftSlot.secondaryColorArgb) {
                                            VibeSpec.INK -> resolvedTextColor
                                            VibeSpec.QUIET_INK -> resolvedQuietColor
                                            else -> resolvedTextColor
                                        }
                                        VibeText(
                                            text = leftSlot.secondaryText,
                                            style = textStyle,
                                            color = resolvedSecondaryColor,
                                            maxLines = 1,
                                            overflow = if (leftSlot.secondaryIsNotice) TextOverflow.Ellipsis else TextOverflow.Clip,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(gapWidthDp))
                    }

                    val rightModifier = when {
                        hasCallTarget -> {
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
                                    testTag = VibeStatusLineTags.CALL_TARGET
                                    liveRegion = LiveRegionMode.Polite
                                }
                        }
                        hasSplitTapTargets -> {
                            Modifier
                                .width(rightWidthDp)
                                .fillMaxHeight()
                                .then(openControlsClickable)
                                .semantics(mergeDescendants = true) {
                                    testTag = VibeStatusLineTags.CONTROLS_TARGET
                                    liveRegion = LiveRegionMode.Polite
                                }
                        }
                        else -> {
                            Modifier
                                .width(rightWidthDp)
                                .fillMaxHeight()
                        }
                    }

                    Box(
                        modifier = rightModifier,
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        if (right != null) {
                            if (right.isCall) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AccentDot(size = 6.dp)
                                    VibeText(
                                        text = right.text,
                                        style = textStyle,
                                        color = resolvedTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else {
                                val resolvedRightColor = when (right.colorArgb) {
                                    VibeSpec.RED -> colors.accent
                                    VibeSpec.QUIET_INK -> resolvedQuietColor
                                    else -> resolvedTextColor
                                }
                                VibeText(
                                    text = right.text,
                                    style = textStyle,
                                    color = resolvedRightColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }.map { it.measure(constraints) }

            val width = if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                placeables.maxOfOrNull { it.width } ?: 0
            }
            val height = if (constraints.hasBoundedHeight) {
                constraints.maxHeight
            } else {
                placeables.maxOfOrNull { it.height } ?: 0
            }
            layout(width, height) {
                placeables.forEach { it.placeRelative(0, 0) }
            }
        }
    }
}

/**
 * Stateful SystemUI-ready [VibeStatusLine] backed by [VibeStatusLineController].
 */
@Composable
fun LiveVibeStatusLine(
    modifier: Modifier = Modifier,
    isLockscreenVisible: Boolean = false,
    ongoingCall: OngoingCallBridgeState? = null,
    cutoutRectPx: Rect? = null,
    bandHeight: Dp = Dp.Unspecified,
    backgroundColor: Color = VibePalette.Black,
    textColor: Color = VibePalette.Cream,
    quietColor: Color = VibePalette.Cream.copy(alpha = VibeAlpha.Muted),
    textShadow: Shadow? = null,
    locale: Locale = Locale.getDefault(),
    onOpenNotifications: (() -> Unit)? = null,
    onPullDownNotifications: (() -> Unit)? = null,
    onOpenControls: (() -> Unit)? = null,
    onPullDownControls: (() -> Unit)? = null,
    onReturnToCall: (() -> Unit)? = null,
    controller: VibeStatusLineController? = null,
) {
    val activeController = controller ?: rememberVibeStatusLineController()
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

    val resolvedCall = VibeStatusLineLogic.resolveOngoingCallState(
        externalInCall = ongoingCall?.isInCall,
        externalStartTimeMs = ongoingCall?.startTimeMs ?: 0L,
        externalCallUiVisible = ongoingCall?.isCallUiVisible ?: false,
        telecomInCall = systemState.telecomInCall,
        telecomStartTimeMs = systemState.telecomCallStartTimeMs,
        nowEpochMs = callClockMs,
    )

    val inputs = VibeStatusLineLogic.buildInputs(
        now = systemState.now,
        isLockscreenVisible = isLockscreenVisible,
        flightMode = systemState.flightMode,
        online = systemState.online,
        batteryPercent = systemState.batteryPercent,
        charging = systemState.charging,
        ongoingCall = resolvedCall,
        locale = locale,
    )

    val effectiveOpenControls = onOpenControls ?: activeController::openControls
    val effectivePullDownControls = onPullDownControls ?: effectiveOpenControls
    val effectivePullDownNotifications = onPullDownNotifications ?: onOpenNotifications
    val effectiveReturnToCall = onReturnToCall ?: ongoingCall?.onReturnToCall ?: activeController::returnToCall

    VibeStatusLine(
        inputs = inputs,
        modifier = modifier,
        cutoutRectPx = cutoutRectPx,
        bandHeight = bandHeight,
        backgroundColor = backgroundColor,
        textColor = textColor,
        quietColor = quietColor,
        textShadow = textShadow,
        onOpenNotifications = onOpenNotifications,
        onPullDownNotifications = effectivePullDownNotifications,
        onOpenControls = effectiveOpenControls,
        onPullDownControls = effectivePullDownControls,
        onReturnToCall = effectiveReturnToCall,
    )
}

/**
 * Convenience factory for `StatusBarRootFactory` when hosting [LiveVibeStatusLine] in a [ComposeView].
 */
object VibeStatusLineViewFactory {
    fun create(
        context: Context,
        isLockscreenVisible: StateFlow<Boolean>,
        ongoingCall: StateFlow<OngoingCallBridgeState?>,
        onOpenControls: () -> Unit,
        onPullDownControls: (() -> Unit)? = null,
        backgroundColor: Color = VibePalette.Black,
        rootModifier: Modifier = Modifier,
    ): ComposeView = ComposeView(context).apply {
        setContent {
            val locked by isLockscreenVisible.collectAsStateWithLifecycle()
            val call by ongoingCall.collectAsStateWithLifecycle()
            LiveVibeStatusLine(
                modifier = rootModifier,
                isLockscreenVisible = locked,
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
 * and invokes [onPullDown] with the resolved [TopEdgeShadeTarget] (50% horizontal split,
 * mirrored in RTL), consuming the rest of the gesture so child `clickable` targets do not
 * also fire a tap.
 */
private fun Modifier.detectPullDownGesture(
    touchSlop: Float,
    isRtl: Boolean,
    onPullDown: (TopEdgeShadeTarget) -> Unit,
): Modifier = pointerInput(touchSlop, isRtl, onPullDown) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val target = VibeStatusLineLogic.resolveTopEdgeTarget(
            xPx = down.position.x,
            totalWidthPx = size.width,
            isRtl = isRtl,
        )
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
                    onPullDown(target)
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
