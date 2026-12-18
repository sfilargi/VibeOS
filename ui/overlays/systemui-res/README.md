# VibeOSRamsSystemUIRes

Static product Runtime Resource Overlay (RRO) targeting `com.android.systemui` at priority `980` (above `macan` hardware overlays at `900`–`970`).

## What it does
- Sets `config_showClipboardConfirmation = false` so `ClipboardListener` (`ClipboardListener.java:127`) skips registering the stock bottom-left clipboard confirmation chip (`ClipboardOverlayController`) with zero framework patches.
- Sets `flag_monet = false` so `ThemeOverlayController` (`ThemeOverlayController.java:499,568`) disables wallpaper-derived Monet dynamic tinting.
- Sets `config_wallpaperZoomEnabled = false` so bouncer/shade transitions do not zoom the wallpaper (Owner decision 2026-12-17).
- Sets `lockscreen_behind_scrim_alpha = 0.0` (`res/values/dimens.xml`), matching stock OnePlus `SystemUI` (`ScrimState.java:170,180`, `ScrimController.java:132`) so the transparent lock screen shows the paper-white (`#F2F2F0`) default wallpaper undimmed (matching Home) while still preserving AOD wallpaper dimming via `aodDimInteractor.wallpaperDimAmount`.
- Overrides SystemUI shade, bouncer fallback, global actions, media dialog, biometric dialog, notification guts, and accessibility menu surface/text colors to the neutral RamsOS Paper palette (`#F2F2F0` Paper, `#262626` Ink, `#6B6B6B` QuietInk, `#D2D2D0` Hairline, `#DBDBD9` LightTone, `#C5C5C3` DarkTone, `#3C7A22` Green, `#B43619` Red) with zero drop shadows, and mirrors every `values-night` override back to the same light palette.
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
