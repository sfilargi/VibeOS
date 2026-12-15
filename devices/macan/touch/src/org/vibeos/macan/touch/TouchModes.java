// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TaskStackListener;
import android.app.WindowConfiguration;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.util.Xml;
import android.view.Display;

import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.util.List;

/**
 * Drives stock OnePlus touch modes and auxiliary touch HAL nodes on macan through
 * {@link TouchHal} (IOplusTouch). See review/touchmodes-spec-2026-12-14.md.
 *
 * <p>Tap to wake ({@link TapToWake}) and panel seed ({@link PanelSeed}) remain untouched.
 */
final class TouchModes {
    private static final String TAG = TouchHal.TAG;

    /** Stock lay_detect sensor type (OplusGestureEngineService.RECLINING_MODE_SENSOR_TYPE). */
    private static final int SENSOR_LAY_DETECT = 33171082;
    /** Stock EdgeTouchService / EffectTouchService foreground debounce (ms). */
    private static final long FOREGROUND_DEBOUNCE_MS = 100L;

    /**
     * Broadcast from InputMethodManagerService (frameworks/base patch,
     * config_imeVisibilityHandlerPackage) whenever the soft keyboard becomes visible or hidden
     * on the default display. Sent with signature-level INTERNAL_SYSTEM_WINDOW to our package
     * and received via RECEIVER_NOT_EXPORTED (system UID only).
     */
    private static final String ACTION_IME_VISIBILITY_CHANGED =
            "org.vibeos.intent.action.IME_VISIBILITY_CHANGED";
    private static final String EXTRA_IME_VISIBLE = "visible";

    /**
     * Stock OnePlus macan hides Smart touch (node 179), Rain touch (node 247), and Underwater
     * shutter master (node 195) via static brand/feature checks that are always false on macan:
     * <ul>
     * <li>Smart touch (179): stock {@code SmartTouchUtils.isSupportTouchMode()} /
     *     {@code SmartTouchUtils.isSupportSmartTouch()} require {@code !isFirstApi37()},
     *     {@code CustomizeFeatureUtils.isRLMDevice()} (hardcoded {@code return false;} on
     *     OnePlus), and {@code smart_touch_support}/{@code smart_touch_v2_support} (absent).
     * <li>Rain touch (247): stock {@code SmartTouchRainstormUtils.isSupportRainstorm()}
     *     requires {@code !isFirstApi37()} and {@code CustomizeFeatureUtils.isRLMDevice()}
     *     ({@code false} on OnePlus).
     * <li>Underwater shutter master (195): stock {@code UnderwaterCameraUtils.isSupportUnderwaterCamera()}
     *     is hardcoded {@code return false;} (and {@code ScreenOffGestureService} requires
     *     {@code oplus.software.fingerprint.ultrasonic_underwater_shutter}, absent on macan's
     *     optical UDFPS).
     * </ul>
     * The implementation is kept in place behind these constants, unreachable on macan so no
     * UI, Quick Settings tile, ContentObserver, or 12 h timer is active for these three.
     */
    static final boolean ENABLE_SMART_TOUCH = false;
    static final boolean ENABLE_RAINSTORM = false;
    static final boolean ENABLE_UNDERWATER_MASTER = false;

    /** Stock notification channels and IDs (SmartTouchUtils / SmartTouchRainstormUtils). */
    private static final String CHANNEL_SMART_TOUCH = "SMART_TOUCH";
    private static final String CHANNEL_RAINSTORM = "SMART_TOUCH_RAINSTORM";
    private static final int NOTIFY_ID_BAG = 1111;
    private static final int NOTIFY_ID_RAINSTORM = 1112;

    private static volatile TouchModes sInstance;

    private final Context mContext;
    private final TouchHal mHal = new TouchHal();
    private final Handler mHandler;
    private final PowerManager mPower;
    private final SensorManager mSensors;
    private final DisplayManager mDisplayManager;
    private final AudioManager mAudio;
    private final AlarmManager mAlarms;
    private final NotificationManager mNotifications;

    // Probed HAL node support flags (set once on mHandler at startup).
    private volatile boolean mProbed;
    private volatile boolean mSupportGlove;
    private volatile boolean mSupportSmartTouch;
    private volatile boolean mSupportRainstorm;
    private volatile boolean mSupportUnderwaterMaster;
    private volatile boolean mSupportDisableTouch;
    private volatile boolean mSupportDirection;
    private volatile boolean mSupportEdgeTouch;
    private volatile boolean mSupportEffectTouch;
    private volatile boolean mSupportChargeDetect;
    private volatile boolean mSupportWirelessChargeDetect;
    private volatile boolean mSupportReclining;
    private volatile boolean mSupportPointerLocation;

    // Runtime state (accessed on mHandler).
    private String mLastDirection;
    private int mLastWiredCharge = -1;
    private int mLastWirelessCharge = -1;
    private String mLastReclining;
    private Sensor mLaySensor;
    private boolean mLayRegistered;

    private TouchParamConfig mEdgeConfig;
    private TouchParamConfig mEffectConfig;
    private volatile boolean mEdgeHasMultiGear;
    private String mLastTopPkg = "";
    private String mLastTopAct = "";
    private boolean mLastTopFullscreen = true;
    private boolean mImeShowing = false;

    private final Runnable mApplyForeground = this::applyForegroundTouchParams;

    private final SensorEventListener mLayListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.values == null || event.values.length == 0) {
                return;
            }
            String val = TouchNodeLogic.recliningNodeValue(event.values[0]);
            if (val.equals(mLastReclining)) {
                return;
            }
            mLastReclining = val;
            writeNode(TouchHal.NODE_RECLINING_MODE, val, "lay_detect");
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final DisplayManager.DisplayListener mDisplayListener =
            new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int displayId) {}

                @Override
                public void onDisplayRemoved(int displayId) {}

                @Override
                public void onDisplayChanged(int displayId) {
                    if (displayId == Display.DEFAULT_DISPLAY) {
                        mHandler.post(() -> syncPanelDirection("display changed"));
                    }
                }
            };

    private TouchModes(Context context) {
        mContext = context.getApplicationContext();
        HandlerThread t = new HandlerThread("touchmodes");
        t.start();
        mHandler = new Handler(t.getLooper());
        mPower = mContext.getSystemService(PowerManager.class);
        mSensors = mContext.getSystemService(SensorManager.class);
        mDisplayManager = mContext.getSystemService(DisplayManager.class);
        mAudio = mContext.getSystemService(AudioManager.class);
        mAlarms = mContext.getSystemService(AlarmManager.class);
        mNotifications = mContext.getSystemService(NotificationManager.class);
    }

    static void init(Context context) {
        if (sInstance == null) {
            TouchModes tm = new TouchModes(context);
            sInstance = tm;
            tm.start();
        }
    }

    static TouchModes get() {
        return sInstance;
    }

    void post(Runnable r) {
        mHandler.post(r);
    }

    boolean isGloveSupported() {
        return mSupportGlove;
    }

    boolean isSmartTouchSupported() {
        return mSupportSmartTouch;
    }

    boolean isRainstormSupported() {
        return mSupportRainstorm;
    }

    boolean isUnderwaterMasterSupported() {
        return mSupportUnderwaterMaster;
    }

    boolean isEdgeMultiGearSupported() {
        return mSupportEdgeTouch && mEdgeHasMultiGear;
    }

    boolean isProbed() {
        return mProbed;
    }

    private void start() {
        registerObservers();
        registerReceivers();
        mHandler.post(this::initOnWorker);
    }

    private void initOnWorker() {
        probeSupport();
        initGloveMode();
        initSmartTouch();
        initRainstorm();
        initUnderwater();
        initPanelDirection();
        initEdgeAndEffectTouch();
        initChargerNodes();
        initRecliningSensor();
        initPointerLocation();
        updateComponentAvailability();
        GloveSwitchProvider.notifyChanged(mContext);
    }

    private void probeSupport() {
        mSupportGlove = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_GLOVE_MODE);
        // Hard-coded off on macan, matching stock's isRLMDevice() / feature checks (see
        // ENABLE_* constants above); do not probe or activate nodes 179, 247, 195 on macan.
        mSupportSmartTouch = ENABLE_SMART_TOUCH;
        mSupportRainstorm = ENABLE_RAINSTORM;
        mSupportUnderwaterMaster = ENABLE_UNDERWATER_MASTER;
        mSupportDisableTouch = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_DISABLE_TOUCH_EVENT);
        mSupportDirection = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_TP_DIRECTION);
        mSupportEdgeTouch = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_KERNEL_GRIP_HANDLE);
        mSupportEffectTouch = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_TOUCH_SCENE_PARA);
        mSupportChargeDetect = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_CHARGE_DETECT);
        mSupportWirelessChargeDetect =
                mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_WIRELESS_CHARGE_DETECT);
        mSupportReclining = mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_RECLINING_MODE);
        mSupportPointerLocation =
                mHal.isSupported(TouchHal.DEVICE_MAIN, TouchHal.NODE_POINTER_LOCATION);
        mProbed = true;
        Log.i(TAG, "touchmodes support:"
                + " glove(192)=" + mSupportGlove
                + " smart(179)=" + mSupportSmartTouch
                + " rain(247)=" + mSupportRainstorm
                + " underwater(195)=" + mSupportUnderwaterMaster
                + " disableTouch(193)=" + mSupportDisableTouch
                + " dir(5)=" + mSupportDirection
                + " edge(8)=" + mSupportEdgeTouch
                + " effect(188)=" + mSupportEffectTouch
                + " chg(10/11)=" + mSupportChargeDetect + "/" + mSupportWirelessChargeDetect
                + " recline(171)=" + mSupportReclining
                + " ptr(249)=" + mSupportPointerLocation);
    }

    private void updateComponentAvailability() {
        boolean showTouchAssist = mSupportSmartTouch || mSupportRainstorm
                || mSupportUnderwaterMaster || isEdgeMultiGearSupported();
        setComponentEnabled(TouchModesActivity.class, showTouchAssist);
        setComponentEnabled(RainstormTileService.class, mSupportRainstorm);
    }

    private void setComponentEnabled(Class<?> cls, boolean enabled) {
        try {
            PackageManager pm = mContext.getPackageManager();
            ComponentName cn = new ComponentName(mContext, cls);
            int want = enabled
                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (pm.getComponentEnabledSetting(cn) != want) {
                pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "setComponentEnabled(" + cls.getSimpleName() + "): " + e);
        }
    }

    private void registerObservers() {
        ContentResolver cr = mContext.getContentResolver();
        ContentObserver obs = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (uri == null) {
                    return;
                }
                String key = uri.getLastPathSegment();
                if (TouchKeys.SECURE_GLOVE_MODE.equals(key)) {
                    syncGloveMode("setting");
                } else if (TouchKeys.GLOBAL_SMART_TOUCH_VALUE.equals(key)) {
                    syncSmartTouch("setting");
                } else if (TouchKeys.GLOBAL_RAINSTORM_SWITCH.equals(key)) {
                    syncRainstorm("setting");
                } else if (TouchKeys.SYSTEM_UNDERWATER_MASTER.equals(key)) {
                    syncUnderwaterMaster("setting");
                } else if (TouchKeys.SYSTEM_UNDERWATER_STATUS.equals(key)) {
                    syncUnderwaterStatus("setting");
                } else if (TouchKeys.SYSTEM_EDGE_MISTOUCH.equals(key)) {
                    onEdgeMistouchGearChanged();
                } else if (TouchKeys.SYSTEM_POINTER_LOCATION.equals(key)) {
                    syncPointerLocation("setting");
                }
            }
        };
        cr.registerContentObserver(Settings.Secure.getUriFor(TouchKeys.SECURE_GLOVE_MODE),
                false, obs, UserHandle.USER_ALL);
        if (ENABLE_SMART_TOUCH) {
            cr.registerContentObserver(Settings.Global.getUriFor(TouchKeys.GLOBAL_SMART_TOUCH_VALUE),
                    false, obs, UserHandle.USER_ALL);
        }
        if (ENABLE_RAINSTORM) {
            cr.registerContentObserver(Settings.Global.getUriFor(TouchKeys.GLOBAL_RAINSTORM_SWITCH),
                    false, obs, UserHandle.USER_ALL);
        }
        if (ENABLE_UNDERWATER_MASTER) {
            cr.registerContentObserver(Settings.System.getUriFor(TouchKeys.SYSTEM_UNDERWATER_MASTER),
                    false, obs, UserHandle.USER_ALL);
        }
        cr.registerContentObserver(Settings.System.getUriFor(TouchKeys.SYSTEM_UNDERWATER_STATUS),
                false, obs, UserHandle.USER_ALL);
        cr.registerContentObserver(Settings.System.getUriFor(TouchKeys.SYSTEM_EDGE_MISTOUCH),
                false, obs, UserHandle.USER_ALL);
        cr.registerContentObserver(Settings.System.getUriFor(TouchKeys.SYSTEM_POINTER_LOCATION),
                false, obs, UserHandle.USER_ALL);
    }

    private void registerReceivers() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_USER_SWITCHED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) {
                    return;
                }
                final String action = intent.getAction();
                final int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                mHandler.post(() -> {
                    if (Intent.ACTION_USER_SWITCHED.equals(action)) {
                        syncGloveMode("user switched");
                        if (ENABLE_UNDERWATER_MASTER) {
                            syncUnderwaterMaster("user switched");
                        }
                        syncUnderwaterStatus("user switched");
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        registerRecliningSensor();
                    } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        unregisterRecliningSensor();
                    } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                        updateChargerNodes(plugged);
                    }
                });
            }
        }, f, Context.RECEIVER_NOT_EXPORTED);

        // From InputMethodManagerService (system_server, our uid). Hand off to mHandler at once
        // with no debounce, matching stock WindowStateExtImpl and EffectTouchService.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !ACTION_IME_VISIBILITY_CHANGED.equals(intent.getAction())) {
                    return;
                }
                final boolean visible = intent.getBooleanExtra(EXTRA_IME_VISIBLE, false);
                mHandler.post(() -> onImeVisibilityChanged(visible));
            }
        }, new IntentFilter(ACTION_IME_VISIBILITY_CHANGED), Context.RECEIVER_NOT_EXPORTED);
    }

    // ---- W4.10: Glove mode (node 192, Settings.Secure.oplus_glove_mode) ----

    boolean isGloveModeOn() {
        return Settings.Secure.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_GLOVE_MODE, 0, ActivityManager.getCurrentUser()) == 1;
    }

    void setGloveMode(boolean on) {
        Settings.Secure.putIntForUser(mContext.getContentResolver(),
                TouchKeys.SECURE_GLOVE_MODE, on ? 1 : 0, ActivityManager.getCurrentUser());
        mHandler.post(() -> syncGloveMode("switch"));
    }

    private void initGloveMode() {
        syncGloveMode("start");
    }

    private void syncGloveMode(String why) {
        if (!mSupportGlove) {
            return;
        }
        boolean on = isGloveModeOn();
        writeNode(TouchHal.NODE_GLOVE_MODE, on ? "1" : "0", "glove " + why);
        GloveSwitchProvider.notifyChanged(mContext);
    }

    // ---- W4.11: Smart touch (node 179, Settings.Global.smart_touch_value, 12 h bag timer) ----

    String getSmartTouchBits() {
        String s = Settings.Global.getString(mContext.getContentResolver(),
                TouchKeys.GLOBAL_SMART_TOUCH_VALUE);
        return TouchNodeLogic.isValidSmartTouchBits(s) ? s : "00";
    }

    void setSmartTouch(boolean bag, boolean membrane) {
        String bits = TouchNodeLogic.smartTouchEncode(bag, membrane);
        ContentResolver cr = mContext.getContentResolver();
        Settings.Global.putString(cr, TouchKeys.GLOBAL_SMART_TOUCH_VALUE, bits);
        if (bag) {
            long deadline = System.currentTimeMillis() + TouchNodeLogic.AUTO_OFF_DURATION_MS;
            Settings.Global.putLong(cr, TouchKeys.GLOBAL_SMART_TOUCH_BAG_ON_TIME, deadline);
        } else {
            Settings.Global.putLong(cr, TouchKeys.GLOBAL_SMART_TOUCH_BAG_ON_TIME,
                    TouchNodeLogic.NO_DEADLINE);
        }
        mHandler.post(() -> syncSmartTouch("switch"));
    }

    private void initSmartTouch() {
        if (!mSupportSmartTouch) {
            return;
        }
        syncSmartTouch("start");
    }

    private void syncSmartTouch(String why) {
        if (!mSupportSmartTouch) {
            return;
        }
        ContentResolver cr = mContext.getContentResolver();
        String bits = getSmartTouchBits();
        if (TouchNodeLogic.smartTouchBagEnabled(bits)) {
            long now = System.currentTimeMillis();
            long stored = Settings.Global.getLong(cr, TouchKeys.GLOBAL_SMART_TOUCH_BAG_ON_TIME,
                    TouchNodeLogic.NO_DEADLINE);
            if (TouchNodeLogic.isDeadlineExpired(now, stored)) {
                closeSmartTouchBag();
                return;
            }
            long deadline = TouchNodeLogic.effectiveDeadline(now, stored);
            if (stored == TouchNodeLogic.NO_DEADLINE) {
                Settings.Global.putLong(cr, TouchKeys.GLOBAL_SMART_TOUCH_BAG_ON_TIME, deadline);
            }
            writeNode(TouchHal.NODE_DIAPHRAGM_TOUCH, TouchNodeLogic.smartTouchNodeValue(bits),
                    "smart_touch " + why);
            scheduleExactAlarm(TouchActionReceiver.ACTION_BAG_OFF, deadline);
            showOngoingNotification(CHANNEL_SMART_TOUCH, NOTIFY_ID_BAG,
                    R.string.oplus_smart_touch_bag, R.string.oplus_smart_touch_notification,
                    R.drawable.ic_touch_mode, TouchActionReceiver.ACTION_BAG_OFF);
        } else {
            writeNode(TouchHal.NODE_DIAPHRAGM_TOUCH, TouchNodeLogic.smartTouchNodeValue(bits),
                    "smart_touch " + why);
            cancelExactAlarm(TouchActionReceiver.ACTION_BAG_OFF);
            cancelNotification(NOTIFY_ID_BAG);
        }
    }

    void closeSmartTouchBag() {
        ContentResolver cr = mContext.getContentResolver();
        String next = TouchNodeLogic.smartTouchClearBag(getSmartTouchBits());
        cancelExactAlarm(TouchActionReceiver.ACTION_BAG_OFF);
        cancelNotification(NOTIFY_ID_BAG);
        Settings.Global.putLong(cr, TouchKeys.GLOBAL_SMART_TOUCH_BAG_ON_TIME,
                TouchNodeLogic.NO_DEADLINE);
        Settings.Global.putString(cr, TouchKeys.GLOBAL_SMART_TOUCH_VALUE, next);
        if (mSupportSmartTouch) {
            writeNode(TouchHal.NODE_DIAPHRAGM_TOUCH, TouchNodeLogic.smartTouchNodeValue(next),
                    "smart_touch bag off");
        }
    }

    // ---- W4.12: Rain touch mode (node 247, Settings.Global.smart_touch_rainstorm_switch, 12 h) ----

    boolean isRainstormOn() {
        return Settings.Global.getInt(mContext.getContentResolver(),
                TouchKeys.GLOBAL_RAINSTORM_SWITCH, 0) == 1;
    }

    void setRainstorm(boolean on) {
        ContentResolver cr = mContext.getContentResolver();
        if (on) {
            long deadline = System.currentTimeMillis() + TouchNodeLogic.AUTO_OFF_DURATION_MS;
            Settings.Global.putLong(cr, TouchKeys.GLOBAL_RAINSTORM_ON_TIME, deadline);
            Settings.Global.putInt(cr, TouchKeys.GLOBAL_RAINSTORM_SWITCH, 1);
        } else {
            Settings.Global.putLong(cr, TouchKeys.GLOBAL_RAINSTORM_ON_TIME,
                    TouchNodeLogic.NO_DEADLINE);
            Settings.Global.putInt(cr, TouchKeys.GLOBAL_RAINSTORM_SWITCH, 0);
        }
        mHandler.post(() -> syncRainstorm("switch"));
    }

    private void initRainstorm() {
        if (!mSupportRainstorm) {
            return;
        }
        syncRainstorm("start");
    }

    private void syncRainstorm(String why) {
        if (!mSupportRainstorm) {
            return;
        }
        ContentResolver cr = mContext.getContentResolver();
        if (isRainstormOn()) {
            long now = System.currentTimeMillis();
            long stored = Settings.Global.getLong(cr, TouchKeys.GLOBAL_RAINSTORM_ON_TIME,
                    TouchNodeLogic.NO_DEADLINE);
            if (TouchNodeLogic.isDeadlineExpired(now, stored)) {
                closeRainstorm();
                return;
            }
            long deadline = TouchNodeLogic.effectiveDeadline(now, stored);
            if (stored == TouchNodeLogic.NO_DEADLINE) {
                Settings.Global.putLong(cr, TouchKeys.GLOBAL_RAINSTORM_ON_TIME, deadline);
            }
            writeNode(TouchHal.NODE_RAINSTORM_MODE, "1", "rainstorm " + why);
            scheduleExactAlarm(TouchActionReceiver.ACTION_RAINSTORM_OFF, deadline);
            showOngoingNotification(CHANNEL_RAINSTORM, NOTIFY_ID_RAINSTORM,
                    R.string.oplus_smart_touch_rainstorm_new,
                    R.string.oplus_smart_touch_rainstorm_notification_new,
                    R.drawable.ic_rainstorm, TouchActionReceiver.ACTION_RAINSTORM_OFF);
        } else {
            writeNode(TouchHal.NODE_RAINSTORM_MODE, "0", "rainstorm " + why);
            cancelExactAlarm(TouchActionReceiver.ACTION_RAINSTORM_OFF);
            cancelNotification(NOTIFY_ID_RAINSTORM);
        }
    }

    void closeRainstorm() {
        ContentResolver cr = mContext.getContentResolver();
        cancelExactAlarm(TouchActionReceiver.ACTION_RAINSTORM_OFF);
        cancelNotification(NOTIFY_ID_RAINSTORM);
        Settings.Global.putLong(cr, TouchKeys.GLOBAL_RAINSTORM_ON_TIME,
                TouchNodeLogic.NO_DEADLINE);
        Settings.Global.putInt(cr, TouchKeys.GLOBAL_RAINSTORM_SWITCH, 0);
        if (mSupportRainstorm) {
            writeNode(TouchHal.NODE_RAINSTORM_MODE, "0", "rainstorm off");
        }
    }

    // ---- W4.13: Underwater mode (node 195 master + 12 h timer; node 193 + speaker_mute) ----

    boolean isUnderwaterMasterOn() {
        String s = Settings.System.getStringForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_UNDERWATER_MASTER, ActivityManager.getCurrentUser());
        return "1".equals(s);
    }

    void setUnderwaterMaster(boolean on) {
        ContentResolver cr = mContext.getContentResolver();
        int user = ActivityManager.getCurrentUser();
        if (on) {
            long deadline = System.currentTimeMillis() + TouchNodeLogic.AUTO_OFF_DURATION_MS;
            Settings.System.putLongForUser(cr, TouchKeys.SYSTEM_UNDERWATER_ALARM_TIME,
                    deadline, user);
            Settings.System.putStringForUser(cr, TouchKeys.SYSTEM_UNDERWATER_MASTER, "1", user);
        } else {
            Settings.System.putLongForUser(cr, TouchKeys.SYSTEM_UNDERWATER_ALARM_TIME,
                    TouchNodeLogic.NO_DEADLINE, user);
            Settings.System.putStringForUser(cr, TouchKeys.SYSTEM_UNDERWATER_MASTER, "0", user);
        }
        mHandler.post(() -> syncUnderwaterMaster("switch"));
    }

    private void initUnderwater() {
        // Stock OplusUnderWaterMuteHandler constructor unmutes speaker on start, and
        // OplusAppDeathHandle ensures node 193 is cleared so touch is never left disabled.
        if (mAudio != null) {
            mAudio.setParameters("speaker_mute=Off");
        }
        int user = ActivityManager.getCurrentUser();
        ContentResolver cr = mContext.getContentResolver();
        if (Settings.System.getIntForUser(cr, TouchKeys.SYSTEM_UNDERWATER_STATUS, 0, user) != 0) {
            Log.w(TAG, "stale under_water_camera_status at start; resetting to 0");
            Settings.System.putIntForUser(cr, TouchKeys.SYSTEM_UNDERWATER_STATUS, 0, user);
        }
        if (mSupportDisableTouch) {
            writeNode(TouchHal.NODE_DISABLE_TOUCH_EVENT, "0", "underwater start reset");
        }
        syncUnderwaterMaster("start");
    }

    private void syncUnderwaterMaster(String why) {
        if (!mSupportUnderwaterMaster) {
            return;
        }
        ContentResolver cr = mContext.getContentResolver();
        int user = ActivityManager.getCurrentUser();
        if (isUnderwaterMasterOn()) {
            long now = System.currentTimeMillis();
            long stored = Settings.System.getLongForUser(cr, TouchKeys.SYSTEM_UNDERWATER_ALARM_TIME,
                    TouchNodeLogic.NO_DEADLINE, user);
            if (TouchNodeLogic.isDeadlineExpired(now, stored)) {
                closeUnderwaterMaster();
                return;
            }
            long deadline = TouchNodeLogic.effectiveDeadline(now, stored);
            if (stored == TouchNodeLogic.NO_DEADLINE) {
                Settings.System.putLongForUser(cr, TouchKeys.SYSTEM_UNDERWATER_ALARM_TIME,
                        deadline, user);
            }
            writeNode(TouchHal.NODE_UNDER_WATER, "1", "underwater master " + why);
            scheduleExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_MASTER_OFF, deadline);
        } else {
            writeNode(TouchHal.NODE_UNDER_WATER, "0", "underwater master " + why);
            cancelExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_MASTER_OFF);
        }
    }

    void closeUnderwaterMaster() {
        ContentResolver cr = mContext.getContentResolver();
        int user = ActivityManager.getCurrentUser();
        cancelExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_MASTER_OFF);
        Settings.System.putLongForUser(cr, TouchKeys.SYSTEM_UNDERWATER_ALARM_TIME,
                TouchNodeLogic.NO_DEADLINE, user);
        Settings.System.putStringForUser(cr, TouchKeys.SYSTEM_UNDERWATER_MASTER, "0", user);
        if (mSupportUnderwaterMaster) {
            writeNode(TouchHal.NODE_UNDER_WATER, "0", "underwater master off");
        }
    }

    private void syncUnderwaterStatus(String why) {
        int user = ActivityManager.getCurrentUser();
        boolean active = Settings.System.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_UNDERWATER_STATUS, 0, user) == 1;
        Log.i(TAG, "under_water_camera_status=" + (active ? 1 : 0) + " (" + why + ")");
        if (mAudio != null) {
            mAudio.setParameters(active ? "speaker_mute=On" : "speaker_mute=Off");
        }
        if (mSupportDisableTouch) {
            writeNode(TouchHal.NODE_DISABLE_TOUCH_EVENT, active ? "1" : "0",
                    "underwater status " + why);
        }
        if (active) {
            scheduleExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_STATUS_OFF,
                    System.currentTimeMillis() + TouchNodeLogic.AUTO_OFF_DURATION_MS);
        } else {
            cancelExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_STATUS_OFF);
        }
    }

    void closeUnderwaterStatus() {
        int user = ActivityManager.getCurrentUser();
        cancelExactAlarm(TouchActionReceiver.ACTION_UNDERWATER_STATUS_OFF);
        Settings.System.putIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_UNDERWATER_STATUS, 0, user);
        if (mAudio != null) {
            mAudio.setParameters("speaker_mute=Off");
        }
        if (mSupportDisableTouch) {
            writeNode(TouchHal.NODE_DISABLE_TOUCH_EVENT, "0", "underwater status timeout");
        }
    }

    // ---- W4.14: Panel direction on rotation (node 5) ----

    private void initPanelDirection() {
        if (!mSupportDirection || mDisplayManager == null) {
            return;
        }
        mDisplayManager.registerDisplayListener(mDisplayListener, mHandler);
        syncPanelDirection("start");
    }

    private void syncPanelDirection(String why) {
        if (!mSupportDirection || mDisplayManager == null) {
            return;
        }
        Display display = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) {
            return;
        }
        int rotation = display.getRotation();
        String dir = TouchNodeLogic.panelDirectionForRotation(rotation);
        if (dir == null || dir.equals(mLastDirection)) {
            return;
        }
        mLastDirection = dir;
        writeNode(TouchHal.NODE_TP_DIRECTION, dir, "rotation=" + rotation + " " + why);
    }

    // ---- W4.14 & W4.15: Edge-touch (23 -> 8) & Effect-touch (187 -> 188) ----

    private void initEdgeAndEffectTouch() {
        if (mSupportEdgeTouch) {
            mEdgeConfig = loadParamConfig(TouchHal.NODE_KERNEL_GRIP_DEFAULT_PARA, "edge");
            if (mEdgeConfig != null) {
                mEdgeHasMultiGear = mEdgeConfig.hasMultipleGears();
                applyGearAndDefaults(mEdgeConfig, TouchHal.NODE_KERNEL_GRIP_HANDLE, "edge start");
            }
        }
        if (mSupportEffectTouch) {
            mEffectConfig = loadParamConfig(TouchHal.NODE_TOUCH_SCENE_DEFAULT_PARA, "effect");
            if (mEffectConfig != null) {
                applyGearAndDefaults(mEffectConfig, TouchHal.NODE_TOUCH_SCENE_PARA, "effect start");
            }
        }
        if (mEdgeConfig != null || mEffectConfig != null) {
            registerTaskListener();
            mHandler.postDelayed(mApplyForeground, FOREGROUND_DEBOUNCE_MS);
        }
    }

    private TouchParamConfig loadParamConfig(int defaultParaNode, String label) {
        String xml = mHal.read(TouchHal.DEVICE_MAIN, defaultParaNode);
        if (xml == null || xml.trim().isEmpty() || "-1".equals(xml.trim())) {
            Log.w(TAG, label + ": node " + defaultParaNode + " returned no XML");
            return null;
        }
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new StringReader(xml));
            TouchParamConfig cfg = TouchParamConfig.parse(parser);
            Log.i(TAG, label + ": parsed node " + defaultParaNode + " version=" + cfg.version()
                    + " gears=[" + cfg.minGear() + ".." + cfg.maxGear() + "] defaults="
                    + cfg.defaultCommands().size());
            return cfg.hasConfig() ? cfg : null;
        } catch (Exception e) {
            Log.w(TAG, label + ": failed to parse XML from node " + defaultParaNode + ": " + e);
            return null;
        }
    }

    private void onEdgeMistouchGearChanged() {
        mLastTopPkg = "";
        mLastTopAct = "";
        if (mEdgeConfig != null) {
            applyGearAndDefaults(mEdgeConfig, TouchHal.NODE_KERNEL_GRIP_HANDLE, "edge gear");
            if (mImeShowing) {
                writeNode(TouchHal.NODE_KERNEL_GRIP_HANDLE,
                        TouchNodeLogic.edgeImeShowingCommand(true),
                        "edge ime gear");
            }
        }
        if (mEffectConfig != null) {
            applyGearAndDefaults(mEffectConfig, TouchHal.NODE_TOUCH_SCENE_PARA, "effect gear");
            if (mImeShowing) {
                String cmds = mEffectConfig.applyScene(TouchNodeLogic.IME_EFFECT_SCENE_PKG);
                if (cmds != null) {
                    writeNode(TouchHal.NODE_TOUCH_SCENE_PARA, cmds, "effect ime gear");
                }
            }
        }
        mHandler.removeCallbacks(mApplyForeground);
        mHandler.postDelayed(mApplyForeground, FOREGROUND_DEBOUNCE_MS);
    }

    private void applyGearAndDefaults(TouchParamConfig cfg, int targetNode, String why) {
        int gear = Settings.System.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_EDGE_MISTOUCH, 0, UserHandle.USER_SYSTEM);
        cfg.selectGear(gear, TouchHal.DEVICE_MAIN);
        String cmds = cfg.resetToDefaults();
        if (cmds != null) {
            writeNode(targetNode, cmds, why);
        }
    }

    private void registerTaskListener() {
        try {
            ActivityTaskManager.getService().registerTaskStackListener(new TaskStackListener() {
                @Override
                public void onTaskStackChanged() {
                    mHandler.removeCallbacks(mApplyForeground);
                    mHandler.postDelayed(mApplyForeground, FOREGROUND_DEBOUNCE_MS);
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "registerTaskStackListener: " + e);
        }
    }

    private static final class TopTask {
        final String pkg;
        final String act;
        final boolean fullscreen;

        TopTask(String pkg, String act, boolean fullscreen) {
            this.pkg = pkg;
            this.act = act;
            this.fullscreen = fullscreen;
        }
    }

    private TopTask queryTopTask() {
        String pkg = "";
        String act = "";
        boolean fullscreen = true;
        try {
            ActivityManager am = mContext.getSystemService(ActivityManager.class);
            List<ActivityManager.RunningTaskInfo> tasks = am != null ? am.getRunningTasks(1) : null;
            if (tasks != null && !tasks.isEmpty()) {
                ActivityManager.RunningTaskInfo top = tasks.get(0);
                if (top.topActivity != null) {
                    pkg = top.topActivity.getPackageName();
                    act = top.topActivity.getClassName();
                }
                fullscreen = top.getWindowingMode() == WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
            }
            return new TopTask(pkg, act, fullscreen);
        } catch (RuntimeException e) {
            Log.w(TAG, "getRunningTasks: " + e);
            return null;
        }
    }

    private void applyForegroundTouchParams() {
        TopTask top = queryTopTask();
        if (top == null) {
            return;
        }
        if (top.pkg.equals(mLastTopPkg) && top.act.equals(mLastTopAct)
                && top.fullscreen == mLastTopFullscreen) {
            return;
        }
        mLastTopPkg = top.pkg;
        mLastTopAct = top.act;
        mLastTopFullscreen = top.fullscreen;

        if (mEdgeConfig != null) {
            String cmds = mEdgeConfig.onForegroundChanged(top.pkg, top.act, top.fullscreen);
            if (cmds != null) {
                writeNode(TouchHal.NODE_KERNEL_GRIP_HANDLE, cmds, "edge " + top.pkg);
            }
        }
        if (mEffectConfig != null && !mImeShowing) {
            String cmds = mEffectConfig.onForegroundChanged(top.pkg, top.act, top.fullscreen);
            if (cmds != null) {
                writeNode(TouchHal.NODE_TOUCH_SCENE_PARA, cmds, "effect " + top.pkg);
            }
        }
    }

    /**
     * Handles soft keyboard (IME) visibility changes forwarded from InputMethodManagerService,
     * matching stock WindowStateExtImpl (node 8 "mod para_V2 set_ime_showing:1/0") and
     * EffectTouchService/OplusInputMethodObserver (node 188 "oplus.inputting_method" scene
     * while visible, restoring the foreground app's effect scene on hide). Dispatched
     * immediately on {@link #mHandler} with no debounce, as in stock.
     */
    private void onImeVisibilityChanged(boolean visible) {
        if (visible == mImeShowing) {
            return;
        }
        mImeShowing = visible;
        if (mSupportEdgeTouch) {
            writeNode(TouchHal.NODE_KERNEL_GRIP_HANDLE,
                    TouchNodeLogic.edgeImeShowingCommand(visible),
                    "ime " + (visible ? "show" : "hide"));
        }
        if (mEffectConfig != null) {
            if (visible) {
                String cmds = mEffectConfig.applyScene(TouchNodeLogic.IME_EFFECT_SCENE_PKG);
                if (cmds != null) {
                    writeNode(TouchHal.NODE_TOUCH_SCENE_PARA, cmds, "effect ime show");
                }
            } else {
                TopTask top = queryTopTask();
                String pkg = top != null ? top.pkg : mLastTopPkg;
                String act = top != null ? top.act : mLastTopAct;
                boolean fullscreen = top != null ? top.fullscreen : mLastTopFullscreen;
                String cmds = mEffectConfig.onForegroundChanged(pkg, act, fullscreen);
                if (cmds != null) {
                    writeNode(TouchHal.NODE_TOUCH_SCENE_PARA, cmds, "effect ime hide " + pkg);
                }
            }
        }
    }

    // ---- W4.15: Charger detect (10, 11), Reclining mode (171), Pointer location (249) ----

    private void initChargerNodes() {
        if (!mSupportChargeDetect && !mSupportWirelessChargeDetect) {
            return;
        }
        Intent sticky = mContext.registerReceiver(null,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            updateChargerNodes(sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0));
        }
    }

    private void updateChargerNodes(int plugged) {
        if (!mSupportChargeDetect && !mSupportWirelessChargeDetect) {
            return;
        }
        int[] states = TouchNodeLogic.chargerNodesForPlugged(plugged);
        int wired = states[0];
        int wireless = states[1];
        if (mSupportChargeDetect && wired != mLastWiredCharge) {
            mLastWiredCharge = wired;
            writeNode(TouchHal.NODE_CHARGE_DETECT, Integer.toString(wired), "plugged=" + plugged);
        }
        if (mSupportWirelessChargeDetect && wireless != mLastWirelessCharge) {
            mLastWirelessCharge = wireless;
            writeNode(TouchHal.NODE_WIRELESS_CHARGE_DETECT, Integer.toString(wireless),
                    "plugged=" + plugged);
        }
    }

    private void initRecliningSensor() {
        if (!mSupportReclining || mSensors == null) {
            return;
        }
        mLaySensor = mSensors.getDefaultSensor(SENSOR_LAY_DETECT);
        Log.i(TAG, "lay_detect sensor: " + mLaySensor);
        if (mPower != null && mPower.isInteractive()) {
            registerRecliningSensor();
        }
    }

    private void registerRecliningSensor() {
        if (!mSupportReclining || mSensors == null || mLaySensor == null || mLayRegistered) {
            return;
        }
        mLayRegistered = mSensors.registerListener(mLayListener, mLaySensor,
                SensorManager.SENSOR_DELAY_UI, mHandler);
    }

    private void unregisterRecliningSensor() {
        if (!mLayRegistered || mSensors == null) {
            return;
        }
        mSensors.unregisterListener(mLayListener);
        mLayRegistered = false;
    }

    private void initPointerLocation() {
        syncPointerLocation("start");
    }

    private void syncPointerLocation(String why) {
        if (!mSupportPointerLocation) {
            return;
        }
        int on = Settings.System.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_POINTER_LOCATION, 0, ActivityManager.getCurrentUser());
        writeNode(TouchHal.NODE_POINTER_LOCATION, on != 0 ? "1" : "0", "pointer_location " + why);
    }

    // ---- Shared alarm, notification & HAL write helpers ----

    private PendingIntent actionPendingIntent(String action, int flags) {
        Intent i = new Intent(action);
        i.setComponent(new ComponentName(mContext, TouchActionReceiver.class));
        return PendingIntent.getBroadcast(mContext, 0, i, flags);
    }

    private void scheduleExactAlarm(String action, long triggerAtMillis) {
        if (mAlarms == null) {
            return;
        }
        PendingIntent pi = actionPendingIntent(action,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        mAlarms.setExact(AlarmManager.RTC, triggerAtMillis, pi);
    }

    private void cancelExactAlarm(String action) {
        if (mAlarms == null) {
            return;
        }
        PendingIntent pi = actionPendingIntent(action,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        mAlarms.cancel(pi);
    }

    private void showOngoingNotification(String channelId, int notifyId, int titleRes, int textRes,
            int iconRes, String offAction) {
        if (mNotifications == null) {
            return;
        }
        String title = mContext.getString(titleRes);
        String text = mContext.getString(textRes);
        NotificationChannel ch = new NotificationChannel(channelId, title,
                NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.enableLights(false);
        mNotifications.createNotificationChannel(ch);

        PendingIntent tap = actionPendingIntent(TouchActionReceiver.ACTION_OPEN_TOUCH_MODES,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent turnOff = actionPendingIntent(offAction,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(mContext, channelId)
                .setSmallIcon(iconRes)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(tap)
                .addAction(new Notification.Action.Builder(
                        iconRes, mContext.getString(R.string.oplus_turn_off), turnOff).build())
                .build();
        mNotifications.notifyAsUser(null, notifyId, n, UserHandle.ALL);
    }

    private void cancelNotification(int notifyId) {
        if (mNotifications != null) {
            mNotifications.cancelAsUser(null, notifyId, UserHandle.ALL);
        }
    }

    private void writeNode(int node, String value, String why) {
        Integer r = mHal.write(TouchHal.DEVICE_MAIN, node, value);
        Log.i(TAG, "node " + node + " <- " + value + " (" + why + "): result " + r);
    }
}
