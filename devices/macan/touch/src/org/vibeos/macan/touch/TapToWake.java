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
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

/**
 * Double tap to wake, as stock OnePlus does it (review/oplus-taptowake-2026-12-13.md,
 * section 8.1), following AOSP's switch (Settings.Secure.DOUBLE_TAP_TO_WAKE):
 * <ul>
 * <li>Arming (stock SystemUI): node 21, the panel's gesture mask, is double tap only (2);
 * node 1 (gesture mode) is "1" while the switch is on, written at start, switch-on and
 * every screen-on; "0" when the switch turns off.
 * <li>Proximity (stock system_server): from screen-off to screen-on, the gesture proximity
 * sensor; near (or face down) drops gestures at once and after 10 s turns gesture mode
 * off; far turns it back on at once.
 * <li>Gesture (stock system_server + SystemUI): PhoneWindowManager hands the panel's
 * gesture key to us (config_screenOffGestureKeyCode); a type 1 gesture (double tap) wakes
 * the device with a full wake lock that causes wake-up, as stock's SystemUI does.
 * </ul>
 */
final class TapToWake {
    private static final String TAG = TouchHal.TAG;
    private static final String ACTION_SCREEN_OFF_GESTURE =
            "org.vibeos.intent.action.SCREEN_OFF_GESTURE";

    /** Node 21 bits (gesture database): 0x2 = double tap. Stock settles on 2 for double tap only. */
    private static final int MASK_DOUBLE_TAP = 0x2;
    /** Node 2's first field: the gesture type; 1 = double tap. */
    private static final int GESTURE_DOUBLE_TAP = 1;
    /** qti.sensor.gesture_prox (wakeup); stock falls back to the proximity sensor. */
    private static final int SENSOR_GESTURE_PROX = 33171066;
    private static final long NEAR_DISABLE_DELAY_MS = 10_000;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private final PowerManager mPower;
    private final SensorManager mSensors;
    private Sensor mProx;
    private boolean mProxRegistered;
    /** Last proximity state while the screen is off; false = far (or unknown). */
    private boolean mNear;

    private final Runnable mNearDisable = new Runnable() {
        @Override
        public void run() {
            PowerManager.WakeLock wl = mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "VibeOSTouch:nearDisable");
            wl.acquire(2000);
            try {
                if (mNear && !mPower.isInteractive()) {
                    write(TouchHal.NODE_DOUBLE_TAP_ENABLE, "0", "near for 10 s");
                }
            } finally {
                wl.release();
            }
        }
    };

    private final SensorEventListener mProxListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            // Stock: enabled when far, and (if reported) not face down.
            boolean far = e.values[0] != 0 && (e.values.length <= 1 || e.values[1] != 0);
            if (far == !mNear) {
                return;
            }
            mNear = !far;
            Log.i(TAG, "gesture proximity: " + (mNear ? "near" : "far"));
            mHandler.removeCallbacks(mNearDisable);
            if (mNear) {
                mHandler.postDelayed(mNearDisable, NEAR_DISABLE_DELAY_MS);
            } else if (enabled()) {
                write(TouchHal.NODE_DOUBLE_TAP_ENABLE, "1", "far");
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    TapToWake(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("taptowake");
        t.start();
        mHandler = new Handler(t.getLooper());
        mPower = context.getSystemService(PowerManager.class);
        mSensors = context.getSystemService(SensorManager.class);
    }

    void start() {
        mProx = mSensors.getDefaultSensor(SENSOR_GESTURE_PROX, true);
        if (mProx == null) {
            mProx = mSensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        }
        Log.i(TAG, "gesture proximity sensor: " + mProx);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_SWITCHED);
        // SCREEN_ON/OFF are ordered: the receiver only hands the work to our
        // thread, so a slow HAL never holds up the broadcast (or ANRs us).
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                final String action = intent.getAction();
                mHandler.post(() -> {
                    if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        onScreenOff();
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        onScreenOn();
                    } else {
                        onSwitchChanged();
                    }
                });
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);

        // From PhoneWindowManager (system_server, our uid), only while not interactive.
        // It holds a 1 s wakelock; we take our own for the HAL read and the wake.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                final PowerManager.WakeLock wl = mPower.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, "VibeOSTouch:gesture");
                wl.acquire(1000);
                mHandler.post(() -> {
                    try {
                        onGesture();
                    } finally {
                        wl.release();
                    }
                });
            }
        }, new IntentFilter(ACTION_SCREEN_OFF_GESTURE), Context.RECEIVER_NOT_EXPORTED);

        // PowerManagerService reads the current user's setting; so do we.
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOUBLE_TAP_TO_WAKE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        onSwitchChanged();
                    }
                }, UserHandle.USER_ALL);

        mHandler.post(() -> {
            // AOSP's default is on (def_double_tap_to_wake), applied by a settings upgrade
            // step; write it if the setting is missing, never over a value that is there.
            if (Settings.Secure.getStringForUser(mContext.getContentResolver(),
                    Settings.Secure.DOUBLE_TAP_TO_WAKE, UserHandle.USER_CURRENT) == null) {
                Settings.Secure.putIntForUser(mContext.getContentResolver(),
                        Settings.Secure.DOUBLE_TAP_TO_WAKE, 1, UserHandle.USER_CURRENT);
                Log.i(TAG, "tap to wake setting missing, set to on");
            }
            Log.i(TAG, "start: tap to wake " + (enabled() ? "on" : "off"));
            arm("start");
            if (!mPower.isInteractive()) {
                onScreenOff();
            }
        });
    }

    private boolean enabled() {
        // PowerManagerService's default when the setting is missing (start() fills it in).
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_TO_WAKE, 0, UserHandle.USER_CURRENT) != 0;
    }

    /** Stock SystemUI's arming: the mask, and node 1 from the switch (not at screen-off). */
    private void arm(String why) {
        armMask(why);
        writeIfDifferent(TouchHal.NODE_DOUBLE_TAP_ENABLE, enabled() ? "1" : "0", why);
    }

    private void armMask(String why) {
        if (enabled()) {
            String raw = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_GESTURE_MASK);
            Integer mask = parseHex(raw);
            if (mask == null || mask != MASK_DOUBLE_TAP) {
                write(TouchHal.NODE_GESTURE_MASK, Integer.toString(MASK_DOUBLE_TAP),
                        why + ", mask was " + (raw == null ? null : raw.trim()));
            }
        }
    }

    private void onScreenOff() {
        if (enabled()) {
            // Stock writes only the mask at screen-off; node 1 stays as armed.
            armMask("screen off");
            if (mProx != null && !mProxRegistered) {
                // Fresh registration: the sensor reports its current state first.
                mNear = false;
                mHandler.removeCallbacks(mNearDisable);
                mProxRegistered = mSensors.registerListener(mProxListener, mProx,
                        SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            }
        }
    }

    private void onScreenOn() {
        mHandler.removeCallbacks(mNearDisable);
        if (mProxRegistered) {
            mSensors.unregisterListener(mProxListener);
            mProxRegistered = false;
        }
        mNear = false;
        arm("screen on");
    }

    private void onSwitchChanged() {
        Log.i(TAG, "tap to wake switched " + (enabled() ? "on" : "off"));
        arm("switch");
        if (!enabled()) {
            onScreenOn();   // drops the sensor; arm() above wrote node 1 = 0
        } else if (!mPower.isInteractive()) {
            onScreenOff();
        }
    }

    private void onGesture() {
        if (!enabled() || mPower.isInteractive()) {
            return;
        }
        if (mNear) {
            // Stock drops the gesture and turns gesture mode off at once.
            Log.i(TAG, "gesture while near: dropped");
            mHandler.removeCallbacks(mNearDisable);
            mNearDisable.run();
            return;
        }
        String coord = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_COORDINATE);
        int type = gestureType(coord);
        Log.i(TAG, "gesture type " + type);
        if (type != GESTURE_DOUBLE_TAP) {
            return;
        }
        // Stock SystemUI (OplusBlackScreenGestureDoubleTapController.onDoubleClick).
        PowerManager.WakeLock wl = mPower.newWakeLock(PowerManager.FULL_WAKE_LOCK
                | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE,
                "OplusBlackScreenGestureDoubleTapController:blackGestureWake");   // stock's tag
        wl.acquire(5000);
        wl.release();
        if (!mPower.isInteractive()) {
            // The wake lock did not wake the device (TURN_SCREEN_ON denied?): wake directly.
            Log.w(TAG, "wake lock did not wake the device; waking directly");
            mPower.wakeUp(android.os.SystemClock.uptimeMillis(),
                    PowerManager.WAKE_REASON_GESTURE,
                    "OplusBlackScreenGestureDoubleTapController:blackGestureWake");
        }
    }

    /** The first field of node 2 ("type,x:y,..."), or -1. */
    static int gestureType(String coord) {
        if (coord == null) {
            return -1;
        }
        String s = coord.trim();
        int comma = s.indexOf(',');
        try {
            return Integer.parseInt(comma < 0 ? s : s.substring(0, comma).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Node 21 reads as hex (stock parses it base 16), or null. */
    static Integer parseHex(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        try {
            return (int) Long.parseLong(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void writeIfDifferent(int node, String value, String why) {
        String now = mHal.read(TouchHal.DEVICE_MAIN, node);
        if (now != null && now.trim().equals(value)) {
            return;
        }
        write(node, value, why);
    }

    private void write(int node, String value, String why) {
        Integer r = mHal.write(TouchHal.DEVICE_MAIN, node, value);
        String now = mHal.read(TouchHal.DEVICE_MAIN, node);
        Log.i(TAG, "node " + node + " <- " + value + " (" + why + "): result " + r
                + ", reads " + (now == null ? null : now.trim()));
    }
}
