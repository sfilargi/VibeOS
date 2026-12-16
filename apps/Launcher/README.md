# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system Home app for **RamsOS** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`).

Implements the settled RamsOS **Four Places** Home (`CategoryHomeMockup`), shelved `All apps` (`CategoryAppsMockup`), and live Place pages (`Communication`, `Entertainment`, `Tools`) promoted in Phase 6 (`P6.6`, Owner `DECISION-1` Option A, omitting unbuilt `Watch`, `Read`, and `Machine` per `DECISION-2` & Rule 7), while keeping the Five-Tools Index (`HomeMockup`) + alphabetical `AllAppsDrawer` selectable via `PrimaryToolsStore`. Includes live `LauncherApps` catalog across user and managed/work profiles, drawn monochrome system glyphs with third-party `Glyph.Monogram` fallback, tile-bounds app launching, and `CATEGORY_HOME` layer reset. Headless `Launcher3QuickStep` stays responsible for gesture navigation and Paper-styled Recents (Owner `DECISION-4` Option A).

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (`android_library`), `RamsLauncher` (`android_app`, `/system_ext/priv-app`, `platform_apis: true`, `certificate: "platform"`), and `/system_ext/etc/{permissions,default-permissions}/*` allowlists. |
| `AndroidManifest.xml` | Declares `.MainActivity` (`screenOrientation="portrait"`, `CATEGORY_HOME` `priority="10"`, `directBootAware="true"`, `Theme.RamsOS`, no `CATEGORY_LAUNCHER`), `ACCESS_HIDDEN_PROFILES` (normal permission for Private Space when holding `ROLE_HOME`), and `STATUS_BAR_SERVICE` (signature permission for Ledger). |
| `etc/privapp-permissions-org.vibeos.launcher.xml` | Intentionally empty `<privapp-permissions>` block (unused `INTERACT_ACROSS_USERS`, `QUERY_USERS`, and `STATUS_BAR` removed). |
| `etc/default-permissions-org.vibeos.launcher.xml` | Pre-grants `READ_CALENDAR` (`fixed="false"`) for the live `Next` commitment line. |
| `src/org/vibeos/launcher/LauncherCatalogSpec.kt` | Pure-Kotlin package-to-tool mapping (both `org.vibeos.*` and stock AOSP/VibeOS packages), uppercase monogram extraction, `"Work"` / `"Work · Paused"` profile suffix, locale-aware `Collator` sorting, NFD base-letter sectioning (including Greek and accented Latin), Private Space bottom `"Private"` sectioning and Home exclusion, primary-5 resolution, `DeviceProtectedStorage` codec, `HomeLayoutMode`, `LauncherLayerState` / `HomeIntentClassifier`, and `AllAppsSearchSpec`. |
| `src/org/vibeos/launcher/InstalledAppsRepository.kt` | Wraps `LauncherApps.profiles` + `getActivityList()`, Private Space / quiet-mode / `UserProperties` visibility checks, `LauncherApps.Callback` + profile/unlock/locale broadcasts, off-main-thread `Dispatchers.IO` reloads, `PrimaryToolsStore` (`createDeviceProtectedStorageContext()`), and `LauncherApps.startMainActivity(component, user, sourceBounds, opts)` with warning logs on failure. |
| `src/org/vibeos/launcher/HomeScreen.kt` | Exact `HomeMockup` & `CategoryHomeMockup` slot-map layout with pinned bottom controls, vertical scroll fallback for landscape / large font scales (`1.5x–2.0x`), display-clock font-scale cap (`1.3x`), lifecycle-gated minute clock (`rememberLiveClock`), async `Dispatchers.IO` `CalendarContract.Instances` query (`rememberNextEvent`) with unlock/content observers, locale-aware date formatters, and zero-allocation `TileBoundsHolder`. |
| `src/org/vibeos/launcher/AllAppsDrawer.kt` | Full `All apps` drawer matching `AllAppsMockup` and `KeyboardSearchMockup`: `DrawerState` 1:1 drag/nested-scroll/settle, live `StatusLine` (time, short date, flight mode, low battery, tap to open Controls), `Header("All apps")` + `CloseKey`, filled `LightTone` `48 dp` search field with TalkBack query readout, cursor fit, and hardware keyboard input, alphabetical `Section` headers plus a bottom `"Private"` section when Private Space is unlocked, Enter guard on empty search, and embedded `RamsKeyboard` (`clipboard = null`, synced to active IME subtype). |
| `src/org/vibeos/launcher/LauncherRoot.kt` | Coordinates Home, `AllAppsDrawer` / `PlacesAllAppsDrawer` (`DrawerState` + `PredictiveBackHandler`), live `PlaceDetailScreen` pages (`Communication`, `Entertainment`, `Tools`), `LedgerSheet`, `Controls` trigger, rear `Torch` toggle, and `HOME` intent layer reset. |
| `src/org/vibeos/launcher/places/` | Phase 6 Four-Places implementation (`PlacesSpec.kt`, `PlaceLiveStateProvider.kt`, `PlacesAllAppsDrawer.kt`, `PlaceDetailScreen.kt`): 4-per-row Place-tinted shelves + `"Installed"`/`"Private"` shelves, honest Home subtitles omitting unbuilt Watch/Read/Machine, real-time on-open Place summaries (Ledger unread counts, AlarmManager next alarm, Calendar next event, ringer/Wi-Fi/flight mode, Media/Contacts/Photos when permitted), and `CameraManager` Torch control. |
| `src/org/vibeos/launcher/MainActivity.kt` | Edge-to-edge light bars, display-cutout short-edges mode, Activity-scoped `LauncherApps` launching with `ActivityOptions.makeClipRevealAnimation`, and `onNewIntent` `CATEGORY_HOME` / `ACTION_ALL_APPS` handling. |
| `tests/` | Pure-JVM JUnit suite (`run.sh`, invoked by `./vos test` via `tools/vblobs/tests/test_rams_launcher_host.py`). |
| `robotests/` | Host Robolectric Android, Compose, and Native Graphics (`graphicsMode=NATIVE`, `sdk=36`) golden screenshot suite (`RamsLauncherRoboTests`). |

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsLauncher RamsLauncherRoboTests
```

## How to Test

Run host unit & manifest tests (`./vos test` runs `test_rams_launcher_host.py` including `tests/run.sh`):

```bash
./vos test
```

Run the Robolectric Android, Compose `HOME` reset, `AllAppsDrawer` search/keyboard, and RNG golden screenshot suite (`HomeMockup`, `CategoryHomeMockup`, `AllAppsMockup`, and `KeyboardSearchMockup` at `1272 x 2800` / `480 dpi`):

```bash
./vos shell bash vendor/vibeos/apps/Launcher/robotests/run.sh
```

## How Downstream Tasks Plug In

- **P2.6 (Phase 2 product wiring):** Add `RamsLauncher` to `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` and add `<initial-package-state package="org.vibeos.launcher" stopped="false" />` to `vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml`.
- **P3.1 (`RamsLedgerLib`):** Plug `LedgerSheet` into `LauncherRoot(..., ledgerSheet = { ... })` (until then, tapping `Ledger` calls `StatusBarManager.expandNotificationsPanel()`).
- **P3.3 (`RamsControlsSheet`):** `MainActivity` already delegates `Controls` to `StatusBarManager.expandSettingsPanel()`, which will open `RamsControlsSheet` automatically once SystemUI Flexiglass hooks land.
- **P6.6 (Four Places):** Toggle `PrimaryToolsStore.writeLayoutMode(HomeLayoutMode.FourPlaces)` and wire `onOpenPlace` to the live Place pages (and optionally pass Four-Places shelves into `LauncherRoot(..., allAppsSheet = ...)`).

## On-Phone Verification Checks

```bash
# 1. Verify RamsLauncher has no unused privileged permissions (STATUS_BAR, INTERACT_ACROSS_USERS, QUERY_USERS)
adb shell dumpsys package org.vibeos.launcher | grep -E "STATUS_BAR|INTERACT_ACROSS_USERS|QUERY_USERS|ACCESS_HIDDEN_PROFILES|EXPAND_STATUS_BAR"
# Expected: EXPAND_STATUS_BAR, ACCESS_HIDDEN_PROFILES, STATUS_BAR_SERVICE granted; none of STATUS_BAR, INTERACT_ACROSS_USERS, QUERY_USERS requested.

# 2. Verify Private Space hidden while locked and shown in bottom 'Private' section when unlocked
# - Lock Private Space -> open All apps -> confirm no 'Private' section and Private Space apps do not appear in browse or search.
# - Unlock Private Space -> open All apps -> scroll to bottom -> confirm 'Private' section with Private Space apps; confirm none appear on Home.

# 3. Verify large font scale (Settings -> Display size and text -> Largest / 2.0x)
# - Return to Home -> confirm Controls, Ledger, and All apps ↑ stay visible at bottom and upper face + tools scroll cleanly.

# 4. Verify All apps search behavior
# - Open All apps -> tap Search apps -> tap dark Enter on empty query -> confirm nothing launches.
# - Type via Bluetooth/USB hardware keyboard -> confirm live filtering, Backspace, Enter, and Escape work.
# - Confirm status line shows time + short date (plus Flight mode / Battery <= 20% when active) and tapping it opens Controls.

# 5. Verify locale change (English <-> Greek)
# - Switch language in Settings -> return Home without reboot -> confirm Home date and All apps section order update immediately (Άλμπουμ under Α, Έγγραφα under Ε).
```

## What Is Not Done Yet

- `Watch`, `Read`, and `Machine` tiles/surfaces (hidden per Owner `DECISION-2` & Rule 7 until their storybooks and base-station protocol are decided).
- User-facing Settings UI for switching between Four Places (default) and Five-Tools Index or editing custom primary Home tools (`InstalledAppsRepository.setLayoutMode()` and `setPrimaryTools()` are ready in `DeviceProtectedStorage`).
