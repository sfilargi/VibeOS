# VibeOSRamsSettingsRes

Static product Runtime Resource Overlay (`com.android.settings`, priority `980`) for RamsOS.

## What it is
- Maps AOSP `Settings` and `SettingsLib` color tokens (`settingslib_materialColor*`, `settingslib_colorSurface*`, switches, Safety Center, homepage icons, and biometric/UDFPS enrollment) to the RamsOS Paper palette (`#F2F2F0`, `#262626`, `#6B6B6B`, `#D2D2D0`, `#DBDBD9`, `#C5C5C3`, `#B43619`, `#A33015`, `#F08A1D`) in both `values/colors.xml` and `values-night/colors.xml`.
- Contains **zero `<style>` overlays** to avoid AOSP RRO full-style-replacement regressions.
- Has zero key collisions with `VibeOSMacanNfcSettingsRes` (priority `950`, NFC antenna illustration only).
- Hiding AOSP `com.android.settings/.Settings`'s launcher icon is performed once per user by `RamsSettings`'s `SettingsLauncherMigrationReceiver` (gated on `ro.vibeos.ui.rams=true` and `Settings.Secure.vibeos_rams_settings_launcher_v1`) because AOSP's manifest declares `android:name="Settings"` without an overlayable `@bool` attribute.

## How it is built
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build VibeOSRamsSettingsRes
```

## How to verify on device
```bash
adb shell cmd overlay list com.android.settings
adb shell cmd uimode night yes
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:org.vibeos.launcher
```

## What is not done yet
- On-device visual verification of every AOSP Settings deep-link and Gatekeeper enrollment screen in both day and night modes.
