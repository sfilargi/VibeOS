# RamsLauncher (`vendor/vibeos/apps/Launcher/`)

Privileged system Home app for **RamsOS** (`org.vibeos.launcher`, installed to `/system_ext/priv-app/RamsLauncher`).

Implements the settled RamsOS **Four Places** Home (`CategoryHomeMockup`), shelved `All apps` (`CategoryAppsMockup`), and live Place pages (`Communication`, `Entertainment`, `Tools`) promoted in Phase 6 (`P6.6`, Owner `DECISION-1` Option A, omitting unbuilt `Watch`, `Read`, and `Machine` per `DECISION-2` & Rule 7), while keeping the Five-Tools Index (`HomeMockup`) + alphabetical `AllAppsDrawer` selectable via `PrimaryToolsStore`. Includes live `LauncherApps` catalog across user and managed/work profiles, drawn monochrome system glyphs with third-party `Glyph.Monogram` fallback, tile-bounds app launching, and `CATEGORY_HOME` layer reset. Headless `Launcher3QuickStep` stays responsible for gesture navigation and Paper-styled Recents (Owner `DECISION-4` Option A).

## Structure

| File | Role |
| --- | --- |
| `Android.bp` | Builds `RamsLauncherLib` (`android_library`), `RamsLauncher` (`android_app`, `/system_ext/priv-app`, `platform_apis: true`, `certificate: "platform"`), and `/system_ext/etc/{permissions,default-permissions}/*` allowlists. |
| `AndroidManifest.xml` | Declares `.MainActivity` (`screenOrientation="portrait"`, `CATEGORY_HOME` `priority="10"`, `directBootAware="true"`, `Theme.RamsOS`, no `CATEGORY_LAUNCHER`), `ACCESS_HIDDEN_PROFILES` (normal permission for Private Space when holding `ROLE_HOME`), and `STATUS_BAR_SERVICE` (signature permission for Ledger). |
| `etc/privapp-permissions-org.vibeos.launcher.xml` | Intentionally empty `<privapp-permissions>` block (unused `INTERACT_ACROSS_USERS`, `QUERY_USERS`, and `STATUS_BAR` removed). |
| `etc/default-permissions-org.vibeos.launcher.xml` | Pre-grants `READ_CALENDAR`, `READ_CONTACTS`, and `READ_MEDIA_IMAGES` (`fixed="false"`, user-revocable) for the live `Next` commitment line and `People` / `Photos` Place summaries. |
| `src/org/vibeos/launcher/LauncherCatalogSpec.kt` | Pure-Kotlin package-to-tool mapping (both `org.vibeos.*` and stock AOSP/VibeOS packages), uppercase monogram extraction, `"Work"` / `"Work · Paused"` profile suffix, locale-aware `Collator` sorting, NFD base-letter sectioning (including Greek and accented Latin), Private Space bottom `"Private"` sectioning and Home exclusion, primary-5 resolution, `DeviceProtectedStorage` codec, `HomeLayoutMode`, `LauncherLayerState` / `HomeIntentClassifier`, and `AllAppsSearchSpec`. |
| `src/org/vibeos/launcher/InstalledAppsRepository.kt` | Wraps `LauncherApps.profiles` + `getActivityList()`, Private Space fail-closed lock/unlock state (`PrivateSpaceState`, `UserManager.requestQuietModeEnabled`, `hide_privatespace_entry_point` observer), `LauncherApps.Callback` + profile/unlock/locale broadcasts, off-main-thread `Dispatchers.IO` reloads, `PrimaryToolsStore` (`createDeviceProtectedStorageContext()`), and `LauncherApps.startMainActivity(component, user, sourceBounds, opts)` with warning logs on failure. |
| `src/org/vibeos/launcher/HomeScreen.kt` | Exact `HomeMockup` & `CategoryHomeMockup` slot-map layout with pinned bottom controls, vertical scroll fallback for landscape / large font scales (`1.5x–2.0x`), display-clock font-scale cap (`1.3x`), lifecycle-gated minute clock (`rememberLiveClock`), async `Dispatchers.IO` `CalendarContract.Instances` query (`rememberNextEvent`) with unlock/content observers, locale-aware date formatters, and zero-allocation `TileBoundsHolder`. |
| `src/org/vibeos/launcher/AllAppsDrawer.kt` | Full `All apps` drawer matching `AllAppsMockup` and `KeyboardSearchMockup`: `DrawerState` 1:1 drag/nested-scroll/settle, live `StatusLine` (time, short date, flight mode, low battery, tap to open Controls), `Header("All apps")` + `CloseKey`, filled `LightTone` `48 dp` search field with TalkBack query readout, cursor fit, and hardware keyboard input, alphabetical `Section` headers plus a bottom `"Private"` section with `Unlock`/`Lock` controls (and `"private space"` search reveal when hidden), Enter guard on empty search, and embedded `RamsKeyboard` (`clipboard = null`, synced to active IME subtype). |
| `src/org/vibeos/launcher/LauncherRoot.kt` | Coordinates Home, `AllAppsDrawer` / `PlacesAllAppsDrawer` (`DrawerState` + `PredictiveBackHandler`), live `PlaceDetailScreen` pages (`Communication`, `Entertainment`, `Tools`), `LedgerSheet`, `Controls` trigger, rear `Torch` toggle, Private Space lock/unlock forwarding, and `HOME` intent layer reset. |
| `src/org/vibeos/launcher/places/` | Phase 6 Four-Places implementation (`PlacesSpec.kt`, `PlaceLiveStateProvider.kt`, `PlacesAllAppsDrawer.kt`, `PlaceDetailScreen.kt`): responsive 4-per-row Place-tinted shelves + `"Installed"`/`"Private"` shelves (with `Unlock`/`Lock` controls, `DrawerScrollConnection` pull-down close, top hairline, pointer-event absorption, and live `StatusLine`), honest Home subtitles omitting unbuilt Watch/Read/Machine and waiting for initial catalog load, real-time on-open/on-resume Place summaries (Ledger unread counts including AOSP Telecom missed calls, AlarmManager next alarm, Calendar next event, ringer/Wi-Fi/Mobile data/flight mode, Media/Contacts/Photos when permitted), and off-main-thread `CameraManager` Torch control. |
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

## Product Integration (Shipped in `vendor/vibeos/ui/rams.mk`)

- **Product wiring (P2.6):** `RamsLauncher` is included in `PRODUCT_PACKAGES` in `vendor/vibeos/ui/rams.mk` and marked `stopped="false"` in `vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml`.
- **Ledger (P3.1):** `MainActivity` wires `LedgerSheet` (`RamsLedgerLib`) directly into `LauncherRoot(..., ledgerSheet = ...)`, and `AndroidManifest.xml` hosts `LedgerNotificationService` (excluding Private Space profiles) and `LedgerCountProvider`.
- **Controls (P3.3):** `MainActivity` delegates `Controls` to `StatusBarManager.expandSettingsPanel()`, opening `RamsControlsSheet` inside SystemUI.
- **Four Places (P6.6):** `HomeLayoutMode.FourPlaces` is the default Home & All apps layout (`DECISION-1` Option A), with live `PlaceDetailScreen` pages (`Communication`, `Entertainment`, `Tools`) and `PlacesAllAppsDrawer` shelves.

## On-Phone Verification Checks

```bash
# 1. Verify RamsLauncher has no unused privileged permissions (STATUS_BAR, INTERACT_ACROSS_USERS, QUERY_USERS)
adb shell dumpsys package org.vibeos.launcher | grep -E "STATUS_BAR|INTERACT_ACROSS_USERS|QUERY_USERS|ACCESS_HIDDEN_PROFILES|EXPAND_STATUS_BAR|READ_CALENDAR|READ_CONTACTS|READ_MEDIA_IMAGES"
# Expected: EXPAND_STATUS_BAR, ACCESS_HIDDEN_PROFILES, STATUS_BAR_SERVICE, READ_CALENDAR, READ_CONTACTS, READ_MEDIA_IMAGES granted; none of STATUS_BAR, INTERACT_ACROSS_USERS, QUERY_USERS requested.

# 2. Verify Private Space lock/unlock and zero notification leakage
# - Lock Private Space -> open All apps -> scroll to bottom -> confirm 'Private' section shows 'Locked' + 'Unlock' (or hidden if hide_privatespace_entry_point=1) and zero Private Space apps appear.
# - Confirm Private Space notifications do NOT appear in Ledger or Communication Place summaries while locked (or after locking).
# - Tap 'Unlock' -> authenticate -> confirm 'Private' section shows 'Unlocked' + 'Lock' and Private Space apps appear; none appear on Home.
# - Tap 'Lock' -> confirm Private Space locks and private apps vanish immediately.

# 3. Verify Four Places overlays, pull-down close, live summaries, and Torch
# - Open Communication / Tools Place page -> tap empty paper area & swipe vertically -> confirm no click-through or swipe-through to Home underneath.
# - Turn on Mobile data (Wi-Fi off) -> open Tools -> confirm Controls row shows "<ringer>, Mobile data" (not "Offline").
# - Open All apps shelves -> pull down from top of shelves body -> confirm 1:1 drawer close; verify Flight mode / low battery appear in StatusLine.
# - Toggle Torch in Tools footer and All apps shelf -> verify rear flash toggles and TalkBack announces Switch state on shelf tile.

# 4. Verify large font scale & display size (Settings -> Display size and text -> Largest)
# - Return to Home -> confirm Controls, Ledger, and All apps ↑ stay visible at bottom and upper face + places scroll cleanly.
# - Open All apps shelves -> confirm all 4 columns stay inside screen bounds without clipping the 4th column.

# 5. Verify locale change (English <-> Greek)
# - Switch language in Settings -> return Home without reboot -> confirm Home date and All apps section order update immediately (Άλμπουμ under Α, Έγγραφα under Ε).
```

## What Is Not Done Yet

- `Watch`, `Read`, and `Machine` tiles/surfaces (hidden per Owner `DECISION-2` & Rule 7 until their storybooks and base-station protocol are decided).
- User-facing Settings UI for switching between Four Places (default) and Five-Tools Index or editing custom primary Home tools (`InstalledAppsRepository.setLayoutMode()` and `setPrimaryTools()` are ready in `DeviceProtectedStorage`).
