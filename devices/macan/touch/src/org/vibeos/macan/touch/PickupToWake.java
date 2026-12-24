// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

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
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import java.util.List;

/**
 * Wake on pickup for macan's OnePlus pickup sensor ({@link PickupToWakeLogic}), driven by AOSP's
 * "Lift to check phone" switch {@link Settings.Secure#DOZE_PICK_UP_GESTURE} (default
 * {@code config_dozePickupGestureEnabled}). Reference: LineageOS {@code hardware/oplus/packages/Doze}
 * {@code PickupSensor} / {@code DozeService} (register on screen off, unregister on screen on,
 * wake with a short wakelock), AOSP {@code DozeTriggers.proximityCheckThenCall} (pocket check,
 * 500 ms), and the sensor facts from VibeOS's earlier port of stock {@code ScreenOffGestureService}.
 */
final class PickupToWake {
    private static final String TAG = TouchHal.TAG;
    private static final String WAKE_TAG = "vibeos.wakeup.gesture:PICK_UP";
    /** Qualcomm gesture proximity, as {@link TapToWake}; fallback AOSP TYPE_PROXIMITY. */
    private static final int SENSOR_GESTURE_PROX = 33171066;
    private static final long HANDOFF_WAKELOCK_MS = 2_000L;

    private final Context mContext;
    private final Handler mHandler;
    private final PowerManager mPower;
    private final SensorManager mSensors;
    private final PickupToWakeLogic.Decider mDecider = new PickupToWakeLogic.Decider();

    private Sensor mPickup;
    private Sensor mProx;
    private boolean mGestureProx;
    private boolean mRegistered;

    /** The proximity check in progress (one at a time), with the wakelock that covers it. */
    private PowerManager.WakeLock mCheckLock;
    private final Runnable mCheckTimeout = () -> finishCheck(null);

    private final SensorEventListener mPickupListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            if (e.values == null || e.values.length == 0) return;
            PickupToWakeLogic.Decision d = mDecider.onEvent(e.values[0], SystemClock.elapsedRealtime(),
                    enabled(), mPower.isInteractive());
            Log.i(TAG, "pickup: value " + e.values[0] + " -> " + d);
            if (d == PickupToWakeLogic.Decision.CHECK_PROXIMITY_THEN_WAKE) startCheck();
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final SensorEventListener mProxListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            finishCheck(e.values);
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    PickupToWake(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("pickuptowake");
        t.start();
        mHandler = new Handler(t.getLooper());
        mPower = context.getSystemService(PowerManager.class);
        mSensors = context.getSystemService(SensorManager.class);
    }

    void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                // Hold the CPU until the handler has (un)registered, so suspend cannot come first.
                final PowerManager.WakeLock wl = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "VibeOSTouch:pickupScreen");
                wl.acquire(HANDOFF_WAKELOCK_MS);
                mHandler.post(() -> {
                    try {
                        update(intent.getAction());
                    } finally {
                        if (wl.isHeld()) wl.release();
                    }
                });
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);

        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOZE_PICK_UP_GESTURE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        update("switch");
                    }
                }, UserHandle.USER_ALL);

        mHandler.post(() -> {
            mPickup = findPickupSensor();
            mProx = mSensors.getDefaultSensor(SENSOR_GESTURE_PROX, true);
            mGestureProx = mProx != null;
            if (mProx == null) mProx = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            Log.i(TAG, "pickup: start " + (enabled() ? "on" : "off") + ", sensor " + mPickup
                    + ", proximity " + mProx);
            update("start");
        });
    }

    private Sensor findPickupSensor() {
        List<Sensor> all = mSensors.getSensorList(Sensor.TYPE_ALL);
        int n = all.size();
        int[] types = new int[n];
        boolean[] wake = new boolean[n];
        String[] names = new String[n];
        for (int i = 0; i < n; i++) {
            types[i] = all.get(i).getType();
            wake[i] = all.get(i).isWakeUpSensor();
            names[i] = all.get(i).getName();
        }
        int i = PickupToWakeLogic.selectPickupSensor(types, wake, names);
        return i < 0 ? null : all.get(i);
    }

    private boolean enabled() {
        int def = mContext.getResources().getBoolean(
                com.android.internal.R.bool.config_dozePickupGestureEnabled) ? 1 : 0;
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOZE_PICK_UP_GESTURE, def, UserHandle.USER_CURRENT) != 0;
    }

    private void update(String why) {
        boolean listen = PickupToWakeLogic.shouldListen(enabled(), mPower.isInteractive(), mPickup != null);
        if (listen && !mRegistered) {
            mRegistered = mSensors.registerListener(mPickupListener, mPickup,
                    SensorManager.SENSOR_DELAY_NORMAL, 0, mHandler);
            Log.i(TAG, "pickup: listening (" + why + "): " + mRegistered);
        } else if (!listen && mRegistered) {
            mSensors.unregisterListener(mPickupListener);
            mRegistered = false;
            Log.i(TAG, "pickup: stopped (" + why + ")");
        }
        if (!listen) finishCheck(null, false);
    }

    private void startCheck() {
        if (mCheckLock != null) return; // one check at a time
        mCheckLock = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibeOSTouch:pickupCheck");
        mCheckLock.acquire(PickupToWakeLogic.PROXIMITY_TIMEOUT_MS + HANDOFF_WAKELOCK_MS);
        if (mProx == null || !mSensors.registerListener(mProxListener, mProx,
                SensorManager.SENSOR_DELAY_FASTEST, mHandler)) {
            Log.w(TAG, "pickup: no proximity sensor to check");
            finishCheck(null);
            return;
        }
        mHandler.postDelayed(mCheckTimeout, PickupToWakeLogic.PROXIMITY_TIMEOUT_MS);
    }

    private void finishCheck(float[] proximity) {
        finishCheck(proximity, true);
    }

    private void finishCheck(float[] proximity, boolean wake) {
        if (mCheckLock == null) return;
        mHandler.removeCallbacks(mCheckTimeout);
        mSensors.unregisterListener(mProxListener);
        try {
            if (!wake) return;
            if (PickupToWakeLogic.near(proximity, mGestureProx, mProx == null ? 0f : mProx.getMaximumRange())) {
                Log.i(TAG, "pickup: covered (pocket), not waking");
            } else if (!mPower.isInteractive()) {
                Log.i(TAG, "pickup: waking" + (proximity == null ? " (no proximity reading)" : ""));
                mPower.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_LIFT, WAKE_TAG);
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "pickup: PowerManager.wakeUp failed", e);
        } finally {
            if (mCheckLock.isHeld()) mCheckLock.release();
            mCheckLock = null;
        }
    }
}
