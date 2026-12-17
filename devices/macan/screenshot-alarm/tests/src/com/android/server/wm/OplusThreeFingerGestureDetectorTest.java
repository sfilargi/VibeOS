// SPDX-License-Identifier: Apache-2.0
package com.android.server.wm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.android.server.wm.OplusThreeFingerGestureDetector.Action;
import com.android.server.wm.OplusThreeFingerGestureDetector.Result;

import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

public class OplusThreeFingerGestureDetectorTest {
    private static final int PORTRAIT_W = 1272;
    private static final int PORTRAIT_H = 2800;

    @Test
    public void validPortraitThreeFingerSwipeDownTriggersScreenshot() {
        OplusThreeFingerGestureDetector d = new OplusThreeFingerGestureDetector();
        float[] xs = {300f, 600f, 900f};
        float[] ysDown = {600f, 620f, 610f};
        float[] ysMove = {800f, 830f, 820f};
        float[] ysUp = {950f, 970f, 960f};

        assertEquals(Result.NONE, d.onPointerEvent(
                Action.DOWN, 1000L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_DOWN, 1050L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.PILFER_AND_COLLAPSE, d.onPointerEvent(
                Action.POINTER_DOWN, 1120L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.MOVE, 1160L, 3, xs, ysMove, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.TRIGGER_SCREENSHOT, d.onPointerEvent(
                Action.POINTER_UP, 1210L, 3, xs, ysUp, PORTRAIT_W, PORTRAIT_H, false));
    }

    @Test
    public void rejectsWhenThirdFingerDownExceeds200MsWindow() {
        OplusThreeFingerGestureDetector d = new OplusThreeFingerGestureDetector();
        float[] xs = {300f, 600f, 900f};
        float[] ysDown = {600f, 620f, 610f};
        float[] ysUp = {950f, 970f, 960f};

        d.onPointerEvent(Action.DOWN, 1000L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 1100L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        // 201 ms after 2nd finger down -> exceeds TIME_RESET_DELAY (200 ms)
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_DOWN, 1301L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_UP, 1400L, 3, xs, ysUp, PORTRAIT_W, PORTRAIT_H, false));
    }

    @Test
    public void rejectsSwipeUpAndShortDistanceAndShallowAngle() {
        OplusThreeFingerGestureDetector d = new OplusThreeFingerGestureDetector();
        float[] xs = {300f, 600f, 900f};

        // Swipe UP -> rejected
        float[] ysDown = {1000f, 1020f, 1010f};
        float[] ysUp = {600f, 620f, 610f};
        d.onPointerEvent(Action.DOWN, 100L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 150L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 200L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_UP, 300L, 3, xs, ysUp, PORTRAIT_W, PORTRAIT_H, false));

        // Short distance (<= 150 px) -> rejected
        float[] ysShort = {1150f, 1170f, 1160f};
        d.onPointerEvent(Action.DOWN, 500L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 550L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 600L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_UP, 700L, 3, xs, ysShort, PORTRAIT_W, PORTRAIT_H, false));

        // Shallow angle (< 20 deg: dx=600, dy=180 => ~16.7 deg) -> rejected
        float[] xsShallow = {900f, 1200f, 1500f};
        float[] ysShallow = {1180f, 1200f, 1190f};
        d.onPointerEvent(Action.DOWN, 1000L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 1050L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 1100L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_UP, 1200L, 3, xsShallow, ysShallow, PORTRAIT_W, PORTRAIT_H, false));
    }

    @Test
    public void fourthFingerAbortsTrackingImmediately() {
        OplusThreeFingerGestureDetector d = new OplusThreeFingerGestureDetector();
        float[] xs = {300f, 600f, 900f};
        float[] ysDown = {600f, 620f, 610f};
        float[] ysUp = {950f, 970f, 960f};

        d.onPointerEvent(Action.DOWN, 100L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        d.onPointerEvent(Action.POINTER_DOWN, 150L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertEquals(Result.PILFER_AND_COLLAPSE, d.onPointerEvent(
                Action.POINTER_DOWN, 200L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.CANCELLED, d.onPointerEvent(
                Action.POINTER_DOWN, 250L, 4, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false));
        assertEquals(Result.NONE, d.onPointerEvent(
                Action.POINTER_UP, 300L, 3, xs, ysUp, PORTRAIT_W, PORTRAIT_H, false));
    }

    @Test
    public void landscapeSpreadLimitMatchesStock80PercentHeight() {
        // Landscape: width=2800, height=1272 -> max spread = 0.8 * 1272 = 1017.6 px
        float[] xsOk = {800f, 1200f, 1600f}; // spread 800 <= 1017.6
        float[] ys = {400f, 400f, 400f};
        assertTrue(OplusThreeFingerGestureDetector.checkThreeDistanceRange(
                xsOk, ys, 2800, 1272, true));

        float[] xsTooWide = {400f, 1200f, 1800f}; // spread 1400 > 1017.6
        assertFalse(OplusThreeFingerGestureDetector.checkThreeDistanceRange(
                xsTooWide, ys, 2800, 1272, true));
    }

    @Test
    public void exclusionsAndNoPilferAllowlistMatchStock() {
        assertTrue(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, false, false, false));
        assertFalse(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                false, false, false, false, false));
        assertFalse(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, true, false, false, false));
        assertFalse(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, true, false, false));
        // Game mode active only blocks when game-mode prevent switch is also ON
        assertTrue(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, false, true, false));
        assertFalse(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, false, true, true));
        // Suppressed during Setup Wizard (user_setup_complete == 0)
        assertFalse(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, false, false, false, false));
        assertTrue(OplusThreeFingerGestureDetector.shouldAllowThreeFingerGesture(
                true, false, false, false, false, true));

        final String sampleXml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<filter-conf>\n"
                + "  <allowpackage>com.PigeonGames.Phigros</allowpackage>\n"
                + "  <allowpackage>com.tencent.ig</allowpackage>\n"
                + "  <allowpackage>me.mugzone.malody</allowpackage>\n"
                + "  <allowforceinjectbackpackage>com.oplus.cast</allowforceinjectbackpackage>\n"
                + "</filter-conf>\n";
        final Set<String> parsed;
        try {
            parsed = OplusThreeFingerGestureDetector.parseNoPilferPackages(
                    new ByteArrayInputStream(sampleXml.getBytes(StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        assertEquals(3, parsed.size());
        assertTrue(OplusThreeFingerGestureDetector.shouldSkipPilfer(parsed, "com.PigeonGames.Phigros"));
        assertTrue(OplusThreeFingerGestureDetector.shouldSkipPilfer(parsed, "com.tencent.ig"));
        assertTrue(OplusThreeFingerGestureDetector.shouldSkipPilfer(parsed, "me.mugzone.malody"));
        assertFalse(OplusThreeFingerGestureDetector.shouldSkipPilfer(parsed, "com.oplus.cast"));
        assertFalse(OplusThreeFingerGestureDetector.shouldSkipPilfer(parsed, "com.android.settings"));
        assertFalse(OplusThreeFingerGestureDetector.shouldSkipPilfer(null, "com.tencent.ig"));
    }

    @Test
    public void parsesStockGesturePackageListCompletely() throws IOException {
        final String top = System.getProperty("vibeos.top", ".");
        final File staged = new File(top,
                "vendor/oneplus/macan/ports/product/etc/permissions/sys_input_gesture_package_list.xml");
        Assume.assumeTrue("Staged stock XML not present (run `./vos blobs ports macan`)",
                staged.isFile());

        final Set<String> pkgs = OplusThreeFingerGestureDetector.loadNoPilferPackages(staged);
        assertEquals(43, pkgs.size());
        assertTrue(pkgs.contains("com.roblox.client"));
        assertTrue(pkgs.contains("com.gamestar.perfectpiano"));
        assertTrue(pkgs.contains("game.taptap.morizero.milthm"));
        assertTrue(pkgs.contains("me.mugzone.malody"));
        assertFalse("Old typo must not be present", pkgs.contains("com.mugzone.malody"));
        assertTrue(pkgs.contains("com.tencent.tmgp.speedmobile"));
        assertTrue(pkgs.contains("com.antutu.ABenchMark"));
        assertTrue(pkgs.contains("android.view.surfacecontrol.cts"));
        assertFalse("Non-<allowpackage> tags must be ignored", pkgs.contains("com.oplus.cast"));
    }

    @Test
    public void parseRejectsMissingOrInvalidGestureXml() {
        try {
            OplusThreeFingerGestureDetector.loadNoPilferPackages(
                    new File("/nonexistent/sys_input_gesture_package_list.xml"));
            fail("Expected IOException for missing file");
        } catch (IOException expected) {
            // expected
        }
        try {
            OplusThreeFingerGestureDetector.parseNoPilferPackages(
                    new ByteArrayInputStream("<wrong-root/>".getBytes(StandardCharsets.UTF_8)));
            fail("Expected IOException for wrong root element");
        } catch (IOException expected) {
            // expected
        }
    }

    @Test
    public void isTrackingReflectsThreeFingerSessionState() {
        OplusThreeFingerGestureDetector d = new OplusThreeFingerGestureDetector();
        float[] xs = {300f, 600f, 900f};
        float[] ysDown = {600f, 620f, 610f};
        float[] ysUp = {950f, 970f, 960f};

        assertFalse(d.isTracking());
        d.onPointerEvent(Action.DOWN, 100L, 1, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertFalse(d.isTracking());
        d.onPointerEvent(Action.POINTER_DOWN, 140L, 2, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertFalse(d.isTracking());
        d.onPointerEvent(Action.POINTER_DOWN, 180L, 3, xs, ysDown, PORTRAIT_W, PORTRAIT_H, false);
        assertTrue(d.isTracking());
        d.onPointerEvent(Action.POINTER_UP, 260L, 3, xs, ysUp, PORTRAIT_W, PORTRAIT_H, false);
        assertFalse(d.isTracking());
    }
}
