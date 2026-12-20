# RamsSettings (`org.vibeos.settings`)

Privileged VibeOS v5 Settings app installed at `/system_ext/priv-app/RamsSettings` (module name `RamsSettings` retained per ownership rules), built strictly on the VibeOS v5 design system (`RamsDesignSystem` / `com.vibeos.ui.*`, pure Black `#000000` / Cream `#F4ECDB` / Orange `#F26B1F`, Inter 4.1 typography, zero Material, zero legacy RamsOS Paper look), paired with the dark `VibeOSRamsSettingsRes` overlay (`vendor/vibeos/ui/overlays/settings-res/`) for headless AOSP `com.android.settings`.

## What changed (v5 UI migration)
- Replaced every legacy `org.vibeos.rams.design.*` UI composable and RamsOS Paper screen with VibeOS v5 composables built on `VibeTheme`, `ListScreen`, `ScreenHeader`, `ListRow`, `IconBadge`, `InitialBadge`, `SectionLabel`, `LevelSlider`, `PillButton`, `Chip`, `UnderlineTextField`, and `VibeIcons`.
- Implemented all **28 v5 Settings mockup screens** in production composables backed by live AOSP 17 platform data in `SettingsRepository`:
  - `SetMain` (root Settings index with live summaries, Search pill, account banner, 17 v5 categories, plus `Hardware` on `macan` and `More settings` -> AOSP `SettingsHomepageActivity`)
  - `Settings` (quick settings draft screen with Brightness/Volume rulers, Wi-Fi/Bluetooth/Airplane/DND toggles, and section links)
  - `SetNetwork`, `SetWifi` (`ACTION_INTERNET` target: live Wi-Fi scan, WPA2/WPA3-SAE/OWE/WEP security-aware connect, saved-network fast connect, Enterprise/EAP AOSP handoff, mobile data, SIM summary, OpenEUICC eSIM profiles, `macan` SIM 2 / eSIM switch)
  - `SetConnected` (`ACTION_BLUETOOTH` target: live Bluetooth toggle, bonded devices, discovery scan, pair/forget, NFC toggle, Cast/Printing AOSP handoffs)
  - `SetDisplay` (linear/HLG brightness slider, Adaptive brightness, Dark theme, Night Light, `macan` Oplus Adaptive tone & Screen color temperature, Lock screen, Screen timeout, Tap to wake, Lift to check, Auto-rotate, Smooth display 120 Hz)
  - `SetDisplayText` (live font scale slider, Bold text, High contrast text, Reset settings)
  - `SetWallpaper` (wallpaper picker intent, accent swatches, lock screen/style rows)
  - `SetSound` (Media stepless 0..160, Call, Ring/notification, Alarm sliders, DND link, ringtone/notification/alarm summaries, vibration & touch/dial/lock/charging sound toggles)
  - `SetDND` (live `NotificationManager.setZenMode`, AOSP priority/schedule handoffs)
  - `SetNotifications`, `SetAppNotifications` (live launchable app list, lock-screen sensitivity, snoozing, notification dot, silent status-bar icons, flash notifications)
  - `SetApps` (live launchable installed apps, App details / Default apps / All apps AOSP handoffs, links to Digital wellbeing and Battery usage)
  - `SetBattery`, `SetBatteryUsage` (live `BatteryManager` percentage & status, `PowerManager` Battery Saver, Adaptive Battery, Battery percentage in status bar, AOSP detailed battery usage handoff)
  - `SetStorage` (live `/data` `StatFs` usage bar and free/total GB, AOSP storage manager handoff)
  - `SetSecurity` (device unlock status, System updates -> `VibeOSUpdater`, clipboard access & show passwords toggles, AOSP security/privacy handoffs)
  - `SetPasswords` (live credential provider summary & AOSP `AccountDashboardActivity` handoff, autofill service label, `AccountManager` accounts, master auto-sync toggle)
  - `SetSafety`, `SetLocation` (live `LocationManager.isLocationEnabled`), `SetAccessibility` (live animation scale, power-button ends call, mono audio), `SetWellbeing`
  - `SetSystem`, `SetLanguages` (live `LocaleList.getDefault()`), `SetKeyboard` (live `RamsKeyboardSettingsContract` sync via `Settings.Secure` `vibeos_keyboard_*` and `ENABLED_INPUT_METHODS` subtypes), `SetGestures` (live tap-to-wake, lift-to-check, quick camera, one-handed mode, navigation mode), `SetDateTime` (live ticking clock, auto time/timezone, 24-hour format), `SetAbout` (device name, real SIM phone number / `"Number not stored on SIM"` / `"No SIM"` / `"Unknown"`, model, v5.1 `OS version` from real `ro.vibeos.version` + `Build.VERSION.INCREMENTAL`, Android version, security patch, build number from `Build.DISPLAY`, live IPv4, live uptime, Legal information)
- Styled all **6 native VibeOS v5 sub-screens** (no dedicated HTML mockup) using the same v5 theme and components:
  - `Hardware` (`macan`-only, `ACTION_HARDWARE` target: charging limit/bypass/OTG, Plus key, touch modes, volume-key camera, touch haptics & 1200..2400 strength slider, audio companion toggles, Multi-SE NFC route chips, SIM 2 / eSIM switch)
  - `Device unlock` (`SettingsLockScreen`: PIN timeout chips `At once / 1 min / 5 min`, Change PIN -> Gatekeeper `ChooseLockGeneric`, Fingerprint -> `BiometricEnrollActivity`, Passwords and passkeys -> `AccountDashboardActivity`)
  - `Wi-Fi connect` (`SettingsWifiConnectScreen`: password field exposing `TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_PASSWORD` to `RamsKeyboard`)
  - `Open-source licences` (`SettingsLicencesScreen`: VibeOS Browser / `chrome://credits`, OpenStreetMap `ODbL-1.0`, FrequencyWords `CC BY-SA 4.0`, Inter 4.1 `SIL OFL 1.1`, VibeOS / AOSP / StavFido2 / OpenEUICC, System notices)
  - `Erase phone` (`SettingsEraseScreen`: 2-step permanent reset enforcing `isAdminUser`, `DISALLOW_FACTORY_RESET`, and Gatekeeper credential confirmation before `Intent.ACTION_FACTORY_RESET`)
  - `Search settings` (`SettingsSearchScreen`: live filter across all Settings routes)
- Added all **8 native VibeOS v5 notification settings sub-pages** (`SettingsV5NotificationScreens.kt`, `NotificationBackendRepository.kt`, `NotificationSettingsLogic.kt`, `v34-notifpages`) backed by `INotificationManager`, `IPeopleManager`, and `Settings.Secure`:
  - `SetAppNotificationDetail` (`org.vibeos.settings.ACTION_APP_NOTIFICATIONS`, also reached from tapping an app in `App notifications` and from SystemUI notification long-press panels): master `All <app> notifications` switch, channel groups with group toggles, per-channel switches, "Show unused categories" toggle, legacy default-channel controls, app conversations, notification dot (when authorized), app bubbles link, and "Additional settings in the app" (`INTENT_CATEGORY_NOTIFICATION_PREFERENCES`).
  - `SetChannelNotification` & `SetConversationChannel`: channel enable/disable, Alerting vs Silent (`IMPORTANCE_DEFAULT`/`IMPORTANCE_LOW` with default-sound auto-restore), Pop on screen (`IMPORTANCE_HIGH`), Minimize (`IMPORTANCE_MIN`), Sound (`ACTION_RINGTONE_PICKER`), Vibrate, Blink light, Lock screen visibility (`VISIBILITY_NO_OVERRIDE`/`PRIVATE`/`SECRET`), channel notification dot, Override Do Not Disturb, plus conversation-specific Priority/Default/Silent, Bubble this conversation, and Demote/Promote.
  - `SetNotificationHistory` (`org.vibeos.settings.ACTION_NOTIFICATION_HISTORY`): `Settings.Secure.NOTIFICATION_HISTORY_ENABLED` switch, snoozed list via inline `NotificationListenerService.registerAsSystemService`, recently dismissed list, and last-24-hours list grouped by app.
  - `SetConversations` (`org.vibeos.settings.ACTION_CONVERSATIONS`): Priority, Modified, and Recent conversations with channel materialization on tap and recent removal actions.
  - `SetBubbles` (`org.vibeos.settings.ACTION_BUBBLES`) & `SetAppBubbles`: global `Settings.Secure.NOTIFICATION_BUBBLES` switch plus per-app list and `All` / `Selected` / `None` bubble preferences with conversation exception resets.
  - `SetLockScreenNotifications` (`org.vibeos.settings.ACTION_LOCK_SCREEN_NOTIFICATIONS`): `LOCK_SCREEN_SHOW_NOTIFICATIONS`, `LOCK_SCREEN_SHOW_SILENT_NOTIFICATIONS`, `LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS`, and `lock_screen_show_only_unseen_notifications` (inverted `2`/`1`) with secure-lock and DPM admin checks.
- **Real system values, no dead controls, visible action failures, and native v5 Do Not Disturb pages (`v35-settings`):**
  - Replaced every previously defaulted/invented summary across Network (`Hotspot and tethering`, `Data Saver`, `VPN`), Connected devices (`Cast`, `Printing`, `Quick Share`, Bluetooth device class icons & battery level), Safety & emergency (`Emergency SOS`, `Medical information`, `Emergency contacts`, `Wireless emergency alerts`), Digital wellbeing (`UsageStatsManager` screen time, unlock count, 7-day bar chart, and AOSP `TYPE_BEDTIME` mode when present), Accessibility (real installed/enabled accessibility services, ASHA/HAP hearing aids), Wallpaper (`WallpaperManager` live/default/custom status), Languages (`Voice input`, `Text-to-speech`, AOSP 17 Regional preferences `Temperature`, `First day of week`, `Numbers`), System (`IBackupManager` backup summary, `Multiple users` via `QUERY_USERS` without `MANAGE_USERS`, real `VibeOS` version in `System update`), Display (`UiModeManager` Dark theme for third-party apps, `IWindowManager` Display size), Storage (`AUTOMATIC_STORAGE_MANAGER_ENABLED`), Date & time (`TIME_12_24` locale default), and Gestures (`POWER_BUTTON_LONG_PRESS`).
  - Removed all dead/GMS-only/non-configurable controls in production while keeping mockup layouts ready (`Quick Share` when unset, `Adaptive connectivity`, `Outline buttons`, `Find My Device`, `Camera/Mic` sensor toggles blocked by `internal|role|installer` permissions, GMS Safety rows, GMS Wellbeing Dashboard/Focus/Parental/Show-icon rows, TalkBack/Select to Speak/Switch Access/Live Caption when uninstalled, non-configurable Wallpaper swatches/themed icons/app grid/lock clock/shortcuts/swipe unlock, non-existent `RamsKeyboard` toggles and `Keyboard height`, and Pixel-only `Flip to silence` / `Quick tap`).
  - Made every `SettingsRepository`, `DndBackendRepository`, and `NotificationBackendRepository` write/launch return a typed `SettingsActionResult` with its real cause (removing hidden `launchAospAction` fallbacks on failure); `SettingsActivity` renders failures in a floating v5 notice (`SettingsActionErrorHost`) and re-reads real OS state so controls never drift out of sync.
  - Added **8 native v5 Do Not Disturb / Modes sub-pages** (`DndSettingsLogic.kt`, `DndSettingsModels.kt`, `DndBackendRepository.kt`, `SettingsV5DndScreens.kt`) under `org.vibeos.settings.ACTION_DND*`: People (Calls, Repeat callers, Messages, Conversations), Apps & per-app bypassing channels, Alarms & other interruptions, Display options for hidden notifications (presets + per-effect switches with shade-suppression parent dependencies), Duration for quick settings (`Settings.Secure.ZEN_DURATION`), and Schedules (`AutomaticZenRule` list + add/edit/delete time schedules).
- Preserved one-time per-user AOSP Settings launcher hiding (`SettingsLauncherMigrationReceiver`) and all 160+ external `android.settings.*` deep links on `com.android.settings`.

## Deviations from mockups
- **Responsive `424 dp` (`macan`) layout vs hardcoded `412 px` mockup sliders:** `Settings`, `SetDisplay`, `SetSound`, and `SetDisplayText` keep `LevelSlider` responsive (`fillMaxWidth()` = `376 dp` on `macan`) instead of hardcoding the mockups' `364 px` (`340 px` tick span) JS formula.
- **No fake data in the shipped app:** Mockup sample strings (`"Mom"`, `"you@example.com"`, fake screen-time bars, fake per-app battery drain percentages) are never shown in the shipped app; production UI reads live OS state or shows honest empty/handoff states.
- **Production-only rows:** `SetMain` appends `Hardware` (on `macan` for admin users) and `More settings` (AOSP `SettingsHomepageActivity`), `SetDisplay` shows Oplus `Adaptive tone` and `Screen color temperature` when `ro.vibeos.display.oplus_cct=true`, `SetWifi` shows `Forget <SSID>`, `eSIM profiles`, and `SIM 2 and eSIM switch` when present, and `SetKeyboard` shows `Clipboard history` synced with `RamsKeyboard`.
- **`AndroidManifest.xml` application theme:** Uses `@style/Theme.VibeOS` (verified by `test_rams_settings.py`).
- **No dead controls in production:** Rows without an AOSP 17 or VibeOS implementation are omitted from production UI while kept layout-ready behind explicit capability flags so every v5 mockup screen stays pixel-scored.
- **`SetGestures` pixelmatch (`98.94%`):** Preserves the intentional `"Tap to check phone"` label (replacing the mockup's `"Tap screen to wake"`), accounting for the `-0.06%` delta vs 99.00%.
- **Local CSS-exact component variants in `SettingsV5Parts.kt`:** `SettingsSwitch` (`cssBorderInset() + 3.dp` = 13 px at 3x vs `VibeSwitch`'s `4.5.dp` = 14 px), `SettingsValueRow` (`interNormalLineHeight(15f)`), `SettingsSummary` (`interNormalLineHeight(16f)`), and `SettingsFootnote` (CSS multi-line height) are kept local to `RamsSettings` per ownership rules and listed in the track report for `v5-design` follow-up.

## How it is built
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSettings RamsSettingsRoboTests
```

## How to test and score
- Pure-JVM unit tests + host static checks (part of `./vos test`):
  ```bash
  bash vendor/vibeos/apps/Settings/tests/run.sh
  ./vos test
  ```
- Robolectric behavior & RNG tests (`424 × 933 dp`, `1272 × 2800 px @ 480 dpi`):
  ```bash
  ./vos shell bash vendor/vibeos/apps/Settings/robotests/run.sh org.vibeos.settings.RamsSettingsRoboTest
  ```
- Offline containerized VibeOS v5 pixelmatch scoring (all 28 mockup screens):
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Settings/robotests/run.sh \
    --test org.vibeos.settings.VibeSettingsV5ScreenshotTest \
    --out out/host/linux-x86/v5-scores/Settings
  ```

## On-phone checks (OnePlus 15R `macan`)
After flashing a `macan` build, verify on hardware:
1. Launch Settings from the app list and verify pure black `#000000` / cream `#F4ECDB` / orange `#F26B1F` v5 look across all top-level categories and nested pages (zero RamsOS Paper flash).
2. Confirm a single Settings launcher icon (`com.android.settings/.Settings` hidden once via `vibeos_rams_settings_launcher_v1=1`) while external `android.settings.*` deep links and `More settings` open dark-styled `com.android.settings`.
3. Direct Quick Settings / Controls jumps: `org.vibeos.settings.ACTION_INTERNET` opens `SetWifi`, `ACTION_BLUETOOTH` opens `SetConnected`, `ACTION_HARDWARE` opens `Hardware` (admin user only).
4. In `Internet`: toggle Wi-Fi, scan, tap a saved network (connects directly), tap a WPA3-SAE or OWE AP, tap an Enterprise (EAP) AP (hands off to AOSP Wi-Fi settings), and verify the Wi-Fi password screen hides `RamsKeyboard` suggestions & clipboard strip.
5. In `Display` & `Sound`: drag Brightness (`linear`/HLG curve) and Media (`0..160` stepless) sliders, toggle Adaptive brightness, Night Light, Oplus Adaptive tone, Screen color temperature, Auto-rotate, Smooth display (120 Hz), and Do Not Disturb; confirm OS state via `dumpsys display`, `settings get global zen_mode`, and `settings get global airplane_mode_on`.
6. In `System -> Keyboard`: toggle English/Greek (cannot disable last language), Show suggestions, and Clipboard history; confirm live sync in `RamsKeyboard`.
7. In `Security and privacy -> Device unlock` and `Passwords and accounts`: verify Gatekeeper PIN enrollment, ultrasonic UDFPS enrollment, and `stavfido2` credential provider settings.
8. In `Hardware`: verify charging limit/bypass/OTG, Plus key, touch modes, touch haptics strength, audio companion toggles, Multi-SE NFC payment route, and SIM 2 / eSIM switch.
9. In `About phone`: verify real device name, SIM phone number (`"No SIM"` / `"Number not stored on SIM"` / real number), real `OS version` (`ro.vibeos.version` · `ro.build.version.incremental`), real `Build number` (`ro.build.display.id`, never mockup sample `"5.1"` / `"CREAM.5.1.261218"`), storage, IPv4, uptime, and `Legal information` (including Inter 4.1 SIL OFL 1.1 notice).
10. In `System -> Reset options -> Erase phone`: confirm non-admin users cannot see/invoke reset and admin users with a PIN are prompted for Gatekeeper credential confirmation before factory reset.
11. **Pinned `"Search settings"` bars (`SetMain` & `SettingsSearchScreen`, owner 2026-12-19):** Both `SetMain` (`SearchPillButton`) and `SettingsSearchScreen` (`FloatingSearchField`) sit in shared `PinnedListScreen` at `headerHeight` (`16 dp` below the title row, single opaque block with one halo below). Confirm on both screens that the search bar sits right under the title, is fully bright, stays put while the list scrolls, and rows fade cleanly under the block (`SetMain` `90.75%` vs `99.11%` baseline solely from the owner-requested `16 dp` upward shift from `120 dp` to `104 dp`; shift-compensated `98.96%`).
12. **Notification settings sub-pages (`v34-notifpages`):**
    - Long-press a notification in the shade -> tap the gear (or Settings / More settings) -> confirm it opens the v5 per-app notifications page (`org.vibeos.settings.ACTION_APP_NOTIFICATIONS`) with the notification's channel highlighted rather than lavender AOSP Settings.
    - Toggle a notification channel switch in the v5 per-app or channel page -> open AOSP Settings for that app (`am start -a android.settings.APP_NOTIFICATION_SETTINGS --es android.provider.extra.APP_PACKAGE <pkg>`) and confirm AOSP Settings shows the same updated channel state.
    - Open `Settings -> Notifications -> Notification history`, turn on `Use notification history`, dismiss a notification, and confirm it appears in history (24-hour history and earlier dismissals come from `INotificationManager`, which lets VibeOS Settings read them through `STATUS_BAR_SERVICE` since `patches/frameworks/base` 0090).
    - Open `Settings -> Notifications -> Bubbles`, toggle `Allow apps to show bubbles`, and confirm `settings get secure notification_bubbles` flips between `1` and `0`.
    - Open `Settings -> Notifications -> Conversations` and `Notifications on lock screen` and verify priority/modified conversations and lock screen silent/sensitive switches persist cleanly.
13. **Do Not Disturb pages & real values (`v35-settings`):**
    - Toggle `Do Not Disturb` on/off from `Settings -> Notifications -> Do Not Disturb` (and `Sound -> Do Not Disturb`); confirm Quick Settings tile and `settings get global zen_mode` update immediately.
    - Open each DND sub-page (`People`, `Apps`, `Alarms and other interruptions`, `Schedules`, `Duration for quick settings`, `Display options for hidden notifications`), change a setting on each (including adding/toggling/deleting a time schedule and toggling an app channel's bypass-DND), then open AOSP's Modes/DND settings (`am start -a android.settings.ZEN_MODE_PRIORITY_SETTINGS`) and verify AOSP shows the exact same values.
    - Check every formerly-invented row matches the phone's real state: `Network` (`Hotspot and tethering`, `Data Saver`, `VPN`), `Connected devices` (`Cast`, `Printing`, paired Bluetooth device icon & battery %), `Safety and emergency` (`Emergency SOS`, `Medical information`, `Emergency contacts`, `Wireless emergency alerts`), `Digital wellbeing` (real today screen time, unlock count, and 7-day chart from `UsageStatsManager`), `Accessibility` (installed services & hearing aids), `Wallpaper and style` (`Solid black` vs custom wallpaper), `Languages` (regional `Temperature` and `First day of week`), `System` (`Backup`, `Multiple users`, `System update`), `Display` (`Dark theme` affecting third-party apps, `Display size`), `Storage` (`Storage manager`), `Date and time` (`Use locale default`), and `Gestures` (`Press and hold power button`).
    - Confirm dead controls do not appear (`Quick Share`, `Outline buttons`, `Adaptive connectivity`, GMS Safety/Wellbeing/Accessibility rows, non-configurable Wallpaper/Keyboard/Gesture rows).
    - Trigger a refused action (e.g., turning off the last enabled keyboard language in `System -> Keyboard`, or toggling a restricted control as a non-admin user) and confirm the orange-outlined v5 error notice appears at the bottom with the real cause while the control stays at the system's real value.
