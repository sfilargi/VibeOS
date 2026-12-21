/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.camera

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaActionSound
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.video.VideoRecordEvent
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vibeos.camera.core.CameraLogic
import org.vibeos.camera.core.CameraLogic.AvailableExtensions
import org.vibeos.camera.core.CameraLogic.CaptureMode
import org.vibeos.camera.core.CameraLogic.DeviceVideoCapabilities
import org.vibeos.camera.core.CameraLogic.VideoResolution
import org.vibeos.camera.core.CameraStorageEstimator
import org.vibeos.camera.core.SecureSessionPolicy
import org.vibeos.camera.ui.CameraCapabilities
import org.vibeos.camera.ui.CameraFlashMode
import org.vibeos.camera.ui.CameraScreen
import org.vibeos.camera.ui.CameraSettingsState
import org.vibeos.camera.ui.CameraUiCallbacks
import org.vibeos.camera.ui.CameraUiMode
import org.vibeos.camera.ui.CameraUiState
import org.vibeos.camera.ui.CameraUiStateHolder
import org.vibeos.camera.ui.CameraVolumeKeyAction
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Shared VibeOS v5.1 Camera activity (`org.vibeos.camera`) built on AndroidX CameraX.
 *
 * Device differences (available lenses, zoom ranges including ultra-wide/telephoto, flash unit,
 * video qualities/FPS, stabilization, and CameraX Extensions `NIGHT`/`BOKEH`/`HDR`/`AUTO`) are
 * queried dynamically at runtime through standard CameraX APIs with zero device-specific branches.
 */
open class CameraActivity : ComponentActivity(), CameraUiCallbacks {

    companion object {
        private const val TAG = "VibeOSCamera"
        private const val REQ_PERMISSIONS = 1001
        private const val SCREEN_ON_IDLE_TIMEOUT_MS = 2L * 60L * 1000L
        private const val ACTION_REVIEW = "com.android.camera.action.REVIEW"
        private const val PHOTOS_PACKAGE = "org.vibeos.photos"

        private const val PREFS_NAME = "vibeos_camera_prefs"
        private const val PREF_GRID_LINES = "grid_lines"
        private const val PREF_FRAMING_HINTS = "framing_hints"
        private const val PREF_MIRROR_FRONT = "mirror_front"
        private const val PREF_VIDEO_RESOLUTION = "video_resolution"
        private const val PREF_VIDEO_FPS = "video_fps"
        private const val PREF_VIDEO_STABILIZATION = "video_stabilization"
        private const val PREF_CAMERA_SOUNDS = "camera_sounds"
        private const val PREF_VOLUME_KEYS = "volume_keys"
        private const val PREF_FLASH_MODE = "flash_mode"
        private const val PREF_TIMER_SECONDS = "timer_seconds"

        private const val EXTRA_USE_FRONT_CAMERA = "android.intent.extra.USE_FRONT_CAMERA"
        private const val EXTRA_ASSISTANT_FRONT_CAMERA =
            "com.google.assistant.extra.USE_FRONT_CAMERA"
        private const val EXTRA_CAMERA_FACING = "android.intent.extras.CAMERA_FACING"
        private const val EXTRA_LENS_FACING = "android.intent.extras.LENS_FACING"

        private const val VOLUME_ZOOM_STEP = 0.5f
    }

    private val uiHandler = Handler(Looper.getMainLooper())
    private val uiStateHolder = CameraUiStateHolder()
    private val secureSession = SecureSessionPolicy()

    private lateinit var prefs: SharedPreferences
    private lateinit var controller: CameraXController
    private var coordinateTransformer: MutableCoordinateTransformer? = null
    private var keyguardManager: KeyguardManager? = null
    private var screenOffReceiver: BroadcastReceiver? = null
    private var actionSound: MediaActionSound? = null
    private var sensorManager: SensorManager? = null
    private var accelSensor: Sensor? = null
    private var accelRegistered = false
    private var orientationListener: OrientationEventListener? = null

    private var controllerReady = false
    private var isResumedState = false
    private var autoRequestedPermissions = false

    private var mode: CaptureMode = CaptureMode.PHOTO
    private var extensions: AvailableExtensions = AvailableExtensions()
    private var videoCaps: DeviceVideoCapabilities = DeviceVideoCapabilities()
    private var frontFacing = false
    private var canFlipCamera = false
    private var hasFlash = false
    private var zoomRatio = 1f
    private var minZoom = 1f
    private var maxZoom = 1f
    private var photoFlashMode = CameraFlashMode.Auto
    private var videoTorchOn = false
    private var timerSeconds = 0
    private var countdownRemaining = 0

    // Persisted settings
    private var gridLines = true
    private var framingHints = true
    private var mirrorFront = true
    private var preferredResolution = VideoResolution.FHD
    private var preferredFps = 30
    private var stabilization = false
    private var cameraSounds = true
    private var volumeKeyAction = CameraVolumeKeyAction.Shutter
    private var quickOpenCamera = true
    private var quickOpenCameraSupported = true
    private var showSettingsScreen = false

    private var isCapturing = false
    private var isRecording = false
    private var isRecordingPaused = false
    private var finishAfterStopRecording = false
    private var recordingElapsedSeconds = 0L
    private var sessionShotCount = 0
    private var latestThumbnail: Bitmap? = null
    private var flashOverlaySeq = 0
    private var statusError: String? = null
    private var targetRotation = Surface.ROTATION_0
    private var storageEstimate = CameraStorageEstimator.StorageEstimate(false, "", 1L)

    // Accelerometer tilt horizon
    private var tiltDegrees: Float? = null
    private var tiltFilterInit = false
    private var filteredAx = 0f
    private var filteredAy = 0f
    private var filteredAz = 0f

    // Launch intent mode
    private var isImageCaptureIntent = false
    private var isVideoCaptureIntent = false
    private var explicitOutputUri: Uri? = null

    private val screenOnTimeout = Runnable {
        if (!isRecording && !isFinishing && !isDestroyed) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private val countdownTicker = object : Runnable {
        override fun run() {
            if (countdownRemaining <= 0 || isFinishing || isDestroyed) return
            countdownRemaining -= 1
            if (countdownRemaining <= 0) {
                countdownRemaining = 0
                publishUiState()
                takePictureNow()
            } else {
                publishUiState()
                uiHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val accelListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!framingHints || event.values.size < 3) return
            val ax = event.values[0]
            val ay = event.values[1]
            val az = event.values[2]
            if (!tiltFilterInit) {
                filteredAx = ax
                filteredAy = ay
                filteredAz = az
                tiltFilterInit = true
            } else {
                val alpha = 0.2f
                filteredAx += alpha * (ax - filteredAx)
                filteredAy += alpha * (ay - filteredAy)
                filteredAz += alpha * (az - filteredAz)
            }
            var nextTilt: Float? = null
            if (abs(filteredAz) < 8.5f) {
                val angleDeg = Math.toDegrees(atan2(filteredAx.toDouble(), filteredAy.toDouble()))
                val nearestCardinal = Math.round(angleDeg / 90.0) * 90.0
                val delta = (angleDeg - nearestCardinal).toFloat()
                if (delta > -45f && delta < 45f) {
                    nextTilt = delta
                }
            }
            val changed = (nextTilt == null) != (tiltDegrees == null) ||
                (nextTilt != null && tiltDegrees != null && abs(nextTilt - tiltDegrees!!) >= 0.5f)
            if (changed) {
                tiltDegrees = nextTilt
                if (!showSettingsScreen) publishUiState()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }

    protected open fun isSecureCameraActivity(): Boolean = false

    private fun isKeyguardLocked(): Boolean = keyguardManager?.isKeyguardLocked == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        loadPersistedSettings()

        keyguardManager = getSystemService(KeyguardManager::class.java)
        controller = CameraXController(applicationContext)

        actionSound = runCatching {
            MediaActionSound().apply {
                load(MediaActionSound.SHUTTER_CLICK)
                load(MediaActionSound.START_VIDEO_RECORDING)
                load(MediaActionSound.STOP_VIDEO_RECORDING)
            }
        }.getOrNull()

        sensorManager = getSystemService(SensorManager::class.java)
        accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val next = when {
                    orientation >= 315 || orientation < 45 -> Surface.ROTATION_0
                    orientation < 135 -> Surface.ROTATION_270
                    orientation < 225 -> Surface.ROTATION_180
                    else -> Surface.ROTATION_90
                }
                if (next != targetRotation) {
                    targetRotation = next
                    controller.setTargetRotation(next)
                }
            }
        }

        applyLaunchIntent(intent)
        if (isSecureCameraActivity()) {
            setShowWhenLocked(true)
            registerScreenOffReceiver()
        }

        setContent {
            val surfaceRequest by controller.surfaceRequest.collectAsState()
            val transformer = remember { MutableCoordinateTransformer() }
            coordinateTransformer = transformer

            CameraScreen(
                state = uiStateHolder.state,
                callbacks = this@CameraActivity,
                viewfinderContent = {
                    val req = surfaceRequest
                    if (req != null) {
                        // ImplementationMode.EMBEDDED (TextureView) ensures rounded 28 dp clipping
                        // composes cleanly across all GPUs without SurfaceView punch-through.
                        CameraXViewfinder(
                            surfaceRequest = req,
                            modifier = Modifier.fillMaxSize(),
                            implementationMode = ImplementationMode.EMBEDDED,
                            coordinateTransformer = transformer,
                            contentScale = ContentScale.Crop,
                        )
                    }
                },
            )
        }

        publishUiState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cancelCountdown()
        applyLaunchIntent(intent)
        if (isResumedState && hasCameraPermission() && controllerReady) {
            bindCameraSession()
        }
        publishUiState()
    }

    override fun onResume() {
        super.onResume()
        isResumedState = true
        touchScreenOnTimer()
        orientationListener?.enable()
        updateAccelRegistration()
        syncQuickOpenCameraSetting()

        if (secureSession.syncKeyguardState(isKeyguardLocked())) {
            latestThumbnail = null
            sessionShotCount = 0
        }
        if (isKeyguardLocked()) {
            showSettingsScreen = false
        }

        refreshStorageEstimateAsync()
        if (!secureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            loadLatestGalleryThumbnailAsync()
        }

        if (!hasCameraPermission()) {
            if (!autoRequestedPermissions) {
                autoRequestedPermissions = true
                requestCameraPermissions()
            }
            publishUiState()
            return
        }

        initializeAndBind()
    }

    override fun onPause() {
        isResumedState = false
        cancelCountdown()
        uiHandler.removeCallbacks(screenOnTimeout)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        orientationListener?.disable()
        unregisterAccel()
        if (isRecording) {
            controller.stopRecording()
            isRecording = false
            isRecordingPaused = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        screenOffReceiver?.let {
            runCatching { unregisterReceiver(it) }
            screenOffReceiver = null
        }
        actionSound?.release()
        actionSound = null
        controller.release()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            if (hasCameraPermission()) {
                initializeAndBind()
            } else {
                publishUiState()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (showSettingsScreen) return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return when (volumeKeyAction) {
                CameraVolumeKeyAction.Shutter -> {
                    if (event?.repeatCount == 0) onPrimaryAction()
                    true
                }
                CameraVolumeKeyAction.Zoom -> {
                    val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                        VOLUME_ZOOM_STEP
                    } else {
                        -VOLUME_ZOOM_STEP
                    }
                    onZoomChanged((zoomRatio + delta).coerceIn(minZoom, maxZoom))
                    true
                }
                CameraVolumeKeyAction.Volume -> super.onKeyDown(keyCode, event)
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun initializeAndBind() {
        lifecycleScope.launch {
            try {
                val hasCamera = controller.initialize()
                controllerReady = true
                if (!hasCamera) {
                    statusError = "No camera found on this device"
                    publishUiState()
                    return@launch
                }
                if (isResumedState && !isFinishing && !isDestroyed) {
                    bindCameraSession()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize CameraX", t)
                statusError = t.message ?: "Camera unavailable"
                publishUiState()
            }
        }
    }

    private fun bindCameraSession() {
        if (!controllerReady || !hasCameraPermission()) return
        try {
            val probedExt = controller.queryExtensions(frontFacing)
            val supported = CameraLogic.buildSupportedModes(
                extensions = probedExt,
                isImageCaptureIntent = isImageCaptureIntent,
                isVideoCaptureIntent = isVideoCaptureIntent,
            )
            mode = CameraLogic.coerceMode(mode, supported)
            val snapshot = controller.bind(
                lifecycleOwner = this,
                frontFacing = frontFacing,
                mode = mode,
                flashMode = photoFlashMode,
                videoTorchOn = videoTorchOn,
                preferredResolution = preferredResolution,
                preferredFps = preferredFps,
                stabilizationEnabled = stabilization,
                mirrorFront = mirrorFront,
                targetRotation = targetRotation,
                onZoomState = { minZ, maxZ, curZ ->
                    minZoom = minZ
                    maxZoom = maxZ
                    zoomRatio = curZ
                    publishUiState()
                },
            )
            frontFacing = snapshot.frontFacing
            canFlipCamera = snapshot.canFlipCamera
            hasFlash = snapshot.hasFlash
            extensions = snapshot.extensions
            videoCaps = snapshot.videoCapabilities
            minZoom = snapshot.minZoom
            maxZoom = snapshot.maxZoom
            zoomRatio = snapshot.zoomRatio
            statusError = null
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to bind CameraX session for mode=$mode", t)
            statusError = t.message ?: "Could not start camera"
        }
        publishUiState()
    }

    private fun applyLaunchIntent(intent: Intent?) {
        val action = intent?.action
        isImageCaptureIntent =
            MediaStore.ACTION_IMAGE_CAPTURE == action ||
            MediaStore.ACTION_IMAGE_CAPTURE_SECURE == action
        isVideoCaptureIntent = MediaStore.ACTION_VIDEO_CAPTURE == action
        @Suppress("DEPRECATION")
        explicitOutputUri = intent?.getParcelableExtra(MediaStore.EXTRA_OUTPUT)

        secureSession.onLaunchIntent(action, isSecureCameraActivity(), isKeyguardLocked())
        if (secureSession.shouldRestrictToSessionMedia(isKeyguardLocked())) {
            latestThumbnail = null
            sessionShotCount = 0
            showSettingsScreen = false
        }

        if (MediaStore.INTENT_ACTION_VIDEO_CAMERA == action || isVideoCaptureIntent) {
            mode = CaptureMode.VIDEO
        } else if (MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA == action ||
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE == action ||
            isImageCaptureIntent
        ) {
            mode = CaptureMode.PHOTO
        }

        if (intent != null) {
            val wantFront = CameraLogic.requestsFrontCamera(
                useFrontCameraExtra = intent.getBooleanExtra(EXTRA_USE_FRONT_CAMERA, false),
                assistantFrontExtra = intent.getBooleanExtra(EXTRA_ASSISTANT_FRONT_CAMERA, false),
                cameraFacingExtra = intent.getIntExtra(EXTRA_CAMERA_FACING, -1),
                lensFacingExtra = intent.getIntExtra(EXTRA_LENS_FACING, -1),
            )
            if (wantFront) {
                frontFacing = true
            }
        }
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (Intent.ACTION_SCREEN_OFF == intent.action) {
                    finish()
                }
            }
        }
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
        screenOffReceiver = receiver
    }

    private fun hasCameraPermission(): Boolean =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestCameraPermissions() {
        val needed = ArrayList<String>(2)
        if (!hasCameraPermission()) needed.add(Manifest.permission.CAMERA)
        if (!hasAudioPermission()) needed.add(Manifest.permission.RECORD_AUDIO)
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQ_PERMISSIONS)
        }
    }

    private fun touchScreenOnTimer() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        uiHandler.removeCallbacks(screenOnTimeout)
        if (!isRecording) {
            uiHandler.postDelayed(screenOnTimeout, SCREEN_ON_IDLE_TIMEOUT_MS)
        }
    }

    private fun cancelCountdown() {
        countdownRemaining = 0
        uiHandler.removeCallbacks(countdownTicker)
    }

    private fun takePictureNow() {
        if (isCapturing || !controllerReady) return
        if (storageEstimate.isFull) {
            publishUiState()
            return
        }
        touchScreenOnTimer()
        isCapturing = true
        flashOverlaySeq++
        if (cameraSounds) {
            actionSound?.play(MediaActionSound.SHUTTER_CLICK)
        }
        publishUiState()

        controller.takePhoto(
            explicitOutputUri = explicitOutputUri,
            frontFacing = frontFacing,
            mirrorFront = mirrorFront,
            targetRotation = targetRotation,
            onSaved = { savedUri ->
                runOnUiThread {
                    isCapturing = false
                    statusError = null
                    if (isImageCaptureIntent) {
                        val resultIntent = Intent().apply {
                            if (savedUri != null) data = savedUri
                        }
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                        return@runOnUiThread
                    }
                    if (savedUri != null) {
                        secureSession.onMediaCaptured(
                            savedUri.toString(),
                            "image/jpeg",
                            isKeyguardLocked(),
                        )
                        sessionShotCount++
                        loadThumbnailForUriAsync(savedUri)
                    }
                    refreshStorageEstimateAsync()
                    publishUiState()
                }
            },
            onError = { message ->
                runOnUiThread {
                    isCapturing = false
                    statusError = message
                    publishUiState()
                }
            },
        )
    }

    private fun startOrStopRecording() {
        if (isRecording) {
            if (cameraSounds) {
                actionSound?.play(MediaActionSound.STOP_VIDEO_RECORDING)
            }
            controller.stopRecording()
            return
        }
        if (storageEstimate.isFull || !controllerReady) {
            publishUiState()
            return
        }
        touchScreenOnTimer()
        if (cameraSounds) {
            actionSound?.play(MediaActionSound.START_VIDEO_RECORDING)
        }
        val audio = hasAudioPermission()
        val started = controller.startRecording(
            explicitOutputUri = explicitOutputUri,
            withAudio = audio,
            onEvent = ::handleVideoRecordEvent,
            onError = { msg ->
                statusError = msg
                publishUiState()
            },
        )
        if (started) {
            isRecording = true
            isRecordingPaused = false
            recordingElapsedSeconds = 0L
            statusError = null
            uiHandler.removeCallbacks(screenOnTimeout)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            publishUiState()
        }
    }

    private fun handleVideoRecordEvent(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Start -> {
                isRecording = true
                isRecordingPaused = false
                publishUiState()
            }
            is VideoRecordEvent.Pause -> {
                isRecordingPaused = true
                publishUiState()
            }
            is VideoRecordEvent.Resume -> {
                isRecordingPaused = false
                publishUiState()
            }
            is VideoRecordEvent.Status -> {
                val sec = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                if (sec != recordingElapsedSeconds) {
                    recordingElapsedSeconds = sec
                    refreshStorageEstimateAsync()
                    publishUiState()
                }
            }
            is VideoRecordEvent.Finalize -> {
                isRecording = false
                isRecordingPaused = false
                recordingElapsedSeconds = 0L
                touchScreenOnTimer()
                if (event.hasError()) {
                    Log.e(TAG, "Video recording error=${event.error}", event.cause)
                    statusError = "Video recording failed"
                } else {
                    val savedUri = explicitOutputUri ?: event.outputResults.outputUri
                    if (isVideoCaptureIntent) {
                        val result = Intent().apply {
                            if (savedUri != Uri.EMPTY) data = savedUri
                        }
                        setResult(Activity.RESULT_OK, result)
                        finish()
                        return
                    }
                    if (savedUri != Uri.EMPTY) {
                        secureSession.onMediaCaptured(
                            savedUri.toString(),
                            "video/mp4",
                            isKeyguardLocked(),
                        )
                        sessionShotCount++
                        loadThumbnailForUriAsync(savedUri)
                    }
                }
                refreshStorageEstimateAsync()
                publishUiState()
                if (finishAfterStopRecording) {
                    finishAfterStopRecording = false
                    finish()
                }
            }
        }
    }

    // ---- CameraUiCallbacks ----

    override fun onSelectMode(mode: CameraUiMode) {
        if (isRecording) return
        val target = fromUiMode(mode) ?: return
        if (target == this.mode) return
        cancelCountdown()
        this.mode = target
        if (target != CaptureMode.VIDEO) {
            videoTorchOn = false
        }
        bindCameraSession()
    }

    override fun onFlipCamera() {
        if (isRecording || !canFlipCamera) return
        cancelCountdown()
        frontFacing = !frontFacing
        videoTorchOn = false
        bindCameraSession()
    }

    override fun onCycleFlash() {
        if (!hasFlash) return
        if (mode == CaptureMode.VIDEO) {
            videoTorchOn = !videoTorchOn
            controller.setTorchEnabled(videoTorchOn)
        } else {
            photoFlashMode = when (photoFlashMode) {
                CameraFlashMode.Off -> CameraFlashMode.Auto
                CameraFlashMode.Auto -> CameraFlashMode.On
                CameraFlashMode.On -> CameraFlashMode.Off
            }
            prefs.edit().putString(PREF_FLASH_MODE, photoFlashMode.name).apply()
            controller.setFlashMode(photoFlashMode)
        }
        publishUiState()
    }

    override fun onCycleTimer() {
        if (mode == CaptureMode.VIDEO || isRecording) return
        cancelCountdown()
        timerSeconds = CameraLogic.nextTimerSeconds(timerSeconds)
        prefs.edit().putInt(PREF_TIMER_SECONDS, timerSeconds).apply()
        publishUiState()
    }

    override fun onCycleAspectRatio() {}

    override fun onZoomChanged(zoomRatio: Float) {
        touchScreenOnTimer()
        this.zoomRatio = zoomRatio.coerceIn(minZoom, maxZoom)
        controller.setZoomRatio(this.zoomRatio)
        publishUiState()
    }

    override fun onOpenSettings() {
        if (isRecording || isKeyguardLocked()) return
        syncQuickOpenCameraSetting()
        showSettingsScreen = true
        publishUiState()
    }

    override fun onCloseSettings() {
        showSettingsScreen = false
        publishUiState()
    }

    override fun onOpenPhotos() {
        val locked = isKeyguardLocked()
        if (!secureSession.canOpenLatestMedia(locked)) {
            if (!locked) {
                launchPhotosApp(null, null)
            }
            return
        }
        val uriStr = secureSession.latestUri()
        val mime = secureSession.latestMimeType()
        val openAction = Runnable {
            launchPhotosApp(uriStr?.let(Uri::parse), mime)
        }
        if (secureSession.requiresKeyguardDismissalToOpen(locked) && keyguardManager != null) {
            keyguardManager!!.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        openAction.run()
                    }
                },
            )
        } else {
            openAction.run()
        }
    }

    private fun launchPhotosApp(uri: Uri?, mime: String?) {
        val intent = if (uri != null) {
            Intent(ACTION_REVIEW).apply {
                setDataAndType(uri, mime ?: "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setPackage(PHOTOS_PACKAGE)
            }
        } else {
            packageManager.getLaunchIntentForPackage(PHOTOS_PACKAGE)
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        }
        runCatching { startActivity(intent) }.onFailure {
            if (uri != null) {
                val fallback = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime ?: "image/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { startActivity(fallback) }
            }
        }
    }

    override fun onPrimaryAction() {
        if (!hasCameraPermission()) {
            requestCameraPermissions()
            return
        }
        touchScreenOnTimer()
        if (mode == CaptureMode.VIDEO) {
            startOrStopRecording()
            return
        }
        if (countdownRemaining > 0) {
            cancelCountdown()
            publishUiState()
            return
        }
        if (timerSeconds > 0) {
            countdownRemaining = timerSeconds
            publishUiState()
            uiHandler.postDelayed(countdownTicker, 1000L)
        } else {
            takePictureNow()
        }
    }

    override fun onToggleRecordingPause() {
        if (!isRecording) return
        if (isRecordingPaused) {
            controller.resumeRecording()
        } else {
            controller.pauseRecording()
        }
    }

    override fun onTakeVideoSnapshot() {}

    override fun onRequestPermission() {
        requestCameraPermissions()
    }

    override fun onClose() {
        if (isRecording) {
            finishAfterStopRecording = true
            controller.stopRecording()
            return
        }
        finish()
    }

    override fun onTapToFocus(normalizedX: Float, normalizedY: Float) {
        touchScreenOnTimer()
        controller.startFocusAndMetering(normalizedX, normalizedY, 1f, 1f, null)
    }

    override fun onTapToFocusPx(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float) {
        touchScreenOnTimer()
        controller.startFocusAndMetering(xPx, yPx, widthPx, heightPx, coordinateTransformer)
    }

    override fun onSetGridLines(enabled: Boolean) {
        gridLines = enabled
        prefs.edit().putBoolean(PREF_GRID_LINES, enabled).apply()
        publishUiState()
    }

    override fun onSetFramingHints(enabled: Boolean) {
        framingHints = enabled
        prefs.edit().putBoolean(PREF_FRAMING_HINTS, enabled).apply()
        if (!enabled) tiltDegrees = null
        updateAccelRegistration()
        publishUiState()
    }

    override fun onSetMirrorFront(enabled: Boolean) {
        mirrorFront = enabled
        prefs.edit().putBoolean(PREF_MIRROR_FRONT, enabled).apply()
        if (frontFacing && mode == CaptureMode.VIDEO && !isRecording) {
            bindCameraSession()
        } else {
            publishUiState()
        }
    }

    override fun onSetUltraHdr(enabled: Boolean) {}

    override fun onCycleVideoResolution() {
        preferredResolution = videoCaps.cycleResolution(preferredResolution)
        prefs.edit().putString(PREF_VIDEO_RESOLUTION, preferredResolution.name).apply()
        if (mode == CaptureMode.VIDEO && !isRecording) {
            bindCameraSession()
        } else {
            publishUiState()
        }
    }

    override fun onCycleVideoFrameRate() {
        preferredFps = videoCaps.cycleFps(preferredFps)
        prefs.edit().putInt(PREF_VIDEO_FPS, preferredFps).apply()
        if (mode == CaptureMode.VIDEO && !isRecording) {
            bindCameraSession()
        } else {
            publishUiState()
        }
    }

    override fun onSetStabilization(enabled: Boolean) {
        stabilization = enabled
        prefs.edit().putBoolean(PREF_VIDEO_STABILIZATION, enabled).apply()
        if (mode == CaptureMode.VIDEO && !isRecording) {
            bindCameraSession()
        } else {
            publishUiState()
        }
    }

    override fun onSetSpeechEnhancement(enabled: Boolean) {}

    override fun onSetSaveLocation(enabled: Boolean) {}

    override fun onSetCameraSounds(enabled: Boolean) {
        cameraSounds = enabled
        prefs.edit().putBoolean(PREF_CAMERA_SOUNDS, enabled).apply()
        publishUiState()
    }

    override fun onCycleVolumeKeys() {
        volumeKeyAction = volumeKeyAction.next()
        prefs.edit().putString(PREF_VOLUME_KEYS, volumeKeyAction.name).apply()
        publishUiState()
    }

    override fun onSetQuickOpenCamera(enabled: Boolean) {
        quickOpenCamera = enabled
        try {
            Settings.Secure.putInt(
                contentResolver,
                "camera_double_tap_power_gesture_disabled",
                if (enabled) 0 else 1,
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to update camera_double_tap_power_gesture_disabled", e)
            quickOpenCameraSupported = false
        }
        publishUiState()
    }

    // ---- Helpers ----

    private fun loadPersistedSettings() {
        gridLines = prefs.getBoolean(PREF_GRID_LINES, true)
        framingHints = prefs.getBoolean(PREF_FRAMING_HINTS, true)
        mirrorFront = prefs.getBoolean(PREF_MIRROR_FRONT, true)
        preferredResolution = runCatching {
            VideoResolution.valueOf(
                prefs.getString(PREF_VIDEO_RESOLUTION, VideoResolution.FHD.name)
                    ?: VideoResolution.FHD.name,
            )
        }.getOrDefault(VideoResolution.FHD)
        preferredFps = prefs.getInt(PREF_VIDEO_FPS, 30)
        stabilization = prefs.getBoolean(PREF_VIDEO_STABILIZATION, false)
        cameraSounds = prefs.getBoolean(PREF_CAMERA_SOUNDS, true)
        volumeKeyAction = runCatching {
            CameraVolumeKeyAction.valueOf(
                prefs.getString(PREF_VOLUME_KEYS, CameraVolumeKeyAction.Shutter.name)
                    ?: CameraVolumeKeyAction.Shutter.name,
            )
        }.getOrDefault(CameraVolumeKeyAction.Shutter)
        photoFlashMode = runCatching {
            CameraFlashMode.valueOf(
                prefs.getString(PREF_FLASH_MODE, CameraFlashMode.Auto.name)
                    ?: CameraFlashMode.Auto.name,
            )
        }.getOrDefault(CameraFlashMode.Auto)
        timerSeconds = prefs.getInt(PREF_TIMER_SECONDS, 0)
        syncQuickOpenCameraSetting()
    }

    private fun syncQuickOpenCameraSetting() {
        val disabled = Settings.Secure.getInt(
            contentResolver,
            "camera_double_tap_power_gesture_disabled",
            0,
        )
        quickOpenCamera = disabled == 0
    }

    private fun updateAccelRegistration() {
        val sm = sensorManager ?: return
        val sensor = accelSensor ?: return
        if (isResumedState && framingHints && !accelRegistered) {
            tiltFilterInit = false
            sm.registerListener(accelListener, sensor, SensorManager.SENSOR_DELAY_UI)
            accelRegistered = true
        } else if ((!isResumedState || !framingHints) && accelRegistered) {
            unregisterAccel()
        }
    }

    private fun unregisterAccel() {
        if (accelRegistered) {
            sensorManager?.unregisterListener(accelListener)
            accelRegistered = false
        }
    }

    private fun refreshStorageEstimateAsync() {
        lifecycleScope.launch {
            val available = withContext(Dispatchers.IO) {
                runCatching {
                    StatFs(Environment.getExternalStorageDirectory().path).availableBytes
                }.getOrDefault(CameraStorageEstimator.UNKNOWN_AVAILABLE_BYTES)
            }
            storageEstimate = if (mode == CaptureMode.VIDEO) {
                CameraStorageEstimator.estimateVideo(available)
            } else {
                CameraStorageEstimator.estimatePhoto(available)
            }
            publishUiState()
        }
    }

    private fun loadLatestGalleryThumbnailAsync() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val latest = CameraMediaStore.queryLatestMedia(applicationContext)
                    ?: return@withContext null
                val bmp = CameraMediaStore.loadThumbnail(applicationContext, latest.uri)
                latest to bmp
            } ?: return@launch
            val (latest, bmp) = result
            if (secureSession.onExistingGalleryLoaded(
                    latest.uri.toString(),
                    latest.mimeType,
                    isKeyguardLocked(),
                )
            ) {
                latestThumbnail = bmp
                publishUiState()
            }
        }
    }

    private fun loadThumbnailForUriAsync(uri: Uri) {
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                CameraMediaStore.loadThumbnail(applicationContext, uri)
            }
            if (bmp != null) {
                latestThumbnail = bmp
                publishUiState()
            }
        }
    }

    private fun publishUiState() {
        val locked = isKeyguardLocked()
        val restrictGallery = secureSession.shouldRestrictToSessionMedia(locked)
        val supportedModes = CameraLogic.buildSupportedModes(
            extensions = extensions,
            isImageCaptureIntent = isImageCaptureIntent,
            isVideoCaptureIntent = isVideoCaptureIntent,
        ).map(::toUiMode)

        val resolvedRes = videoCaps.resolveResolution(preferredResolution)
        val resolvedFps = videoCaps.resolveFps(preferredFps)
        val activeFlash = if (mode == CaptureMode.VIDEO) {
            if (videoTorchOn) CameraFlashMode.On else CameraFlashMode.Off
        } else {
            photoFlashMode
        }
        val activeStab = stabilization && videoCaps.stabilizationSupported

        uiStateHolder.update(
            CameraUiState(
                mode = toUiMode(mode),
                supportedModes = supportedModes,
                frontFacing = frontFacing,
                canFlipCamera = canFlipCamera,
                hasFlash = hasFlash,
                flashMode = activeFlash,
                timerSeconds = timerSeconds,
                countdownRemaining = countdownRemaining,
                zoomRatio = zoomRatio,
                minZoom = minZoom,
                maxZoom = maxZoom,
                isRecording = isRecording,
                isRecordingPaused = isRecordingPaused,
                recordingElapsedSeconds = recordingElapsedSeconds,
                recordingFormatLabel = CameraLogic.formatRecordingHeader(resolvedRes, resolvedFps),
                recordingStatusLabel = CameraLogic.formatRecordingStatus(
                    stabilizationOn = activeStab,
                    audioEnabled = hasAudioPermission(),
                ),
                sessionShotCount = sessionShotCount,
                latestThumbnail = if (restrictGallery && sessionShotCount == 0) {
                    null
                } else {
                    latestThumbnail
                },
                showThumbnail = !isImageCaptureIntent && !isVideoCaptureIntent && !restrictGallery,
                showSettingsScreen = showSettingsScreen && !locked,
                showSettingsButton = !isImageCaptureIntent && !isVideoCaptureIntent && !locked,
                settings = CameraSettingsState(
                    gridLines = gridLines,
                    framingHints = framingHints,
                    mirrorFront = mirrorFront,
                    video4k = resolvedRes == VideoResolution.UHD,
                    videoResolutionText = resolvedRes.label,
                    videoFps = resolvedFps,
                    stabilization = activeStab,
                    cameraSounds = cameraSounds,
                    volumeKeys = volumeKeyAction,
                    quickOpenCamera = quickOpenCamera,
                ),
                capabilities = CameraCapabilities(
                    aspectRatio = false,
                    recordingPause = true,
                    videoSnapshot = false,
                    mirrorFront = true,
                    photoResolution = false,
                    photoFormat = false,
                    ultraHdr = false,
                    videoStabilization = videoCaps.stabilizationSupported,
                    speechEnhancement = false,
                    saveLocation = false,
                    quickOpenCamera = quickOpenCameraSupported,
                ),
                isLocked = restrictGallery,
                isStorageFull = storageEstimate.isFull,
                isCapturing = isCapturing,
                permissionMissing = !hasCameraPermission(),
                statusError = statusError,
                tiltDegrees = tiltDegrees,
                flashOverlaySeq = flashOverlaySeq,
            ),
        )
    }

    private fun toUiMode(mode: CaptureMode): CameraUiMode = when (mode) {
        CaptureMode.NIGHT -> CameraUiMode.Night
        CaptureMode.PORTRAIT -> CameraUiMode.Portrait
        CaptureMode.HDR -> CameraUiMode.Hdr
        CaptureMode.AUTO -> CameraUiMode.Auto
        CaptureMode.PHOTO -> CameraUiMode.Photo
        CaptureMode.VIDEO -> CameraUiMode.Video
    }

    private fun fromUiMode(mode: CameraUiMode): CaptureMode? = when (mode) {
        CameraUiMode.Night -> CaptureMode.NIGHT
        CameraUiMode.Portrait -> CaptureMode.PORTRAIT
        CameraUiMode.Hdr -> CaptureMode.HDR
        CameraUiMode.Auto -> CaptureMode.AUTO
        CameraUiMode.Photo -> CaptureMode.PHOTO
        CameraUiMode.Video -> CaptureMode.VIDEO
        CameraUiMode.Pano -> null
    }
}
