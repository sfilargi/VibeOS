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
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.oplus.camera.R;

import org.vibeos.camera.core.CameraMode;
import org.vibeos.camera.core.ExtCamCmdProtocol;
import org.vibeos.camera.core.ModeConfigBuilder;
import org.vibeos.camera.core.SecureSessionPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Clean-room Material 3 VibeOS Camera activity for OnePlus 15R (macan).
 *
 * <p>Runs under package identity {@code com.oplus.camera} so stock
 * {@code com.oplus.camera.unit.sdk.jar}, {@code camera.oemlayer.v2.so}, and VibeOS
 * cameraserver enable full T3 APS processing (TurboHDR, MFNR, AINR, AI-SR, UltraHDR,
 * Night, Portrait bokeh, Pro, and Video op modes). Automatically degrades to plain
 * Camera2 if the SDK fails.
 */
public class CameraActivity extends AppCompatActivity implements CameraEngine.Listener {
    private static final String TAG = "VibeOSCamera";
    private static final int REQ_PERMISSIONS = 1001;

    private static final int[] PRO_ISO_STEPS = {50, 100, 200, 400, 800, 1600, 3200};
    private static final long[] PRO_SHUTTER_NS = {
        1_000_000L,      // 1/1000s
        4_000_000L,      // 1/250s
        16_666_667L,     // 1/60s
        33_333_333L,     // 1/30s
        125_000_000L,    // 1/8s
        500_000_000L,    // 1/2s
        2_000_000_000L,  // 2s
    };
    private static final String[] PRO_SHUTTER_LABELS = {
        "1/1000", "1/250", "1/60", "1/30", "1/8", "1/2", "2s"
    };

    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mIoExecutor = Executors.newSingleThreadExecutor();

    private ExtCamCmdDispatcher mExtCamCmd;
    private CameraEngine mEngine;
    private boolean mForcedFallback = false;

    private SurfaceView mPreviewView;
    private FocusRingView mFocusRing;
    private View mShutterFlashOverlay;
    private View mPermissionOverlay;
    private MaterialButton mGrantPermButton;

    private TextView mStatusBadge;
    private TextView mRecordingTimer;
    private TextView mHdrBadge;
    private ImageButton mFlashButton;
    private MaterialButton mHdrButton;
    private LinearLayout mVideoOptionsBar;
    private Chip mChipResolution;
    private Chip mChipFps;
    private Chip mChipSuperEis;

    private LinearLayout mZoomBar;
    private LinearLayout mBokehBar;
    private SeekBar mBokehSeekBar;
    private TextView mBokehLabel;
    private LinearLayout mProBar;
    private SeekBar mProIsoSeek;
    private SeekBar mProShutterSeek;
    private SeekBar mProEvSeek;
    private TextView mProIsoLabel;
    private TextView mProShutterLabel;
    private TextView mProEvLabel;
    private MaterialButton mProAutoButton;

    private LinearLayout mModeStrip;
    private ImageView mGalleryThumb;
    private ImageButton mShutterButton;
    private ImageButton mSwitchCameraButton;

    private CameraMode mMode = CameraMode.PHOTO;
    private boolean mFrontFacing = false;
    private boolean mProUltraWide = false;
    private float mZoomRatio = 1.0f;
    private float mMinZoom = 0.6f;
    private float mMaxZoom = 10.0f;
    private String mFlashMode = ModeConfigBuilder.VALUE_OFF;
    private String mHdrMode = ModeConfigBuilder.VALUE_AUTO;
    private int mPortraitBlurIndex = ModeConfigBuilder.DEFAULT_BLUR_INDEX;
    private int mVideoFps = 30;
    private boolean mVideo4k = false;
    private boolean mSuperEis = false;
    private boolean mProManualExposure = false;
    private int mProIsoIndex = 2;
    private int mProShutterIndex = 2;
    private int mProEvCompensation = 0;

    private boolean mSurfaceReady = false;
    private boolean mIsCapturing = false;
    private boolean mIsRecording = false;
    private boolean mAutoRequestedPermissions = false;
    private long mRecordingStartElapsedMs = 0L;

    private final SecureSessionPolicy mSecureSession = new SecureSessionPolicy();
    private KeyguardManager mKeyguardManager;
    private BroadcastReceiver mScreenOffReceiver;

    private boolean mIsImageCaptureIntent = false;
    private boolean mIsVideoCaptureIntent = false;
    private Uri mExplicitOutputUri;

    private int mDeviceOrientationDegrees = 0;
    private float mAmbientLux = -1f;
    private OrientationEventListener mOrientationListener;
    private SensorManager mSensorManager;
    private Sensor mLightSensor;
    private ScaleGestureDetector mScaleDetector;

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

    private final Runnable mTimerTicker = new Runnable() {
        @Override
        public void run() {
            if (!mIsRecording) {
                return;
            }
            long sec = Math.max(0L, (SystemClock.elapsedRealtime() - mRecordingStartElapsedMs) / 1000L);
            mRecordingTimer.setText(String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60));
            mUiHandler.postDelayed(this, 500L);
        }
    };

    protected boolean isSecureCameraActivity() {
        return false;
    }

    private boolean isKeyguardLocked() {
        return mKeyguardManager != null && mKeyguardManager.isKeyguardLocked();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mKeyguardManager = getSystemService(KeyguardManager.class);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        parseLaunchIntent(getIntent());
        setShowWhenLocked(mSecureSession.isSecureIntent());
        updateScreenOffReceiver();
        setContentView(R.layout.activity_camera);

        mExtCamCmd = new ExtCamCmdDispatcher(this);
        mExtCamCmd.sendPreOpen(
                (mIsImageCaptureIntent || mIsVideoCaptureIntent)
                        ? ExtCamCmdProtocol.PRE_OPEN_PASS_MODE
                        : ExtCamCmdProtocol.PRE_OPEN_DEFAULT_MODE);
        mExtCamCmd.sendIoPriority();

        mEngine = CameraEngineFactory.createPreferred(this, mExtCamCmd, this);

        bindViews();
        setupGestures();
        setupSensors();
        refreshAllUi();
        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            loadLatestThumbnailAsync();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        resetCaptureState();
        parseLaunchIntent(intent);
        setShowWhenLocked(mSecureSession.isSecureIntent());
        updateScreenOffReceiver();
        if (mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            clearGalleryThumbUi();
        }
        buildModeStrip();
        refreshAllUi();
        if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())
                && mSecureSession.latestUri() == null) {
            loadLatestThumbnailAsync();
        }
        openCameraIfReady();
    }

    private void parseLaunchIntent(Intent intent) {
        mIsImageCaptureIntent = false;
        mIsVideoCaptureIntent = false;
        mExplicitOutputUri = null;
        mMode = CameraMode.PHOTO;
        mFrontFacing = false;
        mProUltraWide = false;

        String action = intent != null ? intent.getAction() : null;
        mSecureSession.onLaunchIntent(action, isSecureCameraActivity(), isKeyguardLocked());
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
        mZoomRatio = ModeConfigBuilder.clampZoom(mMode, mFrontFacing, 1.0f);
    }

    private void updateScreenOffReceiver() {
        if (mSecureSession.isSecureIntent()) {
            if (mScreenOffReceiver == null) {
                mScreenOffReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                            mSecureSession.clearSessionMedia();
                            clearGalleryThumbUi();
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

    private void clearGalleryThumbUi() {
        if (mGalleryThumb != null) {
            mGalleryThumb.setImageDrawable(null);
        }
    }

    private void resetCaptureState() {
        mIsCapturing = false;
        if (mShutterButton != null) {
            mShutterButton.setEnabled(true);
        }
    }

    private void bindViews() {
        mPreviewView = findViewById(R.id.preview_surface);
        mFocusRing = findViewById(R.id.focus_ring);
        mShutterFlashOverlay = findViewById(R.id.shutter_flash_overlay);
        mPermissionOverlay = findViewById(R.id.permission_overlay);
        mGrantPermButton = findViewById(R.id.btn_grant_permissions);

        mStatusBadge = findViewById(R.id.txt_engine_badge);
        mRecordingTimer = findViewById(R.id.txt_recording_timer);
        mHdrBadge = findViewById(R.id.txt_hdr_badge);
        mFlashButton = findViewById(R.id.btn_flash);
        mHdrButton = findViewById(R.id.btn_hdr);

        mVideoOptionsBar = findViewById(R.id.video_options_bar);
        mChipResolution = findViewById(R.id.chip_resolution);
        mChipFps = findViewById(R.id.chip_fps);
        mChipSuperEis = findViewById(R.id.chip_super_eis);

        mZoomBar = findViewById(R.id.zoom_bar);
        mBokehBar = findViewById(R.id.bokeh_bar);
        mBokehSeekBar = findViewById(R.id.seek_bokeh);
        mBokehLabel = findViewById(R.id.txt_bokeh_value);

        mProBar = findViewById(R.id.pro_bar);
        mProIsoSeek = findViewById(R.id.seek_pro_iso);
        mProShutterSeek = findViewById(R.id.seek_pro_shutter);
        mProEvSeek = findViewById(R.id.seek_pro_ev);
        mProIsoLabel = findViewById(R.id.txt_pro_iso);
        mProShutterLabel = findViewById(R.id.txt_pro_shutter);
        mProEvLabel = findViewById(R.id.txt_pro_ev);
        mProAutoButton = findViewById(R.id.btn_pro_auto);

        mModeStrip = findViewById(R.id.mode_strip);
        mGalleryThumb = findViewById(R.id.btn_gallery);
        mShutterButton = findViewById(R.id.btn_shutter);
        mSwitchCameraButton = findViewById(R.id.btn_switch_camera);

        mPreviewView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                mSurfaceReady = true;
                openCameraIfReady();
            }

            @Override
            public void surfaceChanged(
                    @NonNull SurfaceHolder holder, int format, int width, int height) {}

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                mSurfaceReady = false;
                resetCaptureState();
                if (mEngine != null) {
                    mEngine.closeSession();
                }
            }
        });

        mGrantPermButton.setOnClickListener(v -> requestCameraPermissions());
        mFlashButton.setOnClickListener(v -> cycleFlashMode());
        mHdrButton.setOnClickListener(v -> cycleHdrMode());

        mChipResolution.setOnClickListener(v -> {
            if (mIsRecording) {
                return;
            }
            mVideo4k = !mVideo4k;
            if (mVideo4k) {
                mSuperEis = false;
            }
            refreshTopControls();
            openCameraIfReady();
        });

        mChipFps.setOnClickListener(v -> {
            if (mIsRecording) {
                return;
            }
            mVideoFps = (mVideoFps == 30) ? 60 : 30;
            refreshTopControls();
            openCameraIfReady();
        });

        mChipSuperEis.setOnClickListener(v -> {
            if (mIsRecording) {
                return;
            }
            mSuperEis = !mSuperEis;
            if (mSuperEis) {
                mVideo4k = false;
            }
            refreshTopControls();
            openCameraIfReady();
        });

        mBokehSeekBar.setMax(ModeConfigBuilder.MAX_BLUR_INDEX - ModeConfigBuilder.MIN_BLUR_INDEX);
        mBokehSeekBar.setProgress(mPortraitBlurIndex - ModeConfigBuilder.MIN_BLUR_INDEX);
        mBokehSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                mPortraitBlurIndex = progress + ModeConfigBuilder.MIN_BLUR_INDEX;
                mBokehLabel.setText(String.format(Locale.US, "Blur %d%%", mPortraitBlurIndex));
                if (fromUser && mEngine != null) {
                    mEngine.setBokehIndex(mPortraitBlurIndex);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        setupProControls();
        buildModeStrip();

        mShutterButton.setOnClickListener(v -> onShutterPressed());
        mSwitchCameraButton.setOnClickListener(v -> onSwitchCameraPressed());
        mGalleryThumb.setOnClickListener(v -> openLatestMedia());
    }

    private void setupProControls() {
        mProIsoSeek.setMax(PRO_ISO_STEPS.length - 1);
        mProIsoSeek.setProgress(mProIsoIndex);
        mProShutterSeek.setMax(PRO_SHUTTER_NS.length - 1);
        mProShutterSeek.setProgress(mProShutterIndex);
        mProEvSeek.setMax(12); // -6..+6
        mProEvSeek.setProgress(6 + mProEvCompensation);

        SeekBar.OnSeekBarChangeListener proListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                if (seekBar == mProIsoSeek) {
                    mProIsoIndex = progress;
                    mProManualExposure = true;
                } else if (seekBar == mProShutterSeek) {
                    mProShutterIndex = progress;
                    mProManualExposure = true;
                } else if (seekBar == mProEvSeek) {
                    mProEvCompensation = progress - 6;
                    mProManualExposure = false;
                }
                updateProLabels();
                if (mEngine != null) {
                    mEngine.setProSettings(currentProSettings());
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        mProIsoSeek.setOnSeekBarChangeListener(proListener);
        mProShutterSeek.setOnSeekBarChangeListener(proListener);
        mProEvSeek.setOnSeekBarChangeListener(proListener);

        mProAutoButton.setOnClickListener(v -> {
            mProManualExposure = false;
            mProEvCompensation = 0;
            mProEvSeek.setProgress(6);
            updateProLabels();
            if (mEngine != null) {
                mEngine.setProSettings(currentProSettings());
            }
        });
        updateProLabels();
    }

    private void updateProLabels() {
        mProIsoLabel.setText(mProManualExposure
                ? ("ISO " + PRO_ISO_STEPS[mProIsoIndex]) : "ISO Auto");
        mProShutterLabel.setText(mProManualExposure
                ? ("S " + PRO_SHUTTER_LABELS[mProShutterIndex]) : "S Auto");
        mProEvLabel.setText(String.format(Locale.US, "EV %+d", mProEvCompensation));
    }

    private CameraEngine.ProSettings currentProSettings() {
        return new CameraEngine.ProSettings(
                mProManualExposure,
                PRO_ISO_STEPS[mProIsoIndex],
                PRO_SHUTTER_NS[mProShutterIndex],
                mProEvCompensation,
                false,
                0f);
    }

    private void buildModeStrip() {
        mModeStrip.removeAllViews();
        CameraMode[] modes = mIsImageCaptureIntent
                ? new CameraMode[] {CameraMode.PHOTO}
                : mIsVideoCaptureIntent
                        ? new CameraMode[] {CameraMode.VIDEO}
                        : CameraMode.values();
        for (CameraMode mode : modes) {
            TextView tv = new TextView(this);
            tv.setText(modeLabel(mode));
            tv.setTextSize(13f);
            tv.setPadding(28, 16, 28, 16);
            tv.setTag(mode);
            tv.setOnClickListener(v -> selectMode(mode));
            mModeStrip.addView(tv);
        }
    }

    private static String modeLabel(CameraMode mode) {
        switch (mode) {
            case PHOTO: return "PHOTO";
            case NIGHT: return "NIGHT";
            case PORTRAIT: return "PORTRAIT";
            case VIDEO: return "VIDEO";
            case PRO: return "PRO";
            default: return mode.name();
        }
    }

    private void selectMode(CameraMode mode) {
        if (mIsRecording || mode == mMode) {
            return;
        }
        mMode = mode;
        if (!mode.supportsFrontCamera) {
            mFrontFacing = false;
        }
        mZoomRatio = ModeConfigBuilder.clampZoom(mMode, mFrontFacing, 1.0f);
        mProUltraWide = false;
        refreshAllUi();
        openCameraIfReady();
    }

    private void setupGestures() {
        mScaleDetector = new ScaleGestureDetector(
                this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(@NonNull ScaleGestureDetector detector) {
                        if (mEngine != null && !mFrontFacing && mMode != CameraMode.PRO) {
                            mEngine.notifyZoomGesture(
                                    ExtCamCmdProtocol.UI_EVENT_DOUBLEFINGERZOOM_DOWN, -1f);
                        }
                        return true;
                    }

                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector detector) {
                        if (mFrontFacing || mMode == CameraMode.PRO) {
                            return false;
                        }
                        float next = mZoomRatio * detector.getScaleFactor();
                        next = Math.max(mMinZoom, Math.min(mMaxZoom, next));
                        mZoomRatio = next;
                        if (mEngine != null) {
                            mEngine.setZoom(mZoomRatio, true);
                        }
                        rebuildZoomPills();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(@NonNull ScaleGestureDetector detector) {
                        if (mEngine != null && !mFrontFacing && mMode != CameraMode.PRO) {
                            mEngine.notifyZoomGesture(
                                    ExtCamCmdProtocol.UI_EVENT_DOUBLEFINGERZOOM_UP, -1f);
                        }
                    }
                });

        mPreviewView.setOnTouchListener((v, event) -> {
            mScaleDetector.onTouchEvent(event);
            if (!mScaleDetector.isInProgress()
                    && event.getActionMasked() == MotionEvent.ACTION_UP
                    && v.getWidth() > 0
                    && v.getHeight() > 0) {
                float nx = event.getX() / v.getWidth();
                float ny = event.getY() / v.getHeight();
                mFocusRing.showAt(event.getX(), event.getY());
                if (mEngine != null) {
                    mEngine.triggerAutoFocus(nx, ny);
                }
            }
            return true;
        });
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
        if (mOrientationListener != null && mOrientationListener.canDetectOrientation()) {
            mOrientationListener.enable();
        }
        if (mSensorManager != null && mLightSensor != null) {
            mSensorManager.registerListener(
                    mLightListener, mLightSensor, SensorManager.SENSOR_DELAY_UI);
        }
        if (mSecureSession.syncKeyguardState(isKeyguardLocked())) {
            clearGalleryThumbUi();
        } else if (!mSecureSession.shouldRestrictToSessionMedia(isKeyguardLocked())
                && mSecureSession.latestUri() == null) {
            loadLatestThumbnailAsync();
        }
        if (hasCameraPermission()) {
            mAutoRequestedPermissions = false;
            mPermissionOverlay.setVisibility(View.GONE);
            openCameraIfReady();
        } else {
            mPermissionOverlay.setVisibility(View.VISIBLE);
            if (!mAutoRequestedPermissions) {
                mAutoRequestedPermissions = true;
                requestCameraPermissions();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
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
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getRepeatCount() == 0) {
                onShutterPressed();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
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
            if (hasCameraPermission()) {
                mPermissionOverlay.setVisibility(View.GONE);
                openCameraIfReady();
            } else {
                mPermissionOverlay.setVisibility(View.VISIBLE);
            }
        }
    }

    private void openCameraIfReady() {
        if (!mSurfaceReady || !hasCameraPermission() || mEngine == null) {
            return;
        }
        resetCaptureState();
        int displayRot = getDisplay() != null ? getDisplay().getRotation() * 90 : 0;
        CameraEngine.SessionRequest req = new CameraEngine.SessionRequest(
                mMode,
                mFrontFacing,
                mProUltraWide,
                mZoomRatio,
                mFlashMode,
                mHdrMode,
                true /* ultraHdrEnabled */,
                mPortraitBlurIndex,
                mVideoFps,
                mVideo4k,
                mSuperEis,
                mAmbientLux,
                displayRot,
                mDeviceOrientationDegrees,
                currentProSettings(),
                mPreviewView);
        mEngine.openSession(req);
    }

    private void onShutterPressed() {
        if (mEngine == null || !hasCameraPermission()) {
            return;
        }
        if (mMode.isVideo) {
            if (mIsRecording) {
                mEngine.stopRecording();
            } else {
                mEngine.startRecording(mDeviceOrientationDegrees, mExplicitOutputUri);
            }
        } else {
            if (mIsCapturing) {
                return;
            }
            mIsCapturing = true;
            mShutterButton.setEnabled(false);
            mEngine.takePicture(mDeviceOrientationDegrees);
        }
    }

    private void onSwitchCameraPressed() {
        if (mIsRecording || !mMode.supportsFrontCamera) {
            return;
        }
        mFrontFacing = !mFrontFacing;
        mZoomRatio = ModeConfigBuilder.clampZoom(mMode, mFrontFacing, 1.0f);
        if (mFrontFacing) {
            mVideo4k = false;
        }
        refreshAllUi();
        openCameraIfReady();
    }

    private void cycleFlashMode() {
        if (mMode.isVideo) {
            mFlashMode = ModeConfigBuilder.VALUE_FLASH_TORCH.equals(mFlashMode)
                    ? ModeConfigBuilder.VALUE_OFF : ModeConfigBuilder.VALUE_FLASH_TORCH;
        } else {
            if (ModeConfigBuilder.VALUE_OFF.equals(mFlashMode)) {
                mFlashMode = ModeConfigBuilder.VALUE_AUTO;
            } else if (ModeConfigBuilder.VALUE_AUTO.equals(mFlashMode)) {
                mFlashMode = ModeConfigBuilder.VALUE_ON;
            } else {
                mFlashMode = ModeConfigBuilder.VALUE_OFF;
            }
        }
        refreshTopControls();
        if (mEngine != null) {
            mEngine.setFlashMode(mFlashMode);
        }
    }

    private void cycleHdrMode() {
        if (ModeConfigBuilder.VALUE_AUTO.equals(mHdrMode)) {
            mHdrMode = ModeConfigBuilder.VALUE_ON;
        } else if (ModeConfigBuilder.VALUE_ON.equals(mHdrMode)) {
            mHdrMode = ModeConfigBuilder.VALUE_OFF;
        } else {
            mHdrMode = ModeConfigBuilder.VALUE_AUTO;
        }
        refreshTopControls();
        if (mEngine != null) {
            mEngine.setHdrMode(mHdrMode);
        }
    }

    private void refreshAllUi() {
        refreshTopControls();
        rebuildZoomPills();
        mBokehBar.setVisibility(mMode == CameraMode.PORTRAIT ? View.VISIBLE : View.GONE);
        mBokehLabel.setText(String.format(Locale.US, "Blur %d%%", mPortraitBlurIndex));
        mProBar.setVisibility(mMode == CameraMode.PRO ? View.VISIBLE : View.GONE);
        mSwitchCameraButton.setVisibility(
                mMode.supportsFrontCamera ? View.VISIBLE : View.INVISIBLE);

        for (int i = 0; i < mModeStrip.getChildCount(); i++) {
            View child = mModeStrip.getChildAt(i);
            if (child instanceof TextView) {
                boolean selected = mMode == child.getTag();
                ((TextView) child).setTextColor(selected ? 0xFFFFD54F : 0xFFBDBDBD);
            }
        }
        updateShutterAppearance();
    }

    private void refreshTopControls() {
        if (ModeConfigBuilder.VALUE_OFF.equals(mFlashMode)) {
            mFlashButton.setImageResource(R.drawable.ic_flash_off);
            mFlashButton.setContentDescription(getString(R.string.flash_off));
        } else if (ModeConfigBuilder.VALUE_AUTO.equals(mFlashMode)) {
            mFlashButton.setImageResource(R.drawable.ic_flash_auto);
            mFlashButton.setContentDescription(getString(R.string.flash_auto));
        } else {
            mFlashButton.setImageResource(R.drawable.ic_flash_on);
            mFlashButton.setContentDescription(getString(R.string.flash_on));
        }

        mHdrButton.setVisibility(mMode == CameraMode.PHOTO ? View.VISIBLE : View.GONE);
        mHdrButton.setText("HDR " + mHdrMode.toUpperCase(Locale.US));

        mVideoOptionsBar.setVisibility(mMode.isVideo ? View.VISIBLE : View.GONE);
        mChipResolution.setText(mVideo4k ? "4K" : "1080p");
        mChipResolution.setChecked(mVideo4k);
        mChipResolution.setEnabled(!mFrontFacing && !mSuperEis);
        mChipFps.setText(mVideoFps + "fps");
        mChipFps.setChecked(mVideoFps == 60);
        mChipSuperEis.setText("Super EIS");
        mChipSuperEis.setChecked(mSuperEis);
    }

    private void rebuildZoomPills() {
        mZoomBar.removeAllViews();
        float[] presets = mMode.zoomPresets(mFrontFacing);
        if (presets.length <= 1 && Math.abs(mZoomRatio - 1.0f) < 0.05f) {
            mZoomBar.setVisibility(View.GONE);
            return;
        }
        mZoomBar.setVisibility(View.VISIBLE);
        for (float preset : presets) {
            MaterialButton btn = new MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            if (mMode == CameraMode.PRO) {
                boolean isUw = preset < 0.9f;
                btn.setText(isUw ? "0.6x" : "1x");
                boolean active = (isUw == mProUltraWide);
                btn.setTextColor(active ? 0xFFFFD54F : 0xFFFFFFFF);
                btn.setOnClickListener(v -> {
                    if (mProUltraWide != isUw) {
                        mProUltraWide = isUw;
                        rebuildZoomPills();
                        openCameraIfReady();
                    }
                });
            } else {
                String label = (Math.abs(preset - Math.round(preset)) < 0.05f)
                        ? String.format(Locale.US, "%dx", Math.round(preset))
                        : String.format(Locale.US, "%.1fx", preset);
                btn.setText(label);
                boolean active = Math.abs(mZoomRatio - preset) < 0.15f;
                btn.setTextColor(active ? 0xFFFFD54F : 0xFFFFFFFF);
                btn.setOnClickListener(v -> onZoomPresetTapped(preset));
            }
            btn.setTextSize(12f);
            btn.setMinWidth(0);
            btn.setMinimumWidth(0);
            btn.setPadding(24, 4, 24, 4);
            mZoomBar.addView(btn);
        }
    }

    private void onZoomPresetTapped(float targetZoom) {
        if (mEngine == null) {
            return;
        }
        float clamped = Math.max(mMinZoom, Math.min(mMaxZoom, targetZoom));
        mEngine.notifyZoomGesture(ExtCamCmdProtocol.UI_EVENT_TAPZOOM_DOWN, clamped);
        boolean portraitBodyChanged = mMode == CameraMode.PORTRAIT
                && !mFrontFacing
                && ((mZoomRatio < 1.5f) != (clamped < 1.5f));
        mZoomRatio = clamped;
        if (portraitBodyChanged) {
            openCameraIfReady();
        } else {
            mEngine.setZoom(clamped, false);
        }
        mEngine.notifyZoomGesture(ExtCamCmdProtocol.UI_EVENT_TAPZOOM_UP, clamped);
        rebuildZoomPills();
    }

    private void updateShutterAppearance() {
        if (mMode.isVideo) {
            mShutterButton.setImageResource(
                    mIsRecording ? R.drawable.ic_stop_record : R.drawable.ic_record);
            mShutterButton.setContentDescription(
                    getString(mIsRecording ? R.string.stop_recording : R.string.start_recording));
        } else {
            mShutterButton.setImageResource(R.drawable.ic_shutter);
            mShutterButton.setContentDescription(getString(R.string.take_photo));
        }
    }

    private void flashShutterFeedback() {
        mShutterFlashOverlay.setAlpha(0.75f);
        mShutterFlashOverlay.setVisibility(View.VISIBLE);
        mShutterFlashOverlay
                .animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction(() -> mShutterFlashOverlay.setVisibility(View.GONE))
                .start();
    }

    private void executeIo(Runnable task) {
        if (mIoExecutor.isShutdown()) {
            return;
        }
        try {
            mIoExecutor.execute(task);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void loadLatestThumbnailAsync() {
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

    private void openLatestMedia() {
        boolean locked = isKeyguardLocked();
        if (!mSecureSession.canOpenLatestMedia(locked)) {
            return;
        }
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
        if (mSecureSession.requiresKeyguardDismissalToOpen(locked) && mKeyguardManager != null) {
            mKeyguardManager.requestDismissKeyguard(
                    this,
                    new KeyguardManager.KeyguardDismissCallback() {
                        @Override
                        public void onDismissSucceeded() {
                            if (!isFinishing() && !isDestroyed()) {
                                launchGalleryView(uri, finalMime);
                            }
                        }
                    });
            return;
        }
        launchGalleryView(uri, finalMime);
    }

    private void launchGalleryView(Uri uri, String mimeType) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mimeType);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        } catch (Throwable t) {
            Log.w(TAG, "No gallery app available to open media", t);
        }
    }

    // ---- CameraEngine.Listener callbacks ----

    @Override
    public void onPreviewStarted(
            boolean usingOplusSdk, int expectedOpMode, float minZoom, float maxZoom) {
        mUiHandler.post(() -> {
            mMinZoom = minZoom;
            mMaxZoom = maxZoom;
            mStatusBadge.setText(
                    usingOplusSdk
                            ? String.format(Locale.US, "APS 0x%X", expectedOpMode)
                            : "Camera2");
            rebuildZoomPills();
        });
    }

    @Override
    public void onHdrSceneDetected(boolean hdrActive) {
        mUiHandler.post(() -> mHdrBadge.setVisibility(hdrActive ? View.VISIBLE : View.GONE));
    }

    @Override
    public void onCaptureStarted() {
        mUiHandler.post(this::flashShutterFeedback);
    }

    @Override
    public void onPhotoCaptured(byte[] jpegBytes, int orientationDegrees) {
        final Uri outputUri = mExplicitOutputUri;
        executeIo(() -> {
            Uri saved = MediaStoreSaver.saveJpeg(this, jpegBytes, outputUri);
            Bitmap thumb = MediaStoreSaver.decodeThumbnail(jpegBytes, orientationDegrees, 144);
            mUiHandler.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                resetCaptureState();
                if (saved != null) {
                    mSecureSession.onMediaCaptured(
                            saved.toString(), "image/jpeg", isKeyguardLocked());
                    if (thumb != null) {
                        mGalleryThumb.setImageBitmap(thumb);
                    }
                    if (mIsImageCaptureIntent) {
                        Intent res = new Intent();
                        if (outputUri == null && thumb != null) {
                            res.putExtra("data", thumb);
                        }
                        setResult(Activity.RESULT_OK, res);
                        finish();
                    }
                } else {
                    Toast.makeText(this, R.string.error_save_failed, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    @Override
    public void onCaptureError(String message) {
        Log.e(TAG, "Capture error: " + message);
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            resetCaptureState();
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onRecordingStarted() {
        mUiHandler.post(() -> {
            mIsRecording = true;
            mRecordingStartElapsedMs = SystemClock.elapsedRealtime();
            mRecordingTimer.setVisibility(View.VISIBLE);
            mRecordingTimer.setText("00:00");
            mModeStrip.setEnabled(false);
            updateShutterAppearance();
            mUiHandler.postDelayed(mTimerTicker, 500L);
        });
    }

    @Override
    public void onRecordingStopped(Uri savedVideoUri) {
        mUiHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            mIsRecording = false;
            mRecordingTimer.setVisibility(View.GONE);
            mModeStrip.setEnabled(true);
            updateShutterAppearance();
            if (savedVideoUri != null) {
                mSecureSession.onMediaCaptured(
                        savedVideoUri.toString(), "video/mp4", isKeyguardLocked());
                if (mIsVideoCaptureIntent) {
                    Intent res = new Intent();
                    res.setData(savedVideoUri);
                    setResult(Activity.RESULT_OK, res);
                    finish();
                }
            }
        });
    }

    @Override
    public void onSdkFallbackNeeded(String reason) {
        Log.w(TAG, "Switching from CameraUnit SDK to plain Camera2 fallback: " + reason);
        mUiHandler.post(() -> {
            if (mForcedFallback || isFinishing() || isDestroyed()) {
                return;
            }
            resetCaptureState();
            mForcedFallback = true;
            if (mEngine != null) {
                mEngine.release();
            }
            mEngine = CameraEngineFactory.createFallback(this, this);
            mStatusBadge.setText("Camera2");
            openCameraIfReady();
        });
    }

    @Override
    public void onFatalError(String message) {
        Log.e(TAG, "Fatal camera error: " + message);
        mUiHandler.post(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }
}
