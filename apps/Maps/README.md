# RamsMaps (`org.vibeos.maps`)

Standalone VibeOS v5 offline street-plan, place search, and turn-by-turn routing app for VibeOS (module name `RamsMaps` kept unchanged per ownership rules).

## What Changed in VibeOS v5

Replaced the entire legacy RamsOS Paper/Ink UI (`org.vibeos.rams.design`, `Theme.RamsOS`) with the VibeOS v5 design system (`RamsDesignSystem`, `com.vibeos.ui.*`, `VibeTheme`, `Theme.VibeOS`, Inter 4.1, pure `#000000` OLED black, `#F4ECDB` cream, `#F26B1F` orange accent, zero Material dependencies):

- **Edge-to-edge dark window:** `MapsActivity` enables dark edge-to-edge system bars (`SystemBarStyle.dark`) and `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` under `@style/Theme.VibeOS` and `VibeTheme`.
- **v5 dark vector & metric street-plan renderer (`MapCanvas.kt`):**
  - Derived strictly from `VibeTheme.colors` (zero hard-coded hex colours): pure black water (`colors.background`), `14%` cream land blocks (`VibeAlpha.Tint`), `32%` cream streets, `75%` soft cream Inter Light labels rendered via `TextMeasurer`, `4 dp` full-cream active route, `2 dp` half-cream alternate route, black-haloed cream place marker, black-haloed orange live position dot (`colors.accent`), and a clipped `20 dp` rounded frame with snapped `1.5 dp` cream outline (`snapBorderWidth`).
  - Preserves north-always-up orientation and all multi-touch gestures (1:1 pan + inertial fling, continuous focal-point pinch-zoom with live tile switching, double-tap zoom in, two-finger tap zoom out, one-finger double-tap-and-drag quick scale, `© OpenStreetMap` bottom-right attribution tap, and `Wider`/`Closer` pills).
- **Screen-by-screen v5 restyling (`MapsScreens.kt`, `OfflineMapsScreen.kt`):**
  - No v5 HTML mockups exist for Maps; every screen follows the closest v5 mockup patterns:
    - **Main map (`MapsMapContent`):** `SetMain` `ScreenHeader` + `52 dp` outlined pill search trigger, `NotesList`/`MailRead` rounded `20 dp` outlined map card, `SetNetwork` 2-line privacy `VibeSwitch` row (`Your position`), and `MailRead` `PillButton` actions (`Wider`, `Closer`, optional `Offline maps`, filled `Route`).
    - **Place search (`MapsSearchContent`):** `ClockAddCity`/`MsgSearch` inline `SearchHeader` (`VibeTextField` + clear button), `ListScreen` + `SectionLabel` + `ListRow` + `IconBadge` (`Star` for saved, `MapPin` for results, `Download` for offline maps) + tabular `RowValue` distances, and `MsgSearch` empty state.
    - **Place detail (`MapsPlaceContent`):** `CalEvent` header + `34 sp` ExtraLight detail title block + `IconBadge` distance row + 2-line `Saved` switch row + bottom filled `Route` pill.
    - **New route (`MapsRouteNewContent`):** `CalNewEvent` `ScreenHeader` + `UnderlineTextField` inputs (`From`, `To`), `MailInbox`/`MsgSearch` `Chip` selector for `On foot` / `Bicycle` / `Car` / `Transit`, `imePadding()`, orange `AccentDot` inline errors, and bottom `Show routes` pill.
    - **Candidate routes (`MapsRouteContent`):** `CalEvent` header + `RsvpOption`-style equal-width selectable duration pills (`Routes, quickest first`), `210 dp` rounded map preview, turn-by-turn `ListRow` list, and bottom filled `Start` pill.
    - **Live directions (`MapsGoingContent`, on-route & off-route):** `ClockTimer` `72 sp` ExtraLight tabular metres countdown + baseline `"metres"` unit + live orange `AccentDot` status line, rounded map preview, explicit filled `New route` pill when off route (never auto-reroutes), and bottom remaining distance + `Stop` pill.
    - **Offline regional packs (`OfflineMapsContent`):** `SetWifi` active `AccentDot` pack rows, `SetStorage` sections (`On this phone`, `Available from VibeOS`, `Map data and licence`), `MailRead`-style `20 dp` outlined pack notice card with full OpenStreetMap ODbL-1.0 attribution, inline 2-step pack removal confirmation, and `From Files` / `Check regions` pills.

## Preserved Behaviour & Privacy Invariants

- **Zero Google libraries, zero telemetry, zero background tracking.**
- **`Your position` is off by default:** `LocationManager.GPS_PROVIDER` is bound *only* while switched on or while directions run. Tapping `Stop`, closing the app, or leaving the foreground (`onStop()`) unregisters the listener immediately and persists zero location history.
- **Offline FTS4 search (`places.sqlite`):** exact token-prefix matching sorted strictly nearest the middle of the map first with zero typo guessing, plus alphabetical `Saved` places.
- **Offline 4-mode routing (`routing.vrg`):** `On foot`, `Bicycle`, `Car`, `Transit` A\* solver offering candidate routes quickest first and **never auto-rerouting** when off route.
- **Offline regional packs (`.vmap`):** self-contained verified archives (PMTiles v3 + SQLite FTS4 + VRG1 + ODbL-1.0 `NOTICE.txt`) imported from `Files` or downloaded on explicit request from `https://apk.lan.stavros.fi/vibeos/maps/`.

## Deviations from Mockups

- There are no v5 HTML mockups for Maps; every screen is composed from shared `com.vibeos.ui.*` theme tokens and components following the closest existing v5 mockups (`SetMain`, `SetNetwork`, `SetWifi`, `SetStorage`, `ClockAddCity`, `MsgSearch`, `CalEvent`, `CalNewEvent`, `ClockTimer`, `MailRead`, `MailInbox`, `NotesList`).
- `MapsSwitchRow` uses `ListRow(height = 84.dp)` with a 2-line `VibeText` subtitle and `VibeSwitch` instead of single-line `SwitchRow` so the full GPS/Saved privacy explanations never truncate with ellipsis at `424 dp`.
- Added a trailing `Download` `CircleIconButton` in the `MapsMapContent` header so `Offline maps` is always reachable in one tap even after a regional pack is installed.

## How It Is Built

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsMaps RamsMapsRoboTests
```

Module outputs:
- `RamsMapsLib` (`android_library`, `sdk_version: "current"`, `min_sdk_version: "35"`, inherits `RamsCompose-defaults`)
- `RamsMaps` (`android_app`, `/product/app/RamsMaps/RamsMaps.apk`, `certificate: "platform"`)
- `RamsMapsRoboApp` & `RamsMapsRoboTests` (host-only test modules; do not add to `PRODUCT_PACKAGES`)

## Offline Regional Pack Tooling (`./vos maps`)

Regional packs are built from OpenStreetMap `.osm.pbf` extracts (credited under ODbL-1.0) inside the VibeOS build container:

```bash
./vos maps list
./vos maps fetch california
./vos maps build california
./vos maps verify california
```

## How to Test

- **Host test suite (includes Maps pure-JVM tests, manifest/privacy checks, and pack-builder tests):** `./vos test` (or Maps pure-JVM only: `./vos shell bash vendor/vibeos/apps/Maps/tests/run.sh`)
- **Host Robolectric Native Graphics (RNG) v5 screenshot, gesture, and Android privacy/search tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Maps/robotests/run.sh
  ```
  Captures all 12 v5 screen PNGs at `1272 x 2800 px` into `out/host/linux-x86/rams-screenshots/maps/v5-captures/`.

## On-Phone Hardware Checks (OnePlus 15R `macan`)

After flashing a `macan` build, verify on hardware:
1. Cold launch renders pure `#000000` OLED edge-to-edge background (`Theme.VibeOS`), Inter 4.1 typography, cream `1.5 dp` outlines, and orange live accents with dark system bars and zero light flash.
2. Live hardware `GPS_PROVIDER` privacy: confirm `Your position` starts OFF, toggling ON lights the orange position dot on the dark map and switch, and toggling OFF / tapping `Stop` / leaving Maps removes the location indicator immediately.
3. Multi-touch gestures on the dark `VectorMapWindow` with a loaded `.vmap` pack (e.g., California):
   - Pinch-zoom in/out about an off-center landmark keeps the landmark pinned under fingers, updates the cream scale bar continuously, switches vector tiles cleanly across zoom levels, and clamps at pack min/max zoom bounds.
   - Double-tap off-center smoothly zooms 2x in; two-finger tap zooms 0.5x out; double-tap-and-drag down/up performs continuous quick scale; single-finger pan + inertial fling stays smooth.
   - Tapping `© OpenStreetMap` in the bottom-right corner opens `Offline maps`.
4. Full flow check: Search -> Place detail -> `Saved` toggle -> `New route` (`UnderlineTextField` + keyboard `imePadding()` + 4 travel-mode chips) -> Candidate routes -> `Start` -> live turn countdown -> off-route manual `New route` -> `Stop` -> `Offline maps` import from `Files` / check regions / remove pack confirmation.
