# RamsSettings (`org.vibeos.settings`)

Privileged RamsOS Settings front-end installed at `/system_ext/priv-app/RamsSettings`, paired with the static Paper overlay `VibeOSRamsSettingsRes` (`vendor/vibeos/ui/overlays/settings-res/`) for headless AOSP `com.android.settings`.

## What it is
- **All 7 storybook screens (`mockup/apps/Settings.kt`):**
  - `Settings` main index (`Display`, `Sound`, `Silence`, `Internet`, `Flight mode`, `Bluetooth`, `Keyboard`, `Lock and PIN`, `Hardware` on `macan`, `About the phone`, plus `More settings` opening AOSP `SettingsHomepageActivity` explicitly so every AOSP Settings surface remains one tap away)
  - `Display` (Brightness `Scale` matching patch `0002` linear/HLG curve, `Auto-brightness` toggle matching `RamsControls` 1:1, `Adaptive tone` toggle writing `Settings.System.setting_enable_color_temperature_regulation` and `Screen color temperature` `PageRow` opening AOSP Settings' `OplusScreenColorTemperatureFragment` via patch `0005` when `ro.vibeos.display.oplus_cct=true`, `Screen off after` `30 s / 1 min / 5 min / Never`, `Text size` `Standard / Large / Largest`)
  - `Sound` (`Ringing`, `Media` preserving patch `0007` stepless `0..160` steps, `Alarms`, `Vibrate`, `Key sounds`)
  - `Keyboard` (`English`, `Ελληνικά`, `Word suggestions`, `Clipboard history` synced live with `RamsKeyboard` via `Settings.Secure` `vibeos_keyboard_*` and `ENABLED_INPUT_METHODS` subtypes)
  - `Lock and PIN` (`PIN after the screen goes off`, `Change PIN` -> Gatekeeper `ChooseLockGeneric`, `Fingerprint` -> `BiometricEnrollActivity`, `Passwords and passkeys` -> AOSP `Settings$AccountDashboardActivity` credential-provider settings)
  - `About the phone` (device name, SIM phone number, `VibeOS / RamsOS` software & security patch, live `/data` storage, live battery, `System update` -> `VibeOSUpdater`, `Open-source licences` crediting FrequencyWords / OpenSubtitles CC BY-SA 4.0, and `Erase phone`)
  - `Erase phone` (2-step permanent reset firing `Intent.ACTION_FACTORY_RESET`)
- **Native RamsOS sub-pages:**
  - `Internet` (`org.vibeos.settings.ACTION_INTERNET`, jumped to from `RamsControls`): Wi-Fi toggle, scan, security-aware connect (`OPEN`, `OWE` / OWE transition, `WPA2-PSK` / WPA2-WPA3 transition, `WPA3-SAE`, `WEP` via `WifiConfiguration.setSecurityParams`, direct `WifiManager.connect(networkId)` for saved networks, and AOSP `ACTION_WIFI_SETTINGS` handoff for Enterprise/EAP), forget, mobile data toggle, SIM summary, `OpenEUICC` eSIM profiles, and `macan` SIM 2 / eSIM switch.
  - `Bluetooth` (`org.vibeos.settings.ACTION_BLUETOOTH`, jumped to from `RamsControls`): Bluetooth toggle, paired devices, discovery scan, pair & forget.
  - `Hardware` (`macan`-only): reads/writes the exact `Settings.System`/`Secure`/`Global` keys for `VibeOSMacanCharging` (80% charge limit, bypass charging, OTG), `VibeOSMacanPlusKey` (`Buttons` -> `Plus key` opening `org.vibeos.macan.pluskey.ACTION_SETTINGS`), `VibeOSMacanTouch` (double-tap wake, gloves mode, rain touch, raise to wake), `VibeOSMacanFingerprintPower` (volume keys launch camera), `VibeOSMacanHaptics` (touch haptics + 1200..2400 strength scale), `VibeOSMacanAudio` (simultaneous media, BT-only ringtone, mute media on calls), `VibeOSMacanNfcSe` (Multi-SE payment route), and `VibeOSMacanEsimSwitch`, with `PageRow` links into companion Activities.
- **One-time per-user AOSP Settings launcher hiding (`SettingsLauncherMigrationReceiver`):**
  - On clean boot and Release 18 -> 19 OTA (`PRE_BOOT_COMPLETED`, `USER_INITIALIZE`, `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`), when `ro.vibeos.ui.rams=true` and `Settings.Secure.vibeos_rams_settings_launcher_v1 != 1`, disables `com.android.settings/.Settings` (the `CATEGORY_LAUNCHER` alias only) if in `COMPONENT_ENABLED_STATE_DEFAULT` and writes `vibeos_rams_settings_launcher_v1=1`.
  - Preserves all 160+ external `android.settings.*` deep links, `.FallbackHome`, Gatekeeper/biometric enrollment, and any later manual re-enable by the user.

## How it is built
```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSettings RamsSettingsRoboTests Settings VibeOSRamsSettingsRes
```

## How to test
- Pure-JVM unit tests + Python static checks (part of `./vos test`):
  ```bash
  ./vos test
  ```
- Robolectric Native Graphics (RNG) 7-screen golden + behavior tests (`424 × 933 dp`, `1272 × 2800 px @ 480 dpi`):
  ```bash
  ./vos shell bash vendor/vibeos/apps/Settings/robotests/run.sh
  ```

## How to verify on device
```bash
# Single Settings launcher icon in All apps:
adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -E "org.vibeos.settings|com.android.settings"
adb shell settings get secure vibeos_rams_settings_launcher_v1
# Direct Controls -> Settings jumps:
adb shell am start -a org.vibeos.settings.ACTION_INTERNET
adb shell am start -a org.vibeos.settings.ACTION_BLUETOOTH
# Verify Wi-Fi (W-13), Display/Flight/Silence (W-39), and About phone number (W-60):
adb logcat -d -s RamsSettings
# In Internet: tap a saved network -> connects without re-entering password; tap a WPA3-SAE or OWE AP -> joins cleanly; tap an Enterprise (EAP) AP -> opens AOSP Wi-Fi settings.
# On the Wi-Fi password screen with RamsKeyboard open: verify no word suggestions and no clipboard/Paste strip appear; tap "123" and verify symbols open without dismissing the IME (`adb shell dumpsys input_method | grep NavigationBarFrame` frame top equals the bottom key row bottom or lower).
# Toggle Flight mode and Silence, move Brightness slider, and confirm live OS state in `settings get global airplane_mode_on`, `settings get global zen_mode`, and `dumpsys display`.
# Open About the phone with SIM inserted vs removed and confirm real number / "Number not stored on SIM" / "No SIM" (and "Unknown" on telephony failure).
# External AOSP Settings deep links remain functional and Paper-styled:
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:org.vibeos.launcher
adb shell am start -n com.android.settings/.homepage.SettingsHomepageActivity
adb shell am start -a org.vibeos.settings.OPLUS_SCREEN_COLOR_TEMPERATURE_SETTINGS
adb shell am start -a org.vibeos.macan.pluskey.ACTION_SETTINGS
adb shell am start -n 'com.android.settings/.Settings$AccountDashboardActivity'
```

## What is not done yet
- On-device verification on OnePlus 15R (`macan`) across live Wi-Fi WPA2/WPA3 association, Bluetooth pairing, Gatekeeper PIN & ultrasonic UDFPS enrollment, Adaptive tone / Screen color temperature, Plus key, Passwords and passkeys (`stavfido2`), `More settings` homepage reachability, all `macan` hardware companion toggles, and Release 18 -> 19 OTA migration.
