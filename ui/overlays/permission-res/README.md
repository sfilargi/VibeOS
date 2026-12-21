# VibeOSRamsPermissionRes

Static product Runtime Resource Overlay (`product_specific: true`, `priority="980"`) targeting `com.android.permissioncontroller` (`overlayable` `PermissionControllerStyles`).

## What it is
- Activates `config_ramsPermissionUiEnabled = true` for the gated RamsOS runtime permission prompt added by `vendor/vibeos/patches/packages/modules/Permission/0001-rams-ui.patch` (updated in `0002-PermissionController-use-AOSP-notification-permissio.patch` to use AOSP's `"Notifications"` / `"Allow <App> to send you notifications?"` wording for `POST_NOTIFICATIONS`).
- Disables Material3 / Expressive chrome in PermissionController dialogs and settings while keeping **zero `<style>` overrides** (avoiding partial style-bag replacement).
- Maps overlayable PermissionController surface and accent colours identically in `values/` and `values-night/` to RamsOS Paper (`#F2F2F0`) and Ink (`#262626`).
- Preserves every AOSP permission security check (`GrantPermissions.FilterTouches` `filterTouchesWhenObscured`, `SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS`, `SecureButton` obscured-touch filtering, enter-animation tap-jacking block, keyguard dismissal check, ECM restricted settings, and location precision selection).

## How to build
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
    ./vos build com.android.permission VibeOSRamsPermissionRes
```

## How to use
Add `VibeOSRamsPermissionRes` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` (Phase 4 product wiring). Because it is a static product RRO (`android:isStatic="true"`), `OverlayManagerService` enables it automatically on both clean installs and Release 18 -> Release 19 OTAs without any per-user upgrade migration.

On device:
```bash
adb shell cmd overlay list com.android.permissioncontroller
```

## What is not done yet
- On-device visual verification against a 3rd-party F-Droid app requesting Camera, Location (Precise/Approximate), and Contacts permissions, plus `cmd uimode night yes` verification.
- Phase 4 product wiring in `vendor/vibeos/ui/rams.mk` (handled at Phase 4 gate `P4.8`).
