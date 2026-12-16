// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.media.MediaCodec;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import com.oplus.ocs.camera.CameraUnitImpl;
import com.oplus.ocs.camera.appinterface.CameraDeviceInfoInterface;
import com.oplus.ocs.camera.appinterface.CameraDeviceInterface;
import com.oplus.ocs.camera.appinterface.CameraPictureCallbackAdapter;
import com.oplus.ocs.camera.appinterface.CameraPreviewCallbackAdapter;
import com.oplus.ocs.camera.appinterface.CameraRecordingCallbackAdapter;
import com.oplus.ocs.camera.appinterface.CameraStateCallbackAdapter;
import com.oplus.ocs.camera.appinterface.CameraUnitInterface;
import com.oplus.ocs.camera.common.parameter.SdkCameraDeviceConfig;
import com.oplus.ocs.camera.common.surface.SurfaceWrapper;
import com.oplus.ocs.camera.common.util.CameraImage;
import com.oplus.ocs.camera.common.util.ErrorResult;

import org.vibeos.camera.core.CameraMode;
import org.vibeos.camera.core.ExtCamCmdProtocol;
import org.vibeos.camera.core.ModeConfigBuilder;
import org.vibeos.camera.core.PreviewTransformMath;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Primary VibeOS Camera engine backed by stock {@code com.oplus.camera.unit.sdk.jar}
 * ({@link CameraUnitImpl}) + {@link ExtCamCmdDispatcher} (media.camera txn 10015) +
 * {@link HardwareBufferPresenter} (zero-copy APS preview rendering).
 *
 * <p>All references to {@code com.oplus.ocs.camera.*} are isolated to this class so any
 * missing library, link failure, or SDK initialization/session error degrades cleanly to
 * {@link PlainCamera2Engine} via {@link Listener#onSdkFallbackNeeded(String)}.
 */
public final class OplusCameraUnitEngine implements CameraEngine {
    private static final String TAG = "VibeOSOplusEngine";
    private static final long CAPTURE_TIMEOUT_MS = 8_000L;

    // Process-scoped CameraUnitImpl singleton (matching stock OplusCamera's CameraUnitClient):
    // CameraUnitImpl.release() clears ContextHolder/ApsContextHolder to null BEFORE its
    // CameraHandlerThreads finish quitting, triggering NPE in ApsUtils.isSystemCamera().
    // Keeping the initialized SDK instance alive for the process lifetime and only closing
    // camera sessions per Activity avoids that race and speeds up warm starts.
    private static final Object sSdkLock = new Object();
    private static CameraUnitInterface sSharedCameraUnit;

    // Stock SurfaceType constants (CameraDeviceConfig.CameraSurfaceType).
    private static final int SURFACE_TYPE_IMAGE_READER = 3;
    private static final int SURFACE_TYPE_RECORDING = 4;
    private static final int SURFACE_TYPE_PREVIEW_IMAGE = 5;

    // Stock ApsResultParameter / ApsDecisionParameter key names.
    private static final String KEY_RESULT_HW_BUFFER = "com.oplus.result.image_buffer_hardware_buffer";
    private static final String KEY_RESULT_TIMESTAMP = "com.oplus.result.image_buffer_time_stamp";
    private static final String KEY_DEC_MULTI_FRAME = "com.oplus.preview.multi_frame_count";
    private static final String KEY_DEC_PRECOLLECT = "com.oplus.preview.precollect_frame_count";
    private static final String KEY_DEC_EV_LIST = "com.oplus.preview.capture_ev_list";
    private static final String KEY_DEC_LIVEPHOTO = "com.oplus.preview.livephoto.enable.status";
    private static final String KEY_DEC_FEATURE_TYPE = "com.oplus.preview.feature_type";
    private static final String KEY_DEC_BRACKET_MODE = "com.oplus.preview.bracket_mode";
    private static final String KEY_DEC_NEED_FLASH = "com.oplus.preview.need_flash";
    private static final String KEY_DEC_REQ_FORMAT = "com.oplus.preview.request_format";
    private static final String KEY_DEC_TURBO_RAW = "com.oplus.preview.turbo_raw_scene";
    private static final String KEY_DEC_ALGO_FLAG = "com.oplus.preview.algo_flag";
    private static final String KEY_DEC_AI_SHUTTER = "com.oplus.preview.ai_shutter";
    private static final String KEY_DEC_SENSOR_MODES = "com.oplus.request.sensor.mode.list";
    private static final String KEY_DEC_MASTER_PIPE = "com.oplus.preview.master_pipeline";
    private static final String KEY_DEC_SHOW_HDR = "com.oplus.preview.show_hdr_icon";

    // Stock AF/AE region keys.
    private static final String KEY_AF_REGIONS = "com.oplus.preview.af.regions";
    private static final String KEY_AE_REGIONS = "com.oplus.preview.ae.regions";
    private static final String KEY_FOCUS_MODE = "com.oplus.preview.focus.mode";

    private final Context mAppContext;
    private final Listener mListener;
    private final ExtCamCmdDispatcher mExtCamCmd;
    private final HardwareBufferPresenter mPresenter = new HardwareBufferPresenter();
    private final HandlerThread mThread;
    private final Handler mHandler;

    private CameraUnitInterface mCameraUnit;
    private boolean mSdkInitialized = false;
    private boolean mFallbackSignaled = false;
    private boolean mReleased = false;

    private SessionRequest mActiveRequest;
    private String mActiveCameraType;
    private CameraDeviceInterface mDevice;
    private CameraCharacteristics mCharacteristics;
    private int mSensorOrientation = 90;
    private float mMinZoom = 1.0f;
    private float mMaxZoom = 1.0f;
    private float mCurrentZoom = 1.0f;
    private int mExpectedOpMode = 0x8001;
    private Size mConfiguredVideoSize = new Size(1920, 1080);

    private volatile long mLatestPreviewTimestampNs = 0L;
    private volatile ExtCamCmdProtocol.PreEvDecision mLatestDecision = null;
    private volatile boolean mFirstPreviewNotified = false;
    private volatile boolean mLastHdrActive = false;

    private Surface mPersistentVideoSurface;
    private MediaRecorder mMediaRecorder;
    private MediaStoreSaver.VideoTarget mVideoTarget;
    private boolean mIsRecording = false;
    private int mSessionGeneration = 0;
    private CameraPreviewCallbackAdapter mActivePreviewCallback;
    private Runnable mCaptureTimeoutRunnable;

    public OplusCameraUnitEngine(
            Context context, ExtCamCmdDispatcher extCamCmd, Listener listener) {
        mAppContext = context.getApplicationContext();
        mExtCamCmd = extCamCmd;
        mListener = listener;
        mThread = new HandlerThread("VibeOSOplusSdkThread");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
    }

    @Override
    public boolean isUsingOplusSdk() {
        return true;
    }

    @Override
    public void openSession(SessionRequest request) {
        mHandler.post(() -> openSessionLocked(request));
    }

    @Override
    public void setZoom(float zoomRatio, boolean fromPinch) {
        mHandler.post(() -> {
            if (mDevice == null || mActiveRequest == null) {
                return;
            }
            float clamped = clampToDeviceRange(zoomRatio);
            mCurrentZoom = clamped;
            mExtCamCmd.sendUiEventZoom(ExtCamCmdProtocol.UI_EVENT_ZOOM_RATIO, clamped);
            try {
                mDevice.setParameter(ModeConfigBuilder.KEY_ZOOM_RATIO, clamped);
                reapplyPreviewRepeatingLocked();
            } catch (Throwable t) {
                Log.w(TAG, "setZoom failed", t);
            }
        });
    }

    @Override
    public void notifyZoomGesture(int uiEventOrdinal, float zoomRatio) {
        if (zoomRatio > 0f) {
            mExtCamCmd.sendUiEventZoom(uiEventOrdinal, clampToDeviceRange(zoomRatio));
        } else {
            mExtCamCmd.sendUiEvent(uiEventOrdinal);
        }
    }

    @Override
    public void setFlashMode(String flashMode) {
        mHandler.post(() -> {
            if (mDevice == null) {
                return;
            }
            try {
                mDevice.setParameter(ModeConfigBuilder.KEY_FLASH_MODE, flashMode);
                reapplyPreviewRepeatingLocked();
            } catch (Throwable t) {
                Log.w(TAG, "setFlashMode failed", t);
            }
        });
    }

    @Override
    public void setHdrMode(String hdrMode) {
        mHandler.post(() -> {
            if (mDevice == null || mActiveRequest == null || mActiveRequest.mode != CameraMode.PHOTO) {
                return;
            }
            try {
                mDevice.setParameter(ModeConfigBuilder.KEY_HDR_MODE, hdrMode);
                reapplyPreviewRepeatingLocked();
            } catch (Throwable t) {
                Log.w(TAG, "setHdrMode failed", t);
            }
        });
    }

    @Override
    public void setBokehIndex(int blurIndex) {
        mHandler.post(() -> {
            if (mDevice == null || mActiveRequest == null
                    || mActiveRequest.mode != CameraMode.PORTRAIT) {
                return;
            }
            try {
                mDevice.setParameter(
                        ModeConfigBuilder.KEY_BLUR_LEVEL,
                        ModeConfigBuilder.blurLevelArray(blurIndex));
                reapplyPreviewRepeatingLocked();
            } catch (Throwable t) {
                Log.w(TAG, "setBokehIndex failed", t);
            }
        });
    }

    @Override
    public void setProSettings(ProSettings pro) {
        mHandler.post(() -> {
            if (mDevice == null || mActiveRequest == null || mActiveRequest.mode != CameraMode.PRO) {
                return;
            }
            applyProParametersLocked(pro);
            reapplyPreviewRepeatingLocked();
        });
    }

    @Override
    public void triggerAutoFocus(float normalizedX, float normalizedY) {
        mHandler.post(() -> {
            if (mDevice == null || mActiveRequest == null) {
                return;
            }
            try {
                float cx = Math.max(0.05f, Math.min(0.95f, normalizedX));
                float cy = Math.max(0.05f, Math.min(0.95f, normalizedY));
                float half = 0.08f;
                RectF roi = new RectF(
                        Math.max(0f, cx - half),
                        Math.max(0f, cy - half),
                        Math.min(1f, cx + half),
                        Math.min(1f, cy + half));
                mDevice.setParameter(KEY_FOCUS_MODE, 1);
                mDevice.setParameter(KEY_AF_REGIONS, roi);
                mDevice.setParameter(KEY_AE_REGIONS, roi);
                reapplyPreviewRepeatingLocked();
            } catch (Throwable t) {
                Log.w(TAG, "triggerAutoFocus failed", t);
            }
        });
    }

    @Override
    public void takePicture(int deviceOrientationDegrees) {
        mHandler.post(() -> takePictureLocked(deviceOrientationDegrees));
    }

    @Override
    public void startRecording(int deviceOrientationDegrees, Uri explicitVideoUri) {
        mHandler.post(() -> startRecordingLocked(deviceOrientationDegrees, explicitVideoUri));
    }

    @Override
    public void stopRecording() {
        mHandler.post(this::stopRecordingLocked);
    }

    @Override
    public void closeSession() {
        mHandler.post(this::closeSessionLocked);
    }

    @Override
    public void release() {
        mHandler.post(() -> {
            mReleased = true;
            cancelCaptureTimeoutLocked();
            closeSessionLocked();
            mPresenter.release();
            releasePersistentVideoSurfaceLocked();
            // Do not call CameraUnitImpl.release(): it sets ContextHolder/ApsContextHolder to
            // null before ConsumerImpl's CameraHandlerThreads exit, crashing in
            // ApsUtils.isSystemCamera() -> CameraPerformance.disableKeyThreadValue().
            ensureSdkContext(mAppContext);
            mCameraUnit = null;
            mSdkInitialized = false;
            mThread.quitSafely();
        });
    }

    /**
     * Pre-populates the SDK's static {@code ContextHolder} and {@code ApsContextHolder} with the
     * process {@code Application} context before any SDK class or {@code CameraHandlerThread} runs,
     * preventing NPE in {@code ApsUtils.isSystemCamera()}.
     */
    private static void ensureSdkContext(Context appContext) {
        if (appContext == null) {
            return;
        }
        Context app = appContext.getApplicationContext();
        if (app == null) {
            app = appContext;
        }
        invokeStaticSetContext("com.oplus.ocs.camera.common.util.ContextHolder", app);
        invokeStaticSetContext("com.oplus.ocs.camera.consumer.apsAdapter.ApsContextHolder", app);
    }

    private static void invokeStaticSetContext(String className, Context appContext) {
        try {
            Class<?> cls = Class.forName(className);
            cls.getMethod("setContext", Context.class).invoke(null, appContext);
        } catch (Throwable ignored) {
        }
    }

    private boolean ensureSdkInitializedLocked() {
        ensureSdkContext(mAppContext);
        if (mSdkInitialized && mCameraUnit != null) {
            return true;
        }
        synchronized (sSdkLock) {
            if (sSharedCameraUnit != null) {
                mCameraUnit = sSharedCameraUnit;
                mSdkInitialized = true;
                return true;
            }
            try {
                mExtCamCmd.sendPreOpen(ExtCamCmdProtocol.PRE_OPEN_DEFAULT_MODE);
                mExtCamCmd.sendIoPriority();

                CameraUnitInterface unit = new CameraUnitImpl();
                boolean authed = unit.checkAuthenticationPermission(mAppContext, "1.0", 1);
                Log.i(TAG, "CameraUnit SDK version=" + unit.getCameraUnitSDKVersion()
                        + " auth=" + authed);
                if (!authed) {
                    triggerFallbackLocked(
                            "CameraUnit checkAuthenticationPermission returned false");
                    return false;
                }
                unit.initialize(mAppContext, () -> Log.i(TAG, "APS connected"));
                sSharedCameraUnit = unit;
                mCameraUnit = unit;
                mSdkInitialized = true;
                return true;
            } catch (Throwable t) {
                Log.e(TAG, "CameraUnit SDK initialization failed", t);
                triggerFallbackLocked("SDK init error: " + t.getClass().getSimpleName());
                return false;
            }
        }
    }

    private void openSessionLocked(SessionRequest request) {
        if (mReleased || request == null) {
            return;
        }
        if (!ensureSdkInitializedLocked()) {
            return;
        }

        final int gen = ++mSessionGeneration;
        closeSessionLocked();
        mActiveRequest = request;
        mActiveCameraType = request.mode.cameraTypeFor(request.frontFacing, request.proUltraWide);
        mFirstPreviewNotified = false;
        mLatestDecision = null;
        mLatestPreviewTimestampNs = 0L;

        Log.i(TAG, "openCamera type=" + mActiveCameraType + " mode=" + request.mode.sdkModeName);

        try {
            mCameraUnit.openCamera(
                    mActiveCameraType,
                    new CameraStateCallbackAdapter() {
                        @Override
                        public void onCameraOpened(CameraDeviceInterface device) {
                            if (gen != mSessionGeneration || mReleased) {
                                safeCloseDevice(device);
                                return;
                            }
                            mDevice = device;
                            configureSessionLocked(gen, request, device);
                        }

                        @Override
                        public void onSessionConfigured() {
                            if (gen != mSessionGeneration || mReleased || mDevice == null) {
                                return;
                            }
                            startPreviewLocked(gen, request);
                        }

                        @Override
                        public void onSessionConfigureFail(ErrorResult errorResult) {
                            Log.e(TAG, "onSessionConfigureFail: " + errorResult);
                            if (gen == mSessionGeneration && !mReleased) {
                                triggerFallbackLocked("SDK session configure failed: " + errorResult);
                            }
                        }

                        @Override
                        public void onCameraError(ErrorResult errorResult) {
                            Log.e(TAG, "onCameraError: " + errorResult);
                            if (gen == mSessionGeneration && !mReleased) {
                                triggerFallbackLocked("SDK camera error: " + errorResult);
                            }
                        }

                        @Override
                        public void onApsFrameworkError(String err, String msg) {
                            Log.e(TAG, "onApsFrameworkError: " + err + " / " + msg);
                            if (gen == mSessionGeneration && !mReleased) {
                                triggerFallbackLocked("APS error: " + err);
                            }
                        }

                        @Override
                        public void onCameraDisconnected() {
                            Log.w(TAG, "onCameraDisconnected");
                            if (gen == mSessionGeneration) {
                                mPresenter.clearBuffer();
                                mDevice = null;
                            }
                        }

                        @Override
                        public void onCameraClosed() {
                            Log.i(TAG, "onCameraClosed");
                        }
                    },
                    mHandler);
        } catch (Throwable t) {
            Log.e(TAG, "openCamera threw", t);
            triggerFallbackLocked("openCamera failed: " + t.getMessage());
        }
    }

    private void configureSessionLocked(
            int gen, SessionRequest request, CameraDeviceInterface device) {
        try {
            // Note: CameraUnitInterface takes (cameraType, modeName) while
            // CameraDeviceInterface takes (modeName, cameraType).
            CameraDeviceInfoInterface info =
                    mCameraUnit.getCameraDeviceInfo(mActiveCameraType, request.mode.sdkModeName);
            if (info == null) {
                info = device.getCameraDeviceInfo(request.mode.sdkModeName, mActiveCameraType);
            }
            readCharacteristicsLocked(info, request);

            double targetAspect = request.mode.isVideo ? (16.0 / 9.0) : (4.0 / 3.0);
            Size previewSize = choosePreviewSize(info, targetAspect);
            Size pictureSize = choosePictureSize(info, 4.0 / 3.0);
            Size videoSize = chooseVideoSize(info, request);
            mConfiguredVideoSize = videoSize;

            ModeConfigBuilder.SessionOptions opts =
                    new ModeConfigBuilder.SessionOptions(
                            request.mode,
                            request.frontFacing,
                            request.zoomRatio,
                            request.flashMode,
                            request.hdrMode,
                            request.ultraHdrEnabled,
                            request.portraitBlurIndex,
                            request.videoFps,
                            request.video4k,
                            request.superEisEnabled,
                            request.ambientLux,
                            previewSize.getWidth(),
                            previewSize.getHeight());
            mExpectedOpMode = ModeConfigBuilder.expectedHalOperationMode(opts);

            SdkCameraDeviceConfig.Builder cfg = new SdkCameraDeviceConfig.Builder();
            cfg.setModeName(request.mode.sdkModeName);

            // System-camera preview path: PREVIEW_IMAGE (5) so APS outputs HardwareBuffer
            // frames to onPreviewReceived(PreviewResult), matching stock OplusCamera.
            SurfaceWrapper previewWrapper = new SurfaceWrapper(
                    null, mActiveCameraType, previewSize, 0, SURFACE_TYPE_PREVIEW_IMAGE);
            cfg.setPreviewSurfaces(Collections.singletonList(previewWrapper));

            if (request.mode.isVideo) {
                ensurePersistentVideoSurfaceLocked();
                SurfaceWrapper videoWrapper = new SurfaceWrapper(
                        mPersistentVideoSurface,
                        mActiveCameraType,
                        videoSize,
                        0,
                        SURFACE_TYPE_RECORDING);
                cfg.setVideoSurface(videoWrapper);
                cfg.setVideoSize(videoSize);
            } else {
                // Stock OplusCamera passes ImageFormat.YUV_420_888 (35) for APS still capture.
                SurfaceWrapper pictureWrapper = new SurfaceWrapper(
                        null,
                        mActiveCameraType,
                        pictureSize,
                        ImageFormat.YUV_420_888,
                        SURFACE_TYPE_IMAGE_READER);
                cfg.setPictureSurfaces(Collections.singletonList(pictureWrapper));
            }

            Map<String, Object> configureParams = ModeConfigBuilder.buildConfigureParameters(opts);
            for (Map.Entry<String, Object> entry : configureParams.entrySet()) {
                cfg.setParameter(entry.getKey(), entry.getValue());
            }

            Log.i(TAG, "configure mode=" + request.mode.sdkModeName
                    + " opMode=0x" + Integer.toHexString(mExpectedOpMode)
                    + " preview=" + previewSize
                    + " picture=" + pictureSize
                    + " video=" + videoSize);
            device.configure(cfg.build());
        } catch (Throwable t) {
            Log.e(TAG, "configureSessionLocked failed", t);
            if (gen == mSessionGeneration) {
                triggerFallbackLocked("configure failed: " + t.getMessage());
            }
        }
    }

    private void startPreviewLocked(int gen, SessionRequest request) {
        if (mDevice == null) {
            return;
        }
        try {
            ModeConfigBuilder.SessionOptions opts =
                    new ModeConfigBuilder.SessionOptions(
                            request.mode,
                            request.frontFacing,
                            request.zoomRatio,
                            request.flashMode,
                            request.hdrMode,
                            request.ultraHdrEnabled,
                            request.portraitBlurIndex,
                            request.videoFps,
                            request.video4k,
                            request.superEisEnabled,
                            request.ambientLux,
                            1440,
                            1080);

            mCurrentZoom = clampToDeviceRange(request.zoomRatio);
            Map<String, Object> previewParams =
                    ModeConfigBuilder.buildPreviewParameters(
                            opts, request.deviceOrientationDegrees);
            for (Map.Entry<String, Object> entry : previewParams.entrySet()) {
                mDevice.setParameter(entry.getKey(), entry.getValue());
            }
            if (request.mode == CameraMode.PRO) {
                applyProParametersLocked(request.proSettings);
            }

            final int bufferTransform = PreviewTransformMath.computeBufferTransform(
                    mSensorOrientation,
                    request.displayRotationDegrees,
                    request.frontFacing);

            CameraPreviewCallbackAdapter previewCallback = new CameraPreviewCallbackAdapter() {
                @Override
                public void onPreviewReceived(PreviewResult previewResult) {
                    if (previewResult == null) {
                        return;
                    }
                    if (gen != mSessionGeneration || mReleased) {
                        safeClosePreviewResult(previewResult);
                        return;
                    }
                    Long ts = previewResult.get(KEY_RESULT_TIMESTAMP, Long.class, 0L);
                    if (ts != null && ts > 0L) {
                        mLatestPreviewTimestampNs = ts;
                    }
                    HardwareBuffer hb =
                            previewResult.get(KEY_RESULT_HW_BUFFER, HardwareBuffer.class, null);
                    if (hb != null) {
                        final AtomicBoolean closed = new AtomicBoolean(false);
                        mPresenter.present(
                                request.previewView,
                                hb,
                                bufferTransform,
                                () -> {
                                    if (closed.compareAndSet(false, true)) {
                                        safeClosePreviewResult(previewResult);
                                    }
                                });
                    } else {
                        safeClosePreviewResult(previewResult);
                    }
                    if (!mFirstPreviewNotified) {
                        mFirstPreviewNotified = true;
                        try {
                            if (mDevice != null) {
                                mDevice.onFirstPreviewFrameDrawn();
                            }
                        } catch (Throwable ignored) {
                        }
                        mListener.onPreviewStarted(true, mExpectedOpMode, mMinZoom, mMaxZoom);
                    }
                }

                @Override
                public void onCaptureCompleted(
                        CaptureRequest captureRequest, PreviewResult previewResult) {
                    if (previewResult == null || gen != mSessionGeneration) {
                        return;
                    }
                    updateDecisionFromPreviewResult(previewResult);
                }
            };

            // For PREVIEW_IMAGE (5), preview frames arrive in onPreviewReceived; pass empty map.
            mActivePreviewCallback = previewCallback;
            mDevice.startPreview(Collections.emptyMap(), mActivePreviewCallback, mHandler);
        } catch (Throwable t) {
            Log.e(TAG, "startPreviewLocked failed", t);
            if (gen == mSessionGeneration && !mFirstPreviewNotified) {
                triggerFallbackLocked("startPreview failed: " + t.getMessage());
            }
        }
    }

    private void reapplyPreviewRepeatingLocked() {
        if (mDevice == null || mActiveRequest == null || mActivePreviewCallback == null) {
            return;
        }
        try {
            // Camera2Impl.startPreview() updates the shared mPreviewBuilder (preserving
            // surface_key_recording during active recording) and resubmits the repeating
            // request using the active session's generation-bound callback.
            mDevice.startPreview(Collections.emptyMap(), mActivePreviewCallback, mHandler);
        } catch (Throwable t) {
            Log.w(TAG, "reapplyPreviewRepeatingLocked failed", t);
        }
    }

    private void updateDecisionFromPreviewResult(
            CameraPreviewCallbackAdapter.PreviewResult pr) {
        try {
            int multiFrame = intOr(pr.get(KEY_DEC_MULTI_FRAME, Integer.class, 0), 0);
            int preCollect = intOr(pr.get(KEY_DEC_PRECOLLECT, Integer.class, 0), 0);
            int[] evList = pr.get(KEY_DEC_EV_LIST, int[].class, null);
            int livePhoto = intOr(pr.get(KEY_DEC_LIVEPHOTO, Integer.class, -1), -1);
            int featureType = intOr(pr.get(KEY_DEC_FEATURE_TYPE, Integer.class, 0), 0);
            int bracketMode = intOr(pr.get(KEY_DEC_BRACKET_MODE, Integer.class, 0), 0);
            int needFlash = intOr(pr.get(KEY_DEC_NEED_FLASH, Integer.class, 0), 0);
            int reqFormat = intOr(pr.get(KEY_DEC_REQ_FORMAT, Integer.class, 0), 0);
            int turboRaw = intOr(pr.get(KEY_DEC_TURBO_RAW, Integer.class, 0), 0);
            String[] algoFlags = pr.get(KEY_DEC_ALGO_FLAG, String[].class, null);
            boolean aiShutter = Boolean.TRUE.equals(
                    pr.get(KEY_DEC_AI_SHUTTER, Boolean.class, Boolean.FALSE));
            int[] sensorModes = pr.get(KEY_DEC_SENSOR_MODES, int[].class, null);
            int masterPipe = intOr(pr.get(KEY_DEC_MASTER_PIPE, Integer.class, -1), -1);

            mLatestDecision = new ExtCamCmdProtocol.PreEvDecision(
                    multiFrame,
                    preCollect,
                    evList,
                    livePhoto,
                    featureType,
                    bracketMode,
                    needFlash,
                    reqFormat,
                    turboRaw,
                    algoFlags,
                    aiShutter,
                    sensorModes,
                    masterPipe);

            int showHdr = intOr(pr.get(KEY_DEC_SHOW_HDR, Integer.class, 0), 0);
            boolean hdrActive = showHdr > 0;
            if (hdrActive != mLastHdrActive) {
                mLastHdrActive = hdrActive;
                mListener.onHdrSceneDetected(hdrActive);
            }
        } catch (Throwable t) {
            Log.w(TAG, "updateDecisionFromPreviewResult failed", t);
        }
    }

    private void takePictureLocked(int deviceOrientationDegrees) {
        if (mReleased) {
            return;
        }
        if (mDevice == null || mActiveRequest == null) {
            Log.e(TAG, "APS capture requested while device not ready; falling back to plain Camera2");
            triggerFallbackLocked("APS device not ready for capture");
            return;
        }
        cancelCaptureTimeoutLocked();
        final int captureGen = mSessionGeneration;
        final AtomicBoolean settled = new AtomicBoolean(false);
        try {
            // Send CMD_PRE_EVLIST + setPreCaptureParams(Bundle) before shutter when APS
            // preview decision requests ZSL pre-collection (stock BaseMode.java:10843-10886).
            ExtCamCmdProtocol.PreEvDecision decision = mLatestDecision;
            long ts = mLatestPreviewTimestampNs;
            if (mActiveRequest.mode.supportsPreEvList() && decision != null) {
                if (mExtCamCmd.sendPreEvListSync(decision, ts)) {
                    mCameraUnit.setPreCaptureParams(buildPreCaptureBundle(decision, ts));
                } else {
                    mCameraUnit.setPreCaptureParams(null);
                }
            }

            final int jpegOrientation = PreviewTransformMath.computeJpegOrientation(
                    mSensorOrientation, deviceOrientationDegrees, mActiveRequest.frontFacing);
            mDevice.setParameter(CaptureRequest.JPEG_ORIENTATION, jpegOrientation);
            mDevice.setParameter(
                    ModeConfigBuilder.KEY_DEVICE_ORIENTATION,
                    ModeConfigBuilder.normalizeOrientation(deviceOrientationDegrees));

            mCaptureTimeoutRunnable = () -> {
                if (captureGen != mSessionGeneration || mReleased) {
                    return;
                }
                if (settled.compareAndSet(false, true)) {
                    Log.e(TAG, "APS capture timed out after " + CAPTURE_TIMEOUT_MS
                            + "ms; falling back to plain Camera2");
                    triggerFallbackLocked("APS capture timed out");
                }
            };
            mHandler.postDelayed(mCaptureTimeoutRunnable, CAPTURE_TIMEOUT_MS);

            mListener.onCaptureStarted();
            mDevice.takePicture(
                    new CameraPictureCallbackAdapter() {
                        @Override
                        public void onImageReceived(CameraImage cameraImage) {
                            cancelCaptureTimeoutLocked();
                            if (captureGen != mSessionGeneration || mReleased) {
                                return;
                            }
                            if (!settled.compareAndSet(false, true)) {
                                return;
                            }
                            byte[] bytes = cameraImage != null ? cameraImage.getImage() : null;
                            if (bytes == null || bytes.length == 0) {
                                Log.e(TAG, "APS returned empty image; falling back to plain Camera2");
                                triggerFallbackLocked("Empty image returned by APS");
                                return;
                            }
                            mListener.onPhotoCaptured(bytes, cameraImage.getOrientation());
                        }

                        @Override
                        public void onCaptureFailed(
                                CaptureRequest captureRequest, PictureResult pictureResult) {
                            cancelCaptureTimeoutLocked();
                            if (captureGen != mSessionGeneration || mReleased) {
                                return;
                            }
                            if (!settled.compareAndSet(false, true)) {
                                return;
                            }
                            Log.e(TAG, "APS capture failed (onCaptureFailed); "
                                    + "falling back to plain Camera2");
                            triggerFallbackLocked("APS capture failed");
                        }
                    },
                    mHandler);
        } catch (Throwable t) {
            cancelCaptureTimeoutLocked();
            if (settled.compareAndSet(false, true)) {
                Log.e(TAG, "APS takePicture threw; falling back to plain Camera2", t);
                triggerFallbackLocked("APS capture exception: " + t.getClass().getSimpleName());
            }
        }
    }

    private void cancelCaptureTimeoutLocked() {
        if (mCaptureTimeoutRunnable != null) {
            mHandler.removeCallbacks(mCaptureTimeoutRunnable);
            mCaptureTimeoutRunnable = null;
        }
    }

    private static Bundle buildPreCaptureBundle(
            ExtCamCmdProtocol.PreEvDecision d, long touchTimestampNs) {
        Bundle b = new Bundle();
        b.putInt("mMultiFrameCount", d.multiFrameCount);
        b.putInt("mRequestFormat", d.requestFormat);
        b.putInt("mPreCollectFrameCount", d.effectivePreCollectCount());
        b.putInt("mApsDecisionFeatureType", d.featureType);
        b.putInt("mApsBracketMode", d.bracketMode);
        b.putInt("mTurboRawScene", d.turboRawScene);
        if (d.algoFlags != null) {
            b.putStringArray("mApsAlgoFlag", d.algoFlags);
        }
        if (d.captureEvList != null) {
            b.putIntArray("mCaptureEVList", d.captureEvList);
        }
        b.putBoolean("mbAIShutter", d.aiShutter);
        if (d.sensorModeList != null) {
            b.putIntArray("mSensorModeList", d.sensorModeList);
        }
        b.putInt("mMasterPipeline", d.masterPipeline);
        b.putLong("mTouchTimestamp", touchTimestampNs);
        return b;
    }

    private void startRecordingLocked(int deviceOrientationDegrees, Uri explicitVideoUri) {
        if (mReleased || mIsRecording) {
            return;
        }
        if (mDevice == null || mActiveRequest == null || !mActiveRequest.mode.isVideo) {
            Log.e(TAG, "APS video recording not ready; falling back to plain Camera2");
            triggerFallbackLocked("APS video device not ready");
            return;
        }
        MediaStoreSaver.VideoTarget target =
                MediaStoreSaver.openVideoTarget(mAppContext, explicitVideoUri);
        if (target == null) {
            mListener.onCaptureError("Cannot create output video file");
            return;
        }

        MediaRecorder recorder = new MediaRecorder(mAppContext);
        try {
            boolean hasAudio = mAppContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
            if (hasAudio) {
                recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setOutputFile(target.pfd.getFileDescriptor());

            int fps = mActiveRequest.videoFps;
            int w = mConfiguredVideoSize.getWidth();
            int h = mConfiguredVideoSize.getHeight();
            int bitrate = (w >= 3840) ? (fps == 60 ? 60_000_000 : 40_000_000)
                    : (fps == 60 ? 24_000_000 : 16_000_000);

            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setVideoSize(w, h);
            recorder.setVideoFrameRate(fps);
            recorder.setVideoEncodingBitRate(bitrate);
            if (hasAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioEncodingBitRate(128_000);
                recorder.setAudioSamplingRate(48_000);
            }
            int hint = PreviewTransformMath.computeJpegOrientation(
                    mSensorOrientation, deviceOrientationDegrees, mActiveRequest.frontFacing);
            recorder.setOrientationHint(hint);
            ensurePersistentVideoSurfaceLocked();
            recorder.setInputSurface(mPersistentVideoSurface);
            recorder.prepare();
            recorder.start();

            mMediaRecorder = recorder;
            mVideoTarget = target;
            mIsRecording = true;

            mDevice.startRecording(
                    new CameraRecordingCallbackAdapter() {
                        @Override
                        public void onRecordingResult(RecordingResult recordingResult) {
                            Log.d(TAG, "onRecordingResult state="
                                    + (recordingResult != null
                                            ? recordingResult.getRecordingState() : -1));
                        }
                    },
                    mHandler);
            mListener.onRecordingStarted();
        } catch (Throwable t) {
            Log.e(TAG, "APS startRecording failed; falling back to plain Camera2", t);
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            MediaStoreSaver.finalizeVideoTarget(mAppContext, target, false);
            mMediaRecorder = null;
            mVideoTarget = null;
            mIsRecording = false;
            triggerFallbackLocked("APS video recording failed: " + t.getClass().getSimpleName());
        }
    }

    private void stopRecordingLocked() {
        if (!mIsRecording) {
            return;
        }
        mIsRecording = false;
        boolean keep = false;
        Uri savedUri = mVideoTarget != null ? mVideoTarget.uri : null;
        try {
            if (mDevice != null) {
                mDevice.stopRecording();
            }
        } catch (Throwable t) {
            Log.w(TAG, "device.stopRecording failed", t);
        }
        if (mMediaRecorder != null) {
            try {
                mMediaRecorder.stop();
                keep = true;
            } catch (Throwable t) {
                Log.w(TAG, "MediaRecorder.stop failed", t);
            } finally {
                try {
                    mMediaRecorder.reset();
                    mMediaRecorder.release();
                } catch (Throwable ignored) {
                }
                mMediaRecorder = null;
            }
        }
        MediaStoreSaver.finalizeVideoTarget(mAppContext, mVideoTarget, keep);
        mVideoTarget = null;
        mListener.onRecordingStopped(keep ? savedUri : null);
    }

    private void applyProParametersLocked(ProSettings pro) {
        if (mDevice == null || pro == null) {
            return;
        }
        try {
            if (pro.manualExposure) {
                mDevice.setParameter(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
                mDevice.setParameter(CaptureRequest.SENSOR_SENSITIVITY, pro.iso);
                mDevice.setParameter(CaptureRequest.SENSOR_EXPOSURE_TIME, pro.exposureTimeNs);
            } else {
                mDevice.setParameter(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                mDevice.setParameter(
                        CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, pro.evCompensation);
            }
            if (pro.manualFocus) {
                mDevice.setParameter(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
                mDevice.setParameter(CaptureRequest.LENS_FOCUS_DISTANCE, pro.focusDistance);
            } else {
                mDevice.setParameter(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            }
        } catch (Throwable t) {
            Log.w(TAG, "applyProParametersLocked failed", t);
        }
    }

    private void closeSessionLocked() {
        cancelCaptureTimeoutLocked();
        if (mIsRecording) {
            stopRecordingLocked();
        }
        mActivePreviewCallback = null;
        mPresenter.clearBuffer();
        if (mDevice != null) {
            safeCloseDevice(mDevice);
            mDevice = null;
        }
        mPresenter.detach();
    }

    private static void safeCloseDevice(CameraDeviceInterface device) {
        if (device == null) {
            return;
        }
        try {
            device.stopPreview();
        } catch (Throwable ignored) {
        }
        try {
            device.closeSession();
        } catch (Throwable ignored) {
        }
        try {
            device.close(true, false);
        } catch (Throwable ignored) {
        }
    }

    private void readCharacteristicsLocked(
            CameraDeviceInfoInterface info, SessionRequest request) {
        mSensorOrientation = request.frontFacing ? 270 : 90;
        mMinZoom = request.mode.minZoom(request.frontFacing);
        mMaxZoom = request.mode.maxZoom(request.frontFacing);
        mCharacteristics = null;
        if (info == null) {
            return;
        }
        try {
            CameraCharacteristics cc = info.getCameraCharacteristics();
            mCharacteristics = cc;
            if (cc != null) {
                Integer ori = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
                if (ori != null) {
                    mSensorOrientation = ori;
                }
                Range<Float> zRange = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                if (zRange != null) {
                    mMinZoom = Math.max(mMinZoom, zRange.getLower());
                    mMaxZoom = Math.min(mMaxZoom, zRange.getUpper());
                    if (mMaxZoom < mMinZoom) {
                        mMaxZoom = mMinZoom;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "readCharacteristicsLocked failed", t);
        }
    }

    private Size choosePreviewSize(CameraDeviceInfoInterface info, double targetAspect) {
        List<Size> list = null;
        if (info != null) {
            try {
                list = info.getSupportPreviewSize(ImageFormat.YUV_420_888);
            } catch (Throwable ignored) {
            }
        }
        if (list == null || list.isEmpty()) {
            return targetAspect > 1.5 ? new Size(1920, 1080) : new Size(1440, 1080);
        }
        PreviewTransformMath.Dim[] dims = new PreviewTransformMath.Dim[list.size()];
        for (int i = 0; i < list.size(); i++) {
            dims[i] = new PreviewTransformMath.Dim(list.get(i).getWidth(), list.get(i).getHeight());
        }
        PreviewTransformMath.Dim best =
                PreviewTransformMath.chooseBestPreviewSize(dims, targetAspect, 1920, 1440);
        return new Size(best.width, best.height);
    }

    private Size choosePictureSize(CameraDeviceInfoInterface info, double targetAspect) {
        List<Size> list = null;
        if (info != null) {
            try {
                list = info.getSupportPictureSize();
            } catch (Throwable ignored) {
            }
        }
        if (list == null || list.isEmpty()) {
            return mActiveRequest != null && mActiveRequest.frontFacing
                    ? new Size(3264, 2448)
                    : new Size(4096, 3072);
        }
        PreviewTransformMath.Dim[] dims = new PreviewTransformMath.Dim[list.size()];
        for (int i = 0; i < list.size(); i++) {
            dims[i] = new PreviewTransformMath.Dim(list.get(i).getWidth(), list.get(i).getHeight());
        }
        PreviewTransformMath.Dim best =
                PreviewTransformMath.chooseBestPictureSize(dims, targetAspect);
        return new Size(best.width, best.height);
    }

    private Size chooseVideoSize(CameraDeviceInfoInterface info, SessionRequest request) {
        if (request.video4k && !request.frontFacing && !request.superEisEnabled) {
            return new Size(3840, 2160);
        }
        return new Size(1920, 1080);
    }

    private void ensurePersistentVideoSurfaceLocked() {
        if (mPersistentVideoSurface == null || !mPersistentVideoSurface.isValid()) {
            releasePersistentVideoSurfaceLocked();
            mPersistentVideoSurface = MediaCodec.createPersistentInputSurface();
        }
    }

    private void releasePersistentVideoSurfaceLocked() {
        if (mPersistentVideoSurface != null) {
            try {
                mPersistentVideoSurface.release();
            } catch (Throwable ignored) {
            }
            mPersistentVideoSurface = null;
        }
    }

    private float clampToDeviceRange(float zoom) {
        if (Float.isNaN(zoom) || zoom < mMinZoom) {
            return mMinZoom;
        }
        if (zoom > mMaxZoom) {
            return mMaxZoom;
        }
        return zoom;
    }

    private void triggerFallbackLocked(String reason) {
        if (mFallbackSignaled) {
            return;
        }
        mFallbackSignaled = true;
        cancelCaptureTimeoutLocked();
        Log.w(TAG, "Falling back to plain Camera2: " + reason);
        closeSessionLocked();
        mListener.onSdkFallbackNeeded(reason);
    }

    private static void safeClosePreviewResult(
            CameraPreviewCallbackAdapter.PreviewResult pr) {
        try {
            pr.close();
        } catch (Throwable ignored) {
        }
    }

    private static int intOr(Integer v, int fallback) {
        return v != null ? v : fallback;
    }
}
