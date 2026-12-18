# RamsSystemUILib (`vendor/vibeos/ui/systemui/`)

Modular RamsOS SystemUI surfaces built strictly on `RamsDesignSystem` (`org.vibeos.rams.design`) with zero Material dependencies. Linked into `SystemUI-core` behind `R.bool.config_vibeosRamsUiEnabled` (`false` in base AOSP, `true` in `VibeOSRamsSystemUIRes`) by `vendor/vibeos/patches/frameworks/base/0055-SystemUI-optional-RamsOS-surfaces-and-keyguard-integ.patch` (P3.7).

`RamsSystemUILib` compiles with `platform_apis: true` and intentionally does **not** depend on `SystemUI-core` (avoiding a circular Soong dependency). Each surface exposes stateless composables, Direct-Boot-safe Android platform controllers, and lightweight bridge contracts wired by thin `@SysUISingleton` hosts under `frameworks/base/packages/SystemUI/src/com/android/systemui/rams/`.

## Surfaces

- **`statusbar` (`RamsStatusLine`, P3.2):**
  Two text halves flanking `displayCutout.boundingRectTop` (`8 dp` clearance each side, `24 dp` margins, `47 dp` cutout band). Silent when normal; shows `"Flight mode"`, `"No connection"`, `"Battery 18%"` (`<= 20%`), red `"Battery 7%"` (`<= 10%`), and green `"On a call  MM:SS"`. Wired via `RamsStatusBarHost` in `StatusBarRootFactory` with a `0 dp` `View.GONE` `PhoneStatusBarView` anchor so `HomeStatusBarComponent` stays initialized while zero stock icons paint. Transparent over Lockscreen (non-bouncer) and Home with notice contrast driven by `SysuiColorExtractor` (`HINT_SUPPORTS_DARK_TEXT`), opaque `Rams.Paper` over normal apps and Bouncer.
- **`controls` (`RamsControlsSheet`, P3.3):**
  Pull-down `Paper` sheet (`0.22f` `Rams.Ink` scrim) with linear `Brightness` (patch `0002`), owner-requested `Auto-brightness` switch, stepless `Media` volume (patch `0007`), `Silence`, Oplus multi-level/thermal-safe `Torch` (patches `0009`/`0019`), `Internet`, privileged `Flight mode`, and `Bluetooth`. Wired via `RamsControlsHost` across `QuickSettingsScene`, `ShadeScene`, `QuickSettingsShadeOverlay`, and `NotificationsShadeOverlay` directly onto SystemUI's `ScreenBrightnessInteractor`, `SystemSettings` (`UserTracker`), `VolumeDialogController`, `FlashlightInteractor`, `ZenModeController`, `AirplaneModeInteractor`, and `ActivityStarter`.
- **`keyguard` (`RamsLockscreen`, P3.4):**
  Transparent Direct-Boot-safe lock face over the live system/lock wallpaper (default plain RamsOS paper white `#F2F2F0`, with `lockscreen_behind_scrim_alpha = 0.0` matching stock OnePlus `ScrimState.KEYGUARD`) matching `HomeScreen` `Face` position, contrast driven by `SysuiColorExtractor` (`HINT_SUPPORTS_DARK_TEXT`, dark text on paper white / light text + drop shadow on dark wallpaper / crisp white over black `LightRevealScrim` during AOD with interactive buttons hidden), CE-gated `Next` event, aggregate `Ledger` count sentence (zero PII), `Torch` (exclusively via `FlashlightInteractor`) / secure `Camera` (`CameraGestureHelper` → `Scenes.Occluded`), and Owner `DECISION-8 = B` single `8 dp` unlit ring (`Light(false)`) centred on HAL-reported ultrasonic UDFPS bounds (hidden until bounds arrive). Wired via `RamsLockscreenHost` in `LockscreenContent` with `NotificationLockscreenUserManager` privacy/DPM fail-closed checks, preserving `LockscreenBehindScrim` and `LockscreenFrontScrim` (black AOD/screen-off), suppressing `AuthRippleScrim` / `AuthRippleController`, and hiding `sharedNotificationContainer` so stock notification cards never paint over Lockscreen or Controls.
- **`bouncer` (`RamsBouncer`, P3.5):**
  PIN (`5`-row round-ended `68 dp` `Keypad`), Password (`directBootAware` `RamsKeyboard`), Pattern (`3 × 3` monochrome `Rams.Ink` grid), and SIM PIN / 3-step SIM PUK bouncers. Wired via `RamsBouncerHost` in `BouncerOverlay` directly to `AuthenticationInteractor` (`LockPatternUtils.checkCredential()` + `credential.zeroize()`), `BouncerInteractor`, `SimBouncerInteractor`, `BouncerActionButtonInteractor`, and `LockPatternUtils.getStrongAuthForUser`.
- **`dialogs` (`RamsVolumeDialog` & `RamsPowerMenu`, P3.6):**
  Flat `Paper` `10 dp` `1 px`-bordered `CalibratedSlider` volume card with inline two-button hearing-safety confirmation (`RamsVolumeDialogHost` in `VolumeDialog` / `VolumeDialogPlugin`), and full-screen RamsOS Power menu + spinner-free shutdown UI (`RamsGlobalActionsHost` in `GlobalActionsImpl`).

## Building

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib SystemUI VibeOSRamsSystemUIRes RamsLauncher services selinux_policy
```

## Runtime Kill Switch & Automatic Crash-Loop Fallback

Because `VibeOSRamsSystemUIRes` is a static product RRO (`config_vibeosRamsUiEnabled=true`) and cannot be disabled at runtime, `RamsUiConfig` also requires system property `persist.vibeos.rams.systemui` to be unset or `!= "0"` (default: on). Policy (`vendor/vibeos/sepolicy/private/vibeos_rams_systemui.te` and `property_contexts`) lets SystemUI read the property, `system_server` read/set it, and `shell` (adb) read it on all builds and set it on `userdebug`/`eng` builds.

### Manual Fallback to Stock AOSP SystemUI Surfaces (Over ADB)

```bash
# 1. Disable RamsOS SystemUI surfaces (persists across reboots):
adb shell setprop persist.vibeos.rams.systemui 0

# 2. Restart SystemUI (userdebug with adb root) OR reboot (no root required):
adb root && adb shell killall com.android.systemui
# or:
adb reboot
```

On restart, `RamsSystemUiStartable` logs:
`RamsOS SystemUI surfaces disabled by persist.vibeos.rams.systemui=0; running stock AOSP SystemUI surfaces`, and status bar, shade/QS, lock screen, bouncer, volume dialog, and power menu all run stock AOSP surfaces.

### Re-enable RamsOS SystemUI Surfaces

```bash
adb shell setprop persist.vibeos.rams.systemui 1
adb root && adb shell killall com.android.systemui
# or:
adb reboot
```

### Automatic Crash-Loop Protection

In `system_server` (`AppErrors` + `RamsSystemUiCrashGuard`), whenever `ro.vibeos.ui.rams=true` and `persist.vibeos.rams.systemui != "0"`, any Java or native crash in `com.android.systemui` is counted in a 120-second monotonic sliding window. On the **3rd crash within 120 seconds** — before `PackageWatchdog` reaches its 5-crash/60-second threshold and escalates to `RescueParty` — `system_server` automatically sets `persist.vibeos.rams.systemui=0` and logs an `E/ActivityManager` message (local logcat only, no telemetry). The next SystemUI restart boots cleanly on stock AOSP surfaces.

### On-Phone Verification Checks

```bash
# Verify property label and default state (empty or != 0 -> RamsOS active):
adb shell getprop -Z persist.vibeos.rams.systemui
# Expected: u:object_r:vibeos_rams_systemui_prop:s0
adb shell getprop persist.vibeos.rams.systemui
# Expected: (empty) or 1

# Verify manual kill switch and stock fallback:
adb shell setprop persist.vibeos.rams.systemui 0
adb root && adb shell killall com.android.systemui
adb logcat -d -s RamsSystemUiStartable:W
# Expected: RamsOS SystemUI surfaces disabled by persist.vibeos.rams.systemui=0; running stock AOSP SystemUI surfaces

# Verify re-enable:
adb shell setprop persist.vibeos.rams.systemui 1
adb root && adb shell killall com.android.systemui
adb shell getprop persist.vibeos.rams.systemui
# Expected: 1

# Optional: verify automatic crash-loop fallback (3 crashes within 120 s):
adb shell am crash com.android.systemui
sleep 3
adb shell am crash com.android.systemui
sleep 3
adb shell am crash com.android.systemui
adb shell getprop persist.vibeos.rams.systemui
# Expected: 0
adb logcat -d -s ActivityManager:E | grep "persist.vibeos.rams.systemui=0"
# Expected: SystemUI crashed 3 times within 120s while RamsOS SystemUI surfaces were enabled; setting persist.vibeos.rams.systemui=0 ...
# Restore afterwards:
adb shell setprop persist.vibeos.rams.systemui 1
adb root && adb shell killall com.android.systemui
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
