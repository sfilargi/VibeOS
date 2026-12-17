# RamsSetup (`org.vibeos.setup`)

Privileged, Direct-Boot-aware (`android:directBootAware="true"`) first-boot provisioning wizard for RamsOS, replacing AOSP `Provision` (`overrides: ["Provision"]`).

## What It Is

`RamsSetup` runs on clean / wiped-data boots (`CATEGORY_HOME` + `CATEGORY_SETUP_WIZARD`, `android:priority="20"`, above `RamsLauncher` at `10` and `Settings/.FallbackHome` at `-1000`) and guides the user through four calm, offline-friendly steps using `RamsDesignSystem`:

1. **Language** — `English` / `Ελληνικά`, applying the system locale (`LocalePicker.updateLocale`) and setting `org.vibeos.keyboard/.RamsImeService` as default IME with its matching `en_US` / `el_GR` subtype.
2. **Network** — Optional SIM status, `OpenEUICC` eSIM setup (`im.angry.openeuicc`), and Wi-Fi toggle / network picker. Works fully offline with zero account or cloud login.
3. **Date and time** — Automatic time & time-zone toggles plus an inline offline IANA time-zone picker (`AlarmManager.setTimeZone`).
4. **Lock** — Optional Lock PIN (`ACTION_SET_NEW_PASSWORD` / `ChooseLockGeneric`) and ultrasonic fingerprint enrollment (`ACTION_BIOMETRIC_ENROLL`).

On final **Done** (or **Skip** on step 4), `SetupProvisioner.completeSetup()` writes `Settings.Global.DEVICE_PROVISIONED = 1` and `Settings.Secure.USER_SETUP_COMPLETE = 1`, disables `.SetupActivity` with `COMPONENT_ENABLED_STATE_DISABLED` + `DONT_KILL_APP`, and launches `ACTION_MAIN` + `CATEGORY_HOME` (`RamsLauncher`).

### OTA Upgrade Safety

On an already-provisioned device (`DEVICE_PROVISIONED == 1 && USER_SETUP_COMPLETE == 1`), `SetupOtaCleanupReceiver` (`directBootAware`, `PRE_BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`) disables both `.SetupActivity` and itself with `DONT_KILL_APP` so `.SetupActivity` never remains enabled on OTA devices. As defense-in-depth, if `.SetupActivity` is ever started while already provisioned, `SetupActivity.onCreate()` also immediately disables both components, launches `HOME`, and calls `finish()` without drawing any setup UI.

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
- **Host Robolectric provisioning & RNG screenshot suite (`1272 x 2800` @ 480 dpi):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Setup/robotests/run.sh
  ```
- **SELinux policy check:**
  ```bash
  ./vos blobs policy-check macan
  ```

## On-Phone Verification

- `adb shell dumpsys package org.vibeos.setup | grep -E 'NETWORK_SETTINGS|WRITE_SECURE_SETTINGS|SET_TIME_ZONE|CHANGE_CONFIGURATION'` — confirm all required permissions are granted.
- On a wiped-data boot, connect to Wi-Fi in step 2 (`Network`) and return to Setup: verify the Wi-Fi row shows `"Connected to <SSID>"` (not `"On, not connected"` / `<unknown ssid>`).
- Toggle Wi-Fi, Automatic time/time zone, and select an IANA time zone; confirm live OS state matches and check `adb logcat -d -s RamsSetup` for zero hidden failures.

## What Is Not Done Yet

- Product wiring: add `RamsSetup` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` during Phase 4 product wiring (keep `RamsSetupRoboApp` and `RamsSetupRoboTests` excluded).
- On-device wiped-data boot verification on OnePlus 15R (`macan`) and Cuttlefish.
