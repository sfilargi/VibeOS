# RamsMaps (`org.vibeos.maps`)

Standalone RamsOS offline street-plan, place search, and turn-by-turn routing app for VibeOS (Phase 6, Task P6.5).

## What It Is

- **Zero Google libraries, zero telemetry, zero background tracking:**
  - Draws offline OpenStreetMap vector tiles (`.pmtiles` v3 + MVT v2.1) directly onto Compose `Canvas` in RamsOS's 3-tone Braun street palette (`Paper` `#F2F2F0` streets, `15%` Ink `#DCDCD9` blocks, `#BFC6CA` water, `4 dp` Ink active route, `2 dp` QuietInk alternate route, `Rams.Orange` position light).
  - North is always up (no bearing/rotation support by design, so two-finger rotate is intentionally omitted); supports 1:1 finger pan + inertial fling, continuous pinch-zoom about the focal point with conflated live tile zoom-level switching, double-tap zoom in at tap point, two-finger tap zoom out, one-finger double-tap-and-drag quick scale (down = zoom in, up = zoom out), bottom-right ODbL attribution tap, and equal `Wider` / `Closer` buttons in `PairRow`, all clamped to the active pack's `minZoom`/`maxZoom` bounds.
  - **`Your position` is off by default:** `LocationManager.GPS_PROVIDER` is bound *only* while the user switches `Your position` on or while directions run. Tapping `Stop`, tapping `Close`, or leaving the app unregisters the listener immediately and stores zero location history.
  - **Offline search (`places.sqlite`, SQLite FTS4 — AOSP 17 `libsqlite.so` native):** exact token-prefix matching sorted strictly nearest the middle of the map first, with zero typo guessing or "popular nearby" suggestions, plus alphabetical `Saved` places toggled on/off per place.
  - **Offline 4-mode routing (`routing.vrg`):** `On foot`, `Bicycle`, `Car`, and `Transit` A\* solver offering candidate routes quickest first (with distinct alternative when available), `88 sp` Light metre countdown, and **never auto-rerouting** when off route (`Off the route by N metres`, offering `New route` in `PairRow` left).
  - **Offline regional packs (`DECISION-7` Option A):** self-contained `.vmap` archives (PMTiles v3 + SQLite FTS4 + VRG1 routing graph + OpenStreetMap ODbL-1.0 `NOTICE.txt`) imported from `Files` or downloaded on explicit user request from `https://apk.stav.cc/vibeos/maps/`.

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

Pack artifacts land in `~/.cache/vibeos/releases/maps/` (`california.vmap`, `index.json`, `SHA256SUMS`, `NOTICE.txt`), ready for static publishing under `https://apk.stav.cc/vibeos/maps/`.

## How to Test

- **Pure-JVM host tests & Python/pack-builder checks:** `./vos test` (or directly: `./vos shell bash vendor/vibeos/apps/Maps/tests/run.sh`)
- **Host Robolectric Native Graphics (RNG) 10-screen golden & Android privacy/search tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Maps/robotests/run.sh
  ```

## What Is Not Done Yet

- Product wiring into `vendor/vibeos/ui/rams.mk` is owned by task `P6.6`.
- Publishing `~/.cache/vibeos/releases/maps/` to `https://apk.stav.cc/vibeos/maps/` is owned by the release session.
- On-device verification on OnePlus 15R (`macan`) with live hardware `GPS_PROVIDER` fixes, California offline pack loaded, and live multi-touch checks:
  - Pinch-zoom in/out about an off-center landmark -> landmark stays pinned under fingers, scale bar updates continuously, vector tiles switch cleanly between z6/8/10/12/14, and zoom stops at pack min/max bounds.
  - Double-tap off-center -> smooth 2x zoom in toward tap point; two-finger tap -> smooth 0.5x zoom out; double-tap-and-drag down/up -> continuous quick scale.
  - Single-finger pan + fling continues smoothly; tapping `© OpenStreetMap` in bottom-right opens Offline maps.
