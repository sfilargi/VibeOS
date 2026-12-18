# RamsOS UI (`vendor/vibeos/ui/`)

Shared RamsOS UI foundations, static Resource Overlays (RROs), host screenshot verification harness, and product wiring (`rams.mk`) for VibeOS.

## Layout

- `rams.mk` — Product makefile inherited by `vendor/vibeos/devices/macan/device.mk`. Sets `ro.vibeos.ui.rams=true` and adds shipped RamsOS overlays, apps (`RamsKeyboard`, `RamsLauncher`), and sysconfig files to `PRODUCT_PACKAGES`.
- `config/` — `sysconfig-vibeos-rams.xml` (`prebuilt_etc` installed to `/system_ext/etc/sysconfig/sysconfig-vibeos-rams.xml`), marking preinstalled RamsOS system packages `stopped="false"` (`org.vibeos.launcher`, `org.vibeos.keyboard` in Phase 2) so AOSP 17's `config_stopSystemPackagesByDefault` does not block them before first launch.
- `design/` — `RamsCompose-defaults` and `RamsDesignSystem` static Compose library (`org.vibeos.rams.design`, `sdk_version: "current"`).
- `overlays/framework-res/` — `VibeOSRamsFrameworkRes` static product RRO (Paper `#F2F2F0` theme, `default_wallpaper.png` 1×1 `#F2F2F0` RGB PNG across `drawable-nodpi` / `drawable-sw600dp-nodpi` / `drawable-sw720dp-nodpi`, AlertDialog styling, `forceDarkAllowed=false`, `-night` parity, priority `980`).
- `overlays/systemui-res/` — `VibeOSRamsSystemUIRes` static product RRO (enables `config_vibeosRamsUiEnabled`, suppresses stock clipboard confirmation chip, disables Monet dynamic wallpaper tinting and wallpaper zoom, sets `lockscreen_behind_scrim_alpha = 0.0` matching stock OnePlus `ScrimState.KEYGUARD` so the lock screen shows undimmed `#F2F2F0` paper white, neutral Paper SystemUI surfaces, never overlays `shade_scrim_background_dark`, priority `980`).
- `ledger/` — `RamsLedgerLib` static library (`org.vibeos.rams.ledger`): People/Machines notification classifier, Direct-Boot-safe RAM counts + CE SQLite persistence, `LedgerNotificationService`, `LedgerCountProvider`, and 5-screen Compose UI wired into `RamsLauncher`.
- `systemui/` — `RamsSystemUILib` static library (`org.vibeos.rams.systemui`): `RamsStatusLine`, `RamsControlsSheet` (with Auto-brightness), `RamsLockscreen` (DECISION-8 single `8 dp` unlit ink UDFPS ring), `RamsBouncer` (PIN/Password/Pattern/SIM PIN/PUK), `RamsVolumeDialog`, and `RamsPowerMenu`. Linked into `SystemUI-core` behind `R.bool.config_vibeosRamsUiEnabled` via `patches/frameworks/base/0055-SystemUI-optional-RamsOS-surfaces-and-keyguard-integ.patch`.
- `overlays/settingsprovider-res/` — `VibeOSRamsSettingsProviderRes` static product RRO (animation scale, haptics on, notification bubbles off, `def_heads_up_enabled` hook, priority `980`; AOSP 17 `SettingsProvider` has no `def_input_method` key, so `InputMethodManagerService` selects `RamsKeyboard` automatically once it overrides `LatinIME`).
- `screenshot/` — Host-only Robolectric Native Graphics screenshot harness (`RamsStorybookCatalog`, `RamsScreenshotRuleLib`, `RamsScreenshotStubApp`, `RamsDesignSystemRoboTests`; never added to `PRODUCT_PACKAGES`).
- `tests/` — Host JVM JUnit 4 tests (`RamsImeDefaultUpgradeTest.java`, `RamsDefaultWallpaperUpgradeTest.java`, `run_upgrade_tests.sh`) compiled directly against `frameworks/base`'s one-time OTA IME and default-wallpaper upgrade decision classes.

## OTA Upgrade Migration

1. **`ROLE_HOME` (native AOSP `RoleService` / `HomeRoleBehavior`):**
   - `RamsLauncher` overrides `Launcher3QuickStep` and `Launcher3` in `vendor/vibeos/apps/Launcher/Android.bp`, so `com.android.launcher3` is completely absent from RamsOS builds and `VibeOSRamsFrameworkRes` points `config_recentsComponentName` at `org.vibeos.launcher/org.vibeos.launcher.recents.RecentsActivity`.
   - On OTA from an image where `com.android.launcher3` held `ROLE_HOME`, `RoleService.onUserStarting()` sees the package-state hash change (`RoleServicePlatformHelperImpl.computePackageStateHash`), `RoleControllerServiceImpl.onGrantDefaultRoles()` purges the absent `com.android.launcher3`, and `HomeRoleBehavior.getFallbackHolderAsUser()` automatically grants `ROLE_HOME` and the `CATEGORY_HOME` preferred activity to `org.vibeos.launcher` (`priority="10"`) with zero user prompt for both user 0 and secondary users while leaving any user-chosen third-party launcher untouched. The legacy `RamsHomeRoleUpgradeService` (W-22) has been removed.

2. **Default IME (`RamsImeDefaultUpgrade` in `SettingsProvider.UpgradeController`):**
   - On OTA where `RamsKeyboard` (`overrides: ["LatinIME"]`) removes `LatinIME`, AOSP 17 `InputMethodManagerService` resets `default_input_method` automatically only when `LatinIME` was the sole enabled IME (and only persists after unlock). If a user also had another non-auxiliary IME enabled in `enabled_input_methods`, `IMMS.postInputMethodSettingUpdatedLocked()` skips `reenableImesLocked()` and falls back to the other IME without ever enabling `RamsKeyboard`; locked secondary users also keep the stale `LatinIME` setting on disk until unlock.
   - `SettingsProvider.UpgradeController.maybeUpgradeRamsDefaultImeLocked()` runs for every alive user (owner, secondary users, work profiles, private spaces) before `InputMethodManagerService` starts. When `vibeos_rams_ime_upgrade_v1` is not `"1"`, `com.android.inputmethod.latin` is absent, `org.vibeos.keyboard` is installed, and `default_input_method` is `com.android.inputmethod.latin/.LatinIME`, it switches `default_input_method` to `org.vibeos.keyboard/.RamsImeService`, replaces the stale `LatinIME` entry in `enabled_input_methods` with `org.vibeos.keyboard/.RamsImeService` (preserving any other enabled IMEs), resets `selected_input_method_subtype` to `-1`, and records `vibeos_rams_ime_upgrade_v1=1`. Users with a third-party default IME or clean boots are left untouched and marked done.

3. **Default Paper-White Wallpaper & Color Refresh (`RamsDefaultWallpaperUpgrade` in `WallpaperManagerService`):**
   - `VibeOSRamsFrameworkRes` sets the system and lock default wallpaper to plain RamsOS Paper white (`#F2F2F0`, 69-byte 1×1 RGB PNG). No wallpaper picker is shipped (`removed-apps.txt:9-13`).
   - On OTA from Release 24 where no user or app ever set a wallpaper, `ImageWallpaper` automatically decodes the new `#F2F2F0` default bitmap, but `/data/system/users/<uId>/wallpaper_info.xml` still holds cached `primaryColors` from Release 24's dark AOSP default wallpaper (and `WallpaperManagerService.systemReady()` returns early from `clearWallpaperLocked()` because `mCurrentUserId == USER_NULL`). Without clearing those stale colors, `attachEngine()` skips `requestWallpaperColors()` and Home/Lockscreen would draw white text on paper white.
   - `WallpaperManagerService.switchUser()` runs `RamsDefaultWallpaperUpgrade` (gated on `ro.vibeos.ui.rams=true`, per-user marker `vibeos_rams_default_wallpaper_upgrade_v1=1`, matching AOSP `WallpaperUpdateReceiver.isUserSetWallpaper()`): if no custom system/lock image file or live wallpaper is set, it deletes cached default crops, clears stale `primaryColors` so `ImageWallpaper` recomputes `HINT_SUPPORTS_DARK_TEXT = true`, and records the marker. Any wallpaper set by the user or an app is preserved untouched.

## How it is built

Build Phase 1–2 modules or the full `macan` product image inside `./vos` with the build lock:

```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsDesignSystem VibeOSRamsFrameworkRes VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes RamsKeyboard \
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
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell ime list -s
adb shell pm list packages | grep -E 'launcher3|latin|vibeos\.(launcher|keyboard)'
adb shell cmd uimode night yes
```

Expected: `ro.vibeos.ui.rams` is `true`; all three `org.vibeos.overlay.rams.*` base overlays are `[x]` enabled; `com.android.launcher3` and `LatinIME` are absent; `ROLE_HOME` is `org.vibeos.launcher`; `default_input_method` is `org.vibeos.keyboard/.RamsImeService`; SystemUI `LauncherProxyService` binds `org.vibeos.launcher/.quickstep.RamsTouchInteractionService`; both Lockscreen and Home render transparently over the plain paper-white (`#F2F2F0`) default system wallpaper with dark text and dark system bar icons (and zero paper flash on boot), bottom swipe-up gesture returns smoothly to Home over the wallpaper, and swipe-up-and-hold opens Recents over the wallpaper scrim.

On a device upgraded via OTA, additionally verify the per-user defaults:

```sh
adb shell settings get secure vibeos_rams_ime_upgrade_v1
adb shell settings get secure vibeos_rams_default_wallpaper_upgrade_v1
adb shell dumpsys wallpaper
adb shell dumpsys window windows | grep -A8 NotificationShade
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell settings get secure enabled_input_methods

# Expected: vibeos_rams_ime_upgrade_v1 is "1", vibeos_rams_default_wallpaper_upgrade_v1 is "1",
# dumpsys wallpaper shows ImageWallpaper with primaryColors carrying HINT_SUPPORTS_DARK_TEXT (h: 1 or 5),
# NotificationShade carries SHOW_WALLPAPER while locked, ROLE_HOME is "org.vibeos.launcher",
# default_input_method is "org.vibeos.keyboard/.RamsImeService",
# enabled_input_methods contains "org.vibeos.keyboard/.RamsImeService" (no com.android.inputmethod.latin/.LatinIME).
```

## What is not done yet

- **On-device Release 19 verification on `macan`:** Direct Boot BFU PIN/password unlock into FBE CE decryption, 5-try 30-second hardware lockout surviving reboot, silent ultrasonic UDFPS unlock with single `8 dp` unlit ring, secure camera occlusion (`Scenes.Occluded`), live `StatusLine` / `Controls` / `Ledger` / Volume / Power checks, and Four-Places Home + Place pages + shelved `All apps` + Phase 4–6 apps on OTA from Release 18.
- **Deferred surfaces (`DECISION-2`, Rule 7):** `Watch`, `Read`, and `Machine` remain hidden until their storybooks and base-station agent protocol are defined.
- **Browser (`DECISION-5` Option A):** `VibeOSBrowser` RamsOS UI chrome lives in the out-of-tree `dev1:/scratch/idium` Chromium fork.
- Inclusion in non-`macan` products (`common.mk`) once `macan` on-device validation is complete.
