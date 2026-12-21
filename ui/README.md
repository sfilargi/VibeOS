# VibeOS UI (`vendor/vibeos/ui/`)

Shared VibeOS UI foundations, static Resource Overlays (RROs), host screenshot verification harness, and product wiring (`vibe.mk`) for VibeOS.

## Layout

- `vibe.mk` — Product makefile inherited by `vendor/vibeos/devices/macan/device.mk`. Sets `ro.vibeos.ui.vibe=true` and adds shipped VibeOS overlays, apps (`VibeKeyboard`, `VibeLauncher`), and sysconfig files to `PRODUCT_PACKAGES`.
- `config/` — `sysconfig-vibeos-vibe.xml` (`prebuilt_etc` installed to `/system_ext/etc/sysconfig/sysconfig-vibeos-vibe.xml`), marking preinstalled VibeOS system packages `stopped="false"` (`org.vibeos.launcher`, `org.vibeos.keyboard` in Phase 2) so AOSP 17's `config_stopSystemPackagesByDefault` does not block them before first launch.
- `design/` — `VibeCompose-defaults` and `VibeDesignSystem` static Compose library (`org.vibeos.design`, `sdk_version: "current"`).
- `overlays/framework-res/` — `VibeOSFrameworkRes` static product RRO (Paper `#F2F2F0` theme, `default_wallpaper.png` 1×1 `#F2F2F0` RGB PNG across `drawable-nodpi` / `drawable-sw600dp-nodpi` / `drawable-sw720dp-nodpi`, AlertDialog styling, `forceDarkAllowed=false`, `-night` parity, priority `980`).
- `overlays/systemui-res/` — `VibeOSSystemUIRes` static product RRO (enables `config_vibeosVibeUiEnabled`, Dual Shade 50/50 split matching stock OxygenOS, v5 `24 dp` notification card geometry, suppresses stock clipboard confirmation chip, disables Monet dynamic wallpaper tinting and wallpaper zoom, VibeOS v5 dark palette, priority `980`).
- `systemui/` — `VibeSystemUILib` static library (`org.vibeos.systemui`): `VibeStatusLine` (50/50 top-edge split), `VibeNotificationsShadeHeader`/`Footer`/`Style` (Dual Shade left half over AOSP's real `NotificationStackScrollLayout`), `VibeControlsSheet` (Dual Shade right half Control center), `VibeLockscreen` (real `ActiveNotificationsInteractor` counts + lockscreen stack above UDFPS), `VibeBouncer` (PIN/Password/Pattern/SIM PIN/PUK), `VibeVolumeDialog`, and `VibePowerMenu`. Linked into `SystemUI-core` behind `R.bool.config_vibeosVibeUiEnabled`.
- `overlays/settingsprovider-res/` — `VibeOSSettingsProviderRes` static product RRO (animation scale, haptics on, notification bubbles off, `def_heads_up_enabled = 1`, priority `980`).
- `screenshot/` — Host-only Robolectric Native Graphics screenshot harness (`VibeStorybookCatalog`, `VibeScreenshotRuleLib`, `VibeScreenshotStubApp`, `VibeDesignSystemRoboTests`; never added to `PRODUCT_PACKAGES`).
- `tests/` — Host JVM JUnit 4 tests (`VibeImeDefaultUpgradeTest.java`, `VibeDefaultWallpaperUpgradeTest.java`, `run_upgrade_tests.sh`) compiled directly against `frameworks/base`'s one-time OTA IME and default-wallpaper upgrade decision classes.

## OTA Upgrade Migration

1. **`ROLE_HOME` (native AOSP `RoleService` / `HomeRoleBehavior`):**
   - `VibeLauncher` overrides `Launcher3QuickStep` and `Launcher3` in `vendor/vibeos/apps/Launcher/Android.bp`, so `com.android.launcher3` is completely absent from VibeOS builds and `VibeOSFrameworkRes` points `config_recentsComponentName` at `org.vibeos.launcher/org.vibeos.launcher.recents.RecentsActivity`.
   - On OTA from an image where `com.android.launcher3` held `ROLE_HOME`, `RoleService.onUserStarting()` sees the package-state hash change (`RoleServicePlatformHelperImpl.computePackageStateHash`), `RoleControllerServiceImpl.onGrantDefaultRoles()` purges the absent `com.android.launcher3`, and `HomeRoleBehavior.getFallbackHolderAsUser()` automatically grants `ROLE_HOME` and the `CATEGORY_HOME` preferred activity to `org.vibeos.launcher` (`priority="10"`) with zero user prompt for both user 0 and secondary users while leaving any user-chosen third-party launcher untouched. The legacy `VibeHomeRoleUpgradeService` (W-22) has been removed.

2. **Default IME (`VibeImeDefaultUpgrade` in `SettingsProvider.UpgradeController`):**
   - On OTA where `VibeKeyboard` (`overrides: ["LatinIME"]`) removes `LatinIME`, AOSP 17 `InputMethodManagerService` resets `default_input_method` automatically only when `LatinIME` was the sole enabled IME (and only persists after unlock). If a user also had another non-auxiliary IME enabled in `enabled_input_methods`, `IMMS.postInputMethodSettingUpdatedLocked()` skips `reenableImesLocked()` and falls back to the other IME without ever enabling `VibeKeyboard`; locked secondary users also keep the stale `LatinIME` setting on disk until unlock.
   - `SettingsProvider.UpgradeController.maybeUpgradeVibeDefaultImeLocked()` runs for every alive user (owner, secondary users, work profiles, private spaces) before `InputMethodManagerService` starts. When `vibeos_vibe_ime_upgrade_v2` is not `"1"`, `com.android.inputmethod.latin` is absent, `org.vibeos.keyboard` is installed, and `default_input_method` is `com.android.inputmethod.latin/.LatinIME`, it switches `default_input_method` to `org.vibeos.keyboard/.VibeImeService`, replaces the stale `LatinIME` entry in `enabled_input_methods` with `org.vibeos.keyboard/.VibeImeService` (preserving any other enabled IMEs), resets `selected_input_method_subtype` to `-1`, and records `vibeos_vibe_ime_upgrade_v2=1`. Users with a third-party default IME or clean boots are left untouched and marked done.

3. **Default Paper-White Wallpaper & Color Refresh (`VibeDefaultWallpaperUpgrade` in `WallpaperManagerService`):**
   - `VibeOSFrameworkRes` sets the system and lock default wallpaper to plain VibeOS Paper white (`#F2F2F0`, 69-byte 1×1 RGB PNG). No wallpaper picker is shipped (`removed-apps.txt:9-13`).
   - On OTA from Release 24 where no user or app ever set a wallpaper, `ImageWallpaper` automatically decodes the new `#F2F2F0` default bitmap, but `/data/system/users/<uId>/wallpaper_info.xml` still holds cached `primaryColors` from Release 24's dark AOSP default wallpaper (and `WallpaperManagerService.systemReady()` returns early from `clearWallpaperLocked()` because `mCurrentUserId == USER_NULL`). Without clearing those stale colors, `attachEngine()` skips `requestWallpaperColors()` and Home/Lockscreen would draw white text on paper white.
   - `WallpaperManagerService.switchUser()` runs `VibeDefaultWallpaperUpgrade` (gated on `ro.vibeos.ui.vibe=true`, per-user marker `vibeos_vibe_default_wallpaper_id` = SHA-256 of the raw default wallpaper, matching AOSP `WallpaperUpdateReceiver`): whenever the default image differs from the recorded one and no custom system/lock image file or live wallpaper is set, it deletes cached default crops, clears stale `primaryColors` so `ImageWallpaper` recomputes its colour hints for the new default, and records the new id. Any wallpaper set by the user or an app is preserved untouched.

## How it is built

Build Phase 1–2 modules or the full `macan` product image inside `./vos` with the build lock:

```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build VibeDesignSystem VibeOSFrameworkRes VibeOSSystemUIRes \
    VibeOSSettingsProviderRes VibeKeyboard \
    VibeLauncher sysconfig-vibeos-vibe.xml

flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build droid
```

Run host tests and SELinux policy verification:

```sh
./vos test
./vos blobs policy-check macan
```

## How to use it

`vendor/vibeos/devices/macan/device.mk` includes `vendor/vibeos/ui/vibe.mk` with:

```makefile
$(call inherit-product, vendor/vibeos/ui/vibe.mk)
```

On a booted device, verify Phase 1 and Phase 2 wiring with:

```sh
adb shell getprop ro.vibeos.ui.vibe
adb shell cmd overlay list android
adb shell cmd overlay list com.android.systemui
adb shell cmd overlay list com.android.providers.settings
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell ime list -s
adb shell pm list packages | grep -E 'launcher3|latin|vibeos\.(launcher|keyboard)'
adb shell cmd uimode night yes
```

Expected: `ro.vibeos.ui.vibe` is `true`; all three `org.vibeos.overlay.*` base overlays are `[x]` enabled; `com.android.launcher3` and `LatinIME` are absent; `ROLE_HOME` is `org.vibeos.launcher`; `default_input_method` is `org.vibeos.keyboard/.VibeImeService`; SystemUI `LauncherProxyService` binds `org.vibeos.launcher/.quickstep.VibeTouchInteractionService`; both Lockscreen and Home render transparently over the plain paper-white (`#F2F2F0`) default system wallpaper with dark text and dark system bar icons (and zero paper flash on boot), bottom swipe-up gesture returns smoothly to Home over the wallpaper, and swipe-up-and-hold opens Recents over the wallpaper scrim.

On a device upgraded via OTA, additionally verify the per-user defaults:

```sh
adb shell settings get secure vibeos_vibe_ime_upgrade_v2
adb shell settings get secure vibeos_vibe_default_wallpaper_id
adb shell dumpsys wallpaper
adb shell dumpsys window windows | grep -A8 NotificationShade
adb shell cmd role get-role-holders android.app.role.HOME
adb shell settings get secure default_input_method
adb shell settings get secure enabled_input_methods

# Expected: vibeos_vibe_ime_upgrade_v2 is "1", vibeos_vibe_default_wallpaper_id is the 64-hex SHA-256 of the default wallpaper,
# dumpsys wallpaper shows ImageWallpaper with primaryColors matching the current default (v5 black: no HINT_SUPPORTS_DARK_TEXT),
# NotificationShade carries SHOW_WALLPAPER while locked, ROLE_HOME is "org.vibeos.launcher",
# default_input_method is "org.vibeos.keyboard/.VibeImeService",
# enabled_input_methods contains "org.vibeos.keyboard/.VibeImeService" (no com.android.inputmethod.latin/.LatinIME).
```

## What is not done yet

- **On-device Release 19 verification on `macan`:** Direct Boot BFU PIN/password unlock into FBE CE decryption, 5-try 30-second hardware lockout surviving reboot, silent ultrasonic UDFPS unlock with single `8 dp` unlit ring, secure camera occlusion (`Scenes.Occluded`), live `StatusLine` / `Controls` / `Ledger` / Volume / Power checks, and Four-Places Home + Place pages + shelved `All apps` + Phase 4–6 apps on OTA from Release 18.
- **Deferred surfaces (`DECISION-2`, Rule 7):** `Watch`, `Read`, and `Machine` remain hidden until their storybooks and base-station agent protocol are defined.
- **Browser (`DECISION-5` Option A):** `VibeOSBrowser` VibeOS UI chrome lives in the out-of-tree `dev1:/scratch/idium` Chromium fork.
- Inclusion in non-`macan` products (`common.mk`) once `macan` on-device validation is complete.
