# CarrierDefaultApp (`com.android.carrierdefaultapp`) — VibeOS v5

AOSP `frameworks/base/packages/CarrierDefaultApp` (`system/app/CarrierDefaultApp/CarrierDefaultApp.apk`) handles carrier mobile-data captive portals, out-of-data redirects (`CaptivePortalLoginActivity`), and 5G network-slice purchase flows (`SlicePurchaseActivity`).

## Screens covered
1. **Carrier Captive Portal (`CaptivePortalLoginActivity`, `AppTheme`, `activity_captive_portal_login.xml`)**:
   - Pure `#000000` black window and zero-elevation action bar with `#F4ECDB` cream title, dark status/navigation bars, `forceDarkAllowed=false`.
   - Cream-outlined `999 dp` URL pill (`vibe_url_pill.xml`) above a `3 dp` `#F26B1F` VibeOS orange progress bar (replacing Material teal `material_deep_teal_500`).
2. **Slice Purchase Activity (`SlicePurchaseActivity`, `AppTheme`)**:
   - Assigned `@style/AppTheme` in `AndroidManifest.xml` and styled alert dialogs via `CarrierAlertDialogTheme` (`vibe_dialog_bg.xml`).

## How to reach on the phone
- Triggered when a mobile carrier redirects cellular traffic to an account top-up / captive portal (`CARRIER_SIGNAL_REDIRECTED`), or via a carrier slice-purchase intent.

## On-phone checks
1. On a cellular plan with a captive portal / out-of-data redirect, tap the carrier sign-in notification and verify the pure black header, cream-outlined URL pill, and orange loading bar.
2. Confirm portal web content loads cleanly and dismissing / completing sign-in restores normal data state.
