# RamsOS UI (`vendor/vibeos/ui/`)

Shared RamsOS UI foundations, static Resource Overlays (RROs), host screenshot verification harness, and product wiring (`rams.mk`) for VibeOS.

## Layout

- `rams.mk` — Product makefile inherited by `vendor/vibeos/devices/macan/device.mk`. Sets `ro.vibeos.ui.rams=true` and adds shipped RamsOS overlays, apps (`RamsKeyboard`, `RamsLauncher`), and sysconfig files to `PRODUCT_PACKAGES`.
- `config/` — `sysconfig-vibeos-rams.xml` (`prebuilt_etc` installed to `/system_ext/etc/sysconfig/sysconfig-vibeos-rams.xml`), marking preinstalled RamsOS system packages `stopped="false"` (`org.vibeos.launcher`, `org.vibeos.keyboard` in Phase 2) so AOSP 17's `config_stopSystemPackagesByDefault` does not block them before first launch.
- `design/` — `RamsCompose-defaults` and `RamsDesignSystem` static Compose library (`org.vibeos.rams.design`, `sdk_version: "current"`).
- `overlays/framework-res/` — `VibeOSRamsFrameworkRes` static product RRO (Paper `#F2F2F0` theme, AlertDialog styling, `forceDarkAllowed=false`, `-night` parity, priority `980`).
- `overlays/systemui-res/` — `VibeOSRamsSystemUIRes` static product RRO (enables `config_vibeosRamsUiEnabled`, suppresses stock clipboard confirmation chip, disables Monet dynamic wallpaper tinting and wallpaper zoom, neutral Paper SystemUI surfaces, never overlays `shade_scrim_background_dark`, priority `980`).
- `ledger/` — `RamsLedgerLib` static library (`org.vibeos.rams.ledger`): People/Machines notification classifier, Direct-Boot-safe RAM counts + CE SQLite persistence, `LedgerNotificationService`, `LedgerCountProvider`, and 5-screen Compose UI wired into `RamsLauncher`.
- `systemui/` — `RamsSystemUILib` static library (`org.vibeos.rams.systemui`): `RamsStatusLine`, `RamsControlsSheet` (with Auto-brightness), `RamsLockscreen` (DECISION-8 single `8 dp` unlit ink UDFPS ring), `RamsBouncer` (PIN/Password/Pattern/SIM PIN/PUK), `RamsVolumeDialog`, and `RamsPowerMenu`. Linked into `SystemUI-core` behind `R.bool.config_vibeosRamsUiEnabled` via `patches/frameworks/base/0055-SystemUI-optional-RamsOS-surfaces-and-keyguard-integ.patch`.
- `overlays/settingsprovider-res/` — `VibeOSRamsSettingsProviderRes` static product RRO (animation scale, haptics on, notification bubbles off, `def_heads_up_enabled` hook, priority `980`; AOSP 17 `SettingsProvider` has no `def_input_method` key, so `InputMethodManagerService` selects `RamsKeyboard` automatically once it overrides `LatinIME`).
- `overlays/launcher3-res/` — `VibeOSRamsLauncher3Res` static product RRO (enables headless QuickStep mode and Paper `#F2F2F0` Recents styling on `com.android.launcher3`, priority `980`).
- `screenshot/` — Host-only Robolectric Native Graphics screenshot harness (`RamsStorybookCatalog`, `RamsScreenshotRuleLib`, `RamsScreenshotStubApp`, `RamsDesignSystemRoboTests`; never added to `PRODUCT_PACKAGES`).
- `tests/` — Host JVM JUnit 4 tests (`RamsHomeRoleUpgradeTest.java`, `RamsImeDefaultUpgradeTest.java`, `run_upgrade_tests.sh`) compiled directly against `frameworks/base`'s one-time OTA upgrade decision classes.

## OTA Upgrade Migration (Release 17 → Release 18)

Both migrations are gated behind `ro.vibeos.ui.rams=true` (set in `rams.mk`, default `false` in AOSP so non-RamsOS products are unaffected) and implemented in `vendor/vibeos/patches/frameworks/base/0049-SystemServer-SettingsProvider-optional-one-time-Rams.patch` without bumping AOSP `SETTINGS_VERSION`:

1. **`ROLE_HOME` (`RamsHomeRoleUpgradeService` / `RamsHomeRoleUpgrade`):**
   - On OTA from Release 17, `com.android.launcher3` already holds `android.app.role.HOME`. Because headless `Launcher3QuickStep` keeps its `CATEGORY_HOME` filter (at priority `-500` for `OverviewComponentObserver`), `RoleControllerServiceImpl.onGrantDefaultRoles()` keeps `com.android.launcher3` as the holder instead of invoking `HomeRoleBehavior.getFallbackHolderAsUser()`.
   - `RamsHomeRoleUpgradeService` is registered in `SystemServer` immediately after `RoleService` (only when `ro.vibeos.ui.rams=true`), so its `onUserStarting()` runs synchronously right after `RoleService.onUserStarting()` (`maybeGrantDefaultRolesSync`) and before `ActivityManagerService` launches the home activity.
   - If the per-user Secure marker `vibeos_rams_home_upgrade_v1` is not `"1"`, `ROLE_HOME` is available for that user (skipping work/private profiles), `org.vibeos.launcher` is installed and enabled, and the sole current `ROLE_HOME` holder is exactly `com.android.launcher3`, it promotes `org.vibeos.launcher` via `RoleManager.addRoleHolderAsUser(..., MANAGE_HOLDERS_FLAG_DONT_KILL_APP, ...)`.
   - On success (or when the user already holds `org.vibeos.launcher` or a third-party launcher), it writes `Settings.Secure.vibeos_rams_home_upgrade_v1=1` for that user so it never runs again and never overrides a third-party launcher or a user who later switches back to `Launcher3`. On transient failure/timeout, the marker is not written so the next boot retries cleanly.

2. **Default IME (`RamsImeDefaultUpgrade` in `SettingsProvider.UpgradeController`):**
   - On OTA where `RamsKeyboard` (`overrides: ["LatinIME"]`) removes `LatinIME`, AOSP 17 `InputMethodManagerService` resets `default_input_method` automatically only when `LatinIME` was the sole enabled IME (and only persists after unlock). If a user also had another non-auxiliary IME enabled in `enabled_input_methods`, `IMMS.postInputMethodSettingUpdatedLocked()` skips `reenableImesLocked()` and falls back to the other IME without ever enabling `RamsKeyboard`; locked secondary users also keep the stale `LatinIME` setting on disk until unlock.
   - `SettingsProvider.UpgradeController.maybeUpgradeRamsDefaultImeLocked()` runs for every alive user (owner, secondary users, work profiles, private spaces) before `InputMethodManagerService` starts. When `vibeos_rams_ime_upgrade_v1` is not `"1"`, `com.android.inputmethod.latin` is absent, `org.vibeos.keyboard` is installed, and `default_input_method` is `com.android.inputmethod.latin/.LatinIME`, it switches `default_input_method` to `org.vibeos.keyboard/.RamsImeService`, replaces the stale `LatinIME` entry in `enabled_input_methods` with `org.vibeos.keyboard/.RamsImeService` (preserving any other enabled IMEs), resets `selected_input_method_subtype` to `-1`, and records `vibeos_rams_ime_upgrade_v1=1`. Users with a third-party default IME or clean boots are left untouched and marked done.

## How it is built

Build Phase 1–2 modules or the full `macan` product image inside `./vos` with the build lock:

```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsDesignSystem VibeOSRamsFrameworkRes VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes VibeOSRamsLauncher3Res RamsKeyboard \
    RamsLauncher sysconfig-vibeos-rams.xml

flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build droid
```

Run host tests and SELinux policy verification:

```sh
./vos test
./vos blobs policy-check macan
```

## How to use it

`vendor/vibeos/devices/macan/device.mk` includes `vendor/vibeos/ui/rams.mk` with:

```makefile
$(call inherit-product, vendor/vibeos/ui/rams.mk)
```

On a booted device, verify Phase 1 and Phase 2 wiring with:

```sh
adb shell getprop ro.vibeos.ui.rams
adb shell cmd overlay list android
adb shell cmd overlay list com.android.systemui
adb shell cmd overlay list com.android.providers.settings
adb shell cmd overlay list com.android.launcher3
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell ime list -s
adb shell pm list packages | grep -E 'latin|vibeos\.(launcher|keyboard)'
adb shell cmd uimode night yes
```

Expected: `ro.vibeos.ui.rams` is `true`; all four `org.vibeos.overlay.rams.*` overlays are `[x]` enabled; `ROLE_HOME` is `org.vibeos.launcher`; `default_input_method` is `org.vibeos.keyboard/.RamsImeService` with `LatinIME` absent; bottom swipe-up gesture returns to `RamsLauncher` and swipe-up-and-hold opens Paper-styled Recents; copying text no longer spawns the stock bottom-left clipboard chip; toggling dark mode leaves system dialogs and `DeviceDefault` surfaces `#F2F2F0` Paper.

On a device upgraded via OTA from Release 17 → Release 18, additionally verify the one-time per-user migrations:

```sh
# 1. Confirm markers and migrated defaults for owner (user 0) and any secondary user (--user <id>):
adb shell settings get secure vibeos_rams_home_upgrade_v1
adb shell settings get secure vibeos_rams_ime_upgrade_v1
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell settings get secure enabled_input_methods

# Expected: both markers are "1", ROLE_HOME is "org.vibeos.launcher",
# default_input_method is "org.vibeos.keyboard/.RamsImeService",
# enabled_input_methods contains "org.vibeos.keyboard/.RamsImeService" (no com.android.inputmethod.latin/.LatinIME).

# 2. Confirm a user who manually switches back to Launcher3 is never overridden after reboot:
adb shell cmd role add-role-holder android.app.role.HOME com.android.launcher3
adb reboot
# After reboot:
adb shell cmd role get-role-holders android.app.role.HOME
# Expected: "com.android.launcher3" (marker=1 prevented re-migration).
# Restore RamsLauncher:
adb shell cmd role add-role-holder android.app.role.HOME org.vibeos.launcher
```

## What is not done yet

- **On-device Release 19 verification on `macan`:** Direct Boot BFU PIN/password unlock into FBE CE decryption, 5-try 30-second hardware lockout surviving reboot, silent ultrasonic UDFPS unlock with single `8 dp` unlit ring, secure camera occlusion (`Scenes.Occluded`), live `StatusLine` / `Controls` / `Ledger` / Volume / Power checks, and Four-Places Home + Place pages + shelved `All apps` + Phase 4–6 apps on OTA from Release 18.
- **Deferred surfaces (`DECISION-2`, Rule 7):** `Watch`, `Read`, and `Machine` remain hidden until their storybooks and base-station agent protocol are defined.
- **Browser (`DECISION-5` Option A):** `VibeOSBrowser` RamsOS UI chrome lives in the out-of-tree `dev1:/scratch/idium` Chromium fork.
- Inclusion in non-`macan` products (`common.mk`) once `macan` on-device validation is complete.
