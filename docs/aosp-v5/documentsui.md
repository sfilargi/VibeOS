# DocumentsUI — VibeOS v5

AOSP `packages/apps/DocumentsUI` (`com.android.documentsui`) serves Storage Access Framework intents (`ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT_TREE`, `ACTION_GET_CONTENT`, `ACTION_OPEN_DOCUMENT` multi-select) while `VibeOSRamsDocumentsUIRes` keeps the standalone launcher icon and `ViewDownloadsActivity` disabled in favour of VibeOS Files (`RamsFiles`).

## Screens covered
1. **SAF document picker (`PickActivity` / `FilesActivity`)** — both Material 3 (`use_material3=true`, enabled on `vibeos_macan-cp4a`) and legacy fallback (`use_material3=false`):
   - Disabled `DynamicColors.applyToActivityIfAvailable(this)` in `BaseActivity` so wallpaper Monet dynamic light colors never override VibeOS v5.
   - Mapped `DocumentsThemeM3`, `DocumentsDefaultThemeM3`, `DocumentsTheme`, `DocumentsDefaultTheme`, `PickDialogTheme`, `LauncherThemeM3`, and all `colors_m3.xml` / `colors.xml` (`values`, `values-v31`, `values-night`, `values-night-v31`) to `#000000` surfaces, `#F4ECDB` primary/ink/outlines, `#B3F4ECDB` secondary text, `#59F4ECDB` hairlines, `#22211F` selected tint, and `#F26B1F` orange accent, with `windowLightStatusBar=false` and `windowLightNavigationBar=false`.
2. **Search bar & filter chips**: pure black pill search bars (`docked_search_bar_background.xml`, `search_bar_background_m3.xml`) with `1.5 dp` cream border and pill-shaped `1.5 dp` filter chips (`SearchChipItemStyle`).
3. **Bottom pick/save bar & buttons**: filled cream primary pill buttons (`MaterialButtonM3`, black text), cream-outlined secondary/tonal pills (`MaterialOutlinedButtonM3`, `MaterialTonalButton`).
4. **Navigation drawer, roots rail, sort/create-folder/overwrite/confirm dialogs, bottom sheets, Inspector, Peek preview, and Compose fallback (`compose/Theme.kt`)**: all inherit the explicit VibeOS v5 dark color scheme and `1.5 dp` hairline bottom sheet outline.

## How to reach on the phone
- **Export / Import in People, Notes, Mail, or Passwords**: triggers `ACTION_OPEN_DOCUMENT` / `ACTION_CREATE_DOCUMENT`.
- **SoundPicker → Add ringtone**: triggers `ACTION_GET_CONTENT` (`audio/*`).
- **Any app requesting folder access**: triggers `ACTION_OPEN_DOCUMENT_TREE`.

## On-phone checks
1. In **People → Export contacts** (`ACTION_CREATE_DOCUMENT`), confirm the picker opens on pure `#000000` black with cream-outlined search pill, cream text, hairline dividers, and a filled cream **Save** pill.
2. Open the navigation drawer (hamburger menu), switch between Downloads and device storage, and confirm zero light Material flashes.
3. Tap **New folder** and **Sort** to verify dark dialogs with filled cream positive pills and cream-outlined cancel pills.
4. Trigger `ACTION_OPEN_DOCUMENT_TREE` and confirm the bottom **Use this folder** bar uses filled cream pill styling.
