# RamsFiles (`org.vibeos.files`)

Privileged VibeOS v5 file manager (`RamsFiles`, module name retained) built on `RamsDesignSystem`
(`com.vibeos.ui.*`, `Theme.VibeOS`, OLED `#000000` / Cream `#F4ECDB` / Orange `#F26B1F`, Inter 4.1,
zero Material dependencies), paired with the static product overlay `VibeOSRamsDocumentsUIRes`
(`vendor/vibeos/ui/overlays/documentsui-res/`) so AOSP `DocumentsUI` (`com.android.documentsui`)
remains installed headless to preserve Android Storage Access Framework (`ACTION_OPEN_DOCUMENT`,
`CREATE_DOCUMENT`, `OPEN_DOCUMENT_TREE`, `GET_CONTENT`) contracts.

## What Changed (VibeOS v5 Migration)

- **Mockup-backed screens (`>= 99%` pixelmatch on `macan` `1272 x 2800 px` @ `480 dpi` / DPR 3)**:
  - **`FilesHomeScreen` (`FilesHome.dc.html`, `99.52%` PASS)**: 3×2 category tile grid
    (`Downloads`, `Images`, `Videos`, `Audio`, `Documents`, `Apps`) with `cssBorderInset()` +
    `interNormalLineHeight(...)`, live Storage usage bar (`<used> used of <total>`), Recent files
    list from `FilesRepository.scanHomeOverview()`, Search header button, and live Browse rows
    (`Internal storage`, plus `Deleted` when non-empty).
  - **`FilesBrowseScreen` (`FilesBrowse.dc.html`, `99.33%` PASS)**: Folder and category browser
    with live item count and byte total summary, `Sort: Date / Name / Size` pill cycling, List and
    2-column Grid view toggle, per-row `More options` circle button, and folder actions
    (`New folder`, `Select`, `Rename this folder`).
- **Native non-mockup screens rebuilt in VibeOS v5**:
  - `FilesSearchScreen` (global recursive search with pill `VibeTextField`)
  - `FilesFileDetailScreen` (metadata, `"Came from"` origin, Rename / Share / Move / Copy / Delete / Open)
  - `FilesFolderActionsScreen` (folder overflow actions: Open / Rename / Move / Copy / Delete)
  - `FilesRenameScreen` & `FilesNewFolderScreen` (`UnderlineTextField` with live validation)
  - `FilesSelectScreen` (multi-select with orange check badges, Move / Copy / Delete N / Share)
  - `FilesMoveCopyScreen` (flat destination picker for Move, Copy, and `ACTION_SEND` `SaveShared`)
  - `FilesShareScreen` (`In Messages`, `In Mail` via `FileProvider` `org.vibeos.files.provider`)
  - `FilesDeletedScreen`, `FilesDeletedDetailScreen`, and `FilesEraseScreen` (1-step reversible
    `.RamsDeleted/` trash with JSON origin preservation, `Put back`, and 2-step permanent `Erase`)
  - `FilesViewerScreen` (built-in PDF via `PdfRenderer`, EXIF-oriented Image via `ImageDecoder`,
    and UTF-8 text preview for local files and `content://` URIs)
  - `FilesPermissionNeededScreen` (fallback when `MANAGE_EXTERNAL_STORAGE` is manually revoked)
- **Manifest & legacy cleanup**:
  - Migrated `AndroidManifest.xml` and `robotests/robo-manifest.xml` from `@style/Theme.RamsOS`
    to `@style/Theme.VibeOS`.
  - Removed all legacy `org.vibeos.rams.design` UI imports and `RamsStorybookCatalog` test deps.

## Deviations from Mockups

- **Live browse rows below Recent on `FilesHome`**: On device, `FilesHomeScreen` renders a
  `Browse` section below `Recent` (`Internal storage` and, when non-empty, `Deleted`) so users can
  navigate the full `/storage/emulated/0` folder tree, create folders, and restore/erase deleted
  files. Tapping the `Storage` bar also opens `Internal storage`.
- **Live folder actions on `FilesBrowse`**: Real folder routes expose `New folder`, `Select`, and
  (for subfolders) `Rename this folder` below the list; virtual categories and the `FilesBrowse`
  mockup capture render strictly the mockup elements.
- **`Apps` category tile**: Displays real `.apk` / `.apkm` / `.apks` / `.xapk` files scanned from
  `/storage/emulated/0` (never fake installed-app totals, since `RamsFiles` does not hold
  `PACKAGE_USAGE_STATS` / `StorageStatsManager`). Tracked as `DECISION` in the v5-files report.

## Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsFiles RamsFilesRoboTests VibeOSRamsDocumentsUIRes
```

## Tests & Scoring

- Pure-JVM filesystem, category/overview, sorting, `.RamsDeleted` trash, and formatting tests:
  ```bash
  bash vendor/vibeos/apps/Files/tests/run.sh
  ```
- Host Python verification (including `VibeOSRamsDocumentsUIRes` overlayable & full-style checks):
  ```bash
  ./vos test
  ```
- Host Robolectric Native Graphics (RNG) v5 screenshot & interactive UI flow tests:
  ```bash
  ./vos shell bash vendor/vibeos/apps/Files/robotests/run.sh
  ```
- Offline containerized pixelmatch scoring against the v5 HTML mockups (`FilesHome`, `FilesBrowse`):
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Files/robotests/run.sh \
    --test org.vibeos.files.FilesScreenshotTest \
    --out out/host/linux-x86/v5-scores/Files
  ```

## On-Phone Checks (Untested on Hardware)

No physical device (`adb`) access exists in the agent environment. After flashing a `macan` build,
verify on device:

```bash
adb shell pm query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -i -E "files|documentsui"
adb shell appops get org.vibeos.files MANAGE_EXTERNAL_STORAGE
adb shell am start -a android.intent.action.OPEN_DOCUMENT -t "*/*"
```

1. Cold-start `#000000` OLED window (`Theme.VibeOS`), Inter 4.1 rendering, cream outlines, and orange
   accents across `FilesHome`, `FilesBrowse` (list and grid views), `Search`, `FileDetail`,
   `Select`, `Move`/`Copy`, `Share`, `Deleted`, `Erase`, and built-in PDF/Image/Text viewer.
2. Live `/storage/emulated/0` FUSE scanning for category sizes, Storage usage bar (`StatFs` /
   `File.usableSpace`/`totalSpace`), Recent files, and `ACTION_VIEW_DOWNLOADS` intent routing.
3. Built-in `PdfRenderer` multi-page PDF viewing (`Previous`/`Next`), EXIF-oriented `ImageDecoder`
   viewing, external app resolution (`QUERY_ALL_PACKAGES`), `FileProvider` `Share` to Messages/Mail,
   and incoming `ACTION_SEND` / `ACTION_SEND_MULTIPLE` ("Share -> In Files") copy flow.
4. Reversible `.RamsDeleted/` Delete -> `Put back` (preserving `"Came from"` origin metadata) and
   2-step permanent `Erase`.
5. Third-party SAF `ACTION_OPEN_DOCUMENT` / `OPEN_DOCUMENT_TREE` picker still opens headless
   `DocumentsUI` styled with dark `VibeOSRamsDocumentsUIRes`.
6. **Pinned `"Search files"` bar (`FilesSearchScreen`, owner 2026-12-19):** Moved the search pill
   from the scrolling `ListScreen` into shared `PinnedListScreen` (`FloatingSearchPill`, `16 dp`
   below the `"Search"` title row). Verify the search bar sits right under the title, is fully
   bright, stays put while search results scroll, and rows fade cleanly under the block.
