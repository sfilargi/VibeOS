# PackageInstaller — VibeOS v5

AOSP `frameworks/base/packages/PackageInstaller` (`com.android.packageinstaller`) serves APK install, update, uninstall, unarchive, unknown-source permission, progress, result, and policy-blocked dialogs and notifications.

## Screens covered
1. **Install / Update / Uninstall / Unarchive / Unknown Sources / Developer Verification / Progress / Result Dialogs** (`Theme.AlertDialogActivity`, `Theme.AlertDialogActivity.Material`, `Theme.MaterialAlertDialog`, `colors.xml`, `styles.xml`, `vibe_dialog_bg.xml`):
   - Unified day and night color tokens (`#000000` black surfaces, `#F4ECDB` cream primary/text, `#B3F4ECDB` muted secondary, `#59F4ECDB` dividers/track, `#F26B1F` orange accent/progress indicator).
   - Pure `#000000` dialogs with `1.5 dp` `#F4ECDB` outline (`24 dp` corners, `0 dp` elevation, `0.6` scrim dim, dark status/nav bars, `forceDarkAllowed=false`).
   - Inter ExtraLight `24 sp` titles, Inter Light `17 sp` app labels, `15 sp` messages, and `16 sp` pill buttons (filled `#F4ECDB` primary pill with `#000000` text; `1.5 dp` cream-outlined `#000000` secondary pill with `#F4ECDB` text; zero Material elevation).
   - `LinearProgressIndicator` styled with `#F26B1F` orange active indicator on `#59F4ECDB` track.
   - Uninstall **Keep app data** checkbox (`keep_data_option_layout.xml`) uses custom cream/orange `vibe_checkbox.xml`; install-blocked header lock icon (`install_blocked_custom_title_layout.xml`) tinted `#F26B1F` orange.
2. **Registered App Store Bottom Sheet** (`Theme.PackageInstaller.BottomSheetDialog`, `vibe_bottom_sheet_bg.xml`, `bottom_sheet_card_*.xml`):
   - Pure `#000000` top-rounded (`28 dp`) bottom sheet with `1.5 dp` `#F4ECDB` outline and `1.5 dp` `#59F4ECDB` section cards.
3. **Notifications** (`UninstallRepository.kt`):
   - Uninstall failure notification sets VibeOS `#F26B1F` orange accent color (notification shade cards already use VibeOS v5 dark styling).

## How to reach on the phone
- **Install / Update / Unknown sources**: tap any `.apk` in **Files** or install an app from **AppStore** (F-Droid).
- **Uninstall**: Settings → Apps → select an app → **Uninstall** (or drag/uninstall from Launcher).
- **Install progress & result**: confirm an APK installation to observe staging, installing progress bar, and Installed / Failed result screens.

## On-phone checks
1. Tap an APK from **Files** for an app without unknown-sources permission: verify the "Install unknown apps" prompt renders pure black with cream border and pill buttons.
2. Install, update, and uninstall a test APK: verify progress bar uses `#F26B1F` orange indicator on `#59F4ECDB` track, **Keep app data** checkbox shows cream border + orange check, and Done/Open buttons are outlined/filled pills.
3. Confirm identical dark VibeOS v5 appearance in both day and night mode (`cmd uimode night no` / `yes`).
