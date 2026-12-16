# VibeOSUpdater (`org.vibeos.updater`)

Privileged system OTA updater for VibeOS, reskinned to Jetpack Compose on `RamsDesignSystem` (Phase 4, Task P4.2).

## What it is
- `UpdaterActivity.kt` / `MainActivity` (`android.settings.SYSTEM_UPDATE_SETTINGS`): RamsOS Compose screen with `Header("System update", back = "About the phone")`, `FactRow`s for current build and channel, plain-sentence progress (`"Downloading · 412 MB of 1.4 GB"`, zero spinners or progress bars), and a single fixed-width `ForwardButton` (`Check now`, `Install`, or `Restart`).
- `UpdaterUiState.kt`: Pure-Kotlin state model, byte formatter, and `UpdateEngine` status/error reducer.
- `CheckJobService.java`, `Engine.java`, `Releases.java`, `BootReceiver.java`, and `vibeos_updater_app.te` are preserved intact.

## Build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build VibeOSUpdater VibeOSUpdaterRoboTests
```

## Test
- Host unit & Robolectric Native Graphics (`1272 x 2800` @ 480 dpi) screenshot suite:
  ```sh
  ./vos shell bash vendor/vibeos/apps/Updater/robotests/run.sh
  ```
- Host repository & manifest checks: `./vos test`
- SELinux policy check: `./vos blobs policy-check macan`

## Use on device
- Launched from `RamsSettings -> About the phone -> System update`, or via:
  ```sh
  adb shell am start -a android.settings.SYSTEM_UPDATE_SETTINGS
  ```

## Not done yet
- On-device verification of live OTA download/verify/restart flow on `macan`.
