# RamsListen (`org.vibeos.listen`)

RamsOS music and podcast player for VibeOS, overriding AOSP `Music`.

## What It Is

- **Music library (`/storage/emulated/0/Music`):** scans local audio folders into alphabetical albums under letter sections (`A`–`Z`, `#`) with square-corner `44 dp` covers (folder artwork or monochrome geometric fallback plates), `Search music` beneath the `Music` / `Podcasts` choice, and per-album `Play on` toggles.
- **Podcasts (manual RSS/Atom only):** subscribes only to feed addresses entered by the user (`New podcast`), fetches RSS 2.0 / iTunes / Atom 1.0 XML strictly when the user opens `Podcasts` (zero background polling, zero `JobService`/`WorkManager`/`BOOT_COMPLETED`), and downloads episode audio on demand into `/storage/emulated/0/Podcasts`.
- **Foreground `MediaSession` player (`ListenPlaybackService`):** enforces zero autoplay when opening tracks, episodes, or `ACTION_VIEW audio/*` files. Displays a Braun T 1000 minute-tick `Position` scale (no duplicate numeric timestamp), live `Media` volume scale (`AudioManager.STREAM_MUSIC`), `Previous`/`Next` (albums) or `−15 s`/`+15 s` (episodes), and `Play`/`Pause` at footer right.
- **Unified Delete & Erase:** 1-step reversible `Delete` moves albums or episodes into `Deleted` (`Put back` restores them), and 2-step `Erase deleted` permanently removes them from SQLite and disk.

## How It Is Built

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsListen RamsListenRoboTests
```

- `RamsListenLib`: Compose library (`sdk_version: "current"`, `min_sdk_version: "35"`, `RamsCompose-defaults`, zero Material dependencies).
- `RamsListen`: Product app (`product_specific: true`, `overrides: ["Music"]`, `certificate: "platform"`).
- `RamsListenRoboApp` & `RamsListenRoboTests`: Host-only Robolectric SQLite + Native Graphics (RNG) screenshot test modules (never added to `PRODUCT_PACKAGES`).

## How to Use & Verify

- **Pure-JVM host tests (RSS/Atom parser, alphabetical grouping, scale steps, Play-on completion):**
  ```bash
  ./vos test
  # or directly:
  bash vendor/vibeos/apps/Listen/tests/run.sh
  ```
- **Robolectric SQLite + RNG screenshot tests (all 9 `listen-*` storybook screens + `listen-erase` at `1272 × 2800` `macan` resolution):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Listen/robotests/run.sh
  ```

## What Is Not Done Yet

- Product wiring into `vendor/vibeos/ui/rams.mk` (owned by Phase 6 gate task `P6.6`).
- On-device runtime verification on OnePlus 15R (`macan`): real hardware audio focus, Bluetooth/headphone noisy disconnect, MediaStore/shared storage scanning, and live RSS downloads.
- Embedded ID3/FLAC artwork extraction via `MediaMetadataRetriever.embeddedPicture` (currently uses folder artwork files `cover.jpg`/`folder.jpg`/`album.jpg` with monochrome geometric plate fallback).
