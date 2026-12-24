/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.quickstep.AppWindowTransformSpec
import org.vibeos.launcher.quickstep.GestureClassifier
import org.vibeos.launcher.quickstep.GestureOrigin
import org.vibeos.launcher.quickstep.GestureReleaseInput
import org.vibeos.launcher.quickstep.GestureTarget
import org.vibeos.launcher.quickstep.HitRegionSpec
import org.vibeos.launcher.quickstep.MotionPauseClassifier
import org.vibeos.launcher.quickstep.NavBarMode
import org.vibeos.launcher.quickstep.SystemUiGesturePolicy
import org.vibeos.launcher.recents.QuickSwitchDirection
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsModelSpec
import org.vibeos.launcher.recents.TaskProfileKind

class QuickStepAndRecentsSpecTest {

    // --- SystemUiGesturePolicy & NavBarMode ---

    @Test
    fun navBarModeSwipeUpEnabledOnlyInGesturalOrTwoButton() {
        assertFalse(NavBarMode.isSwipeUpEnabled(NavBarMode.THREE_BUTTON))
        assertTrue(NavBarMode.isSwipeUpEnabled(NavBarMode.TWO_BUTTON))
        assertTrue(NavBarMode.isSwipeUpEnabled(NavBarMode.GESTURAL))
        assertFalse(NavBarMode.isGestural(NavBarMode.THREE_BUTTON))
        assertTrue(NavBarMode.isGestural(NavBarMode.GESTURAL))
    }

    @Test
    fun systemUiGesturePolicyBlocksKeyguardShadePinningAndImmersiveNavHidden() {
        assertTrue(SystemUiGesturePolicy.canStartSystemGesture(0L, NavBarMode.GESTURAL))
        assertFalse(SystemUiGesturePolicy.canStartSystemGesture(0L, NavBarMode.THREE_BUTTON))

        val blockingFlags = listOf(
            SystemUiGesturePolicy.SYSUI_STATE_SCREEN_PINNING,
            SystemUiGesturePolicy.SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED,
            SystemUiGesturePolicy.SYSUI_STATE_BOUNCER_SHOWING,
            SystemUiGesturePolicy.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING,
            SystemUiGesturePolicy.SYSUI_STATE_HOME_DISABLED,
            SystemUiGesturePolicy.SYSUI_STATE_QUICK_SETTINGS_EXPANDED,
            SystemUiGesturePolicy.SYSUI_STATE_BUBBLES_EXPANDED,
            SystemUiGesturePolicy.SYSUI_STATE_DIALOG_SHOWING,
            SystemUiGesturePolicy.SYSUI_STATE_DEVICE_DOZING,
            SystemUiGesturePolicy.SYSUI_STATE_DEVICE_DREAMING,
            SystemUiGesturePolicy.SYSUI_STATE_NAVIGATION_BAR_DISABLED,
            SystemUiGesturePolicy.SYSUI_STATE_BIOMETRIC_PROMPT_SHOWING,
            SystemUiGesturePolicy.SYSUI_STATE_NAV_BAR_HIDDEN,
        )
        for (flag in blockingFlags) {
            assertFalse(
                "Flag 0x${flag.toString(16)} should block bottom gesture",
                SystemUiGesturePolicy.canStartSystemGesture(flag, NavBarMode.GESTURAL),
            )
        }

        // Hidden nav bar is allowed when SystemUI explicitly sets IGNORE_BAR_VISIBILITY.
        val allowedImmersive =
            SystemUiGesturePolicy.SYSUI_STATE_NAV_BAR_HIDDEN or
                SystemUiGesturePolicy.SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY
        assertTrue(SystemUiGesturePolicy.canStartSystemGesture(allowedImmersive, NavBarMode.GESTURAL))

        // Occluded keyguard still allows swipe-up gesture to dismiss back to lockscreen,
        // while overview remains strictly blocked.
        val occluded = SystemUiGesturePolicy.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED
        assertTrue(SystemUiGesturePolicy.canStartSystemGesture(occluded, NavBarMode.GESTURAL))
        assertTrue(SystemUiGesturePolicy.isKeyguardOccluded(occluded))
        assertFalse(SystemUiGesturePolicy.isOverviewAllowed(occluded))
        assertFalse(SystemUiGesturePolicy.isOverviewAllowed(SystemUiGesturePolicy.SYSUI_STATE_SCREEN_PINNING))
        assertFalse(SystemUiGesturePolicy.isOverviewAllowed(SystemUiGesturePolicy.SYSUI_STATE_OVERVIEW_DISABLED))
        assertTrue(SystemUiGesturePolicy.isOverviewAllowed(0L))
    }

    // --- HitRegionSpec ---

    @Test
    fun hitRegionMatchesBottomGestureBandOnly() {
        val w = 1272
        val h = 2800
        val inset = 96f
        assertTrue(HitRegionSpec.isInBottomGestureRegion(636f, 2750f, w, h, inset))
        assertTrue(HitRegionSpec.isInBottomGestureRegion(636f, 2704f, w, h, inset))
        assertFalse(HitRegionSpec.isInBottomGestureRegion(636f, 2700f, w, h, inset))
        assertFalse(HitRegionSpec.isInBottomGestureRegion(-1f, 2750f, w, h, inset))
        assertFalse(HitRegionSpec.isInBottomGestureRegion(1273f, 2750f, w, h, inset))
    }

    // --- MotionPauseClassifier ---

    // MotionPauseClassifier = AOSP Launcher3 MotionPauseDetector. Velocities in dp/ms (negative = up)
    // at 480 dpi, fed as px/ms; sequences taken from swipes recorded on macan on 2026-12-23.
    private fun MotionPauseClassifier.feed(vararg dpPerMs: Float, disallow: Boolean = false): Boolean {
        var paused = false
        for (v in dpPerMs) paused = addVelocity(v * 3.0f, disallowPause = disallow)
        return paused
    }

    @Test
    fun motionPauseOnRapidDecelerationOfASlowCreep() {
        // macan 23:06:23: the finger creeps up at 0.2-0.3 dp/ms, then nearly stops (0.18 -> 0.05).
        val detector = MotionPauseClassifier(density = 3.0f)
        assertFalse(detector.feed(-0.958f, -0.661f, -0.584f, -0.694f, -0.778f, -0.722f, -0.544f))
        assertFalse(detector.feed(-0.304f, -0.264f, -0.319f, -0.330f, -0.234f, -0.174f, -0.196f, -0.289f, -0.337f))
        // 0.183 < 0.6 x 0.337 and < 0.285 dp/ms: the first pause.
        assertTrue(detector.feed(-0.183f))
        assertTrue(detector.feed(-0.050f))
        // Stays paused while moving slower than 1.4 dp/ms (motion_pause_detector_speed_fast).
        assertTrue(detector.feed(-0.110f, -0.6f, -1.2f))
    }

    @Test
    fun motionPauseNotTriggeredByAQuickSwipe() {
        val detector = MotionPauseClassifier(density = 3.0f)
        assertFalse(detector.feed(-0.725f, -0.755f, -0.881f, -0.932f, -1.025f, -1.059f, -0.958f, -0.8f, -0.7f))
        assertFalse(detector.isPaused)
    }

    @Test
    fun motionPauseOnTwoVerySlowSpeedsAfterTheFirstPauseAndEndsOnlyWhenFast() {
        val detector = MotionPauseClassifier(density = 3.0f)
        assertTrue(detector.feed(-0.5f, -0.1f)) // first pause: rapid deceleration
        assertFalse(detector.feed(-1.5f, -1.6f)) // faster than 1.4 dp/ms: no longer paused
        // Later pauses need two speeds below 0.0285 dp/ms back to back.
        assertFalse(detector.feed(-0.5f, -0.1f))
        assertFalse(detector.feed(-0.02f))
        assertTrue(detector.feed(-0.01f))
    }

    @Test
    fun motionPauseNotTriggeredByAChangeOfDirection() {
        val detector = MotionPauseClassifier(density = 3.0f)
        assertFalse(detector.feed(-0.5f, 0.01f))
    }

    @Test
    fun motionPauseForcedWhenTheFingerHoldsStillUnlessDisallowed() {
        val detector = MotionPauseClassifier(density = 3.0f)
        assertFalse(detector.feed(-0.9f, -0.9f))
        // No move for FORCE_PAUSE_TIMEOUT_MS (a still finger sends no moves).
        assertTrue(detector.onForcePauseTimeout())

        val early = MotionPauseClassifier(density = 3.0f)
        // Below the 40 dp minimum swipe (or horizontal / overview disabled): pauses are disallowed.
        assertFalse(early.feed(-0.5f, -0.05f, -0.01f, -0.01f, disallow = true))
        assertFalse(early.onForcePauseTimeout())
        assertEquals(300L, MotionPauseClassifier.FORCE_PAUSE_TIMEOUT_MS)
        assertEquals(40f, MotionPauseClassifier.MIN_DISPLACEMENT_DP, 0f)
    }

    @Test
    fun releaseAfterAPauseGoesToRecentsEvenWhenTheFingerFlicksUp() {
        // AOSP AbsSwipeUpHandler: isFling = mGestureStarted && !mIsMotionPaused.
        assertEquals(
            GestureTarget.RECENTS,
            GestureClassifier.classifyRelease(releaseInput(vy = -2400f, isPaused = true)),
        )
        assertEquals(
            GestureTarget.RECENTS,
            GestureClassifier.classifyRelease(
                releaseInput(origin = GestureOrigin.HOME_IDLE, vy = -2400f, isPaused = true),
            ),
        )
    }

    // --- GestureClassifier ---

    private fun releaseInput(
        origin: GestureOrigin = GestureOrigin.APP,
        dxPx: Float = 0f,
        dyPx: Float = -400f,
        vx: Float = 0f,
        vy: Float = -2400f,
        isPaused: Boolean = false,
        isCanceled: Boolean = false,
        overviewAllowed: Boolean = true,
        hasNextTask: Boolean = true,
        hasPrevTask: Boolean = true,
    ) = GestureReleaseInput(
        origin = origin,
        dxPx = dxPx,
        dyPx = dyPx,
        velocityXPxPerSec = vx,
        velocityYPxPerSec = vy,
        isPaused = isPaused,
        isCanceled = isCanceled,
        overviewAllowed = overviewAllowed,
        hasNextTask = hasNextTask,
        hasPrevTask = hasPrevTask,
        density = 3.0f,
        displayHeightPx = 2800,
    )

    @Test
    fun appOriginSwipeUpHomeRecentsQuickSwitchAndCancel() {
        // Fast upward flick -> HOME
        assertEquals(GestureTarget.HOME, GestureClassifier.classifyRelease(releaseInput()))

        // Swipe up and hold -> RECENTS
        assertEquals(
            GestureTarget.RECENTS,
            GestureClassifier.classifyRelease(releaseInput(vy = -50f, isPaused = true)),
        )

        // Swipe up and hold when overview disabled -> HOME (not Recents)
        assertEquals(
            GestureTarget.HOME,
            GestureClassifier.classifyRelease(
                releaseInput(vy = -50f, isPaused = true, overviewAllowed = false),
            ),
        )

        // Horizontal swipe right along bottom bar -> QUICK_SWITCH_NEXT
        assertEquals(
            GestureTarget.QUICK_SWITCH_NEXT,
            GestureClassifier.classifyRelease(releaseInput(dxPx = 240f, dyPx = -20f, vx = 1800f, vy = -80f)),
        )

        // Horizontal swipe left -> QUICK_SWITCH_PREV
        assertEquals(
            GestureTarget.QUICK_SWITCH_PREV,
            GestureClassifier.classifyRelease(releaseInput(dxPx = -240f, dyPx = -20f, vx = -1800f, vy = -80f)),
        )

        // Horizontal swipe right with no next task -> CANCEL_RETURN_TO_APP
        assertEquals(
            GestureTarget.CANCEL_RETURN_TO_APP,
            GestureClassifier.classifyRelease(
                releaseInput(dxPx = 240f, dyPx = -20f, vx = 1800f, vy = -80f, hasNextTask = false),
            ),
        )

        // Short drag without fling -> CANCEL_RETURN_TO_APP
        assertEquals(
            GestureTarget.CANCEL_RETURN_TO_APP,
            GestureClassifier.classifyRelease(releaseInput(dyPx = -80f, vy = -100f)),
        )

        // Downward fling -> CANCEL_RETURN_TO_APP
        assertEquals(
            GestureTarget.CANCEL_RETURN_TO_APP,
            GestureClassifier.classifyRelease(releaseInput(dyPx = -400f, vy = 2200f)),
        )

        // Canceled -> CANCEL_RETURN_TO_APP
        assertEquals(
            GestureTarget.CANCEL_RETURN_TO_APP,
            GestureClassifier.classifyRelease(releaseInput(isCanceled = true)),
        )
    }

    @Test
    fun homeOriginGesturesStayInProcessWithoutRecentsOnQuickSwipe() {
        // Quick swipe up on Home stays on HOME (no window shrink / no unintended Recents).
        assertEquals(
            GestureTarget.HOME,
            GestureClassifier.classifyRelease(releaseInput(origin = GestureOrigin.HOME_IDLE)),
        )

        // Swipe up and hold on Home opens Recents in-place.
        assertEquals(
            GestureTarget.RECENTS,
            GestureClassifier.classifyRelease(
                releaseInput(origin = GestureOrigin.HOME_IDLE, vy = -20f, isPaused = true),
            ),
        )

        // Swipe right along bottom bar on Home quick-switches to most recent app.
        assertEquals(
            GestureTarget.QUICK_SWITCH_NEXT,
            GestureClassifier.classifyRelease(
                releaseInput(origin = GestureOrigin.HOME_IDLE, dxPx = 220f, dyPx = -15f, vx = 1800f, vy = -40f),
            ),
        )

        // Open layer on Home: quick swipe up closes layer to HOME; hold opens RECENTS.
        assertEquals(
            GestureTarget.HOME,
            GestureClassifier.classifyRelease(releaseInput(origin = GestureOrigin.HOME_LAYER_OPEN)),
        )
        assertEquals(
            GestureTarget.RECENTS,
            GestureClassifier.classifyRelease(
                releaseInput(origin = GestureOrigin.HOME_LAYER_OPEN, vy = 0f, isPaused = true),
            ),
        )

        // Inside Recents on Home: swipe up returns to HOME.
        assertEquals(
            GestureTarget.HOME,
            GestureClassifier.classifyRelease(releaseInput(origin = GestureOrigin.HOME_RECENTS)),
        )

        // Keyguard occluded app: swipe up returns to HOME/lockscreen, never Recents even if paused.
        assertEquals(
            GestureTarget.HOME,
            GestureClassifier.classifyRelease(
                releaseInput(origin = GestureOrigin.LOCKED_OCCLUDED, vy = 0f, isPaused = true),
            ),
        )
    }

    // --- AppWindowTransformSpec ---

    @Test
    fun appWindowTransformShrinksSmoothlyAndInterpolates() {
        val rest = AppWindowTransformSpec.computeDragTransform(
            dxPx = 0f,
            dyPx = 0f,
            displayWidthPx = 1272,
            displayHeightPx = 2800,
            startCornerRadiusPx = 48f,
            cardCornerRadiusPx = 30f,
        )
        assertEquals(1f, rest.scale, 0.001f)
        assertEquals(0f, rest.translateX, 0.001f)
        assertEquals(0f, rest.translateY, 0.001f)
        assertEquals(1f, rest.alpha, 0.001f)

        val dragged = AppWindowTransformSpec.computeDragTransform(
            dxPx = 100f,
            dyPx = -770f,
            displayWidthPx = 1272,
            displayHeightPx = 2800,
            startCornerRadiusPx = 48f,
            cardCornerRadiusPx = 30f,
        )
        assertTrue(dragged.scale in 0.5f..0.85f)
        assertTrue(dragged.translateX > 0f)
        assertEquals(1f, dragged.alpha, 0.001f)

        val homeEnd = AppWindowTransformSpec.homeSettleEndTransform(1272, 2800, 30f)
        assertEquals(0f, homeEnd.alpha, 0.001f)
        val mid = AppWindowTransformSpec.lerp(dragged, homeEnd, 0.5f)
        assertEquals(0.5f, mid.alpha, 0.001f)
    }

    // --- RecentsModelSpec ---

    @Test
    fun recentsModelFiltersHomeExcludedAndLockedPrivateTasks() {
        val raw = listOf(
            RecentTaskEntry(taskId = 10, packageName = "org.vibeos.notes", componentName = "n", label = "Notes", userId = 0),
            RecentTaskEntry(taskId = 11, packageName = "org.vibeos.launcher", componentName = "l", label = "Home", userId = 0, isHomeOrRecents = true),
            RecentTaskEntry(taskId = 12, packageName = "org.vibeos.mail", componentName = "m", label = "Mail", userId = 10, profileKind = TaskProfileKind.WORK),
            RecentTaskEntry(taskId = 13, packageName = "com.example.vault", componentName = "v", label = "Vault", userId = 11, profileKind = TaskProfileKind.PRIVATE),
            RecentTaskEntry(taskId = 14, packageName = "com.example.transient", componentName = "t", label = "Dialog", userId = 0, excludedFromRecents = true),
            RecentTaskEntry(taskId = 15, packageName = "com.example.active", componentName = "a", label = "Active", userId = 0, excludedFromRecents = true, isTopRunning = true),
            RecentTaskEntry(taskId = 10, packageName = "org.vibeos.notes", componentName = "n", label = "Notes", userId = 0),
        )

        // Private Space locked -> fail closed, Vault is hidden.
        val locked = RecentsModelSpec.filterTasks(raw, privateSpaceUnlocked = false)
        assertEquals(listOf(10, 12, 15), locked.map { it.taskId })
        assertEquals("Notes", locked[0].displayTitle)
        assertEquals("Mail · Work", locked[1].displayTitle)

        // Private Space unlocked -> Vault is shown with Private suffix.
        val unlocked = RecentsModelSpec.filterTasks(raw, privateSpaceUnlocked = true)
        assertEquals(listOf(10, 12, 13, 15), unlocked.map { it.taskId })
        assertEquals("Vault · Private", unlocked[2].displayTitle)
    }

    @Test
    fun recentsModelSplitPairDismissAndQuickSwitchOrder() {
        val tasks = listOf(
            RecentTaskEntry(taskId = 1, packageName = "org.vibeos.notes", componentName = "n", label = "Notes", userId = 0),
            RecentTaskEntry(
                taskId = 2,
                packageName = "org.vibeos.files",
                componentName = "f",
                label = "Files",
                userId = 0,
                isSplitPair = true,
                secondaryTaskId = 3,
                secondaryPackageName = "org.vibeos.photos",
                secondaryLabel = "Photos",
            ),
            RecentTaskEntry(taskId = 4, packageName = "org.vibeos.mail", componentName = "m", label = "Mail", userId = 0),
        )

        assertEquals("Files + Photos", tasks[1].displayTitle)

        // From Home (-1): NEXT_OLDER launches index 0 (Notes), PREV_NEWER is null.
        assertEquals(1, RecentsModelSpec.resolveQuickSwitchTarget(tasks, -1, QuickSwitchDirection.NEXT_OLDER)?.taskId)
        assertNull(RecentsModelSpec.resolveQuickSwitchTarget(tasks, -1, QuickSwitchDirection.PREV_NEWER))

        // From task 1 (Notes): NEXT_OLDER -> task 2, PREV_NEWER -> null.
        assertEquals(2, RecentsModelSpec.resolveQuickSwitchTarget(tasks, 1, QuickSwitchDirection.NEXT_OLDER)?.taskId)
        assertNull(RecentsModelSpec.resolveQuickSwitchTarget(tasks, 1, QuickSwitchDirection.PREV_NEWER))

        // From split secondary task 3: NEXT_OLDER -> task 4, PREV_NEWER -> task 1.
        assertEquals(4, RecentsModelSpec.resolveQuickSwitchTarget(tasks, 3, QuickSwitchDirection.NEXT_OLDER)?.taskId)
        assertEquals(1, RecentsModelSpec.resolveQuickSwitchTarget(tasks, 3, QuickSwitchDirection.PREV_NEWER)?.taskId)

        // Dismissing secondary task ID removes the split pair.
        assertEquals(listOf(1, 4), RecentsModelSpec.dismissTask(tasks, 3).map { it.taskId })
    }

    @Test
    fun recentsCardDismissThreshold() {
        assertTrue(RecentsModelSpec.shouldDismissCard(-350f, -100f, 1000f, 3.0f))
        assertTrue(RecentsModelSpec.shouldDismissCard(-120f, -2200f, 1000f, 3.0f))
        assertFalse(RecentsModelSpec.shouldDismissCard(-120f, -100f, 1000f, 3.0f))
        assertFalse(RecentsModelSpec.shouldDismissCard(-400f, 2000f, 1000f, 3.0f))
    }

    @Test
    fun layerStateIncludesRecentsOpenAndResetsOnHome() {
        val state = LauncherLayerState(recentsOpen = true)
        assertFalse(state.isAtHome)
        val reset = state.resetToHome()
        assertTrue(reset.isAtHome)
        assertFalse(reset.recentsOpen)
    }
}
