// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.pluskey;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.UserHandle;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.ArrayMap;
import android.util.Log;
import android.view.WindowManager;

import com.android.internal.util.ScreenshotHelper;
import com.android.internal.util.ScreenshotRequest;

/** What a long press does, with AOSP's APIs and macan's Oplus linear-motor service. */
final class Actions {
    private static final String TAG = ActionKeyController.TAG;

    /** Settings.System: the camera's mode for the camera action: photo, selfie or video. */
    static final String CAMERA_MODE_SETTING = "vibeos_action_button_camera_mode";
    static final String MODE_PHOTO = "photo";
    static final String MODE_SELFIE = "selfie";
    static final String MODE_VIDEO = "video";

    /** Cross-track Oplus torch thermal lockout (user 0, set by VibeOSMacanCharging). */
    static final String SETTING_FLASHLIGHT_HIDE_ICON = "flashlight_hide_icon";
    /** Persisted multi-level torch strength (Settings.Secure, patches 0009/0019). */
    static final String SETTING_FLASHLIGHT_STRENGTH_LEVEL = "flashlight_strength_level";

    /** OplusLinearmotorService (frameworks/base patch 0005 / devices/macan/haptics). */
    private static final String SERVICE_LINEARMOTOR = "linearmotor";
    private static final String DESCRIPTOR_LINEARMOTOR =
            "com.oplus.os.ILinearmotorVibratorService";
    private static final int TX_VIBRATE_EFFECT = IBinder.FIRST_CALL_TRANSACTION + 99; // 100

    private final Context mContext;
    private final Handler mHandler;
    private final AudioManager mAudio;
    private final NotificationManager mNotifications;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;
    private final CameraManager mCameras;
    private final Vibrator mVibrator;
    private final StatusBarManager mStatusBar;
    private final IBinder mVibratorToken = new Binder();
    private IBinder mLinearMotor;

    private final ArrayMap<String, Boolean> mTorchOn = new ArrayMap<>();
    private final ArrayMap<String, Boolean> mTorchAvailable = new ArrayMap<>();
    private String mTorchId;
    private int mTorchMaxLevel = 1;

    Actions(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mAudio = context.getSystemService(AudioManager.class);
        mNotifications = context.getSystemService(NotificationManager.class);
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
        mCameras = context.getSystemService(CameraManager.class);
        mVibrator = context.getSystemService(Vibrator.class);
        mStatusBar = context.getSystemService(StatusBarManager.class);
    }

    void start() {
        mCameras.registerTorchCallback(mContext.getMainExecutor(),
                new CameraManager.TorchCallback() {
                    @Override
                    public void onTorchModeChanged(String id, boolean enabled) {
                        mTorchOn.put(id, enabled);
                        mTorchAvailable.put(id, true);
                    }

                    @Override
                    public void onTorchModeUnavailable(String id) {
                        mTorchAvailable.put(id, false);
                    }
                });
    }

    // ---- state read by the hint ----

    int ringerMode() {
        return mAudio.getRingerModeInternal();
    }

    boolean isTorchThermalLocked() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                SETTING_FLASHLIGHT_HIDE_ICON, 0, UserHandle.USER_SYSTEM) == 1;
    }

    boolean torchAvailable() {
        String id = torchId();
        return id != null
                && !Boolean.FALSE.equals(mTorchAvailable.get(id))
                && !isTorchThermalLocked();
    }

    boolean torchOn() {
        String id = torchId();
        return id != null && Boolean.TRUE.equals(mTorchOn.get(id));
    }

    boolean zenOn() {
        return mNotifications.getZenMode() != Settings.Global.ZEN_MODE_OFF;
    }

    String cameraMode() {
        String m = Settings.System.getStringForUser(mContext.getContentResolver(),
                CAMERA_MODE_SETTING, UserHandle.USER_CURRENT);
        return MODE_SELFIE.equals(m) || MODE_VIDEO.equals(m) ? m : MODE_PHOTO;
    }

    /** The back camera with a flash unit (stock: SystemUI's FlashlightController). */
    private String torchId() {
        if (mTorchId != null) {
            return mTorchId;
        }
        try {
            for (String id : mCameras.getCameraIdList()) {
                CameraCharacteristics c = mCameras.getCameraCharacteristics(id);
                Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (flash != null && flash && facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mTorchId = id;
                    Integer max = c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
                    mTorchMaxLevel = (max != null && max > 0) ? max : 1;
                    return id;
                }
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.w(TAG, "failed to resolve torch camera id", e);
            invalidateTorchCache();
        }
        return null;
    }

    private void invalidateTorchCache() {
        mTorchId = null;
        mTorchMaxLevel = 1;
    }

    // ---- haptic ----

    /**
     * Plays stock's exact Oplus linear-motor waveform (effect 1 at strength 2400; ring_mode
     * 308 or 430 at strength 2000; spec B.2.4) through VibeOS's {@code "linearmotor"} service,
     * falling back to predefined AOSP effects only if the linear-motor service is unavailable.
     */
    void haptic(int effectId, int strength) {
        if (effectId == PlusKeyLogic.HAPTIC_NONE) {
            return;
        }
        if (vibrateLinearMotor(effectId, strength)) {
            return;
        }
        VibrationEffect effect;
        switch (effectId) {
            case PlusKeyLogic.HAPTIC_DEFAULT:
                effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
                break;
            case PlusKeyLogic.HAPTIC_ALERT_DOWN:
                effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK);
                break;
            case PlusKeyLogic.HAPTIC_THREE_STAGE:
                effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK);
                break;
            default:
                return;
        }
        mVibrator.vibrate(effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK));
    }

    private boolean vibrateLinearMotor(int effectId, int strength) {
        IBinder service = mLinearMotor;
        if (service == null || !service.isBinderAlive()) {
            service = ServiceManager.checkService(SERVICE_LINEARMOTOR);
            mLinearMotor = service;
        }
        if (service == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR_LINEARMOTOR);
            data.writeInt(effectId);
            data.writeInt(strength);
            data.writeInt(VibrationAttributes.USAGE_HARDWARE_FEEDBACK);
            data.writeBoolean(false);
            data.writeStrongBinder(mVibratorToken);
            service.transact(TX_VIBRATE_EFFECT, data, reply, 0);
            reply.readException();
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "linearmotor vibrateEffect(" + effectId + ") failed", e);
            mLinearMotor = null;
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    // ---- actions ----

    void closeSystemDialogs() {
        mContext.sendBroadcastAsUser(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
                UserHandle.CURRENT);
    }

    /** Ring, vibrate, silent. */
    void cycleRinger() {
        int next = PlusKeyLogic.nextRinger(mAudio.getRingerModeInternal());
        mAudio.setRingerModeInternal(next);
        Log.i(TAG, "ringer mode -> " + next);
    }

    /** Do Not Disturb off if on, else priority only (stock: after 500 ms if the screen was off). */
    void toggleDnd(boolean screenWasOff) {
        final int next = PlusKeyLogic.nextZen(mNotifications.getZenMode());
        collapseShade();
        Runnable set = () -> {
            mNotifications.setZenMode(next, null, TAG);
            Log.i(TAG, "zen mode -> " + next);
        };
        if (next != 0 && screenWasOff) {
            mHandler.postDelayed(set, 500);
        } else {
            set.run();
        }
    }

    void toggleTorch() {
        String id = torchId();
        if (id == null) {
            Log.w(TAG, "torch unavailable");
            return;
        }
        boolean on = !torchOn();
        if (on && !torchAvailable()) {
            Log.w(TAG, "torch unavailable (thermal lockout or camera busy)");
            return;
        }
        try {
            if (!on) {
                mCameras.setTorchMode(id, false);
                Log.i(TAG, "torch -> false");
            } else {
                int saved = Settings.Secure.getIntForUser(mContext.getContentResolver(),
                        SETTING_FLASHLIGHT_STRENGTH_LEVEL, 0, UserHandle.USER_CURRENT);
                int level = PlusKeyLogic.resolveTorchStrengthLevel(saved, mTorchMaxLevel);
                if (level > 0) {
                    mCameras.turnOnTorchWithStrengthLevel(id, level);
                    Log.i(TAG, "torch -> true (level " + level + "/" + mTorchMaxLevel + ")");
                } else {
                    mCameras.setTorchMode(id, true);
                    Log.i(TAG, "torch -> true");
                }
            }
        } catch (CameraAccessException | IllegalArgumentException e) {
            Log.w(TAG, "setTorchMode failed for camera " + id, e);
            invalidateTorchCache();
        }
        collapseShade();
    }

    void takeScreenshot() {
        ScreenshotRequest request = new ScreenshotRequest.Builder(
                WindowManager.TAKE_SCREENSHOT_FULLSCREEN,
                WindowManager.ScreenshotSource.SCREENSHOT_KEY_OTHER).build();
        new ScreenshotHelper(mContext).takeScreenshot(request, mHandler, null);
    }

    /** Stock: KeyStartCamera. Secure camera when the keyguard is secure, locked and the device is. */
    void launchCamera() {
        boolean secure = mKeyguard.isKeyguardLocked() && mKeyguard.isKeyguardSecure()
                && mKeyguard.isDeviceLocked();
        String mode = cameraMode();
        String action;
        if (secure) {
            action = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE;
        } else if (MODE_VIDEO.equals(mode)) {
            action = MediaStore.INTENT_ACTION_VIDEO_CAMERA;
        } else {
            action = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA;
        }
        Intent intent = new Intent(action).addFlags(0x34000000);   // NEW_TASK | SINGLE_TOP | CLEAR_TOP
        if (MODE_SELFIE.equals(mode) && !secure) {
            intent.putExtra("android.intent.extras.CAMERA_FACING", 1)
                    .putExtra("android.intent.extra.USE_FRONT_CAMERA", true);
        }
        // Stock: a partial wake lock and a screen-bright one that wakes, one second each.
        mPower.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KeyStartCamera: launchCameraWakeLock")
                .acquire(1000);
        mPower.newWakeLock(PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                "KeyStartCamera: quickLaunchWakeLock").acquire(1000);
        try {
            mContext.startActivityAsUser(intent, UserHandle.CURRENT);
            Log.i(TAG, "camera " + action + " mode " + mode);
        } catch (RuntimeException e) {
            Log.w(TAG, "camera launch failed", e);
        }
    }

    private void collapseShade() {
        try {
            mStatusBar.collapsePanels();
        } catch (RuntimeException e) {
            Log.w(TAG, "collapsePanels", e);
        }
    }
}
