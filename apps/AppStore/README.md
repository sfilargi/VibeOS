# RamsAppStore (`org.vibeos.appstore`)

Native privileged RamsOS App store speaking F-Droid Index v2 JSON (`DECISION-6` Option A),
installed at `/system_ext/priv-app/RamsAppStore/RamsAppStore.apk`.

## What It Is

A quiet counter for installing, updating, controlling reach, and removing user apps from
[f-droid.org](https://f-droid.org/repo/) — no charts, rankings, picks, stars, or telemetry:

- **Signed Index v2 verification (`FDroidSignatureVerifier`, `FDroidIndexV2Parser`, `FDroidHttpClient`):**
  downloads `entry.jar` over HTTPS, verifies the JAR signature against the pinned official F-Droid
  signing certificate (`43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab`), checks
  anti-rollback timestamps, downloads `index-v2.json`, and verifies its SHA-256 before updating the
  local cache. APK downloads verify both SHA-256 and publisher signing certificate before
  committing through `PackageInstaller`.
- **A-to-Z search only:** `Search the store` sits above the `Installed` / `Updates` choice and
  returns exact substring matches ordered strictly by name A to Z. F-Droid `antiFeatures` are
  reported honestly under `Ads and trackers`.
- **"It asks to reach" toggles (`SystemReachController`):** `Internet`, `Ledger`, `Location`,
  `Camera`, `Microphone`, and `People` are shown in plain English before installing, while
  installing, and after installing. Install switches none of them on unless the user toggles them
  on.
  - Runtime permissions use `PackageManager.grantRuntimePermission` / `revokeRuntimePermission`.
  - `Ledger` uses `INotificationManager.setNotificationsEnabledForPackage` plus `POST_NOTIFICATIONS`.
  - `Internet` uses AOSP 17's eBPF per-UID firewall chain
    `ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1`, enforced in the OS before committing to
    Device-Protected SQLite and re-applied on `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`.
    Live state is read directly from `ConnectivityManager.getUidFirewallRule` (no `@SystemApi`
    getter exists in AOSP 17 Connectivity APEX); if reading fails, the failure is logged under
    `RamsAppStoreReach` and the row shows `"Unknown."` without a misleading OFF toggle.
    Enforcement failures are logged and surfaced in the app detail screen without modifying SQLite.
- **Updates & automatic updates (`NightlyUpdateJobService`):** off by default (`"Updates wait here
  until you install them."`). When switched on, schedules a nightly charging + idle + unmetered
  Wi-Fi `JobService` that installs only updates asking for no new reach; any update asking for a
  new reach category always waits for manual confirmation.
- **Unified Delete, Put back, and 2-step Erase (`AppStoreRepository`, `AppStoreDatabaseHelper`):**
  1-step `Delete` force-stops and disables the user app (`COMPONENT_ENABLED_STATE_DISABLED_USER`)
  while keeping its APK and `/data/data/<pkg>` intact; `Put back` re-enables the app and restores
  its saved reach toggles; 2-step `Erase` runs `PackageInstaller.uninstall` permanently.
- **`DECISION-6` clean-image transition:** `preinstall_FDroid` is removed from `devices/macan/device.mk`
  so clean images ship only `RamsAppStore`, while existing Release 18 installs upgrading via OTA
  keep their already-installed user-app `org.fdroid.fdroid` untouched.

## How It Is Built

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsAppStore RamsAppStoreRoboTests
```

Built outputs:
- `out/target/product/macan/system_ext/priv-app/RamsAppStore/RamsAppStore.apk`
- `out/target/product/macan/system_ext/etc/permissions/privapp-permissions-org.vibeos.appstore.xml`

## How To Test

```bash
# Pure-JVM JAR signature, Index v2 parser, permission-delta, and formatting tests:
bash vendor/vibeos/apps/AppStore/tests/run.sh

# Robolectric Native Graphics (12-screen golden match at 1272 x 2800 @ 480 dpi + repository flows):
./vos shell bash vendor/vibeos/apps/AppStore/robotests/run.sh

# Full VibeOS host test suite & offline SELinux policy check:
./vos test
./vos blobs policy-check macan
```

## On-Phone Verification Checklist

- Confirm clean image has `org.vibeos.appstore` in `/system_ext/priv-app/RamsAppStore` and no
  `/product/etc/preinstall/FDroid.preinstall`; confirm OTA from Release 18 keeps existing
  `org.fdroid.fdroid` intact.
- `adb shell dumpsys package org.vibeos.appstore | grep -E 'INSTALL_PACKAGES|DELETE_PACKAGES|NETWORK_SETTINGS|GRANT_RUNTIME_PERMISSIONS'`
- Search `"map"`, open an app, verify all reach toggles default OFF, install, verify Internet is
  blocked in `dumpsys connectivity` (`FIREWALL_CHAIN_OEM_DENY_1`) until switched ON, verify rule
  persists across reboot.
- `adb logcat -d -s RamsAppStoreReach RamsAppStoreRepo` while opening an installed app's detail
  page and toggling `Internet` off/on: verify `getUidFirewallRule` succeeds cleanly (or if denied,
  logs the real exception and renders `"Unknown."` instead of `"It cannot connect."`).
- Delete an installed app, confirm it vanishes from `All apps` and appears under `Deleted`, tap
  `Put back` to verify data & reach toggles survive, then delete and complete 2-step `Erase`.

## What Is Not Done Yet

- Incremental F-Droid Index v2 `diff/<ts>.json` patching (currently fetches verified full
  `index-v2.json` via `entry.jar` SHA-256).
- Custom third-party F-Droid repository URLs (ships pinned strictly to official `f-droid.org/repo`).
- Live on-device testing on OnePlus 15R (`macan`) hardware.
