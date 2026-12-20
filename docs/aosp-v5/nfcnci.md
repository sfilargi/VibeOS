# NfcNci System Dialogs (`com.android.nfc`) — VibeOS v5

AOSP `packages/modules/Nfc/NfcNci` builds into mainline APEX `com.android.nfcservices` (`NfcNciApex.apk`) and serves NFC system dialogs when dispatching tags, card-emulation payment/access apps, and NFC Wi-Fi/Bluetooth handovers (`TechListChooserActivity`, `AppChooserActivity`, `TapAgainDialog`, `ConfirmConnectActivity`, `ConfirmConnectToWifiNetworkActivity`, `NfcEnableAllowlistActivity`).

## Screens covered
1. **NFC Tag Tech Chooser & Handover Confirmations (`TechListChooserActivity`, `ConfirmConnectActivity`, `ConfirmConnectToWifiNetworkActivity`, `DialogAlertDayNight`)**:
   - Replaced `@android:style/Theme.Material.Light` (manifest application theme) and `Theme.DeviceDefault.Light.Dialog` (across `values/`, `values-sw360dp/`, `values-sw600dp/`, and `-night` qualifiers) with pure `#000000` black `24 dp` rounded dialogs with `1.5 dp` `#F4ECDB` cream border (`vibe_dialog_bg.xml`), `#F4ECDB` text, and `#F26B1F` accent.
2. **Card Emulation App Chooser Bottom Sheet (`AppChooserActivity`, `BottomSheetDialogStyle`, `nfc_background_outline.xml`, `vibe_colors.xml`)**:
   - Pure `#000000` black bottom sheet with `24 dp` top corners and `1.5 dp` `#F4ECDB` cream outline, `#F4ECDB` cream text (overriding `materialColorOnSurface`), dark navigation bar, and removed `google-sans` font reference.
3. **Tap Again Screen (`TapAgainDialog`, `TapAgainDayNight`, `circle_shape.xml`)**:
   - Pure `#000000` black canvas, dark status/navigation bars, `56 dp` cream-outlined circular NFC badge, and `#F4ECDB` cream prompt.

## How to reach on the phone
- Tap an NFC card-emulation reader with multiple HCE apps registered (`AppChooserActivity` / `TapAgainDialog`), or tap an NFC Wi-Fi/Bluetooth handover tag (`ConfirmConnectToWifiNetworkActivity` / `ConfirmConnectActivity`).

## On-phone checks
1. Confirm `macan` boots cleanly with the rebuilt `com.android.nfcservices.capex` and NFC toggle/tag scanning works.
2. Trigger an NFC Wi-Fi/BT handover tag or multi-app NFC dispatch and verify pure black cream-outlined dialogs/sheets.
