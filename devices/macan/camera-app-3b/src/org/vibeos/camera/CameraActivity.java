// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.media.MediaActionSound;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;
import android.view.KeyEvent;
import android.view.OrientationEventListener;
import android.view.SurfaceView;
import android.view.WindowManager;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;

import org.vibeos.camera.core.CameraLens;
import org.vibeos.camera.core.CameraMode;
import org.vibeos.camera.core.CameraServiceLifecycle;
import org.vibeos.camera.core.CameraStorageEstimator;
import org.vibeos.camera.core.ModeConfigBuilder;
import org.vibeos.camera.core.SecureSessionPolicy;
import org.vibeos.camera.ui.CameraCapabilities;
import org.vibeos.camera.ui.CameraFlashMode;
import org.vibeos.camera.ui.CameraSettingsState;
import org.vibeos.camera.ui.CameraUiCallbacks;
import org.vibeos.camera.ui.CameraUiHost;
import org.vibeos.camera.ui.CameraUiMode;
import org.vibeos.camera.ui.CameraUiState;
import org.vibeos.camera.ui.CameraUiStateHolder;
import org.vibeos.camera.ui.CameraVolumeKeyAction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * VibeOS v5.1 Compose Camera activity for OnePlus 15R (macan).
 *
 * <p>Preserves package identity {@code com.oplus.camera} and runs exclusively on stock
 * {@code com.oplus.camera.unit.sdk.jar}, {@code camera.oemlayer.uilayer.so}, and VibeOS
 * cameraserver for full T3 APS processing across rear SAT and front cameras.
 */
public class CameraActivity extends ComponentActivity
        implements CameraEngine.Listener, CameraUiCallbacks, CameraUiHost.SurfaceListener {

    private static final String TAG = "VibeOSCamera";
    private static final int REQ_PERMISSIONS = 1001;
    private static final long SCREEN_ON_IDLE_TIMEOUT_MS = 2L * 60L * 1000L;
    private static final String ACTION_REVIEW = "com.android.camera.action.REVIEW";
    private static final String RAMS_PHOTOS_PACKAGE = "org.vibeos.photos";

    private static final String PREFS_NAME = "vibeos_camera_prefs";
    private static final String PREF_GRID_LINES = "grid_lines";
    private static final String PREF_FRAMING_HINTS = "framing_hints";
    private static final String PREF_VIDEO_4K = "video_4k";
    private static final String PREF_VIDEO_FPS = "video_fps";
    private static final String PREF_VIDEO_STABILIZATION = "video_stabilization";
    private static final String PREF_CAMERA_SOUNDS = "camera_sounds";
    private static final String PREF_VOLUME_KEYS = "volume_keys";
    private static final String PREF_FLASH_MODE = "flash_mode";
    private static final String PREF_TIMER_SECONDS = "timer_seconds";

    private static final int THUMBNAIL_SIZE_PX = 168;
    private static final float VOLUME_ZOOM_STEP = 0.5f;

    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mIoExecutor = Executors.newSingleThreadExecutor();
    private final CameraUiStateHolder mUiStateHolder = new CameraUiStateHolder();
    private final CameraServiceLifecycle mServiceLifecycle = new CameraServiceLifecycle();

    private SharedPreferences mPrefs;
    private CameraManager mCameraManager;
    private boolean mAvailabilityRegistered = false;
    private ExtCamCmdDispatcher mExtCamCmd;
    private CameraEngine mEngine;
    private MediaActionSound mActionSound;

    private SurfaceView mPreviewView;
    private boolean mSurfaceReady = false;
    private boolean mPreviewReady = false;
    private boolean mIsResumed = false;

    private CameraMode mMode = CameraMode.PHOTO;
    private List<CameraLens.DetectedLens> mDetectedLenses = Collections.emptyList();
    private boolean mFrontFacing = false;
    private float mZoomRatio = 1.0f;
    private float mMinZoom = 1.0f;
    private float mMaxZoom = 1.0f;
    private CameraFlashMode mPhotoFlashMode = CameraFlashMode.Auto;
    private boolean mVideoTorchOn = false;
    private int mTimerSeconds = 0;
    private int mCountdownRemaining = 0;
    private final String mHdrMode = ModeConfigBuilder.VALUE_AUTO;

    // Persisted app & system settings
    private boolean mGridLines = true;
    private boolean mFramingHints = true;
    private boolean mVideo4k = false;
    private int mVideoFps = 30;
    private boolean mStabilization = false;
    private boolean mCameraSounds = true;
    private CameraVolumeKeyAction mVolumeKeyAction = CameraVolumeKeyAction.Shutter;
    private boolean mQuickOpenCamera = true;
    private boolean mQuickOpenCameraSupported = true;
    private boolean mShowSettingsScreen = false;

    private boolean mIsCapturing = false;
    private boolean mIsRecording = false;
    private boolean mFinishAfterStopRecording = false;
    private boolean mAutoRequestedPermissions = false;
    private boolean mPromptedAudioPermission = false;
    private long mRecordingStartElapsedMs = 0L;
    private long mRecordingElapsedSeconds = 0L;
    private int mSessionShotCount = 0;
    private Bitmap mLatestThumbnail = null;
    private int mFlashOverlaySeq = 0;
    private String mStatusError = null;
    private Float mTiltDegrees = null;
    private boolean mTiltFilterInit = false;
    private float mFilteredAx = 0f;
    private float mFilteredAy = 0f;
    private float mFilteredAz = 0f;

    private CameraStorageEstimator.StorageEstimate mStorageEstimate =
            new CameraStorageEstimator.StorageEstimate(false, "", 1L);

    private final SecureSessionPolicy mSecureSession = new SecureSessionPolicy();
    private KeyguardManager mKeyguardManager;
    private BroadcastReceiver mScreenOffReceiver;

    private volatile boolean mIsImageCaptureIntent = false;
    private volatile boolean mIsVideoCaptureIntent = false;
    private volatile Uri mExplicitOutputUri;

    private int mDeviceOrientationDegrees = 0;
    private float mAmbientLux = -1f;
    private OrientationEventListener mOrientationListener;
    private SensorManager mSensorManager;
    private Sensor mLightSensor;
    private Sensor mAccelSensor;
    private boolean mAccelRegistered = false;

    private final CameraManager.AvailabilityCallback mAvailabilityCallback =
            new CameraManager.AvailabilityCallback() {
                @Override
                public void onCameraAvailable(@NonNull String cameraId) {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (mServiceLifecycle.onCameraAvailable(cameraId, mIsResumed, mSurfaceReady)) {
                        Log.i(TAG, "Camera " + cameraId
                                + " available again after service restart; reopening via SDK");
                        openCameraIfReady();
                    }
                }

                @Override
                public void onCameraUnavailable(@NonNull String cameraId) {
                    mServiceLifecycle.onCameraUnavailable(cameraId);
                }
            };

    private final SensorEventListener mLightListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.values != null && event.values.length > 0) {
                mAmbientLux = event.values[0];
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final SensorEventListener mAccelListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.values == null || event.values.length < 3 || !mFramingHints) {
                return;
            }
            float ax = event.values[0];
            float ay = event.values[1];
            float az = event.values[2];
            if (!mTiltFilterInit) {
                mFilteredAx = ax;
                mFilteredAy = ay;
                mFilteredAz = az;
                mTiltFilterInit = true;
            } else {
                final float alpha = 0.2f;
                mFilteredAx += alpha * (ax - mFilteredAx);
                mFilteredAy += alpha * (ay - mFilteredAy);
                mFilteredAz += alpha * (az - mFilteredAz);
            }
            Float nextTilt = null;
            if (Math.abs(mFilteredAz) < 8.5f) {
                double angleDeg = Math.toDegrees(Math.atan2(mFilteredAx, mFilteredAy));
                double nearestCardinal = Math.round(angleDeg / 90.0) * 90.0;
                float delta = (float) (angleDeg - nearestCardinal);
                if (delta > -45f && delta < 45f) {
                    nextTilt = delta;
                }
            }
            boolean changed = (nextTilt == null) != (mTiltDegrees == null)
                    || (nextTilt != null && mTiltDegrees != null
                    && Math.abs(nextTilt - mTiltDegrees) >= 0.5f);
            if (changed) {
                mTiltDegrees = nextTilt;
                if (!mShowSettingsScreen) {
                    publishUiState();
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final Runnable mScreenOnTimeout = () -> {
        if (!mIsRecording && !isFinishing() && !isDestroyed()) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    };

    private final Runnable mTimerTicker = new Runnable() {
        @Override
        public void run() {
            if (!mIsRecording) {
                return;
            }
            long sec = Math.max(
                    0L, (SystemClock.elapsedRealtime() - mRecordingStartElapsedMs) / 1000L);
            if (sec != mRecordingElapsedSeconds) {
                mRecordingElapsedSeconds = sec;
                refreshStorageEstimateAsync();
                publishUiState();
            }
            mUiHandler.postDelayed(this, 500L);
        }
    };

    private final Runnable mCountdownTicker = new Runnable() {
        @Override
        public void run() {
            if (mCountdownRemaining <= 0 || isFinishing() || isDestroyed()) {
                return;
            }
            mCountdownRemaining -= 1;
            if (mCountdownRemaining <= 0) {
                mCountdownRemaining = 0;
                publishUiState();
                takePictureNow();
            } else {
                publishUiState();
                mUiHandler.postDelayed(this, 1000L);
            }
        }
    };

    protected boolean isSecureCameraActivity() {
        return false;
    }

    private boolean isKeyguardLocked() {
        return mKeyguardManager != null && mKeyguardManager.isKeyguardLocked();
    }

    private boolean hasRearLens() {
        for (CameraLens.DetectedLens d : mDetectedLenses) {
            if (!d.lens.frontFacing) {
                return true;
            }
        }
        return false;
    }

    private boolean hasFrontLens() {
        for (CameraLens.DetectedLens d : mDetectedLenses) {
            if (d.lens.frontFacing) {
                return true;
            }
        }
        return false;
    }

    private boolean activeHasFlash() {
        for (CameraLens.DetectedLens d : mDetectedLenses) {
            if (d.lens.frontFacing == mFrontFacing) {
                return d.hasLight;
            }
        }
        return false;
    }

    private String sdkFlashModeValue() {
        if (!activeHasFlash()) {
            return ModeConfigBuilder.VALUE_OFF;
        }
        if (mMode.isVideo) {
            return mVideoTorchOn ? ModeConfigBuilder.VALUE_FLASH_TORCH : ModeConfigBuilder.VALUE_OFF;
        }
        switch (mPhotoFlashMode) {
            case On:
                return ModeConfigBuilder.VALUE_ON;
            case Auto:
                return ModeConfigBuilder.VALUE_AUTO;
            case Off:
            default:
                return ModeConfigBuilder.VALUE_OFF;
        }
    }

    private CameraFlashMode uiFlashMode() {
        if (mMode.isVideo) {
            return mVideoTorchOn ? CameraFlashMode.On : CameraFlashMode.Off;
        }
        return mPhotoFlashMode;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mPrefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadSettings();
        mKeyguardManager = getSystemService(KeyguardManager.class);
        mCameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        registerCameraAvailabilityCallback();

        resetScreenOnTimeout();
        parseLaunchIntent(getIntent());
        setShowWhenLocked(mSecureSession.isSecureIntent());
        updateScreenOffReceiver();

        mExtCamCmd = new ExtCamCmdDispatcher(this);
        int cachedSupportMask = OplusCameraUnitEngine.getCachedExtCamCmdSupportMask();
        if (cachedSupportMask >= 0) {
            mExtCamCmd.setSupportMask(cachedSupportMask);
            mExtCamCmd.sendPreOpen(
                    (mIsImageCaptureIntent || mIsVideoCaptureIntent)
                            ? ExtCamCmdNative.PRE_OPEN_PASS_MODE
                            : ExtCamCmdNative.PRE_OPEN_DEFAULT_MODE);
        }
        mExtCamCmd.sendIoPriority();

        mEngine = CameraEngineFactory.create(this, mExtCamCmd, this);
        mServiceLifecycle.setActiveCameraFacing(mFrontFacing);

        setupSensors();
        initActionSoundAsync();
        refreshStorageEstimateAsync();
        publishUiState();

        CameraUiHost.attach(this, mUiStateHolder, this, this);

        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            loadLatestMediaAsync();
        }
    }

    private void loadSettings() {
        mGridLines = mPrefs.getBoolean(PREF_GRID_LINES, true);
        mFramingHints = mPrefs.getBoolean(PREF_FRAMING_HINTS, true);
        mVideo4k = mPrefs.getBoolean(PREF_VIDEO_4K, false);
        mVideoFps = mPrefs.getInt(PREF_VIDEO_FPS, 30) == 60 ? 60 : 30;
        mStabilization = mPrefs.getBoolean(PREF_VIDEO_STABILIZATION, false);
        mCameraSounds = mPrefs.getBoolean(PREF_CAMERA_SOUNDS, true);
        mTimerSeconds = sanitizeTimerSeconds(mPrefs.getInt(PREF_TIMER_SECONDS, 0));
        mPhotoFlashMode = parseFlashMode(mPrefs.getString(PREF_FLASH_MODE, "auto"));
        mVolumeKeyAction = parseVolumeKeyAction(mPrefs.getString(PREF_VOLUME_KEYS, "Shutter"));
        mQuickOpenCameraSupported = isDoubleTapPowerGestureSupported();
        mQuickOpenCamera = readQuickOpenCameraSetting();
    }

    private boolean isDoubleTapPowerGestureSupported() {
        try {
            return getResources().getBoolean(
                    com.android.internal.R.bool.config_cameraDoubleTapPowerGestureEnabled);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to read config_cameraDoubleTapPowerGestureEnabled", t);
            return false;
        }
    }

    /**
     * Reads {@link Settings.Secure#CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED} matching AOSP
     * {@code DoubleTapPowerToOpenCameraPreferenceController} (0 = enabled, 1 = disabled).
     */
    private boolean readQuickOpenCameraSetting() {
        try {
            return Settings.Secure.getInt(
                    getContentResolver(),
                    Settings.Secure.CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED,
                    0) == 0;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to read CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED", t);
            return true;
        }
    }

    private void writeQuickOpenCameraSetting(boolean enabled) {
        try {
            Settings.Secure.putInt(
                    getContentResolver(),
                    Settings.Secure.CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED,
                    enabled ? 0 : 1);
            mQuickOpenCamera = readQuickOpenCameraSetting();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to write CAMERA_DOUBLE_TAP_POWER_GESTURE_DISABLED", t);
            mQuickOpenCamera = readQuickOpenCameraSetting();
        }
    }

    private static int sanitizeTimerSeconds(int seconds) {
        if (seconds == 3 || seconds == 10) {
            return seconds;
        }
        return 0;
    }

    private static CameraFlashMode parseFlashMode(String raw) {
        if ("on".equalsIgnoreCase(raw)) {
            return CameraFlashMode.On;
        }
        if ("off".equalsIgnoreCase(raw)) {
            return CameraFlashMode.Off;
        }
        return CameraFlashMode.Auto;
    }

    private static CameraVolumeKeyAction parseVolumeKeyAction(String raw) {
        if (raw != null) {
            for (CameraVolumeKeyAction action : CameraVolumeKeyAction.values()) {
                if (action.getLabel().equalsIgnoreCase(raw)) {
                    return action;
                }
            }
        }
        return CameraVolumeKeyAction.Shutter;
    }

    private void initActionSoundAsync() {
        executeIo(() -> {
            MediaActionSound sound = new MediaActionSound();
            sound.load(MediaActionSound.SHUTTER_CLICK);
            sound.load(MediaActionSound.START_VIDEO_RECORDING);
            sound.load(MediaActionSound.STOP_VIDEO_RECORDING);
            mActionSound = sound;
        });
    }

    private void playActionSound(int soundName) {
        if (!mCameraSounds) {
            return;
        }
        MediaActionSound sound = mActionSound;
        if (sound != null) {
            try {
                sound.play(soundName);
            } catch (Throwable t) {
                Log.w(TAG, "MediaActionSound.play failed", t);
            }
        }
    }

    private void registerCameraAvailabilityCallback() {
        if (mCameraManager == null || mAvailabilityRegistered) {
            return;
        }
        try {
            mCameraManager.registerAvailabilityCallback(mAvailabilityCallback, mUiHandler);
            mAvailabilityRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to register CameraManager availability callback", t);
        }
    }

    private void unregisterCameraAvailabilityCallback() {
        if (mCameraManager == null || !mAvailabilityRegistered) {
            return;
        }
        try {
            mCameraManager.unregisterAvailabilityCallback(mAvailabilityCallback);
        } catch (Throwable ignored) {
        }
        mAvailabilityRegistered = false;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        cancelCountdown();
        resetCaptureState();
        mShowSettingsScreen = false;
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        mFinishAfterStopRecording = false;
        parseLaunchIntent(intent);
        mServiceLifecycle.setActiveCameraFacing(mFrontFacing);
        setShowWhenLocked(mSecureSession.isSecureIntent());
        updateScreenOffReceiver();
        refreshStorageEstimateAsync();
        publishUiState();
        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())
                && mSecureSession.latestUri() == null) {
            loadLatestMediaAsync();
        }
        openCameraIfReady();
    }

    private void parseLaunchIntent(Intent intent) {
        mIsImageCaptureIntent = false;
        mIsVideoCaptureIntent = false;
        mExplicitOutputUri = null;
        mMode = CameraMode.PHOTO;
        mFrontFacing = false;
        mZoomRatio = 1.0f;
        mVideoTorchOn = false;

        String action = intent != null ? intent.getAction() : null;
        mSecureSession.onLaunchIntent(action, isSecureCameraActivity(), isKeyguardLocked());
        if (mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            mLatestThumbnail = null;
            mSessionShotCount = 0;
        }
        if (intent == null) {
            return;
        }
        if (MediaStore.ACTION_IMAGE_CAPTURE.equals(action)
                || MediaStore.ACTION_IMAGE_CAPTURE_SECURE.equals(action)) {
            mIsImageCaptureIntent = true;
            mMode = CameraMode.PHOTO;
            mExplicitOutputUri = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri.class);
        } else if (MediaStore.ACTION_VIDEO_CAPTURE.equals(action)) {
            mIsVideoCaptureIntent = true;
            mMode = CameraMode.VIDEO;
            mExplicitOutputUri = intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri.class);
        } else if (MediaStore.INTENT_ACTION_VIDEO_CAMERA.equals(action)) {
            mMode = CameraMode.VIDEO;
        }

        boolean useFront = intent.getBooleanExtra(CameraLens.EXTRA_USE_FRONT_CAMERA, false);
        boolean assistantFront =
                intent.getBooleanExtra(CameraLens.EXTRA_ASSISTANT_USE_FRONT_CAMERA, false);
        int facing = intent.getIntExtra(CameraLens.EXTRA_CAMERA_FACING, -1);
        if (CameraLens.isFrontCameraRequested(useFront, assistantFront, facing)) {
            mFrontFacing = true;
        }
    }

    private void updateScreenOffReceiver() {
        if (mSecureSession.isSecureIntent()) {
            if (mScreenOffReceiver == null) {
                mScreenOffReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                            mSecureSession.clearSessionMedia();
                            mLatestThumbnail = null;
                            mSessionShotCount = 0;
                            finish();
                        }
                    }
                };
                registerReceiver(
                        mScreenOffReceiver,
                        new IntentFilter(Intent.ACTION_SCREEN_OFF),
                        Context.RECEIVER_NOT_EXPORTED);
            }
        } else if (mScreenOffReceiver != null) {
            try {
                unregisterReceiver(mScreenOffReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mScreenOffReceiver = null;
        }
    }

    private void resetCaptureState() {
        mIsCapturing = false;
        publishUiState();
    }

    private void cancelCountdown() {
        mUiHandler.removeCallbacks(mCountdownTicker);
        if (mCountdownRemaining > 0) {
            mCountdownRemaining = 0;
            publishUiState();
        }
    }

    private void setupSensors() {
        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (mSensorManager != null) {
            mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
            mAccelSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        mOrientationListener = new OrientationEventListener(this) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientation != ORIENTATION_UNKNOWN) {
                    mDeviceOrientationDegrees =
                            ModeConfigBuilder.normalizeOrientation(orientation);
                }
            }
        };
    }

    private void syncAccelerometerRegistration() {
        if (mSensorManager == null || mAccelSensor == null) {
            return;
        }
        boolean want = mIsResumed && mFramingHints && !mShowSettingsScreen;
        if (want && !mAccelRegistered) {
            mTiltFilterInit = false;
            mSensorManager.registerListener(
                    mAccelListener, mAccelSensor, SensorManager.SENSOR_DELAY_UI);
            mAccelRegistered = true;
        } else if (!want && mAccelRegistered) {
            mSensorManager.unregisterListener(mAccelListener);
            mAccelRegistered = false;
            mTiltDegrees = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mIsResumed = true;
        mQuickOpenCamera = readQuickOpenCameraSetting();
        if (mOrientationListener != null && mOrientationListener.canDetectOrientation()) {
            mOrientationListener.enable();
        }
        if (mSensorManager != null && mLightSensor != null) {
            mSensorManager.registerListener(
                    mLightListener, mLightSensor, SensorManager.SENSOR_DELAY_UI);
        }
        syncAccelerometerRegistration();
        if (mSecureSession.syncKeyguardState(isKeyguardLocked())) {
            mLatestThumbnail = null;
            mSessionShotCount = 0;
        }
        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())
                && mSecureSession.latestUri() == null) {
            loadLatestMediaAsync();
        }
        resetScreenOnTimeout();
        refreshStorageEstimateAsync();
        if (hasCameraPermission()) {
            mAutoRequestedPermissions = false;
            publishUiState();
            mServiceLifecycle.consumePendingReopenIfAvailable(mIsResumed, mSurfaceReady);
            if (!mServiceLifecycle.isWaitingForService() && !mShowSettingsScreen) {
                openCameraIfReady();
            }
        } else {
            publishUiState();
            if (!mAutoRequestedPermissions) {
                mAutoRequestedPermissions = true;
                requestCameraPermissions();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        mIsResumed = false;
        mPreviewReady = false;
        cancelCountdown();
        mUiHandler.removeCallbacks(mTimerTicker);
        clearScreenOnTimeout();
        resetCaptureState();
        if (mOrientationListener != null) {
            mOrientationListener.disable();
        }
        if (mSensorManager != null) {
            mSensorManager.unregisterListener(mLightListener);
        }
        syncAccelerometerRegistration();
        if (mIsRecording && mEngine != null) {
            mEngine.stopRecording();
        }
        if (mEngine != null) {
            mEngine.closeSession();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mIsResumed = false;
        mUiHandler.removeCallbacks(mCountdownTicker);
        mUiHandler.removeCallbacks(mTimerTicker);
        mUiHandler.removeCallbacks(mScreenOnTimeout);
        unregisterCameraAvailabilityCallback();
        mServiceLifecycle.reset();
        if (mScreenOffReceiver != null) {
            try {
                unregisterReceiver(mScreenOffReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mScreenOffReceiver = null;
        }
        if (mEngine != null) {
            mEngine.release();
            mEngine = null;
        }
        if (mExtCamCmd != null) {
            mExtCamCmd.release();
            mExtCamCmd = null;
        }
        MediaActionSound sound = mActionSound;
        mActionSound = null;
        if (sound != null) {
            sound.release();
        }
        mIoExecutor.shutdown();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        resetScreenOnTimeout();
    }

    private void resetScreenOnTimeout() {
        mUiHandler.removeCallbacks(mScreenOnTimeout);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!mIsRecording) {
            mUiHandler.postDelayed(mScreenOnTimeout, SCREEN_ON_IDLE_TIMEOUT_MS);
        }
    }

    private void clearScreenOnTimeout() {
        mUiHandler.removeCallbacks(mScreenOnTimeout);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!mShowSettingsScreen
                && (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (mVolumeKeyAction == CameraVolumeKeyAction.Volume) {
                return super.onKeyDown(keyCode, event);
            }
            if (mVolumeKeyAction == CameraVolumeKeyAction.Zoom) {
                if (mMaxZoom > mMinZoom + 0.05f) {
                    float delta = keyCode == KeyEvent.KEYCODE_VOLUME_UP
                            ? VOLUME_ZOOM_STEP : -VOLUME_ZOOM_STEP;
                    onZoomChanged(mZoomRatio + delta);
                }
                return true;
            }
            if (event.getRepeatCount() == 0) {
                onPrimaryAction();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---- CameraUiHost.SurfaceListener ----

    @Override
    public void onSurfaceReady(@NonNull SurfaceView surfaceView) {
        mPreviewView = surfaceView;
        mSurfaceReady = true;
        mServiceLifecycle.consumePendingReopenIfAvailable(mIsResumed, mSurfaceReady);
        if (!mServiceLifecycle.isWaitingForService() && !mShowSettingsScreen) {
            openCameraIfReady();
        }
    }

    @Override
    public void onSurfaceDestroyed() {
        mSurfaceReady = false;
        mPreviewReady = false;
        mPreviewView = null;
        cancelCountdown();
        resetCaptureState();
        if (mEngine != null) {
            mEngine.closeSession();
        }
    }

    // ---- CameraUiCallbacks ----

    @Override
    public void onSelectMode(@NonNull CameraUiMode mode) {
        if (mIsRecording || mIsCapturing) {
            return;
        }
        if (mode != CameraUiMode.Photo && mode != CameraUiMode.Video) {
            return;
        }
        if (mIsImageCaptureIntent && mode.isVideo()) {
            return;
        }
        if (mIsVideoCaptureIntent && !mode.isVideo()) {
            return;
        }
        CameraMode next = mode.isVideo() ? CameraMode.VIDEO : CameraMode.PHOTO;
        if (next == mMode) {
            return;
        }
        cancelCountdown();
        mMode = next;
        mVideoTorchOn = false;
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        resetScreenOnTimeout();
        refreshStorageEstimateAsync();
        publishUiState();
        if (mMode.isVideo && !hasAudioPermission() && !mPromptedAudioPermission) {
            mPromptedAudioPermission = true;
            requestAudioPermission();
        }
        if (!mServiceLifecycle.isWaitingForService()) {
            openCameraIfReady();
        }
    }

    @Override
    public void onFlipCamera() {
        if (mIsRecording || mIsCapturing || !hasRearLens() || !hasFrontLens()) {
            return;
        }
        cancelCountdown();
        mFrontFacing = !mFrontFacing;
        mZoomRatio = 1.0f;
        mVideoTorchOn = false;
        mServiceLifecycle.setActiveCameraFacing(mFrontFacing);
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        resetScreenOnTimeout();
        publishUiState();
        if (!mServiceLifecycle.isWaitingForService()) {
            openCameraIfReady();
        }
    }

    @Override
    public void onCycleFlash() {
        if (!activeHasFlash()) {
            return;
        }
        if (mMode.isVideo) {
            mVideoTorchOn = !mVideoTorchOn;
        } else {
            switch (mPhotoFlashMode) {
                case Off:
                    mPhotoFlashMode = CameraFlashMode.Auto;
                    break;
                case Auto:
                    mPhotoFlashMode = CameraFlashMode.On;
                    break;
                case On:
                default:
                    mPhotoFlashMode = CameraFlashMode.Off;
                    break;
            }
            mPrefs.edit().putString(PREF_FLASH_MODE, sdkFlashModeValue()).apply();
        }
        publishUiState();
        if (mEngine != null) {
            mEngine.setFlashMode(sdkFlashModeValue());
        }
    }

    @Override
    public void onCycleTimer() {
        if (mIsRecording || mMode.isVideo) {
            return;
        }
        cancelCountdown();
        if (mTimerSeconds == 0) {
            mTimerSeconds = 3;
        } else if (mTimerSeconds == 3) {
            mTimerSeconds = 10;
        } else {
            mTimerSeconds = 0;
        }
        mPrefs.edit().putInt(PREF_TIMER_SECONDS, mTimerSeconds).apply();
        publishUiState();
    }

    @Override
    public void onCycleAspectRatio() {
        // Aspect ratio 1:1 is not supported by OplusCameraUnitEngine; control is hidden on device.
    }

    @Override
    public void onZoomChanged(float zoomRatio) {
        if (mMaxZoom <= mMinZoom + 0.05f) {
            return;
        }
        float clamped = ModeConfigBuilder.clampZoom(zoomRatio, mMinZoom, mMaxZoom);
        if (Math.abs(clamped - mZoomRatio) < 0.01f) {
            return;
        }
        mZoomRatio = clamped;
        publishUiState();
        if (mEngine != null && mSurfaceReady && hasCameraPermission()
                && !mServiceLifecycle.isWaitingForService()) {
            mEngine.setZoom(clamped, true);
        }
    }

    @Override
    public void onOpenSettings() {
        if (mIsRecording || mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            return;
        }
        cancelCountdown();
        mQuickOpenCamera = readQuickOpenCameraSetting();
        mShowSettingsScreen = true;
        syncAccelerometerRegistration();
        publishUiState();
    }

    @Override
    public void onCloseSettings() {
        if (!mShowSettingsScreen) {
            return;
        }
        mShowSettingsScreen = false;
        syncAccelerometerRegistration();
        publishUiState();
    }

    @Override
    public void onOpenPhotos() {
        if (mIsRecording) {
            return;
        }
        boolean locked = isKeyguardLocked();
        if (mSecureSession.shouldRestrictToSessionMedia(locked)) {
            return;
        }
        if (mSecureSession.canOpenLatestMedia(locked)) {
            Uri uri = Uri.parse(mSecureSession.latestUri());
            String mime = mSecureSession.latestMimeType();
            if (mime == null) {
                try {
                    mime = getContentResolver().getType(uri);
                } catch (Throwable ignored) {
                }
            }
            if (mime == null) {
                mime = "image/*";
            }
            final String finalMime = mime;
            if (mSecureSession.requiresKeyguardDismissalToOpen(locked)
                    && mKeyguardManager != null) {
                mKeyguardManager.requestDismissKeyguard(
                        this,
                        new KeyguardManager.KeyguardDismissCallback() {
                            @Override
                            public void onDismissSucceeded() {
                                if (!isFinishing() && !isDestroyed()) {
                                    launchPhotosReview(uri, finalMime);
                                }
                            }
                        });
                return;
            }
            launchPhotosReview(uri, finalMime);
        } else {
            launchPhotosApp();
        }
    }

    @Override
    public void onPrimaryAction() {
        if (mEngine == null || !hasCameraPermission() || mServiceLifecycle.isWaitingForService()) {
            return;
        }
        resetScreenOnTimeout();
        if (mMode.isVideo) {
            if (mIsRecording) {
                mEngine.stopRecording();
            } else {
                refreshStorageEstimateAsync();
                if (mStorageEstimate.isFull) {
                    publishUiState();
                    return;
                }
                if (!hasAudioPermission() && !mPromptedAudioPermission) {
                    mPromptedAudioPermission = true;
                    requestAudioPermission();
                    return;
                }
                mServiceLifecycle.clearStatusError();
                mStatusError = mServiceLifecycle.getStatusError();
                publishUiState();
                mEngine.startRecording(mDeviceOrientationDegrees, mExplicitOutputUri);
            }
        } else {
            if (mCountdownRemaining > 0) {
                cancelCountdown();
                return;
            }
            if (mIsCapturing) {
                return;
            }
            if (!mPreviewReady) {
                // Stock CaptureProcessor.O() (CaptureProcessor.java:2038, fn/j.java:994) ignores
                // shutter taps before preview starts without showing an error banner.
                Log.i(TAG, "Ignoring shutter tap before preview started");
                return;
            }
            refreshStorageEstimateAsync();
            if (mStorageEstimate.isFull) {
                publishUiState();
                return;
            }
            if (mTimerSeconds > 0) {
                mCountdownRemaining = mTimerSeconds;
                publishUiState();
                mUiHandler.removeCallbacks(mCountdownTicker);
                mUiHandler.postDelayed(mCountdownTicker, 1000L);
                return;
            }
            takePictureNow();
        }
    }

    private void takePictureNow() {
        if (mEngine == null || !hasCameraPermission() || mServiceLifecycle.isWaitingForService()
                || mIsCapturing || !mPreviewReady) {
            return;
        }
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        mIsCapturing = true;
        publishUiState();
        mEngine.takePicture(mDeviceOrientationDegrees);
    }

    @Override
    public void onToggleRecordingPause() {
        // Video pause/resume is not supported by OplusCameraUnitEngine; control is hidden on device.
    }

    @Override
    public void onTakeVideoSnapshot() {
        // Still capture during recording is not supported by OplusCameraUnitEngine; control is hidden on device.
    }

    @Override
    public void onRequestPermission() {
        requestCameraPermissions();
    }

    @Override
    public void onClose() {
        if (mShowSettingsScreen) {
            onCloseSettings();
            return;
        }
        if (mIsRecording && mEngine != null) {
            mFinishAfterStopRecording = true;
            mEngine.stopRecording();
            return;
        }
        finish();
    }

    @Override
    public void onTapToFocus(float normalizedX, float normalizedY) {
        if (mEngine != null && hasCameraPermission() && !mServiceLifecycle.isWaitingForService()) {
            mEngine.triggerAutoFocus(normalizedX, normalizedY);
        }
    }

    // ---- CameraSettings callbacks ----

    @Override
    public void onSetGridLines(boolean enabled) {
        mGridLines = enabled;
        mPrefs.edit().putBoolean(PREF_GRID_LINES, enabled).apply();
        publishUiState();
    }

    @Override
    public void onSetFramingHints(boolean enabled) {
        mFramingHints = enabled;
        if (!enabled) {
            mTiltDegrees = null;
        }
        mPrefs.edit().putBoolean(PREF_FRAMING_HINTS, enabled).apply();
        syncAccelerometerRegistration();
        publishUiState();
    }

    @Override
    public void onSetMirrorFront(boolean enabled) {
        // Not supported by OplusCameraUnitEngine; row is hidden on device.
    }

    @Override
    public void onSetUltraHdr(boolean enabled) {
        // Not toggleable in OplusCameraUnitEngine (OplusCameraUnitEngine.java:1829-1834); hidden on device.
    }

    @Override
    public void onCycleVideoResolution() {
        mVideo4k = !mVideo4k;
        mPrefs.edit().putBoolean(PREF_VIDEO_4K, mVideo4k).apply();
        publishUiState();
    }

    @Override
    public void onCycleVideoFrameRate() {
        mVideoFps = (mVideoFps == 30) ? 60 : 30;
        mPrefs.edit().putInt(PREF_VIDEO_FPS, mVideoFps).apply();
        publishUiState();
    }

    @Override
    public void onSetStabilization(boolean enabled) {
        mStabilization = enabled;
        mPrefs.edit().putBoolean(PREF_VIDEO_STABILIZATION, enabled).apply();
        publishUiState();
    }

    @Override
    public void onSetSpeechEnhancement(boolean enabled) {
        // Not supported by OplusCameraUnitEngine; row is hidden on device.
    }

    @Override
    public void onSetSaveLocation(boolean enabled) {
        // Not supported by OplusCameraUnitEngine; row is hidden on device.
    }

    @Override
    public void onSetCameraSounds(boolean enabled) {
        mCameraSounds = enabled;
        mPrefs.edit().putBoolean(PREF_CAMERA_SOUNDS, enabled).apply();
        publishUiState();
    }

    @Override
    public void onCycleVolumeKeys() {
        mVolumeKeyAction = mVolumeKeyAction.next();
        mPrefs.edit().putString(PREF_VOLUME_KEYS, mVolumeKeyAction.getLabel()).apply();
        publishUiState();
    }

    @Override
    public void onSetQuickOpenCamera(boolean enabled) {
        writeQuickOpenCameraSetting(enabled);
        publishUiState();
    }

    // ---- Permissions & Session Management ----

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_PERMISSIONS);
    }

    private void requestCameraPermissions() {
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            publishUiState();
            if (hasCameraPermission() && !mServiceLifecycle.isWaitingForService()
                    && !mShowSettingsScreen) {
                openCameraIfReady();
            }
        }
    }

    private void openCameraIfReady() {
        if (!mSurfaceReady || mPreviewView == null || !hasCameraPermission() || mEngine == null) {
            return;
        }
        mPreviewReady = false;
        resetCaptureState();
        mServiceLifecycle.setActiveCameraFacing(mFrontFacing);
        int displayRot = getDisplay() != null ? getDisplay().getRotation() * 90 : 0;
        CameraEngine.SessionRequest req = new CameraEngine.SessionRequest(
                mMode,
                mFrontFacing,
                false /* proUltraWide */,
                mZoomRatio,
                sdkFlashModeValue(),
                mHdrMode,
                ModeConfigBuilder.DEFAULT_BLUR_INDEX,
                mVideoFps,
                mVideo4k,
                mStabilization,
                mAmbientLux,
                displayRot,
                mDeviceOrientationDegrees,
                CameraEngine.ProSettings.auto(),
                mPreviewView);
        mEngine.openSession(req);
    }

    // ---- Storage & UI State ----

    private void refreshStorageEstimateAsync() {
        final boolean videoMode = mMode.isVideo;
        executeIo(() -> {
            long availableBytes = queryAvailableStorageBytes();
            CameraStorageEstimator.StorageEstimate est = videoMode
                    ? CameraStorageEstimator.estimateVideo(availableBytes)
                    : CameraStorageEstimator.estimatePhoto(availableBytes);
            mUiHandler.post(() -> {
                if (isFinishing() || isDestroyed() || mMode.isVideo != videoMode) {
                    return;
                }
                if (mStorageEstimate.isFull != est.isFull
                        || !mStorageEstimate.counterText.equals(est.counterText)) {
                    mStorageEstimate = est;
                    publishUiState();
                } else {
                    mStorageEstimate = est;
                }
            });
        });
    }

    private long queryAvailableStorageBytes() {
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getPath());
            return stat.getAvailableBytes();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to query external storage StatFs", e);
        }
        try {
            StatFs stat = new StatFs(getFilesDir().getPath());
            return stat.getAvailableBytes();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to query app storage StatFs; hiding storage counter", e);
        }
        return CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES;
    }

    private List<CameraUiMode> supportedModes() {
        if (mIsImageCaptureIntent) {
            return Collections.singletonList(CameraUiMode.Photo);
        }
        if (mIsVideoCaptureIntent) {
            return Collections.singletonList(CameraUiMode.Video);
        }
        return Arrays.asList(CameraUiMode.Photo, CameraUiMode.Video);
    }

    private String effectiveRecordingFormatLabel() {
        boolean effective4k = mVideo4k && !mFrontFacing && !mStabilization;
        return (effective4k ? "4K" : "1080p") + " · " + mVideoFps + " fps";
    }

    private String effectiveRecordingStatusLabel() {
        return mStabilization ? "Super stabilization on" : "Stabilization on";
    }

    private void publishUiState() {
        boolean locked = mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked());
        boolean externalCapture = mIsImageCaptureIntent || mIsVideoCaptureIntent;
        CameraSettingsState settings = new CameraSettingsState(
                mGridLines,
                mFramingHints,
                false /* mirrorFront */,
                "4:3" /* aspectRatio */,
                "50 MP" /* photoResolution */,
                "JPEG" /* photoFormat */,
                false /* ultraHdr */,
                mVideo4k,
                mVideoFps,
                mStabilization,
                false /* speechEnhancement */,
                false /* saveLocation */,
                mCameraSounds,
                mVolumeKeyAction,
                mQuickOpenCamera);
        CameraCapabilities capabilities = new CameraCapabilities(
                false /* aspectRatio */,
                false /* recordingPause */,
                false /* videoSnapshot */,
                false /* mirrorFront */,
                false /* photoResolution */,
                false /* photoFormat */,
                false /* ultraHdr */,
                false /* speechEnhancement */,
                false /* saveLocation */,
                mQuickOpenCameraSupported);

        mUiStateHolder.update(
                new CameraUiState(
                        mMode.isVideo ? CameraUiMode.Video : CameraUiMode.Photo,
                        supportedModes(),
                        mFrontFacing,
                        hasRearLens() && hasFrontLens(),
                        activeHasFlash(),
                        uiFlashMode(),
                        mTimerSeconds,
                        mCountdownRemaining,
                        mZoomRatio,
                        mMinZoom,
                        mMaxZoom,
                        mIsRecording,
                        false /* isRecordingPaused */,
                        mRecordingElapsedSeconds,
                        0 /* recordingStillsCount */,
                        effectiveRecordingFormatLabel(),
                        effectiveRecordingStatusLabel(),
                        mSessionShotCount,
                        locked ? null : mLatestThumbnail,
                        !externalCapture,
                        mShowSettingsScreen,
                        !externalCapture,
                        settings,
                        capabilities,
                        locked,
                        mStorageEstimate.isFull,
                        mIsCapturing,
                        !hasCameraPermission(),
                        mStatusError,
                        mTiltDegrees,
                        mFlashOverlaySeq,
                        null /* initialFocusXdp */,
                        null /* initialFocusYdp */,
                        null /* zoomScaleWidthDp */));
    }

    // ---- MediaStore & Photos handoff ----

    private void executeIo(Runnable task) {
        if (mIoExecutor.isShutdown()) {
            return;
        }
        try {
            mIoExecutor.execute(task);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void loadLatestMediaAsync() {
        if (mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            return;
        }
        executeIo(() -> {
            Uri uri = MediaStoreSaver.queryLatestImageUri(this);
            if (uri == null) {
                return;
            }
            String mime = null;
            Bitmap thumb = null;
            try {
                mime = getContentResolver().getType(uri);
            } catch (Throwable ignored) {
            }
            try {
                thumb = getContentResolver().loadThumbnail(
                        uri, new Size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX), null);
            } catch (Throwable ignored) {
            }
            final String resolvedMime = mime;
            final Bitmap resolvedThumb = thumb;
            mUiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (mSecureSession.onExistingGalleryLoaded(
                        uri.toString(), resolvedMime, isKeyguardLocked())
                        && resolvedThumb != null
                        && mLatestThumbnail == null) {
                    mLatestThumbnail = resolvedThumb;
                    publishUiState();
                }
            });
        });
    }

    private void launchPhotosReview(Uri uri, String mimeType) {
        Intent review = new Intent(ACTION_REVIEW);
        review.setPackage(RAMS_PHOTOS_PACKAGE);
        review.setDataAndType(uri, mimeType);
        review.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(review);
            return;
        } catch (Throwable ignored) {
        }

        Intent anyReview = new Intent(ACTION_REVIEW);
        anyReview.setDataAndType(uri, mimeType);
        anyReview.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(anyReview);
            return;
        } catch (Throwable ignored) {
        }

        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mimeType);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        } catch (Throwable t) {
            Log.w(TAG, "No Photos app available to open media", t);
        }
    }

    private void launchPhotosApp() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(RAMS_PHOTOS_PACKAGE);
            if (launch != null) {
                startActivity(launch);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            Intent gallery = new Intent(Intent.ACTION_MAIN);
            gallery.addCategory(Intent.CATEGORY_APP_GALLERY);
            startActivity(gallery);
        } catch (Throwable t) {
            Log.w(TAG, "No Photos app available to open", t);
        }
    }

    // ---- CameraEngine.Listener callbacks ----

    @Override
    public void onLensesDetected(List<CameraLens.DetectedLens> detected) {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            boolean prevFront = mFrontFacing;
            mDetectedLenses = Collections.unmodifiableList(new ArrayList<>(detected));
            if (mFrontFacing && !hasFrontLens() && hasRearLens()) {
                mFrontFacing = false;
            } else if (!mFrontFacing && !hasRearLens() && hasFrontLens()) {
                mFrontFacing = true;
            }
            if (!activeHasFlash()) {
                mVideoTorchOn = false;
            }
            mServiceLifecycle.setActiveCameraFacing(mFrontFacing);
            publishUiState();
            if (prevFront != mFrontFacing && !mServiceLifecycle.isWaitingForService()
                    && !mShowSettingsScreen) {
                openCameraIfReady();
            }
        });
    }

    @Override
    public void onPreviewStarted(int expectedOpMode, float minZoom, float maxZoom) {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            mPreviewReady = true;
            mMinZoom = minZoom;
            mMaxZoom = maxZoom;
            mZoomRatio = ModeConfigBuilder.clampZoom(mZoomRatio, minZoom, maxZoom);
            mServiceLifecycle.onPreviewStarted();
            mStatusError = mServiceLifecycle.getStatusError();
            publishUiState();
        });
    }

    @Override
    public void onHdrSceneDetected(boolean hdrActive) {
        // APS HDR runs silently in Photo mode.
    }

    @Override
    public void onCaptureStarted() {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            playActionSound(MediaActionSound.SHUTTER_CLICK);
            mFlashOverlaySeq++;
            publishUiState();
        });
    }

    @Override
    public void onCaptureRejectedNotReady() {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            resetCaptureState();
        });
    }

    @Override
    public void onCaptureMovedToBackground() {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            // ACTION_IMAGE_CAPTURE returns exactly one photo and finishes when it is saved, so
            // its shutter stays locked until then.
            if (!mIsImageCaptureIntent) {
                resetCaptureState();
            }
        });
    }

    @Override
    public void onPhotoCaptured(byte[] jpegBytes, int orientationDegrees, boolean foreground) {
        final Uri outputUri = mExplicitOutputUri;
        final boolean imageCaptureIntent = mIsImageCaptureIntent;
        executeIo(() -> {
            Uri saved = MediaStoreSaver.saveJpeg(this, jpegBytes, outputUri);
            Bitmap thumb = MediaStoreSaver.decodeThumbnail(
                    jpegBytes, orientationDegrees, THUMBNAIL_SIZE_PX);
            mUiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                // A capture that moved to the background must not end a newer one in progress.
                if (foreground || imageCaptureIntent) {
                    resetCaptureState();
                }
                refreshStorageEstimateAsync();
                if (saved != null) {
                    mSecureSession.onMediaCaptured(
                            saved.toString(), "image/jpeg", isKeyguardLocked());
                    mSessionShotCount++;
                    if (thumb != null) {
                        mLatestThumbnail = thumb;
                    }
                    mServiceLifecycle.clearStatusError();
                    mStatusError = mServiceLifecycle.getStatusError();
                    publishUiState();
                    if (imageCaptureIntent) {
                        Intent res = new Intent();
                        if (outputUri == null && thumb != null) {
                            res.putExtra("data", thumb);
                        }
                        setResult(Activity.RESULT_OK, res);
                        finish();
                    }
                } else {
                    Log.e(TAG, "MediaStoreSaver.saveJpeg returned null");
                    mStatusError = mServiceLifecycle.onCaptureError(
                            CameraServiceLifecycle.ERROR_NONE, "Could not save photo");
                    publishUiState();
                }
            });
        });
    }

    @Override
    public void onCaptureError(int errorCode, String message) {
        Log.e(TAG, "Capture error (code=" + errorCode + "): " + message);
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            mStatusError = mServiceLifecycle.onCaptureError(errorCode, message);
            resetCaptureState();
        });
    }

    @Override
    public void onRecordingStarted() {
        mUiHandler.post(() -> {
            playActionSound(MediaActionSound.START_VIDEO_RECORDING);
            mIsRecording = true;
            mFinishAfterStopRecording = false;
            mRecordingStartElapsedMs = SystemClock.elapsedRealtime();
            mRecordingElapsedSeconds = 0L;
            mServiceLifecycle.clearStatusError();
            mStatusError = mServiceLifecycle.getStatusError();
            resetScreenOnTimeout();
            refreshStorageEstimateAsync();
            publishUiState();
            mUiHandler.postDelayed(mTimerTicker, 500L);
        });
    }

    @Override
    public void onRecordingStopped(Uri savedVideoUri) {
        mUiHandler.post(() -> {
            mUiHandler.removeCallbacks(mTimerTicker);
            if (isFinishing() || isDestroyed()) {
                return;
            }
            playActionSound(MediaActionSound.STOP_VIDEO_RECORDING);
            mIsRecording = false;
            mRecordingElapsedSeconds = 0L;
            resetScreenOnTimeout();
            refreshStorageEstimateAsync();
            if (savedVideoUri != null) {
                mSecureSession.onMediaCaptured(
                        savedVideoUri.toString(), "video/mp4", isKeyguardLocked());
                mSessionShotCount++;
                loadVideoThumbnailAsync(savedVideoUri);
                if (mIsVideoCaptureIntent) {
                    Intent res = new Intent();
                    res.setData(savedVideoUri);
                    setResult(Activity.RESULT_OK, res);
                    finish();
                    return;
                }
            }
            publishUiState();
            if (mFinishAfterStopRecording) {
                mFinishAfterStopRecording = false;
                finish();
            }
        });
    }

    private void loadVideoThumbnailAsync(Uri videoUri) {
        executeIo(() -> {
            Bitmap thumb = null;
            try {
                thumb = getContentResolver().loadThumbnail(
                        videoUri, new Size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX), null);
            } catch (Throwable ignored) {
            }
            if (thumb != null) {
                final Bitmap resolved = thumb;
                mUiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        mLatestThumbnail = resolved;
                        publishUiState();
                    }
                });
            }
        });
    }

    @Override
    public void onSessionError(int errorCode, String message, boolean serviceRestarted) {
        Log.e(TAG, "SDK session error (code=" + errorCode
                + ", serviceRestarted=" + serviceRestarted + "): " + message);
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            cancelCountdown();
            mUiHandler.removeCallbacks(mTimerTicker);
            mPreviewReady = false;
            mIsRecording = false;
            mRecordingElapsedSeconds = 0L;
            mStatusError = mServiceLifecycle.onSessionError(errorCode, message, serviceRestarted);
            resetCaptureState();
        });
    }
}
