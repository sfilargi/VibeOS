// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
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
import android.util.TypedValue;

/**
 * Thin hardware touch shim binding standard AOSP wake settings to {@code IOplusTouch}:
 * <ul>
 * <li>{@link Settings.Secure#DOUBLE_TAP_TO_WAKE} arms node 21 ({@code 0x2}) and node 1 ({@code 1}).</li>
 * <li>{@link Settings.Secure#DOZE_TAP_SCREEN_GESTURE} / {@link Settings.Secure#DOZE_ALWAYS_ON}
 *     arms single-tap mode ({@code 0x10000}) when supported by node 39.</li>
 * <li>Proximity guard ({@code qti.sensor.gesture_prox} 33171066, fallback {@code TYPE_PROXIMITY})
 *     suppresses pocket wakes and disarms node 1 after 10 s while near.</li>
 * </ul>
 */
final class TapToWake {
    private static final String TAG = TouchHal.TAG;
    private static final String ACTION_SCREEN_OFF_GESTURE =
            "org.vibeos.intent.action.SCREEN_OFF_GESTURE";
    private static final String ACTION_DOZE_PULSE = "com.android.systemui.doze.pulse";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String WAKE_TAG_DOUBLE_TAP = "vibeos.wakeup.gesture:DOUBLE_TAP";
    private static final String WAKE_TAG_TAP = "vibeos.wakeup.gesture:TAP_SCREEN";

    private static final int SENSOR_GESTURE_PROX = 33171066;
    private static final long NEAR_DISABLE_DELAY_MS = 10_000L;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private final PowerManager mPower;
    private final AlarmManager mAlarms;
    private final SensorManager mSensors;
    private final TapToWakeLogic.SingleTapSynthesizer mSynthesizer;

    private Sensor mProx;
    private boolean mProxRegistered;
    private boolean mNear;
    private volatile boolean mPanelSupportsSingleTap;
    private Runnable mTapExpiry;

    private final Runnable mNearDisable = this::runNearDisable;
    private final AlarmManager.OnAlarmListener mNearDisableAlarm = this::runNearDisable;

    private void runNearDisable() {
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

    private void scheduleNearDisable() {
        cancelNearDisable();
        if (mAlarms != null) {
            mAlarms.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + NEAR_DISABLE_DELAY_MS,
                    "VibeOSTouch:nearDisable",
                    mNearDisableAlarm,
                    mHandler);
        } else {
            mHandler.postDelayed(mNearDisable, NEAR_DISABLE_DELAY_MS);
        }
    }

    private void cancelNearDisable() {
        mHandler.removeCallbacks(mNearDisable);
        if (mAlarms != null) {
            mAlarms.cancel(mNearDisableAlarm);
        }
    }

    private final SensorEventListener mProxListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            boolean far = e.values[0] != 0 && (e.values.length <= 1 || e.values[1] != 0);
            if (far == !mNear) {
                return;
            }
            mNear = !far;
            Log.i(TAG, "gesture proximity: " + (mNear ? "near" : "far"));
            cancelNearDisable();
            if (mNear) {
                scheduleNearDisable();
            } else if (anyGestureEnabled()) {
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
        mAlarms = context.getSystemService(AlarmManager.class);
        mSensors = context.getSystemService(SensorManager.class);
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM,
                TapToWakeLogic.TWO_TAP_DISTANCE_MM, context.getResources().getDisplayMetrics());
        float distSq = px > 0f ? px * px : TapToWakeLogic.DEFAULT_SAME_POINT_DISTANCE_SQ;
        mSynthesizer = new TapToWakeLogic.SingleTapSynthesizer(distSq);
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

        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onSwitchChanged();
            }
        };
        ContentResolver cr = mContext.getContentResolver();
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOUBLE_TAP_TO_WAKE),
                false, observer, UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOZE_ALWAYS_ON),
                false, observer, UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOZE_TAP_SCREEN_GESTURE),
                false, observer, UserHandle.USER_ALL);

        mHandler.post(() -> {
            if (Settings.Secure.getStringForUser(mContext.getContentResolver(),
                    Settings.Secure.DOUBLE_TAP_TO_WAKE, UserHandle.USER_CURRENT) == null) {
                Settings.Secure.putIntForUser(mContext.getContentResolver(),
                        Settings.Secure.DOUBLE_TAP_TO_WAKE, 1, UserHandle.USER_CURRENT);
                Log.i(TAG, "tap to wake setting missing, set to on");
            }
            String cap = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_GESTURE_SUPPORT);
            mPanelSupportsSingleTap = TapToWakeLogic.supportsSingleTapNode39(cap);
            Log.i(TAG, "start: tap to wake " + (doubleTapEnabled() ? "on" : "off")
                    + ", node 39=" + (cap == null ? null : cap.trim())
                    + ", singleTap=" + isSingleTapActive());
            arm("start");
            if (!mPower.isInteractive()) {
                onScreenOff();
            }
        });
    }

    private boolean doubleTapEnabled() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_TO_WAKE, 0, UserHandle.USER_CURRENT) != 0;
    }

    private boolean aodAlwaysOn() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON, 0, UserHandle.USER_CURRENT) != 0;
    }

    private boolean dozeTapGesture() {
        final int def = mContext.getResources().getBoolean(
                com.android.internal.R.bool.config_dozeTapGestureEnabled) ? 1 : 0;
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE, def, UserHandle.USER_CURRENT) != 0;
    }

    private boolean isSingleTapActive() {
        return TapToWakeLogic.isSingleTapActive(
                aodAlwaysOn(), dozeTapGesture(), mPanelSupportsSingleTap);
    }

    private boolean anyGestureEnabled() {
        return TapToWakeLogic.shouldArmGestureEnable(doubleTapEnabled(), isSingleTapActive());
    }

    private void arm(String why) {
        boolean any = anyGestureEnabled();
        armMask(why);
        writeIfDifferent(TouchHal.NODE_DOUBLE_TAP_ENABLE, any ? "1" : "0", why);
    }

    private void armMask(String why) {
        boolean dbl = doubleTapEnabled();
        boolean single = isSingleTapActive();
        if (!TapToWakeLogic.shouldArmGestureEnable(dbl, single)) {
            return;
        }
        int want = TapToWakeLogic.computeGestureMask(dbl, single);
        String raw = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_GESTURE_MASK);
        Integer mask = TapToWakeLogic.parseHex(raw);
        if (mask == null || mask != want) {
            write(TouchHal.NODE_GESTURE_MASK, Integer.toString(want),
                    why + ", mask was " + (raw == null ? null : raw.trim()));
        }
    }

    private void onScreenOff() {
        if (anyGestureEnabled()) {
            armMask("screen off");
            if (mProx != null && !mProxRegistered) {
                mNear = false;
                cancelNearDisable();
                mProxRegistered = mSensors.registerListener(mProxListener, mProx,
                        SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            }
        }
    }

    private void onScreenOn() {
        clearTapExpiry();
        mSynthesizer.clear();
        cancelNearDisable();
        if (mProxRegistered) {
            mSensors.unregisterListener(mProxListener);
            mProxRegistered = false;
        }
        mNear = false;
        arm("screen on");
    }

    private void onSwitchChanged() {
        boolean dbl = doubleTapEnabled();
        boolean single = isSingleTapActive();
        Log.i(TAG, "gestures switched: doubleTap=" + (dbl ? "on" : "off")
                + " singleTap=" + (single ? "on" : "off"));
        arm("switch");
        if (!TapToWakeLogic.shouldArmGestureEnable(dbl, single)) {
            onScreenOn();
        } else if (!mPower.isInteractive()) {
            onScreenOff();
        }
    }

    private void onGesture() {
        boolean dbl = doubleTapEnabled();
        boolean single = isSingleTapActive();
        if (!TapToWakeLogic.shouldArmGestureEnable(dbl, single) || mPower.isInteractive()) {
            return;
        }
        if (mNear) {
            Log.i(TAG, "gesture while near: dropped");
            cancelNearDisable();
            runNearDisable();
            return;
        }
        String coord = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_COORDINATE);
        TapToWakeLogic.GestureEvent ev = TapToWakeLogic.parseGestureEvent(coord);
        Log.i(TAG, "gesture type " + ev.type
                + (ev.hasPoint ? " (" + ev.x + "," + ev.y + ")" : ""));
        if (ev.type == TapToWakeLogic.GESTURE_DOUBLE_TAP) {
            if (dbl) {
                wakeDevice(WAKE_TAG_DOUBLE_TAP, PowerManager.WAKE_REASON_GESTURE);
            }
        } else if (ev.type == TapToWakeLogic.GESTURE_SINGLE_TAP) {
            if (dozeTapGesture()) {
                wakeDevice(WAKE_TAG_TAP, PowerManager.WAKE_REASON_TAP);
            } else if (single) {
                handleSingleTap(ev, dbl);
            }
        }
    }

    private void handleSingleTap(TapToWakeLogic.GestureEvent ev, boolean dbl) {
        final long now = SystemClock.elapsedRealtime();
        if (mSynthesizer.onSingleTap(ev.x, ev.y, ev.hasPoint, now, dbl)) {
            clearTapExpiry();
            Log.i(TAG, "synthesized double tap from single-tap mode");
            wakeDevice(WAKE_TAG_DOUBLE_TAP, PowerManager.WAKE_REASON_GESTURE);
            return;
        }
        if (dbl) {
            clearTapExpiry();
            mTapExpiry = () -> {
                mSynthesizer.expire(now);
                mTapExpiry = null;
            };
            mHandler.postDelayed(mTapExpiry, TapToWakeLogic.DOUBLE_TAP_WINDOW_MS);
        }
        pulseAod();
    }

    private void pulseAod() {
        Intent intent = new Intent(ACTION_DOZE_PULSE)
                .setPackage(PKG_SYSTEMUI)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY
                        | Intent.FLAG_RECEIVER_FOREGROUND);
        mContext.sendBroadcastAsUser(intent, UserHandle.SYSTEM);
    }

    private void wakeDevice(String tag, int reason) {
        try {
            mPower.wakeUp(SystemClock.uptimeMillis(), reason, tag);
        } catch (RuntimeException e) {
            Log.e(TAG, "PowerManager.wakeUp failed (" + tag + ")", e);
        }
    }

    private void clearTapExpiry() {
        if (mTapExpiry != null) {
            mHandler.removeCallbacks(mTapExpiry);
            mTapExpiry = null;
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
