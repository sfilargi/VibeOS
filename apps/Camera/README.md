# VibeOS Camera (`org.vibeos.camera`)

Shared VibeOS v5.1 Compose camera application built on **AndroidX CameraX 1.7** (`camera-core`,
`camera-camera2`, `camera-lifecycle`, `camera-video`, `camera-extensions`, `camera-compose`).
Replaces AOSP `Camera2` (`overrides: ["Camera2"]`) across all VibeOS devices with zero
device-specific code.

## Architecture & References
- **UI (`VibeOSCameraUiLib`, `ui/src/org/vibeos/camera/ui/`)**: VibeOS v5.1 Compose screens
  (`CameraPhoto`, `CameraVideo`, `CameraSettings`) on `VibeDesignSystem` (zero Material /
  AppCompat dependencies).
- **CameraX Engine (`src/org/vibeos/camera/CameraXController.kt`)**:
  - Viewfinder: `androidx.camera.compose.CameraXViewfinder` (`prebuilts/sdk/current/androidx/m2repository/androidx/camera/camera-compose/1.7.0-alpha03/`).
  - Extensions (`NIGHT`, `BOKEH`, `HDR`, `AUTO`): `ExtensionsManager.getInstanceAsync` +
    `ExtensionSessionConfig` (`camera-extensions-1.7.0-alpha03-samples-sources.jar`
    `ExtensionsManagerSamples.kt:35-51`). Modes are displayed only when
    `isExtensionAvailable(selector, mode)` returns `true` for the active camera.
  - Video: `Recorder` + `VideoCapture` querying `Recorder.getVideoCapabilities(cameraInfo)` for
    device-reported qualities (`720p`/`1080p`/`4K`), `supportedFrameRateRanges` (`30`/`60 fps`),
    and `isStabilizationSupported`, with live pause/resume and audio (`camera-video`
    `VideoCaptureDslSamples.kt:27-39`).
  - Zoom, focus, flash/torch, lens flip, timer, secure lock-screen launch
    (`SecureCameraActivity` for `STILL_IMAGE_CAMERA_SECURE` / `IMAGE_CAPTURE_SECURE`).
- **Device Extensions Providers**: Any device shipping a Camera2/CameraX Extensions provider
  (e.g. `devices/macan/camera-ext` on OnePlus 15R, or Google's vendor extensions on Pixel) is
  discovered automatically through AOSP `CameraExtensionsProxy` / `androidx.camera.extensions.impl`.

## Build & Test
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_macan-cp4a-userdebug} \
  ./vos build VibeOSCamera VibeOSCameraRoboTests

# Pure-JVM unit tests:
./vos shell bash vendor/vibeos/apps/Camera/tests/run.sh

# Host Robolectric Native Graphics (RNG) UI flow + v5.1 screenshot tests:
./vos shell bash vendor/vibeos/apps/Camera/robotests/run.sh

# v5.1 pixelmatch scoring (CameraPhoto, CameraVideo, CameraSettings >= 99%):
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/Camera/robotests/run.sh \
  --test org.vibeos.camera.CameraScreenshotTest \
  --out out/host/linux-x86/v51-scores/camera
```
