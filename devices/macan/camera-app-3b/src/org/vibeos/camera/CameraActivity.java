// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.Manifest;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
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
import org.vibeos.camera.ui.CameraCaptureMode;
import org.vibeos.camera.ui.CameraLensOption;
import org.vibeos.camera.ui.CameraLightState;
import org.vibeos.camera.ui.CameraUiCallbacks;
import org.vibeos.camera.ui.CameraUiHost;
import org.vibeos.camera.ui.CameraUiState;
import org.vibeos.camera.ui.CameraUiStateHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * RamsOS Compose Camera activity for OnePlus 15R (macan).
 *
 * <p>Preserves package identity {@code com.oplus.camera} and runs exclusively on stock
 * {@code com.oplus.camera.unit.sdk.jar}, {@code camera.oemlayer.uilayer.so}, and VibeOS
 * cameraserver for full T3 APS processing across Main, Wide, and Front lenses.
 */
public class CameraActivity extends ComponentActivity
        implements CameraEngine.Listener, CameraUiCallbacks, CameraUiHost.SurfaceListener {

    private static final String TAG = "VibeOSCamera";
    private static final int REQ_PERMISSIONS = 1001;
    private static final long SCREEN_ON_IDLE_TIMEOUT_MS = 2L * 60L * 1000L;
    private static final String ACTION_REVIEW = "com.android.camera.action.REVIEW";
    private static final String RAMS_PHOTOS_PACKAGE = "org.vibeos.photos";

    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mIoExecutor = Executors.newSingleThreadExecutor();
    private final CameraUiStateHolder mUiStateHolder = new CameraUiStateHolder();
    private final CameraServiceLifecycle mServiceLifecycle = new CameraServiceLifecycle();

    private CameraManager mCameraManager;
    private boolean mAvailabilityRegistered = false;
    private ExtCamCmdDispatcher mExtCamCmd;
    private CameraEngine mEngine;

    private SurfaceView mPreviewView;
    private boolean mSurfaceReady = false;
    private boolean mPreviewReady = false;
    private boolean mIsResumed = false;

    private CameraMode mMode = CameraMode.PHOTO;
    private List<CameraLensOption> mLenses = Collections.emptyList();
    private CameraLens mPreferredLens = CameraLens.MAIN;
    private int mSelectedLensIndex = 0;
    private float mZoomRatio = 1.0f;
    private float mMinZoom = 1.0f;
    private float mMaxZoom = 1.0f;
    private String mFlashMode = ModeConfigBuilder.VALUE_OFF;
    private final String mHdrMode = ModeConfigBuilder.VALUE_AUTO;

    private boolean mIsCapturing = false;
    private boolean mIsRecording = false;
    private boolean mFinishAfterStopRecording = false;
    private boolean mAutoRequestedPermissions = false;
    private boolean mPromptedAudioPermission = false;
    private long mRecordingStartElapsedMs = 0L;
    private long mRecordingElapsedSeconds = 0L;
    private String mStatusError = null;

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

    protected boolean isSecureCameraActivity() {
        return false;
    }

    private boolean isKeyguardLocked() {
        return mKeyguardManager != null && mKeyguardManager.isKeyguardLocked();
    }

    private CameraLensOption currentLens() {
        if (mLenses.isEmpty()) {
            return null;
        }
        int idx = Math.max(0, Math.min(mSelectedLensIndex, mLenses.size() - 1));
        return mLenses.get(idx);
    }

    private boolean activeFrontFacing() {
        CameraLensOption lens = currentLens();
        return lens != null ? lens.getLens().frontFacing : (mPreferredLens == CameraLens.FRONT);
    }

    private float activeZoomRatio() {
        CameraLensOption lens = currentLens();
        return lens != null ? lens.getZoomRatio() : 1.0f;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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
        mSelectedLensIndex = resolvePreferredLensIndex();
        mZoomRatio = activeZoomRatio();
        mServiceLifecycle.setActiveCameraFacing(activeFrontFacing());

        setupSensors();
        refreshStorageEstimateAsync();
        publishUiState();

        CameraUiHost.attach(this, mUiStateHolder, this, this);

        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            loadLatestMediaAsync();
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
        resetCaptureState();
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        mFinishAfterStopRecording = false;
        parseLaunchIntent(intent);
        mServiceLifecycle.setActiveCameraFacing(activeFrontFacing());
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
        mPreferredLens = CameraLens.MAIN;
        mSelectedLensIndex = 0;
        mFlashMode = ModeConfigBuilder.VALUE_OFF;

        String action = intent != null ? intent.getAction() : null;
        mSecureSession.onLaunchIntent(action, isSecureCameraActivity(), isKeyguardLocked());
        if (intent == null) {
            mZoomRatio = activeZoomRatio();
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
            mPreferredLens = CameraLens.FRONT;
        }
        mSelectedLensIndex = resolvePreferredLensIndex();
        mZoomRatio = activeZoomRatio();
    }

    private int resolvePreferredLensIndex() {
        List<CameraLens> raw = new ArrayList<>(mLenses.size());
        for (CameraLensOption opt : mLenses) {
            raw.add(opt.getLens());
        }
        return CameraLens.selectLensIndex(raw, mPreferredLens);
    }

    private void updateScreenOffReceiver() {
        if (mSecureSession.isSecureIntent()) {
            if (mScreenOffReceiver == null) {
                mScreenOffReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                            mSecureSession.clearSessionMedia();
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

    private void setupSensors() {
        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (mSensorManager != null) {
            mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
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

    @Override
    protected void onResume() {
        super.onResume();
        mIsResumed = true;
        if (mOrientationListener != null && mOrientationListener.canDetectOrientation()) {
            mOrientationListener.enable();
        }
        if (mSensorManager != null && mLightSensor != null) {
            mSensorManager.registerListener(
                    mLightListener, mLightSensor, SensorManager.SENSOR_DELAY_UI);
        }
        mSecureSession.syncKeyguardState(isKeyguardLocked());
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
            if (!mServiceLifecycle.isWaitingForService()) {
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
        mUiHandler.removeCallbacks(mTimerTicker);
        clearScreenOnTimeout();
        resetCaptureState();
        if (mOrientationListener != null) {
            mOrientationListener.disable();
        }
        if (mSensorManager != null) {
            mSensorManager.unregisterListener(mLightListener);
        }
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
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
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
        if (!mServiceLifecycle.isWaitingForService()) {
            openCameraIfReady();
        }
    }

    @Override
    public void onSurfaceDestroyed() {
        mSurfaceReady = false;
        mPreviewReady = false;
        mPreviewView = null;
        resetCaptureState();
        if (mEngine != null) {
            mEngine.closeSession();
        }
    }

    // ---- CameraUiCallbacks ----

    @Override
    public void onSelectMode(boolean video) {
        if (mIsRecording || mIsCapturing) {
            return;
        }
        if (mIsImageCaptureIntent && video) {
            return;
        }
        if (mIsVideoCaptureIntent && !video) {
            return;
        }
        CameraMode next = video ? CameraMode.VIDEO : CameraMode.PHOTO;
        if (next == mMode) {
            return;
        }
        mMode = next;
        mFlashMode = ModeConfigBuilder.VALUE_OFF;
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
    public void onSelectLens(int index) {
        if (mIsRecording || mIsCapturing || index < 0 || index >= mLenses.size()) {
            return;
        }
        if (index == mSelectedLensIndex) {
            return;
        }
        CameraLensOption prev = currentLens();
        mSelectedLensIndex = index;
        CameraLensOption next = currentLens();
        if (next == null) {
            return;
        }
        mPreferredLens = next.getLens();
        mServiceLifecycle.setActiveCameraFacing(next.getLens().frontFacing);
        mServiceLifecycle.clearStatusError();
        mStatusError = mServiceLifecycle.getStatusError();
        resetScreenOnTimeout();

        if (!next.getHasLight()) {
            mFlashMode = ModeConfigBuilder.VALUE_OFF;
        }
        mZoomRatio = next.getZoomRatio();
        publishUiState();

        if (mServiceLifecycle.isWaitingForService()) {
            return;
        }

        boolean mustReopen = CameraLens.shouldReopenOnLensChange(
                prev != null ? prev.getLens() : null,
                next.getLens(),
                next.getZoomRatio(),
                mMinZoom,
                mMaxZoom);
        if (!mustReopen
                && mEngine != null
                && mSurfaceReady
                && hasCameraPermission()) {
            float clamped = Math.max(mMinZoom, Math.min(mMaxZoom, mZoomRatio));
            mEngine.notifyZoomGesture(ExtCamCmdNative.UI_EVENT_TAPZOOM_DOWN, clamped);
            mEngine.setZoom(clamped, false);
            mEngine.notifyZoomGesture(ExtCamCmdNative.UI_EVENT_TAPZOOM_UP, clamped);
        } else {
            openCameraIfReady();
        }
    }

    @Override
    public void onToggleLight() {
        CameraLensOption lens = currentLens();
        if (lens == null || !lens.getHasLight()) {
            return;
        }
        // Strictly On or Off, never Auto: the person decides, not the camera.
        if (mMode.isVideo) {
            mFlashMode = ModeConfigBuilder.VALUE_FLASH_TORCH.equals(mFlashMode)
                    ? ModeConfigBuilder.VALUE_OFF
                    : ModeConfigBuilder.VALUE_FLASH_TORCH;
        } else {
            mFlashMode = ModeConfigBuilder.VALUE_ON.equals(mFlashMode)
                    ? ModeConfigBuilder.VALUE_OFF
                    : ModeConfigBuilder.VALUE_ON;
        }
        publishUiState();
        if (mEngine != null) {
            mEngine.setFlashMode(mFlashMode);
        }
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
            mServiceLifecycle.clearStatusError();
            mStatusError = mServiceLifecycle.getStatusError();
            mIsCapturing = true;
            publishUiState();
            mEngine.takePicture(mDeviceOrientationDegrees);
        }
    }

    @Override
    public void onRequestPermission() {
        requestCameraPermissions();
    }

    @Override
    public void onClose() {
        if (mIsRecording && mEngine != null) {
            // "Close stops the recording and keeps it."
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
            if (hasCameraPermission() && !mServiceLifecycle.isWaitingForService()) {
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
        CameraLensOption lens = currentLens();
        boolean frontFacing = activeFrontFacing();
        boolean proUltraWide = lens != null && lens.getLens() == CameraLens.WIDE;
        float zoomRatio = activeZoomRatio();
        boolean hasLight = lens != null && lens.getHasLight();
        mServiceLifecycle.setActiveCameraFacing(frontFacing);
        int displayRot = getDisplay() != null ? getDisplay().getRotation() * 90 : 0;
        CameraEngine.SessionRequest req = new CameraEngine.SessionRequest(
                mMode,
                frontFacing,
                proUltraWide,
                zoomRatio,
                hasLight ? mFlashMode : ModeConfigBuilder.VALUE_OFF,
                mHdrMode,
                ModeConfigBuilder.DEFAULT_BLUR_INDEX,
                30 /* videoFps */,
                false /* video4k */,
                false /* superEisEnabled */,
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

    private CameraLightState currentLightState() {
        CameraLensOption lens = currentLens();
        if (lens == null || !lens.getHasLight()) {
            return CameraLightState.None;
        }
        boolean isOn = mMode.isVideo
                ? ModeConfigBuilder.VALUE_FLASH_TORCH.equals(mFlashMode)
                : ModeConfigBuilder.VALUE_ON.equals(mFlashMode);
        return isOn ? CameraLightState.On : CameraLightState.Off;
    }

    private void publishUiState() {
        boolean locked = mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked());
        boolean externalCapture = mIsImageCaptureIntent || mIsVideoCaptureIntent;
        mUiStateHolder.update(
                new CameraUiState(
                        mMode.isVideo ? CameraCaptureMode.Video : CameraCaptureMode.Photo,
                        mLenses,
                        mSelectedLensIndex,
                        currentLightState(),
                        mIsRecording,
                        mRecordingElapsedSeconds,
                        locked,
                        mStorageEstimate.counterText,
                        mStorageEstimate.isFull,
                        mIsCapturing,
                        !externalCapture,
                        !externalCapture,
                        !hasCameraPermission(),
                        mStatusError));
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
            try {
                mime = getContentResolver().getType(uri);
            } catch (Throwable ignored) {
            }
            final String resolvedMime = mime;
            mUiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                mSecureSession.onExistingGalleryLoaded(
                        uri.toString(), resolvedMime, isKeyguardLocked());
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
            boolean prevFront = activeFrontFacing();
            List<CameraLensOption> options = new ArrayList<>(detected.size());
            for (CameraLens.DetectedLens d : detected) {
                options.add(new CameraLensOption(d.lens, d.lens.label, d.hasLight, d.zoomRatio));
            }
            mLenses = Collections.unmodifiableList(options);
            mSelectedLensIndex = resolvePreferredLensIndex();
            CameraLensOption selected = currentLens();
            if (selected != null && !selected.getHasLight()) {
                mFlashMode = ModeConfigBuilder.VALUE_OFF;
            }
            mZoomRatio = activeZoomRatio();
            boolean nowFront = activeFrontFacing();
            mServiceLifecycle.setActiveCameraFacing(nowFront);
            publishUiState();
            if (prevFront != nowFront && !mServiceLifecycle.isWaitingForService()) {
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
            mServiceLifecycle.onPreviewStarted();
            mStatusError = mServiceLifecycle.getStatusError();
            publishUiState();
        });
    }

    @Override
    public void onHdrSceneDetected(boolean hdrActive) {
        // Nothing is drawn over the viewfinder; APS HDR runs silently in Photo mode.
    }

    @Override
    public void onCaptureStarted() {
        // Capture feedback is haptic; nothing flashes over the viewfinder.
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
            Bitmap thumb = imageCaptureIntent && outputUri == null
                    ? MediaStoreSaver.decodeThumbnail(jpegBytes, orientationDegrees, 144)
                    : null;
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
            mIsRecording = false;
            mRecordingElapsedSeconds = 0L;
            resetScreenOnTimeout();
            refreshStorageEstimateAsync();
            if (savedVideoUri != null) {
                mSecureSession.onMediaCaptured(
                        savedVideoUri.toString(), "video/mp4", isKeyguardLocked());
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

    @Override
    public void onSessionError(int errorCode, String message, boolean serviceRestarted) {
        Log.e(TAG, "SDK session error (code=" + errorCode
                + ", serviceRestarted=" + serviceRestarted + "): " + message);
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            mUiHandler.removeCallbacks(mTimerTicker);
            mPreviewReady = false;
            mIsRecording = false;
            mRecordingElapsedSeconds = 0L;
            mStatusError = mServiceLifecycle.onSessionError(errorCode, message, serviceRestarted);
            resetCaptureState();
        });
    }
}
