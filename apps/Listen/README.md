# RamsListen (`org.vibeos.listen`)

VibeOS v5 music and podcast player (`org.vibeos.listen`, overriding AOSP `Music`), built on `RamsDesignSystem` (`com.vibeos.ui.*`: pure black `#000000`, warm cream `#F4ECDB`, orange `#F26B1F`, Inter 4.1 ExtraLight/Light, zero Material dependencies).

## What Changed (v5 UI Migration)

Replaced the entire legacy RamsOS Paper/Ink UI layer (`org.vibeos.rams.design.*`) with the VibeOS v5 design system while keeping all real audio scanning, RSS/Atom fetching, foreground `MediaSession` playback, and soft-Delete / Erase storage logic intact:

- **Shared v5 media pieces (`ListenV5Parts.kt`, `ListenCover.kt`):**
  - `ListenArtwork`: CSS-snapped `1.5 dp` quiet outline (`snapBorderWidth`, `4 px` at `3x`) with real downsampled cover decoding (folder `cover.jpg`/`folder.jpg`/`album.jpg` or embedded ID3/FLAC artwork via `MediaMetadataRetriever.embeddedPicture`) and v5 cream-tinted fallback tiles.
  - `VinylAlbumArt`: 100×100 geometric vinyl record `Canvas` (outer ring, 4 grooves, cream label, orange spindle) or real circular album artwork.
  - `ListenPositionRuler` (`ScaleSlider`), `ListenPlayButton` (`84 dp` filled cream), `ListenMiniPlayer` (`60 dp` outlined pill with `cssBorderInset()`), and `ListenSearchBar`.
- **All 5 v5 mockups implemented via production composables (`ListenScreens.kt`):**
  - `MusicLibrary` (`MusicLibraryContent`): `Playlists` / `Albums` / `Artists` / `Songs` filter chips, 2-column square artwork grid, `Recently played` `72 dp` track rows, live inline search, and floating `MiniPlayer`.
  - `MusicAlbum` (`MusicAlbumContent`): centered `220 dp` cover hero, `Play` and `Shuffle` pills, numbered `72 dp` track rows, and header `More options` (`Play on`, `Delete album`).
  - `MusicNowPlaying` (`MusicNowPlayingContent`): `280 dp` vinyl/cover art, track title/subtitle + Like control, `ScaleSlider` position ruler, 5-button transport row, real `AudioManager` active output device label + `Lyrics`, and header `Share` (`ACTION_SEND`) + `More options`.
  - `PodHome` (`PodHomeContent`): horizontal `Subscriptions` row (`96 dp` initial tiles, tap to filter), `New episodes` `84 dp` rows with orange `AccentDot` for unseen items, and live inline search.
  - `PodEpisode` (`PodEpisodeContent`): `240 dp` show artwork, centered episode title & date, `ScaleSlider` position ruler, transport row (`1×`, `-10 s`, Play/Pause, `+30 s`, Sleep timer), `Episode notes`, and header `Download` + `More options`.
- **Native non-mockup screens migrated to v5 (`ListenScreens.kt`):**
  - `New podcast` (`ListenNewPodcastContent`), `Deleted` (`ListenDeletedContent`), `Deleted detail` (`ListenDeletedDetailContent`), `Erase deleted` (`ListenEraseContent`), `Options` (`ListenOptionsContent` with live `AudioManager.STREAM_MUSIC` `LevelSlider`, per-album `Play on` toggle, and soft `Delete`), and `Lyrics` (`ListenLyricsContent`).
- **Behavior preserved (`ListenActivity.kt`, `ListenPlaybackService.kt`, `ListenRepository.kt`, `MusicScanner.kt`, `PodcastFetcher.kt`, `RssFeedParser.kt`):**
  - Local scan of `/storage/emulated/0/Music`, manual RSS/Atom subscriptions fetched strictly on opening `Podcasts` (zero background polling), zero autoplay on track/episode/`ACTION_VIEW audio/*` load, 1-step reversible `Delete` (`Put back`), and 2-step permanent `Erase` with Scoped Storage `MediaStore.createDeleteRequest`.

## Deviations from the Mockups

1. **Unified Music + Podcasts app:** The v5 mockups treat `MusicLibrary` and `PodHome` as separate top-level apps, while `RamsListen` currently hosts both under `org.vibeos.listen`. In the live app (`ListenActivity`), `MusicLibrary` appends a `More` section (`Podcasts`, `Deleted`) and `PodHome` appends a `Manage` section (`Add podcast`, `Music`, `Deleted`) below the list; `ListenActivity` also honors `EXTRA_SECTION = "podcasts"`.
2. **Real data vs mockup sample data:** The live app defaults `MusicLibrary` to the `Albums` view (populated from `/storage/emulated/0/Music`), shows the real active audio output device from `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` instead of `"Studio Buds"`, and shows truthful empty/notice states for features without backing storage yet (local Playlists, persisted Likes, Lyrics, playback speed/sleep timer, RSS `<description>` episode notes).
3. **Responsive `424 dp` (`macan`) layout vs hardcoded `412 px` mockup offsets:** `MusicNowPlaying.dc.html:26` (`left: 66px`) and `PodEpisode.dc.html:26` (`left: 86px`) hardcode `412 px` horizontal art positions, and both scripts (`line 65`) hardcode `W = 340` slider widths. Production composables stay responsive (`Alignment.TopCenter` and `fillMaxWidth()` `ScaleSlider`) for `424 dp` `macan`.
4. **Manifest theme alias:** `AndroidManifest.xml` keeps `android:theme="@style/Theme.RamsOS"` (which aliases `@style/Theme.VibeOS` in `RamsDesignSystem`) to preserve compatibility with `test_rams_listen_host.py`.

## Build & Verification

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsListen RamsListenRoboTests
```

- **Pure-JVM host tests (`RssFeedParser`, `ListenFormatting`):**
  ```bash
  ./vos test
  # or directly:
  bash vendor/vibeos/apps/Listen/tests/run.sh
  ```
- **Robolectric SQLite + RNG v5 screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Listen/robotests/run.sh
  ```
- **Offline containerized v5 pixelmatch scoring:**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Listen/robotests/run.sh \
    --test org.vibeos.listen.ListenScreenshotTest \
    --out out/host/linux-x86/v5-scores/Listen \
    MusicLibrary MusicAlbum MusicNowPlaying PodHome PodEpisode
  ```

## On-Phone Checks (OnePlus 15R / `macan`)

No physical device (`adb`) is available in the agent environment. After flashing, verify on hardware:
1. Launch `Listen`: confirm dark `#000000` / `#F4ECDB` / `#F26B1F` v5 look with Inter 4.1, zero light RamsOS flash, and real albums scanned from `/storage/emulated/0/Music` (with folder and embedded ID3/FLAC artwork).
2. Open an album, toggle `Play on` via `More options`, tap a track (confirm zero autoplay), start playback, scrub the `ScaleSlider` position ruler, verify Bluetooth/wired/speaker output device name updates, and verify hardware volume keys + `Options` `Media volume` slider stay synced with `STREAM_MUSIC`.
3. Verify `ACTION_AUDIO_BECOMING_NOISY` (unplug/disconnect headphones pauses) and foreground `MediaSession` notification controls.
4. Open `Podcasts` via `More -> Podcasts`: add a real RSS/Atom feed via `Add podcast`, verify episodes fetch only when `Podcasts` opens, test `Download` into `/storage/emulated/0/Podcasts`, `-10 s` / `+30 s` skip, and saved resume position.
5. Soft-delete an album and an episode, verify `Deleted` list, `Put back` restoration, and 2-step `Erase deleted` (including Scoped Storage `MediaStore.createDeleteRequest` prompt).
6. Open an external `audio/*` file from Files (`ACTION_VIEW`) and confirm it loads silently in `MusicNowPlaying`.
7. **Pinned chips & search bars (`MusicLibrary` & `PodHome`, v5.1 floating2 owner decision 2026-12-18):** Scroll `MusicLibrary` (both with and without Search toggled) and `PodHome` (with Search toggled); confirm the filter chips (`Playlists` / `Albums` / `Artists` / `Songs`) and `ListenSearchBar` (`FloatingSearchPill` in shared `PinnedHeaderScaffold`) stay pinned and opaque over scrolling artwork tiles with a smooth `20/14` backdrop halo and zero neighbor-chip shadow smear (`MusicLibrary` `98.93%`, `-0.43` owner-accepted departure strictly in `y = 120..181.7 dp` around the pinned chip bar; `PodHome` `99.39% PASS`, `+0.00`).
