// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.session.MediaSessionLegacyHelper;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.IWindowManager;
import android.view.KeyEvent;
import android.view.WindowManagerGlobal;
import android.widget.Toast;

/**
 * Stock OxygenOS screen-off drawn gestures on macan (W4.5; OplusGestureUI
 * {@code ScreenOffGestureService}, {@code h9.c/d/e}, {@code la.b}).
 *
 * <p>Owned and serialized on {@link TapToWake}'s worker {@link Handler}, sharing node 1/2/21
 * management and the {@code gesture_prox} guard with Tap-to-Wake and AOD single tap.
 * See {@code review/drawn-gestures-spec-2026-12-14.md}.
 */
final class DrawnGestures {
    private static final String TAG = TouchHal.TAG;
    private static final String HIGH_TEMP_CHANNEL_ID = "TORCH_HIGH_TEMPERATURE_PROTECT_IN";
    private static final int HIGH_TEMP_NOTIFICATION_ID = 10;

    /** Stock OplusGestureUI intent flags for camera launch (NEW_TASK | CLEAR_TOP | SINGLE_TOP). */
    private static final int CAMERA_INTENT_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP;
    /** Stock OplusGestureUI intent flags for app launch (NEW_TASK | RESET_TASK_IF_NEEDED). */
    private static final int APP_INTENT_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED;

    private final Context mContext;
    private final Handler mHandler;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mOnConfigChanged;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;
    private final AudioManager mAudio;
    private final CameraManager mCamera;
    private final UserManager mUserManager;
    private final Vibrator mVibrator;
    private final NotificationManager mNotifications;

    private volatile boolean mTorchOn;
    private boolean mTorchCallbackRegistered;
    private String mTorchCameraId;
    private int mTorchMaxLevel = 1;
    private int mTorchDefaultLevel = 1;
    private boolean mHighTempObserverRegistered;
    private DrawnGestureLogic.ActionSpec mPendingAction;

    private final CameraManager.TorchCallback mTorchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String cameraId, boolean enabled) {
            ensureTorchCamera();
            if (TextUtils.isEmpty(mTorchCameraId) || TextUtils.equals(cameraId, mTorchCameraId)) {
                mTorchOn = enabled;
                Log.d(TAG, "drawn gesture torch changed: cameraId=" + cameraId
                        + " enabled=" + enabled);
            }
        }
    };

    private final ContentObserver mHighTempObserver;

    private final BroadcastReceiver mUserPresentReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                return;
            }
            // Stock ScreenOffGestureService$v: run deferred action 100 ms after USER_PRESENT.
            mHandler.postDelayed(() -> runPendingAction(), DrawnGestureLogic.USER_PRESENT_DELAY_MS);
        }
    };

    DrawnGestures(Context context, Handler workerHandler, Runnable onConfigChanged) {
        mContext = context;
        mHandler = workerHandler;
        mOnConfigChanged = onConfigChanged;
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mAudio = context.getSystemService(AudioManager.class);
        mCamera = context.getSystemService(CameraManager.class);
        mUserManager = context.getSystemService(UserManager.class);
        mVibrator = context.getSystemService(Vibrator.class);
        mNotifications = context.getSystemService(NotificationManager.class);

        mHighTempObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                if (!isHighTemperatureBlocked()) {
                    if (mNotifications != null) {
                        mNotifications.cancel(HIGH_TEMP_NOTIFICATION_ID);
                    }
                    unregisterHighTempObserver();
                }
            }
        };
    }

    /** Registers observers and receivers; call once from TapToWake.start(). */
    void start() {
        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                mOnConfigChanged.run();
            }
        };
        ContentResolver cr = mContext.getContentResolver();
        String[] secureKeys = {
                TouchKeys.SECURE_GESTURE_OPEN_TYPE,
                TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX,
                TouchKeys.SECURE_GESTURE_O,
                TouchKeys.SECURE_GESTURE_V,
                TouchKeys.SECURE_GESTURE_MUSIC,
                TouchKeys.SECURE_UP_V_GESTURE,
                TouchKeys.SECURE_M_GESTURE,
                TouchKeys.SECURE_W_GESTURE,
                TouchKeys.SECURE_UP_V_ACTION,
                TouchKeys.SECURE_M_ACTION,
                TouchKeys.SECURE_W_ACTION,
        };
        for (String key : secureKeys) {
            cr.registerContentObserver(
                    Settings.Secure.getUriFor(key), false, observer, UserHandle.USER_ALL);
        }

        IntentFilter userPresentFilter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        mContext.registerReceiver(mUserPresentReceiver, userPresentFilter,
                Context.RECEIVER_NOT_EXPORTED);

        if (mNotifications != null) {
            NotificationChannel channel = new NotificationChannel(
                    HIGH_TEMP_CHANNEL_ID, "Flashlight", NotificationManager.IMPORTANCE_HIGH);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            mNotifications.createNotificationChannel(channel);
        }
    }

    /** Seeds default bindings on first boot (switches remain off, matching stock). */
    void initDefaultsIfMissing() {
        ContentResolver cr = mContext.getContentResolver();
        // Stock OnePlus EXP defaults open_type and open_type_ux to 1 so individual gesture
        // toggles take effect directly (da/a.java:80-81, aa/a.java:1095-1101).
        if (Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE,
                UserHandle.USER_CURRENT) == null) {
            Settings.Secure.putIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE, 1,
                    UserHandle.USER_CURRENT);
        }
        if (Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX,
                UserHandle.USER_CURRENT) == null) {
            Settings.Secure.putIntForUser(cr, TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX, 1,
                    UserHandle.USER_CURRENT);
        }
        // Stock default for ^ (type 3) is Calculator if installed (switch stays off).
        if (Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_UP_V_ACTION,
                UserHandle.USER_CURRENT) == null) {
            DrawnGestureLogic.ActionSpec calc = findInstalledApp(
                    new String[] {"com.android.calculator2", "com.google.android.calculator"});
            if (calc.isBound()) {
                Settings.Secure.putStringForUser(cr, TouchKeys.SECURE_UP_V_ACTION,
                        DrawnGestureLogic.encodeCustomAction(calc), UserHandle.USER_CURRENT);
            }
        }
    }

    private DrawnGestureLogic.ActionSpec findInstalledApp(String[] candidatePackages) {
        PackageManager pm = mContext.getPackageManager();
        for (String pkg : candidatePackages) {
            Intent launch = pm.getLaunchIntentForPackage(pkg);
            if (launch != null && launch.getComponent() != null) {
                ComponentName cn = launch.getComponent();
                return DrawnGestureLogic.ActionSpec.openApp(cn.getPackageName(), cn.getClassName());
            }
        }
        return DrawnGestureLogic.ActionSpec.NONE;
    }

    /** Reads current user's drawn-gesture configuration snapshot. */
    DrawnGestureLogic.GestureConfig readConfig() {
        ContentResolver cr = mContext.getContentResolver();
        boolean openType = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_GESTURE_OPEN_TYPE, 1, UserHandle.USER_CURRENT) != 0;
        boolean openTypeUx = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX, 1, UserHandle.USER_CURRENT) != 0;
        boolean o = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_GESTURE_O, 0, UserHandle.USER_CURRENT) != 0;
        boolean v = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_GESTURE_V, 0, UserHandle.USER_CURRENT) != 0;
        boolean music = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_GESTURE_MUSIC, 0, UserHandle.USER_CURRENT) != 0;
        boolean upV = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_UP_V_GESTURE, 0, UserHandle.USER_CURRENT) != 0;
        boolean m = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_M_GESTURE, 0, UserHandle.USER_CURRENT) != 0;
        boolean w = Settings.Secure.getIntForUser(cr,
                TouchKeys.SECURE_W_GESTURE, 0, UserHandle.USER_CURRENT) != 0;
        DrawnGestureLogic.ActionSpec upVAction = DrawnGestureLogic.decodeCustomAction(
                Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_UP_V_ACTION,
                        UserHandle.USER_CURRENT));
        DrawnGestureLogic.ActionSpec mAction = DrawnGestureLogic.decodeCustomAction(
                Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_M_ACTION,
                        UserHandle.USER_CURRENT));
        DrawnGestureLogic.ActionSpec wAction = DrawnGestureLogic.decodeCustomAction(
                Settings.Secure.getStringForUser(cr, TouchKeys.SECURE_W_ACTION,
                        UserHandle.USER_CURRENT));
        return new DrawnGestureLogic.GestureConfig(
                openType && openTypeUx,
                o, v, music,
                upV, upVAction,
                m, mAction,
                w, wAction);
    }

    int getDrawnMask() {
        return readConfig().computeDrawnMask();
    }

    /** Registers or unregisters CameraManager.TorchCallback to match stock ScreenOffGestureService.z1. */
    void syncTorchCallback() {
        if (mCamera == null) {
            return;
        }
        DrawnGestureLogic.GestureConfig cfg = readConfig();
        boolean needTorch = cfg.masterEnabled && cfg.vEnabled;
        if (needTorch && !mTorchCallbackRegistered) {
            ensureTorchCamera();
            mCamera.registerTorchCallback(mTorchCallback, mHandler);
            mTorchCallbackRegistered = true;
            Log.i(TAG, "drawn gestures: registered TorchCallback, cameraId=" + mTorchCameraId
                    + " maxLevel=" + mTorchMaxLevel + " defaultLevel=" + mTorchDefaultLevel);
        } else if (!needTorch && mTorchCallbackRegistered) {
            mCamera.unregisterTorchCallback(mTorchCallback);
            mTorchCallbackRegistered = false;
            mTorchOn = false;
            Log.i(TAG, "drawn gestures: unregistered TorchCallback");
        }
    }

    /** Called on screen off: discard any pending action that was never unlocked (stock :402). */
    void onScreenOff() {
        mPendingAction = null;
    }

    /** Handles a recognized drawn gesture (types 2, 3, 4, 5, 6, 7, 12, 13) on worker thread. */
    void handleGesture(GestureLogic.GestureEvent ev) {
        DrawnGestureLogic.GestureConfig cfg = readConfig();
        DrawnGestureLogic.ActionSpec action = cfg.resolveAction(ev.type);
        if (!action.isBound()) {
            Log.d(TAG, "drawn gesture type " + ev.type + " ignored (disabled or unbound)");
            return;
        }

        // Stock H0: next/previous track require active audio playback; play/pause does not.
        if (action.requiresActiveMusic() && (mAudio == null || !mAudio.isMusicActive())) {
            Log.i(TAG, "drawn gesture type " + ev.type + " (" + action.kind
                    + ") skipped: no active audio");
            return;
        }

        Log.i(TAG, "drawn gesture type " + ev.type + " -> " + action
                + " (points=" + ev.pointCount + ", cw=" + ev.clockwise + ")");

        if (action.requiresWakeUp()) {
            wakeForGesture();
        }

        vibrateIfEnabled();

        // Stock FBE Direct Boot guard (ScreenOffGestureService.p0:1804).
        if (!isCurrentUserUnlocked()) {
            Log.i(TAG, "drawn gesture deferred/dropped: user still FBE locked");
            return;
        }

        // Stock high-temperature guard before turning torch ON (I0 / R0).
        if (action.kind == DrawnGestureLogic.ActionKind.FLASHLIGHT
                && !mTorchOn && isHighTemperatureBlocked()) {
            Log.i(TAG, "drawn gesture flashlight blocked by high temperature protection");
            wakeForGesture();
            notifyHighTemperature();
            return;
        }

        boolean secure = mKeyguard != null && mKeyguard.isKeyguardSecure();
        boolean locked = mKeyguard != null && mKeyguard.isKeyguardLocked();

        if (action.requiresDismissKeyguard(secure)) {
            dismissKeyguard();
        }

        if (action.defersWhileKeyguardSecureLocked() && secure && locked) {
            Log.i(TAG, "drawn gesture " + action + " deferred until USER_PRESENT");
            mPendingAction = action;
            return;
        }

        mPendingAction = null;
        executeAction(action, secure && locked);
    }

    private void runPendingAction() {
        DrawnGestureLogic.ActionSpec pending = mPendingAction;
        if (pending == null) {
            return;
        }
        boolean secure = mKeyguard != null && mKeyguard.isKeyguardSecure();
        boolean locked = mKeyguard != null && mKeyguard.isKeyguardLocked();
        if (pending.defersWhileKeyguardSecureLocked() && secure && locked) {
            return;
        }
        mPendingAction = null;
        Log.i(TAG, "running deferred drawn gesture action: " + pending);
        executeAction(pending, false);
    }

    private void executeAction(DrawnGestureLogic.ActionSpec action, boolean useSecureCamera) {
        switch (action.kind) {
            case CAMERA:
                launchCamera(useSecureCamera);
                break;
            case FLASHLIGHT:
                toggleFlashlight();
                break;
            case MUSIC_PLAY_PAUSE:
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;
            case MUSIC_NEXT:
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case MUSIC_PREVIOUS:
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            case UNLOCK:
                // Wake + dismissKeyguard already performed.
                break;
            case OPEN_APP:
                launchApp(action.arg1, action.arg2);
                break;
            case CALL:
                placeCall(action.arg2);
                break;
            case NONE:
            default:
                break;
        }
    }

    private void launchCamera(boolean secure) {
        Intent intent = new Intent(secure
                ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        intent.putExtra("need_screen_on", true);
        intent.addFlags(CAMERA_INTENT_FLAGS);
        try {
            ActivityManager.getService().resumeAppSwitches();
        } catch (RemoteException | RuntimeException ignored) {
        }
        try {
            mContext.startActivityAsUser(intent, UserHandle.CURRENT);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "launchCamera failed (" + intent.getAction() + "): " + e);
            showToast(R.string.action_app_not_found);
        }
    }

    private void toggleFlashlight() {
        if (mCamera == null) {
            return;
        }
        ensureTorchCamera();
        if (TextUtils.isEmpty(mTorchCameraId)) {
            Log.w(TAG, "toggleFlashlight: no rear flash camera available");
            return;
        }
        boolean turnOn = !mTorchOn;
        try {
            if (!turnOn) {
                mCamera.setTorchMode(mTorchCameraId, false);
                mTorchOn = false;
                Log.i(TAG, "drawn gesture flashlight: OFF (camera " + mTorchCameraId + ")");
            } else if (mTorchMaxLevel > 1) {
                int saved = Settings.Secure.getIntForUser(mContext.getContentResolver(),
                        TouchKeys.SECURE_FLASHLIGHT_STRENGTH_LEVEL, mTorchDefaultLevel,
                        UserHandle.USER_CURRENT);
                int level = DrawnGestureLogic.validateTorchStrengthLevel(
                        saved, mTorchDefaultLevel, mTorchMaxLevel);
                mCamera.turnOnTorchWithStrengthLevel(mTorchCameraId, level);
                mTorchOn = true;
                Log.i(TAG, "drawn gesture flashlight: ON level=" + level + "/" + mTorchMaxLevel
                        + " (camera " + mTorchCameraId + ")");
            } else {
                mCamera.setTorchMode(mTorchCameraId, true);
                mTorchOn = true;
                Log.i(TAG, "drawn gesture flashlight: ON (camera " + mTorchCameraId + ")");
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.w(TAG, "toggleFlashlight failed (turnOn=" + turnOn + "): " + e);
        }
    }

    private void ensureTorchCamera() {
        if (!TextUtils.isEmpty(mTorchCameraId) || mCamera == null) {
            return;
        }
        try {
            for (String id : mCamera.getCameraIdList()) {
                CameraCharacteristics cc = mCamera.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash)
                        && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mTorchCameraId = id;
                    Integer max = cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
                    Integer def = cc.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL);
                    mTorchMaxLevel = max != null && max > 0 ? max : 1;
                    mTorchDefaultLevel = def != null && def > 0 ? def : 1;
                    return;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "ensureTorchCamera failed: " + e);
        }
    }

    private void sendMediaKey(int keyCode) {
        MediaSessionLegacyHelper helper = MediaSessionLegacyHelper.getHelper(mContext);
        if (helper == null) {
            Log.w(TAG, "sendMediaKey(" + keyCode + "): MediaSessionLegacyHelper unavailable");
            return;
        }
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0);
        helper.sendMediaButtonEvent(down, true /* needWakeLock */);
        helper.sendMediaButtonEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP), true);
    }

    private void launchApp(String packageName, String className) {
        try {
            ActivityManager.getService().resumeAppSwitches();
        } catch (RemoteException | RuntimeException ignored) {
        }
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(packageName, className))
                .setFlags(APP_INTENT_FLAGS);
        try {
            mContext.startActivityAsUser(intent, UserHandle.CURRENT);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "launchApp(" + packageName + "/" + className + ") failed: " + e);
            showToast(R.string.action_app_not_found);
        }
    }

    private void placeCall(String phoneNumber) {
        if (TextUtils.isEmpty(phoneNumber)) {
            showToast(R.string.action_number_not_found);
            return;
        }
        TelecomManager telecom = mContext.getSystemService(TelecomManager.class);
        if (telecom == null) {
            showToast(R.string.action_number_not_found);
            return;
        }
        try {
            telecom.placeCall(Uri.fromParts("tel", phoneNumber, null), null);
        } catch (RuntimeException e) {
            Log.w(TAG, "placeCall failed: " + e);
            showToast(R.string.action_number_not_found);
        }
    }

    private void wakeForGesture() {
        mPower.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_GESTURE,
                DrawnGestureLogic.WAKE_REASON_BLACK_GESTURE);
    }

    private void dismissKeyguard() {
        try {
            IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
            if (wm != null) {
                wm.dismissKeyguard(null, null);
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "drawn gesture dismissKeyguard failed: " + e);
        }
    }

    private void vibrateIfEnabled() {
        if (mVibrator == null || !mVibrator.hasVibrator()) {
            return;
        }
        boolean hapticOn = Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.HAPTIC_FEEDBACK_ENABLED, 1, UserHandle.USER_CURRENT) != 0;
        if (!hapticOn) {
            return;
        }
        try {
            VibrationEffect effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
            VibrationAttributes attrs =
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH);
            mVibrator.vibrate(effect, attrs);
        } catch (RuntimeException e) {
            Log.w(TAG, "drawn gesture vibrate failed: " + e);
        }
    }

    private boolean isCurrentUserUnlocked() {
        if (mUserManager == null) {
            return true;
        }
        try {
            return mUserManager.isUserUnlocked(UserHandle.of(ActivityManager.getCurrentUser()));
        } catch (RuntimeException e) {
            return mUserManager.isUserUnlocked();
        }
    }

    private boolean isHighTemperatureBlocked() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                TouchKeys.SYSTEM_HIGH_TEMP_PROTECTION, 0, UserHandle.USER_CURRENT) == 1;
    }

    private void notifyHighTemperature() {
        if (mNotifications == null) {
            return;
        }
        String title = mContext.getString(R.string.blank_screen_battery_tip);
        String body = mContext.getString(R.string.blank_screen_high_temperature_notice);
        Notification n = new Notification.Builder(mContext, HIGH_TEMP_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setSmallIcon(R.drawable.ic_touch_mode)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .build();
        mNotifications.notify(HIGH_TEMP_NOTIFICATION_ID, n);
        if (!mHighTempObserverRegistered) {
            mContext.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(TouchKeys.SYSTEM_HIGH_TEMP_PROTECTION),
                    false, mHighTempObserver, UserHandle.USER_ALL);
            mHighTempObserverRegistered = true;
        }
    }

    private void unregisterHighTempObserver() {
        if (mHighTempObserverRegistered) {
            mContext.getContentResolver().unregisterContentObserver(mHighTempObserver);
            mHighTempObserverRegistered = false;
        }
    }

    private void showToast(int stringResId) {
        mMain.post(() -> Toast.makeText(mContext, stringResId, Toast.LENGTH_SHORT).show());
    }
}
