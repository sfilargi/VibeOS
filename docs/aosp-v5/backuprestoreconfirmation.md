# BackupRestoreConfirmation — VibeOS v5

AOSP `frameworks/base/packages/BackupRestoreConfirmation` (`com.android.backupconfirm`) serves the full-screen confirmation prompt when a full backup or full restore (`FullBackup.FULL_BACKUP_INTENT_ACTION` / `FULL_RESTORE_INTENT_ACTION`) is requested.

## Screens covered
1. **Full Backup Confirmation** (`BackupRestoreConfirmation`, `res/layout/confirm_backup.xml`, `res/values/styles.xml`):
   - Added explicit `Theme.BackupRestore.Vibe` (`Theme.DeviceDefault.NoActionBar`, pure `#000000` background, dark status/nav bars, `forceDarkAllowed=false`), replacing the unstyled legacy ActionBar.
   - Added `30 sp` Inter ExtraLight `#F4ECDB` screen heading, `#B3F4ECDB` Inter Light body copy, `1.5 dp` outlined `#000000` password fields (`vibe_edit_bg.xml`, `inputType="textPassword"`), `wrap_content` `#F26B1F` orange live package progress status, `1 dp` `#59F4ECDB` bottom hairline, and equal `48 dp` VibeOS v5 pill buttons (outlined cream **Do not back up** / filled cream **Back up my data** preserving `android:filterTouchesWhenObscured="true"` and `#59F4ECDB` disabled state).
2. **Full Restore Confirmation** (`res/layout/confirm_restore.xml`):
   - Matching full-screen VibeOS v5 layout for restoring backed-up data.

## How to reach on the phone
- Trigger a full backup or restore confirmation (`adb backup` / `adb restore`, or local backup transport invoking `BackupRestoreConfirmation`).

## On-phone checks
1. Launch a full backup confirmation: verify pure black full-screen canvas with no legacy ActionBar, Inter ExtraLight heading, outlined password fields typing cleanly with the VibeOS system keyboard (`org.vibeos.keyboard`), and outlined/filled pill buttons.
2. Confirm both buttons dim cleanly to `#59F4ECDB` once acknowledged and the active package name updates in `#F26B1F` orange without vertical clipping.
