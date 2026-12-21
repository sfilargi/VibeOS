# VibeOSRamsFrameworkRes

Static product Runtime Resource Overlay (RRO) targeting `android` (`framework-res`, priority `980`) for the RamsOS UI redesign (Phase 1, task P1.4).

## What it does
- Enforces the single RamsOS **Paper** surface (`#F2F2F0`) across `Theme.DeviceDefault`, `Theme.DeviceDefault.Light`, `Theme.DeviceDefault.DayNight`, `Theme.DeviceDefault.Dialog.Alert`, `Theme.DeviceDefault.Light.Dialog.Alert`, `Theme.DeviceDefault.Dialog.Alert.DayNight`, `AlertDialog.DeviceDefault`, and `AlertDialog.DeviceDefault.Light`.
- Sets the system and lock default wallpaper (`drawable-nodpi/default_wallpaper.png`, `drawable-sw600dp-nodpi/default_wallpaper.png`, `drawable-sw720dp-nodpi/default_wallpaper.png`) to a 69-byte 1×1 8-bit RGB PNG of plain RamsOS Paper white (`#F2F2F0`), matching AOSP's `device/google/atv/overlay/TvFrameworkOverlay/res/drawable-nodpi/default_wallpaper.png` pattern.
- Replaces Material/Monet pastel accents with neutral **Ink** (`#262626`), secondary text with **QuietInk** (`#6B6B6B`), dividers with **Hairline** (`#D2D2D0`), filled containers with **LightTone** (`#DBDBD9`), and error/warning colour with Braun signal **Red** (`#B43619`; `#A33015` for red text on `LightTone` containers).
- Sets `config_dialogCornerRadius = 10dp`, `config_bottomDialogCornerRadius = 10dp`, `config_buttonCornerRadius = 24dp` (round-ended), `config_buttonTextAllCaps = false`, `android:windowElevation = 0dp`, and `android:forceDarkAllowed = false`.
- Maps `-night` colour and theme resources (`values-night/colors.xml`, `values-night/themes.xml`) to the identical Paper palette so `adb shell cmd uimode night yes` never darkens system surfaces or dialogs.
- Leaves all device hardware config resources (`rounded_corner_radius`, `config_mainBuiltInDisplayCutout`, `config_udfps_sensor_props`, brightness curves, display colour modes) untouched so hardware overlays at priorities `900`–`970` remain intact.

## How it is built
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeOSRamsFrameworkRes
```

## How to use it
Not yet wired into product makefiles. Task **P1.6** will add `VibeOSRamsFrameworkRes` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk`.

## Host tests
```sh
./vos test
```
Covered by `vendor/vibeos/tools/vblobs/tests/test_rams_framework_overlay.py`, which verifies RRO manifest/Soong metadata, `#F2F2F0` background and `forceDarkAllowed=false`, day/night parity, target schema existence in `frameworks/base/core/res/res/`, and zero key collision with all device hardware overlays targeting `android`.

## What is not done yet
- Wiring into `vendor/vibeos/ui/rams.mk` (deferred to **P1.6**).
- On-device verification with `adb shell cmd overlay list` and `adb shell cmd uimode night yes` (deferred to **P1.6**).
- Default role package names (`config_defaultDialer`, `config_defaultSms`, `config_systemContacts`, `config_systemGallery`) and `config_defaultListenerAccessPackages` (deferred to Phases 3–4 as those apps land).
