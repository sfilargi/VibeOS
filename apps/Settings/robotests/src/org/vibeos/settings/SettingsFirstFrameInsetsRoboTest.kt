/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.Insets as AndroidInsets
import android.view.View
import android.view.WindowInsets as AndroidWindowInsets
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verifies that VibeOS screens position headers, back buttons, pinned bars, and lists using
 * layout-phase window insets on the **first** layout pass after `dispatchApplyWindowInsets`
 * without waiting for a recomposition frame (`mainClock.autoAdvance = false`).
 *
 * Mirrors `ViewRootImpl.performTraversals` (`ViewRootImpl.java:4366-4368`): initial composition
 * happens inside `host.dispatchAttachedToWindow()` before `dispatchApplyInsets(host)` delivers
 * non-zero status bar / display cutout insets. Reading insets during composition causes frame 1
 * to draw at the mockup 40 dp offset instead of the real status bar height.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class SettingsFirstFrameInsetsRoboTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun setMainScreenPlacesHeaderPinnedPillAndListOnFirstLayoutPassWithoutRecomposition() {
        composeRule.mainClock.autoAdvance = false
        try {
            var hostView: View? = null
            var densityPx = 3f
            composeRule.setContent {
                hostView = LocalView.current
                densityPx = LocalDensity.current.density
                VibeTheme {
                    SetMainScreen(
                        state = SettingsUiState(
                            account = AccountBannerState(
                                initial = "Y",
                                title = "Your account",
                                subtitle = "you@example.com",
                            ),
                        ),
                    )
                }
            }

            // Deliver macan's 47 dp status bar inset after initial composition, matching
            // ViewRootImpl.performTraversals (dispatchAttachedToWindow -> dispatchApplyInsets),
            // and run a synchronous layout pass WITHOUT advancing the Compose frame clock.
            val statusBarTopDp = 47f
            val statusBarTopPx = (statusBarTopDp * densityPx).toInt()
            val extraDp = statusBarTopDp - 40f // 7 dp
            composeRule.runOnUiThread {
                val view = requireNotNull(hostView) { "Compose host view not captured" }
                val insets = AndroidWindowInsets.Builder()
                    .setInsets(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setInsetsIgnoringVisibility(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setVisible(AndroidWindowInsets.Type.statusBars(), true)
                    .build()
                view.dispatchApplyWindowInsets(insets)
                val w = view.width.takeIf { it > 0 } ?: (424f * densityPx).toInt()
                val h = view.height.takeIf { it > 0 } ?: (933f * densityPx).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }

            val backBounds = composeRule.onNodeWithContentDescription("Home")
                .fetchSemanticsNode().boundsInRoot
            val pillBounds = composeRule.onNodeWithText("Search settings")
                .fetchSemanticsNode().boundsInRoot
            val firstRowBounds = composeRule.onNodeWithText("Your account")
                .fetchSemanticsNode().boundsInRoot

            assertEquals(
                "Back/Home button top must reflect 47 dp status bar on frame 1 (no recomposition)",
                statusBarTopDp,
                backBounds.top / densityPx,
                0.5f,
            )
            assertEquals(
                "Pinned search pill must sit at headerHeight (104 dp) + 7 dp = 111 dp on frame 1",
                104f + extraDp,
                pillBounds.top / densityPx,
                0.5f,
            )
            // First row sits below header (111 dp) + pinned pill (52 dp) + pinnedBottomGap (12 dp) = 175 dp.
            assertEquals(
                "First list row must sit at 175 dp on frame 1",
                104f + extraDp + 52f + 12f,
                firstRowBounds.top / densityPx,
                0.5f,
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun listScreenPlacesHeaderAndContentOnFirstLayoutPassWithTallPixelInset() {
        composeRule.mainClock.autoAdvance = false
        try {
            var hostView: View? = null
            var densityPx = 3f
            composeRule.setContent {
                hostView = LocalView.current
                densityPx = LocalDensity.current.density
                VibeTheme {
                    SetDisplayScreen(
                        state = DisplayState(
                            brightnessPercent = 65,
                            autoBrightness = true,
                        ),
                    )
                }
            }

            // Deliver a Pixel-like 65 dp status bar inset after composition without advancing clock.
            val statusBarTopDp = 65f
            val statusBarTopPx = (statusBarTopDp * densityPx).toInt()
            val extraDp = statusBarTopDp - 40f // 25 dp
            composeRule.runOnUiThread {
                val view = requireNotNull(hostView) { "Compose host view not captured" }
                val insets = AndroidWindowInsets.Builder()
                    .setInsets(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setInsetsIgnoringVisibility(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setVisible(AndroidWindowInsets.Type.statusBars(), true)
                    .build()
                view.dispatchApplyWindowInsets(insets)
                val w = view.width.takeIf { it > 0 } ?: (424f * densityPx).toInt()
                val h = view.height.takeIf { it > 0 } ?: (933f * densityPx).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }

            val backBounds = composeRule.onNodeWithContentDescription("Back")
                .fetchSemanticsNode().boundsInRoot
            val brightnessBounds = composeRule.onNodeWithText("Brightness")
                .fetchSemanticsNode().boundsInRoot

            assertEquals(
                "Back button top must reflect 65 dp status bar on frame 1 (no recomposition)",
                statusBarTopDp,
                backBounds.top / densityPx,
                0.5f,
            )
            // SettingsLevel adds 16 dp internal top padding (SettingsV5Parts.kt:238) below listTop.
            assertEquals(
                "ListScreen Brightness label must sit at listTop (120 dp) + 25 dp + 16 dp = 161 dp on frame 1",
                120f + extraDp + 16f,
                brightnessBounds.top / densityPx,
                0.5f,
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun displayCutoutTallerThanStatusBarMovesHeaderOnFirstLayoutPass() {
        composeRule.mainClock.autoAdvance = false
        try {
            var hostView: View? = null
            var densityPx = 3f
            composeRule.setContent {
                hostView = LocalView.current
                densityPx = LocalDensity.current.density
                VibeTheme {
                    SetDisplayScreen(
                        state = DisplayState(
                            brightnessPercent = 65,
                            autoBrightness = true,
                        ),
                    )
                }
            }

            // Deliver a 54 dp top display cutout with a shorter 24 dp status bar; the union
            // must push the header down by 14 dp (54 - 40) on the first layout pass.
            val cutoutTopDp = 54f
            val cutoutTopPx = (cutoutTopDp * densityPx).toInt()
            val statusTopPx = (24f * densityPx).toInt()
            val extraDp = cutoutTopDp - 40f // 14 dp
            composeRule.runOnUiThread {
                val view = requireNotNull(hostView) { "Compose host view not captured" }
                val insets = AndroidWindowInsets.Builder()
                    .setInsets(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusTopPx, 0, 0),
                    )
                    .setInsetsIgnoringVisibility(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusTopPx, 0, 0),
                    )
                    .setInsets(
                        AndroidWindowInsets.Type.displayCutout(),
                        AndroidInsets.of(0, cutoutTopPx, 0, 0),
                    )
                    .setVisible(AndroidWindowInsets.Type.statusBars(), true)
                    .build()
                view.dispatchApplyWindowInsets(insets)
                val w = view.width.takeIf { it > 0 } ?: (424f * densityPx).toInt()
                val h = view.height.takeIf { it > 0 } ?: (933f * densityPx).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }

            val backBounds = composeRule.onNodeWithContentDescription("Back")
                .fetchSemanticsNode().boundsInRoot
            val brightnessBounds = composeRule.onNodeWithText("Brightness")
                .fetchSemanticsNode().boundsInRoot

            assertEquals(
                "Back button top must clear 54 dp top cutout on frame 1",
                cutoutTopDp,
                backBounds.top / densityPx,
                0.5f,
            )
            // SettingsLevel adds 16 dp internal top padding (SettingsV5Parts.kt:238) below listTop.
            assertEquals(
                "ListScreen Brightness label must sit at 120 + 14 + 16 = 150 dp on frame 1",
                120f + extraDp + 16f,
                brightnessBounds.top / densityPx,
                0.5f,
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }
}
