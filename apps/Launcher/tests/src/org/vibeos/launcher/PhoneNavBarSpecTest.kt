/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.navbar.NavBarDimensionsPx
import org.vibeos.launcher.navbar.NavBarEdgeInsets
import org.vibeos.launcher.navbar.NavBarGravity
import org.vibeos.launcher.navbar.NavBarStockConstants
import org.vibeos.launcher.navbar.NavBarSysUiFlags
import org.vibeos.launcher.navbar.NavBarVisibilityPolicy
import org.vibeos.launcher.navbar.PhoneNavBarLayoutSpec
import org.vibeos.launcher.navbar.ThreeButtonSlot
import org.vibeos.launcher.quickstep.NavBarMode

/**
 * Pure-JVM host unit tests for [PhoneNavBarLayoutSpec] and [NavBarVisibilityPolicy],
 * parameterized across 480 dpi (density 3.0) and 420 dpi (density 2.625) resolved dimensions.
 */
class PhoneNavBarSpecTest {

    // 480 dpi (density 3.0): 24 dp = 72 px, 48 dp = 144 px, 32 dp = 96 px.
    private val density3GestureDims = NavBarDimensionsPx(
        stashedHeightPx = 72,
        navigationBarFrameHeightPx = 144,
        navigationBarGestureHeightPx = 96,
        leftEdgeSensitivityPx = 72,
        rightEdgeSensitivityPx = 72,
    )

    private val density3ThreeButtonDims = NavBarDimensionsPx(
        stashedHeightPx = 72,
        navigationBarFrameHeightPx = 144,
        navigationBarGestureHeightPx = 144,
        leftEdgeSensitivityPx = 72,
        rightEdgeSensitivityPx = 72,
    )

    // 420 dpi (density 2.625): 24 dp = 63 px, 48 dp = 126 px, 32 dp = 84 px.
    private val density2625GestureDims = NavBarDimensionsPx(
        stashedHeightPx = 63,
        navigationBarFrameHeightPx = 126,
        navigationBarGestureHeightPx = 84,
        leftEdgeSensitivityPx = 63,
        rightEdgeSensitivityPx = 63,
    )

    @Test
    fun gestureMode_density3InsetsAndWindow_matchLauncher3AllRotations() {
        for (rot in 0..3) {
            val win = PhoneNavBarLayoutSpec.windowSpecForRotation(
                navBarMode = NavBarMode.GESTURAL,
                rotation = rot,
                dims = density3GestureDims,
            )
            assertEquals(NavBarStockConstants.MATCH_PARENT, win.widthPx)
            assertEquals(72, win.heightPx)
            assertEquals(NavBarGravity.BOTTOM, win.gravity)

            val insets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
                navBarMode = NavBarMode.GESTURAL,
                rotation = rot,
                dims = density3GestureDims,
            )
            assertEquals(NavBarEdgeInsets(bottom = 72), insets.navigationBars)
            assertTrue(insets.navigationBarsSuppressScrim)
            assertTrue(insets.navigationBarsAnimateResizing)
            assertEquals(NavBarEdgeInsets.NONE, insets.tappableElement)
            assertEquals(NavBarEdgeInsets(bottom = 96), insets.mandatorySystemGestures)
            assertEquals(NavBarEdgeInsets(left = 72), insets.systemGesturesLeft)
            assertEquals(NavBarEdgeInsets(right = 72), insets.systemGesturesRight)
        }
    }

    @Test
    fun gestureMode_density2625InsetsAndWindow_scaleWithResolvedDimensions() {
        val win = PhoneNavBarLayoutSpec.windowSpecForRotation(
            navBarMode = NavBarMode.GESTURAL,
            rotation = NavBarStockConstants.ROTATION_0,
            dims = density2625GestureDims,
        )
        assertEquals(63, win.heightPx)
        val insets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
            navBarMode = NavBarMode.GESTURAL,
            rotation = NavBarStockConstants.ROTATION_0,
            dims = density2625GestureDims,
        )
        assertEquals(NavBarEdgeInsets(bottom = 63), insets.navigationBars)
        assertEquals(NavBarEdgeInsets(bottom = 84), insets.mandatorySystemGestures)
    }

    @Test
    fun threeButtonMode_density3InsetsAndWindow_matchLauncher3PerRotation() {
        // Portrait (ROTATION_0) and upside-down (ROTATION_180): bottom 48 dp = 144 px.
        for (rot in listOf(NavBarStockConstants.ROTATION_0, NavBarStockConstants.ROTATION_180)) {
            val win = PhoneNavBarLayoutSpec.windowSpecForRotation(
                navBarMode = NavBarMode.THREE_BUTTON,
                rotation = rot,
                dims = density3ThreeButtonDims,
            )
            assertEquals(NavBarStockConstants.MATCH_PARENT, win.widthPx)
            assertEquals(144, win.heightPx)
            assertEquals(NavBarGravity.BOTTOM, win.gravity)

            val insets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
                navBarMode = NavBarMode.THREE_BUTTON,
                rotation = rot,
                dims = density3ThreeButtonDims,
            )
            assertEquals(NavBarEdgeInsets(bottom = 144), insets.navigationBars)
            assertFalse(insets.navigationBarsSuppressScrim)
            assertFalse(insets.navigationBarsAnimateResizing)
            assertEquals(NavBarEdgeInsets(bottom = 144), insets.tappableElement)
            assertEquals(NavBarEdgeInsets(bottom = 144), insets.mandatorySystemGestures)
            assertEquals(NavBarEdgeInsets.NONE, insets.systemGesturesLeft)
            assertEquals(NavBarEdgeInsets.NONE, insets.systemGesturesRight)
        }

        // Landscape (ROTATION_90): right edge 144 px x MATCH_PARENT.
        val landWin = PhoneNavBarLayoutSpec.windowSpecForRotation(
            navBarMode = NavBarMode.THREE_BUTTON,
            rotation = NavBarStockConstants.ROTATION_90,
            dims = density3ThreeButtonDims,
        )
        assertEquals(144, landWin.widthPx)
        assertEquals(NavBarStockConstants.MATCH_PARENT, landWin.heightPx)
        assertEquals(NavBarGravity.END, landWin.gravity)
        val landInsets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
            navBarMode = NavBarMode.THREE_BUTTON,
            rotation = NavBarStockConstants.ROTATION_90,
            dims = density3ThreeButtonDims,
        )
        assertEquals(NavBarEdgeInsets(right = 144), landInsets.navigationBars)
        assertEquals(NavBarEdgeInsets(right = 144), landInsets.tappableElement)
        assertEquals(NavBarEdgeInsets(right = 144), landInsets.mandatorySystemGestures)

        // Seascape (ROTATION_270): left edge 144 px x MATCH_PARENT.
        val seaWin = PhoneNavBarLayoutSpec.windowSpecForRotation(
            navBarMode = NavBarMode.THREE_BUTTON,
            rotation = NavBarStockConstants.ROTATION_270,
            dims = density3ThreeButtonDims,
        )
        assertEquals(144, seaWin.widthPx)
        assertEquals(NavBarStockConstants.MATCH_PARENT, seaWin.heightPx)
        assertEquals(NavBarGravity.START, seaWin.gravity)
        val seaInsets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
            navBarMode = NavBarMode.THREE_BUTTON,
            rotation = NavBarStockConstants.ROTATION_270,
            dims = density3ThreeButtonDims,
        )
        assertEquals(NavBarEdgeInsets(left = 144), seaInsets.navigationBars)
        assertEquals(NavBarEdgeInsets(left = 144), seaInsets.tappableElement)
        assertEquals(NavBarEdgeInsets(left = 144), seaInsets.mandatorySystemGestures)
    }

    @Test
    fun cutoutExpandsNavBarAndMandatoryGestures_butNotTappableElement() {
        val cutout = NavBarEdgeInsets(left = 180, top = 0, right = 0, bottom = 0)
        val insets = PhoneNavBarLayoutSpec.insetsSpecForRotation(
            navBarMode = NavBarMode.THREE_BUTTON,
            rotation = NavBarStockConstants.ROTATION_270,
            dims = density3ThreeButtonDims,
            rotatedCutoutSafeInsets = cutout,
        )
        assertEquals(NavBarEdgeInsets(left = 180), insets.navigationBars)
        assertEquals(NavBarEdgeInsets(left = 180), insets.mandatorySystemGestures)
        assertEquals(NavBarEdgeInsets(left = 144), insets.tappableElement)
    }

    @Test
    fun visibilityPolicy_gestureMode_handleAndTouchability() {
        val normal = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.GESTURAL,
            sysuiFlags = 0L,
            imeDrawsImeNavBar = true,
        )
        assertTrue(normal.windowEnabled)
        assertTrue(normal.gestureHandleVisible)
        assertFalse(normal.touchableWholeFrame)
        assertFalse(normal.homeButtonVisible)
        assertFalse(normal.recentsButtonVisible)

        val homeDisabled = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.GESTURAL,
            sysuiFlags = NavBarSysUiFlags.HOME_DISABLED,
            imeDrawsImeNavBar = true,
        )
        assertFalse(homeDisabled.gestureHandleVisible)

        val navDisabled = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.GESTURAL,
            sysuiFlags = NavBarSysUiFlags.NAVIGATION_BAR_DISABLED,
            imeDrawsImeNavBar = true,
        )
        assertFalse(navDisabled.windowEnabled)
        assertFalse(navDisabled.gestureHandleVisible)
    }

    @Test
    fun visibilityPolicy_threeButtonMode_imeAndKeyguardStates() {
        val normal = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.THREE_BUTTON,
            sysuiFlags = 0L,
            imeDrawsImeNavBar = false,
        )
        assertTrue(normal.windowEnabled)
        assertTrue(normal.backButtonVisible)
        assertTrue(normal.homeButtonVisible)
        assertTrue(normal.recentsButtonVisible)
        assertTrue(normal.touchableWholeFrame)
        assertFalse(normal.backButtonRotatedForIme)
        assertFalse(normal.imeSwitcherVisible)

        // IME visible with back-dismiss and IME switcher enabled.
        val imeActive = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.THREE_BUTTON,
            sysuiFlags = NavBarSysUiFlags.IME_VISIBLE or
                NavBarSysUiFlags.BACK_DISMISS_IME or
                NavBarSysUiFlags.IME_SWITCHER_BUTTON_VISIBLE,
            imeDrawsImeNavBar = false,
        )
        assertTrue(imeActive.backButtonVisible)
        assertTrue(imeActive.backButtonRotatedForIme)
        assertTrue(imeActive.imeSwitcherVisible)
        assertTrue(imeActive.touchableWholeFrame)

        // Phone mode: A11y button takes precedence over IME switcher when both are active.
        val imeAndA11y = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.THREE_BUTTON,
            sysuiFlags = NavBarSysUiFlags.IME_SWITCHER_BUTTON_VISIBLE or
                NavBarSysUiFlags.A11Y_BUTTON_CLICKABLE,
            imeDrawsImeNavBar = false,
        )
        assertTrue(imeAndA11y.a11yButtonVisible)
        assertFalse(imeAndA11y.imeSwitcherVisible)

        // Keyguard bouncer shows only Back button.
        val bouncer = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.THREE_BUTTON,
            sysuiFlags = NavBarSysUiFlags.KEYGUARD_SHOWING or NavBarSysUiFlags.BOUNCER_SHOWING,
            imeDrawsImeNavBar = false,
        )
        assertTrue(bouncer.backButtonVisible)
        assertFalse(bouncer.homeButtonVisible)
        assertFalse(bouncer.recentsButtonVisible)

        // Notification shade expanded disables whole-frame touch capture.
        val shade = NavBarVisibilityPolicy.evaluate(
            navBarMode = NavBarMode.THREE_BUTTON,
            sysuiFlags = NavBarSysUiFlags.NOTIFICATION_PANEL_EXPANDED,
            imeDrawsImeNavBar = false,
        )
        assertFalse(shade.touchableWholeFrame)
    }

    @Test
    fun threeButtonOrder_matchesLauncher3Layoutters() {
        // Portrait default: Back, Home, Recents.
        assertEquals(
            listOf(ThreeButtonSlot.BACK, ThreeButtonSlot.HOME, ThreeButtonSlot.RECENTS),
            NavBarVisibilityPolicy.threeButtonOrder(
                rotation = NavBarStockConstants.ROTATION_0,
                flipBySetting = false,
                isRtl = false,
            ),
        )
        // Portrait flipped by setting: Recents, Home, Back.
        assertEquals(
            listOf(ThreeButtonSlot.RECENTS, ThreeButtonSlot.HOME, ThreeButtonSlot.BACK),
            NavBarVisibilityPolicy.threeButtonOrder(
                rotation = NavBarStockConstants.ROTATION_0,
                flipBySetting = true,
                isRtl = false,
            ),
        )
        // Landscape (ROTATION_90) default is reversed: Recents, Home, Back (top-to-bottom).
        assertEquals(
            listOf(ThreeButtonSlot.RECENTS, ThreeButtonSlot.HOME, ThreeButtonSlot.BACK),
            NavBarVisibilityPolicy.threeButtonOrder(
                rotation = NavBarStockConstants.ROTATION_90,
                flipBySetting = false,
                isRtl = false,
            ),
        )
        // Seascape (ROTATION_270) default is normal: Back, Home, Recents (top-to-bottom).
        assertEquals(
            listOf(ThreeButtonSlot.BACK, ThreeButtonSlot.HOME, ThreeButtonSlot.RECENTS),
            NavBarVisibilityPolicy.threeButtonOrder(
                rotation = NavBarStockConstants.ROTATION_270,
                flipBySetting = false,
                isRtl = false,
            ),
        )
    }
}
