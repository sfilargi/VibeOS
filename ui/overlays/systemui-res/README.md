# VibeOSRamsSystemUIRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.systemui` at priority `980` (above `macan` hardware overlays at `900`–`970`).

## What it does
- Sets `config_vibeosRamsUiEnabled = true` and enables Dual Shade (`config_dualShadeEnabledByDefault = true`, `config_isFullWidthShade = true`, `config_disableDualShadeEducationalTooltips = true`, `config_invocationGestureSplitRatio = 0.5` matching OnePlus OxygenOS CPH2771 17.0.1.200 `OplusPanelViewPagerController.java:1580-1583`).
- Sets VibeOS v5 notification card geometry (`notification_corner_radius = 24dp`, `notification_corner_radius_small = 24dp`, `notification_side_paddings_dual = 24dp`, `notification_side_paddings_single = 24dp`, `notification_divider_height = 12dp`, `notification_shadow_radius = 0dp`).
- Sets `config_showClipboardConfirmation = false` so `ClipboardListener` (`ClipboardListener.java:127`) skips registering the stock bottom-left clipboard confirmation chip (`ClipboardOverlayController`) with zero framework patches.
- Sets `flag_monet = false` so `ThemeOverlayController` (`ThemeOverlayController.java:499,568`) disables wallpaper-derived Monet dynamic tinting.
- Sets `config_wallpaperZoomEnabled = false` so bouncer/shade transitions do not zoom the wallpaper (Owner decision 2026-12-17).
- Sets `config_keyguardSurfaceBehindAnimationEnabled = false` so home appears in place under the 150 ms fading lock screen.
- Sets `lockscreen_behind_scrim_alpha = 0.0` (`res/values/dimens.xml`), matching stock OnePlus `SystemUI` (`ScrimState.java:170,180`, `ScrimController.java:132`).
- Overrides SystemUI shade, bouncer fallback, global actions, media dialog, biometric dialog, notification guts, and accessibility menu surface/text colors to the VibeOS v5 dark palette (`#000000` Black, `#F4ECDB` Cream, `#B3F4ECDB` Muted, `#59F4ECDB` Line, `#F26B1F` Orange) with zero drop shadows in both `values/` and `values-night/`.
- Leaves all `macan` hardware SystemUI overlay keys (`doze_*`, `config_flashlightOplusCompat`) untouched.

## How to build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build VibeOSRamsSystemUIRes
```

## How to use
Not yet included in product builds; task `P1.6` adds `VibeOSRamsSystemUIRes` to `vendor/vibeos/ui/rams.mk`. Once installed on a device, verify with:
```sh
adb shell cmd overlay list com.android.systemui
```

## What is not done yet
- Task `P3.7` will add `<bool name="config_vibeosRamsUiEnabled">true</bool>` once the gated `SystemUI` patch (`0021-systemui-rams-surfaces.patch`) introduces that resource in `frameworks/base/packages/SystemUI/res/values/config.xml`.
- On-device verification of clipboard chip suppression and night-mode parity happens after `P1.6` wires this overlay into `rams.mk`.
