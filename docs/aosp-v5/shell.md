# Shell (Bug Report & Heap Dump Screens) — VibeOS v5

AOSP `frameworks/base/packages/Shell` (`com.android.shell`) presents the bug-report sharing warning dialog (`BugreportWarningActivity`), bug-report metadata editor (`BugreportProgressService.BugreportInfoDialog`), and heap-dump share prompt (`HeapDumpActivity`).

## Screens covered
1. **Bug Report Sharing Warning Dialog** (`BugreportWarningActivity`, `res/layout/confirm_repeat.xml`):
   - Switched from `Theme.DeviceDefault.Dialog.Alert.DayNight` to `Theme.Shell.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` cream border, `24 dp` corners, `0.6` scrim, filled cream **OK** / outlined cream **Cancel** pills, zero ripples).
   - Styled warning copy in Inter Light `#B3F4ECDB` and "Don't ask again" checkbox in `#F4ECDB` with `#F26B1F` orange tint, preserving `SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS`.
2. **Bug Report Info Editor Dialog** (`BugreportProgressService.BugreportInfoDialog`, `res/layout/dialog_bugreport_info.xml`):
   - Switched `ContextThemeWrapper` from `Theme_DeviceDefault_DayNight` to `R.style.Theme_Shell_VibeDialog`.
   - Restyled filename, title, and description `EditText` inputs with `1.5 dp` outlined `vibe_edit_bg.xml` (`#F4ECDB` focused / `#59F4ECDB` unfocused) typing with `org.vibeos.keyboard`.
3. **Heap Dump Share Dialog** (`HeapDumpActivity`):
   - Replaced hard-coded `android.R.style.Theme_Material_Light_Dialog_Alert` with `R.style.Theme_Shell_VibeDialog`.

## How to reach on the phone
- Developer options -> **Take bug report** (interactive or full). Tap the progress notification to edit details (`dialog_bugreport_info`), or tap the completed notification to share (`BugreportWarningActivity`).

## On-phone checks
1. Trigger an interactive bug report from Developer options and tap **Details**: verify the dark cream-outlined dialog with outlined text fields typing cleanly with `org.vibeos.keyboard`.
2. Tap the completed bug report notification: verify the warning dialog renders in VibeOS v5 with orange checkbox and filled/outlined pills.
