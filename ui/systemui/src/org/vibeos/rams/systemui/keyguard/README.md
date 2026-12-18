# RamsLockscreen (`org.vibeos.rams.systemui.keyguard`, Task P3.4)

RamsOS keyguard lock face inside `RamsSystemUILib` (`vendor/vibeos/ui/systemui/`), built strictly on `RamsDesignSystem` with zero Material dependencies for SystemUI's Flexiglass `Scenes.Lockscreen`.

## What It Is

Replaces Android's lock screen chrome with the settled RamsOS lock face (`LockMockup`, `Screens.kt:70-82`, `HANDOFF.md:206-230`, and Owner `DECISION-8 = B`):

- **Transparent Surface over Wallpaper & Live Contrast (`RamsLockscreen.kt`, `RamsLockscreenHost.kt`):**
  - Renders with transparent `RamsScreen(background = Color.Transparent)` over the live lock wallpaper (`NotificationShadeWindowControllerImpl` keeps `FLAG_SHOW_WALLPAPER` while locked; `VibeOSRamsSystemUIRes` sets `lockscreen_behind_scrim_alpha = 0.0` matching stock OnePlus `ScrimState.KEYGUARD` so the paper-white `#F2F2F0` default wallpaper displays undimmed, matching Home).
  - Observes `SysuiColorExtractor` (`HINT_SUPPORTS_DARK_TEXT`) via `RamsLockscreenHost` and reuses `RamsWallpaperContrastSpec` / `WallpaperSurfaceColors` from `RamsDesignSystem` (shared with `RamsLauncher`): dark text (`#FF000000`, no shadow) and dark UDFPS ring on the paper-white default wallpaper; white text (`#FFFFFFFF`, `#B0000000` drop shadow) and white UDFPS ring on dark wallpapers.
  - During AOD (`KeyguardInteractor.isDozing == true`), `SceneRevealScrim` (`LightRevealScrim`) is solid black `#000000`, `RamsLockscreen` forces crisp white clock/date/UDFPS ring (no drop shadow), and hides interactive buttons (`PairRow` Torch/Camera and `Footer` Unlock) matching AOSP `LockscreenContent` `nonAuthUI`.
  - Bouncer (`RamsBouncer`: PIN/Password/Pattern/SIM) keeps its full-bleed opaque `Rams.Paper` (`#F2F2F0`) surface, matching AOSP's no-blur `bouncer_fallback_bg` and stock OnePlus's no-blur `1.0f` scrim.
- **Identical Face geometry to Home (`RamsLockscreen.kt`):**
  - `Face` sits at `Grid.Band + 66.dp` below `Grid.Top` (`173 dp` from top edge, matching `HomeMockup` / `RamsLauncher` so nothing moves when unlocking): `15 sp` `Rams.QuietInk` date, `88 sp` Light tabular clock shifted `-4 dp` (capped at `1.3x` accessibility font scale), optional `Next` calendar commitment, and `1 px` `Hairline()`.
  - `14 dp` below the hairline sits the count-only Ledger sentence (`"3 from people and 3 from machines in the Ledger."` or `"Nothing is waiting in the Ledger."`) — never sender names, app labels, or message previews.
  - Bottom `PairRow` (`795..843 dp`): `Torch` `LightButton` (`183.5 dp`) at left, `Camera` `HairlineButton` (`183.5 dp`) at right.
  - Bottom `Footer` (`851..899 dp`): `Unlock ↑` `ForwardButton` (`183.5 dp`) at right; vertical upward swipe anywhere exceeding `120 dp` also opens `Overlays.Bouncer`. `KEYCODE_BACK` is consumed as a no-op.
- **Direct-Boot & Privacy Security (`RamsLockscreenLogic.kt`, `RamsLockscreenController.kt`):**
  - Never accesses CE SharedPreferences or CE files before FBE unlock.
  - Queries `CalendarContract.Instances` (7-day `Next` event) off the main thread **only** when `UserManager.isUserUnlocked` AND `Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS == 1` (fail-closed default `0`) AND `Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS != 0` AND `READ_CALENDAR` is granted AND `DevicePolicyManager` does not disable secure/unredacted lockscreen notifications. Otherwise `nextEvent` stays `null` without ever invoking `ContentResolver.query(CalendarContract...)`.
  - Reads aggregate integer Ledger counts from `RamsLedgerLib`'s Direct-Boot-aware `LedgerCountProvider` (`content://org.vibeos.launcher.ledger.counts/counts`, requiring `STATUS_BAR_SERVICE`) with zero PII crossing processes.
  - Respects `DevicePolicyManager.getCameraDisabled()` and `KEYGUARD_DISABLE_SECURE_CAMERA` and launches `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE` with `FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS`.
- **Silent Ultrasonic UDFPS (`DECISION-8 = B`, `UdfpsSensorPixels`, `RamsLockscreenUdfpsOverlay`):**
  - On `macan`, the ultrasonic sensor `[636, 2089, 98]` px (`(212.0 dp, 696.33 dp)`, radius `32.67 dp`, vertical band `663.67..729.00 dp`) sits in pure `Rams.Paper` well clear of `Face` (`< 430 dp`) and `PairRow` (`795..843 dp`).
  - While `udfpsState` is `UdfpsLockState.Armed`, draws **only** a single `8 dp` unlit ink ring (`Light(false)`) centred on the sensor coordinates — no fingerprint icon, no animation, no ripple, and zero touch interception. When `UdfpsLockState.NotArmed` (BFU StrongAuth, lockout, no enrolled prints, or Bouncer open), nothing is drawn.

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib RamsLockscreenRoboTests
```

## Testing

- **Pure-JVM host unit tests** (also run automatically by `./vos test` via `tools/vblobs/tests/test_rams_lockscreen_host.py`):
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/keyguard-tests/run.sh
  ```
- **Host Robolectric Native Graphics (RNG) Compose, Direct Boot security, UDFPS pixel/bounds, and `1272 x 2800` golden screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/keyguard-robotests/run.sh
  ```

## Usage (P3.7 `SystemUI` Hook)

Inside `LockscreenContent` / `LockscreenScene` when `R.bool.config_vibeosRamsUiEnabled` is `true`:

1. Map `DeviceEntryUdfpsInteractor.isListeningForUdfps` + `UdfpsOverlayInteractor.udfpsOverlayParams` into `UdfpsLockState.Armed(UdfpsSensorPixels(sensorBounds.exactCenterX(), sensorBounds.exactCenterY(), sensorBounds.width() / 2f))` (or `UdfpsLockState.NotArmed` when not listening / StrongAuth / Bouncer open).
2. Wire `RamsLockscreenBridgeState`:
   - `torchOn` / `hasTorch` / `onToggleTorch` -> SystemUI `FlashlightController` / `FlashlightInteractor` (preserving `macan` Oplus strength & thermal patches `0009` / `0019`);
   - `onOpenCamera` -> SystemUI `CameraIntents.getSecureCameraIntent(...)` / `KeyguardQuickAffordance` secure camera transition (`KeyguardOcclusionInteractor` -> `Scenes.Occluded` without unlocking `DeviceUnlockedInteractor`);
   - `onUnlock` -> Flexiglass transition to `Overlays.Bouncer` (or dismiss if insecure);
   - `ledgerCounts` -> `null` to read `LedgerCountProvider` directly (or optional `ActiveNotificationsInteractor` fallback).
3. Mount `LiveRamsLockscreen(bridge = ..., enableInternalSwipeUp = ...)` (or `RamsLockscreenViewFactory.create(...)`).
4. Suppress stock `DeviceEntryIcon` (fingerprint icon drawable) and `AuthRippleScrim` (dwell and unlock ripples), while keeping `UdfpsControllerOverlay`'s `REASON_AUTH_KEYGUARD` touch overlay active on `Scenes.Lockscreen` (and screen-off AOD/doze via patches `0012`/`0017`) and detached on `Overlays.Bouncer`.

## On-Phone Verification Checks

```bash
# Confirm default ImageWallpaper and light color hints (HINT_SUPPORTS_DARK_TEXT)
adb shell dumpsys wallpaper
# Expected: ImageWallpaper active, primaryColors reports #fff2f2f0 with h: 1 (or 5, HINT_SUPPORTS_DARK_TEXT set).

# Confirm NotificationShade window carries SHOW_WALLPAPER while locked
adb shell dumpsys window windows | grep -A8 NotificationShade
# Expected: SHOW_WALLPAPER present in NotificationShade flags while the lock screen is visible.

# Visual checks:
# - Lock screen and Home screenshots both show plain paper white (#F2F2F0) with crisp dark text
#   and dark status-bar notices, with zero colour shift on unlock.
# - Swiping up to Bouncer opens the flat Paper (#F2F2F0) PIN/Password/Pattern/SIM surface.
# - Entering AOD displays black background (#000000) with crisp white clock and no Torch/Camera/Unlock buttons.
```

## What Is Not Done Yet

- Live on-device verification on OnePlus 15R (`macan`) (Direct Boot BFU boot, transparent paper-white lock screen & Home parity, silent ultrasonic UDFPS unlock, secure camera occlusion, AOD black rendering, and Ledger count updates).
