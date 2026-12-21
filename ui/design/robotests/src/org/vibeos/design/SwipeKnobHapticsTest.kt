/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * SwipeKnob plays standard AOSP slider/gesture haptics:
 * [HapticFeedbackConstants.SEGMENT_FREQUENT_TICK] per step of travel and
 * [HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE] at the activation end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class SwipeKnobHapticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var view: View
    private var completed = false

    private fun setTrack() {
        composeRule.setContent {
            view = LocalView.current
            VibeTheme {
                SwipeTrack(
                    direction = SwipeDirection.Right,
                    length = 300.dp,
                    goalIcon = VibeIcons.Camera,
                    contentDescription = "Swipe right",
                    modifier = Modifier,
                    onComplete = { completed = true },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun partialSwipeTicksWithSegmentFrequentTick() {
        setTrack()
        composeRule.onNodeWithContentDescription("Swipe right").performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 250f)
        }
        composeRule.waitForIdle()
        assertEquals(
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK,
            shadowOf(view).lastHapticFeedbackPerformed(),
        )
    }

    @Test
    fun fullSwipeEndsWithGestureThresholdActivateAndCompletes() {
        setTrack()
        composeRule.onNodeWithContentDescription("Swipe right").performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 2000f)
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE,
            shadowOf(view).lastHapticFeedbackPerformed(),
        )
        assertTrue(completed)
    }
}
