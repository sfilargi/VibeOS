// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Host JUnit tests for {@link GestureLogic} (W4.6, W4.7, W4.9). */
public final class GestureLogicTest {

    // --- W4.6 tests ---

    @Test
    public void node39SingleTapCapability() {
        assertTrue(GestureLogic.supportsSingleTapNode39("65536,"));
        assertTrue(GestureLogic.supportsSingleTapNode39("65536,0\n"));
        assertTrue(GestureLogic.supportsSingleTapNode39("65537"));
        assertFalse(GestureLogic.supportsSingleTapNode39("0,"));
        assertFalse(GestureLogic.supportsSingleTapNode39("2,"));
        assertFalse(GestureLogic.supportsSingleTapNode39(""));
        assertFalse(GestureLogic.supportsSingleTapNode39(null));
        assertFalse(GestureLogic.supportsSingleTapNode39("abc,"));
    }

    @Test
    public void aodSingleTapActiveRulesAndTapToWakeUntouchedByDefault() {
        // Fresh default: AOD off, DOZE_TAP_SCREEN_GESTURE off -> inactive (TapToWake untouched).
        assertFalse(GestureLogic.isAodSingleTapActive(
                false, GestureLogic.OEM_AOD_SINGLE_TAP_DEFAULT, false, true));

        // AOD on + stock default oem bitfield (0x800) -> active.
        assertTrue(GestureLogic.isAodSingleTapActive(
                true, GestureLogic.OEM_AOD_SINGLE_TAP_DEFAULT, false, true));

        // AOD on, but user cleared bit 0x800 -> inactive.
        assertFalse(GestureLogic.isAodSingleTapActive(true, 0, false, true));

        // AOD off, user enabled DOZE_TAP_SCREEN_GESTURE -> active.
        assertTrue(GestureLogic.isAodSingleTapActive(false, 0, true, true));

        // Panel lacks node 39 bit 0x10000 -> never active.
        assertFalse(GestureLogic.isAodSingleTapActive(
                true, GestureLogic.OEM_AOD_SINGLE_TAP_DEFAULT, true, false));
    }

    @Test
    public void oemBitfieldPreservesOtherBits() {
        int otherBits = 0x15;
        int set = GestureLogic.withOemAodSingleTapBit(otherBits, true);
        assertEquals(0x815, set);
        int cleared = GestureLogic.withOemAodSingleTapBit(set, false);
        assertEquals(0x15, cleared);
    }

    @Test
    public void gestureMaskMatchesStockModes() {
        // TapToWake only (default when AOD is off): exact 0x2.
        assertEquals(0x2, GestureLogic.computeGestureMask(true, false, true));
        assertEquals(0x2, GestureLogic.computeGestureMask(true, false, false));
        assertEquals(0, GestureLogic.computeGestureMask(false, false, true));

        // AOD single tap active, insecure lockscreen: 0x10000 (0x2 cleared, 0x800000 cleared).
        assertEquals(0x10000, GestureLogic.computeGestureMask(true, true, false));
        assertEquals(0x10000, GestureLogic.computeGestureMask(false, true, false));

        // AOD single tap active, secure lockscreen: 0x10000 | 0x800000 = 0x810000.
        assertEquals(0x810000, GestureLogic.computeGestureMask(true, true, true));
        assertEquals(0x810000, GestureLogic.computeGestureMask(false, true, true));
    }

    @Test
    public void node1EnableRule() {
        assertFalse(GestureLogic.shouldArmGestureEnable(false, false));
        assertTrue(GestureLogic.shouldArmGestureEnable(true, false));
        assertTrue(GestureLogic.shouldArmGestureEnable(false, true));
        assertTrue(GestureLogic.shouldArmGestureEnable(true, true));
    }

    @Test
    public void parseNode2Coordinate() {
        GestureLogic.GestureEvent e = GestureLogic.parseGestureEvent("16,640:1400,0:0,0:0,0:0,0:0,0:0,0,0\n");
        assertEquals(16, e.type);
        assertEquals(640, e.x);
        assertEquals(1400, e.y);
        assertTrue(e.hasPoint);

        GestureLogic.GestureEvent swipe = GestureLogic.parseGestureEvent("23,500:2200,510:1500");
        assertEquals(23, swipe.type);
        assertEquals(500, swipe.x);
        assertEquals(2200, swipe.y);
        assertTrue(swipe.hasPoint);

        GestureLogic.GestureEvent noPt = GestureLogic.parseGestureEvent("1");
        assertEquals(1, noPt.type);
        assertFalse(noPt.hasPoint);

        GestureLogic.GestureEvent bad = GestureLogic.parseGestureEvent("notanumber");
        assertEquals(-1, bad.type);
        assertFalse(bad.hasPoint);
    }

    @Test
    public void singleTapSynthesizesDoubleTapWithin500MsAndDistance() {
        // 5 mm on ~450 dpi screen is ~88.6 px -> dist^2 ~ 7850. Use 10000 (100 px radius).
        GestureLogic.SingleTapSynthesizer synth = new GestureLogic.SingleTapSynthesizer(10000f);

        // First tap immediately yields SINGLE_TAP.
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(500, 1000, true, 1000L, true));

        // Second tap 300 ms later, 50 px away (50^2 = 2500 <= 10000) -> DOUBLE_TAP.
        assertEquals(GestureLogic.TapOutcome.DOUBLE_TAP,
                synth.onSingleTap(530, 1040, true, 1300L, true));

        // State was cleared; third tap starts fresh as SINGLE_TAP.
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(530, 1040, true, 1400L, true));

        // Tap >500 ms later -> SINGLE_TAP.
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(530, 1040, true, 1901L, true));

        // Tap within 500 ms but >100 px away (150^2 = 22500 > 10000) -> SINGLE_TAP.
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(680, 1040, true, 2100L, true));

        // Expiry matching timestamp clears pending tap.
        synth.expire(2100L);
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(680, 1040, true, 2200L, true));

        // Double tap disabled -> never synthesizes DOUBLE_TAP.
        assertEquals(GestureLogic.TapOutcome.SINGLE_TAP,
                synth.onSingleTap(680, 1040, true, 2300L, false));
    }

    // --- W4.7 tests ---

    private static final class FakeLiftEnv
            implements GestureLogic.LiftToWakeStateMachine.Sink,
                    GestureLogic.LiftToWakeStateMachine.Scheduler,
                    GestureLogic.LiftToWakeStateMachine.Clock {
        boolean settingEnabled;
        boolean interactive;
        boolean keyguardLockedInFront;
        boolean tiltRegistered;
        int wakeCount;
        int sleepCount;
        long nowMs = 10_000L;

        static final class Scheduled {
            final Runnable action;
            final long runAtMs;

            Scheduled(Runnable action, long runAtMs) {
                this.action = action;
                this.runAtMs = runAtMs;
            }
        }

        final List<Scheduled> queue = new ArrayList<>();

        @Override
        public void setTiltSensorRegistered(boolean registered) {
            tiltRegistered = registered;
        }

        @Override
        public void wakeDeviceForLift() {
            wakeCount++;
        }

        @Override
        public void sleepDeviceForPutDown() {
            sleepCount++;
            interactive = false;
        }

        @Override
        public boolean isSettingEnabled() {
            return settingEnabled;
        }

        @Override
        public boolean isInteractive() {
            return interactive;
        }

        @Override
        public boolean isKeyguardLockedAndInFront() {
            return keyguardLockedInFront;
        }

        @Override
        public void schedule(Runnable action, long delayMs) {
            queue.add(new Scheduled(action, nowMs + delayMs));
        }

        @Override
        public void cancel(Runnable action) {
            Iterator<Scheduled> it = queue.iterator();
            while (it.hasNext()) {
                if (it.next().action == action) {
                    it.remove();
                }
            }
        }

        @Override
        public long elapsedRealtime() {
            return nowMs;
        }

        void advanceMs(long delta) {
            nowMs += delta;
            while (true) {
                Scheduled next = null;
                for (Scheduled s : queue) {
                    if (s.runAtMs <= nowMs && (next == null || s.runAtMs < next.runAtMs)) {
                        next = s;
                    }
                }
                if (next == null) {
                    break;
                }
                queue.remove(next);
                next.action.run();
            }
        }
    }

    @Test
    public void liftToWakeFullLifecycleAndPutDownSleep() {
        FakeLiftEnv env = new FakeLiftEnv();
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);

        // Default setting off -> not registered.
        env.settingEnabled = false;
        env.interactive = false;
        sm.onStart();
        assertFalse(env.tiltRegistered);

        // Turn setting on while screen off -> registers tilt sensor.
        env.settingEnabled = true;
        sm.onSettingChanged();
        assertTrue(env.tiltRegistered);

        // Lift event (0.0f) -> wakes device.
        assertTrue(sm.onTiltEvent(0.0f));
        assertEquals(1, env.wakeCount);
        env.interactive = true;
        env.keyguardLockedInFront = true;
        sm.onScreenOn();

        // Tilt sensor MUST stay registered for 4000 ms after lift wake!
        assertTrue(env.tiltRegistered);

        // Duplicate screen-on within 750 ms must not cancel the 4000 ms window.
        env.advanceMs(200L);
        sm.onScreenOn();
        assertTrue(env.tiltRegistered);

        // Put down (1.0f) at t+1000 ms -> sleeps 500 ms later while still on lockscreen.
        env.advanceMs(800L);
        assertTrue(sm.onTiltEvent(1.0f));
        env.advanceMs(499L);
        assertEquals(0, env.sleepCount);
        env.advanceMs(1L);
        assertEquals(1, env.sleepCount);
        assertFalse(env.interactive);

        // Next screen-off re-arms tilt sensor cleanly.
        sm.onScreenOff();
        assertTrue(env.tiltRegistered);

        // Lift again, then user unlocks before 500 ms put-down -> must NOT sleep.
        assertTrue(sm.onTiltEvent(0.0f));
        assertEquals(2, env.wakeCount);
        env.interactive = true;
        env.keyguardLockedInFront = false;
        sm.onScreenOn();
        assertTrue(sm.onTiltEvent(1.0f));
        env.advanceMs(600L);
        assertEquals(1, env.sleepCount);

        // After 4000 ms total since lift wake, tilt sensor unregisters.
        env.advanceMs(3500L);
        assertFalse(env.tiltRegistered);

        // Non-lift wake (e.g. power button) unregisters immediately after >750 ms.
        env.interactive = false;
        sm.onScreenOff();
        assertTrue(env.tiltRegistered);
        env.advanceMs(1000L);
        env.interactive = true;
        sm.onScreenOn();
        env.advanceMs(0L);
        assertFalse(env.tiltRegistered);

        // Unknown value returns false.
        assertFalse(sm.onTiltEvent(2.0f));
    }

    @Test
    public void liftToWakePutDownCancelledByLiftOrDisable() {
        FakeLiftEnv env = new FakeLiftEnv();
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);
        env.settingEnabled = true;
        env.interactive = false;
        sm.onStart();
        sm.onTiltEvent(0.0f);
        env.interactive = true;
        env.keyguardLockedInFront = true;
        sm.onScreenOn();

        // Put down, then lifted back up at 300 ms -> put-down sleep cancelled.
        sm.onTiltEvent(1.0f);
        env.advanceMs(300L);
        sm.onTiltEvent(0.0f);
        env.advanceMs(500L);
        assertEquals(0, env.sleepCount);

        // Put down, then setting disabled at 200 ms -> cancelled & unregistered.
        sm.onTiltEvent(1.0f);
        env.advanceMs(200L);
        env.settingEnabled = false;
        sm.onSettingChanged();
        assertFalse(env.tiltRegistered);
        env.advanceMs(500L);
        assertEquals(0, env.sleepCount);
    }

    @Test
    public void liftToWakeNonLiftScreenOnBeforeFirstLiftUnregistersImmediately() {
        FakeLiftEnv env = new FakeLiftEnv();
        env.nowMs = 100L; // Early monotonic clock (< 750 ms debounce).
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);
        env.settingEnabled = true;
        env.interactive = false;
        sm.onStart();
        assertTrue(env.tiltRegistered);

        env.interactive = true;
        sm.onScreenOn();
        env.advanceMs(0L);
        assertFalse(env.tiltRegistered);
    }

    @Test
    public void liftToWakeRegistersImmediatelyWhenEnabledWhileInteractive() {
        FakeLiftEnv env = new FakeLiftEnv();
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);

        // User enables "Raise to wake" in Settings while screen is ON (stock $x.onChange).
        env.interactive = true;
        env.settingEnabled = true;
        sm.onSettingChanged();
        assertTrue(env.tiltRegistered);

        // Lift event while already interactive must not trigger wake or set lift-wake flag.
        assertTrue(sm.onTiltEvent(0.0f));
        assertEquals(0, env.wakeCount);

        // Put down while unlocked (keyguard not locked) must not sleep.
        env.keyguardLockedInFront = false;
        assertTrue(sm.onTiltEvent(1.0f));
        env.advanceMs(600L);
        assertEquals(0, env.sleepCount);

        // Screen off keeps tilt sensor armed; lift wakes device.
        env.interactive = false;
        sm.onScreenOff();
        assertTrue(env.tiltRegistered);
        assertTrue(sm.onTiltEvent(0.0f));
        assertEquals(1, env.wakeCount);
    }

    @Test
    public void liftToWakeUserSwitchMatchesStockL1SyncWithScreenState() {
        FakeLiftEnv env = new FakeLiftEnv();
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);

        // User switch while screen is ON with setting enabled: stock $s.onUserSwitching -> l1()
        // explicitly unregisters (r0(false) -> r1()) because unload_algorithm.disable is false.
        env.interactive = true;
        env.settingEnabled = true;
        sm.onSettingChanged();
        assertTrue(env.tiltRegistered);

        sm.onUserSwitched();
        assertFalse(env.tiltRegistered);

        // Subsequent screen-off arms the tilt sensor for the newly active user.
        env.interactive = false;
        sm.onScreenOff();
        assertTrue(env.tiltRegistered);

        // User switch while screen is OFF to a user with setting disabled -> unregisters.
        env.settingEnabled = false;
        sm.onUserSwitched();
        assertFalse(env.tiltRegistered);

        // User switch while screen is OFF to a user with setting enabled -> registers.
        env.settingEnabled = true;
        sm.onUserSwitched();
        assertTrue(env.tiltRegistered);

        // User switch while screen is ON during 4 s post-lift window cancels pending put-down
        // sleep and unregisters immediately (matching stock $s.B() + l1()).
        assertTrue(sm.onTiltEvent(0.0f));
        env.interactive = true;
        env.keyguardLockedInFront = true;
        sm.onScreenOn();
        assertTrue(env.tiltRegistered);
        assertTrue(sm.onTiltEvent(1.0f));
        sm.onUserSwitched();
        assertFalse(env.tiltRegistered);
        env.advanceMs(1000L);
        assertEquals(0, env.sleepCount);
    }

    @Test
    public void liftToWakePutDownWhileScreenOffDoesNotSleepLaterPowerButtonWake() {
        FakeLiftEnv env = new FakeLiftEnv();
        GestureLogic.LiftToWakeStateMachine sm =
                new GestureLogic.LiftToWakeStateMachine(env, env, env);
        env.settingEnabled = true;
        env.interactive = false;
        sm.onStart();
        assertTrue(env.tiltRegistered);

        // Put-down event while screen is already off must not schedule a sleep timer.
        assertTrue(sm.onTiltEvent(1.0f));
        env.interactive = true;
        env.keyguardLockedInFront = true;
        sm.onScreenOn();
        env.advanceMs(600L);
        assertEquals(0, env.sleepCount);
        assertFalse(env.tiltRegistered);
    }

    @Test
    public void shouldReprobeTiltSensorTriggersOnMissingOrNonWakeupCache() {
        assertTrue(GestureLogic.shouldReprobeTiltSensor(false, false));
        assertTrue(GestureLogic.shouldReprobeTiltSensor(true, false));
        assertFalse(GestureLogic.shouldReprobeTiltSensor(true, true));
    }

    @Test
    public void selectTiltSensorPriorityAndFallbacks() {
        GestureLogic.TiltSensorInfo accel = new GestureLogic.TiltSensorInfo(
                1, "android.sensor.accelerometer", "lsm6dsv Accelerometer", false, 0);
        GestureLogic.TiltSensorInfo oneShotPickup = new GestureLogic.TiltSensorInfo(
                25, "android.sensor.pick_up_gesture", "pickup", true,
                GestureLogic.SENSOR_REPORTING_MODE_ONE_SHOT);
        GestureLogic.TiltSensorInfo wristTilt = new GestureLogic.TiltSensorInfo(
                26, "android.sensor.wrist_tilt_gesture", "wrist_tilt", true, 3);
        GestureLogic.TiltSensorInfo nonWakeTilt22 = new GestureLogic.TiltSensorInfo(
                22, "android.sensor.tilt_detector", "tilt_nonwake", false, 3);
        GestureLogic.TiltSensorInfo wakeOplus65611 = new GestureLogic.TiltSensorInfo(
                65611, "oplus.sensor.pickup", "oplus_pickup", true, 3);
        GestureLogic.TiltSensorInfo wakeTilt22 = new GestureLogic.TiltSensorInfo(
                22, "android.sensor.tilt_detector", "pick_up_motion", true, 3);
        GestureLogic.TiltSensorInfo nonWakeOplus65611 = new GestureLogic.TiltSensorInfo(
                65611, "oplus.sensor.pickup", "oplus_pickup_nw", false, 3);
        GestureLogic.TiltSensorInfo byStringType = new GestureLogic.TiltSensorInfo(
                33171099, "android.sensor.tilt_detector", "custom_sensor", true, 3);
        GestureLogic.TiltSensorInfo byName = new GestureLogic.TiltSensorInfo(
                33171098, "qti.sensor.custom", "oplus_pick_up_motion", false, 1);

        // Prefers wakeup type 22 over wakeup 65611 and non-wakeup 22.
        assertEquals(5, GestureLogic.selectTiltSensor(List.of(
                accel, oneShotPickup, wristTilt, nonWakeTilt22, wakeOplus65611, wakeTilt22)));

        // Prefers wakeup 65611 over non-wakeup 22.
        assertEquals(2, GestureLogic.selectTiltSensor(List.of(
                accel, nonWakeTilt22, wakeOplus65611)));

        // Falls back to non-wakeup type 22 when no wakeup 22/65611 exists.
        assertEquals(1, GestureLogic.selectTiltSensor(List.of(
                accel, nonWakeTilt22, nonWakeOplus65611)));

        // Falls back to non-wakeup 65611 over string-type match.
        assertEquals(1, GestureLogic.selectTiltSensor(List.of(
                accel, nonWakeOplus65611, byStringType)));

        // Falls back to android.sensor.tilt_detector stringType over name match.
        assertEquals(1, GestureLogic.selectTiltSensor(List.of(
                accel, byStringType, byName)));

        // Falls back to pickup/tilt name match (excluding one-shot and wrist_tilt).
        assertEquals(3, GestureLogic.selectTiltSensor(List.of(
                accel, oneShotPickup, wristTilt, byName)));

        // Never selects one-shot sensors or wrist_tilt.
        assertEquals(-1, GestureLogic.selectTiltSensor(List.of(
                accel, oneShotPickup, wristTilt)));
        assertEquals(-1, GestureLogic.selectTiltSensor(List.of()));
        assertEquals(-1, GestureLogic.selectTiltSensor(null));
    }

    @Test
    public void formatSensorSummaryProducesSingleLine() {
        assertEquals("sensors(0)=[]", GestureLogic.formatSensorSummary(List.of()));
        String summary = GestureLogic.formatSensorSummary(List.of(
                new GestureLogic.TiltSensorInfo(1, "android.sensor.accelerometer", "lsm6dsv", false, 0),
                new GestureLogic.TiltSensorInfo(22, "android.sensor.tilt_detector", "pick_up_motion", true, 3)));
        assertEquals("sensors(2)=[1:lsm6dsv:non-wakeup:m0, 22:pick_up_motion:wakeup:m3]", summary);
        assertFalse(summary.contains("\n"));
    }

    // --- W4.9 tests ---

    @Test
    public void palmToSleepNodeValueAndAllowList() {
        assertEquals("1", GestureLogic.palmToSleepNodeValue(true, true));
        assertEquals("0", GestureLogic.palmToSleepNodeValue(true, false));
        assertEquals("0", GestureLogic.palmToSleepNodeValue(false, true));
        assertEquals("0", GestureLogic.palmToSleepNodeValue(false, false));

        Set<String> allowed = Set.of(
                "com.android.systemui",
                "com.heytap.pictorial",
                "com.oplus.camera",
                "com.oplus.secondaryhome",
                "android.server.wm.app",
                "com.android.camera2");
        assertTrue(GestureLogic.isPalmSleepAllowedPackage("com.android.systemui", allowed));
        assertTrue(GestureLogic.isPalmSleepAllowedPackage("com.android.camera2", allowed));
        assertFalse(GestureLogic.isPalmSleepAllowedPackage("com.android.launcher3", allowed));
        assertFalse(GestureLogic.isPalmSleepAllowedPackage(null, allowed));
    }
}
