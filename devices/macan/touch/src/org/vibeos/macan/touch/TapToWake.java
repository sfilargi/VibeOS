// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.AlarmManager;
import android.app.KeyguardManager;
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
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.IWindowManager;
import android.view.WindowManagerGlobal;

/**
 * Screen-off touch gestures on macan:
 * <ul>
 * <li>Double tap to wake (review/oplus-taptowake-2026-12-13.md, section 8.1), following
 *     AOSP's switch ({@code Settings.Secure.DOUBLE_TAP_TO_WAKE}): when AOD single-tap is
 *     inactive, node 21 is armed with {@code 2} (double tap only) and node 1 with {@code "1"},
 *     unchanged from stock TapToWake.
 * <li>AOD single tap (type 16) and swipe up (type 23) (W4.6, review/gestures-spec-2026-12-14.md,
 *     section 1): probed via node 39 ({@code sportify_aod}, bit {@code 0x10000}). Active when
 *     AOD ({@code doze_always_on}) is on with stock {@code oem_acc_blackscreen_gestrue_enable}
 *     bit {@code 0x800} (default on), or when AOSP {@code doze_tap_screen_gesture} is on.
 *     Arms node 21 with {@code 0x10000} (clearing {@code 0x2}) plus {@code 0x800000} when
 *     lockscreen is secure. Type 16 pulses AOSP SystemUI ambient display immediately and runs
 *     stock's 500 ms / 5 mm software double-tap synthesizer; type 23 wakes and dismisses
 *     keyguard (matching stock {@code PanoramicAodGestureCallback}).
 * <li>Tap to check phone (Pixel; owner 2026-12-19): with AOSP
 *     {@code DOZE_TAP_SCREEN_GESTURE} on (AOSP default {@code config_dozeTapGestureEnabled}),
 *     the panel runs in single-tap mode and a single tap (type 16) wakes the device with
 *     {@code WAKE_REASON_TAP}, as AOSP {@code DozeTriggers} does for {@code REASON_SENSOR_TAP}.
 * <li>Proximity guard (stock system_server): from screen-off to screen-on, {@code gesture_prox}
 *     (33171066, fallback {@code TYPE_PROXIMITY}) drops gestures while near/face-down and turns
 *     node 1 off after 10 s; far turns it back on at once.
 * </ul>
 */
final class TapToWake {
    private static final String TAG = TouchHal.TAG;
    private static final String ACTION_SCREEN_OFF_GESTURE =
            "org.vibeos.intent.action.SCREEN_OFF_GESTURE";
    /** AOSP SystemUI DozeTriggers.PULSE_ACTION (registered on UserHandle.SYSTEM). */
    private static final String ACTION_DOZE_PULSE = "com.android.systemui.doze.pulse";
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String WAKE_TAG_DOUBLE_TAP =
            "oplus.wakeup.gesture:DOUBLE_TAP_SCREEN";
    private static final String WAKE_TAG_TAP = "vibeos.wakeup.gesture:TAP_SCREEN";
    private static final String WAKE_TAG_SWIPE_UP =
            "oplus.wakeup.gesture:SWIPE_UP_ON_PANORAMIC";

    /** qti.sensor.gesture_prox (wakeup); stock falls back to the proximity sensor. */
    private static final int SENSOR_GESTURE_PROX = 33171066;
    private static final long NEAR_DISABLE_DELAY_MS = 10_000;

    private static volatile TapToWake sInstance;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private final PowerManager mPower;
    private final AlarmManager mAlarms;
    private final SensorManager mSensors;
    private final KeyguardManager mKeyguard;
    private final TouchNative.SingleTapSynthesizer mSynthesizer;
    private final DrawnGestures mDrawn;

    private Sensor mProx;
    private boolean mProxRegistered;
    /** Last proximity state while the screen is off; false = far (or unknown). */
    private boolean mNear;
    private volatile boolean mProbed;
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
            // Stock: enabled when far, and (if reported) not face down.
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
        mKeyguard = context.getSystemService(KeyguardManager.class);
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM,
                TouchNative.TWO_TAP_DISTANCE_MM, context.getResources().getDisplayMetrics());
        float distSq = px > 0f ? px * px : TouchNative.DEFAULT_SAME_POINT_DISTANCE_SQ;
        mSynthesizer = new TouchNative.SingleTapSynthesizer(distSq);
        mDrawn = new DrawnGestures(context, mHandler, this::onSwitchChanged);
        sInstance = this;
    }

    static TapToWake get() {
        return sInstance;
    }

    DrawnGestures getDrawnGestures() {
        return mDrawn;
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

        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onSwitchChanged();
            }
        };
        ContentResolver cr = mContext.getContentResolver();
        // PowerManagerService reads the current user's setting; so do we.
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOUBLE_TAP_TO_WAKE),
                false, observer, UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOZE_ALWAYS_ON),
                false, observer, UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DOZE_TAP_SCREEN_GESTURE),
                false, observer, UserHandle.USER_ALL);
        cr.registerContentObserver(
                Settings.System.getUriFor(TouchKeys.SYSTEM_OEM_BLACKSCREEN_GESTURE),
                false, observer, UserHandle.USER_ALL);
        mDrawn.start();

        mHandler.post(() -> {
            // AOSP's default is on (def_double_tap_to_wake), applied by a settings upgrade
            // step; write it if the setting is missing, never over a value that is there.
            if (Settings.Secure.getStringForUser(mContext.getContentResolver(),
                    Settings.Secure.DOUBLE_TAP_TO_WAKE, UserHandle.USER_CURRENT) == null) {
                Settings.Secure.putIntForUser(mContext.getContentResolver(),
                        Settings.Secure.DOUBLE_TAP_TO_WAKE, 1, UserHandle.USER_CURRENT);
                Log.i(TAG, "tap to wake setting missing, set to on");
            }
            mDrawn.initDefaultsIfMissing();
            String cap = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_GESTURE_SUPPORT);
            mPanelSupportsSingleTap = TouchNative.supportsSingleTapNode39(cap);
            mProbed = true;
            Log.i(TAG, "start: tap to wake " + (enabled() ? "on" : "off")
                    + ", node 39=" + (cap == null ? null : cap.trim())
                    + ", aodSingleTap=" + isAodSingleTapActive()
                    + ", drawnMask=0x" + Integer.toHexString(mDrawn.getDrawnMask()));
            arm("start");
            AodTapSwitchProvider.notifyChanged(mContext);
            if (!mPower.isInteractive()) {
                onScreenOff();
            }
        });
    }

    boolean isProbed() {
        return mProbed;
    }

    boolean isAodSingleTapSupported() {
        return mPanelSupportsSingleTap;
    }

    boolean isAodSingleTapActive() {
        return TouchNative.isAodSingleTapActive(
                aodAlwaysOn(), oemGestureBitfield(), dozeTapGesture(), mPanelSupportsSingleTap);
    }

    void setAodSingleTapEnabled(boolean enabled) {
        ContentResolver cr = mContext.getContentResolver();
        Settings.Secure.putIntForUser(cr, Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
                enabled ? 1 : 0, UserHandle.USER_CURRENT);
        int updatedBitfield = TouchNative.withOemAodSingleTapBit(oemGestureBitfield(), enabled);
        Settings.System.putIntForUser(cr, TouchKeys.SYSTEM_OEM_BLACKSCREEN_GESTURE,
                updatedBitfield, UserHandle.USER_CURRENT);
        mHandler.post(this::onSwitchChanged);
    }

    private boolean enabled() {
        // PowerManagerService's default when the setting is missing (start() fills it in).
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOUBLE_TAP_TO_WAKE, 0, UserHandle.USER_CURRENT) != 0;
    }

    private boolean aodAlwaysOn() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON, 0, UserHandle.USER_CURRENT) != 0;
    }

    /**
     * Pixel's "Tap to check phone": AOSP {@code Settings.Secure.DOZE_TAP_SCREEN_GESTURE}, with
     * AOSP's default {@code config_dozeTapGestureEnabled} when unset, as
     * {@code AmbientDisplayConfiguration.tapGestureEnabled} reads it.
     */
    private boolean dozeTapGesture() {
        final int def = mContext.getResources().getBoolean(
                com.android.internal.R.bool.config_dozeTapGestureEnabled) ? 1 : 0;
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE, def, UserHandle.USER_CURRENT) != 0;
    }

    private int oemGestureBitfield() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_OEM_BLACKSCREEN_GESTURE,
                TouchNative.OEM_AOD_SINGLE_TAP_DEFAULT, UserHandle.USER_CURRENT);
    }

    private boolean anyGestureEnabled() {
        return TouchNative.shouldArmGestureEnable(
                enabled(), isAodSingleTapActive(), mDrawn.getDrawnMask());
    }

    /** Stock SystemUI + OplusGestureUI arming: combined mask, node 1, and state mirror. */
    private void arm(String why) {
        int drawnMask = mDrawn.getDrawnMask();
        boolean any = TouchNative.shouldArmGestureEnable(
                enabled(), isAodSingleTapActive(), drawnMask);
        armMask(why, drawnMask);
        writeIfDifferent(TouchHal.NODE_DOUBLE_TAP_ENABLE, any ? "1" : "0", why);
        syncGestureStateMirror(any);
        mDrawn.syncTorchCallback();
    }

    private void armMask(String why) {
        armMask(why, mDrawn.getDrawnMask());
    }

    private void armMask(String why, int drawnMask) {
        boolean dbl = enabled();
        boolean aod = isAodSingleTapActive();
        if (!TouchNative.shouldArmGestureEnable(dbl, aod, drawnMask)) {
            return;
        }
        int want = TouchNative.computeGestureMask(
                dbl, aod, mKeyguard.isDeviceSecure(), drawnMask);
        String raw = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_GESTURE_MASK);
        Integer mask = parseHex(raw);
        if (mask == null || mask != want) {
            write(TouchHal.NODE_GESTURE_MASK, Integer.toString(want),
                    why + ", mask was " + (raw == null ? null : raw.trim()));
        }
    }

    private void syncGestureStateMirror(boolean anyEnabled) {
        int want = anyEnabled ? 1 : 0;
        ContentResolver cr = mContext.getContentResolver();
        int cur = Settings.System.getIntForUser(cr,
                TouchKeys.SYSTEM_SCREEN_OFF_GESTURE_STATE, -1, UserHandle.USER_CURRENT);
        if (cur != want) {
            Settings.System.putIntForUser(cr,
                    TouchKeys.SYSTEM_SCREEN_OFF_GESTURE_STATE, want, UserHandle.USER_CURRENT);
        }
    }

    private void onScreenOff() {
        mDrawn.onScreenOff();
        if (anyGestureEnabled()) {
            // Stock writes only the mask at screen-off; node 1 stays as armed.
            armMask("screen off");
            if (mProx != null && !mProxRegistered) {
                // Fresh registration: the sensor reports its current state first.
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
        boolean dbl = enabled();
        boolean aod = isAodSingleTapActive();
        int drawnMask = mDrawn.getDrawnMask();
        Log.i(TAG, "gestures switched: doubleTap=" + (dbl ? "on" : "off")
                + " aodSingleTap=" + (aod ? "on" : "off")
                + " drawnMask=0x" + Integer.toHexString(drawnMask));
        arm("switch");
        if (!TouchNative.shouldArmGestureEnable(dbl, aod, drawnMask)) {
            onScreenOn();   // drops the sensor; arm() above wrote node 1 = 0
        } else if (!mPower.isInteractive()) {
            onScreenOff();
        }
        AodTapSwitchProvider.notifyChanged(mContext);
    }

    private void onGesture() {
        boolean dbl = enabled();
        boolean aod = isAodSingleTapActive();
        int drawnMask = mDrawn.getDrawnMask();
        if (!TouchNative.shouldArmGestureEnable(dbl, aod, drawnMask) || mPower.isInteractive()) {
            return;
        }
        if (mNear) {
            // Stock drops the gesture and turns gesture mode off at once.
            Log.i(TAG, "gesture while near: dropped");
            cancelNearDisable();
            runNearDisable();
            return;
        }
        String coord = mHal.read(TouchHal.DEVICE_MAIN, TouchHal.NODE_COORDINATE);
        TouchNative.GestureEvent ev = TouchNative.parseGestureEvent(coord);
        Log.i(TAG, "gesture type " + ev.type
                + (ev.hasPoint ? " (" + ev.x + "," + ev.y + ")" : "")
                + (ev.pointCount > 1 ? " pts=" + ev.pointCount : "")
                + (ev.clockwise >= 0 ? " cw=" + ev.clockwise : ""));
        if (ev.type == TouchNative.GESTURE_DOUBLE_TAP) {
            if (dbl) {
                wakeDevice(WAKE_TAG_DOUBLE_TAP);
            }
        } else if (ev.type == TouchNative.GESTURE_SINGLE_TAP) {
            if (dozeTapGesture()) {
                // Tap to check phone: AOSP DozeTriggers wakes on REASON_SENSOR_TAP
                // (gentleWakeUp, PowerManager.WAKE_REASON_TAP) after its proximity check,
                // which mNear above stands in for.
                wakeDevice(WAKE_TAG_TAP, PowerManager.WAKE_REASON_TAP);
            } else if (aod) {
                handleSingleTap(ev, dbl);
            }
        } else if (ev.type == TouchNative.GESTURE_SWIPE_UP) {
            if (aod) {
                handleSwipeUp();
            }
        } else if (TouchNative.isDrawnGestureType(ev.type)) {
            mDrawn.handleGesture(ev);
        }
    }

    private void handleSingleTap(TouchNative.GestureEvent ev, boolean dbl) {
        final long now = SystemClock.elapsedRealtime();
        TouchNative.TapOutcome outcome =
                mSynthesizer.onSingleTap(ev.x, ev.y, ev.hasPoint, now, dbl);
        if (outcome == TouchNative.TapOutcome.DOUBLE_TAP) {
            clearTapExpiry();
            Log.i(TAG, "synthesized double tap from single-tap mode");
            wakeDevice(WAKE_TAG_DOUBLE_TAP);
            return;
        }
        if (dbl) {
            clearTapExpiry();
            mTapExpiry = () -> {
                mSynthesizer.expire(now);
                mTapExpiry = null;
            };
            mHandler.postDelayed(mTapExpiry, TouchNative.DOUBLE_TAP_WINDOW_MS);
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

    private void handleSwipeUp() {
        // Stock SystemUI PanoramicAodGestureController$PanoramicAodGestureCallback.onSwipeUp.
        wakeDevice(WAKE_TAG_SWIPE_UP);
        try {
            IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
            if (wm != null) {
                wm.dismissKeyguard(null, null);
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "swipe up dismissKeyguard failed: " + e);
        }
    }

    private void wakeDevice(String tag) {
        wakeDevice(tag, PowerManager.WAKE_REASON_GESTURE);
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

    /** The first field of node 2 ("type,x:y,..."), or -1. */
    static int gestureType(String coord) {
        return TouchNative.parseGestureEvent(coord).type;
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
