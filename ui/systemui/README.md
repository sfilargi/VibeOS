# RamsSystemUILib (`vendor/vibeos/ui/systemui/`)

Modular RamsOS SystemUI surfaces built strictly on `RamsDesignSystem` (`org.vibeos.rams.design`) with zero Material dependencies. Linked into `SystemUI-core` behind `R.bool.config_vibeosRamsUiEnabled` (`false` in base AOSP, `true` in `VibeOSRamsSystemUIRes`) by `vendor/vibeos/patches/frameworks/base/0055-SystemUI-optional-RamsOS-surfaces-and-keyguard-integ.patch` (P3.7).

`RamsSystemUILib` compiles with `platform_apis: true` and intentionally does **not** depend on `SystemUI-core` (avoiding a circular Soong dependency). Each surface exposes stateless composables, Direct-Boot-safe Android platform controllers, and lightweight bridge contracts wired by thin `@SysUISingleton` hosts under `frameworks/base/packages/SystemUI/src/com/android/systemui/rams/`.

## Surfaces

- **`statusbar` (`RamsStatusLine`, P3.2):**
  Two text halves flanking `displayCutout.boundingRectTop` (`8 dp` clearance each side, `24 dp` margins, `47 dp` cutout band). Silent when normal; shows `"Flight mode"`, `"No connection"`, `"Battery 18%"` (`<= 20%`), red `"Battery 7%"` (`<= 10%`), and green `"On a call  MM:SS"`. Wired via `RamsStatusBarHost` in `StatusBarRootFactory` with a `0 dp` `View.GONE` `PhoneStatusBarView` anchor so `HomeStatusBarComponent` stays initialized while zero stock icons paint.
- **`controls` (`RamsControlsSheet`, P3.3):**
  Pull-down `Paper` sheet (`0.22f` `Rams.Ink` scrim) with linear `Brightness` (patch `0002`), owner-requested `Auto-brightness` switch, stepless `Media` volume (patch `0007`), `Silence`, Oplus multi-level/thermal-safe `Torch` (patches `0009`/`0019`), `Internet`, privileged `Flight mode`, and `Bluetooth`. Wired via `RamsControlsHost` across `QuickSettingsScene`, `ShadeScene`, `QuickSettingsShadeOverlay`, and `NotificationsShadeOverlay`, plus `RamsSystemUiStartable` for the `STATUS_BAR`-protected `ACTION_EXPAND_CONTROLS` fallback.
- **`keyguard` (`RamsLockscreen`, P3.4):**
  Direct-Boot-safe lock face matching `HomeScreen` `Face` position, CE-gated `Next` event, aggregate `Ledger` count sentence (zero PII), `Torch` / secure `Camera` (`CameraGestureHelper` → `Scenes.Occluded`), and Owner `DECISION-8 = B` single `8 dp` unlit ink ring (`Light(false)`) centred on the ultrasonic UDFPS sensor (`macan` `[636, 2089, 98]` px) while armed. Wired via `RamsLockscreenHost` in `LockscreenContent`, preserving `LockscreenBehindScrim` and `LockscreenFrontScrim` (black AOD/screen-off), suppressing `AuthRippleScrim` / `AuthRippleController`, and hiding `sharedNotificationContainer` so stock notification cards never paint over Lockscreen or Controls.
- **`bouncer` (`RamsBouncer`, P3.5):**
  PIN (`5`-row round-ended `68 dp` `Keypad`), Password (`directBootAware` `RamsKeyboard`), Pattern (`3 × 3` monochrome `Rams.Ink` grid), and SIM PIN / 3-step SIM PUK bouncers. Wired via `RamsBouncerHost` in `BouncerOverlay` directly to `AuthenticationInteractor` (`LockPatternUtils.checkCredential()` + `credential.zeroize()`), `BouncerInteractor`, `SimBouncerInteractor`, `BouncerActionButtonInteractor`, and `LockPatternUtils.getStrongAuthForUser`.
- **`dialogs` (`RamsVolumeDialog` & `RamsPowerMenu`, P3.6):**
  Flat `Paper` `10 dp` `1 px`-bordered `CalibratedSlider` volume card with inline two-button hearing-safety confirmation (`RamsVolumeDialogHost` in `VolumeDialog` / `VolumeDialogPlugin`), and full-screen RamsOS Power menu + spinner-free shutdown UI (`RamsGlobalActionsHost` in `GlobalActionsImpl`).

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib SystemUI VibeOSRamsSystemUIRes RamsLauncher selinux_policy
```

## Testing

- **Full host suite (runs all pure-JVM Phase 3 tests + integration & overlay checks):**
  ```bash
  ./vos test
  ./vos blobs policy-check macan
  ./vos patch
  ```
- **Host Robolectric Native Graphics (RNG) suites (`1272 x 2800 px @ 480 dpi`):**
  ```bash
  ./vos shell bash vendor/vibeos/ui/systemui/statusbar-robotests/run.sh
  ./vos shell bash vendor/vibeos/ui/systemui/controls-robotests/run.sh
  ./vos shell bash vendor/vibeos/ui/systemui/keyguard-robotests/run.sh
  ./vos shell bash vendor/vibeos/ui/systemui/bouncer-robotests/run.sh
  ./vos shell bash vendor/vibeos/ui/systemui/dialogs-robotests/run.sh
  ```

## What Is Not Done Yet

- On-device runtime & hardware verification on OnePlus 15R (`macan`) after OTA from Release 18 → Release 19 (BFU Direct Boot boot-PIN unlock into FBE CE decryption, 5-try 30-second hardware lockout persistence across reboot, silent ultrasonic UDFPS unlock with single `8 dp` unlit ring on screen-on and screen-off AOD/doze via patches `0012`/`0017`, secure camera `Scenes.Occluded` transition without exposing Photos, live pull-down Controls, Volume rockers, and long-press Power menu).
