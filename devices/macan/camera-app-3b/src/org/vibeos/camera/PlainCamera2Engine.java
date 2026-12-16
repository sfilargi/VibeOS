// SPDX-License-Identifier: Apache-2.0
package org.vibeos.camera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaCodec;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import org.vibeos.camera.core.CameraMode;
import org.vibeos.camera.core.ModeConfigBuilder;
import org.vibeos.camera.core.PreviewTransformMath;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Clean-room standard Android Camera2 fallback engine used automatically if
 * {@code com.oplus.camera.unit.sdk.jar} is unavailable or fails during open/configure.
 *
 * <p>Uses standard {@link SessionConfiguration#SESSION_REGULAR} with no OEM vendor tags
 * so it can never crash {@code cameraserver} even on minimal or degraded builds.
 */
public final class PlainCamera2Engine implements CameraEngine {
    private static final String TAG = "VibeOSPlainCam2";
    private static final int MIN_SETTLE_PREVIEW_FRAMES = 3;
    private static final long MAX_SETTLE_DELAY_MS = 350L;

    private final Context mAppContext;
    private final CameraManager mCameraManager;
    private final Listener mListener;
    private final HandlerThread mThread;
    private final Handler mHandler;

    private SessionRequest mActiveRequest;
    private CameraDevice mCameraDevice;
    private CameraCaptureSession mSession;
    private CameraCharacteristics mCharacteristics;
    private CaptureRequest.Builder mPreviewBuilder;
    private ImageReader mJpegReader;

    private Surface mPersistentVideoSurface;
    private MediaRecorder mMediaRecorder;
    private MediaStoreSaver.VideoTarget mVideoTarget;
    private Size mVideoSize = new Size(1920, 1080);

    private int mSensorOrientation = 90;
    private float mMinZoom = 1.0f;
    private float mMaxZoom = 1.0f;
    private float mCurrentZoom = 1.0f;
    private String mFlashMode = ModeConfigBuilder.VALUE_OFF;
    private ProSettings mProSettings = ProSettings.auto();
    private boolean mIsRecording = false;
    private boolean mReleased = false;
    private volatile boolean mSeparateUltraWideActive = false;
    private int mSessionGeneration = 0;
    private int mPreviewFramesCompleted = 0;
    private boolean mHasDeferredCapture = false;
    private int mDeferredCaptureOrientation = 0;
    private Runnable mDeferredCaptureRunnable;

    private final CameraCaptureSession.CaptureCallback mPreviewCaptureCallback =
            new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureCompleted(
                        CameraCaptureSession session,
                        CaptureRequest request,
                        TotalCaptureResult result) {
                    if (session != mSession || mReleased) {
                        return;
                    }
                    mPreviewFramesCompleted++;
                    if (mHasDeferredCapture && mPreviewFramesCompleted >= MIN_SETTLE_PREVIEW_FRAMES) {
                        int orientation = mDeferredCaptureOrientation;
                        cancelDeferredCaptureLocked();
                        executeStillCaptureLocked(orientation);
                    }
                }
            };

    public PlainCamera2Engine(Context context, Listener listener) {
        mAppContext = context.getApplicationContext();
        mCameraManager = (CameraManager) mAppContext.getSystemService(Context.CAMERA_SERVICE);
        mListener = listener;
        mThread = new HandlerThread("VibeOSPlainCam2Thread");
        mThread.start();
        mHandler = new Handler(mThread.getLooper());
    }

    @Override
    public boolean isUsingOplusSdk() {
        return false;
    }

    @Override
    public boolean isSeparateUltraWideSession() {
        return mSeparateUltraWideActive;
    }

    @Override
    public void openSession(SessionRequest request) {
        mHandler.post(() -> openSessionLocked(request));
    }

    @Override
    public void setZoom(float zoomRatio, boolean fromPinch) {
        mHandler.post(() -> {
            mCurrentZoom = clampZoom(zoomRatio);
            applyPreviewSettingsLocked();
        });
    }

    @Override
    public void notifyZoomGesture(int uiEventOrdinal, float zoomRatio) {
        // Plain Camera2 does not use OEM ExtCamCmd.
    }

    @Override
    public void setFlashMode(String flashMode) {
        mHandler.post(() -> {
            mFlashMode = flashMode != null ? flashMode : ModeConfigBuilder.VALUE_OFF;
            applyPreviewSettingsLocked();
        });
    }

    @Override
    public void setHdrMode(String hdrMode) {
        // Plain Camera2 has no APS HDR mode.
    }

    @Override
    public void setBokehIndex(int blurIndex) {
        // Plain Camera2 has no APS bokeh.
    }

    @Override
    public void setProSettings(ProSettings proSettings) {
        mHandler.post(() -> {
            mProSettings = proSettings != null ? proSettings : ProSettings.auto();
            applyPreviewSettingsLocked();
        });
    }

    @Override
    public void triggerAutoFocus(float normalizedX, float normalizedY) {
        mHandler.post(() -> {
            if (mSession == null || mPreviewBuilder == null || mCharacteristics == null) {
                return;
            }
            Rect active = mCharacteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (active == null) {
                return;
            }
            int cx = active.left + Math.round(normalizedX * active.width());
            int cy = active.top + Math.round(normalizedY * active.height());
            int half = Math.max(50, Math.min(active.width(), active.height()) / 12);
            Rect rect = new Rect(
                    Math.max(active.left, cx - half),
                    Math.max(active.top, cy - half),
                    Math.min(active.right, cx + half),
                    Math.min(active.bottom, cy + half));
            MeteringRectangle[] regions = {
                new MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX)
            };
            try {
                mPreviewBuilder.set(CaptureRequest.CONTROL_AF_REGIONS, regions);
                mPreviewBuilder.set(CaptureRequest.CONTROL_AE_REGIONS, regions);
                mPreviewBuilder.set(
                        CaptureRequest.CONTROL_AF_TRIGGER,
                        CaptureRequest.CONTROL_AF_TRIGGER_START);
                mSession.capture(mPreviewBuilder.build(), null, mHandler);
                mPreviewBuilder.set(
                        CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
                mSession.setRepeatingRequest(mPreviewBuilder.build(), null, mHandler);
            } catch (CameraAccessException | IllegalStateException e) {
                Log.w(TAG, "triggerAutoFocus failed", e);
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
            closeSessionLocked();
            releasePersistentVideoSurfaceLocked();
            mThread.quitSafely();
        });
    }

    private void openSessionLocked(SessionRequest request) {
        if (mReleased || request == null || mCameraManager == null) {
            return;
        }
        if (mAppContext.checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            mListener.onFatalError("Camera permission not granted");
            return;
        }
        final int gen = ++mSessionGeneration;
        closeSessionLocked();
        mActiveRequest = request;
        mFlashMode = request.flashMode != null ? request.flashMode : ModeConfigBuilder.VALUE_OFF;
        mProSettings = request.proSettings != null ? request.proSettings : ProSettings.auto();

        SelectedCamera selected = selectCamera(request.frontFacing, request.proUltraWide);
        if (selected == null) {
            mSeparateUltraWideActive = false;
            mListener.onFatalError("No suitable camera found");
            return;
        }
        String cameraId = selected.cameraId;
        mSeparateUltraWideActive = selected.isSeparateUltraWide;
        try {
            mCharacteristics = mCameraManager.getCameraCharacteristics(cameraId);
            Integer ori = mCharacteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
            mSensorOrientation = ori != null ? ori : (request.frontFacing ? 270 : 90);
            Range<Float> zRange =
                    mCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            mMinZoom = zRange != null ? zRange.getLower() : 1.0f;
            mMaxZoom = zRange != null ? zRange.getUpper() : 1.0f;
            mCurrentZoom = clampZoom(request.zoomRatio);

            mCameraManager.openCamera(
                    cameraId,
                    new CameraDevice.StateCallback() {
                        @Override
                        public void onOpened(CameraDevice camera) {
                            if (gen != mSessionGeneration || mReleased) {
                                camera.close();
                                return;
                            }
                            mCameraDevice = camera;
                            createSessionLocked(gen, request, camera);
                        }

                        @Override
                        public void onDisconnected(CameraDevice camera) {
                            camera.close();
                            if (gen == mSessionGeneration) {
                                mCameraDevice = null;
                            }
                        }

                        @Override
                        public void onError(CameraDevice camera, int error) {
                            camera.close();
                            if (gen == mSessionGeneration) {
                                mCameraDevice = null;
                                mListener.onFatalError("Camera2 device error: " + error);
                            }
                        }
                    },
                    mHandler);
        } catch (CameraAccessException | SecurityException e) {
            Log.e(TAG, "openCamera failed", e);
            mListener.onFatalError("Failed to open camera: " + e.getMessage());
        }
    }

    private void createSessionLocked(int gen, SessionRequest request, CameraDevice device) {
        Surface previewSurface = request.previewView != null
                ? request.previewView.getHolder().getSurface() : null;
        if (previewSurface == null || !previewSurface.isValid()) {
            mListener.onFatalError("Preview surface not ready");
            return;
        }

        List<OutputConfiguration> outputs = new ArrayList<>();
        outputs.add(new OutputConfiguration(previewSurface));

        if (request.mode.isVideo) {
            mVideoSize = request.video4k && !request.frontFacing
                    ? new Size(3840, 2160) : new Size(1920, 1080);
            ensurePersistentVideoSurfaceLocked();
            outputs.add(new OutputConfiguration(mPersistentVideoSurface));
        } else {
            Size picSize = choosePictureSize();
            mJpegReader = ImageReader.newInstance(
                    picSize.getWidth(), picSize.getHeight(), ImageFormat.JPEG, 2);
            mJpegReader.setOnImageAvailableListener(
                    reader -> {
                        try (Image img = reader.acquireLatestImage()) {
                            if (img == null) {
                                return;
                            }
                            ByteBuffer buf = img.getPlanes()[0].getBuffer();
                            byte[] bytes = new byte[buf.remaining()];
                            buf.get(bytes);
                            mListener.onPhotoCaptured(bytes, 0);
                        } catch (Throwable t) {
                            mListener.onCaptureError("Failed reading JPEG: " + t.getMessage());
                        }
                    },
                    mHandler);
            outputs.add(new OutputConfiguration(mJpegReader.getSurface()));
        }

        try {
            SessionConfiguration sc = new SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    outputs,
                    mHandler::post,
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            if (gen != mSessionGeneration || mReleased) {
                                session.close();
                                return;
                            }
                            mSession = session;
                            startRepeatingLocked(request, previewSurface);
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {
                            if (gen == mSessionGeneration) {
                                mListener.onFatalError("Camera2 session configure failed");
                            }
                        }
                    });
            device.createCaptureSession(sc);
        } catch (CameraAccessException e) {
            Log.e(TAG, "createCaptureSession failed", e);
            mListener.onFatalError("Session creation failed: " + e.getMessage());
        }
    }

    private void startRepeatingLocked(SessionRequest request, Surface previewSurface) {
        if (mCameraDevice == null || mSession == null) {
            return;
        }
        try {
            int template = request.mode.isVideo
                    ? CameraDevice.TEMPLATE_RECORD
                    : CameraDevice.TEMPLATE_PREVIEW;
            mPreviewBuilder = mCameraDevice.createCaptureRequest(template);
            mPreviewBuilder.addTarget(previewSurface);
            applyPreviewSettingsLocked();
            mListener.onPreviewStarted(false, SessionConfiguration.SESSION_REGULAR, mMinZoom, mMaxZoom);
        } catch (CameraAccessException e) {
            mListener.onFatalError("Preview start failed: " + e.getMessage());
        }
    }

    private void applyPreviewSettingsLocked() {
        if (mSession == null || mPreviewBuilder == null || mActiveRequest == null) {
            return;
        }
        try {
            mPreviewBuilder.set(CaptureRequest.CONTROL_ZOOM_RATIO, mCurrentZoom);
            applyFlashToBuilder(mPreviewBuilder, mFlashMode, false);
            if (mActiveRequest.mode == CameraMode.PRO && mProSettings.manualExposure) {
                mPreviewBuilder.set(
                        CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
                mPreviewBuilder.set(CaptureRequest.SENSOR_SENSITIVITY, mProSettings.iso);
                mPreviewBuilder.set(
                        CaptureRequest.SENSOR_EXPOSURE_TIME, mProSettings.exposureTimeNs);
            } else {
                mPreviewBuilder.set(
                        CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                        mActiveRequest.mode == CameraMode.PRO ? mProSettings.evCompensation : 0);
            }
            if (mActiveRequest.mode == CameraMode.PRO && mProSettings.manualFocus) {
                mPreviewBuilder.set(
                        CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
                mPreviewBuilder.set(CaptureRequest.LENS_FOCUS_DISTANCE, mProSettings.focusDistance);
            } else {
                int afMode = mActiveRequest.mode.isVideo
                        ? CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                        : CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE;
                mPreviewBuilder.set(CaptureRequest.CONTROL_AF_MODE, afMode);
            }
            mSession.setRepeatingRequest(
                    mPreviewBuilder.build(), mPreviewCaptureCallback, mHandler);
        } catch (CameraAccessException | IllegalStateException e) {
            Log.w(TAG, "applyPreviewSettingsLocked failed", e);
        }
    }

    private void takePictureLocked(int deviceOrientationDegrees) {
        if (mCameraDevice == null || mSession == null || mJpegReader == null
                || mActiveRequest == null) {
            mListener.onCaptureError("Camera2 not ready");
            return;
        }
        if (mPreviewFramesCompleted < MIN_SETTLE_PREVIEW_FRAMES) {
            // Brief settle when fallback just opened the session so AE/AWB have initial frames.
            cancelDeferredCaptureLocked();
            mHasDeferredCapture = true;
            mDeferredCaptureOrientation = deviceOrientationDegrees;
            final int gen = mSessionGeneration;
            mDeferredCaptureRunnable = () -> {
                if (gen != mSessionGeneration || mReleased || !mHasDeferredCapture) {
                    return;
                }
                int orientation = mDeferredCaptureOrientation;
                cancelDeferredCaptureLocked();
                executeStillCaptureLocked(orientation);
            };
            mHandler.postDelayed(mDeferredCaptureRunnable, MAX_SETTLE_DELAY_MS);
            return;
        }
        executeStillCaptureLocked(deviceOrientationDegrees);
    }

    private void executeStillCaptureLocked(int deviceOrientationDegrees) {
        if (mCameraDevice == null || mSession == null || mJpegReader == null
                || mActiveRequest == null) {
            mListener.onCaptureError("Camera2 not ready");
            return;
        }
        try {
            CaptureRequest.Builder cap =
                    mCameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            cap.addTarget(mJpegReader.getSurface());
            cap.set(CaptureRequest.CONTROL_ZOOM_RATIO, mCurrentZoom);
            cap.set(CaptureRequest.JPEG_QUALITY, (byte) 95);
            int jpegOri = PreviewTransformMath.computeJpegOrientation(
                    mSensorOrientation, deviceOrientationDegrees, mActiveRequest.frontFacing);
            cap.set(CaptureRequest.JPEG_ORIENTATION, jpegOri);
            applyFlashToBuilder(cap, mFlashMode, true);
            if (mActiveRequest.mode == CameraMode.PRO && mProSettings.manualExposure) {
                cap.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
                cap.set(CaptureRequest.SENSOR_SENSITIVITY, mProSettings.iso);
                cap.set(CaptureRequest.SENSOR_EXPOSURE_TIME, mProSettings.exposureTimeNs);
            }
            final int gen = mSessionGeneration;
            mListener.onCaptureStarted();
            mSession.capture(
                    cap.build(),
                    new CameraCaptureSession.CaptureCallback() {
                        @Override
                        public void onCaptureFailed(
                                CameraCaptureSession session,
                                CaptureRequest request,
                                CaptureFailure failure) {
                            if (gen == mSessionGeneration && !mReleased) {
                                mListener.onCaptureError("Camera2 capture failed: "
                                        + (failure != null ? failure.getReason() : -1));
                            }
                        }
                    },
                    mHandler);
        } catch (CameraAccessException | IllegalStateException e) {
            mListener.onCaptureError("Camera2 capture failed: " + e.getMessage());
        }
    }

    private void cancelDeferredCaptureLocked() {
        mHasDeferredCapture = false;
        if (mDeferredCaptureRunnable != null) {
            mHandler.removeCallbacks(mDeferredCaptureRunnable);
            mDeferredCaptureRunnable = null;
        }
    }

    private void startRecordingLocked(int deviceOrientationDegrees, Uri explicitVideoUri) {
        if (mCameraDevice == null || mSession == null || mActiveRequest == null
                || !mActiveRequest.mode.isVideo || mIsRecording) {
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
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            recorder.setVideoSize(mVideoSize.getWidth(), mVideoSize.getHeight());
            recorder.setVideoFrameRate(mActiveRequest.videoFps);
            recorder.setVideoEncodingBitRate(mVideoSize.getWidth() >= 3840 ? 40_000_000 : 16_000_000);
            if (hasAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioEncodingBitRate(128_000);
                recorder.setAudioSamplingRate(48_000);
            }
            recorder.setOrientationHint(PreviewTransformMath.computeJpegOrientation(
                    mSensorOrientation, deviceOrientationDegrees, mActiveRequest.frontFacing));
            ensurePersistentVideoSurfaceLocked();
            recorder.setInputSurface(mPersistentVideoSurface);
            recorder.prepare();
            recorder.start();

            mPreviewBuilder.addTarget(mPersistentVideoSurface);
            mSession.setRepeatingRequest(mPreviewBuilder.build(), null, mHandler);
            mMediaRecorder = recorder;
            mVideoTarget = target;
            mIsRecording = true;
            mListener.onRecordingStarted();
        } catch (Throwable t) {
            Log.e(TAG, "Camera2 startRecording failed", t);
            try {
                recorder.release();
            } catch (Throwable ignored) {
            }
            MediaStoreSaver.finalizeVideoTarget(mAppContext, target, false);
            mListener.onCaptureError("Video recording failed: " + t.getMessage());
        }
    }

    private void stopRecordingLocked() {
        if (!mIsRecording) {
            return;
        }
        mIsRecording = false;
        boolean keep = false;
        Uri uri = mVideoTarget != null ? mVideoTarget.uri : null;
        try {
            if (mPreviewBuilder != null && mPersistentVideoSurface != null) {
                mPreviewBuilder.removeTarget(mPersistentVideoSurface);
                if (mSession != null) {
                    mSession.setRepeatingRequest(mPreviewBuilder.build(), null, mHandler);
                }
            }
        } catch (Throwable ignored) {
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
        mListener.onRecordingStopped(keep ? uri : null);
    }

    private void closeSessionLocked() {
        cancelDeferredCaptureLocked();
        mPreviewFramesCompleted = 0;
        if (mIsRecording) {
            stopRecordingLocked();
        }
        if (mSession != null) {
            try {
                mSession.close();
            } catch (Throwable ignored) {
            }
            mSession = null;
        }
        if (mCameraDevice != null) {
            try {
                mCameraDevice.close();
            } catch (Throwable ignored) {
            }
            mCameraDevice = null;
        }
        if (mJpegReader != null) {
            try {
                mJpegReader.close();
            } catch (Throwable ignored) {
            }
            mJpegReader = null;
        }
        mPreviewBuilder = null;
        mSeparateUltraWideActive = false;
    }

    private static final class SelectedCamera {
        final String cameraId;
        final boolean isSeparateUltraWide;

        SelectedCamera(String cameraId, boolean isSeparateUltraWide) {
            this.cameraId = cameraId;
            this.isSeparateUltraWide = isSeparateUltraWide;
        }
    }

    private SelectedCamera selectCamera(boolean frontFacing, boolean preferUltraWide) {
        int desired = frontFacing
                ? CameraCharacteristics.LENS_FACING_FRONT
                : CameraCharacteristics.LENS_FACING_BACK;
        try {
            String firstMatch = null;
            String widestId = null;
            float shortestFocal = Float.MAX_VALUE;
            boolean firstCoversWide = false;
            for (String id : mCameraManager.getCameraIdList()) {
                CameraCharacteristics cc = mCameraManager.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == desired) {
                    if (firstMatch == null) {
                        firstMatch = id;
                        Range<Float> zr = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                        firstCoversWide = zr != null && zr.getLower() < 0.9f;
                    }
                    float[] focals =
                            cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    if (focals != null && focals.length > 0 && focals[0] < shortestFocal) {
                        shortestFocal = focals[0];
                        widestId = id;
                    }
                }
            }
            if (!frontFacing && preferUltraWide && !firstCoversWide && widestId != null) {
                return new SelectedCamera(widestId, !widestId.equals(firstMatch));
            }
            if (firstMatch != null) {
                return new SelectedCamera(firstMatch, false);
            }
            String[] all = mCameraManager.getCameraIdList();
            return all.length > 0 ? new SelectedCamera(all[0], false) : null;
        } catch (CameraAccessException e) {
            return null;
        }
    }

    private Size choosePictureSize() {
        if (mCharacteristics == null) {
            return new Size(4096, 3072);
        }
        StreamConfigurationMap map =
                mCharacteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size[] sizes = map != null ? map.getOutputSizes(ImageFormat.JPEG) : null;
        if (sizes == null || sizes.length == 0) {
            return new Size(4096, 3072);
        }
        PreviewTransformMath.Dim[] dims = new PreviewTransformMath.Dim[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            dims[i] = new PreviewTransformMath.Dim(sizes[i].getWidth(), sizes[i].getHeight());
        }
        PreviewTransformMath.Dim best = PreviewTransformMath.chooseBestPictureSize(dims, 4.0 / 3.0);
        return new Size(best.width, best.height);
    }

    private static void applyFlashToBuilder(
            CaptureRequest.Builder b, String flashMode, boolean isStill) {
        if (ModeConfigBuilder.VALUE_FLASH_TORCH.equals(flashMode)) {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
        } else if (ModeConfigBuilder.VALUE_ON.equals(flashMode)) {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
            b.set(CaptureRequest.FLASH_MODE, isStill
                    ? CaptureRequest.FLASH_MODE_SINGLE : CaptureRequest.FLASH_MODE_OFF);
        } else if (ModeConfigBuilder.VALUE_AUTO.equals(flashMode)) {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
            b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        } else {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        }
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

    private float clampZoom(float zoom) {
        if (Float.isNaN(zoom) || zoom < mMinZoom) {
            return mMinZoom;
        }
        if (zoom > mMaxZoom) {
            return mMaxZoom;
        }
        return zoom;
    }
}
