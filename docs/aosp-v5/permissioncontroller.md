# PermissionController (`com.android.permission` APEX) — VibeOS v5

AOSP `packages/modules/Permission/PermissionController` (shipped in APEX `com.android.permission`) serves runtime permission dialogs, Permission Manager, App Permissions, Default Apps, Role requests, Privacy Dashboard / Permission Usage, Unused Apps (auto-revoke), Enhanced Confirmation, Safety Center, and Permission Rationale dialogs.

## Screens covered
1. **Runtime permission dialogs** (`GrantPermissionsActivity`, `grant_permissions_rams.xml`, `GrantPermissionsViewHandlerImpl.kt`):
   - Upgraded from legacy RamsOS Paper (`#F2F2F0`) to VibeOS v5: `#000000` dialog card with `1.5 dp` `#F4ECDB` cream outline (`24 dp` corners, `0 dp` elevation, `0.6` scrim dim), Inter ExtraLight `22 sp` prompt title, muted `#B3F4ECDB` details and `#F26B1F` orange links, filled `#F4ECDB` primary Allow/While-using pill (`#000000` text), cream-outlined Refuse/One-time/Select-photos pills (`#F4ECDB` text), and zero-Lottie Precise/Approximate location radio pills with `#F26B1F` orange active indicator dots.
   - Preserves all security invariants: `SecureButton`, `filterTouchesWhenObscured="true"`, `SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS`, enter-animation tap-jacking block, keyguard check, and ECM checks.
2. **Permission Manager, App Permissions, Default Apps, Unused Apps & Special App Access** (`ManagePermissionsActivity`, `DefaultAppListActivity`, `DefaultAppActivity`, `SpecialAppAccess*Activity`, `HandheldUnusedAppsWrapperFragment`, `SettingsActivity.java`, `PermissionsCollapsingToolbarBaseFragment.java`):
   - Pure `#000000` surfaces, `#F4ECDB` primary / `#B3F4ECDB` secondary text, `#F26B1F` orange accent, `#59F4ECDB` `1 dp` hairlines, zero-ripple `vibe_row_bg`, dark status/navigation bars (`windowLightStatusBar=false`, `windowLightNavigationBar=false`, `forceDarkAllowed=false`).
   - Fixed `SettingsActivity.isExpressiveDesignEnabled()` and collapsing-toolbar overrides in `PermissionsCollapsingToolbarBaseFragment` / `HandheldUnusedAppsWrapperFragment` so `VibeOSRamsPermissionRes` disables Material3 Expressive and CollapsingToolbar across all settings/default-app/usage/unused-app screens.
3. **Privacy Dashboard & Permission Usage Timeline** (`PermissionUsageGraphicPreference.java`, `permission_details_extended_fab.xml`, `permission_history_dot.xml`, `warning_banner_preference_card.xml`):
   - Replaced Monet donut chart colors with VibeOS v5 palette on pure black (Camera `#F26B1F`, Microphone `#F4ECDB`, Location `#B3F4ECDB`, Other `#59F4ECDB`), orange timeline dots, filled cream pill "Manage permission" FAB, and `#000000` / `#F26B1F` warning banner.
4. **Role Request, Enhanced Confirmation, Rationale, Ongoing Usage, Accessibility Services, Incident & v37 Request Dialogs** (`RequestRoleFragment`, `EnhancedConfirmationDialogActivity`, `PermissionRationaleActivity`, `ReviewOngoingUsageActivity`, `ReviewAccessibilityServicesActivity`, `ConfirmationActivity`, `RequestLocationButtonPermissionsActivity`, `RequestReadScreenContextActivity`, `RequestAccessActivity`):
   - Unified `VibeAlertDialogTheme` (`#000000` fill, `1.5 dp` `#F4ECDB` cream outline, `24 dp` corners, filled cream primary / outlined cream secondary pill buttons, custom cream/orange radio & checkbox controls, Inter ExtraLight titles, Inter Light body).

## Overlays
- `VibeOSRamsPermissionRes` stays active (`config_ramsPermissionUiEnabled=true`, disables Expressive & CollapsingToolbar, color-only RRO with zero `<style>` overrides).

## How to reach on the phone
- **Runtime prompts**: open Camera, Maps, Mail, or any third-party app requesting Camera, Location (Precise/Approximate), Microphone, Photos, or Notifications.
- **Permission Manager / Privacy Dashboard / Unused Apps**: Settings → Privacy / Apps → Permissions (`MANAGE_PERMISSIONS`, `REVIEW_PERMISSION_USAGE`, `MANAGE_UNUSED_APPS`).
- **Default Apps & Role Request**: Settings → Apps → Default apps (`MANAGE_DEFAULT_APPS_SETTINGS`), or launch an alternative browser/dialer/SMS app requesting its default role.
- **Enhanced Confirmation**: attempt to grant Accessibility or Notification Listener access to a sideloaded app.

## On-phone checks
1. Confirm clean boot with rebuilt `com.android.permission` APEX (`adb shell cmd package list packages | grep permissioncontroller`).
2. Trigger Location, Camera, Photos, and Notification permission dialogs and verify pure black cream-outlined card, Precise/Approximate pills with orange dot, filled cream primary pill, and outlined secondary pills.
3. Open Permission Manager, App Permissions, Default Apps, Privacy Dashboard, Permission History, and Unused Apps in both day and night mode (`cmd uimode night no` / `yes`): confirm zero light-Material flashes, dark bars, and v5 donut colors.
4. Trigger a default-app role request dialog and verify cream-outlined dialog, cream/orange radio circles, and pill buttons.
