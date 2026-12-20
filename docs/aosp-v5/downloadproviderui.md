# DownloadProviderUi — VibeOS v5

AOSP `packages/providers/DownloadProvider/ui` (`com.android.providers.downloads.ui`) serves `TrampolineActivity` (`android.provider.action.MANAGE_DOCUMENT`) and presents confirmation dialogs for Wi-Fi-queued and failed downloads.

## Screens covered
1. **Paused / Queued for Wi-Fi Dialog** (`TrampolineActivity.PausedDialogFragment`):
   - Replaced hard-coded `Theme_DeviceDefault_Light_Dialog_Alert` with `Theme.DownloadProviderUi.VibeDialog` (`#000000` fill, `1.5 dp` `#F4ECDB` cream outline, `24 dp` corners, `0.6` scrim, Inter Light copy, filled cream primary / outlined cream secondary pill buttons, zero ripple).
2. **Failed Download Dialog** (`TrampolineActivity.FailedDialogFragment`):
   - Styled identically with `Theme.DownloadProviderUi.VibeDialog` for retry/delete actions across all `DownloadManager.ERROR_*` failure reasons.
3. **Translucent Trampoline Host** (`TrampolineActivity`):
   - Updated to `Theme.DownloadProviderUi.Transparent` (`forceDarkAllowed=false`, dark system bars).

## How to reach on the phone
- Tap a failed or Wi-Fi-queued `DownloadManager` entry from Files/DocumentsUI or a download notification.

## On-phone checks
1. Trigger a failed download (e.g. unreachable URL via DownloadManager) and tap the entry: verify the VibeOS v5 dark cream-outlined dialog with outlined **Delete** and filled cream **Retry** pills (no light Material flash).
2. Trigger a Wi-Fi-queued download on cellular data and tap it: verify the queued dialog renders in VibeOS v5 and **Start now** / **Remove** work as expected.
