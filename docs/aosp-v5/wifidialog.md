# Wi-Fi System Dialogs (`WifiDialog`, `ServiceWifiResources`, `OsuLogin`) — VibeOS v5

AOSP `packages/modules/Wifi` builds into mainline APEX `com.android.wifi` and ships three UI-bearing APKs outside Settings:
- **`WifiDialog` (`com.android.wifi.dialog`)** + **`ServiceWifiResources` (`com.android.wifi.resources`)**: owns `WifiDialogActivity` — mainline Wi-Fi simple dialogs, Wi-Fi Direct (P2P) invitation received/sent/PIN dialogs, and Wi-Fi Aware pairing dialogs (`WifiDialogActivity` loads its AlertDialog themes and layouts from `ServiceWifiResources`).
- **`OsuLogin` (`com.android.hotspot2.osulogin`)**: owns `OsuLoginActivity` (`android.net.wifi.action.PASSPOINT_LAUNCH_OSU_VIEW`) for Hotspot 2.0 / Passpoint online sign-up WebView chrome.

**Ownership note (`NetworkRequestDialogActivity`)**: In AOSP 17, the app-triggered `WifiNetworkSpecifier` network request dialog (`com.android.settings.wifi.action.NETWORK_REQUEST`) lives in `packages/apps/Settings` (`com.android.settings.wifi.NetworkRequestDialogActivity`), which is outside this track's module ownership (`Settings` is color-themed via `VibeOSRamsSettingsRes`).

## Screens covered
1. **Wi-Fi Simple, P2P Invitation & Wi-Fi Aware Pairing Dialogs (`ServiceWifiResources` + `WifiDialog`)**:
   - Added `vibe_wifi_alert_dialog` (`24 dp` rounded `#000000` black dialog with `1.5 dp` `#F4ECDB` cream outline, `vibe_dialog_bg.xml`, `#F4ECDB` primary text, `#B3F4ECDB` secondary text, `#F26B1F` orange accent, `forceDarkAllowed=false`).
   - Repointed `wifi_dialog`, `wifi_p2p_invitation_received_dialog`, `wifi_p2p_dialog2`, `wifi_aware_pairing_display_dialog`, and `wifi_aware_pairing_keypad_dialog` in both `values/` and `values-night/` to `vibe_wifi_alert_dialog`.
   - Replaced `@android:color/primary_text_light`, `@android:color/secondary_text_light`, and `@android:drawable/divider_horizontal_bright` with `#F4ECDB`, `#B3F4ECDB`, and `#59F4ECDB`; updated Wi-Fi Aware PIN boxes to black fill + cream stroke.
2. **Passpoint OSU Login (`OsuLogin`, `AppTheme`, `osu_web_view.xml`)**:
   - Pure `#000000` black action bar and background, `#F4ECDB` cream title, `#F26B1F` orange `3 dp` progress bar, dark status/navigation bars.

## How to reach on the phone
- Initiate a Wi-Fi Direct (P2P) connection from another device (triggers `WifiDialogActivity` invitation dialog) or connect to a Passpoint OSU hotspot (`OsuLoginActivity`).

## On-phone checks
1. Confirm `macan` boots cleanly with the rebuilt `com.android.wifi.capex` and normal Wi-Fi scanning/connection works.
2. Send a Wi-Fi Direct invitation from a second device and verify the rounded cream-outlined black dialog, cream labels, and dark PIN/accept controls.
