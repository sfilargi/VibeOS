// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Plain-Java logic for stock OnePlus gestures on macan (host-testable, no Android deps):
 * <ul>
 * <li>W4.6: AOD single tap (type 16) and swipe up (type 23) — node 39 capability parsing,
 *     node 21 bitmask updates, node 2 coordinate parsing, and stock 500 ms / 5 mm
 *     software double-tap synthesis.
 * <li>W4.7: Lift to wake ("Raise to wake") — tilt-sensor registration lifecycle,
 *     4000 ms post-lift unregister window, 750 ms screen-on debounce, and 500 ms
 *     put-down-to-sleep state machine.
 * <li>W4.9: Palm over lock screen — node 167 arming value and focused-window allow-list.
 * </ul>
 * See review/gestures-spec-2026-12-14.md.
 */
final class GestureLogic {
    private GestureLogic() {}

    // --- W4.6: AOD single tap (16) and swipe up (23) ---

    /** Node 2 gesture type ids (stock OplusScreenOffGestureUtil / syna_get_gesture). */
    static final int GESTURE_DOUBLE_TAP = 1;
    static final int GESTURE_SINGLE_TAP = 16;
    static final int GESTURE_SWIPE_UP = 23;

    /** Node 21 bitmask bits owned by SystemUI (BSGC.tryUpdateBlackScreenConfig). */
    static final int MASK_DOUBLE_TAP = 0x2;
    static final int MASK_SINGLE_TAP = 0x10000;
    static final int MASK_SWIPE_UP = 0x800000;

    /** Node 39 (sportify_aod / gesture_support) capability bit for single-tap mode. */
    static final int NODE39_SINGLE_TAP_BIT = 0x10000;

    /** Stock Settings.System "oem_acc_blackscreen_gestrue_enable" bit for AOD single tap. */
    static final int OEM_AOD_SINGLE_TAP_BIT = 0x800;
    /** Stock default when oem_acc_blackscreen_gestrue_enable is unset (ScreenOffGestureService.y1). */
    static final int OEM_AOD_SINGLE_TAP_DEFAULT = 0x800;

    /** Stock BSGC double-tap synthesis timeout (ms) when firmware is in single-tap mode (16). */
    static final long DOUBLE_TAP_WINDOW_MS = 500L;
    /** Stock BSGC fallback samePointDistanceSquare before dimen (5.0 mm) is loaded. */
    static final float DEFAULT_SAME_POINT_DISTANCE_SQ = 1000.0f;
    /** Stock SystemUI R.dimen.oplus_black_screen_gesture_two_tap_distance (mm). */
    static final float TWO_TAP_DISTANCE_MM = 5.0f;

    // --- W4.7: Lift to wake ("Raise to wake") ---

    /** Standard Android tilt detector type (22), backed by oplus_pick_up_motion on macan. */
    static final int SENSOR_TYPE_TILT_DETECTOR = 22;
    /** Stock Oplus fallback tilt sensor type (0x1004b, used on non-QSH platforms). */
    static final int SENSOR_TYPE_OPLUS_TILT_FALLBACK = 65611;
    /** Standard string type assigned by oplus_pick_up_motion::oplus_pick_up_motion. */
    static final String SENSOR_STRING_TYPE_TILT_DETECTOR = "android.sensor.tilt_detector";
    /** Matches Sensor.REPORTING_MODE_ONE_SHOT (rejected by SensorManager.registerListener). */
    static final int SENSOR_REPORTING_MODE_ONE_SHOT = 2;

    /** Stock ScreenOffGestureService$t put-down sleep delay (ms) on values[0] == 1.0f. */
    static final long LIFT_PUT_DOWN_SLEEP_DELAY_MS = 500L;
    /** Stock ScreenOffGestureService.A0 delay (ms) before unregistering tilt sensor after lift wake. */
    static final long LIFT_UNREGISTER_AFTER_WAKE_MS = 4_000L;
    /** Stock ScreenOffGestureService.A0 screen-on debounce (ms) protecting the 4 s put-down window. */
    static final long LIFT_SCREEN_ON_DEBOUNCE_MS = 750L;

    /** Plain-Java projection of android.hardware.Sensor for host-testable tilt selection. */
    static final class TiltSensorInfo {
        final int type;
        final String stringType;
        final String name;
        final boolean wakeUp;
        final int reportingMode;

        TiltSensorInfo(int type, String stringType, String name, boolean wakeUp,
                int reportingMode) {
            this.type = type;
            this.stringType = stringType;
            this.name = name;
            this.wakeUp = wakeUp;
            this.reportingMode = reportingMode;
        }
    }

    /**
     * Selects the best usable tilt/lift sensor index from {@code sensors}, or {@code -1} if none
     * can be registered with {@code SensorManager.registerListener}.
     *
     * <p>Matches stock {@code ScreenOffGestureService.a1} priority (wakeup type 22, then wakeup
     * type 65611) and extends it to handle non-wakeup variants, matching
     * {@code android.sensor.tilt_detector} string type, or pickup/tilt sensor names, while
     * excluding one-shot sensors (e.g. {@code TYPE_PICK_UP_GESTURE}) that
     * {@code registerListener} rejects.
     */
    static int selectTiltSensor(List<TiltSensorInfo> sensors) {
        if (sensors == null || sensors.isEmpty()) {
            return -1;
        }
        int bestIdx = -1;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < sensors.size(); i++) {
            TiltSensorInfo s = sensors.get(i);
            if (s == null || s.reportingMode == SENSOR_REPORTING_MODE_ONE_SHOT) {
                continue;
            }
            int rank = tiltSensorRank(s);
            if (rank >= 0 && rank < bestRank) {
                bestRank = rank;
                bestIdx = i;
                if (bestRank == 0) {
                    break;
                }
            }
        }
        return bestIdx;
    }

    private static int tiltSensorRank(TiltSensorInfo s) {
        if (s.type == SENSOR_TYPE_TILT_DETECTOR) {
            return s.wakeUp ? 0 : 2;
        }
        if (s.type == SENSOR_TYPE_OPLUS_TILT_FALLBACK) {
            return s.wakeUp ? 1 : 3;
        }
        if (SENSOR_STRING_TYPE_TILT_DETECTOR.equals(s.stringType)) {
            return s.wakeUp ? 4 : 5;
        }
        if (isPickupOrTiltName(s.name)) {
            return s.wakeUp ? 6 : 7;
        }
        return -1;
    }

    private static boolean isPickupOrTiltName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("wrist")) {
            return false;
        }
        return lower.contains("pick_up")
                || lower.contains("pickup")
                || lower.contains("tilt");
    }

    /**
     * Returns true if the cached tilt sensor handle should be re-resolved before registering:
     * either no sensor is cached yet, or the cached sensor is a non-wakeup fallback (so a
     * transient early-boot fallback cannot permanently prevent selecting wakeup type 22/65611).
     */
    static boolean shouldReprobeTiltSensor(boolean hasCachedSensor, boolean cachedIsWakeUp) {
        return !hasCachedSensor || !cachedIsWakeUp;
    }

    /** Formats a single-line summary of the available sensor list for diagnostic logging. */
    static String formatSensorSummary(List<TiltSensorInfo> sensors) {
        if (sensors == null || sensors.isEmpty()) {
            return "sensors(0)=[]";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("sensors(").append(sensors.size()).append(")=[");
        for (int i = 0; i < sensors.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            TiltSensorInfo s = sensors.get(i);
            if (s == null) {
                sb.append("null");
                continue;
            }
            sb.append(s.type)
                    .append(':')
                    .append(s.name == null ? "?" : s.name)
                    .append(':')
                    .append(s.wakeUp ? "wakeup" : "non-wakeup")
                    .append(":m")
                    .append(s.reportingMode);
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * Parses node 39 (sportify_aod / gesture_support), matching stock
     * BlackScreenGestureUtil.hasSupportAodMediaGestureConfig: first comma-separated decimal
     * field must have bit 0x10000 set (macan returns "65536,").
     */
    static boolean supportsSingleTapNode39(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return false;
        }
        int comma = s.indexOf(',');
        String first = (comma < 0 ? s : s.substring(0, comma)).trim();
        try {
            int val = Integer.parseInt(first);
            return (val & NODE39_SINGLE_TAP_BIT) != 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Returns whether AOD single-tap mode (node 21 bit 0x10000) should be armed.
     * Matches stock ScreenOffGestureService.y1 (AOD on + oem bit 0x800) plus AOSP's
     * DOZE_TAP_SCREEN_GESTURE switch for pulsing ambient display when AOD is off.
     * When both aodAlwaysOn and dozeTapGesture are false, returns false so tap-to-wake
     * keeps node 21 = 0x2 unchanged.
     */
    static boolean isAodSingleTapActive(boolean aodAlwaysOn, int oemGestureBitfield,
            boolean dozeTapGesture, boolean panelSupportsSingleTap) {
        if (!panelSupportsSingleTap) {
            return false;
        }
        boolean stockAodTap = aodAlwaysOn && (oemGestureBitfield & OEM_AOD_SINGLE_TAP_BIT) != 0;
        return stockAodTap || dozeTapGesture;
    }

    /** Updates bit 0x800 of stock oem_acc_blackscreen_gestrue_enable without disturbing other bits. */
    static int withOemAodSingleTapBit(int currentBitfield, boolean enabled) {
        return enabled
                ? (currentBitfield | OEM_AOD_SINGLE_TAP_BIT)
                : (currentBitfield & ~OEM_AOD_SINGLE_TAP_BIT);
    }

    /** Returns true if node 1 (double_tap_enable) should be armed ("1"). */
    static boolean shouldArmGestureEnable(boolean doubleTapOn, boolean aodSingleTapActive) {
        return shouldArmGestureEnable(doubleTapOn, aodSingleTapActive, 0);
    }

    /** Returns true if node 1 (double_tap_enable) should be armed ("1"). */
    static boolean shouldArmGestureEnable(boolean doubleTapOn, boolean aodSingleTapActive,
            int drawnMask) {
        return doubleTapOn || aodSingleTapActive || (drawnMask & DrawnGestureLogic.DRAWN_MASK_ALL) != 0;
    }

    /**
     * Computes the target node 21 bitmask for SystemUI's bits ({0x2, 0x10000, 0x800000}),
     * matching stock OplusBlackScreenGestureControllExImpl.tryUpdateBlackScreenConfig.
     */
    static int computeGestureMask(boolean doubleTapOn, boolean aodSingleTapActive,
            boolean lockscreenSecure) {
        return computeGestureMask(doubleTapOn, aodSingleTapActive, lockscreenSecure, 0);
    }

    /**
     * Computes the combined node 21 bitmask merging SystemUI's bits ({0x2, 0x10000, 0x800000})
     * with OplusGestureUI's drawn-gesture bits ({0x4, 0x8, 0x10, 0x20, 0x40, 0x80, 0x1000, 0x2000}),
     * matching stock SystemUI BSGC.tryUpdateBlackScreenConfig + OplusGestureUI
     * ScreenOffGestureService.U0:
     * <ul>
     * <li>When aodSingleTapActive is true: sets bit 0x10000 and clears bit 0x2 (firmware
     *     reports every tap as type 16; software synthesizes double tap). Also sets bit
     *     0x800000 when lockscreenSecure is true, else clears 0x800000.
     * <li>When aodSingleTapActive is false: clears 0x10000 and 0x800000, and sets 0x2 when
     *     doubleTapOn is true (leaving TapToWake's exact "2" mask unchanged when drawnMask == 0).
     * <li>Drawn-gesture bits are OR'd in from {@code drawnMask & DrawnGestureLogic.DRAWN_MASK_ALL},
     *     strictly disjoint from SystemUI's bits and clearing HBP's bogus 0x80 default when music
     *     control is off.
     * </ul>
     */
    static int computeGestureMask(boolean doubleTapOn, boolean aodSingleTapActive,
            boolean lockscreenSecure, int drawnMask) {
        int mask;
        if (aodSingleTapActive) {
            mask = MASK_SINGLE_TAP;
            if (lockscreenSecure) {
                mask |= MASK_SWIPE_UP;
            }
        } else {
            mask = doubleTapOn ? MASK_DOUBLE_TAP : 0;
        }
        return mask | (drawnMask & DrawnGestureLogic.DRAWN_MASK_ALL);
    }

    /** Parsed node 2 ("type,x0:y0,x1:y1,...,x5:y5,clockwise,device") coordinate report. */
    static final class GestureEvent {
        static final int MAX_POINTS = 6;

        final int type;
        final int x;
        final int y;
        final boolean hasPoint;
        final int[] pointsX;
        final int[] pointsY;
        final int pointCount;
        /** 1 = clockwise, 0 = counter-clockwise (O / heart), -1 = absent. */
        final int clockwise;
        /** Panel device id (0 = main), -1 = absent. */
        final int device;

        GestureEvent(int type, int x, int y, boolean hasPoint) {
            this(type, x, y, hasPoint,
                    hasPoint ? new int[] {x} : new int[0],
                    hasPoint ? new int[] {y} : new int[0],
                    hasPoint ? 1 : 0, -1, -1);
        }

        GestureEvent(int type, int x, int y, boolean hasPoint,
                int[] pointsX, int[] pointsY, int pointCount, int clockwise, int device) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.hasPoint = hasPoint;
            this.pointsX = pointsX;
            this.pointsY = pointsY;
            this.pointCount = pointCount;
            this.clockwise = clockwise;
            this.device = device;
        }
    }

    /**
     * Parses node 2 coordinate output:
     * "type,x0:y0,x1:y1,x2:y2,x3:y3,x4:y4,x5:y5,clockwise,device" (or shorter forms).
     * Returns type -1 if coord is null or malformed.
     */
    static GestureEvent parseGestureEvent(String coord) {
        if (coord == null) {
            return new GestureEvent(-1, -1, -1, false);
        }
        String s = coord.trim();
        if (s.isEmpty()) {
            return new GestureEvent(-1, -1, -1, false);
        }
        String[] parts = s.split(",");
        int type;
        try {
            type = Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException e) {
            return new GestureEvent(-1, -1, -1, false);
        }
        int[] xs = new int[GestureEvent.MAX_POINTS];
        int[] ys = new int[GestureEvent.MAX_POINTS];
        int count = 0;
        int idx = 1;
        while (idx < parts.length && count < GestureEvent.MAX_POINTS) {
            String field = parts[idx].trim();
            int colon = field.indexOf(':');
            if (colon < 0) {
                break;
            }
            try {
                xs[count] = Integer.parseInt(field.substring(0, colon).trim());
                ys[count] = Integer.parseInt(field.substring(colon + 1).trim());
                count++;
                idx++;
            } catch (NumberFormatException ignored) {
                idx++;
                break;
            }
        }
        int clockwise = -1;
        int device = -1;
        if (idx < parts.length) {
            try {
                clockwise = Integer.parseInt(parts[idx].trim());
            } catch (NumberFormatException ignored) {
                clockwise = -1;
            }
            idx++;
        }
        if (idx < parts.length) {
            try {
                device = Integer.parseInt(parts[idx].trim());
            } catch (NumberFormatException ignored) {
                device = -1;
            }
        }
        int[] trimmedX = new int[count];
        int[] trimmedY = new int[count];
        System.arraycopy(xs, 0, trimmedX, 0, count);
        System.arraycopy(ys, 0, trimmedY, 0, count);
        boolean hasPoint = count > 0;
        return new GestureEvent(type,
                hasPoint ? trimmedX[0] : -1,
                hasPoint ? trimmedY[0] : -1,
                hasPoint, trimmedX, trimmedY, count, clockwise, device);
    }

    /** Result of a single-tap event through stock's software double-tap synthesizer. */
    enum TapOutcome {
        /** Dispatch single-tap (pulse AOD) immediately. */
        SINGLE_TAP,
        /** Synthesized double-tap (wake screen) — second tap within 500 ms and 5 mm. */
        DOUBLE_TAP,
    }

    /**
     * Stock BSGC.onReceiveGesture double-tap synthesizer for isDoubleTapCompatible == true
     * (AodSingleClickWakeUpCallback):
     * <ul>
     * <li>First single tap returns SINGLE_TAP immediately (zero 500 ms lag) and records
     *     (x, y, timeMs) when doubleTapEnabled is true.
     * <li>A second single tap within {@link #DOUBLE_TAP_WINDOW_MS} (500 ms) and within
     *     {@code samePointDistanceSquare} ((5 mm)^2) returns DOUBLE_TAP and clears state.
     * </ul>
     */
    static final class SingleTapSynthesizer {
        private final float mSamePointDistSq;
        private boolean mHasLast;
        private int mLastX;
        private int mLastY;
        private long mLastTimeMs;

        SingleTapSynthesizer(float samePointDistanceSquare) {
            mSamePointDistSq = samePointDistanceSquare > 0f
                    ? samePointDistanceSquare : DEFAULT_SAME_POINT_DISTANCE_SQ;
        }

        TapOutcome onSingleTap(int x, int y, boolean hasPoint, long elapsedRealtimeMs,
                boolean doubleTapEnabled) {
            if (doubleTapEnabled && mHasLast) {
                long dt = elapsedRealtimeMs - mLastTimeMs;
                if (dt >= 0 && dt <= DOUBLE_TAP_WINDOW_MS
                        && isSamePoint(mLastX, mLastY, x, y, hasPoint)) {
                    mHasLast = false;
                    return TapOutcome.DOUBLE_TAP;
                }
            }
            if (doubleTapEnabled) {
                mHasLast = true;
                mLastX = x;
                mLastY = y;
                mLastTimeMs = elapsedRealtimeMs;
            } else {
                mHasLast = false;
            }
            return TapOutcome.SINGLE_TAP;
        }

        /** Expires the stored tap if it matches the timestamp of the scheduled timeout. */
        void expire(long scheduledTapTimeMs) {
            if (mHasLast && mLastTimeMs == scheduledTapTimeMs) {
                mHasLast = false;
            }
        }

        void clear() {
            mHasLast = false;
        }

        private boolean isSamePoint(int x1, int y1, int x2, int y2, boolean hasPoint) {
            if (!hasPoint) {
                return true;
            }
            long dx = Math.abs((long) x1 - x2);
            long dy = Math.abs((long) y1 - y2);
            double distSq = (double) dx * dx + (double) dy * dy;
            return distSq <= mSamePointDistSq;
        }
    }

    // --- W4.7: Lift-to-wake state machine ---

    /**
     * Plain-Java state machine reproducing stock OplusGestureUI ScreenOffGestureService
     * lift-to-wake behaviour on macan (where unload_algorithm.disable is absent):
     * <ul>
     * <li>Tilt sensor (type 22, fallback 65611, wakeup) registered while screen is off and
     *     setting is on.
     * <li>values[0] == 0.0f (lifted) -> wakes device with LIFT_HAND, marks mScreenOnByLiftHand.
     * <li>Screen on after lift -> keeps tilt sensor registered for 4000 ms (protected by
     *     750 ms screen-on debounce) so immediate put-down can turn screen back off.
     * <li>Screen on NOT from lift -> unregisters tilt sensor immediately (0 ms) if >750 ms
     *     since last lift wake.
     * <li>values[0] == 1.0f (put down) -> posts 500 ms timer; if still interactive and
     *     keyguard locked & in front, calls goToSleep.
     * </ul>
     */
    static final class LiftToWakeStateMachine {
        interface Sink {
            void setTiltSensorRegistered(boolean registered);
            void wakeDeviceForLift();
            void sleepDeviceForPutDown();
            boolean isSettingEnabled();
            boolean isInteractive();
            boolean isKeyguardLockedAndInFront();
        }

        interface Scheduler {
            void schedule(Runnable action, long delayMs);
            void cancel(Runnable action);
        }

        interface Clock {
            long elapsedRealtime();
        }

        private final Sink mSink;
        private final Scheduler mScheduler;
        private final Clock mClock;

        private boolean mEnableWakeUpArouse = true;
        private boolean mScreenOnByLiftHand = false;
        private boolean mHasLiftWake = false;
        private long mLastLiftWakeMs = 0L;

        private final Runnable mPutDownSleepRunnable = new Runnable() {
            @Override
            public void run() {
                if (mEnableWakeUpArouse
                        && mSink.isSettingEnabled()
                        && mSink.isInteractive()
                        && mSink.isKeyguardLockedAndInFront()) {
                    mSink.sleepDeviceForPutDown();
                }
            }
        };

        private final Runnable mUnregisterTiltRunnable = new Runnable() {
            @Override
            public void run() {
                mSink.setTiltSensorRegistered(false);
            }
        };

        LiftToWakeStateMachine(Sink sink, Scheduler scheduler, Clock clock) {
            mSink = sink;
            mScheduler = scheduler;
            mClock = clock;
        }

        /** Stock l0(): at startup, register tilt sensor if setting is on and screen is off. */
        void onStart() {
            if (mSink.isSettingEnabled() && !mSink.isInteractive()) {
                mEnableWakeUpArouse = true;
                mSink.setTiltSensorRegistered(true);
            } else {
                mSink.setTiltSensorRegistered(false);
            }
        }

        /**
         * Stock {@code ScreenOffGestureService$s.onUserSwitching}: outgoing user calls {@code B()}
         * (cancels pending runnables and unregisters via {@code r0(true) -> r1()}), and incoming
         * user calls {@code A() -> Y() -> l1()} ({@code syncWakeUpArouseWithScreenState}):
         * registers only when enabled and screen is off; when screen is on and
         * {@code mHasWakeupUnloadAlgDisableFeature == false} (macan), explicitly unregisters via
         * {@code r0(false) -> r1()}.
         */
        void onUserSwitched() {
            mScheduler.cancel(mPutDownSleepRunnable);
            mScheduler.cancel(mUnregisterTiltRunnable);
            mScreenOnByLiftHand = false;
            if (mSink.isSettingEnabled() && !mSink.isInteractive()) {
                mEnableWakeUpArouse = true;
                mSink.setTiltSensorRegistered(true);
            } else {
                mSink.setTiltSensorRegistered(false);
            }
        }

        /**
         * Stock {@code ScreenOffGestureService$x.onChange()} ({@code 0df66c}): setting toggled.
         * Registers immediately on enable (matching stock {@code u0() -> a1()}) and unregisters
         * immediately on disable (matching stock {@code r0(true) -> r1()}).
         */
        void onSettingChanged() {
            if (mSink.isSettingEnabled()) {
                mEnableWakeUpArouse = true;
                mScheduler.cancel(mUnregisterTiltRunnable);
                mSink.setTiltSensorRegistered(true);
            } else {
                mScheduler.cancel(mPutDownSleepRunnable);
                mScheduler.cancel(mUnregisterTiltRunnable);
                mScreenOnByLiftHand = false;
                mSink.setTiltSensorRegistered(false);
            }
        }

        /** Stock z0(): screen turned off. */
        void onScreenOff() {
            mScheduler.cancel(mPutDownSleepRunnable);
            mScheduler.cancel(mUnregisterTiltRunnable);
            mScreenOnByLiftHand = false;
            if (mSink.isSettingEnabled()) {
                mEnableWakeUpArouse = true;
                mSink.setTiltSensorRegistered(true);
            } else {
                mSink.setTiltSensorRegistered(false);
            }
        }

        /** Stock A0(): screen turned on. */
        void onScreenOn() {
            if (!mSink.isSettingEnabled()) {
                mScreenOnByLiftHand = false;
                mScheduler.cancel(mPutDownSleepRunnable);
                mScheduler.cancel(mUnregisterTiltRunnable);
                mSink.setTiltSensorRegistered(false);
                return;
            }
            long now = mClock.elapsedRealtime();
            if (mScreenOnByLiftHand) {
                mHasLiftWake = true;
                mLastLiftWakeMs = now;
                mScheduler.cancel(mUnregisterTiltRunnable);
                mScheduler.schedule(mUnregisterTiltRunnable, LIFT_UNREGISTER_AFTER_WAKE_MS);
            } else if (!mHasLiftWake || now - mLastLiftWakeMs > LIFT_SCREEN_ON_DEBOUNCE_MS) {
                mScheduler.cancel(mPutDownSleepRunnable);
                mScheduler.cancel(mUnregisterTiltRunnable);
                mScheduler.schedule(mUnregisterTiltRunnable, 0L);
            }
            mScreenOnByLiftHand = false;
        }

        /**
         * Stock $t.onSensorChanged(): values[0] == 0.0f wakes; values[0] == 1.0f schedules
         * 500 ms put-down sleep. Returns true if the value was recognized (0 or 1).
         */
        boolean onTiltEvent(float value) {
            mScheduler.cancel(mPutDownSleepRunnable);
            if (Float.compare(value, 0.0f) == 0) {
                if (mEnableWakeUpArouse && mSink.isSettingEnabled() && !mSink.isInteractive()) {
                    mScreenOnByLiftHand = true;
                    mSink.wakeDeviceForLift();
                }
                return true;
            }
            if (Float.compare(value, 1.0f) == 0) {
                if (mEnableWakeUpArouse && mSink.isSettingEnabled() && mSink.isInteractive()) {
                    mScheduler.schedule(mPutDownSleepRunnable, LIFT_PUT_DOWN_SLEEP_DELAY_MS);
                }
                return true;
            }
            return false;
        }
    }

    // --- W4.9: Palm over the lock screen turns the screen off ---

    /**
     * Stock StrategyIgnoreSleepKey.updateTouchAvoidNode: writes "1" to node 167
     * (palm_to_sleep_enable) iff keyguard is locked AND screen is interactive; else "0".
     */
    static String palmToSleepNodeValue(boolean keyguardLocked, boolean interactive) {
        return (keyguardLocked && interactive) ? "1" : "0";
    }

    /**
     * Stock StrategyIgnoreSleepKey.isKeyguardFocus: returns true iff the focused window
     * package is in the allow-list (non-null).
     */
    static boolean isPalmSleepAllowedPackage(String focusedPackage, Set<String> allowList) {
        return focusedPackage != null && allowList != null && allowList.contains(focusedPackage);
    }
}
