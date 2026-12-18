// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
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
import com.oplus.ocs.camera.appinterface.adapter.CameraAdapterUtils;
import com.oplus.ocs.camera.common.parameter.SdkCameraDeviceConfig;
import com.oplus.ocs.camera.common.surface.SurfaceWrapper;
import com.oplus.ocs.camera.common.util.CameraImage;
import com.oplus.ocs.camera.common.util.ErrorResult;
import com.oplus.ocs.camera.producer.info.CameraConfigHelper;

import org.vibeos.camera.core.CameraLens;
import org.vibeos.camera.core.CameraMode;
import org.vibeos.camera.core.CameraServiceLifecycle;
import org.vibeos.camera.core.ModeConfigBuilder;
import org.vibeos.camera.core.PreviewTransformMath;
import org.vibeos.camera.core.ShutterGatingController;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Sole VibeOS Camera engine, backed by stock {@code com.oplus.camera.unit.sdk.jar}
 * ({@link CameraUnitImpl}) + {@link ExtCamCmdDispatcher} (media.camera txn 10015) +
 * {@link HardwareBufferPresenter} (zero-copy APS preview rendering).
 *
 * <p>No fallback engine exists: all SDK, APS, capture, and recording errors are logged fully
 * under {@code VibeOSCamera} and surfaced directly to {@link CameraEngine.Listener}.
 */
public final class OplusCameraUnitEngine implements CameraEngine {
    private static final String TAG = "VibeOSCamera";
    private static final long CAPTURE_TIMEOUT_MS = 8_000L;

    // Process-scoped CameraUnitImpl singleton (matching stock OplusCamera's CameraUnitClient):
    // CameraUnitImpl.release() clears ContextHolder/ApsContextHolder to null BEFORE its
    // CameraHandlerThreads finish quitting, triggering NPE in ApsUtils.isSystemCamera().
    // Keeping the initialized SDK instance alive for the process lifetime and only closing
    // camera sessions per Activity avoids that race and speeds up warm starts.
    private static final Object sSdkLock = new Object();
    private static CameraUnitInterface sSharedCameraUnit;
    private static volatile boolean sApsConnected = false;
    private static volatile int sCachedSupportMask = -1;

    private static final CameraCharacteristics.Key<byte[]> KEY_CAM_CMD_SUPPORT_BYTES =
            new CameraCharacteristics.Key<>(
                    ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE, byte[].class);
    private static final CameraCharacteristics.Key<Integer> KEY_CAM_CMD_SUPPORT_INT =
            new CameraCharacteristics.Key<>(
                    ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE, Integer.class);

    // Stock SurfaceType constants (CameraDeviceConfig.CameraSurfaceType).
    private static final int SURFACE_TYPE_IMAGE_READER = ModeConfigBuilder.SURFACE_TYPE_IMAGE_READER;
    private static final int SURFACE_TYPE_RECORDING = ModeConfigBuilder.SURFACE_TYPE_RECORDING;
    private static final int SURFACE_TYPE_PREVIEW_IMAGE = ModeConfigBuilder.SURFACE_TYPE_PREVIEW_IMAGE;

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
    private static final String KEY_DEC_IDENTITY = "com.oplus.picture.identity";
    private static final String KEY_DEC_SHOW_HDR = "com.oplus.preview.show_hdr_icon";

    // Stock AF/AE region keys.
    private static final String KEY_AF_REGIONS = "com.oplus.preview.af.regions";
    private static final String KEY_AE_REGIONS = "com.oplus.preview.ae.regions";
    private static final String KEY_FOCUS_MODE = "com.oplus.preview.focus.mode";

    private final Context mAppContext;
    private final Listener mListener;
    private final ExtCamCmdDispatcher mExtCamCmd;
    private final HardwareBufferPresenter mPresenter = new HardwareBufferPresenter();
    private final ShutterGatingController mShutterGate = new ShutterGatingController(sApsConnected);
    private final HandlerThread mThread;
    private final Handler mHandler;
    private final AtomicLong mCaptureRequestSequence = new AtomicLong(1L);

    private CameraUnitInterface mCameraUnit;
    private boolean mSdkInitialized = false;
    private boolean mReleased = false;
    private List<CameraLens.DetectedLens> mDetectedLenses;

    private SessionRequest mActiveRequest;
    private String mActiveCameraType;
    private CameraDeviceInterface mDevice;
    private CameraCharacteristics mCharacteristics;
    private int mSensorOrientation = 90;
    private float mMinZoom = 1.0f;
    private float mMaxZoom = 1.0f;
    private float mCurrentZoom = 1.0f;
    private int mExpectedOpMode = 0x8001;
    private Size mConfiguredPreviewSize;
    private Size mConfiguredVideoSize;

    private volatile long mLatestPreviewTimestampNs = 0L;
    private volatile ExtCamCmdNative.PreEvDecision mLatestDecision = null;
    private volatile boolean mFirstPreviewNotified = false;
    private volatile boolean mLastHdrActive = false;

    private Surface mPersistentVideoSurface;
    private MediaRecorder mMediaRecorder;
    private MediaStoreSaver.VideoTarget mVideoTarget;
    private boolean mIsRecording = false;
    private int mSessionGeneration = 0;
    private CameraPreviewCallbackAdapter mActivePreviewCallback;
    /** Captures in flight by request tag (stock {@code CaptureProcessor.f15727x0}). */
    private final Map<Long, PendingCapture> mPendingCaptures = new LinkedHashMap<>();
    /** The capture still receiving frames (stock {@code mForegroundCaptureId}). */
    private PendingCapture mForegroundCapture;

    /** One capture in flight (stock {@code dn.c}): its frame timestamps route its JPEG back. */
    private static final class PendingCapture {
        final long requestTag;
        final int generation;
        final Set<Long> frameTimestamps = new HashSet<>();
        Runnable timeout;

        PendingCapture(long requestTag, int generation) {
            this.requestTag = requestTag;
            this.generation = generation;
        }
    }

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
            mExtCamCmd.sendUiEventZoom(ExtCamCmdNative.UI_EVENT_ZOOM_RATIO, clamped);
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
            clearPendingCapturesLocked();
            closeSessionLocked();
            mPresenter.release();
            releasePersistentVideoSurfaceLocked();
            // Do not call CameraUnitImpl.release(): it sets ContextHolder/ApsContextHolder to
            // null before ConsumerImpl's CameraHandlerThreads exit, crashing in
            // ApsUtils.isSystemCamera() -> CameraPerformance.disableKeyThreadValue().
            mCameraUnit = null;
            mSdkInitialized = false;
            mThread.quitSafely();
        });
    }

    /** Returns the cached runtime {@code com.oplus.cam.cmd.support.value} mask, or -1 if unread. */
    public static int getCachedExtCamCmdSupportMask() {
        return sCachedSupportMask;
    }

    private boolean ensureSdkInitializedLocked() {
        if (mSdkInitialized && mCameraUnit != null) {
            ensureExtCamCmdMaskLoadedLocked();
            return discoverLensesLocked();
        }
        synchronized (sSdkLock) {
            if (sSharedCameraUnit != null) {
                mCameraUnit = sSharedCameraUnit;
                mSdkInitialized = true;
                if (sApsConnected) {
                    mShutterGate.onApsConnected();
                }
                ensureExtCamCmdMaskLoadedLocked();
                return discoverLensesLocked();
            }
            try {
                mExtCamCmd.sendIoPriority();

                // Stock OplusCamera.apk (MyApplication.java:598 -> CameraConfig.java:82 ->
                // CameraUnitUtils.java:79) calls CameraAdapterUtils.initConfigData(context) BEFORE
                // CameraUnit.initialize(). CameraConfigHelper.parseCameraUnitConfig() skips this
                // for com.oplus.camera (CameraConfigHelper.java:267-269), leaving
                // ApsUtils.sVendorTagConfigMap null and disabling capture.surface.decision.support
                // and all 59 ODM vendor-tag configs if omitted.
                CameraAdapterUtils.initConfigData(mAppContext);

                CameraUnitInterface unit = new CameraUnitImpl();
                boolean authed = unit.checkAuthenticationPermission(mAppContext, "1.0", 1);
                Log.i(TAG, "CameraUnit SDK version=" + unit.getCameraUnitSDKVersion()
                        + " auth=" + authed);
                if (!authed) {
                    Log.e(TAG, "CameraUnit checkAuthenticationPermission returned false");
                    mListener.onSessionError(
                            CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                            "Camera SDK authentication failed",
                            false);
                    return false;
                }
                unit.initialize(mAppContext, () -> {
                    sApsConnected = true;
                    mShutterGate.onApsConnected();
                    Log.i(TAG, "APS connected");
                });
                sSharedCameraUnit = unit;
                mCameraUnit = unit;
                mSdkInitialized = true;
                logLoadedOdmConfigLocked();
            } catch (Throwable t) {
                if (isServiceRestartException(t)) {
                    Log.e(TAG, "CameraUnit SDK init failed while camera provider restarting", t);
                    mListener.onSessionError(
                            CameraServiceLifecycle.CAMERA_ERROR_SERVICE,
                            CameraServiceLifecycle.MSG_SERVICE_RESTARTED,
                            true);
                } else {
                    Log.e(TAG, "CameraUnit SDK initialization failed", t);
                    mListener.onSessionError(
                            CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                            "Camera SDK init failed",
                            false);
                }
                return false;
            }
        }
        ensureExtCamCmdMaskLoadedLocked();
        mExtCamCmd.sendPreOpen(ExtCamCmdNative.PRE_OPEN_DEFAULT_MODE);
        return discoverLensesLocked();
    }

    private void logLoadedOdmConfigLocked() {
        try {
            String surfaceDecision = CameraConfigHelper.getConfigValue(
                    ModeConfigBuilder.CONFIG_CAPTURE_SURFACE_DECISION_SUPPORT);
            String camCmd = CameraConfigHelper.getConfigValue(
                    ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE);
            String preCaptureHal = CameraConfigHelper.getConfigValue(
                    ModeConfigBuilder.CONFIG_SUPPORT_PRE_CAPTURE_FRAMES_IN_HAL);
            String captureMaxImages = CameraConfigHelper.getConfigValue(
                    ModeConfigBuilder.CONFIG_CAPTURE_MAX_IMAGES);
            String previewMaxImages = CameraConfigHelper.getConfigValue(
                    ModeConfigBuilder.CONFIG_PREVIEW_MAX_IMAGES);
            Log.i(TAG, "ODM config loaded: capture.surface.decision.support=" + surfaceDecision
                    + " cam.cmd.support.value=" + camCmd
                    + " pre.capture.frames.in.hal=" + preCaptureHal
                    + " capture.max.images=" + captureMaxImages
                    + " preview.max.images=" + previewMaxImages);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to read loaded ODM config values", t);
        }
    }

    private void ensureExtCamCmdMaskLoadedLocked() {
        if (mExtCamCmd.isSupportMaskLoaded()) {
            return;
        }
        if (sCachedSupportMask >= 0) {
            mExtCamCmd.setSupportMask(sCachedSupportMask);
            return;
        }
        int mask = -1;
        String source = null;
        try {
            String raw = CameraConfigHelper.getConfigValue(
                    ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE);
            if (raw != null && !raw.trim().isEmpty()) {
                mask = ExtCamCmdNative.parseSupportMask(raw);
                source = "CameraConfigHelper(" + raw.trim() + ")";
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to query CameraConfigHelper for "
                    + ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE, t);
        }
        if (mask < 0 && mCameraUnit != null) {
            for (String type : new String[] {
                    CameraMode.CAMERA_TYPE_REAR_SAT, CameraMode.CAMERA_TYPE_REAR_MAIN}) {
                try {
                    CameraDeviceInfoInterface info =
                            mCameraUnit.getCameraDeviceInfo(type, CameraMode.PHOTO.sdkModeName);
                    CameraCharacteristics cc = info != null ? info.getCameraCharacteristics() : null;
                    if (cc == null) {
                        continue;
                    }
                    byte[] rawBytes = cc.get(KEY_CAM_CMD_SUPPORT_BYTES);
                    if (rawBytes != null && rawBytes.length > 0) {
                        mask = ExtCamCmdNative.parseSupportMask(rawBytes);
                        source = "CameraCharacteristics[" + type + "](byte)";
                        break;
                    }
                    Integer rawInt = cc.get(KEY_CAM_CMD_SUPPORT_INT);
                    if (rawInt != null) {
                        mask = Math.max(0, rawInt);
                        source = "CameraCharacteristics[" + type + "](int)";
                        break;
                    }
                } catch (IllegalArgumentException e) {
                    // Vendor tag absent on this characteristics instance; try next.
                } catch (RuntimeException e) {
                    Log.w(TAG, "Failed to read " + ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE
                            + " from " + type + " characteristics", e);
                }
            }
        }
        if (mask >= 0) {
            sCachedSupportMask = mask;
            mExtCamCmd.setSupportMask(mask);
            Log.i(TAG, "ExtCamCmd support mask=" + mask + " from " + source);
        } else {
            Log.w(TAG, ExtCamCmdNative.KEY_CAM_CMD_SUPPORT_VALUE
                    + " unavailable from SDK config and characteristics; ExtCamCmd gated off");
            mExtCamCmd.setSupportMask(0);
        }
    }

    private boolean discoverLensesLocked() {
        if (mDetectedLenses != null && !mDetectedLenses.isEmpty()) {
            return true;
        }
        if (mCameraUnit == null) {
            return false;
        }
        try {
            List<String> types = mCameraUnit.getAllSupportCameraType();
            boolean rearHasFlash = false;
            boolean frontHasFlash = false;
            float rearMinZoom = 1.0f;

            String rearFlashType = null;
            if (types != null) {
                if (types.contains(CameraMode.CAMERA_TYPE_REAR_MAIN)) {
                    rearFlashType = CameraMode.CAMERA_TYPE_REAR_MAIN;
                } else if (types.contains(CameraMode.CAMERA_TYPE_REAR_SAT)) {
                    rearFlashType = CameraMode.CAMERA_TYPE_REAR_SAT;
                }
            }
            if (rearFlashType != null) {
                CameraDeviceInfoInterface rearInfo = mCameraUnit.getCameraDeviceInfo(
                        rearFlashType, CameraMode.PHOTO.sdkModeName);
                rearHasFlash = queryFlashAvailable(rearInfo, rearFlashType);
            }
            if (types != null && types.contains(CameraMode.CAMERA_TYPE_REAR_SAT)) {
                CameraDeviceInfoInterface satInfo = mCameraUnit.getCameraDeviceInfo(
                        CameraMode.CAMERA_TYPE_REAR_SAT, CameraMode.PHOTO.sdkModeName);
                float[] satZoom = queryZoomBounds(satInfo, CameraMode.CAMERA_TYPE_REAR_SAT);
                if (satZoom != null) {
                    rearMinZoom = satZoom[0];
                }
                if (!rearHasFlash) {
                    rearHasFlash = queryFlashAvailable(satInfo, CameraMode.CAMERA_TYPE_REAR_SAT);
                }
            }
            if (types != null && types.contains(CameraMode.CAMERA_TYPE_FRONT_MAIN)) {
                CameraDeviceInfoInterface frontInfo = mCameraUnit.getCameraDeviceInfo(
                        CameraMode.CAMERA_TYPE_FRONT_MAIN, CameraMode.PHOTO.sdkModeName);
                frontHasFlash = queryFlashAvailable(frontInfo, CameraMode.CAMERA_TYPE_FRONT_MAIN);
            }

            List<CameraLens.DetectedLens> detected =
                    CameraLens.discoverFromSdk(types, rearHasFlash, frontHasFlash, rearMinZoom);
            if (detected.isEmpty()) {
                Log.e(TAG, "CameraUnit SDK reported no supported cameras (types=" + types + ")");
                mListener.onSessionError(
                        CameraServiceLifecycle.CAMERA_ERROR_SERVICE,
                        CameraServiceLifecycle.MSG_SERVICE_RESTARTED,
                        true);
                return false;
            }
            mDetectedLenses = detected;
            Log.i(TAG, "CameraUnit SDK lenses=" + detected + " types=" + types);
            mListener.onLensesDetected(detected);
            return true;
        } catch (Throwable t) {
            boolean restart = isServiceRestartException(t);
            Log.e(TAG, "Failed to query CameraUnit SDK lenses (restart=" + restart + ")", t);
            mListener.onSessionError(
                    restart
                            ? CameraServiceLifecycle.CAMERA_ERROR_SERVICE
                            : CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                    restart
                            ? CameraServiceLifecycle.MSG_SERVICE_RESTARTED
                            : "Camera info query failed",
                    restart);
            return false;
        }
    }

    private boolean queryFlashAvailable(CameraDeviceInfoInterface info, String cameraType) {
        if (info == null) {
            return false;
        }
        try {
            CameraCharacteristics cc = info.getCameraCharacteristics();
            if (cc == null) {
                return false;
            }
            return Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read FLASH_INFO_AVAILABLE for " + cameraType, e);
            return false;
        }
    }

    private float[] queryZoomBounds(CameraDeviceInfoInterface info, String cameraType) {
        if (info == null) {
            return null;
        }
        try {
            Object rawRange = info.getPreviewParameterRange(ModeConfigBuilder.KEY_ZOOM_RATIO);
            if (rawRange instanceof List<?>) {
                List<?> list = (List<?>) rawRange;
                float min = Float.POSITIVE_INFINITY;
                float max = Float.NEGATIVE_INFINITY;
                for (Object item : list) {
                    if (item instanceof Number) {
                        float v = ((Number) item).floatValue();
                        if (!Float.isNaN(v) && !Float.isInfinite(v) && v > 0f) {
                            if (v < min) {
                                min = v;
                            }
                            if (v > max) {
                                max = v;
                            }
                        }
                    }
                }
                if (min <= max && Float.isFinite(min) && Float.isFinite(max)) {
                    return new float[] {min, max};
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read SDK zoom range for " + cameraType, e);
        }
        try {
            CameraCharacteristics cc = info.getCameraCharacteristics();
            if (cc != null) {
                Range<Float> zRange = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                if (zRange != null) {
                    return new float[] {zRange.getLower(), zRange.getUpper()};
                }
                Float maxDigital = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                if (maxDigital != null && maxDigital >= 1.0f) {
                    return new float[] {1.0f, maxDigital};
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read characteristics zoom range for " + cameraType, e);
        }
        return null;
    }

    private static boolean isServiceRestartException(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof CameraAccessException || cur instanceof IllegalArgumentException) {
                return true;
            }
        }
        return false;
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
        mShutterGate.onSessionOpening();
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
                            mShutterGate.onSessionConfigured();
                            startPreviewLocked(gen, request);
                        }

                        @Override
                        public void onSessionConfigureFail(ErrorResult errorResult) {
                            int code = errorResult != null ? errorResult.getErrorCode() : -1;
                            String info = errorResult != null ? errorResult.getErrorInfo() : "null";
                            Log.e(TAG, "onSessionConfigureFail code=" + code + " info=" + info
                                    + " raw=" + errorResult);
                            if (gen == mSessionGeneration && !mReleased) {
                                clearPendingCapturesLocked();
                                mShutterGate.onSessionClosed();
                                boolean restart =
                                        CameraServiceLifecycle.isServiceRestartErrorCode(code);
                                mListener.onSessionError(
                                        code, "Session configure failed", restart);
                            }
                        }

                        @Override
                        public void onCameraError(ErrorResult errorResult) {
                            int code = errorResult != null ? errorResult.getErrorCode() : -1;
                            String info = errorResult != null ? errorResult.getErrorInfo() : "null";
                            Log.e(TAG, "onCameraError code=" + code + " info=" + info
                                    + " raw=" + errorResult);
                            if (gen == mSessionGeneration && !mReleased) {
                                clearPendingCapturesLocked();
                                mShutterGate.onSessionClosed();
                                abortActiveRecordingOnDisconnectLocked();
                                mPresenter.clearBuffer();
                                mDevice = null;
                                boolean restart =
                                        CameraServiceLifecycle.isServiceRestartErrorCode(code);
                                if (restart) {
                                    mDetectedLenses = null;
                                }
                                mListener.onSessionError(
                                        code, "Camera error", restart);
                            }
                        }

                        @Override
                        public void onApsFrameworkError(String err, String msg) {
                            Log.e(TAG, "onApsFrameworkError err=" + err + " msg=" + msg);
                            if (gen == mSessionGeneration && !mReleased) {
                                clearPendingCapturesLocked();
                                mShutterGate.onCaptureAborted();
                                String shortMsg = (err != null && !err.isEmpty())
                                        ? "APS error: " + err
                                        : "APS framework error";
                                mListener.onSessionError(
                                        CameraServiceLifecycle.ERROR_APS_FRAMEWORK,
                                        shortMsg,
                                        false);
                            }
                        }

                        @Override
                        public void onCameraDisconnected() {
                            Log.w(TAG, "onCameraDisconnected (camera provider/HAL disconnected)");
                            if (gen == mSessionGeneration && !mReleased) {
                                clearPendingCapturesLocked();
                                mShutterGate.onSessionClosed();
                                abortActiveRecordingOnDisconnectLocked();
                                mPresenter.clearBuffer();
                                mDevice = null;
                                mDetectedLenses = null;
                                mListener.onSessionError(
                                        CameraServiceLifecycle.CAMERA_ERROR_SERVICE,
                                        CameraServiceLifecycle.MSG_SERVICE_RESTARTED,
                                        true);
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
            mListener.onSessionError(
                    CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                    "Open camera failed",
                    false);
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
            Size previewSize = choosePreviewSize(info, request.mode.sdkModeName, targetAspect);
            Size pictureSize = request.mode.isVideo
                    ? null
                    : choosePictureSize(info, request.mode.sdkModeName, 4.0 / 3.0);
            Size videoSize = request.mode.isVideo
                    ? chooseVideoSize(info, request)
                    : null;
            mConfiguredPreviewSize = previewSize;
            mConfiguredVideoSize = videoSize;

            ModeConfigBuilder.SessionOptions opts =
                    new ModeConfigBuilder.SessionOptions(
                            request.mode,
                            request.frontFacing,
                            clampToDeviceRange(request.zoomRatio),
                            request.flashMode,
                            request.hdrMode,
                            isPreviewHdrEnabled(request.mode, request.frontFacing),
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

            ModeConfigBuilder.SessionSurfaceSpec surfaces =
                    ModeConfigBuilder.buildSessionSurfaceSpec(
                            request.mode,
                            mActiveCameraType,
                            previewSize.getWidth(),
                            previewSize.getHeight(),
                            pictureSize != null ? pictureSize.getWidth() : 0,
                            pictureSize != null ? pictureSize.getHeight() : 0,
                            videoSize != null ? videoSize.getWidth() : 0,
                            videoSize != null ? videoSize.getHeight() : 0);

            // System-camera preview path: PREVIEW_IMAGE (5) so APS outputs HardwareBuffer
            // frames to onPreviewReceived(PreviewResult), matching stock OplusCamera
            // (fn/j.java:1794-1808, CameraDeviceConfigAdapter.java:31-50).
            SurfaceWrapper previewWrapper = new SurfaceWrapper(
                    null,
                    surfaces.preview.cameraType,
                    new Size(surfaces.preview.width, surfaces.preview.height),
                    surfaces.preview.format,
                    surfaces.preview.surfaceType);
            cfg.setPreviewSurfaces(Collections.singletonList(previewWrapper));

            if (surfaces.video != null) {
                ensurePersistentVideoSurfaceLocked();
                Size configuredVideo = new Size(surfaces.video.width, surfaces.video.height);
                SurfaceWrapper videoWrapper = new SurfaceWrapper(
                        mPersistentVideoSurface,
                        surfaces.video.cameraType,
                        configuredVideo,
                        surfaces.video.format,
                        surfaces.video.surfaceType);
                cfg.setVideoSurface(videoWrapper);
                cfg.setVideoSize(configuredVideo);
            } else if (surfaces.picture != null) {
                // Stock OplusCamera passes ImageFormat.YUV_420_888 (35) for APS still capture.
                SurfaceWrapper pictureWrapper = new SurfaceWrapper(
                        null,
                        surfaces.picture.cameraType,
                        new Size(surfaces.picture.width, surfaces.picture.height),
                        surfaces.picture.format,
                        surfaces.picture.surfaceType);
                cfg.setPictureSurfaces(Collections.singletonList(pictureWrapper));
            }

            Map<String, Object> configureParams = ModeConfigBuilder.buildConfigureParameters(opts);
            for (Map.Entry<String, Object> entry : configureParams.entrySet()) {
                cfg.setParameter(entry.getKey(), entry.getValue());
            }

            Log.i(TAG, "configure mode=" + request.mode.sdkModeName
                    + " cameraType=" + mActiveCameraType
                    + " opMode=0x" + Integer.toHexString(mExpectedOpMode)
                    + " preview=" + previewSize
                    + " picture=" + pictureSize
                    + " video=" + videoSize
                    + " zsl=" + ModeConfigBuilder.shouldEnableZsl(request.mode));
            device.configure(cfg.build());
        } catch (Throwable t) {
            boolean restart = isServiceRestartException(t);
            Log.e(TAG, "configureSessionLocked failed (restart=" + restart + ")", t);
            if (gen == mSessionGeneration) {
                if (restart) {
                    mDetectedLenses = null;
                }
                mListener.onSessionError(
                        restart
                                ? CameraServiceLifecycle.CAMERA_ERROR_SERVICE
                                : CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                        restart
                                ? CameraServiceLifecycle.MSG_SERVICE_RESTARTED
                                : "Session configure failed",
                        restart);
            }
        }
    }

    private void startPreviewLocked(int gen, SessionRequest request) {
        if (mDevice == null) {
            return;
        }
        if (mConfiguredPreviewSize == null) {
            Log.e(TAG, "startPreviewLocked called without configured preview size");
            if (gen == mSessionGeneration) {
                mListener.onSessionError(
                        CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                        "Preview size unavailable",
                        false);
            }
            return;
        }
        try {
            mCurrentZoom = clampToDeviceRange(request.zoomRatio);
            ModeConfigBuilder.SessionOptions opts =
                    new ModeConfigBuilder.SessionOptions(
                            request.mode,
                            request.frontFacing,
                            mCurrentZoom,
                            request.flashMode,
                            request.hdrMode,
                            isPreviewHdrEnabled(request.mode, request.frontFacing),
                            request.portraitBlurIndex,
                            request.videoFps,
                            request.video4k,
                            request.superEisEnabled,
                            request.ambientLux,
                            mConfiguredPreviewSize.getWidth(),
                            mConfiguredPreviewSize.getHeight());

            Map<String, Object> previewParams =
                    ModeConfigBuilder.buildPreviewParameters(
                            opts, request.deviceOrientationDegrees);
            for (Map.Entry<String, Object> entry : previewParams.entrySet()) {
                mDevice.setParameter(entry.getKey(), entry.getValue());
            }

            // Stock OplusCamera.apk BaseMode.java:2946, 2952, 2992, 3318 -> bo/o.java
            // (QComPlatformDiff): QCom SDK does not auto-set CONTROL_ENABLE_ZSL; app must set
            // it (and JPEG_ORIENTATION) on preview so Camera2Impl selects
            // TEMPLATE_ZERO_SHUTTER_LAG (5) instead of TEMPLATE_STILL_CAPTURE (2).
            if (request.mode.isVideo) {
                Range<Integer> fpsRange = new Range<>(opts.videoFps, opts.videoFps);
                mDevice.setParameter(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange);
            } else {
                int jpegOrientation = PreviewTransformMath.computeJpegOrientation(
                        mSensorOrientation, request.deviceOrientationDegrees, request.frontFacing);
                mDevice.setParameter(CaptureRequest.JPEG_ORIENTATION, jpegOrientation);
                mDevice.setParameter(
                        CaptureRequest.CONTROL_ENABLE_ZSL,
                        ModeConfigBuilder.shouldEnableZsl(request.mode));
                if (request.mode != CameraMode.PRO) {
                    mDevice.setParameter(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0);
                }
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
                    String apsInitFinish = previewResult.get(
                            ModeConfigBuilder.KEY_RESULT_APS_INIT_FINISH, String.class, null);
                    mShutterGate.onPreviewApsInitState(apsInitFinish);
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
                                        // Stock fn/g.java:149, 159: close HardwareBuffer wrapper
                                        // before closing PreviewResult to avoid CloseGuard leaks.
                                        safeCloseHardwareBuffer(hb);
                                        safeClosePreviewResult(previewResult);
                                    }
                                });
                    } else {
                        safeClosePreviewResult(previewResult);
                    }
                    if (!mFirstPreviewNotified) {
                        mFirstPreviewNotified = true;
                        mShutterGate.onFirstPreviewFrameDrawn();
                        try {
                            if (mDevice != null) {
                                mDevice.onFirstPreviewFrameDrawn();
                            }
                        } catch (Throwable ignored) {
                        }
                        mListener.onPreviewStarted(mExpectedOpMode, mMinZoom, mMaxZoom);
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
            mShutterGate.onPreviewStarted();
        } catch (Throwable t) {
            Log.e(TAG, "startPreviewLocked failed", t);
            if (gen == mSessionGeneration && !mFirstPreviewNotified) {
                mListener.onSessionError(
                        CameraServiceLifecycle.ERROR_SDK_UNAVAILABLE,
                        "Start preview failed",
                        false);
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
            long identity = longOr(pr.get(KEY_DEC_IDENTITY, Long.class, 0L), 0L);

            mLatestDecision = new ExtCamCmdNative.PreEvDecision(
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
                    masterPipe,
                    identity);

            boolean captureNotAllowed = Boolean.TRUE.equals(
                    pr.get(ModeConfigBuilder.KEY_DECISION_CAPTURE_NOT_ALLOWED,
                            Boolean.class, Boolean.FALSE));
            int forbiddenReason = intOr(
                    pr.get(ModeConfigBuilder.KEY_DECISION_CAPTURE_FORBIDDEN_REASON,
                            Integer.class, 0),
                    0);
            mShutterGate.onApsPreviewDecision(
                    mLatestDecision != null, captureNotAllowed, forbiddenReason);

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
            Log.e(TAG, "takePicture requested while SDK device not ready");
            mListener.onCaptureError(
                    CameraServiceLifecycle.ERROR_NOT_READY, "Camera not ready");
            return;
        }
        ShutterGatingController.GateResult gate = mShutterGate.checkReadyToCapture(true);
        if (!gate.allowed) {
            Log.i(TAG, "takePicture gated (" + gate.reason + "): " + gate.detail);
            mListener.onCaptureRejectedNotReady();
            return;
        }
        final int captureGen = mSessionGeneration;
        final long requestTag = mCaptureRequestSequence.getAndIncrement();
        try {
            // Send CMD_PRE_EVLIST + setPreCaptureParams(Bundle) before shutter when APS
            // preview decision requests ZSL pre-collection (stock BaseMode.java:10843-10886).
            ExtCamCmdNative.PreEvDecision decision = mLatestDecision;
            long ts = mLatestPreviewTimestampNs;
            boolean preEvSent = false;
            if (mActiveRequest.mode.supportsPreEvList() && decision != null) {
                if (mExtCamCmd.sendPreEvListSync(decision, ts)) {
                    mCameraUnit.setPreCaptureParams(buildPreCaptureBundle(decision, ts));
                    preEvSent = true;
                } else {
                    mCameraUnit.setPreCaptureParams(null);
                }
            } else {
                mCameraUnit.setPreCaptureParams(null);
            }

            boolean zslEnabled = ModeConfigBuilder.shouldEnableZsl(mActiveRequest.mode);
            final int jpegOrientation = PreviewTransformMath.computeJpegOrientation(
                    mSensorOrientation, deviceOrientationDegrees, mActiveRequest.frontFacing);
            final long decisionIdentity = decision != null ? decision.identity : 0L;

            // Stock OplusCamera.apk BaseMode.java:8080-8085 + jb/d1.java:2097-2104 +
            // CaptureProcessor.java:3673: set CONTROL_ENABLE_ZSL, unique REQUEST_TAG,
            // non-touch-down capture flag, and decision timestamp (when > 0).
            mDevice.setParameter(CaptureRequest.CONTROL_ENABLE_ZSL, zslEnabled);
            mDevice.setParameter(CaptureRequest.JPEG_ORIENTATION, jpegOrientation);
            Map<String, Object> takePicParams = ModeConfigBuilder.buildTakePictureParameters(
                    requestTag, decisionIdentity, deviceOrientationDegrees);
            for (Map.Entry<String, Object> entry : takePicParams.entrySet()) {
                mDevice.setParameter(entry.getKey(), entry.getValue());
            }

            Log.i(TAG, "takePicture mode=" + mActiveRequest.mode.sdkModeName
                    + " cameraType=" + mActiveCameraType
                    + " reqTag=" + requestTag
                    + " zsl=" + zslEnabled
                    + " preEvSent=" + preEvSent
                    + " ts=" + ts
                    + " decision=" + (decision != null
                            ? ("mf=" + decision.multiFrameCount
                                    + ",pre=" + decision.preCollectCount
                                    + ",feat=" + decision.featureType
                                    + ",brkt=" + decision.bracketMode
                                    + ",fmt=" + decision.requestFormat
                                    + ",id=" + decision.identity
                                    + ",ev=" + Arrays.toString(decision.captureEvList))
                            : "null"));

            final PendingCapture capture = new PendingCapture(requestTag, captureGen);
            capture.timeout = () -> {
                if (capture.generation != mSessionGeneration || mReleased) {
                    return;
                }
                Log.e(TAG, "APS capture reqTag=" + requestTag + " timed out after "
                        + CAPTURE_TIMEOUT_MS + "ms; calling abortCaptures()");
                // abortCaptures() aborts every capture in flight and resets
                // ProducerImpl.mbApsFinishAddFrame & mbTakingPicture so the session is not
                // left wedged (stock captureStateForceReset, CaptureProcessor.java:3970-3990).
                safeAbortCapturesLocked("capture timeout");
                clearPendingCapturesLocked();
                mShutterGate.onCaptureAborted();
                mListener.onCaptureError(
                        CameraServiceLifecycle.ERROR_CAPTURE_TIMEOUT,
                        "Capture timed out");
            };
            mPendingCaptures.put(requestTag, capture);
            mForegroundCapture = capture;
            mHandler.postDelayed(capture.timeout, CAPTURE_TIMEOUT_MS);

            mShutterGate.onCaptureSubmitted(requestTag);
            mListener.onCaptureStarted();
            mDevice.takePicture(mPictureDispatcher, mHandler);
        } catch (Throwable t) {
            PendingCapture capture = mPendingCaptures.get(requestTag);
            if (capture != null) {
                finishPendingCaptureLocked(capture);
            }
            mShutterGate.onCaptureFailed(requestTag);
            Log.e(TAG, "APS takePicture threw", t);
            mListener.onCaptureError(
                    CameraServiceLifecycle.ERROR_CAPTURE_FAILED,
                    "Capture error: " + t.getClass().getSimpleName());
        }
    }

    /**
     * The one picture callback given to every {@code takePicture}, as stock gives its
     * dispatcher ({@code CaptureProcessor.java:1565}): the SDK keeps a single
     * {@code ConsumerImpl.mCameraPictureCallbackAdapter}, replaced on each call, so callbacks of
     * a capture that moved to the background arrive on the newest callback. Frames go to the
     * foreground capture; images are matched to their capture by timestamp (stock
     * {@code CaptureProcessor.k(Long)}, {@code :550-562}, timestamps recorded in
     * {@code onDeviceCaptureStarted}, {@code :2342}).
     */
    private final CameraPictureCallbackAdapter mPictureDispatcher =
            new CameraPictureCallbackAdapter() {
                // The SDK reports each frame of a capture here (also via the (J) overload);
                // the APS JPEG carries the timestamp of its capture's first frame.
                @Override
                public void onCaptureStarted(CaptureRequest captureRequest, long timestamp,
                        int frameIndex, int frameNum) {
                    PendingCapture capture = mForegroundCapture;
                    if (capture == null || capture.generation != mSessionGeneration) {
                        Log.w(TAG, "onCaptureStarted ts=" + timestamp + " frame=" + frameNum
                                + " index=" + frameIndex + " with no foreground capture");
                        return;
                    }
                    capture.frameTimestamps.add(timestamp);
                    Log.i(TAG, "onCaptureStarted reqTag=" + capture.requestTag
                            + " ts=" + timestamp + " index=" + frameIndex + " frame=" + frameNum);
                }

                @Override
                public void onFinishAddFrame(PictureResult pictureResult) {
                    PendingCapture capture = mForegroundCapture;
                    if (capture == null || capture.generation != mSessionGeneration
                            || mReleased) {
                        return;
                    }
                    Log.i(TAG, "APS onFinishAddFrame reqTag=" + capture.requestTag);
                    // Stock CaptureProcessor.java:2986-2997: with CamCmdUtil.a(3) the capture
                    // moves to the background (moveCaptureToBackground, :2231) and the shutter
                    // is free while APS finishes the JPEG.
                    if (mShutterGate.onFinishAddFrame(
                            capture.requestTag, mExtCamCmd.isCamCmdSupported(3))) {
                        mForegroundCapture = null;
                        Log.i(TAG, "moveCaptureToBackground reqTag=" + capture.requestTag
                                + ", " + mPendingCaptures.size() + " capture(s) in flight");
                        mListener.onCaptureMovedToBackground();
                    }
                }

                @Override
                public void onImageReceived(CameraImage cameraImage) {
                    if (mReleased) {
                        return;
                    }
                    long ts = cameraImage != null ? cameraImage.getTimestamp() : -1L;
                    PendingCapture capture = findCaptureForImageLocked(ts);
                    if (capture == null) {
                        // Stock CaptureProcessor.java:537-538: no listener owns the image.
                        Log.e(TAG, "APS image ts=" + ts + " matches no capture in flight "
                                + mPendingCaptures.keySet());
                        return;
                    }
                    finishPendingCaptureLocked(capture);
                    if (capture.generation != mSessionGeneration) {
                        return;
                    }
                    final boolean foreground =
                            mShutterGate.onCaptureImageReceived(capture.requestTag);
                    byte[] bytes = readJpeg(cameraImage);
                    if (bytes == null || bytes.length == 0) {
                        Log.e(TAG, "APS onImageReceived returned empty image reqTag="
                                + capture.requestTag);
                        mListener.onCaptureError(
                                CameraServiceLifecycle.ERROR_EMPTY_IMAGE,
                                "Empty image returned");
                        return;
                    }
                    Log.i(TAG, "APS image reqTag=" + capture.requestTag + " ts=" + ts
                            + " foreground=" + foreground);
                    mListener.onPhotoCaptured(bytes, cameraImage.getOrientation(), foreground);
                }

                @Override
                public void onCaptureFailed(
                        CaptureRequest captureRequest, PictureResult pictureResult) {
                    PendingCapture capture = latestPendingCaptureLocked();
                    Log.e(TAG, "APS onCaptureFailed request=" + captureRequest
                            + " result=" + pictureResult + " reqTag="
                            + (capture != null ? capture.requestTag : "none"));
                    failCaptureLocked(capture, "Capture failed");
                }

                @Override
                public void onCaptureFailed(
                        CaptureRequest captureRequest,
                        PictureResult pictureResult,
                        int requestId) {
                    Log.e(TAG, "APS onCaptureFailed requestId=" + requestId);
                    onCaptureFailed(captureRequest, pictureResult);
                }

                @Override
                public void onPictureCaptureBufferLost(
                        CaptureRequest captureRequest, Surface surface, long frameNumber) {
                    // Matches stock ConsumerImpl.java:3238: log buffer loss; no retry or
                    // fallback path.
                    Log.w(TAG, "onPictureCaptureBufferLost frame=" + frameNumber
                            + " surface=" + surface);
                }

                @Override
                public void onPictureCaptureSequenceAborted(int sequenceId) {
                    PendingCapture capture = latestPendingCaptureLocked();
                    Log.e(TAG, "onPictureCaptureSequenceAborted sequenceId=" + sequenceId
                            + " reqTag=" + (capture != null ? capture.requestTag : "none"));
                    failCaptureLocked(capture, "Capture aborted");
                }
            };

    /**
     * A failure carries no image or timestamp. Stock attributes it to the capture whose
     * callback it reached ({@code CaptureProcessor.b}, {@code :318-336}); as the SDK keeps
     * only the newest callback, that is the most recently submitted capture.
     */
    private PendingCapture latestPendingCaptureLocked() {
        PendingCapture latest = null;
        for (PendingCapture c : mPendingCaptures.values()) {
            latest = c;
        }
        return latest;
    }

    private void failCaptureLocked(PendingCapture capture, String message) {
        if (capture == null || mReleased) {
            return;
        }
        finishPendingCaptureLocked(capture);
        if (capture.generation != mSessionGeneration) {
            return;
        }
        mShutterGate.onCaptureFailed(capture.requestTag);
        mListener.onCaptureError(CameraServiceLifecycle.ERROR_CAPTURE_FAILED, message);
    }

    private PendingCapture findCaptureForImageLocked(long timestamp) {
        for (PendingCapture c : mPendingCaptures.values()) {
            if (c.frameTimestamps.contains(timestamp)) {
                return c;
            }
        }
        return null;
    }

    private void finishPendingCaptureLocked(PendingCapture capture) {
        mHandler.removeCallbacks(capture.timeout);
        mPendingCaptures.remove(capture.requestTag);
        if (mForegroundCapture == capture) {
            mForegroundCapture = null;
        }
    }

    /** Drops every capture in flight (session closed, errors, abortCaptures()). */
    private void clearPendingCapturesLocked() {
        for (PendingCapture c : mPendingCaptures.values()) {
            mHandler.removeCallbacks(c.timeout);
        }
        mPendingCaptures.clear();
        mForegroundCapture = null;
    }

    private void safeAbortCapturesLocked(String reason) {
        if (mDevice == null) {
            return;
        }
        try {
            mDevice.abortCaptures();
        } catch (Throwable t) {
            Log.w(TAG, "abortCaptures failed (" + reason + ")", t);
        }
    }

    private static Bundle buildPreCaptureBundle(
            ExtCamCmdNative.PreEvDecision d, long touchTimestampNs) {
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
        if (mDevice == null || mActiveRequest == null
                || !mActiveRequest.mode.isVideo || mConfiguredVideoSize == null) {
            Log.e(TAG, "startRecording requested while SDK video session not ready");
            mListener.onCaptureError(
                    CameraServiceLifecycle.ERROR_NOT_READY, "Video camera not ready");
            return;
        }
        MediaStoreSaver.VideoTarget target =
                MediaStoreSaver.openVideoTarget(mAppContext, explicitVideoUri);
        if (target == null) {
            Log.e(TAG, "Cannot create output video file");
            mListener.onCaptureError(
                    CameraServiceLifecycle.ERROR_RECORDING_FAILED,
                    "Cannot create video file");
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
            int bitrate = ModeConfigBuilder.computeVideoBitrate(w >= 3840, fps);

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

            // Stock OplusCamera.apk ym/i2.java:108-139: set target FPS range, direct-recorder
            // flags, call SDK startRecording() to attach surface_key_recording, then start encoder.
            mDevice.setParameter(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new Range<>(fps, fps));
            mDevice.setParameter(ModeConfigBuilder.KEY_VIDEO_CODEC_USE_PREVIEW, Boolean.FALSE);
            mDevice.setParameter(ModeConfigBuilder.KEY_VIDEO_EIS_RECORD_STATE, null);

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

            recorder.start();

            mMediaRecorder = recorder;
            mVideoTarget = target;
            mIsRecording = true;
            Log.i(TAG, "startRecording video=" + w + "x" + h + "@" + fps + "bps=" + bitrate);
            mListener.onRecordingStarted();
        } catch (Throwable t) {
            Log.e(TAG, "APS startRecording failed", t);
            try {
                if (mDevice != null) {
                    mDevice.stopRecording();
                }
            } catch (Throwable ignored) {
            }
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            MediaStoreSaver.finalizeVideoTarget(mAppContext, target, false);
            mMediaRecorder = null;
            mVideoTarget = null;
            mIsRecording = false;
            mListener.onCaptureError(
                    CameraServiceLifecycle.ERROR_RECORDING_FAILED,
                    "Recording failed: " + t.getClass().getSimpleName());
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
                // Stock hn/b0.java:774 + SDK VideoMode.STOP_RECORDING sends KEY_END_OF_STREAM={1}.
                mDevice.setParameter(ModeConfigBuilder.KEY_VIDEO_EIS_RECORD_STATE, 0);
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

    private void abortActiveRecordingOnDisconnectLocked() {
        if (!mIsRecording) {
            return;
        }
        mIsRecording = false;
        boolean keep = false;
        if (mMediaRecorder != null) {
            try {
                mMediaRecorder.stop();
                keep = true;
            } catch (Throwable ignored) {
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
        clearPendingCapturesLocked();
        mShutterGate.onSessionClosed();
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
        mCharacteristics = null;
        if (info == null) {
            throw new IllegalStateException(
                    "CameraDeviceInfoInterface is null for "
                            + mActiveCameraType + "/" + request.mode.sdkModeName);
        }
        CameraCharacteristics cc = info.getCameraCharacteristics();
        if (cc == null) {
            throw new IllegalStateException(
                    "CameraCharacteristics is null for "
                            + mActiveCameraType + "/" + request.mode.sdkModeName);
        }
        mCharacteristics = cc;
        Integer ori = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
        if (ori == null) {
            throw new IllegalStateException(
                    "SENSOR_ORIENTATION missing for " + mActiveCameraType);
        }
        mSensorOrientation = ori;

        float[] bounds = queryZoomBounds(info, mActiveCameraType);
        if (bounds != null) {
            mMinZoom = bounds[0];
            mMaxZoom = bounds[1];
        } else {
            Log.w(TAG, "No zoom ratio range reported for "
                    + mActiveCameraType + "/" + request.mode.sdkModeName + "; defaulting to 1.0x");
            mMinZoom = 1.0f;
            mMaxZoom = 1.0f;
        }
    }

    private Size choosePreviewSize(
            CameraDeviceInfoInterface info, String modeName, double targetAspect) {
        List<Size> list;
        try {
            // CameraDeviceInfoImpl.getSupportPreviewSize(int) expects a CameraSurfaceType
            // constant (SURFACE_TYPE_PREVIEW_IMAGE = 5 -> SurfaceHolder.class), NOT ImageFormat.
            list = info.getSupportPreviewSize(SURFACE_TYPE_PREVIEW_IMAGE);
        } catch (RuntimeException e) {
            Log.e(TAG, "getSupportPreviewSize failed for " + mActiveCameraType + "/" + modeName, e);
            throw new IllegalStateException("getSupportPreviewSize failed", e);
        }
        if (list == null || list.isEmpty()) {
            Log.e(TAG, "getSupportPreviewSize returned empty list for "
                    + mActiveCameraType + "/" + modeName);
            throw new IllegalStateException("No supported preview sizes");
        }
        PreviewTransformMath.Dim[] dims = toDims(list);
        PreviewTransformMath.Dim best =
                PreviewTransformMath.chooseBestPreviewSize(dims, targetAspect, 1920, 1440);
        if (best == null) {
            Log.e(TAG, "No valid preview size in SDK list for "
                    + mActiveCameraType + "/" + modeName + ": " + list);
            throw new IllegalStateException("No valid preview size");
        }
        return new Size(best.width, best.height);
    }

    private Size choosePictureSize(
            CameraDeviceInfoInterface info, String modeName, double targetAspect) {
        List<Size> list;
        try {
            list = info.getSupportPictureSize();
        } catch (RuntimeException e) {
            Log.e(TAG, "getSupportPictureSize failed for " + mActiveCameraType + "/" + modeName, e);
            throw new IllegalStateException("getSupportPictureSize failed", e);
        }
        if (list == null || list.isEmpty()) {
            Log.e(TAG, "getSupportPictureSize returned empty list for "
                    + mActiveCameraType + "/" + modeName);
            throw new IllegalStateException("No supported picture sizes");
        }
        PreviewTransformMath.Dim[] dims = toDims(list);
        PreviewTransformMath.Dim best =
                PreviewTransformMath.chooseBestPictureSize(dims, targetAspect);
        if (best == null) {
            Log.e(TAG, "No valid picture size in SDK list for "
                    + mActiveCameraType + "/" + modeName + ": " + list);
            throw new IllegalStateException("No valid picture size");
        }
        return new Size(best.width, best.height);
    }

    private Size chooseVideoSize(CameraDeviceInfoInterface info, SessionRequest request) {
        String stabMode;
        if (request.superEisEnabled) {
            stabMode = request.frontFacing
                    ? ModeConfigBuilder.VIDEO_STAB_SUPER_FRONT
                    : ModeConfigBuilder.VIDEO_STAB_SUPER;
        } else {
            stabMode = ModeConfigBuilder.VIDEO_STAB_STANDARD;
        }
        Map<String, String> features = Collections.singletonMap(
                ModeConfigBuilder.KEY_VIDEO_STABILIZATION, stabMode);
        List<Size> list = null;
        try {
            // VideoMode populates mSupportVideoSizeList via getSupportVideoSize(configFeatures)
            // from camera_unit_config's mode_type_feature_max_video_size.
            list = info.getSupportVideoSize(features);
        } catch (RuntimeException e) {
            Log.e(TAG, "getSupportVideoSize(features) failed for " + mActiveCameraType, e);
        }
        if (list == null || list.isEmpty()) {
            try {
                list = info.getSupportVideoSize();
            } catch (RuntimeException e) {
                Log.e(TAG, "getSupportVideoSize() failed for " + mActiveCameraType, e);
            }
        }
        if (list == null || list.isEmpty()) {
            CameraCharacteristics cc = info.getCameraCharacteristics();
            StreamConfigurationMap map = cc != null
                    ? cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    : null;
            Size[] recorderSizes = map != null ? map.getOutputSizes(MediaRecorder.class) : null;
            if (recorderSizes != null && recorderSizes.length > 0) {
                list = Arrays.asList(recorderSizes);
            }
        }
        if (list == null || list.isEmpty()) {
            Log.e(TAG, "No supported video sizes reported for " + mActiveCameraType);
            throw new IllegalStateException("No supported video sizes");
        }
        boolean prefer4k = request.video4k && !request.frontFacing && !request.superEisEnabled;
        PreviewTransformMath.Dim best =
                PreviewTransformMath.chooseBestVideoSize(toDims(list), prefer4k);
        if (best == null) {
            Log.e(TAG, "No valid video size in SDK list for " + mActiveCameraType + ": " + list);
            throw new IllegalStateException("No valid video size");
        }
        return new Size(best.width, best.height);
    }

    private static PreviewTransformMath.Dim[] toDims(List<Size> sizes) {
        PreviewTransformMath.Dim[] dims = new PreviewTransformMath.Dim[sizes.size()];
        for (int i = 0; i < sizes.size(); i++) {
            Size s = sizes.get(i);
            dims[i] = s != null ? new PreviewTransformMath.Dim(s.getWidth(), s.getHeight()) : null;
        }
        return dims;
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

    private static void safeCloseHardwareBuffer(HardwareBuffer hb) {
        if (hb == null) {
            return;
        }
        try {
            if (!hb.isClosed()) {
                hb.close();
            }
        } catch (Throwable ignored) {
        }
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

    private static long longOr(Long v, long fallback) {
        return v != null ? v : fallback;
    }

    /**
     * Stock OplusCamera {@code eo.k0.h(mode)} (PreviewHDRControl.isCapModeSupportHDR), sent as
     * PREVIEW_HDR_ENABLE by every buildSession ({@code BaseMode.N7()}): preview HDR is on when
     * {@code com.oplus.camera.preview.hdr.support} is true and the mode is listed in
     * {@code com.oplus.camera.preview.hdr.cap.mode.value}, or for front portrait when
     * {@code com.oplus.camera.preview.hdr.front.portrait.support} (default true) also holds. The
     * video term needs the user's video HDR switch (stock {@code P_HDR}, default off), which this
     * app does not offer, so it is off here as in stock by default. The camera is always entered
     * from the main menu (IS_FROM_MAIN_MENU) and there is no underwater mode.
     *
     * <p>ULTRA_HDR_ENABLE is not sent: stock sends it only from the hdr_all_route feature
     * ({@code xd.b}), which odm camera_unit_feature_config.protobuf registers for
     * under_water_mode alone, and from the video HDR feature ({@code vd.i}). Photo-mode Ultra
     * HDR JPEGs are encoded by APS with the TurboHDR gain map; with ULTRA_HDR_ENABLE on, APS
     * instead expects the HDR-transform gain map, which photo captures never produce, and
     * jpegrCodec fails (encodeJPEGR -10001) leaving a raw YUV result.
     */
    private static boolean isPreviewHdrEnabled(CameraMode mode, boolean frontFacing) {
        String support = CameraConfigHelper.getConfigValue("com.oplus.camera.preview.hdr.support");
        String modes = CameraConfigHelper.getConfigValue("com.oplus.camera.preview.hdr.cap.mode.value");
        String frontPortrait = CameraConfigHelper.getConfigValue(
                "com.oplus.camera.preview.hdr.front.portrait.support");
        boolean supported = parseConfigBoolean(support, false);
        boolean capModes = supported && modes != null && !modes.isEmpty()
                && java.util.Arrays.asList(modes.split(",")).contains(mode.appModeName);
        boolean frontPortraitHdr = supported && parseConfigBoolean(frontPortrait, true)
                && frontFacing && mode == CameraMode.PORTRAIT;
        boolean enabled = capModes || frontPortraitHdr;
        Log.i(TAG, "preview HDR: mode=" + mode.appModeName + " preview.hdr.support=" + support
                + " cap.mode.value=" + modes + " front.portrait.support=" + frontPortrait
                + " -> PREVIEW_HDR_ENABLE=" + enabled);
        return enabled;
    }

    /** Stock {@code CameraConfig.d()}: "true"/"false", otherwise a byte > 0; empty or unparsable gives the default. */
    private static boolean parseConfigBoolean(String value, boolean def) {
        if (value == null || value.isEmpty()) {
            return def;
        }
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return Boolean.parseBoolean(value);
        }
        try {
            return Byte.parseByte(value) > 0;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /**
     * The encoded picture of an APS result, as stock OplusCamera saves it (gn/o.java saveFinal):
     * when the CameraImage carries a HardwareBuffer the JPEG is its first getDataSize() bytes,
     * read with the stock FormatConverter, and the buffer is then closed (util/Util.java:1607);
     * otherwise the image bytes are the picture.
     */
    private static byte[] readJpeg(com.oplus.ocs.camera.common.util.CameraImage image) {
        HardwareBuffer buffer = image.getHardwareBuffer();
        if (buffer == null || buffer.isClosed()) {
            return image.getImage();
        }
        long dataSize = image.getDataSize();
        Log.i(TAG, "APS image in HardwareBuffer format=" + image.getFormat()
                + " dataSize=" + dataSize);
        try {
            return com.oplus.camera.jni.FormatConverter.getDataFromHardwareBuffer(buffer, dataSize);
        } finally {
            com.oplus.camera.jni.FormatConverter.closeHardwareBuffer(buffer);
        }
    }
}
