# RamsSystemUILib (`vendor/vibeos/ui/systemui/`)

Modular VibeOS v5 SystemUI surfaces built strictly on `RamsDesignSystem` (`com.vibeos.ui.*`: `#000000` black canvas, `#F4ECDB` cream ink/outlines, `#F26B1F` orange accent, Inter 4.1 ExtraLight/Light, zero Material dependencies). Module name `RamsSystemUILib` and package `org.vibeos.rams.systemui.*` are kept unchanged; linked into `SystemUI-core` behind `R.bool.config_vibeosRamsUiEnabled` (`false` in base AOSP, `true` in `VibeOSRamsSystemUIRes`).

`RamsSystemUILib` compiles with `platform_apis: true` and intentionally does **not** depend on `SystemUI-core`. Each surface exposes stateless composables, Direct-Boot-safe Android platform controllers, and lightweight bridge contracts wired by thin `@SysUISingleton` hosts under `frameworks/base/packages/SystemUI/src/com/android/systemui/rams/`.

## What Changed (v5 Migration)

Every RamsOS paper-white (`#F2F2F0`) surface in `RamsSystemUILib` has been replaced by the VibeOS v5 design (`~/.cache/vibeos/home/ui-v5/VibeOS-v5/design/mockups/`):

- **`keyguard` (`RamsLockscreen`, mockups `Main` & `Fingerprint`):**
  Full-bleed `#000000` canvas, `96 sp` ExtraLight tabular `clockHero` at `96 dp`, weather or real date + CE-gated next calendar event at `212 dp`, aggregate count-only notification badges from SystemUI's real `ActiveNotificationsInteractor` at `252 dp` (zero PII, Direct-Boot safe), AOSP's real lock-screen notification stack in the safe vertical band (`292..633 dp`) above the `96 dp` dashed `VibeFingerprintRing` when `UdfpsLockState.Armed` (or vertical `300 dp` `SwipeTrack(Up)` unlock groove when `NotArmed`), and bottom `174 × 60 dp` left Torch & right secure-Camera `SwipeTrack` grooves (hidden on AOD/doze).
- **`bouncer` (`RamsBouncer`, mockup `Pin` + Password / Pattern / SIM PIN+PUK):**
  `Pin` matches `Pin.dc.html` (top-left `48 dp` `ArrowLeft` back button, centred `14 dp` cream dots at `250 dp`, orange/muted message line at `196 dp`, filled `Unlock` pill at `276 dp`, `280 dp` `3 × 4` circular `72 dp` keypad at `328 dp`, bottom full-width `"Swipe right to make an emergency call"` / `"Swipe right to return to call"` `SwipeTrack`). Password, Pattern, and SIM PIN/PUK bouncers share the same v5 frame while preserving credential zeroization, framework lockout enforcement, StrongAuth checks, and 20-second idle auto-clear.
- **`statusbar` (`RamsStatusLine`, non-mockup v5 surface):**
  Two Inter Light `14 sp` tabular halves flanking `displayCutout.boundingRectTop` (`8 dp` clearance each side, `24 dp` margins, `47 dp` cutout band) on `#000000` or transparent over lock/home. Silent when normal; shows muted `"Flight mode"` / `"No connection"` / `"Battery 18%"`, orange `"Battery 7%"` (`<= 10%`), and orange `AccentDot` + `"On a call  MM:SS"`. Exact 50% horizontal split (mirrored in RTL, matching OnePlus OxygenOS `OplusPanelViewPagerController.java:1572-1583`): pulling down or tapping the left half opens Notifications (`Overlays.NotificationsShade`); right half opens Control center (`Overlays.QuickSettingsShade`).
- **`notifications` (`VibeNotificationsStyle`, `VibeNotificationsShadeHeader`, `VibeNotificationsShadeFooter`, `RamsShadePager`):**
  Release 30 removes the Ledger (`ui/ledger`) completely and runs AOSP's real `NotificationStackScrollLayout` (RemoteViews, grouping, bundling, swipe-to-dismiss, expand/collapse, inline reply & actions, snooze enabled by default, guts, heads-up, media) inside Dual Shade's `Overlays.NotificationsShade` themed in VibeOS v5 (`#000000` canvas, `24 dp` rounded cards with CSS-snapped `1.5 dp` `#F4ECDB` cream outline, `24 dp` margins, `12 dp` card gaps, zero drop shadows/blur) with floating opaque haloed top header and bottom `"Manage"` / `"Clear all"` pills mounted above `SharedNotificationContainer`. Swiping horizontally across empty shade space pages between Notifications (`Overlays.NotificationsShade`) and Control center (`Overlays.QuickSettingsShade`) via AOSP's `SceneInteractor.replaceOverlay` / `FromNotificationsShadeToQuickSettingsShadeTransition`, matching stock OxygenOS `OplusPanelViewPagerController` / `OplusAxisSwipeDetector` / `OplusSwipeDetector` thresholds (`1.6x` touchSlop horizontal lock, `30 dp` + `250 dp/s` fling, `90 dp` drag, RTL-mirrored, excluding notification cards, bottom pills, Brightness/Media sliders, and Control center sub-pages).
- **`controls` (`RamsControlsSheet` & `VibePanelScreens`, mockups `PanelShade`, `PanelExpanded`, `PanelEdit`, `PanelInternet`, `PanelBluetooth`):**
  Stays the Control center on the top-right half (`Overlays.QuickSettingsShade`) with real platform state and actions (`Brightness` `LevelSlider`, `Internet` / `Bluetooth` sheets, `Torch` with Oplus multi-level strength and thermal lockout, `Do Not Disturb`, `Auto-rotate`, `Battery Saver`, `Airplane mode`, `Location`, `Night Light`, Direct-Boot-safe tile order editing, Settings, Power menu) plus Page 2 `Auto-brightness` switch and stepless `Media` volume `LevelSlider`.
- **`dialogs` (`RamsPowerMenu` [mockup `PanelPower`] & `RamsVolumeDialog` [non-mockup v5 surface]):**
  `PanelPower` provides `ScreenHeader("Power", close)`, three `92 dp` swipe-right-to-confirm grooves (`Power off`, `Restart`, `Emergency`), `Lockdown` `ListRow`, and calm spinner-free shutdown status text. `RamsVolumeDialog` renders a `#000000` `24 dp` rounded `vibeOutline` card with stream `IconBadge`, `LevelSlider` mapped to `macan` stepless volume (`0..160`), and inline `Cancel` / filled `Raise` hearing-safety confirmation.

## Deviations from Mockups (With Reasons)

1. **Responsive `424 dp` (`macan`) layout vs hardcoded `412 px` mockup positions:** Mockups are authored on `412 × 915 px` and hardcode `left: 160px` on `Main`'s unlock groove, `left: 66px` on `Pin`'s keypad, `left: 182px` on `PanelShade`'s grabber, and `W = 340px` on `PanelExpanded`'s brightness slider. All shipped screens stay responsive to `424 dp` (`Alignment.TopCenter` / `fillMaxWidth()`) with zero hardcoded `412 dp` offsets.
2. **No fake data in shipped builds:**
   - **Lock screen weather (`Main` / `Fingerprint`):** VibeOS ships no weather service; live lock screen displays real date and CE-gated next calendar event when `weather == null`.
   - **`Find My Device` (`PanelPower`):** Omitted by default (`showFindMyDevice = false`) because VibeOS ships no Google services.
   - **UDFPS ring position (`Fingerprint`):** Live builds centre the `96 dp` dashed ring on HAL-reported `UdfpsSensorPixels` (`(212 dp, 696.33 dp)` on `macan`), not the mockup's fixed `top = 494 dp` (`useMockupFingerprintPosition` is used only for offline mockup capture).
   - **Live QS tiles without SystemUI bridge yet:** `Hotspot`, `Screen record`, `Cast`, `Now playing` media session, and live `PanelShade` notification rows fall back cleanly (no fake items) until `RamsControlsHost` in `frameworks/base` exposes those interactors.
3. **`PanelExpanded` Page 2:** Retains the owner-required `Auto-brightness` switch and stepless `Media` volume `LevelSlider` on the second page via the bottom page-dot switcher, leaving Page 1 faithful to `PanelExpanded.dc.html`.

## Building & Testing

```bash
# Build for macan (always hold build.lock and set VIBEOS_LUNCH):
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSystemUILib VibeOSRamsSystemUIRes \
    RamsLockscreenRoboTests RamsBouncerRoboTests RamsControlsRoboTests \
    RamsDialogsRoboTests RamsStatusLineRoboTests \
    SystemUI RamsLauncher

# Full host test suite (pure-JVM tests + invariants):
./vos test

# Host Robolectric Native Graphics (RNG) suites (1272 x 2800 px @ 480 dpi):
vendor/vibeos/ui/systemui/keyguard-robotests/run.sh
vendor/vibeos/ui/systemui/bouncer-robotests/run.sh
vendor/vibeos/ui/systemui/controls-robotests/run.sh
vendor/vibeos/ui/systemui/dialogs-robotests/run.sh
vendor/vibeos/ui/systemui/statusbar-robotests/run.sh

# Offline v5 pixelmatch scorer across all 9 SystemUI mockups:
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/ui/systemui/controls-robotests/run.sh \
  --test org.vibeos.rams.systemui.controls.VibeSystemUiV5CaptureTest \
  --out out/host/linux-x86/v5-scores/systemui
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

## On-Phone Verification Checks (OnePlus 15R / `macan`)

No phone (`adb`) access exists in the build environment. After flashing `macan`, verify on hardware:
1. **Lock screen (`Main` & `Fingerprint`):** Pure `#000000` background with `#F4ECDB` `96 sp` clock, real date/next-event line, count-only notification badges (no PII in BFU Direct Boot), `96 dp` dashed UDFPS ring aligned over the ultrasonic sensor `(212 dp, 696.33 dp)` when armed, vertical swipe-up unlock groove when not armed, left swipe-to-torch (respecting Oplus strength & thermal lockout) and right swipe-to-secure-camera (`Scenes.Occluded`), and clean AOD without interactive grooves.
2. **Bouncer (`Pin` / Password / Pattern / SIM):** `#000000` canvas, back circle, cream PIN dots, `72 dp` circular keys, `Unlock` pill at `>= 4` digits, bottom swipe-right `"Emergency"` groove launching real `EmergencyDialer` (or `"Return to call"` during an active call), lockout countdown re-enabling keypad input immediately upon expiry, and 20-second idle auto-clear.
3. **Status line:** Pure `#000000` / transparent bar flanking the camera hole, quiet when normal, orange battery warning at `<= 10%`, orange dot + timer on active call.
4. **Quick Settings (`PanelShade`, `PanelExpanded`, `PanelEdit`, `PanelInternet`, `PanelBluetooth`):** Pull down to verify live brightness (`ro.vibeos.display.brightness_slider_linear`), Wi-Fi/Mobile data/Bluetooth sheets, tile toggles (`Torch`, `DND`, `Auto-rotate`, `Battery Saver`, `Airplane mode`, `Location`, `Night Light`), tile reordering persisted across reboot, Page 2 `Auto-brightness` and stepless `Media` slider, and `Power` / `Settings` buttons. In `PanelShade` with >4 notifications (v5.1 floating2 decision, 2026-12-18: owner-accepted full-bleed scroll under top QS and bottom pills), scroll notifications and confirm cards pass full-bleed behind both the opaque haloed top QS area (`232 dp` `floatingSurface`, fading cleanly under the grabber) and the bottom `BottomFloating` `"Manage"` / `"Clear all"` pills (opaque fills + individual `20/14` halos, zero bleed-through).
5. **Dialogs (`PanelPower` & Volume):** Long-press power opens `#000000` Power menu (note: check for any brief `#F2F2F0` window flash from `frameworks/base` `RamsGlobalActionsHost.kt:266` before first Compose frame); swiping `Power off` / `Restart` / `Emergency` confirms cleanly and `Lockdown` locks immediately; hardware volume rockers show the `#000000` outlined `LevelSlider` card and hearing-safety prompt.
6. **Kill switch:** `setprop persist.vibeos.rams.systemui 0` + SystemUI restart falls back to stock surfaces; `1` restores v5.
7. **Horizontal shade paging & default snooze:**
   - Open Notifications (top-left pull-down): swipe left across empty shade space (or top header) >= `90 dp` slow drag or >= `30 dp` fast fling (`>= 250 dp/s`) and confirm smooth horizontal slide into Control center (`Overlays.QuickSettingsShade`); confirm horizontal swipe on a notification card still swipes/dismisses the card without paging.
   - In Control center: swipe right across empty/tile space and confirm smooth horizontal slide back to Notifications (`Overlays.NotificationsShade`); confirm dragging the Brightness or Media slider adjusts the slider without paging, and confirm Edit/Internet/Bluetooth sub-pages do not page away.
   - Enable Force RTL in Developer options and verify paging directions mirror cleanly.
   - Confirm `adb shell settings get secure show_notification_snooze` returns `1` on clean install and OTA upgrade (unless previously toggled off), and long-pressing/half-swiping a dismissible notification exposes the snooze option.
