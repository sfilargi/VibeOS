# VibeOSRamsDocumentsUIRes

Static product Runtime Resource Overlay (`org.vibeos.overlay.rams.documentsuires`) targeting
AOSP `com.android.documentsui` (`DocumentsUICustomization`, priority `980`).

## Purpose

VibeOS ships `RamsFiles` (`org.vibeos.files`) as the user-facing RamsOS file manager while
keeping AOSP `DocumentsUI` (`com.android.documentsui`) installed headless to preserve Android
Storage Access Framework (`ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`,
`ACTION_OPEN_DOCUMENT_TREE`, `ACTION_GET_CONTENT`, and `MANAGE_DOCUMENTS`) contracts for
third-party apps and VibeOS Browser.

This overlay:
1. Sets `is_launcher_enabled = false` and `handle_view_downloads_intent = false`. On both clean
   boot and OTA upgrade (`ACTION_PRE_BOOT_COMPLETED`), `DocumentsUI`'s `PreBootReceiver` reads
   those booleans from this system overlay and disables `com.android.documentsui.LauncherActivity`
   and `com.android.documentsui.ViewDownloadsActivity`, leaving only `RamsFiles` in `All apps`.
2. Keeps `force_material3 = false` and overlays every overlayable surface/accent/theme resource in
   `DocumentsUICustomization` (`DocumentsTheme`, `primary`, `color_surface_header`,
   `list_item_selected_background_color`, `grid_item_radius`, `search_chip_radius`,
   `config_button_all_caps`) to RamsOS flat Paper (`#F2F2F0`) / Ink (`#262626`) / LightTone
   (`#DBDBD9`) with identical day and night parity (`forceDarkAllowed = false`).
3. Provides the complete 17-item `DocumentsTheme` bag from `packages/apps/DocumentsUI/res/values/themes.xml`
   (never a partial `<style>` overlay).

## Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
  ./vos build VibeOSRamsDocumentsUIRes
```

## On-Device Verification

```bash
adb shell cmd overlay list com.android.documentsui
adb shell pm query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -i -E "files|documentsui"
adb shell am start -a android.intent.action.OPEN_DOCUMENT -t "*/*"
```

Expected:
- `org.vibeos.overlay.rams.documentsuires` is `[x]` enabled.
- Only `org.vibeos.files/.FilesActivity` appears in `All apps` (not `com.android.documentsui/.LauncherActivity`).
- `ACTION_OPEN_DOCUMENT` opens `com.android.documentsui/.picker.PickActivity` on flat `#F2F2F0` Paper.

## Not Done Yet

- On-device verification on target devices (clean boot and Release 18 -> 19 OTA).
