# CellBroadcastReceiver (`com.android.cellbroadcastreceiver.module`) — VibeOS v5

AOSP `packages/apps/CellBroadcastReceiver` builds into mainline APEX `com.android.cellbroadcast` (`CellBroadcastApp.apk`) for Wireless Emergency Alerts (WEA / CMAS / ETWS) dialogs, alert history, and alert settings. (`CellBroadcastLegacyApp` in `system/priv-app` is a UI-less ContentProvider migration shim.)

## Screens covered
1. **Emergency Alert Dialog (`CellBroadcastAlertDialog`, `CellBroadcastAlertTheme`, `cell_broadcast_alert.xml`)**:
   - Pure `#000000` black `24 dp` rounded card with a `1.5 dp` `#F26B1F` VibeOS orange alert border (`vibe_alert_dialog_bg.xml`), orange warning icon, `#F4ECDB` cream title and body, and a filled cream **OK / Dismiss** pill (`vibe_btn_filled.xml`, `#000000` text).
   - Zero changes to alert reception, audio siren, vibration, TTS readout, wake lock, `showWhenLocked`, or dismissal logic.
2. **Emergency Alert History (`CellBroadcastListActivity`, `CellBroadcastListActivityTheme`, `cell_broadcast_list_item.xml`)**:
   - Pure `#000000` black background, `#22211F` unread highlight (`unread_bgcolor`), `#F4ECDB` alert titles, `#B3F4ECDB` timestamps and previews, `#59F4ECDB` inset hairlines, and VibeOS v5 dark zero-state styling.
3. **Wireless Emergency Alerts Settings (`CellBroadcastSettings`, `CellBroadcastSettingsTheme`)**:
   - Overrode `values/themes.xml`, `values-v31/themes.xml`, `values-night/themes.xml`, and SettingsLib M3 color roles (`settingslib_materialColor*`, `settingslib_switch_*`) to pure `#000000` black, `#F4ECDB` cream text, `#B3F4ECDB` secondary text, and `#F26B1F` orange toggles in both day and night mode.
4. **Opt-Out Dialog (`CellBroadcastOptOutActivity`, `CellBroadcastOptOutTheme`, `CellBroadcastDialogTheme`)** & **Notifications**:
   - Rounded cream-outlined black dialog; `notification_color` updated to `#F26B1F` orange.

## How to reach on the phone
- **Settings → Safety and emergency → Wireless emergency alerts** (`CellBroadcastSettings`) → **Emergency alert history** (`CellBroadcastListActivity`).
- Incoming WEA/CMAS/ETWS broadcasts (or AOSP test alert broadcast) launch `CellBroadcastAlertDialog`.

## On-phone checks (use test alerts only)
1. Confirm `macan` boots cleanly with the rebuilt `com.android.cellbroadcast.capex`.
2. Open **Settings → Safety and emergency → Wireless emergency alerts** and confirm pure black canvas, cream text, orange switches, and dark status/navigation bars.
3. Open **Emergency alert history** and verify dark empty state and dark list rows.
4. Trigger a local **State and local test alert** (enable test alerts in settings or use carrier test channel — never spoof public emergency broadcasts) and verify the orange-bordered black alert dialog appears with audio/vibration intact and dismisses cleanly when tapping **OK**.
