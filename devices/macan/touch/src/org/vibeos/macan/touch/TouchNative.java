// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.touch;

import android.hardware.Sensor;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Thin JNI entry point for the Rust touch core ({@code libvibeos_touch_jni}).
 *
 * <p>All pure touch-node, gesture, drawn-gesture, and XML parameter logic lives in
 * {@code libvibeos_touch_core} (Rust). Stateful Rust objects ({@link SingleTapSynthesizer},
 * {@link LiftToWakeStateMachine}, {@link TouchParamConfig}) are owned through explicit native
 * handles implementing {@link AutoCloseable}.
 */
final class TouchNative {
    static {
        System.loadLibrary("vibeos_touch_jni");
    }

    private TouchNative() {}

    // --- TouchNodeLogic constants ---

    static final long AUTO_OFF_DURATION_MS = 43_200_000L;
    static final long NO_DEADLINE = -1L;
    static final String IME_EFFECT_SCENE_PKG = "oplus.inputting_method";

    // --- GestureLogic constants ---

    static final int GESTURE_DOUBLE_TAP = 1;
    static final int GESTURE_SINGLE_TAP = 16;
    static final int GESTURE_SWIPE_UP = 23;
    static final int OEM_AOD_SINGLE_TAP_DEFAULT = 0x800;
    static final long DOUBLE_TAP_WINDOW_MS = 500L;
    static final float DEFAULT_SAME_POINT_DISTANCE_SQ = 1000.0f;
    static final float TWO_TAP_DISTANCE_MM = 5.0f;
    static final int SENSOR_TYPE_TILT_DETECTOR = 22;
    static final int SENSOR_TYPE_OPLUS_TILT_FALLBACK = 65611;
    static final long LIFT_PUT_DOWN_SLEEP_DELAY_MS = 500L;
    static final long LIFT_UNREGISTER_AFTER_WAKE_MS = 4_000L;

    // --- DrawnGestureLogic constants ---

    static final int TYPE_UP_V = 3;
    static final int TYPE_M = 12;
    static final int TYPE_W = 13;
    static final long USER_PRESENT_DELAY_MS = 100L;
    static final String WAKE_REASON_BLACK_GESTURE = "blackGestureWake";

    // --- LiftToWakeStateMachine action bitmask flags (must match vibeos_touch_core::gesture) ---

    private static final int LIFT_FLAG_CANCEL_PUT_DOWN = 1 << 0;
    private static final int LIFT_FLAG_CANCEL_UNREGISTER = 1 << 1;
    private static final int LIFT_FLAG_REGISTER_TILT = 1 << 2;
    private static final int LIFT_FLAG_UNREGISTER_TILT = 1 << 3;
    private static final int LIFT_FLAG_WAKE_DEVICE = 1 << 4;
    private static final int LIFT_FLAG_SLEEP_DEVICE = 1 << 5;
    private static final int LIFT_FLAG_SCHEDULE_PUT_DOWN_500MS = 1 << 6;
    private static final int LIFT_FLAG_SCHEDULE_UNREGISTER_4000MS = 1 << 7;
    private static final int LIFT_FLAG_SCHEDULE_UNREGISTER_0MS = 1 << 8;
    private static final int LIFT_FLAG_TILT_RECOGNIZED = 1 << 9;

    // ========================================================================
    // TouchNodeLogic native methods
    // ========================================================================

    static native String edgeImeShowingCommand(boolean visible);

    static native String panelDirectionForRotation(int rotation);

    static native String smartTouchEncode(boolean bag, boolean membrane);

    static native boolean isValidSmartTouchBits(String raw);

    static native boolean smartTouchBagEnabled(String raw);

    static native boolean smartTouchMembraneEnabled(String raw);

    static native String smartTouchClearBag(String raw);

    static native String smartTouchNodeValue(String raw);

    static native int[] chargerNodesForPlugged(int plugged);

    static native String recliningNodeValue(float sensorValue);

    static native boolean isDeadlineExpired(long nowMs, long deadlineMs);

    static native long effectiveDeadline(long nowMs, long storedDeadlineMs);

    // ========================================================================
    // DrawnGestureLogic types & native methods
    // ========================================================================

    enum ActionKind {
        NONE,
        CAMERA,
        FLASHLIGHT,
        MUSIC_PLAY_PAUSE,
        MUSIC_NEXT,
        MUSIC_PREVIOUS,
        UNLOCK,
        CALL,
        OPEN_APP;

        private static final ActionKind[] VALUES = values();

        static ActionKind fromOrdinal(int ordinal) {
            return (ordinal >= 0 && ordinal < VALUES.length) ? VALUES[ordinal] : NONE;
        }
    }

    static final class ActionSpec {
        static final ActionSpec NONE = new ActionSpec(ActionKind.NONE, "", "");
        static final ActionSpec UNLOCK = new ActionSpec(ActionKind.UNLOCK, "", "");

        final ActionKind kind;
        final String arg1;
        final String arg2;

        private ActionSpec(ActionKind kind, String arg1, String arg2) {
            this.kind = kind;
            this.arg1 = arg1 == null ? "" : arg1;
            this.arg2 = arg2 == null ? "" : arg2;
        }

        private static ActionSpec fromPacked(String[] packed) {
            if (packed == null || packed.length < 3) {
                return NONE;
            }
            return new ActionSpec(
                    ActionKind.fromOrdinal(Integer.parseInt(packed[0])),
                    packed[1],
                    packed[2]);
        }

        static ActionSpec openApp(String packageName, String className) {
            return fromPacked(nativeMakeOpenAppAction(packageName, className));
        }

        static ActionSpec call(String displayName, String phoneNumber) {
            return fromPacked(nativeMakeCallAction(displayName, phoneNumber));
        }

        boolean isBound() {
            return nativeActionIsBound(kind.ordinal(), arg1, arg2);
        }

        boolean requiresWakeUp() {
            return nativeActionRequiresWakeUp(kind.ordinal());
        }

        boolean requiresDismissKeyguard(boolean keyguardSecure) {
            return nativeActionRequiresDismissKeyguard(kind.ordinal(), keyguardSecure);
        }

        boolean defersWhileKeyguardSecureLocked() {
            return nativeActionDefersWhileKeyguardSecureLocked(kind.ordinal());
        }

        boolean requiresActiveMusic() {
            return nativeActionRequiresActiveMusic(kind.ordinal());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ActionSpec)) {
                return false;
            }
            ActionSpec other = (ActionSpec) o;
            return kind == other.kind
                    && Objects.equals(arg1, other.arg1)
                    && Objects.equals(arg2, other.arg2);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, arg1, arg2);
        }

        @Override
        public String toString() {
            return nativeActionToString(kind.ordinal(), arg1, arg2);
        }
    }

    static final class GestureConfig {
        final boolean masterEnabled;
        final boolean oEnabled;
        final boolean vEnabled;
        final boolean musicEnabled;
        final boolean upVEnabled;
        final boolean mEnabled;
        final boolean wEnabled;
        final ActionSpec upVAction;
        final ActionSpec mAction;
        final ActionSpec wAction;

        GestureConfig(boolean masterEnabled,
                boolean oEnabled, boolean vEnabled, boolean musicEnabled,
                boolean upVEnabled, ActionSpec upVAction,
                boolean mEnabled, ActionSpec mAction,
                boolean wEnabled, ActionSpec wAction) {
            this.masterEnabled = masterEnabled;
            this.oEnabled = oEnabled;
            this.vEnabled = vEnabled;
            this.musicEnabled = musicEnabled;
            this.upVEnabled = upVEnabled;
            this.upVAction = upVAction == null ? ActionSpec.NONE : upVAction;
            this.mEnabled = mEnabled;
            this.mAction = mAction == null ? ActionSpec.NONE : mAction;
            this.wEnabled = wEnabled;
            this.wAction = wAction == null ? ActionSpec.NONE : wAction;
        }

        int computeDrawnMask() {
            return nativeComputeDrawnMask(
                    masterEnabled, oEnabled, vEnabled, musicEnabled,
                    upVEnabled, upVAction.kind.ordinal(), upVAction.arg1, upVAction.arg2,
                    mEnabled, mAction.kind.ordinal(), mAction.arg1, mAction.arg2,
                    wEnabled, wAction.kind.ordinal(), wAction.arg1, wAction.arg2);
        }

        ActionSpec resolveAction(int gestureType) {
            return ActionSpec.fromPacked(nativeResolveDrawnAction(
                    masterEnabled, oEnabled, vEnabled, musicEnabled,
                    upVEnabled, upVAction.kind.ordinal(), upVAction.arg1, upVAction.arg2,
                    mEnabled, mAction.kind.ordinal(), mAction.arg1, mAction.arg2,
                    wEnabled, wAction.kind.ordinal(), wAction.arg1, wAction.arg2,
                    gestureType));
        }

        boolean isUnlockUsedByOther(int customType) {
            return nativeIsUnlockUsedByOther(
                    upVEnabled, upVAction.kind.ordinal(),
                    mEnabled, mAction.kind.ordinal(),
                    wEnabled, wAction.kind.ordinal(),
                    customType);
        }
    }

    static String encodeCustomAction(ActionSpec spec) {
        if (spec == null) {
            return "";
        }
        return nativeEncodeCustomAction(spec.kind.ordinal(), spec.arg1, spec.arg2);
    }

    static ActionSpec decodeCustomAction(String raw) {
        return ActionSpec.fromPacked(nativeDecodeCustomAction(raw));
    }

    static native boolean isDrawnGestureType(int type);

    static native int validateTorchStrengthLevel(int savedLevel, int defaultLevel, int maxLevel);

    static native boolean isTorchBlockedByHighTemp(int highTempProtect, int flashlightHideIcon);

    private static native String[] nativeMakeOpenAppAction(String packageName, String className);

    private static native String[] nativeMakeCallAction(String displayName, String phoneNumber);

    private static native boolean nativeActionIsBound(int kindOrdinal, String arg1, String arg2);

    private static native boolean nativeActionRequiresWakeUp(int kindOrdinal);

    private static native boolean nativeActionRequiresDismissKeyguard(
            int kindOrdinal, boolean keyguardSecure);

    private static native boolean nativeActionDefersWhileKeyguardSecureLocked(int kindOrdinal);

    private static native boolean nativeActionRequiresActiveMusic(int kindOrdinal);

    private static native String nativeActionToString(int kindOrdinal, String arg1, String arg2);

    private static native String nativeEncodeCustomAction(
            int kindOrdinal, String arg1, String arg2);

    private static native String[] nativeDecodeCustomAction(String raw);

    private static native int nativeComputeDrawnMask(
            boolean masterEnabled, boolean oEnabled, boolean vEnabled, boolean musicEnabled,
            boolean upVEnabled, int upVKind, String upVArg1, String upVArg2,
            boolean mEnabled, int mKind, String mArg1, String mArg2,
            boolean wEnabled, int wKind, String wArg1, String wArg2);

    private static native String[] nativeResolveDrawnAction(
            boolean masterEnabled, boolean oEnabled, boolean vEnabled, boolean musicEnabled,
            boolean upVEnabled, int upVKind, String upVArg1, String upVArg2,
            boolean mEnabled, int mKind, String mArg1, String mArg2,
            boolean wEnabled, int wKind, String wArg1, String wArg2,
            int gestureType);

    private static native boolean nativeIsUnlockUsedByOther(
            boolean upVEnabled, int upVKind,
            boolean mEnabled, int mKind,
            boolean wEnabled, int wKind,
            int customType);

    // ========================================================================
    // GestureLogic types & stateless native methods
    // ========================================================================

    static final class GestureEvent {
        final int type;
        final int x;
        final int y;
        final boolean hasPoint;
        final int[] pointsX;
        final int[] pointsY;
        final int pointCount;
        final int clockwise;
        final int device;

        private GestureEvent(int[] packed) {
            this.type = packed[0];
            this.hasPoint = packed[1] != 0;
            this.pointCount = packed[2];
            this.clockwise = packed[3];
            this.device = packed[4];
            this.pointsX = new int[this.pointCount];
            this.pointsY = new int[this.pointCount];
            for (int i = 0; i < this.pointCount; i++) {
                this.pointsX[i] = packed[5 + 2 * i];
                this.pointsY[i] = packed[5 + 2 * i + 1];
            }
            this.x = this.hasPoint ? this.pointsX[0] : -1;
            this.y = this.hasPoint ? this.pointsY[0] : -1;
        }
    }

    enum TapOutcome {
        SINGLE_TAP,
        DOUBLE_TAP,
    }

    static GestureEvent parseGestureEvent(String coord) {
        return new GestureEvent(nativeParseGestureEvent(coord));
    }

    static int selectTiltSensor(List<Sensor> sensors) {
        if (sensors == null) {
            return nativeSelectTiltSensor(null, null, null, null, null, null);
        }
        int n = sensors.size();
        boolean[] present = new boolean[n];
        int[] types = new int[n];
        String[] stringTypes = new String[n];
        String[] names = new String[n];
        boolean[] wakeUps = new boolean[n];
        int[] modes = new int[n];
        packSensors(sensors, present, types, stringTypes, names, wakeUps, modes);
        return nativeSelectTiltSensor(present, types, stringTypes, names, wakeUps, modes);
    }

    static String formatSensorSummary(List<Sensor> sensors) {
        if (sensors == null) {
            return nativeFormatSensorSummary(null, null, null, null, null, null);
        }
        int n = sensors.size();
        boolean[] present = new boolean[n];
        int[] types = new int[n];
        String[] stringTypes = new String[n];
        String[] names = new String[n];
        boolean[] wakeUps = new boolean[n];
        int[] modes = new int[n];
        packSensors(sensors, present, types, stringTypes, names, wakeUps, modes);
        return nativeFormatSensorSummary(present, types, stringTypes, names, wakeUps, modes);
    }

    private static void packSensors(List<Sensor> sensors, boolean[] present, int[] types,
            String[] stringTypes, String[] names, boolean[] wakeUps, int[] modes) {
        for (int i = 0; i < sensors.size(); i++) {
            Sensor s = sensors.get(i);
            if (s != null) {
                present[i] = true;
                types[i] = s.getType();
                stringTypes[i] = s.getStringType();
                names[i] = s.getName();
                wakeUps[i] = s.isWakeUpSensor();
                modes[i] = s.getReportingMode();
            }
        }
    }

    static native boolean supportsSingleTapNode39(String raw);

    static native boolean isAodSingleTapActive(boolean aodAlwaysOn, int oemGestureBitfield,
            boolean dozeTapGesture, boolean panelSupportsSingleTap);

    static native int withOemAodSingleTapBit(int currentBitfield, boolean enabled);

    static native boolean shouldArmGestureEnable(boolean doubleTapOn, boolean aodSingleTapActive,
            int drawnMask);

    static native int computeGestureMask(boolean doubleTapOn, boolean aodSingleTapActive,
            boolean lockscreenSecure, int drawnMask);

    static native boolean shouldReprobeTiltSensor(boolean hasCachedSensor, boolean cachedIsWakeUp);

    static native String palmToSleepNodeValue(boolean keyguardLocked, boolean interactive);

    static native boolean isPalmSleepAllowedPackage(String focusedPackage, String[] allowList);

    private static native int[] nativeParseGestureEvent(String coord);

    private static native int nativeSelectTiltSensor(boolean[] present, int[] types,
            String[] stringTypes, String[] names, boolean[] wakeUps, int[] reportingModes);

    private static native String nativeFormatSensorSummary(boolean[] present, int[] types,
            String[] stringTypes, String[] names, boolean[] wakeUps, int[] reportingModes);

    // ========================================================================
    // Stateful native handle wrappers
    // ========================================================================

    static final class SingleTapSynthesizer implements AutoCloseable {
        private long mNativeHandle;

        SingleTapSynthesizer(float samePointDistanceSquare) {
            mNativeHandle = nativeSingleTapCreate(samePointDistanceSquare);
        }

        synchronized TapOutcome onSingleTap(int x, int y, boolean hasPoint,
                long elapsedRealtimeMs, boolean doubleTapEnabled) {
            int outcome = nativeSingleTapOnTap(
                    mNativeHandle, x, y, hasPoint, elapsedRealtimeMs, doubleTapEnabled);
            return outcome == 1 ? TapOutcome.DOUBLE_TAP : TapOutcome.SINGLE_TAP;
        }

        synchronized void expire(long scheduledTapTimeMs) {
            nativeSingleTapExpire(mNativeHandle, scheduledTapTimeMs);
        }

        synchronized void clear() {
            nativeSingleTapClear(mNativeHandle);
        }

        @Override
        public synchronized void close() {
            long h = mNativeHandle;
            mNativeHandle = 0L;
            if (h != 0L) {
                nativeSingleTapDestroy(h);
            }
        }
    }

    static final class LiftToWakeStateMachine implements AutoCloseable {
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
        private long mNativeHandle;

        private final Runnable mPutDownSleepRunnable = this::runPutDownTimeout;
        private final Runnable mUnregisterTiltRunnable = this::runUnregisterTimeout;

        private void runPutDownTimeout() {
            int flags;
            synchronized (this) {
                if (mNativeHandle == 0L) {
                    return;
                }
                boolean settingEnabled = mSink.isSettingEnabled();
                boolean interactive = settingEnabled && mSink.isInteractive();
                boolean keyguardInFront = interactive && mSink.isKeyguardLockedAndInFront();
                flags = nativeLiftOnPutDownTimeout(
                        mNativeHandle, settingEnabled, interactive, keyguardInFront);
            }
            dispatchActions(flags);
        }

        private void runUnregisterTimeout() {
            int flags;
            synchronized (this) {
                if (mNativeHandle == 0L) {
                    return;
                }
                flags = nativeLiftOnUnregisterTimeout(mNativeHandle);
            }
            dispatchActions(flags);
        }

        LiftToWakeStateMachine(Sink sink, Scheduler scheduler, Clock clock) {
            mSink = sink;
            mScheduler = scheduler;
            mClock = clock;
            mNativeHandle = nativeLiftCreate();
        }

        void onStart() {
            int flags;
            synchronized (this) {
                boolean enabled = mSink.isSettingEnabled();
                boolean interactive = enabled && mSink.isInteractive();
                flags = nativeLiftOnStart(mNativeHandle, enabled, interactive);
            }
            dispatchActions(flags);
        }

        void onUserSwitched() {
            int flags;
            synchronized (this) {
                boolean enabled = mSink.isSettingEnabled();
                boolean interactive = enabled && mSink.isInteractive();
                flags = nativeLiftOnUserSwitched(mNativeHandle, enabled, interactive);
            }
            dispatchActions(flags);
        }

        void onSettingChanged() {
            int flags;
            synchronized (this) {
                flags = nativeLiftOnSettingChanged(mNativeHandle, mSink.isSettingEnabled());
            }
            dispatchActions(flags);
        }

        void onScreenOff() {
            int flags;
            synchronized (this) {
                flags = nativeLiftOnScreenOff(mNativeHandle, mSink.isSettingEnabled());
            }
            dispatchActions(flags);
        }

        void onScreenOn() {
            int flags;
            synchronized (this) {
                boolean enabled = mSink.isSettingEnabled();
                long now = enabled ? mClock.elapsedRealtime() : 0L;
                flags = nativeLiftOnScreenOn(mNativeHandle, enabled, now);
            }
            dispatchActions(flags);
        }

        boolean onTiltEvent(float value) {
            int flags;
            synchronized (this) {
                boolean enabled = mSink.isSettingEnabled();
                boolean interactive = enabled && mSink.isInteractive();
                flags = nativeLiftOnTiltEvent(mNativeHandle, value, enabled, interactive);
            }
            dispatchActions(flags);
            return (flags & LIFT_FLAG_TILT_RECOGNIZED) != 0;
        }

        private void dispatchActions(int flags) {
            if ((flags & LIFT_FLAG_CANCEL_PUT_DOWN) != 0) {
                mScheduler.cancel(mPutDownSleepRunnable);
            }
            if ((flags & LIFT_FLAG_CANCEL_UNREGISTER) != 0) {
                mScheduler.cancel(mUnregisterTiltRunnable);
            }
            if ((flags & LIFT_FLAG_REGISTER_TILT) != 0) {
                mSink.setTiltSensorRegistered(true);
            } else if ((flags & LIFT_FLAG_UNREGISTER_TILT) != 0) {
                mSink.setTiltSensorRegistered(false);
            }
            if ((flags & LIFT_FLAG_WAKE_DEVICE) != 0) {
                mSink.wakeDeviceForLift();
            }
            if ((flags & LIFT_FLAG_SLEEP_DEVICE) != 0) {
                mSink.sleepDeviceForPutDown();
            }
            if ((flags & LIFT_FLAG_SCHEDULE_PUT_DOWN_500MS) != 0) {
                mScheduler.schedule(mPutDownSleepRunnable, LIFT_PUT_DOWN_SLEEP_DELAY_MS);
            }
            if ((flags & LIFT_FLAG_SCHEDULE_UNREGISTER_4000MS) != 0) {
                mScheduler.schedule(mUnregisterTiltRunnable, LIFT_UNREGISTER_AFTER_WAKE_MS);
            } else if ((flags & LIFT_FLAG_SCHEDULE_UNREGISTER_0MS) != 0) {
                mScheduler.schedule(mUnregisterTiltRunnable, 0L);
            }
        }

        @Override
        public synchronized void close() {
            mScheduler.cancel(mPutDownSleepRunnable);
            mScheduler.cancel(mUnregisterTiltRunnable);
            long h = mNativeHandle;
            mNativeHandle = 0L;
            if (h != 0L) {
                nativeLiftDestroy(h);
            }
        }
    }

    static final class TouchParamConfig implements AutoCloseable {
        private long mNativeHandle;

        private TouchParamConfig(long handle) {
            mNativeHandle = handle;
        }

        static TouchParamConfig parse(String xml) {
            return new TouchParamConfig(nativeTouchParamParse(xml));
        }

        synchronized int version() {
            return nativeTouchParamVersion(mNativeHandle);
        }

        synchronized int minGear() {
            return nativeTouchParamMinGear(mNativeHandle);
        }

        synchronized int maxGear() {
            return nativeTouchParamMaxGear(mNativeHandle);
        }

        synchronized boolean hasMultipleGears() {
            return nativeTouchParamHasMultipleGears(mNativeHandle);
        }

        synchronized boolean hasConfig() {
            return nativeTouchParamHasConfig(mNativeHandle);
        }

        synchronized int defaultCommandCount() {
            return nativeTouchParamDefaultCommandCount(mNativeHandle);
        }

        synchronized List<String> defaultCommands() {
            String[] raw = nativeTouchParamDefaultCommands(mNativeHandle);
            if (raw == null || raw.length == 0) {
                return Collections.emptyList();
            }
            return Collections.unmodifiableList(Arrays.asList(raw));
        }

        synchronized boolean selectGear(int gear, int deviceId) {
            return nativeTouchParamSelectGear(mNativeHandle, gear, deviceId);
        }

        synchronized String resetToDefaults() {
            return nativeTouchParamResetToDefaults(mNativeHandle);
        }

        synchronized String onForegroundChanged(String pkg, String activity, boolean fullscreen) {
            return nativeTouchParamOnForegroundChanged(mNativeHandle, pkg, activity, fullscreen);
        }

        synchronized String applyScene(String scenePkg) {
            return nativeTouchParamApplyScene(mNativeHandle, scenePkg);
        }

        @Override
        public synchronized void close() {
            long h = mNativeHandle;
            mNativeHandle = 0L;
            if (h != 0L) {
                nativeTouchParamDestroy(h);
            }
        }
    }

    private static native long nativeSingleTapCreate(float samePointDistanceSquare);

    private static native int nativeSingleTapOnTap(long handle, int x, int y, boolean hasPoint,
            long elapsedRealtimeMs, boolean doubleTapEnabled);

    private static native void nativeSingleTapExpire(long handle, long scheduledTapTimeMs);

    private static native void nativeSingleTapClear(long handle);

    private static native void nativeSingleTapDestroy(long handle);

    private static native long nativeLiftCreate();

    private static native int nativeLiftOnStart(
            long handle, boolean settingEnabled, boolean interactive);

    private static native int nativeLiftOnUserSwitched(
            long handle, boolean settingEnabled, boolean interactive);

    private static native int nativeLiftOnSettingChanged(long handle, boolean settingEnabled);

    private static native int nativeLiftOnScreenOff(long handle, boolean settingEnabled);

    private static native int nativeLiftOnScreenOn(
            long handle, boolean settingEnabled, long nowMs);

    private static native int nativeLiftOnTiltEvent(
            long handle, float value, boolean settingEnabled, boolean interactive);

    private static native int nativeLiftOnPutDownTimeout(long handle, boolean settingEnabled,
            boolean interactive, boolean keyguardLockedAndInFront);

    private static native int nativeLiftOnUnregisterTimeout(long handle);

    private static native void nativeLiftDestroy(long handle);

    private static native long nativeTouchParamParse(String xml);

    private static native int nativeTouchParamVersion(long handle);

    private static native int nativeTouchParamMinGear(long handle);

    private static native int nativeTouchParamMaxGear(long handle);

    private static native boolean nativeTouchParamHasMultipleGears(long handle);

    private static native boolean nativeTouchParamHasConfig(long handle);

    private static native int nativeTouchParamDefaultCommandCount(long handle);

    private static native String[] nativeTouchParamDefaultCommands(long handle);

    private static native boolean nativeTouchParamSelectGear(long handle, int gear, int deviceId);

    private static native String nativeTouchParamResetToDefaults(long handle);

    private static native String nativeTouchParamOnForegroundChanged(
            long handle, String pkg, String activity, boolean fullscreen);

    private static native String nativeTouchParamApplyScene(long handle, String scenePkg);

    private static native void nativeTouchParamDestroy(long handle);
}
