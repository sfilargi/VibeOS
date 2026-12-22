# VibeOSSystemUIRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.systemui` at priority `980` (above device hardware overlays at `900`–`970`).

## What it does
- Sets `config_vibeosVibeUiEnabled = true` and enables AOSP Dual Shade (`config_dualShadeEnabledByDefault = true`, `config_isFullWidthShade = true`, `config_disableDualShadeEducationalTooltips = true`, `config_invocationGestureSplitRatio = 0.5`).
- Sets `config_headsUpCallsAndAlarmsOnly = true` so `PeekCallsAndAlarmsOnlySuppressor` restricts heads-up (`PEEK`) popups to calls, alarms, and full-screen intents while leaving `PULSE` and `BUBBLE` unchanged.
- Sets VibeOS v5 notification card geometry (`notification_corner_radius = 24dp`, `notification_corner_radius_small = 24dp`, `notification_side_paddings_dual = 24dp`, `notification_side_paddings_single = 24dp`, `notification_divider_height = 12dp`, `notification_shadow_radius = 0dp`).
- Sets `config_showClipboardConfirmation = false` so `ClipboardListener` (`ClipboardListener.java:127`) skips registering the stock bottom-left clipboard confirmation chip (`ClipboardOverlayController`) with zero framework patches.
- Sets `flag_monet = false` so `ThemeOverlayController` (`ThemeOverlayController.java:499,568`) disables wallpaper-derived Monet dynamic tinting.
- Sets `config_wallpaperZoomEnabled = false` so bouncer/shade transitions do not zoom the wallpaper (Owner decision 2026-12-17).
- Sets `config_keyguardSurfaceBehindAnimationEnabled = false` so home appears in place under the 150 ms fading lock screen.
- Sets `lockscreen_behind_scrim_alpha = 0.0` (`res/values/dimens.xml`) so the lock screen shows the wallpaper undimmed while AOD still dims via `aodDimInteractor`.
- Overrides SystemUI shade, bouncer fallback, global actions, media dialog, biometric dialog, notification guts, accessibility menu, `materialColor*`/`customColor*`, API 34+ `m3_sys_color_dynamic_*`/`settingslib_materialColor*`, `backlinks_rounded_rectangle.xml`, `post_recording_light_toolbar = false`, and XML dialog/activity themes (`Theme.SystemUI.DayNightDialog`, `Theme.SystemUI.Dialog.Alert`, `Theme.SystemUI.Dialog.GlobalActions`, `LongScreenshotActivity`, `EditTextActivity`) to the VibeOS v5 dark palette (`system_*_dark` / `#000000`, `#F4ECDB`, `#B3F4ECDB`, `#59F4ECDB`, `#F26B1F`) with zero drop shadows across `values/`, `values-night/`, `values-v34/`, and `values-night-v34/`.
- Leaves device hardware SystemUI overlay keys (`doze_*`) untouched.

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeOSSystemUIRes
```

## How to use
Included in product builds via `vendor/vibeos/ui/vibe.mk`. Verify on a device with:
```sh
adb shell cmd overlay list com.android.systemui
```
