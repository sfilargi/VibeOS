# VibeOSFrameworkRes

Static product Runtime Resource Overlay (RRO) targeting `android` (`framework-res`, priority `980`) for the VibeOS v5 system palette, typography, notification styling, and default platform roles.

## System Palette (v5)
With Android 17 `ThemeManagerService` disabled (`vendor/vibeos/release/aconfig/cp4a/android.server/enable_theme_service_flag_values.textproto`), `VibeOSFrameworkRes` supplies the entire `android` system color table so zero tokens fall back to AOSP default cool blue/lavender.

All palette values come from the approved VibeOS v5 tonal palette specification (`v41-v5-palette-2026-12-21.md`) anchored on `VibePalette` (`#000000` Black, `#F4ECDB` Cream, `#F26B1F` Orange, plus Cream opacity steps `#B3F4ECDB` Muted, `#59F4ECDB` Line, `#22211F` Tint, `#312F2C` Artwork):

- **All 156 concrete tonal entries** (`system_{neutral1,neutral2,accent1,accent2,accent3,error}_{0,10,50,100,200,300,400,500,600,700,800,900,1000}_{light,dark}`) in `res/values/colors.xml`, automatically theming all 78 public `@android:color/system_*` tonal aliases via AOSP's build-generated `colors_dynamic.xml`:
  - `neutral1` / `neutral2`: Black (`#000000` at `1000`) to Cream (`#F4ECDB` at `100`, `#FBF6EC` at `10`, `#FFFDF9` at `0`), anchored at `neutral2_600 = #625F57` so Compose `.setLuminance` and MDC `android:lStar` surface derivation lands on warm near-black charcoal (`#151310` T6, `#211F1B` T12).
  - `accent1`: v5 Orange ramp (`#F26B1F` at `200`/T80 dark primary, `#A24613` at `600`/T40 light primary and dark `inversePrimary`, `#4C1F05` at `700`, `#241000` at `800`).
  - `accent2`: v5 Warm Cream / Stone secondary ramp (`#F4ECDB` at `100`/T90, `#D8CEBA` at `200`, `#645E51` at `600`).
  - `accent3`: v5 Orange ramp identical to `accent1` (owner decision 2A — strict 3-ink palette).
  - `error`: Warm Braun Vermilion ramp (`#F55D3E` at `200`/T80 dark error, `#B43619` at `600`/T40 light error — owner decision 3A).
- **All 205 named `system_*` roles** (361/361 total `system_*` entries in `frameworks/base/core/res/res/values/colors.xml` and 12/12 in `values-night/colors.xml`; 0 un-overlaid):
  - `system_primary_dark` stays Cream `#FFF4ECDB` so API 34+ apps stay monochrome black/cream with orange reserved for `tertiary`/`control_activated`/`error` (owner decision 1A).
  - Inverse roles (`system_inverse_surface_* = #FFF4ECDB`, `system_inverse_on_surface_* = #FF000000`, `system_inverse_primary_* = #FFA24613`) give dark Material 3 components readable Cream/Black/Burnt-Orange inverted surfaces.
  - Palette key colors use the exact `500` (T50) tones from the six ramps; SystemUI/launcher/widget/wear custom roles use v5 Black/Tint/Cream/Orange; `system_notification_accent_color` stays `#00000000` (`Notification.COLOR_DEFAULT`).
  - `system_*_light` currently preserves dark parity with `system_*_dark` because VibeOS runs in `MODE_NIGHT_NO` (`config_defaultNightMode = 1`) where `PlatformTheme`, `RemoteInputView`, un-overlaid `DeviceDefault` dialog themes, and `PermissionController` read `values/` (`system_*_light`) directly.

## Themes, Typography, Wallpaper, and Hardware Isolation
- Keeps `Theme.DeviceDefault`, `Theme.DeviceDefault.DayNight`, `Theme.DeviceDefault.Dialog.Alert`, `Theme.DeviceDefault.Light.Dialog.Alert`, `Theme.DeviceDefault.Dialog.Alert.DayNight`, `Theme.DeviceDefault.Settings`, and `Theme.DeviceDefault.SystemUI` on the v5 dark palette with `0dp` elevation and `android:forceDarkAllowed = false`, mirrored in `values-night/`.
- Binds `DeviceDefault` headline/body font families and generic `sans-serif` to **Inter 4.1**, enables `config_vibeNotificationStyle = true` and `config_useAppIconInNotifications = false`, and sets `config_dialogCornerRadius = 10dp`, `config_buttonCornerRadius = 24dp`, `config_buttonTextAllCaps = false`.
- Sets `default_wallpaper.png` (`drawable-nodpi`, `drawable-sw600dp-nodpi`, `drawable-sw720dp-nodpi`) to pure v5 Black (`#000000`).
- Leaves all device hardware config resources (`rounded_corner_radius`, `config_mainBuiltInDisplayCutout`, `config_udfps_sensor_props`, brightness curves, display colour modes) untouched so device overlays at priorities `900`–`970` remain intact.

## How it is built
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeOSFrameworkRes
```

## Host tests
```sh
./vos test
```
Covered by `vendor/vibeos/tools/vblobs/tests/test_vibe_framework_overlay.py`, `test_theme_color_resources_host.py`, and `test_v5_notifications_host.py`, verifying RRO manifest/Soong metadata, all 156 tonal ramp values and strict luminance monotonicity, 100% coverage of all public and private `system_*` resources in AOSP `framework-res`, day/night parity, target schema existence, zero night-mode shadowing, and zero collision with device hardware overlays.
