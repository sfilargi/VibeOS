# VibeOSRamsOpenEuiccRes

Static product Runtime Resource Overlay (`org.vibeos.overlay.rams.openeuiccres`, priority `980`) targeting `im.angry.openeuicc` (`packages/apps/OpenEUICC`).

## What it does
- Maps all Material 3 light, dark, dynamic-light, and dynamic-dark color tokens (`m3_sys_color_*`) in `OpenEUICC` to the RamsOS Paper/Ink palette (`#F2F2F0` Paper, `#262626` Ink, `#6B6B6B` QuietInk, `#D2D2D0` Hairline, `#DBDBD9` LightTone, `#C5C5C3` DarkTone, `#B43619` Red, `#A33015` RedWordOnTone).
- Uses **zero `<style>` overlays** (avoiding AOSP RRO full-style replacement regressions).
- Maps dark tokens identically to light Paper/Ink tokens so `cmd uimode night yes` never darkens OpenEUICC surfaces.
- Pins `sdk_version: "28"` (`targetSdkVersion="28"`) on this platform-signed product RRO so `IdmapManager.enforceOverlayable()` allows overlaying Material 3 colors even though upstream `OpenEUICC` declares a narrow `<overlayable name="OpenEUICC">` with only `config_es10x_mss_default`.

## Build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug ./vos build VibeOSRamsOpenEuiccRes
```

## Wiring & Verification
- Add `VibeOSRamsOpenEuiccRes` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` during Phase 4 product wiring.
- On device: `adb shell cmd overlay list im.angry.openeuicc` shows `[x] org.vibeos.overlay.rams.openeuiccres`.

## Not done yet
- On-device visual verification of OpenEUICC main, download wizard, and LUI dialogs in both day and night UI modes.
