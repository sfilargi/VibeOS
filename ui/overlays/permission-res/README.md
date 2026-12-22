# VibeOSPermissionRes

Static product Runtime Resource Overlay (`product_specific: true`, `priority="980"`) targeting `com.android.permissioncontroller` (`overlayable` `PermissionControllerStyles`).

## What it is
- Activates `config_vibePermissionUiEnabled = true` for the gated VibeOS runtime permission prompt added by `vendor/vibeos/patches/packages/modules/Permission/0001-vibe-ui.patch` (updated in `0002-PermissionController-use-AOSP-notification-permissio.patch` to use AOSP's `"Notifications"` / `"Allow <App> to send you notifications?"` wording for `POST_NOTIFICATIONS`).
- Disables Material3 / Expressive chrome in PermissionController dialogs and settings while keeping **zero `<style>` overrides** (avoiding partial style-bag replacement).
- Maps overlayable PermissionController, `SettingsLibSettingsTheme` (`settingslib_materialColor*`), and Material 3 dynamic (`m3_sys_color_dynamic_*`) colour tokens in `values/`, `values-night/`, `values-v34/`, and `values-night-v34/` to `@android:color/system_*_dark` and VibeOS v5 dark tokens (`#000000` / `#F4ECDB` / `#F26B1F`) so PermissionController stays v5 dark in `MODE_NIGHT_NO` even with Warm Cream Paper `system_*_light` (paired with `patches/packages/modules/Permission/0005-*` exposing the `SettingsLib`/M3 tokens in `PermissionControllerStyles`).
- Preserves every AOSP permission security check (`GrantPermissions.FilterTouches` `filterTouchesWhenObscured`, `SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS`, `SecureButton` obscured-touch filtering, enter-animation tap-jacking block, keyguard dismissal check, ECM restricted settings, and location precision selection).

## How to build
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
    ./vos build com.android.permission VibeOSPermissionRes
```

## How to use
Add `VibeOSPermissionRes` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/vibe.mk` (Phase 4 product wiring). Because it is a static product RRO (`android:isStatic="true"`), `OverlayManagerService` enables it automatically on both clean installs and Release 18 -> Release 19 OTAs without any per-user upgrade migration.

On device:
```bash
adb shell cmd overlay list com.android.permissioncontroller
```

## What is not done yet
- On-device visual verification against a 3rd-party F-Droid app requesting Camera, Location (Precise/Approximate), and Contacts permissions, plus `cmd uimode night yes` verification.
- Phase 4 product wiring in `vendor/vibeos/ui/vibe.mk` (handled at Phase 4 gate `P4.8`).
