# RamsFiles (`org.vibeos.files`)

Privileged RamsOS file manager for VibeOS implementing all 14 screens of `mockup/apps/Files.kt`,
paired with the static product overlay `VibeOSRamsDocumentsUIRes` (`vendor/vibeos/ui/overlays/documentsui-res/`)
so AOSP `DocumentsUI` (`com.android.documentsui`) remains installed headless to preserve Android
Storage Access Framework (`ACTION_OPEN_DOCUMENT`, `CREATE_DOCUMENT`, `OPEN_DOCUMENT_TREE`,
`GET_CONTENT`) contracts.

## What It Does

- Displays `/storage/emulated/0` folders and files strictly as written: `Section("Folders")` A–Z,
  then `Section("Files")` A–Z, in tile-free `62 dp` rows with tabular byte sizes and app usage notes
  (`"Browser saves here"`, `"Mail keeps attachments here"`, `"Listen plays these"`,
  `"Photos shows these"`).
- Provides recursive prefix-first search, `New folder`, `Rename`, multi-`Select` with indicator
  lights, flat destination `Move` and `Copy`, and fixed `Share` (`In Messages`, `In Mail`) via
  `FileProvider` (`org.vibeos.files.provider`).
- Implements the unified RamsOS Delete/Erase model backed by `/storage/emulated/0/.RamsDeleted/`:
  1-step reversible `Delete` records JSON origin metadata (`index.json`) so `Put back` restores to
  the exact original folder; 2-step permanent `Erase` removes items for good only after the
  explicit confirmation page.
- Includes a built-in viewer for PDF (`PdfRenderer`), raster images (`BitmapFactory`), and UTF-8
  text files (`"Opens in Files"`), resolves installed external viewers via `PackageManager`, and
  reports `"No app on this phone opens it"` with an empty right footer slot when none is installed.
- Handles `MAIN`/`LAUNCHER`/`APP_FILES`, `ACTION_VIEW_DOWNLOADS`, and `ACTION_VIEW` (`file://` /
  `content://` PDF and plain text, including optional `EXTRA_BACK_LABEL` and `EXTRA_ORIGIN_INFO`
  from Mail attachments).

## Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsFiles RamsFilesRoboTests VibeOSRamsDocumentsUIRes
```

## Tests

- Pure-JVM filesystem, `.RamsDeleted` trash, and formatting tests:
  ```bash
  bash vendor/vibeos/apps/Files/tests/run.sh
  ```
- Host Python verification (including `VibeOSRamsDocumentsUIRes` overlayable & full-style checks):
  ```bash
  ./vos test
  ```
- Host Robolectric Native Graphics (RNG) 14-screen golden screenshot diffs and interactive UI flow:
  ```bash
  ./vos shell bash vendor/vibeos/apps/Files/robotests/run.sh
  ```

## On-Device Verification

```bash
adb shell pm query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -i -E "files|documentsui"
adb shell appops get org.vibeos.files MANAGE_EXTERNAL_STORAGE
adb shell am start -a android.intent.action.OPEN_DOCUMENT -t "*/*"
```

## Not Done Yet

- On-device verification on OnePlus 15R (`macan`) covering live FUSE `/storage/emulated/0` access,
  Release 18 -> 19 OTA `DocumentsUI` `PreBootReceiver` launcher hiding, and third-party SAF
  `ACTION_OPEN_DOCUMENT` persistable URI grants.
