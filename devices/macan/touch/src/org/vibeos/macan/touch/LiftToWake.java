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

/**
 * Lift to wake ("Raise to wake", W4.7), reimplemented from stock OplusGestureUI
 * {@code ScreenOffGestureService} (review/gestures-spec-2026-12-14.md, section 2):
 * <ul>
 * <li>Setting: {@code Settings.Secure} {@code "oplus_customize_gesture_wake_up_arouse"}
 *     (0/1, default 0).
 * <li>Sensor: wakeup {@link Sensor#TYPE_TILT_DETECTOR} (22), fallback 65611, at
 *     {@link SensorManager#SENSOR_DELAY_NORMAL}.
 * <li>Lift ({@code values[0] == 0.0f}): wakes via {@link PowerManager#wakeUp} with
 *     {@link PowerManager#WAKE_REASON_APPLICATION} and stock reason
 *     {@code "oplus.wakeup.gesture:LIFT_HAND"}. Keeps sensor registered for 4000 ms after
 *     lift wake (750 ms screen-on debounce) so immediate put-down can turn the screen off.
 * <li>Put down ({@code values[0] == 1.0f}): after 500 ms, sleeps the device if still
 *     interactive with keyguard locked and unoccluded.
 * </ul>
 */
final class LiftToWake {
    private static final String TAG = TouchHal.TAG;
    private static final int SENSOR_TILT_FALLBACK = 65611;
    private static final String WAKE_REASON_LIFT = "oplus.wakeup.gesture:LIFT_HAND";

    private static volatile LiftToWake sInstance;

    private final Context mContext;
    private final Handler mHandler;
    private final PowerManager mPower;
    private final SensorManager mSensors;
    private final KeyguardManager mKeyguard;
    private final GestureLogic.LiftToWakeStateMachine mStateMachine;

    private Sensor mTiltSensor;
    private volatile boolean mSupported;
    private boolean mRegistered;

    private final SensorEventListener mTiltListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) {
                return;
            }
            if (!mStateMachine.onTiltEvent(event.values[0])) {
                Log.w(TAG, "lift to wake: unknown tilt sensor value=" + event.values[0]);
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
                        Log.i(TAG, "lift to wake: waking device");
                        mPower.wakeUp(SystemClock.uptimeMillis(),
                                PowerManager.WAKE_REASON_APPLICATION, WAKE_REASON_LIFT);
                    }

                    @Override
                    public void sleepDeviceForPutDown() {
                        Log.i(TAG, "lift to wake: put down on lock screen, sleeping");
                        mPower.goToSleep(SystemClock.uptimeMillis());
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
        mTiltSensor = mSensors.getDefaultSensor(Sensor.TYPE_TILT_DETECTOR, true);
        if (mTiltSensor == null) {
            mTiltSensor = mSensors.getDefaultSensor(SENSOR_TILT_FALLBACK, true);
        }
        mSupported = (mTiltSensor != null);
        Log.i(TAG, "lift to wake tilt sensor: " + mTiltSensor);
        if (!mSupported) {
            return;
        }

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                final String action = intent.getAction();
                mHandler.post(() -> {
                    if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        mStateMachine.onScreenOff();
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        mStateMachine.onScreenOn();
                    } else {
                        mStateMachine.onSettingChanged();
                        LiftToWakeSwitchProvider.notifyChanged(mContext);
                    }
                });
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);

        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(TouchKeys.SECURE_WAKE_UP_AROUSE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        Log.i(TAG, "lift to wake setting changed: " + (isEnabled() ? "on" : "off"));
                        mStateMachine.onSettingChanged();
                        LiftToWakeSwitchProvider.notifyChanged(mContext);
                    }
                }, UserHandle.USER_ALL);

        mHandler.post(() -> {
            Log.i(TAG, "lift to wake start: " + (isEnabled() ? "on" : "off"));
            mStateMachine.onStart();
        });
    }

    boolean isSupported() {
        return mSupported;
    }

    boolean isEnabled() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_WAKE_UP_AROUSE, 0, UserHandle.USER_CURRENT) != 0;
    }

    void setEnabled(boolean enabled) {
        Settings.Secure.putIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_WAKE_UP_AROUSE, enabled ? 1 : 0, UserHandle.USER_CURRENT);
        mHandler.post(mStateMachine::onSettingChanged);
        LiftToWakeSwitchProvider.notifyChanged(mContext);
    }

    private void updateSensorRegistration(boolean registered) {
        if (mTiltSensor == null) {
            return;
        }
        if (registered && !mRegistered) {
            mRegistered = mSensors.registerListener(mTiltListener, mTiltSensor,
                    SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            Log.i(TAG, "lift to wake: tilt sensor registered=" + mRegistered);
        } else if (!registered && mRegistered) {
            mSensors.unregisterListener(mTiltListener);
            mRegistered = false;
            Log.i(TAG, "lift to wake: tilt sensor unregistered");
        }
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
