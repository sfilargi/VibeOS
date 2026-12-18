# VibeOSUpdater (`org.vibeos.updater`)

Privileged system OTA updater for VibeOS, built with Jetpack Compose on the VibeOS v5 design system (`RamsDesignSystem`, `com.vibeos.ui.*`, `Theme.VibeOS`, Inter 4.1, zero Material).

## What changed (v5 UI migration)
- Replaced all legacy RamsOS (`org.vibeos.rams.design.*`, `Theme.RamsOS`) UI calls in `UpdaterActivity.kt`, `AndroidManifest.xml`, and `robotests/robo-manifest.xml` with the VibeOS v5 design system (`Theme.VibeOS`, `VibeTheme`, `ListScreen`, `ScreenHeader`, `SectionLabel`, `ListRow`, `IconBadge`, `RowValue`, `VibeText`, `BottomFloating`, `PillButton`, `vibeOutline`, `cssBorderInset`, `blackHalo`).
- Preserved all real OTA backend behaviour intact: `Engine.java` (`update_engine` Binder + readiness `CountDownLatch`), `CheckJobService.java` (daily `JobScheduler` check + backoff reschedule on transient `IOException`/timeout), `Releases.java`, `BootReceiver.java`, `PowerManager.reboot(null)`, `onSaveInstanceState`, and SELinux `vibeos_updater_app.te`.
- No v5 HTML mockup exists for Updater; the screen follows the closest v5 Settings and Files mockups:
  - **Header**: `SetAbout` / `SetSystem` (`ScreenHeader` with 48 dp `HeaderNav.back` and 30 sp `titleLarge`).
  - **Summary hero**: `SetSecurity` / `SetAbout` / `SetBattery` (`SettingsBSummary` pattern: 56 sp `displayLarge` headline, 16 sp tabular live-region status caption, optional 14 sp muted secondary note, hairline divider; orange `#F26B1F` accent for error state).
  - **Active transfer meter**: `FilesHome` storage bar pattern (16 dp outlined capsule with `cssBorderInset()` inner padding and `#F26B1F` orange fill, shown only while `UpdateEngine` reports `DOWNLOADING`, `VERIFYING`, or `FINALIZING` progress; zero spinners or Material progress bars).
  - **Device details**: `SetAbout` / `SetSecurity` (`SectionLabel("This phone", top = 20.dp)` + `ListRow`s with 44 dp `IconBadge(VibeIcons.Info)` / `IconBadge(VibeIcons.Refresh)` and `RowValue` for channel).
  - **Primary action**: `BottomFloating` + `PillButton` (filled cream with `blackHalo` when enabled; dimmed outlined with merged `disabled()` semantics while busy).

## Deviations from mockups
- No dedicated v5 HTML mockup exists for System update; layout and tokens are composed strictly from the closest v5 Settings (`SetAbout`, `SetSecurity`, `SetBattery`, `SetSystem`) and `FilesHome` patterns.
- `Current build` uses a 76 dp `ListRow` with `RowSubtitle` (tabular) instead of a trailing `RowValue` so the full `"VibeOS <ver> · build <id> · slot <_a|_b>"` string never truncates on `424 dp` (`macan`).

## Build
```sh
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build VibeOSUpdater VibeOSUpdaterRoboTests
```

## Test
- Host unit & Robolectric Native Graphics (`1272 x 2800` @ 480 dpi) screenshot suite (captures `UpdaterIdle`, `UpdaterUpToDate`, `UpdaterAvailable`, `UpdaterDownloading`, `UpdaterReady`, `UpdaterError` under `out/host/linux-x86/rams-screenshots/updater/v5-captures/`):
  ```sh
  ./vos shell bash vendor/vibeos/apps/Updater/robotests/run.sh
  ```
- Host repository & manifest checks:
  ```sh
  ./vos test
  ```

## On-phone checks (`macan`)
No physical device (`adb`) access exists in the build environment. After flashing `macan`, verify on hardware:
1. Launch from `Settings -> System -> System update` (or `Settings -> Security and privacy -> System updates`) or via `adb shell am start -a android.settings.SYSTEM_UPDATE_SETTINGS`. Confirm pure `#000000` background with zero light flash during activity startup (`Theme.VibeOS`).
2. Tap `Check now` and verify live status transitions (`Checking` -> `Up to date` or `Available`, or orange `Failed` when offline) and disabled pill state while checking.
3. With an available release, tap `Install`, verify `UpdateEngine` byte/percent updates (`Downloading`, `Verifying`, `Finishing`) animate the 16 dp orange progress meter cleanly at 120 Hz and survive leaving and re-entering the activity.
4. Once `Installed`, tap `Restart` and verify clean slot switch reboot via `PowerManager.reboot(null)`.
5. Trigger the background check job (`adb shell cmd jobscheduler run -f org.vibeos.updater 1` and `adb logcat -d -s VibeOSUpdater`) to confirm immediate `update_engine` latch release and reschedule on transient offline `IOException`.
