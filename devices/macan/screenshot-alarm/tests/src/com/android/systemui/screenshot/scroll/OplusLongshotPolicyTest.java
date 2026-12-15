// SPDX-License-Identifier: Apache-2.0
package com.android.systemui.screenshot.scroll;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.android.systemui.screenshot.scroll.OplusLongshotPolicy.RectI;
import com.android.systemui.screenshot.scroll.OplusLongshotPolicy.RejectionReason;
import com.android.systemui.screenshot.scroll.OplusLongshotPolicy.SwipeTrajectory;

import org.junit.Test;

public class OplusLongshotPolicyTest {

    @Test
    public void stockLimitsMatchScreenshotApk() {
        assertEquals(36, OplusLongshotPolicy.MAX_CAPTURED_PAGES);
        assertEquals(78_643_200L, OplusLongshotPolicy.MAX_CAPTURED_PIXELS);
        assertEquals(65_000, OplusLongshotPolicy.MAX_STITCHED_HEIGHT_PX);
        assertEquals(16, OplusLongshotPolicy.SCROLL_KEEP_COUNT);
        assertEquals(9L, OplusLongshotPolicy.MOTION_INTERVAL_MS);
        assertEquals(3, OplusLongshotPolicy.MAX_SCROLL_RETRIES);
        assertEquals(10, OplusLongshotPolicy.BOTTOM_NET_ADVANCE_THRESHOLD_PX);

        // macan 1272w -> 78,643,200 / 1272 = 61,826 px (< 65,000 hard cap)
        assertEquals(61_826, OplusLongshotPolicy.computeMaxStitchedHeight(1272));
        // Narrower width caps at 65,000 px hard limit.
        assertEquals(65_000, OplusLongshotPolicy.computeMaxStitchedHeight(1080));
    }

    @Test
    public void swipeTrajectoryHasStockRangeInterpolationAndAntiFlingHold() {
        SwipeTrajectory first = OplusLongshotPolicy.computeSwipeTrajectory(
                1272, 2772, 120, 140, 3.0f, 0, true);
        assertEquals(1272 * 0.60f, first.x, 0.01f);
        assertTrue("Swipe must move upward (startY > endY)", first.startY > first.endY);
        assertEquals(OplusLongshotPolicy.SCROLL_KEEP_COUNT, first.holdSteps);
        assertTrue(first.moveSteps >= OplusLongshotPolicy.MIN_SCROLL_STEP_COUNT);
        assertEquals(first.moveSteps + first.holdSteps, first.moveYs.length);

        // All moveYs monotonically decrease from startY to endY.
        float prev = first.startY;
        for (int i = 0; i < first.moveSteps; i++) {
            assertTrue("Move Y must decrease monotonically", first.moveYs[i] <= prev + 0.01f);
            prev = first.moveYs[i];
        }
        // Final 16 hold points stay exactly at endY to cancel fling velocity.
        for (int i = 0; i < first.holdSteps; i++) {
            assertEquals(first.endY, first.moveYs[first.moveSteps + i], 0.001f);
        }

        // Subsequent scroll uses smaller step size (28dp vs 56dp) -> more move steps.
        SwipeTrajectory second = OplusLongshotPolicy.computeSwipeTrajectory(
                1272, 2772, 120, 140, 3.0f, 0, false);
        assertTrue(second.moveSteps > first.moveSteps);

        // Retry shifts startY/endY inward by scrollAgainOffset (5dp).
        SwipeTrajectory retry1 = OplusLongshotPolicy.computeSwipeTrajectory(
                1272, 2772, 120, 140, 3.0f, 1, false);
        assertEquals(first.startY - 15.0f, retry1.startY, 0.01f);
        assertEquals(first.endY + 15.0f, retry1.endY, 0.01f);
    }

    @Test
    public void scrollRectAppliesStockInsetsAndShrinksOnShortScreens() {
        RectI macan = OplusLongshotPolicy.computeScrollRect(1272, 2772, 120, 140, 3.0f);
        assertEquals(120 + 315, macan.top);
        assertEquals(2772 - 140 - 180, macan.bottom);

        // Short landscape usable area where 105dp+60dp > usableH/2 divides insets by 3.
        RectI landscape = OplusLongshotPolicy.computeScrollRect(2772, 900, 60, 60, 3.0f);
        assertEquals(60 + 105, landscape.top);
        assertEquals(900 - 60 - 60, landscape.bottom);
    }

    @Test
    public void preCaptureEligibilityMatchesStockRejections() {
        assertEquals(RejectionReason.KEYGUARD,
                OplusLongshotPolicy.checkPreCaptureEligibility(true, false, false, false, true));
        assertEquals(RejectionReason.MULTI_WINDOW,
                OplusLongshotPolicy.checkPreCaptureEligibility(false, true, false, false, true));
        assertEquals(RejectionReason.ONE_HANDED,
                OplusLongshotPolicy.checkPreCaptureEligibility(false, false, true, false, true));
        assertEquals(RejectionReason.SECURE,
                OplusLongshotPolicy.checkPreCaptureEligibility(false, false, false, true, true));
        assertEquals(RejectionReason.UNSUPPORTED,
                OplusLongshotPolicy.checkPreCaptureEligibility(false, false, false, false, false));
        assertEquals(RejectionReason.NONE,
                OplusLongshotPolicy.checkPreCaptureEligibility(false, false, false, false, true));
    }

    @Test
    public void landscapeSwipeAvoidsCenteredBottomOverlayPill() {
        // Macan landscape: 2780 x 1264, density=3.0, statusBar=72, navBar=72.
        // Floating Done/Cancel pill centered at bottom: ~[1030, 802, 1750, 1132].
        RectI overlay = new RectI(1030, 802, 1750, 1132);
        SwipeTrajectory traj = OplusLongshotPolicy.computeSwipeTrajectory(
                2780, 1264, 72, 72, 3.0f, 0, true, overlay);

        boolean hitsOverlayX = traj.x >= overlay.left && traj.x <= overlay.right;
        if (hitsOverlayX) {
            assertTrue("Swipe startY must stay strictly above overlay pill in landscape",
                    traj.startY < overlay.top);
        }
        assertTrue("Swipe must still scroll upward with meaningful span",
                traj.startY - traj.endY >= 120.0f);
        for (float y : traj.moveYs) {
            boolean pointInsideOverlay =
                    traj.x >= overlay.left && traj.x <= overlay.right
                            && y >= overlay.top && y <= overlay.bottom;
            assertTrue("No swipe move point may land inside the overlay pill",
                    !pointInsideOverlay);
        }

        // Extreme short landscape where clamping startY would leave < minSpan shifts X outside.
        RectI tallOverlay = new RectI(1000, 350, 1780, 1180);
        SwipeTrajectory shifted = OplusLongshotPolicy.computeSwipeTrajectory(
                2780, 1264, 72, 72, 3.0f, 0, true, tallOverlay);
        assertTrue("Must shift X outside overlay when vertical clearance is insufficient",
                shifted.x > tallOverlay.right || shifted.x < tallOverlay.left);
    }

    @Test
    public void secureLayersSuppressLongScreenshot() {
        assertTrue(OplusLongshotPolicy.shouldSuppressLongScreenshot(false, true));
        assertTrue(OplusLongshotPolicy.shouldSuppressLongScreenshot(true, false));
        assertTrue(OplusLongshotPolicy.shouldSuppressLongScreenshot(true, true));
        assertTrue(!OplusLongshotPolicy.shouldSuppressLongScreenshot(false, false));
    }
}
