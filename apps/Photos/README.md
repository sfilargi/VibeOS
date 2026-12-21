# RamsPhotos (`org.vibeos.photos`) — VibeOS v5

Privileged VibeOS gallery and video app (`RamsPhotos`, overriding AOSP `Gallery2` and holding `ROLE_SYSTEM_GALLERY` via `config_systemGallery = "org.vibeos.photos"` in `VibeOSRamsFrameworkRes`) while keeping system `MediaProvider` and `Photopicker` APEX intact.

## What Changed (v5 Migration)

Every legacy RamsOS Paper/Ink surface and `Theme.RamsOS` reference was replaced with the **VibeOS v5** design system (`RamsDesignSystem`, `com.vibeos.ui.*`, `@style/Theme.VibeOS`, `#000000` black canvas, `#F4ECDB` cream ink/outlines, `#F26B1F` orange accent, Inter 4.1 typography, zero Material dependencies, zero network access):

### Mockup-Backed Screens (5/5 `>= 99%` pixelmatch on target devices `1272 x 2800` @ `480 dpi`)
- **`PhotosGrid` (`PhotosGridScreen`, mockup `PhotosGrid.dc.html`):** Day-grouped 3-column square grid (`6 dp` corners, `4 dp` gaps) over `MediaStore.Images` & `MediaStore.Video` newest-first, `ScreenHeader("Photos")` with Home and Account actions, floating `Photos / Albums / Search` `SegmentedTabs` bar. Long-pressing any tile enters multi-select mode.
- **`PhotosAlbums` (`PhotosAlbumsScreen`, mockup `PhotosAlbums.dc.html`):** 2-column album grid (`18 dp` rounded CSS-snapped `1.5 dp` quiet-bordered covers) derived from real `MediaStore` favorites (`IS_FAVORITE`), folder buckets (`BUCKET_ID` / `BUCKET_DISPLAY_NAME`, prioritizing `Camera` and `Screenshots`), and `Videos`, followed by `Utilities` (`Archive`, `Trash`, `Locked folder`) and the floating `Photos / Albums / Search` bar.
- **`PhotoView` (`PhotoViewScreen`, mockup `PhotoView.dc.html`):** Untitled header (`Back`, `Cast`, `More options`), centered full-width `ZoomablePhotoBox` (retaining pinch-zoom about focal point up to `5x–8x` / `2x` native 1:1 pixel, double-tap smooth zoom, inertial pan with edge bounds, swipe Earlier/Later, downward swipe-to-dismiss disabled while zoomed, and `BitmapRegionDecoder` + EXIF orientation high-res region decoding), metadata caption at `132 dp` bottom, and floating 4-button action bar (`Share`, `Edit`, `Favorite` backed by `MediaStore.MediaColumns.IS_FAVORITE`, `Delete` backed by `IS_TRASHED = 1`).
- **`VideoLibrary` (`VideoLibraryScreen`, mockup `VideoLibrary.dc.html`):** `Videos` header with inline search toggle, optional `Continue watching` 16:9 card with CSS border-box orange progress bar backed by real local playback resume state, and 2-column `All videos` 16:9 grid (`14 dp` corners, play glyph, title, date · duration).
- **`VideoPlayer` (`VideoPlayerScreen`, mockup `VideoPlayer.dc.html`):** `Now playing` header with Cast button, 16:9 rounded video viewport (paused first frame by default — never autoplays — switching to `InlineV5VideoPlayer` on play), responsive `ScaleSlider` position ruler (`6` time labels), `-10 s` / `84 dp` cream Play-Pause / `+10 s` transport row, and `Quality` (real resolution), `Subtitles`, `Speed` (live `0.5×` / `1×` / `1.25×` / `1.5×` / `2×` `PlaybackParams`), and `Share` rows.

### Native Non-Mockup Screens (All Restyled in VibeOS v5)
- **`PhotosSearchScreen`:** Search tab filtering active media by filename, album, date heading, EXIF lens, or media type.
- **`PhotosAlbumDetailScreen`:** Single album day-grouped 3-column grid with Select action.
- **`PhotosSelectScreen`:** Multi-select 3-column grid with orange check badges and floating `Delete N` / `Share` pill bar.
- **`PhotosShareScreen`:** Deterministic share target list (`In Messages`, `In Mail`, `In Files`) with `IconBadge`s and copy summary.
- **`PhotosDeletedScreen`:** Trash grid grouped by deletion day (backed by `IS_TRASHED = 1` and `PhotosDeletedMetaStore` SQLite timestamps) with step-1 `Erase deleted photos` row.
- **`PhotosDeletedDetailScreen`:** Trashed item detail (zoomable for photos) with deletion timestamp and floating `Put back` restore pill.
- **`PhotosEraseScreen`:** Step-2 permanent erase confirmation with plain-English warning and filled `Erase N ...` pill.

### Intents & System Integration (Preserved)
- `ACTION_MAIN` (`LAUNCHER` / `APP_GALLERY`) -> `PhotosGrid`
- `org.vibeos.photos.ACTION_VIDEOS` -> `VideoLibrary`
- `ACTION_VIEW` (`image/*`, `video/*`) and `com.android.camera.action.REVIEW` (`VibeOSCamera`) -> `PhotoView` (images) or `VideoPlayer` (videos)
- Declares `<queries>` for `org.vibeos.messages`, `org.vibeos.mail`, and `org.vibeos.files` for deterministic sharing.
- Leaves `ACTION_PICK_IMAGES` and `ACTION_GET_CONTENT` unhandled so third-party apps continue using system `Photopicker`.

## Deviations from Mockups (With Reasons)

1. **Trash retention copy (30 days vs mockup 60 days):** Android `MediaProvider` enforces a 30-day expiry on `IS_TRASHED = 1` items. Live `PhotosAlbums` reports `"Items are deleted after 30 days"` (or count + 30 days) rather than the mockup's `"60 days"`.
2. **Responsive `VideoPlayer` ruler width (`424 dp` vs `412 px` mockup):** `VideoPlayer.dc.html` hardcodes `W = 340` for a `412 px` frame; `ScaleSlider` stays responsive to the reference `424 dp` (`352 dp` scale width), still scoring `99.41% PASS`.
3. **Real data only (no fake entries):** `Continue watching` in `VideoLibrary` appears only when a user has partially watched a real video. `PhotosAlbums` lists only real `MediaStore` buckets, favorites, and videos.
4. **Unbacked mockup controls (marked `DECISION` in track report):** `Account` (`PhotosGrid`), `New album`, `Archive`, and `Locked folder` (`PhotosAlbums`), `Edit` and `Cast` (`PhotoView`), and `Cast` / `Subtitles` (`VideoPlayer`) render faithfully per mockup and show honest local notices instead of faking cloud/casting/encryption backends.
5. **Real aspect ratios & video grid badges:** Live `PhotoView` displays each photo at its real oriented aspect ratio inside `ZoomablePhotoBox`; live `PhotosGrid` adds a small corner play glyph on video tiles so videos remain distinguishable from photos.

## How to Build & Test

```bash
# Build app and Robolectric test suite for target devices
flock ~/.cache/vibeos/build.lock \
  env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
  ./vos build RamsPhotos RamsPhotosRoboTests

# Pure-JVM formatting, album, video, and zoom math unit tests
bash vendor/vibeos/apps/Photos/tests/run.sh

# Host invariant tests (manifest, zero-Material, overlay role, RNG config)
PYTHONPATH=vendor/vibeos/tools python3 -m unittest vblobs.tests.test_rams_photos_host -v

# Host Robolectric Native Graphics (RNG) flow, SQLite, and v5 screenshot tests
./vos shell bash vendor/vibeos/apps/Photos/robotests/run.sh

# Offline containerized pixelmatch scoring (all 5 mockups)
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/Photos/robotests/run.sh \
  --test org.vibeos.photos.PhotosScreenshotTest \
  --out out/host/linux-x86/v5-scores/Photos
```

## On-Phone Verification Checks (target device)

Agents have no physical device (`adb`) access. After flashing a device build, verify on hardware:
1. **Role & permissions:** Confirm `ROLE_SYSTEM_GALLERY` (`cmd role get-role-holders android.app.role.SYSTEM_GALLERY` returns `org.vibeos.photos`) and zero `MediaProvider` `date_expires` rescan loops when deleting/restoring.
2. **Dark OLED v5 chrome:** Cold-start `RamsPhotos` and verify pure `#000000` launch window (`Theme.VibeOS`, zero paper-white flash), crisp Inter 4.1 typography, cream outlines, and orange accents (`VideoProgressBar`, `ScaleSlider` needle, select badges).
3. **`PhotosGrid`, `Albums`, and `Search`:** Verify real `MediaStore` buckets (`Camera`, `Screenshots`, custom folders) appear under `Albums`, `Search` filters live items, and long-press enters `Select` for batch `Delete` and `Share`.
4. **`PhotoView` zoom, favorites, and camera handoff:**
   - Open `VibeOSCamera` -> tap `Photos` (`REVIEW` intent) -> verify photo opens in `PhotoView` and Back returns to Camera.
   - Pinch-zoom off-center and double-tap zoom on a 12MP/50MP capture -> verify focal point stays anchored and `BitmapRegionDecoder` sharpens detail cleanly; verify vertical swipe down pans while zoomed and dismisses only at `1x`.
   - Tap `Favorite` star -> verify `IS_FAVORITE` persists across app restart and populates the `Favorites` album.
5. **`VideoLibrary` & `VideoPlayer`:** Open a video from `PhotosGrid` or `Albums -> Videos`; verify it opens paused (no autoplay), plays smoothly on tap, scrubs via `ScaleSlider`, skips `-10 s` / `+10 s`, changes playback speed (`0.5×`–`2×`), and populates `Continue watching` when paused partway through.
6. **Trash & 2-step Erase:** Delete an item -> open `Albums -> Trash` -> verify 1-step `Put back` restores it and 2-step `Erase` removes it permanently.
7. **Deterministic Share & Photopicker:** Verify `Share -> In Messages / In Mail / In Files` handoffs, and confirm third-party `ACTION_PICK_IMAGES` continues routing to system `Photopicker`.
8. **Pinned search bars (`PhotosSearchScreen` & `VideoLibraryScreen`, owner 2026-12-19):** Moved `PhotosSearchBar` (`FloatingSearchPill`) into shared `PinnedListScreen` (`16 dp` below the title row; `VideoLibrary` mockup at rest unchanged at `99.10%`). Verify in the `Search` tab and in `Videos` with search toggled open that the search bar sits right under the title, is fully bright, stays put while the grid scrolls, and tiles fade cleanly under the block.
