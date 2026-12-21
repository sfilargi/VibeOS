# RamsAppStore (`org.vibeos.appstore`)

Native privileged VibeOS App store speaking F-Droid Index v2 JSON (`DECISION-6` Option A),
styled in the **VibeOS v5** design system (`RamsDesignSystem`, `com.vibeos.ui.*`, `@style/Theme.VibeOS`,
Inter 4.1, zero Material), installed at `/system_ext/priv-app/RamsAppStore/RamsAppStore.apk`.

## What Changed in VibeOS v5

- Replaced all legacy RamsOS Paper/Ink composables (`org.vibeos.rams.design.*`) and
  `@style/Theme.RamsOS` with `VibeTheme`, `@style/Theme.VibeOS`, and `com.vibeos.ui.*`
  components (pure OLED black `#000000`, cream `#F4ECDB` ink and 1.5 dp snapped outlines,
  orange `#F26B1F` live accent, Inter 4.1 ExtraLight/Light).
- Restyled all 12 AppStore screens following the closest v5 mockup patterns (AppStore has no
  dedicated HTML mockup in the v5 handover):
  - **Installed / Installed Empty (`AppStoreInstalled`, `AppStoreInstalledEmpty`):** `SetMain`
    header + 52 dp outlined search pill, `PhoneTabsParts` floating bottom `SegmentedTabs`
    (`Installed` / `Updates`), `MsgList`/`MsgSearch`-style 76 dp `ListRow` with 44 dp
    `InitialBadge`, orange `AccentDot` on apps with waiting updates, and `IconBadge(Trash)`
    for `Deleted`.
  - **Updates / No Updates (`AppStoreUpdates`, `AppStoreUpdatesNone`):** Same root header,
    search pill, and bottom `SegmentedTabs`; multi-line-safe `VibeSwitch` row (`IconBadge(Refresh)`)
    for `Automatic updates`; `Ready` rows with orange `AccentDot` on updates asking for new reach;
    `MailRead`-style inline filled `PillButton("Update all")` + `SettingsBParts`-style footnote.
  - **Search / No Results (`AppStoreSearch`, `AppStoreNoResults`):** `PhoneSearch`/`MsgSearch`
    104 dp search header with back button and 48 dp outlined `VibeTextField` pill + clear button,
    strictly A-to-Z F-Droid results, and quiet empty/unmatched states.
  - **App Detail / Installing / Installed (`AppStoreApp`, `AppStoreInstalling`, `AppStoreAppInstalled`):**
    `PhoneContactDetails`/`CalEvent` untitled back header and hero block (64 dp `InitialBadge` +
    30 sp ExtraLight title + tabular status line), `FilesHome`-style 16 dp orange progress bar
    while installing, `IconBadge` reach toggles (`Globe`, `Bell`, `MapPin`, `Camera`, `Mic`, `Users`),
    `SetAbout`-style `Made by` and `Ads and trackers` fact rows, and `BottomFloating` action pills
    (`Install` / `Stop` / `Delete` / `Update`).
  - **Deleted / Deleted App / Erase (`AppStoreDeleted`, `AppStoreDeletedApp`, `AppStoreErase`):**
    `SetApps`/`MsgDetails` `titleMedium` sub-screen headers, reversible trash list with
    `IconBadge(Trash)` step-1 `Erase deleted apps`, read-only kept facts with `Put back` pill
    (`RotateCcw`), and step-2 plain-English `Erase` confirmation pill.
- Updated `AppStoreScreenshotTest` to capture all 12 screens via `RamsScreenshotRule.captureV5Screen`
  at `1272 x 2800 px` @ `480 dpi` (DPR 3) and removed the legacy `RamsStorybookCatalog` dependency.
- Updated user-facing footnote copy from `"RamsOS"` to `"VibeOS"`.

## Deviations from Mockups

- There are no v5 HTML mockups for AppStore; every screen follows the closest v5 mockup patterns
  above while preserving 100% of real F-Droid Index v2, reach-control, nightly-update, and
  Delete/Put-back/Erase behaviour.
- Multi-line plain-English permission sentences (`It asks to reach`) and `Automatic updates`
  descriptions use wrapping supporting text inside `heightIn(min = 76.dp)` switch rows rather than
  single-line ellipsis `SwitchRow`, so privacy and reach explanations are never truncated.
- List-heavy screens (`Installed`, `Updates`, `Search`) use a `LazyColumn` with identical
  `ListScreen` geometry (`24 dp` page margins, `120 dp` top inset, `140 dp` / `48 dp` bottom inset)
  so searching the full ~4,000-app F-Droid catalog stays responsive.

## What It Does (Unchanged Behaviour)

A quiet counter for installing, updating, controlling reach, and removing user apps from two
pinned F-Droid Index v2 repositories (**StavStore** at `https://apk.lan.stavros.fi/fdroid/repo`,
higher priority, VPN-only; and **F-Droid** at `https://f-droid.org/repo`) — no charts, rankings,
picks, stars, or telemetry:

- **Signed Index v2 verification (`FDroidSignatureVerifier`, `FDroidIndexV2Parser`, `FDroidHttpClient`, `StoreCatalogMerger`):**
  fetches and verifies each repository independently with per-repo cache subdirectories and
  per-repo anti-rollback timestamps (`AppStoreDatabaseHelper` DB v2 `repo_meta`, migrating the v1
  F-Droid timestamp on upgrade). Each repo's `entry.jar` is verified against its pinned signing
  certificate (`StavStore`: `2f9c44a8...f47225b4`; `F-Droid`: `43238d51...9ccab`), `index-v2.json`
  is verified against `entry.json`'s SHA-256, and APK downloads verify both SHA-256 and publisher
  signing certificate before committing through `PackageInstaller`.
- **Multi-repo merge & preferred repository (`StoreCatalogMerger`, modeled on `f-droid/fdroidclient`
  `Repository` weight / `AppPrefs` / `UpdateChecker`):** every package remembers its source repo.
  Not-installed overlapping packages show the higher-priority repo (`StavStore`); installed apps
  only accept updates from a repo whose version signer matches the installed APK (higher priority
  if both match; no update + plain-English notice on the detail screen if none matches). One
  unreachable repo (e.g. StavStore away from VPN) never hides the other and shows a plain-word
  error (`"StavStore not reachable. It needs the VPN."`). Detail screens name the source
  (`"From StavStore"` / `"From F-Droid"`).
- **A-to-Z search only:** `Search the store` sits above the `Installed` / `Updates` tabs and
  returns exact substring matches ordered strictly by name A to Z. F-Droid `antiFeatures` are
  reported honestly under `Ads and trackers`.
- **"It asks to reach" toggles (`SystemReachController`):** `Internet`, `Notifications`, `Location`,
  `Camera`, `Microphone`, and `People` are shown in plain English before installing, while
  installing, and after installing. Install switches none of them on unless the user toggles them
  on.
  - Runtime permissions use `PackageManager.grantRuntimePermission` / `revokeRuntimePermission`.
  - `Notifications` uses `INotificationManager.setNotificationsEnabledForPackage` plus `POST_NOTIFICATIONS` (with backward-compatible SQLite decoding for pre-release-30 rows).
  - `Internet` uses AOSP 17's eBPF per-UID firewall chain
    `ConnectivityManager.FIREWALL_CHAIN_OEM_DENY_1`, enforced in the OS before committing to
    Device-Protected SQLite and re-applied on `LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`.
    Live state is read directly from `ConnectivityManager.getUidFirewallRule`; if reading fails,
    the failure is logged under `RamsAppStoreReach` and the row shows `"Unknown."` without a
    misleading OFF toggle.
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

# Robolectric Native Graphics (12-screen VibeOS v5 captures at 1272 x 2800 @ 480 dpi + repository flows):
./vos shell bash vendor/vibeos/apps/AppStore/robotests/run.sh

# Full VibeOS host test suite & offline SELinux policy check:
./vos test
./vos blobs policy-check macan
```

## On-Phone Verification Checklist

- Confirm cold start opens directly on pure OLED black (`#000000`, `@style/Theme.VibeOS`) with
  cream outlines, orange live accents, Inter 4.1 typography, and dark status/nav bar contrast
  (no RamsOS paper `#F2F2F0` flash).
- Confirm clean image has `org.vibeos.appstore` in `/system_ext/priv-app/RamsAppStore` and no
  `/product/etc/preinstall/FDroid.preinstall`; confirm OTA from Release 18 keeps existing
  `org.fdroid.fdroid` intact.
- `adb shell dumpsys package org.vibeos.appstore | grep -E 'INSTALL_PACKAGES|DELETE_PACKAGES|NETWORK_SETTINGS|GRANT_RUNTIME_PERMISSIONS'`
- Tap `Search the store`, verify IME opens with `imePadding` so results remain scrollable above the
  keyboard, search `"map"`, open an app, verify all reach toggles default OFF, tap `Install`,
  verify the orange download progress bar animates smoothly and `Internet` is blocked in
  `dumpsys connectivity` (`FIREWALL_CHAIN_OEM_DENY_1`) until switched ON, and verify the rule
  persists across reboot.
- `adb logcat -d -s RamsAppStoreReach RamsAppStoreRepo` while opening an installed app's detail
  page and toggling `Internet` off/on: verify `getUidFirewallRule` succeeds cleanly (or if denied,
  logs the real exception and renders `"Unknown."` instead of `"It cannot connect."`).
- Delete an installed app, confirm it vanishes from `Installed` and appears under `Deleted`, tap
  `Put back` to verify data & reach toggles survive, then delete and complete 2-step `Erase`.
- **Pinned `"Search the store"` bar (`AppStoreInstalled` & `AppStoreUpdates`, owner 2026-12-19):**
  Moved `SearchEntryPill` out of the scrolling `LazyColumn` into shared `PinnedHeaderScaffold`
  (`FloatingSearchPill`, `16 dp` below the `"App store"` title row, single opaque block with one
  halo below). Verify on both `Installed` and `Updates` tabs that the search pill sits right under
  the title at full brightness (no header halo on its top outline), stays put while the list
  scrolls, and rows fade cleanly beneath the block.

## What Is Not Done Yet

- Incremental F-Droid Index v2 `diff/<ts>.json` patching (currently fetches verified full
  `index-v2.json` via `entry.jar` SHA-256).
- Custom user-added F-Droid repository URLs (ships pinned strictly to StavStore and official
  `f-droid.org/repo`).
- Live on-device testing on OnePlus 15R (`macan`) hardware.
