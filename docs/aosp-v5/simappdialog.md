# SimAppDialog (`com.android.simappdialog`) — VibeOS v5

AOSP `frameworks/base/packages/SimAppDialog` (`system/app/SimAppDialog/SimAppDialog.apk`) displays the carrier-app installation prompt when a SIM requests a companion carrier app (`InstallCarrierAppActivity`).

## Screens covered
1. **Install Carrier App Prompt (`InstallCarrierAppActivity`, `Theme.SimAppDialog`, `install_carrier_app_activity.xml`, `install_carrier_app_footer.xml`)**:
   - Replaced bright white SetupWizard `SuwThemeGlif.Light` (both in `AndroidManifest.xml` and `InstallCarrierAppActivity.onCreate`) with a pure `#000000` black VibeOS v5 screen and dark status/navigation bars.
   - `48 dp` cream-outlined circular signal badge (`vibe_icon_badge.xml`), `30 sp` light cream title, `#B3F4ECDB` body text (preserving `BUNDLE_KEY_CARRIER_NAME` formatting), `#59F4ECDB` footer hairline, cream-outlined **Not now** pill (`DEFER_RESULT`), and filled cream **Download** pill (`DOWNLOAD_RESULT`).

## How to reach on the phone
- Triggered by `InstallCarrierAppTrampolineActivity` in `TeleService` when a SIM with carrier-app metadata is inserted without the carrier app installed.

## On-phone checks
1. Trigger `com.android.simappdialog/.InstallCarrierAppActivity` (or insert a carrier-app SIM) and verify pure `#000000` black canvas, cream circular signal badge, crisp typography, and outlined/filled footer pills.
2. Verify **Not now** returns `DEFER_RESULT` (dismisses) and **Download** returns `DOWNLOAD_RESULT`.
