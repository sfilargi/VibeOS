# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system Home app for **RamsOS** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`).

Implements the settled RamsOS Home Index (`HomeMockup` in Five-Tools mode per Owner `DECISION-1` Option A, plus a clean toggleable Four-Places layout matching `CategoryHomeMockup` for Phase 6 / `P6.6`), live `LauncherApps` catalog across user and managed/work profiles, drawn monochrome system glyphs with third-party `Glyph.Monogram` fallback, tile-bounds app launching, and `CATEGORY_HOME` layer reset. Headless `Launcher3QuickStep` stays responsible for gesture navigation and Paper-styled Recents (Owner `DECISION-4` Option A).

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (`android_library`), `RamsLauncher` (`android_app`, `/system_ext/priv-app`, `platform_apis: true`, `certificate: "platform"`), and `/system_ext/etc/{permissions,default-permissions}/*` allowlists. |
| `AndroidManifest.xml` | Declares `.MainActivity` with `CATEGORY_HOME` (`android:priority="10"`), `directBootAware="true"`, `Theme.RamsOS`, and intentionally no `CATEGORY_LAUNCHER` so RamsLauncher never lists itself in All apps. |
| `etc/privapp-permissions-org.vibeos.launcher.xml` | Allowlists `INTERACT_ACROSS_USERS`, `QUERY_USERS`, and `STATUS_BAR`. |
| `etc/default-permissions-org.vibeos.launcher.xml` | Pre-grants `READ_CALENDAR` (`fixed="false"`) for the live `Next` commitment line. |
| `src/org/vibeos/launcher/LauncherCatalogSpec.kt` | Pure-Kotlin package-to-tool mapping (both `org.vibeos.*` and stock AOSP/VibeOS packages), uppercase monogram extraction, `"Work"` profile suffix, alphabetical sorting, primary-5 resolution, `DeviceProtectedStorage` codec, `HomeLayoutMode`, `LauncherLayerState` / `HomeIntentClassifier`, and `AllAppsSearchSpec` (prefix-first search, letter sectioning, empty-state messaging). |
| `src/org/vibeos/launcher/InstalledAppsRepository.kt` | Wraps `LauncherApps.getActivityList()`, `UserManager.userProfiles`, `LauncherApps.Callback` live install/uninstall updates, `PrimaryToolsStore` (`createDeviceProtectedStorageContext()`), and `LauncherApps.startMainActivity(component, user, sourceBounds, opts)`. |
| `src/org/vibeos/launcher/HomeScreen.kt` | Exact `HomeMockup` & `CategoryHomeMockup` slot-map layout, second-boundary clock (`rememberLiveClock`), Direct-Boot-safe `CalendarContract.Instances` query (`rememberNextEvent`), and tile-bounds capture. |
| `src/org/vibeos/launcher/AllAppsDrawer.kt` | Full `All apps` drawer matching `AllAppsMockup` and `KeyboardSearchMockup`: `DrawerState` 1:1 drag/nested-scroll/settle, `Header("All apps")` + `CloseKey`, filled `LightTone` `48 dp` search field, alphabetical `Section` headers with full hairlines, `64 dp` `AppRow`s with `RowLine()` at `85 dp` and `"Work"` profile word suffix, prefix-first search ordering, `"No app called “<q>”."` empty state, and embedded warm-grey `#E5E1D8` `RamsKeyboard` tray (`Enter` turns orange and launches the top match). |
| `src/org/vibeos/launcher/LauncherRoot.kt` | Coordinates Home, `AllAppsDrawer` (`DrawerState` + `PredictiveBackHandler`), optional `Ledger` layer, `Controls` trigger, and `HOME` intent layer reset (clearing search query, keyboard, and scroll position on close). |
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

## What Is Not Done Yet

- Product makefile wiring into `vendor/vibeos/ui/rams.mk` and `sysconfig-vibeos-rams.xml` (`P2.6`).
- In-launcher `Ledger` sheet backed by `RamsLedgerLib` (`P3.1`).
- User-facing UI for editing the 5 primary Home tools (persistence API `InstalledAppsRepository.setPrimaryTools()` in `DeviceProtectedStorage` is ready; Settings / customization UI is deferred).
- Live Place detail pages and Four-Places All apps shelves (`P6.6`).
