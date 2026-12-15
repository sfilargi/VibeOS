// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.ActivityTaskManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Lift to wake ("Raise to wake", W4.7), reimplemented from stock OplusGestureUI
 * {@code ScreenOffGestureService} (review/gestures-spec-2026-12-14.md, section 2, and
 * review/fix16-liftwake-spec-2026-12-14.md):
 * <ul>
 * <li>Feature gate: macan declares {@code oplus.software.wake_up_arouse_support} in stock
 *     {@code my_product/etc/permissions/oplus.feature.android.xml}, so the feature is always
 *     supported on macan and never hidden on a boot-time sensor probe.
 * <li>Setting: {@code Settings.Secure} {@code "oplus_customize_gesture_wake_up_arouse"}
 *     (0/1, default 0).
 * <li>Sensor: wakeup {@link Sensor#TYPE_TILT_DETECTOR} (22, backed by vendor
 *     {@code oplus_pick_up_motion} in {@code sensors.qsh.so}), fallback 65611 ({@code 0x1004b}),
 *     non-wakeup variants, {@code android.sensor.tilt_detector}, or pickup/tilt sensor name,
 *     registered at {@link SensorManager#SENSOR_DELAY_NORMAL} with {@code maxReportLatencyUs = 0}.
 * <li>Lift ({@code values[0] == 0.0f}): wakes via {@link PowerManager#wakeUp} with
 *     {@link PowerManager#WAKE_REASON_APPLICATION} and stock reason
 *     {@code "oplus.wakeup.gesture:LIFT_HAND"} (with {@code FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP}
 *     fallback if still non-interactive). Keeps sensor registered for 4000 ms after lift wake
 *     (750 ms screen-on debounce) so immediate put-down can turn the screen off.
 * <li>Put down ({@code values[0] == 1.0f}): after 500 ms, sleeps the device if still
 *     interactive with keyguard locked and unoccluded.
 * </ul>
 */
final class LiftToWake {
    private static final String TAG = TouchHal.TAG;
    private static final String WAKE_REASON_LIFT = "oplus.wakeup.gesture:LIFT_HAND";
    private static final long SCREEN_WAKELOCK_MS = 2_000L;
    private static final long EVENT_WAKELOCK_MS = 2_000L;
    private static final long WAKE_FALLBACK_LOCK_MS = 5_000L;

    private static volatile LiftToWake sInstance;

    private final Context mContext;
    private final Handler mHandler;
    private final PowerManager mPower;
    private final SensorManager mSensors;
    private final KeyguardManager mKeyguard;
    private final GestureLogic.LiftToWakeStateMachine mStateMachine;

    private Sensor mTiltSensor;
    private boolean mRegistered;

    private final SensorEventListener mTiltListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                Log.w(TAG, "lift to wake: sensor event empty/null");
                return;
            }
            PowerManager.WakeLock wl = mPower.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "VibeOSTouch:liftEvent");
            wl.acquire(EVENT_WAKELOCK_MS);
            try {
                float value = event.values[0];
                boolean interactive = mPower.isInteractive();
                boolean enabled = isEnabled();
                Log.i(TAG, "lift to wake: event value=" + value
                        + " len=" + event.values.length
                        + " ts=" + event.timestamp
                        + " interactive=" + interactive
                        + " enabled=" + enabled);
                if (!mStateMachine.onTiltEvent(value)) {
                    Log.w(TAG, "lift to wake: unknown tilt sensor value=" + value);
                }
            } finally {
                if (wl.isHeld()) {
                    wl.release();
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private LiftToWake(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("liftToWake");
        t.start();
        mHandler = new Handler(t.getLooper());
        mPower = context.getSystemService(PowerManager.class);
        mSensors = context.getSystemService(SensorManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mStateMachine = new GestureLogic.LiftToWakeStateMachine(
                new GestureLogic.LiftToWakeStateMachine.Sink() {
                    @Override
                    public void setTiltSensorRegistered(boolean registered) {
                        updateSensorRegistration(registered);
                    }

                    @Override
                    public void wakeDeviceForLift() {
                        wakeDevice();
                    }

                    @Override
                    public void sleepDeviceForPutDown() {
                        sleepDevice();
                    }

                    @Override
                    public boolean isSettingEnabled() {
                        return isEnabled();
                    }

                    @Override
                    public boolean isInteractive() {
                        return mPower.isInteractive();
                    }

                    @Override
                    public boolean isKeyguardLockedAndInFront() {
                        return isLockScreenInFront();
                    }
                },
                new GestureLogic.LiftToWakeStateMachine.Scheduler() {
                    @Override
                    public void schedule(Runnable action, long delayMs) {
                        mHandler.postDelayed(action, delayMs);
                    }

                    @Override
                    public void cancel(Runnable action) {
                        mHandler.removeCallbacks(action);
                    }
                },
                SystemClock::elapsedRealtime);
    }

    static LiftToWake init(Context context) {
        LiftToWake instance = new LiftToWake(context);
        sInstance = instance;
        instance.start();
        return instance;
    }

    static LiftToWake get() {
        return sInstance;
    }

    private void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                final String action = intent == null ? null : intent.getAction();
                // Hold a partial wakelock across the hand-off to mHandler so CPU suspend
                // cannot race ahead of screen-off tilt sensor registration.
                final PowerManager.WakeLock wl = mPower.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, "VibeOSTouch:liftScreen");
                wl.acquire(SCREEN_WAKELOCK_MS);
                mHandler.post(() -> {
                    try {
                        if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                            mStateMachine.onScreenOff();
                        } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                            mStateMachine.onScreenOn();
                        } else if (Intent.ACTION_USER_SWITCHED.equals(action)) {
                            Log.i(TAG, "lift to wake: user switched enabled=" + isEnabled()
                                    + " interactive=" + mPower.isInteractive());
                            mStateMachine.onUserSwitched();
                            LiftToWakeSwitchProvider.notifyChanged(mContext);
                        }
                    } finally {
                        if (wl.isHeld()) {
                            wl.release();
                        }
                    }
                });
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);

        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(TouchKeys.SECURE_WAKE_UP_AROUSE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        Log.i(TAG, "lift to wake: setting changed enabled=" + isEnabled()
                                + " interactive=" + mPower.isInteractive());
                        mStateMachine.onSettingChanged();
                        LiftToWakeSwitchProvider.notifyChanged(mContext);
                    }
                }, UserHandle.USER_ALL);

        mHandler.post(() -> {
            resolveTiltSensor("start");
            Log.i(TAG, "lift to wake: start enabled=" + isEnabled()
                    + " interactive=" + mPower.isInteractive()
                    + " sensor=" + describeSensor(mTiltSensor));
            mStateMachine.onStart();
        });
    }

    /**
     * Stock macan declares {@code oplus.software.wake_up_arouse_support}, and OplusGestureUI
     * gates the "Raise to wake" switch solely on that feature flag (never on boot-time sensor
     * availability). Always true on macan.
     */
    boolean isSupported() {
        return true;
    }

    boolean isEnabled() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_WAKE_UP_AROUSE, 0, UserHandle.USER_CURRENT) != 0;
    }

    void setEnabled(boolean enabled) {
        Settings.Secure.putIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_WAKE_UP_AROUSE, enabled ? 1 : 0, UserHandle.USER_CURRENT);
        Log.i(TAG, "lift to wake: setEnabled=" + enabled);
        mHandler.post(mStateMachine::onSettingChanged);
        LiftToWakeSwitchProvider.notifyChanged(mContext);
    }

    private Sensor resolveTiltSensor(String why) {
        if (mSensors == null) {
            Log.w(TAG, "lift to wake: SensorManager is null (" + why + ")");
            mTiltSensor = null;
            return null;
        }
        List<Sensor> allSensors = mSensors.getSensorList(Sensor.TYPE_ALL);
        List<GestureLogic.TiltSensorInfo> infos = toSensorInfos(allSensors);
        int idx = GestureLogic.selectTiltSensor(infos);
        Sensor chosen = (idx >= 0) ? allSensors.get(idx) : null;

        if (chosen == null) {
            List<Sensor> dynamicSensors = mSensors.getDynamicSensorList(Sensor.TYPE_ALL);
            if (dynamicSensors != null && !dynamicSensors.isEmpty()) {
                int dynIdx = GestureLogic.selectTiltSensor(toSensorInfos(dynamicSensors));
                if (dynIdx >= 0) {
                    chosen = dynamicSensors.get(dynIdx);
                }
            }
        }
        if (chosen == null) {
            chosen = probeDefaultFallbacks();
        }

        mTiltSensor = chosen;
        if (chosen != null) {
            Log.i(TAG, "lift to wake: sensor choice (" + why + "): " + describeSensor(chosen));
        } else {
            Log.w(TAG, "lift to wake: no usable tilt sensor found (" + why + "); "
                    + GestureLogic.formatSensorSummary(infos));
        }
        return chosen;
    }

    private Sensor probeDefaultFallbacks() {
        Sensor s = mSensors.getDefaultSensor(GestureLogic.SENSOR_TYPE_TILT_DETECTOR, true);
        if (s != null) {
            return s;
        }
        s = mSensors.getDefaultSensor(GestureLogic.SENSOR_TYPE_OPLUS_TILT_FALLBACK, true);
        if (s != null) {
            return s;
        }
        s = mSensors.getDefaultSensor(GestureLogic.SENSOR_TYPE_TILT_DETECTOR, false);
        if (s != null) {
            return s;
        }
        return mSensors.getDefaultSensor(GestureLogic.SENSOR_TYPE_OPLUS_TILT_FALLBACK, false);
    }

    private static List<GestureLogic.TiltSensorInfo> toSensorInfos(List<Sensor> sensors) {
        if (sensors == null || sensors.isEmpty()) {
            return List.of();
        }
        List<GestureLogic.TiltSensorInfo> out = new ArrayList<>(sensors.size());
        for (Sensor s : sensors) {
            if (s == null) {
                out.add(null);
            } else {
                out.add(new GestureLogic.TiltSensorInfo(
                        s.getType(), s.getStringType(), s.getName(),
                        s.isWakeUpSensor(), s.getReportingMode()));
            }
        }
        return out;
    }

    private static String describeSensor(Sensor s) {
        if (s == null) {
            return "null";
        }
        return "{name=" + s.getName()
                + ", type=" + s.getType()
                + ", stringType=" + s.getStringType()
                + ", wakeUp=" + s.isWakeUpSensor()
                + ", mode=" + s.getReportingMode() + "}";
    }

    private void updateSensorRegistration(boolean registered) {
        if (registered) {
            if (mRegistered) {
                return;
            }
            boolean usedCachedWakeup = false;
            if (GestureLogic.shouldReprobeTiltSensor(
                    mTiltSensor != null, mTiltSensor != null && mTiltSensor.isWakeUpSensor())) {
                resolveTiltSensor(mTiltSensor == null ? "register" : "reprobe");
            } else {
                usedCachedWakeup = true;
            }
            if (mTiltSensor == null) {
                Log.w(TAG, "lift to wake: register skipped (no usable tilt sensor)");
                return;
            }
            Sensor attempted = mTiltSensor;
            mRegistered = mSensors.registerListener(mTiltListener, attempted,
                    SensorManager.SENSOR_DELAY_NORMAL, 0, mHandler);
            Log.i(TAG, "lift to wake: register result=" + mRegistered
                    + " sensor=" + describeSensor(attempted)
                    + " delay=NORMAL latencyUs=0");
            if (!mRegistered) {
                // Clear potentially stale Sensor handle (e.g. after sensor HAL restart); if we
                // just tried a cached handle, re-resolve and retry once immediately.
                mTiltSensor = null;
                if (usedCachedWakeup && resolveTiltSensor("retry") != null) {
                    attempted = mTiltSensor;
                    mRegistered = mSensors.registerListener(mTiltListener, attempted,
                            SensorManager.SENSOR_DELAY_NORMAL, 0, mHandler);
                    Log.i(TAG, "lift to wake: retry register result=" + mRegistered
                            + " sensor=" + describeSensor(attempted)
                            + " delay=NORMAL latencyUs=0");
                    if (!mRegistered) {
                        mTiltSensor = null;
                    }
                }
            }
        } else if (mRegistered) {
            mSensors.unregisterListener(mTiltListener);
            mRegistered = false;
            Log.i(TAG, "lift to wake: unregister sensor=" + describeSensor(mTiltSensor));
        }
    }

    private void wakeDevice() {
        boolean before = mPower.isInteractive();
        try {
            mPower.wakeUp(SystemClock.uptimeMillis(),
                    PowerManager.WAKE_REASON_APPLICATION, WAKE_REASON_LIFT);
        } catch (RuntimeException e) {
            Log.e(TAG, "lift to wake: PowerManager.wakeUp failed: " + e);
        }
        boolean after = mPower.isInteractive();
        boolean usedFallback = false;
        if (!after) {
            usedFallback = true;
            try {
                PowerManager.WakeLock wl = mPower.newWakeLock(PowerManager.FULL_WAKE_LOCK
                        | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE,
                        WAKE_REASON_LIFT);
                wl.acquire(WAKE_FALLBACK_LOCK_MS);
                wl.release();
            } catch (RuntimeException e) {
                Log.e(TAG, "lift to wake: wake lock fallback failed: " + e);
            }
            after = mPower.isInteractive();
        }
        Log.i(TAG, "lift to wake: wake reason=" + WAKE_REASON_LIFT
                + " interactive=" + before + "->" + after
                + (usedFallback ? " fallback=wakelock" : ""));
    }

    private void sleepDevice() {
        boolean before = mPower.isInteractive();
        try {
            mPower.goToSleep(SystemClock.uptimeMillis());
        } catch (RuntimeException e) {
            Log.e(TAG, "lift to wake: PowerManager.goToSleep failed: " + e);
        }
        boolean after = mPower.isInteractive();
        Log.i(TAG, "lift to wake: put down sleep interactive=" + before + "->" + after);
    }

    private boolean isLockScreenInFront() {
        if (!mKeyguard.isKeyguardLocked()) {
            return false;
        }
        try {
            ActivityTaskManager.RootTaskInfo info =
                    ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (info != null && info.isVisible && info.topActivity != null
                    && !"com.android.systemui".equals(info.topActivity.getPackageName())) {
                return false;
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "lift to wake: getFocusedRootTaskInfo failed: " + e);
        }
        return true;
    }
}
