/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.notifications

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

/** The two pages of Dual Shade that can be paged horizontally like stock OxygenOS. */
enum class ShadePage {
    /** Start-side Notifications shade (`Overlays.NotificationsShade`). */
    Notifications,

    /** End-side Control center (`Overlays.QuickSettingsShade`). */
    Controls,
}

/**
 * Horizontal shade-paging thresholds ported directly from stock OxygenOS CPH2771 17.0.1.200
 * (`SystemUI.apk`):
 * - `horizontalTouchSlopMultiplier = 1.6f`: `OplusSwipeDetector.java:105,187-189`
 *   (`INSENSITIVE_TOUCH_SLOP_RATIO = 1.6f`)
 * - `minFlingDisplacementDp = 30f`: `OplusAxisSwipeDetector$xScroll$1.java:24-25`,
 *   `R.dimen.qs_noti_min_fling_displacement = 30.0dp`
 * - `minFlingVelocityDpPerSec = 250f`: `OplusAxisSwipeDetector$xScroll$1.java:29-30`,
 *   `R.dimen.qs_noti_min_fling_velocity = 250.0dp` (compared against px/s from
 *   `VelocityTracker.computeCurrentVelocity(1000, maxVelocity)`, `OplusSwipeDetector.java:505`)
 * - `minSwitchDisplacementDp = 90f`: `OplusAxisSwipeDetector$xScroll$1.java:34-35`,
 *   `R.dimen.qs_noti_scrolltonext_min_displacement = 90.0dp`
 * - `overscrollMaxWidthFraction = 0.25f`: `OplusSwipeDetector.java:109`,
 *   `OplusAxisSwipeDetector$xScroll$1.java:20`
 * - `rubberbandCurveRatio = 0.55f`: `HorizontalProgressiveAnimController.java:42`
 *   (`RubberbandConfig(0.55f, -1.0f)`)
 */
@Immutable
data class ShadePagerThresholds(
    val horizontalTouchSlopMultiplier: Float = 1.6f,
    val minFlingDisplacementDp: Float = 30f,
    val minFlingVelocityDpPerSec: Float = 250f,
    val minSwitchDisplacementDp: Float = 90f,
    val overscrollMaxWidthFraction: Float = 0.25f,
    val rubberbandCurveRatio: Float = 0.55f,
    val pageTransitionDurationMs: Int = 300,
) {
    companion object {
        val StockOxygenOs = ShadePagerThresholds()
    }
}

/**
 * Pure gesture math and empty-space hit-testing for horizontal paging between
 * `Overlays.NotificationsShade` and `Overlays.QuickSettingsShade`, matching stock OxygenOS
 * `OplusPanelViewPagerController`, `OplusAxisSwipeDetector`, `OplusSwipeDetector`, and
 * `NotificationHotAreaHelper`.
 */
object RamsShadePagerLogic {

    /**
     * Returns the signed horizontal drag direction required to switch away from [currentPage]:
     * - LTR: Notifications (left) -> Controls (right) requires swiping left (`-1f`);
     *   Controls -> Notifications requires swiping right (`+1f`).
     * - RTL: mirrored (`OplusPanelViewPagerController.java:1572-1589`,
     *   `OplusAxisSwipeDetector.java:144-149`).
     */
    fun expectedSwipeSign(currentPage: ShadePage, isRtl: Boolean): Float {
        val currentIsOnRight = when (currentPage) {
            ShadePage.Controls -> !isRtl
            ShadePage.Notifications -> isRtl
        }
        return if (currentIsOnRight) 1f else -1f
    }

    /**
     * Stock vertical axis lock (`OplusSwipeDetector.java:395-400`):
     * vertical wins once `|dy| >= touchSlop && |dy| >= |dx|`.
     */
    fun isVerticalLock(dxPx: Float, dyPx: Float, touchSlopPx: Float): Boolean =
        abs(dyPx) >= touchSlopPx && abs(dyPx) >= abs(dxPx)

    /**
     * Stock horizontal axis lock (`OplusSwipeDetector.java:401-403`,
     * `OplusAxisSwipeDetector$xScroll$1.java:14-15`):
     * horizontal wins once `|dx| >= 1.6 * touchSlop && |dx| > |dy|`.
     */
    fun isHorizontalLock(
        dxPx: Float,
        dyPx: Float,
        touchSlopPx: Float,
        thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    ): Boolean {
        val insensitiveSlop = touchSlopPx * thresholds.horizontalTouchSlopMultiplier
        return abs(dxPx) >= insensitiveSlop && abs(dxPx) > abs(dyPx)
    }

    /**
     * Stock release commit rule (`OplusAxisSwipeDetector.java:220-231`):
     * commits the page switch iff both displacement and velocity point in the target direction
     * (never fighting a reversal) and either:
     * - fling: `|vx| >= 250 dp/s && |dx| >= 30 dp`, or
     * - drag: `|dx| >= 90 dp`.
     */
    fun shouldSwitchPage(
        currentPage: ShadePage,
        isRtl: Boolean,
        displacementXPx: Float,
        velocityXPxPerSec: Float,
        density: Float,
        thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    ): Boolean {
        return shouldCommitSwipe(
            swipeSign = expectedSwipeSign(currentPage, isRtl),
            displacementXPx = displacementXPx,
            velocityXPxPerSec = velocityXPxPerSec,
            density = density,
            thresholds = thresholds,
        )
    }

    /**
     * The same stock release rule as [shouldSwitchPage] for a swipe whose on-screen direction is
     * [swipeSign] (`+1f` = finger moving right, `-1f` = left): it commits iff displacement and
     * velocity both point that way and the fling or drag threshold is met
     * (`OplusAxisSwipeDetector.java:220-231`).
     */
    fun shouldCommitSwipe(
        swipeSign: Float,
        displacementXPx: Float,
        velocityXPxPerSec: Float,
        density: Float,
        thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    ): Boolean {
        val sign = swipeSign
        val signedDx = displacementXPx * sign
        val signedVx = velocityXPxPerSec * sign
        if (signedDx < 0f || signedVx < 0f) {
            return false
        }
        val minFlingDispPx = thresholds.minFlingDisplacementDp * density
        val minFlingVelPx = thresholds.minFlingVelocityDpPerSec * density
        val minSwitchDispPx = thresholds.minSwitchDisplacementDp * density
        return (signedVx >= minFlingVelPx && signedDx >= minFlingDispPx) ||
            signedDx >= minSwitchDispPx
    }

    /**
     * Empty-space hot-zone check for the Notifications shade, ported from
     * `NotificationHotAreaHelper.java:63-116` and `OplusPanelViewPagerController.java:1506-1525`.
     *
     * When the shade has no notifications, the entire surface above the footer pills is empty
     * space. When notifications are present, the occupied notification card area and bottom
     * floating pills are excluded so horizontal swipes on cards stay with AOSP's
     * `NotificationSwipeHelper`.
     */
    fun isInNotificationsEmptySpace(
        xPx: Float,
        yPx: Float,
        widthPx: Float,
        heightPx: Float,
        hasNotifications: Boolean,
        cardAreaTopPx: Float = 0f,
        cardAreaBottomPx: Float = 0f,
        cardAreaLeftPx: Float = 0f,
        cardAreaRightPx: Float = widthPx,
        footerTopPx: Float = heightPx,
    ): Boolean {
        if (xPx < 0f || xPx > widthPx || yPx < 0f || yPx > heightPx) {
            return false
        }
        if (yPx >= footerTopPx) {
            return false
        }
        if (hasNotifications && cardAreaBottomPx > cardAreaTopPx) {
            val inCardArea =
                xPx in cardAreaLeftPx..cardAreaRightPx && yPx in cardAreaTopPx..cardAreaBottomPx
            if (inCardArea) {
                return false
            }
        }
        return true
    }

    /**
     * Stock rubber-band damping formula (`HorizontalProgressiveAnimController.java:114-122`).
     */
    fun rubberbandOffsetPx(
        overscrollPx: Float,
        screenWidthPx: Float,
        thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    ): Float {
        if (overscrollPx <= 0f || screenWidthPx <= 0f) return 0f
        val maxDistance = screenWidthPx / 2f
        val maxOverscroll = screenWidthPx * thresholds.overscrollMaxWidthFraction
        val damped = (1f - 1f / ((thresholds.rubberbandCurveRatio * overscrollPx) / maxDistance + 1f)) *
            maxDistance
        return damped.coerceAtMost(maxOverscroll)
    }
}

/** Where a horizontal swipe on the expanded Control center leads. */
enum class ControlsSwipeTarget {
    /** Back to the Notifications shade (from the first page). */
    Notifications,

    /** The previous Control center page. */
    PreviousPage,

    /** The next Control center page. */
    NextPage,
}

/**
 * Horizontal paging of the expanded Control center (owner 2026-12-19): its pages sit in one row
 * after Notifications, Notifications | page 1 | page 2, like AOSP's paged Quick Settings tiles
 * (`PagedTileLayout`, `ViewPager` with `PageIndicator`). Swiping toward Notifications
 * ([RamsShadePagerLogic.expectedSwipeSign] for [ShadePage.Controls]) goes back one page, and
 * from the first page to Notifications as before; swiping the other way goes to the next page.
 * The last page has nothing after it.
 */
object RamsControlsPaging {
    fun target(
        pageIndex: Int,
        pageCount: Int,
        swipeSign: Float,
        isRtl: Boolean,
        canPageToNotifications: Boolean,
    ): ControlsSwipeTarget? {
        val towardNotifications = swipeSign == RamsShadePagerLogic.expectedSwipeSign(ShadePage.Controls, isRtl)
        return when {
            towardNotifications && pageIndex > 0 -> ControlsSwipeTarget.PreviousPage
            towardNotifications && canPageToNotifications -> ControlsSwipeTarget.Notifications
            !towardNotifications && pageIndex < pageCount - 1 -> ControlsSwipeTarget.NextPage
            else -> null
        }
    }
}

private enum class PagerAxisLock {
    Undecided,
    Horizontal,
    Vertical,
}

/**
 * Attaches stock OxygenOS horizontal shade-paging gesture detection on `PointerEventPass.Main` so
 * child horizontal drag controls (such as Brightness/Media `LevelSlider`s) consume horizontal
 * drags first and vertical scrolling / vertical shade dismissal are never blocked.
 */
@Composable
fun Modifier.ramsShadeHorizontalPager(
    currentPage: ShadePage,
    enabled: Boolean = true,
    thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    canStartAt: (downPos: Offset, size: IntSize) -> Boolean = { _, _ -> true },
    onDragOffsetChanged: (Float) -> Unit = {},
    onSwitchPage: () -> Unit,
): Modifier {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val expectedSign = RamsShadePagerLogic.expectedSwipeSign(currentPage, isRtl)
    return ramsHorizontalPaging(
        enabled = enabled,
        thresholds = thresholds,
        canStartAt = canStartAt,
        canSwipe = { sign -> sign == expectedSign },
        onDragOffsetChanged = onDragOffsetChanged,
        onSwipe = { onSwitchPage() },
    )
}

/**
 * The stock OxygenOS horizontal swipe of [ramsShadeHorizontalPager] for a surface that can page
 * either way: [canSwipe] says whether a swipe in an on-screen direction (`+1f` right, `-1f`
 * left) leads anywhere, and [onSwipe] gets that direction once the stock release rule
 * ([RamsShadePagerLogic.shouldCommitSwipe]) commits it. A swipe that leads nowhere is left alone.
 */
@Composable
fun Modifier.ramsHorizontalPaging(
    enabled: Boolean = true,
    thresholds: ShadePagerThresholds = ShadePagerThresholds.StockOxygenOs,
    canStartAt: (downPos: Offset, size: IntSize) -> Boolean = { _, _ -> true },
    canSwipe: (swipeSign: Float) -> Boolean,
    onDragOffsetChanged: (Float) -> Unit = {},
    onSwipe: (swipeSign: Float) -> Unit,
): Modifier {
    val density = LocalDensity.current.density
    val touchSlopPx = LocalViewConfiguration.current.touchSlop
    val currentCanStartAt by rememberUpdatedState(canStartAt)
    val currentCanSwipe by rememberUpdatedState(canSwipe)
    val currentOnDragOffsetChanged by rememberUpdatedState(onDragOffsetChanged)
    val currentOnSwipe by rememberUpdatedState(onSwipe)

    if (!enabled) return this

    return pointerInput(density, touchSlopPx, thresholds) {
        val velocityTracker = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            if (down.isConsumed || !currentCanStartAt(down.position, size)) {
                return@awaitEachGesture
            }
            velocityTracker.resetTracking()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            var swipeSign = 0f
            var axisLock = PagerAxisLock.Undecided
            var lastDx = 0f
            var gestureCancelled = false

            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                if (change.isConsumed && axisLock == PagerAxisLock.Undecided) {
                    // A child control (e.g. Brightness/Media LevelSlider) claimed the gesture.
                    gestureCancelled = true
                    break
                }

                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y
                lastDx = dx

                if (!change.pressed) {
                    if (axisLock == PagerAxisLock.Horizontal) {
                        if (!change.changedToUp()) {
                            gestureCancelled = true
                        } else {
                            change.consume()
                        }
                    }
                    break
                }

                if (axisLock == PagerAxisLock.Undecided) {
                    when {
                        RamsShadePagerLogic.isVerticalLock(dx, dy, touchSlopPx) -> {
                            axisLock = PagerAxisLock.Vertical
                            break
                        }
                        RamsShadePagerLogic.isHorizontalLock(dx, dy, touchSlopPx, thresholds) -> {
                            val sign = if (dx > 0f) 1f else -1f
                            if (currentCanSwipe(sign)) {
                                swipeSign = sign
                                axisLock = PagerAxisLock.Horizontal
                                change.consume()
                                currentOnDragOffsetChanged(dx)
                            } else {
                                // Nothing lies that way (e.g. the outer edge): leave the
                                // gesture untouched without switching.
                                gestureCancelled = true
                                break
                            }
                        }
                    }
                } else if (axisLock == PagerAxisLock.Horizontal) {
                    change.consume()
                    currentOnDragOffsetChanged(if (dx * swipeSign > 0f) dx else 0f)
                }
            }

            if (axisLock == PagerAxisLock.Horizontal) {
                currentOnDragOffsetChanged(0f)
                if (!gestureCancelled) {
                    val velocityX = velocityTracker.calculateVelocity().x
                    if (
                        RamsShadePagerLogic.shouldCommitSwipe(
                            swipeSign = swipeSign,
                            displacementXPx = lastDx,
                            velocityXPxPerSec = velocityX,
                            density = density,
                            thresholds = thresholds,
                        )
                    ) {
                        currentOnSwipe(swipeSign)
                    }
                }
            }
        }
    }
}
