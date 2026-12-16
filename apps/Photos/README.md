# RamsPhotos (`org.vibeos.photos`)

Privileged RamsOS gallery app replacing AOSP `Gallery2` (`overrides: ["Gallery2"]`) and holding `ROLE_SYSTEM_GALLERY` (`config_systemGallery = "org.vibeos.photos"` in `VibeOSRamsFrameworkRes`), while keeping system `MediaProvider` and `Photopicker` APEX intact.

## What It Is

Implements all 11 screens of `mockup/apps/Photos.kt` on top of `RamsDesignSystem` (zero Material dependencies, zero network access, zero memories/faces/albums/autoplay):

- **Grid (`photos-grid`, `photos-grid-end`, `photos-empty`):** `MediaStore.Images` & `MediaStore.Video` newest-first grouped by day, 4 columns of `88 dp` square-corner thumbnails (`8 dp` gap) with a single caption line beneath (`HH:MM`, `"Video"` tag), `"N photos, M videos"` footer count, `Select` forward act, and a `Deleted` `PageRow` at the end of the grid.
- **Photo & Video detail (`photos-photo`, `photos-latest`, `photos-video`):** untitled header (`Back` to `"Photos"` or `"Camera"`), `Name` (`"Yesterday at 18:12"`), state line (EXIF lens / video duration + file size), full-aspect image or paused first-frame video (`Play` button underneath, never autoplays), `Earlier`/`Later` `PairRow`, and `Delete` / `Share` footer. Photo detail (`!isVideo`, including `Deleted` photo detail) supports stock-like multi-touch zoom & pan (`ZoomablePhotoBox` + `PhotoZoomMath`): pinch-zoom about the focal point (`1x` fit up to `5x–8x` / `2x` native 1:1 pixel), double-tap smooth zoom in/out at tap point (`2.5x` / `1x`), zoomed pan with inertial fling and edge bounds, horizontal swipe between photos when not zoomed or starting from a clamped horizontal edge, downward swipe-to-dismiss when not zoomed (disabled while zoomed), automatic zoom reset on photo change, and on-demand high-resolution region decode (`BitmapRegionDecoder` with full 8-orientation EXIF mapping + `ImageDecoder` fallback) when zoomed (`scale >= 1.35x`). Video items are unaffected.
- **Multi-select & deterministic Share (`photos-select`, `photos-share`):** socketed `Light(chosen)` at the right of each caption, red `Delete N` and `Share` opening a fixed list (`In Messages`, `In Mail`, `In Files`).
- **Unified 1-step Delete & 2-step Erase (`photos-deleted`, `photos-deleted-photo`, `photos-erase`):** moves items via `MediaStore.MediaColumns.IS_TRASHED = 1` (permitted silently by `ROLE_SYSTEM_GALLERY`'s `write_media_images` / `write_media_video` app-ops) with exact deletion timestamps recorded in local SQLite (`rams_photos_deleted_meta.db`), follows Android MediaProvider's 30-day trash expiry (communicated in UI as "kept for 30 days"), supports 1-step `Put back`, and permanent 2-step `Erase`.
- **Intents:** `ACTION_MAIN` (`LAUNCHER` / `APP_GALLERY`), `ACTION_VIEW` (`image/*`, `video/*`), and `com.android.camera.action.REVIEW` (`VibeOSCamera` `Photos` button). Declares `<queries>` for `org.vibeos.messages`, `org.vibeos.mail`, and `org.vibeos.files` for deterministic sharing. Leaves `PICK_IMAGES` / `GET_CONTENT` unhandled so third-party apps continue using system `Photopicker`.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock \
  env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsPhotos RamsPhotosRoboTests
```

## How to Test

- **Pure-JVM formatting & grouping tests + manifest/overlay host checks:**
  ```bash
  ./vos test
  ```
- **Host Robolectric Native Graphics (11-screen golden diff + UI flow + SQLite metadata store):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Photos/robotests/run.sh
  ```

## On-Device Verification

```bash
# Confirm ROLE_SYSTEM_GALLERY and MediaStore trash state
adb shell cmd role get-role-holders android.app.role.SYSTEM_GALLERY
adb shell dumpsys package org.vibeos.photos | grep -E "queriesPackages|READ_MEDIA"
# Open Photos, delete a photo, verify no logcat rescan loop ("Ignoring mutation of date_expires")
adb logcat -d -s MediaProvider | grep -i date_expires
# Photo viewer zoom & decode checks on device:
# 1. Open a 12MP/50MP photo -> pinch-zoom in about an off-center corner -> detail stays under fingers and sharpens after ~100ms region decode.
# 2. Double-tap off-center -> zooms in to 2.5x at tap point; double-tap again -> resets to 1x fit.
# 3. While zoomed -> pan with fling clamps at edges; vertical swipe down pans and does NOT dismiss.
# 4. At 1x fit -> swipe left/right steps Earlier/Later; swipe down dismisses; switching photos resets zoom to 1x.
# 5. Open a video -> pinch/double-tap do not zoom; Play/Pause unaffected.
```

## What Is Not Done Yet

- On-device verification on OnePlus 15R (`macan`): verifying `VibeOSCamera` `Photos` key → `REVIEW` handoff, portrait photo/video orientation aspect ratios, live MediaStore `IS_TRASHED` (30-day expiry) / `Put back` / `Erase`, `"Share -> In Files"`, and third-party `PICK_IMAGES` routing to `Photopicker`.
