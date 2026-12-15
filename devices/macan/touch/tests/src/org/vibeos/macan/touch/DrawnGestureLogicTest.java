// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Host JUnit tests for {@link DrawnGestureLogic} and combined node 21/node 2 logic (W4.5). */
public final class DrawnGestureLogicTest {

    private static DrawnGestureLogic.GestureConfig emptyConfig(boolean master) {
        return new DrawnGestureLogic.GestureConfig(
                master, false, false, false,
                false, DrawnGestureLogic.ActionSpec.NONE,
                false, DrawnGestureLogic.ActionSpec.NONE,
                false, DrawnGestureLogic.ActionSpec.NONE);
    }

    @Test
    public void node21BitsMatchStockExactValues() {
        assertEquals(0x4, DrawnGestureLogic.MASK_V);
        assertEquals(0x8, DrawnGestureLogic.MASK_UP_V);
        assertEquals(0x10, DrawnGestureLogic.MASK_RIGHT_ARROW);
        assertEquals(0x20, DrawnGestureLogic.MASK_LEFT_ARROW);
        assertEquals(0x40, DrawnGestureLogic.MASK_O);
        assertEquals(0x80, DrawnGestureLogic.MASK_DOUBLE_SWIPE);
        assertEquals(0xB0, DrawnGestureLogic.MASK_MUSIC);
        assertEquals(0x1000, DrawnGestureLogic.MASK_M);
        assertEquals(0x2000, DrawnGestureLogic.MASK_W);
        assertEquals(0x30FC, DrawnGestureLogic.DRAWN_MASK_ALL);

        // Drawn mask must be strictly disjoint from SystemUI bits (0x2, 0x10000, 0x800000).
        int sysUiBits = GestureLogic.MASK_DOUBLE_TAP
                | GestureLogic.MASK_SINGLE_TAP
                | GestureLogic.MASK_SWIPE_UP;
        assertEquals(0, DrawnGestureLogic.DRAWN_MASK_ALL & sysUiBits);
    }

    @Test
    public void combinedMaskPreservesTapToWakeAndAodSingleTap() {
        // Default state (no drawn gestures): TapToWake stays exact 2.
        assertEquals(0x2, GestureLogic.computeGestureMask(true, false, true, 0));

        // TapToWake + O (0x40) + V (0x4) = 0x46 (70).
        int ov = DrawnGestureLogic.MASK_O | DrawnGestureLogic.MASK_V;
        assertEquals(0x46, GestureLogic.computeGestureMask(true, false, true, ov));

        // AOD single tap (secure) + O + V + music (0xB0) = 0x810000 | 0xF4 = 0x8100F4.
        // Double-tap bit 0x2 must remain cleared in single-tap mode.
        int ovm = ov | DrawnGestureLogic.MASK_MUSIC;
        int combined = GestureLogic.computeGestureMask(true, true, true, ovm);
        assertEquals(0x8100F4, combined);
        assertEquals(0, combined & GestureLogic.MASK_DOUBLE_TAP);

        // Drawn gestures enabled while double tap and AOD are both off: node 21 has only drawn bits.
        assertEquals(0x40, GestureLogic.computeGestureMask(false, false, false,
                DrawnGestureLogic.MASK_O));
        assertTrue(GestureLogic.shouldArmGestureEnable(false, false, DrawnGestureLogic.MASK_O));
        assertFalse(GestureLogic.shouldArmGestureEnable(false, false, 0));

        // Bogus bits outside DRAWN_MASK_ALL (e.g. 0x2 or 0x800000) in drawnMask are masked out.
        assertEquals(0x10000, GestureLogic.computeGestureMask(false, true, false, 0x2 | 0x800000));
    }

    @Test
    public void parseNode2FullSixPointsClockwiseAndDevice() {
        GestureLogic.GestureEvent o = GestureLogic.parseGestureEvent(
                "6,400:900,600:700,800:900,600:1100,400:900,410:890,1,0\n");
        assertEquals(DrawnGestureLogic.TYPE_O, o.type);
        assertTrue(o.hasPoint);
        assertEquals(6, o.pointCount);
        assertEquals(400, o.x);
        assertEquals(900, o.y);
        assertEquals(600, o.pointsX[1]);
        assertEquals(700, o.pointsY[1]);
        assertEquals(410, o.pointsX[5]);
        assertEquals(890, o.pointsY[5]);
        assertEquals(1, o.clockwise);
        assertEquals(0, o.device);

        // Counter-clockwise O with 0 clockwise flag.
        GestureLogic.GestureEvent ccw = GestureLogic.parseGestureEvent(
                "6,100:200,110:210,120:220,130:230,140:240,150:250,0,0");
        assertEquals(0, ccw.clockwise);
        assertEquals(0, ccw.device);

        // Short format without clockwise/device still works.
        GestureLogic.GestureEvent shortEv = GestureLogic.parseGestureEvent("2,500:800,600:1200");
        assertEquals(DrawnGestureLogic.TYPE_V, shortEv.type);
        assertEquals(2, shortEv.pointCount);
        assertEquals(-1, shortEv.clockwise);
        assertEquals(-1, shortEv.device);
    }

    @Test
    public void configMaskAndActionResolution() {
        DrawnGestureLogic.ActionSpec calc =
                DrawnGestureLogic.ActionSpec.openApp("com.android.calculator2",
                        "com.android.calculator2.Calculator");
        DrawnGestureLogic.ActionSpec call =
                DrawnGestureLogic.ActionSpec.call("Alice", "+15551234567");

        DrawnGestureLogic.GestureConfig cfg = new DrawnGestureLogic.GestureConfig(
                true,
                true,   // O
                true,   // V
                true,   // music (||, <, >)
                true, calc,                          // ^ bound & on
                true, DrawnGestureLogic.ActionSpec.NONE, // M on but unbound -> ignored!
                true, call);                         // W bound & on

        // M must NOT set bit 0x1000 because it has no bound action.
        int expectedMask = DrawnGestureLogic.MASK_O
                | DrawnGestureLogic.MASK_V
                | DrawnGestureLogic.MASK_MUSIC
                | DrawnGestureLogic.MASK_UP_V
                | DrawnGestureLogic.MASK_W;
        assertEquals(expectedMask, cfg.computeDrawnMask());

        assertEquals(DrawnGestureLogic.ActionSpec.CAMERA,
                cfg.resolveAction(DrawnGestureLogic.TYPE_O));
        assertEquals(DrawnGestureLogic.ActionSpec.FLASHLIGHT,
                cfg.resolveAction(DrawnGestureLogic.TYPE_V));
        assertEquals(DrawnGestureLogic.ActionSpec.MUSIC_PLAY_PAUSE,
                cfg.resolveAction(DrawnGestureLogic.TYPE_DOUBLE_SWIPE));
        // Stock: type 4 = Right arrow (>) = next track; type 5 = Left arrow (<) = previous track.
        assertEquals(DrawnGestureLogic.ActionSpec.MUSIC_NEXT,
                cfg.resolveAction(DrawnGestureLogic.TYPE_RIGHT_ARROW));
        assertEquals(DrawnGestureLogic.ActionSpec.MUSIC_PREVIOUS,
                cfg.resolveAction(DrawnGestureLogic.TYPE_LEFT_ARROW));
        assertEquals(calc, cfg.resolveAction(DrawnGestureLogic.TYPE_UP_V));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                cfg.resolveAction(DrawnGestureLogic.TYPE_M));
        assertEquals(call, cfg.resolveAction(DrawnGestureLogic.TYPE_W));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                cfg.resolveAction(DrawnGestureLogic.TYPE_HEART));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                cfg.resolveAction(DrawnGestureLogic.TYPE_NOTE));

        // Master off disables all drawn gestures.
        DrawnGestureLogic.GestureConfig masterOff = new DrawnGestureLogic.GestureConfig(
                false, true, true, true, true, calc, true, DrawnGestureLogic.ActionSpec.UNLOCK,
                true, call);
        assertEquals(0, masterOff.computeDrawnMask());
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                masterOff.resolveAction(DrawnGestureLogic.TYPE_O));
    }

    @Test
    public void wakeKeyguardDeferralAndMusicPoliciesMatchStock() {
        // Flashlight: no wake, no keyguard dismiss, no defer.
        assertFalse(DrawnGestureLogic.ActionSpec.FLASHLIGHT.requiresWakeUp());
        assertFalse(DrawnGestureLogic.ActionSpec.FLASHLIGHT.requiresDismissKeyguard(true));
        assertFalse(DrawnGestureLogic.ActionSpec.FLASHLIGHT.requiresDismissKeyguard(false));
        assertFalse(DrawnGestureLogic.ActionSpec.FLASHLIGHT.defersWhileKeyguardSecureLocked());

        // Music controls: no wake, no keyguard dismiss; next/prev require active music, play/pause does not.
        assertFalse(DrawnGestureLogic.ActionSpec.MUSIC_PLAY_PAUSE.requiresWakeUp());
        assertFalse(DrawnGestureLogic.ActionSpec.MUSIC_PLAY_PAUSE.requiresActiveMusic());
        assertTrue(DrawnGestureLogic.ActionSpec.MUSIC_NEXT.requiresActiveMusic());
        assertTrue(DrawnGestureLogic.ActionSpec.MUSIC_PREVIOUS.requiresActiveMusic());

        // Camera: wakes screen; dismisses keyguard ONLY when insecure (secure uses STILL_IMAGE_CAMERA_SECURE).
        assertTrue(DrawnGestureLogic.ActionSpec.CAMERA.requiresWakeUp());
        assertFalse(DrawnGestureLogic.ActionSpec.CAMERA.requiresDismissKeyguard(true));
        assertTrue(DrawnGestureLogic.ActionSpec.CAMERA.requiresDismissKeyguard(false));
        assertFalse(DrawnGestureLogic.ActionSpec.CAMERA.defersWhileKeyguardSecureLocked());

        // Unlock: wakes + dismisses keyguard, no post-unlock deferral.
        assertTrue(DrawnGestureLogic.ActionSpec.UNLOCK.requiresWakeUp());
        assertTrue(DrawnGestureLogic.ActionSpec.UNLOCK.requiresDismissKeyguard(true));
        assertFalse(DrawnGestureLogic.ActionSpec.UNLOCK.defersWhileKeyguardSecureLocked());

        // OpenApp & Call: wake + dismiss keyguard + defer until USER_PRESENT when secure & locked.
        DrawnGestureLogic.ActionSpec app = DrawnGestureLogic.ActionSpec.openApp("a.b", "a.b.Main");
        DrawnGestureLogic.ActionSpec call = DrawnGestureLogic.ActionSpec.call("Bob", "12345");
        assertTrue(app.requiresWakeUp());
        assertTrue(app.requiresDismissKeyguard(true));
        assertTrue(app.defersWhileKeyguardSecureLocked());
        assertTrue(call.requiresWakeUp());
        assertTrue(call.requiresDismissKeyguard(true));
        assertTrue(call.defersWhileKeyguardSecureLocked());
    }

    @Test
    public void customActionEncodingRoundTrip() {
        assertEquals("", DrawnGestureLogic.encodeCustomAction(DrawnGestureLogic.ActionSpec.NONE));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                DrawnGestureLogic.decodeCustomAction(null));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                DrawnGestureLogic.decodeCustomAction(""));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                DrawnGestureLogic.decodeCustomAction("garbage"));

        String u = DrawnGestureLogic.encodeCustomAction(DrawnGestureLogic.ActionSpec.UNLOCK);
        assertEquals("unlock", u);
        assertEquals(DrawnGestureLogic.ActionSpec.UNLOCK,
                DrawnGestureLogic.decodeCustomAction(u));

        DrawnGestureLogic.ActionSpec app = DrawnGestureLogic.ActionSpec.openApp(
                "com.example.pkg", "com.example.pkg.MainActivity");
        String encodedApp = DrawnGestureLogic.encodeCustomAction(app);
        assertEquals("app:com.example.pkg/com.example.pkg.MainActivity", encodedApp);
        assertEquals(app, DrawnGestureLogic.decodeCustomAction(encodedApp));
        // Shorthand relative class name expands properly.
        assertEquals(app, DrawnGestureLogic.decodeCustomAction("app:com.example.pkg/.MainActivity"));
        // Malformed app strings return NONE.
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                DrawnGestureLogic.decodeCustomAction("app:noslash"));
        assertEquals(DrawnGestureLogic.ActionSpec.NONE,
                DrawnGestureLogic.decodeCustomAction("app:/onlyclass"));

        DrawnGestureLogic.ActionSpec call = DrawnGestureLogic.ActionSpec.call(
                "Doe, Jane", "+1 (555) 010-9999");
        String encodedCall = DrawnGestureLogic.encodeCustomAction(call);
        assertEquals(call, DrawnGestureLogic.decodeCustomAction(encodedCall));

        // Call without display name still decodes.
        DrawnGestureLogic.ActionSpec numOnly = DrawnGestureLogic.decodeCustomAction("call:5551234");
        assertEquals(DrawnGestureLogic.ActionKind.CALL, numOnly.kind);
        assertEquals("", numOnly.arg1);
        assertEquals("5551234", numOnly.arg2);
    }

    @Test
    public void unlockUsedByOtherMutualExclusion() {
        DrawnGestureLogic.GestureConfig cfg = new DrawnGestureLogic.GestureConfig(
                true, false, false, false,
                true, DrawnGestureLogic.ActionSpec.UNLOCK,
                false, DrawnGestureLogic.ActionSpec.NONE,
                false, DrawnGestureLogic.ActionSpec.NONE);
        assertFalse(cfg.isUnlockUsedByOther(DrawnGestureLogic.TYPE_UP_V));
        assertTrue(cfg.isUnlockUsedByOther(DrawnGestureLogic.TYPE_M));
        assertTrue(cfg.isUnlockUsedByOther(DrawnGestureLogic.TYPE_W));

        // Turning off the gesture bound to UNLOCK frees UNLOCK for other custom gestures (B-11).
        DrawnGestureLogic.GestureConfig disabledUnlock = new DrawnGestureLogic.GestureConfig(
                true, false, false, false,
                false, DrawnGestureLogic.ActionSpec.UNLOCK,
                false, DrawnGestureLogic.ActionSpec.NONE,
                false, DrawnGestureLogic.ActionSpec.NONE);
        assertFalse(disabledUnlock.isUnlockUsedByOther(DrawnGestureLogic.TYPE_UP_V));
        assertFalse(disabledUnlock.isUnlockUsedByOther(DrawnGestureLogic.TYPE_M));
        assertFalse(disabledUnlock.isUnlockUsedByOther(DrawnGestureLogic.TYPE_W));

        assertFalse(emptyConfig(true).isUnlockUsedByOther(DrawnGestureLogic.TYPE_M));
    }

    @Test
    public void highTempTorchBlockMatchesTorchHeatHardTier() {
        assertFalse(DrawnGestureLogic.isTorchBlockedByHighTemp(0, 0));
        assertTrue(DrawnGestureLogic.isTorchBlockedByHighTemp(1, 0));
        assertTrue(DrawnGestureLogic.isTorchBlockedByHighTemp(0, 1));
        assertTrue(DrawnGestureLogic.isTorchBlockedByHighTemp(1, 1));
        assertFalse(DrawnGestureLogic.isTorchBlockedByHighTemp(2, 0));
    }

    @Test
    public void torchStrengthValidation() {
        // macan: default=2, max=4.
        assertEquals(4, DrawnGestureLogic.validateTorchStrengthLevel(4, 2, 4));
        assertEquals(1, DrawnGestureLogic.validateTorchStrengthLevel(1, 2, 4));
        assertEquals(2, DrawnGestureLogic.validateTorchStrengthLevel(0, 2, 4));
        assertEquals(2, DrawnGestureLogic.validateTorchStrengthLevel(-1, 2, 4));
        assertEquals(2, DrawnGestureLogic.validateTorchStrengthLevel(5, 2, 4));
        assertEquals(1, DrawnGestureLogic.validateTorchStrengthLevel(3, 1, 1));
    }
}
