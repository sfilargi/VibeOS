/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionSessionConfig
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileDescriptorOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.viewfinder.compose.CoordinateTransformer
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import org.vibeos.camera.core.CameraLogic
import org.vibeos.camera.core.CameraLogic.AvailableExtensions
import org.vibeos.camera.core.CameraLogic.CaptureMode
import org.vibeos.camera.core.CameraLogic.DeviceVideoCapabilities
import org.vibeos.camera.core.CameraLogic.VideoResolution
import org.vibeos.camera.ui.CameraFlashMode
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * AndroidX CameraX controller backing VibeOS Camera across all devices.
 *
 * References:
 * - CameraX Extensions sample:
 *   `prebuilts/sdk/current/androidx/m2repository/androidx/camera/camera-extensions/1.7.0-alpha03/`
 *   `camera-extensions-1.7.0-alpha03-samples-sources.jar` (`ExtensionsManagerSamples.kt:35-51`)
 * - CameraX Video sample:
 *   `prebuilts/sdk/current/androidx/m2repository/androidx/camera/camera-video/1.7.0-alpha03/`
 *   `camera-video-1.7.0-alpha03-samples-sources.jar` (`VideoCaptureDslSamples.kt:27-39`)
 * - CameraX Compose Viewfinder:
 *   `prebuilts/sdk/current/androidx/m2repository/androidx/camera/camera-compose/1.7.0-alpha03/`
 *   `camera-compose-1.7.0-alpha03-sources.jar` (`CameraXViewfinder.kt`)
 */
class CameraXController(
    private val context: Context,
) {
    companion object {
        private const val TAG = "VibeOSCameraX"
    }

    data class BoundSnapshot(
        val frontFacing: Boolean,
        val canFlipCamera: Boolean,
        val hasFlash: Boolean,
        val extensions: AvailableExtensions,
        val videoCapabilities: DeviceVideoCapabilities,
        val minZoom: Float,
        val maxZoom: Float,
        val zoomRatio: Float,
    )

    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null

    private var boundCamera: Camera? = null
    private var boundZoomObserver: Observer<ZoomState>? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var videoCaptureUseCase: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var activeExternalPfd: ParcelFileDescriptor? = null

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    var hasBackCamera: Boolean = false
        private set
    var hasFrontCamera: Boolean = false
        private set

    suspend fun initialize(): Boolean {
        if (cameraProvider != null) return true
        val provider = ProcessCameraProvider.awaitInstance(context)
        cameraProvider = provider
        hasBackCamera = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }
            .getOrDefault(false)
        hasFrontCamera = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }
            .getOrDefault(false)

        extensionsManager = try {
            ExtensionsManager.getInstanceAsync(context, provider).await()
        } catch (t: Throwable) {
            Log.w(TAG, "CameraX Extensions unavailable on this device", t)
            null
        }
        return hasBackCamera || hasFrontCamera
    }

    fun selectorFor(frontFacing: Boolean): CameraSelector = when {
        frontFacing && hasFrontCamera -> CameraSelector.DEFAULT_FRONT_CAMERA
        hasBackCamera -> CameraSelector.DEFAULT_BACK_CAMERA
        hasFrontCamera -> CameraSelector.DEFAULT_FRONT_CAMERA
        else -> CameraSelector.DEFAULT_BACK_CAMERA
    }

    fun queryExtensions(frontFacing: Boolean): AvailableExtensions {
        val ext = extensionsManager ?: return AvailableExtensions()
        val selector = selectorFor(frontFacing)
        fun check(@ExtensionMode.Mode mode: Int): Boolean =
            runCatching { ext.isExtensionAvailable(selector, mode) }.getOrDefault(false)

        return AvailableExtensions(
            night = check(ExtensionMode.NIGHT),
            bokeh = check(ExtensionMode.BOKEH),
            hdr = check(ExtensionMode.HDR),
            auto = check(ExtensionMode.AUTO),
        )
    }

    fun bind(
        lifecycleOwner: LifecycleOwner,
        frontFacing: Boolean,
        mode: CaptureMode,
        flashMode: CameraFlashMode,
        videoTorchOn: Boolean,
        preferredResolution: VideoResolution,
        preferredFps: Int,
        stabilizationEnabled: Boolean,
        mirrorFront: Boolean,
        targetRotation: Int,
        onZoomState: (minZoom: Float, maxZoom: Float, zoomRatio: Float) -> Unit,
    ): BoundSnapshot {
        val provider = checkNotNull(cameraProvider) { "CameraProvider not initialized" }
        val selector = selectorFor(frontFacing)
        val effectiveFront = selector == CameraSelector.DEFAULT_FRONT_CAMERA
        val extensions = queryExtensions(effectiveFront)

        detachZoomObserver()
        stopRecording()
        provider.unbindAll()

        val aspect43 = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

        val previewBuilder = Preview.Builder()
            .setTargetRotation(targetRotation)

        val camera: Camera
        val videoCaps: DeviceVideoCapabilities

        val extMode = extensionModeFor(mode)
        if (extMode != ExtensionMode.NONE && extensionsManager != null &&
            extensionsManager!!.isExtensionAvailable(selector, extMode)
        ) {
            // CameraX 1.7 ExtensionSessionConfig (ExtensionsManagerSamples.kt:42-50).
            val preview = previewBuilder.setResolutionSelector(aspect43).build()
            val imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(aspect43)
                .setFlashMode(toCameraXFlashMode(flashMode))
                .setTargetRotation(targetRotation)
                .build()
            preview.setSurfaceProvider(mainExecutor) { request ->
                _surfaceRequest.value = request
            }
            val sessionConfig = ExtensionSessionConfig(
                extMode,
                extensionsManager!!,
                preview,
                imageCapture,
            )
            camera = provider.bindToLifecycle(lifecycleOwner, selector, sessionConfig)
            previewUseCase = preview
            imageCaptureUseCase = imageCapture
            videoCaptureUseCase = null
            videoCaps = queryVideoCapabilities(provider, selector)
        } else if (mode == CaptureMode.VIDEO) {
            videoCaps = queryVideoCapabilities(provider, selector)
            val resolvedRes = videoCaps.resolveResolution(preferredResolution)
            val resolvedFps = videoCaps.resolveFps(preferredFps)
            val useStabilization = stabilizationEnabled && videoCaps.stabilizationSupported

            val quality = when (resolvedRes) {
                VideoResolution.UHD -> Quality.UHD
                VideoResolution.FHD -> Quality.FHD
                VideoResolution.HD -> Quality.HD
            }
            val qualitySelector = QualitySelector.from(
                quality,
                FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD),
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val videoCapture = VideoCapture.Builder(recorder)
                .setTargetRotation(targetRotation)
                .setTargetFrameRate(Range(resolvedFps, resolvedFps))
                .setVideoStabilizationEnabled(useStabilization)
                .setMirrorMode(
                    if (effectiveFront && mirrorFront) {
                        MirrorMode.MIRROR_MODE_ON_FRONT_ONLY
                    } else {
                        MirrorMode.MIRROR_MODE_OFF
                    },
                )
                .build()
            val preview = previewBuilder
                .setPreviewStabilizationEnabled(useStabilization)
                .build()
            preview.setSurfaceProvider(mainExecutor) { request ->
                _surfaceRequest.value = request
            }
            camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
            previewUseCase = preview
            imageCaptureUseCase = null
            videoCaptureUseCase = videoCapture
            if (camera.cameraInfo.hasFlashUnit()) {
                camera.cameraControl.enableTorch(videoTorchOn)
            }
        } else {
            val preview = previewBuilder.setResolutionSelector(aspect43).build()
            val imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setResolutionSelector(aspect43)
                .setFlashMode(toCameraXFlashMode(flashMode))
                .setTargetRotation(targetRotation)
                .build()
            preview.setSurfaceProvider(mainExecutor) { request ->
                _surfaceRequest.value = request
            }
            camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            previewUseCase = preview
            imageCaptureUseCase = imageCapture
            videoCaptureUseCase = null
            videoCaps = queryVideoCapabilities(provider, selector)
        }

        boundCamera = camera
        val observer = Observer<ZoomState> { zs ->
            if (zs != null) {
                onZoomState(zs.minZoomRatio, zs.maxZoomRatio, zs.zoomRatio)
            }
        }
        boundZoomObserver = observer
        camera.cameraInfo.zoomState.observe(lifecycleOwner, observer)

        val initialZoom = camera.cameraInfo.zoomState.value
        val minZ = initialZoom?.minZoomRatio ?: 1f
        val maxZ = initialZoom?.maxZoomRatio ?: 1f
        val curZ = initialZoom?.zoomRatio ?: 1f

        return BoundSnapshot(
            frontFacing = effectiveFront,
            canFlipCamera = hasBackCamera && hasFrontCamera,
            hasFlash = camera.cameraInfo.hasFlashUnit(),
            extensions = extensions,
            videoCapabilities = videoCaps,
            minZoom = minZ,
            maxZoom = maxZ,
            zoomRatio = curZ,
        )
    }

    private fun queryVideoCapabilities(
        provider: ProcessCameraProvider,
        selector: CameraSelector,
    ): DeviceVideoCapabilities {
        val info = runCatching { provider.getCameraInfo(selector) }.getOrNull()
            ?: return DeviceVideoCapabilities()
        val caps = Recorder.getVideoCapabilities(info)
        val qualities = caps.getSupportedQualities(DynamicRange.SDR)
        val resolutions = ArrayList<VideoResolution>(3).apply {
            if (Quality.HD in qualities) add(VideoResolution.HD)
            if (Quality.FHD in qualities) add(VideoResolution.FHD)
            if (Quality.UHD in qualities) add(VideoResolution.UHD)
            if (isEmpty()) add(VideoResolution.FHD)
        }
        val fpsRanges = info.supportedFrameRateRanges.map { it.lower to it.upper }
        val fps = CameraLogic.extractSupportedFps(fpsRanges)
        return DeviceVideoCapabilities(
            supportedResolutions = resolutions,
            supportedFps = fps,
            stabilizationSupported = caps.isStabilizationSupported,
        )
    }

    fun setZoomRatio(zoomRatio: Float) {
        val camera = boundCamera ?: return
        val zs = camera.cameraInfo.zoomState.value
        val clamped = if (zs != null) {
            zoomRatio.coerceIn(zs.minZoomRatio, zs.maxZoomRatio)
        } else {
            zoomRatio.coerceAtLeast(1f)
        }
        camera.cameraControl.setZoomRatio(clamped)
    }

    fun setFlashMode(mode: CameraFlashMode) {
        imageCaptureUseCase?.flashMode = toCameraXFlashMode(mode)
    }

    fun setTorchEnabled(enabled: Boolean) {
        val camera = boundCamera ?: return
        if (camera.cameraInfo.hasFlashUnit()) {
            camera.cameraControl.enableTorch(enabled)
        }
    }

    fun setTargetRotation(surfaceRotation: Int) {
        imageCaptureUseCase?.targetRotation = surfaceRotation
        videoCaptureUseCase?.targetRotation = surfaceRotation
    }

    fun startFocusAndMetering(
        xPx: Float,
        yPx: Float,
        widthPx: Float,
        heightPx: Float,
        coordinateTransformer: CoordinateTransformer?,
    ) {
        val camera = boundCamera ?: return
        val request = _surfaceRequest.value
        val point = if (request != null && coordinateTransformer != null) {
            val transformed = coordinateTransformer.transformMatrix.map(Offset(xPx, yPx))
            val res = request.resolution
            val factory = SurfaceOrientedMeteringPointFactory(
                res.width.toFloat(),
                res.height.toFloat(),
            )
            factory.createPoint(transformed.x, transformed.y)
        } else if (widthPx > 0f && heightPx > 0f) {
            val factory = SurfaceOrientedMeteringPointFactory(widthPx, heightPx)
            factory.createPoint(xPx, yPx)
        } else {
            return
        }
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            .setAutoCancelDuration(5L, TimeUnit.SECONDS)
            .build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun takePhoto(
        explicitOutputUri: Uri?,
        frontFacing: Boolean,
        mirrorFront: Boolean,
        targetRotation: Int,
        onSaved: (Uri?) -> Unit,
        onError: (String) -> Unit,
    ) {
        val capture = imageCaptureUseCase
        if (capture == null) {
            onError("Camera not ready")
            return
        }
        capture.targetRotation = targetRotation
        val metadata = ImageCapture.Metadata().apply {
            isReversedHorizontal = frontFacing && mirrorFront
        }
        val outputOptions = if (explicitOutputUri != null) {
            val os = try {
                context.contentResolver.openOutputStream(explicitOutputUri)
            } catch (e: IOException) {
                onError("Could not open photo destination")
                return
            } catch (e: SecurityException) {
                onError("Permission denied for photo destination")
                return
            }
            if (os == null) {
                onError("Could not open photo destination")
                return
            }
            ImageCapture.OutputFileOptions.Builder(os)
                .setMetadata(metadata)
                .build()
        } else {
            ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                CameraMediaStore.createPhotoContentValues(),
            )
                .setMetadata(metadata)
                .build()
        }

        capture.takePicture(
            outputOptions,
            captureExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onSaved(explicitOutputUri ?: outputFileResults.savedUri)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Photo capture failed (${exception.imageCaptureError})", exception)
                    onError(exception.message ?: "Photo capture failed")
                }
            },
        )
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        explicitOutputUri: Uri?,
        withAudio: Boolean,
        onEvent: (VideoRecordEvent) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        val videoCapture = videoCaptureUseCase
        if (videoCapture == null) {
            onError("Video mode not ready")
            return false
        }
        if (activeRecording != null) return false

        val pending = if (explicitOutputUri != null) {
            val pfd = try {
                context.contentResolver.openFileDescriptor(explicitOutputUri, "rw")
            } catch (e: IOException) {
                onError("Could not open video destination")
                return false
            } catch (e: SecurityException) {
                onError("Permission denied for video destination")
                return false
            }
            if (pfd == null) {
                onError("Could not open video destination")
                return false
            }
            activeExternalPfd = pfd
            val options = FileDescriptorOutputOptions.Builder(pfd).build()
            videoCapture.output.prepareRecording(context, options)
        } else {
            val options = MediaStoreOutputOptions.Builder(
                context.contentResolver,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            )
                .setContentValues(CameraMediaStore.createVideoContentValues())
                .build()
            videoCapture.output.prepareRecording(context, options)
        }

        val configured = if (withAudio) pending.withAudioEnabled() else pending
        activeRecording = configured.start(mainExecutor) { event ->
            if (event is VideoRecordEvent.Finalize) {
                activeRecording = null
                closeExternalPfd()
            }
            onEvent(event)
        }
        return true
    }

    fun pauseRecording() {
        activeRecording?.pause()
    }

    fun resumeRecording() {
        activeRecording?.resume()
    }

    fun stopRecording() {
        val rec = activeRecording
        activeRecording = null
        rec?.stop()
        closeExternalPfd()
    }

    fun unbind() {
        detachZoomObserver()
        stopRecording()
        cameraProvider?.unbindAll()
        boundCamera = null
        previewUseCase = null
        imageCaptureUseCase = null
        videoCaptureUseCase = null
        _surfaceRequest.value = null
    }

    fun release() {
        unbind()
        captureExecutor.shutdown()
    }

    private fun detachZoomObserver() {
        val cam = boundCamera
        val obs = boundZoomObserver
        if (cam != null && obs != null) {
            cam.cameraInfo.zoomState.removeObserver(obs)
        }
        boundZoomObserver = null
    }

    private fun closeExternalPfd() {
        try {
            activeExternalPfd?.close()
        } catch (_: IOException) {
        }
        activeExternalPfd = null
    }

    private fun extensionModeFor(mode: CaptureMode): Int = when (mode) {
        CaptureMode.NIGHT -> ExtensionMode.NIGHT
        CaptureMode.PORTRAIT -> ExtensionMode.BOKEH
        CaptureMode.HDR -> ExtensionMode.HDR
        CaptureMode.AUTO -> ExtensionMode.AUTO
        CaptureMode.PHOTO, CaptureMode.VIDEO -> ExtensionMode.NONE
    }

    private fun toCameraXFlashMode(mode: CameraFlashMode): Int = when (mode) {
        CameraFlashMode.Off -> ImageCapture.FLASH_MODE_OFF
        CameraFlashMode.Auto -> ImageCapture.FLASH_MODE_AUTO
        CameraFlashMode.On -> ImageCapture.FLASH_MODE_ON
    }
}
