# StorageManager — VibeOS v5

AOSP `packages/apps/StorageManager` (`com.android.storagemanager`) serves the **Free up space** deletion helper (`android.os.storage.action.MANAGE_STORAGE`) and automatic storage management warning dialogs.

## Screens covered
1. **Free Up Space** (`DeletionHelperActivity`, `settings_main_prefs.xml`, `deletion_preference.xml`, `informational_preference.xml`, `deletion_helper_empty_state.xml`, `loading_container.xml`):
   - Restyled `Theme.SettingsBase` / `StorageManager` to pure `#000000` black, `#F4ECDB` cream text/icons, `#B3F4ECDB` muted subtitles, `#F26B1F` orange accent/links/progress, `0 dp` elevation black ActionBar with Inter ExtraLight title, `1 dp` `#59F4ECDB` dividers, non-ripple `vibe_row_bg`, `forceDarkAllowed=false`.
   - Updated bottom button bar (`settings_main_prefs.xml`) with `1 dp` top hairline, outlined cream secondary pill, and filled cream primary pill.
   - Replaced solid accent banner in `informational_preference.xml` with clean black info row + orange icon + bottom hairline; formatted size summaries in tabular numerals (`tnum`).
2. **Deletion Confirmation, Upsell, and Auto-Storage Warning Dialogs** (`ConfirmDeletionDialog`, `StorageManagerUpsellDialog`, `WarningDialogActivity` / `WarningDialogFragment`):
   - Reparented `TransparentDialog` off `Light` theme and applied `Theme.StorageManager.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` border, `24 dp` corners, filled/outlined pill buttons).

## How to reach on the phone
- Settings -> Storage -> **Free up space** (`android.os.storage.action.MANAGE_STORAGE`).

## On-phone checks
1. Open **Free up space**: verify pure `#000000` canvas, Inter Light category rows with tabular-numeral sizes, orange spinners while calculating, and bottom hairline + filled cream action pill.
2. Select items and tap **Free up**: verify the confirmation dialog renders with `1.5 dp` cream border and filled/outlined pills.
3. Verify the empty state shows cream-tinted icon, muted summary, and orange link.
