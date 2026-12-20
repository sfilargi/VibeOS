# RamsSetup (`org.vibeos.setup`)

Privileged, Direct-Boot-aware (`android:directBootAware="true"`) first-boot provisioning wizard for VibeOS v5, replacing AOSP `Provision` (`overrides: ["Provision"]`).

## What It Is

`RamsSetup` runs on clean / wiped-data boots (`CATEGORY_HOME` + `CATEGORY_SETUP_WIZARD`, `android:priority="20"`, above `RamsLauncher` at `10` and `Settings/.FallbackHome` at `-1000`) and guides the user through four calm, offline-friendly steps built on the VibeOS v5 design system (`RamsDesignSystem`, `@style/Theme.VibeOS`, `VibeTheme`, `com.vibeos.ui.*`, Inter 4.1, zero Material):

1. **Language** — `English` (`United Kingdom`) / `Ελληνικά` (`Ελλάδα`), applying the system locale (`LocalePicker.updateLocale`) and setting `org.vibeos.keyboard/.RamsImeService` as default IME with its matching `en_US` / `el_GR` subtype.
2. **Network** — Optional SIM status, `OpenEUICC` eSIM setup (`im.angry.openeuicc`), and Wi-Fi toggle / network picker. Works fully offline with zero account or cloud login.
3. **Date and time** — Automatic time & time-zone toggles plus an inline offline IANA time-zone picker (`AlarmManager.setTimeZone`).
4. **Lock** — Optional Lock PIN (`ACTION_SET_NEW_PASSWORD` / `ChooseLockGeneric`) and ultrasonic fingerprint enrollment (`ACTION_BIOMETRIC_ENROLL`).

On final **Done** (or **Skip** on step 4), `SetupProvisioner.completeSetup()` writes `Settings.Global.DEVICE_PROVISIONED = 1` and `Settings.Secure.USER_SETUP_COMPLETE = 1`, disables `.SetupActivity` and `.SetupOtaCleanupReceiver` with `COMPONENT_ENABLED_STATE_DISABLED` + `DONT_KILL_APP`, and launches `ACTION_MAIN` + `CATEGORY_HOME` (`RamsLauncher`).

### OTA Upgrade Safety

On an already-provisioned device (`DEVICE_PROVISIONED == 1 && USER_SETUP_COMPLETE == 1`), `SetupOtaCleanupReceiver` (`directBootAware`, `PRE_BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`) disables both `.SetupActivity` and itself with `DONT_KILL_APP` so `.SetupActivity` never remains enabled on OTA devices. As defense-in-depth, if `.SetupActivity` is ever started while already provisioned, `SetupActivity.onCreate()` also immediately disables both components, launches `HOME`, and calls `finish()` without drawing any setup UI.

## VibeOS v5 Migration & Mockup Patterns

There is no dedicated HTML mockup for Setup in `VibeOS-v5/design/mockups/`. Every screen was rebuilt from the closest v5 mockup patterns using only `VibeTheme` tokens (`#000000` black canvas, `#F4ECDB` cream ink/outlines, `#F26B1F` orange live/error accent, Inter 4.1) and shared `com.vibeos.ui.*` components, with zero legacy `org.vibeos.rams.design` UI imports:

| Screen | Closest v5 Mockup Patterns Followed |
|---|---|
| `SetupLanguage` | `SetLanguages` (`ScreenHeader` `titleLarge`, `SectionLabel`, footnote), `PhoneDisplayOptions` (26 dp `RadioMark` with 10 dp orange `AccentDot`), `SetKeyboard` (`IconBadge(Globe)` keyboard row), `PanelDialog` floating filled `PillButton` |
| `SetupNetwork` | `SetNetwork` (`ScreenHeader` `titleMedium` + back circle, `IconBadge(SimCard)`), `SetWifi` (`SwitchRow` with `IconBadge(Wifi)`, `IconBadge(Gear)`), `PanelDialog` bottom `Skip` / `Next` pills |
| `SetupDateTime` | `SetDateTime` (`SwitchRow` automatic toggles, `IconBadge(Clock)` / `IconBadge(Globe)` tabular rows), `PanelDialog` bottom `Skip` / `Next` pills |
| `SetupTimeZone` | `ClockAddCity` + `SetMain` (pinned `ScreenHeader` + 52 dp outlined `VibeTextField` search pill with `cssBorderInset()` and clear button, `LazyColumn` 72 dp rows with tabular UTC offsets and orange `AccentDot` on active zone) |
| `SetupLock` | `SetSecurity` (`IconBadge(Lock)` / `IconBadge(Shield)` rows with orange `AccentDot` once enrolled), `PanelDialog` bottom `Skip` / `Done` pills |
| `SetupErrorBanner` | `MailRead` / `NotesList` 20 dp rounded `vibeOutline` card with `cssBorderInset()`, `VibeIcons.Info` and error text in `VibeTheme.colors.accent` |

### Deviations & Naming Notes

- **No dedicated Setup mockups:** Layouts follow the closest Settings, Phone, Clock, and Panel v5 mockups directly without inventing custom tokens or colors.
- **Module & IME naming:** `RamsSetup`, `RamsSetupLib`, `RamsSetupRoboTests`, and `RamsKeyboard` keep their existing names per project ownership rules (renaming is a separate owner decision).

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsSetup RamsSetupRoboTests
```

## How to Test

- **Host Python & unit suite:**
  ```bash
  ./vos test
  ```
- **Host Robolectric provisioning & RNG v5 screenshot suite (`1272 x 2800` @ 480 dpi):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Setup/robotests/run.sh
  ```
  Captures `SetupLanguage.png`, `SetupNetwork.png`, `SetupDateTime.png`, `SetupTimeZone.png`, `SetupLock.png`, and `SetupErrorBanner.png` into `out/host/linux-x86/rams-screenshots/setup/v5-captures/`.
- **SELinux policy check:**
  ```bash
  ./vos blobs policy-check macan
  ```

## On-Phone Verification

- Confirm cold start on a wiped-data boot opens directly on pure `#000000` OLED black (`@style/Theme.VibeOS`, `SystemBarStyle.dark`) with light cream status/navigation bar icons and zero light `#F2F2F0` flash.
- Confirm Inter 4.1 renders cleanly in both `English` and `Ελληνικά` on step 1, and that switching language updates system locale and selects `org.vibeos.keyboard/.RamsImeService` with the matching subtype.
- `adb shell dumpsys package org.vibeos.setup | grep -E 'NETWORK_SETTINGS|WRITE_SECURE_SETTINGS|SET_TIME_ZONE|CHANGE_CONFIGURATION'` — confirm all required permissions are granted.
- On a wiped-data boot, connect to Wi-Fi in step 2 (`Network`) and return to Setup: verify the Wi-Fi row shows `"Connected to <SSID>"` (not `"On, not connected"` / `<unknown ssid>`), and verify eSIM launches OpenEUICC when available.
- Toggle Wi-Fi, Automatic time/time zone, and select an IANA time zone (confirming keyboard/search filtering over all ~400+ zones); confirm live OS state matches and check `adb logcat -d -s RamsSetup` for zero hidden failures.
- **Pinned time-zone search bar (`TimeZonePickerScreen`, owner 2026-12-19):** Replaced the hand-rolled header + search `Column` and hardcoded `176 dp` list inset with shared `PinnedHeaderScaffold` + `FloatingSearchPill` (`16 dp` below `"Time zone"` title, status-bar aware on `macan`). Verify the search bar sits right under the title, is fully bright, stays put while time zones scroll, and rows fade cleanly under the block.
- Enroll Lock PIN and ultrasonic fingerprint in step 4 (`Lock`) and return to Setup: verify subtitles update to `"Set"` / `"Enrolled"` with orange `AccentDot` indicators, and that **Done** writes `DEVICE_PROVISIONED=1` / `USER_SETUP_COMPLETE=1`, disables `.SetupActivity`, and lands cleanly in `RamsLauncher`.
- Verify OTA upgrade safety: on an already-provisioned device, reboot and confirm `SetupOtaCleanupReceiver` leaves Setup disabled without flashing any setup UI.
