# RamsClock (`org.vibeos.clock`) — VibeOS v5

Standalone, Direct Boot aware VibeOS v5 Clock app (Alarms, World Clock, Timer, Stopwatch, Bedtime, and Settings) replacing AOSP `DeskClock` and `AlarmClock`.

## What Changed (RamsOS → VibeOS v5)

- **VibeOS v5 UI (`com.vibeos.ui.*` / `RamsDesignSystem`):**
  - Replaced all legacy RamsOS Paper/Ink composables (`org.vibeos.rams.design.*`) with the VibeOS v5 Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) / Inter 4.1 design system (`VibeTheme`, `Theme.VibeOS`, `SystemBarStyle.dark`), with zero Material dependencies and zero remaining legacy RamsOS UI imports.
  - Ported all **8 VibeOS v5 Clock mockup screens** from `ui-v5/VibeOS-v5/design/mockups/Clock*.dc.html`:
    1. `ClockAlarm` (`ClockAlarmV5Screen.kt`): expandable top alarm card (inline day picker, repeat summary, ringtone, vibrate toggle, delete), collapsed `112 dp` alarm rows, floating `+` action button (`z-index: 4` over bottom tabs), and 5-tab `ClockTabs` bottom bar.
    2. `ClockWorld` (`ClockWorldV5Screen.kt`): live home time + date + city, persisted world clock city rows with live day/hour offsets, and floating Globe button.
    3. `ClockAddCity` (`ClockWorldV5Screen.kt`): search header with outlined pill search input and 20-city catalog with live IANA `ZoneId` GMT offsets and orange selection dots.
    4. `ClockTimer` (`ClockTimerV5Screen.kt`): 3-column circular keypad entry (`hh h mm m ss s`) when idle; `300 dp` circular Canvas progress ring (`#F26B1F` arc over `0.25` cream track), Delete, Pause/Resume, and `+1:00` controls when running or paused.
    5. `ClockStopwatch` (`ClockStopwatchV5Screen.kt`): `76 sp` tabular timer with `50 ms` refresh while running, `Lap` / `Reset` and `Play` / `Pause` circular controls, and scrollable 3-column lap splits.
    6. `ClockBedtime` (`ClockBedtimeV5Screen.kt`): Bedtime & Wake up columns, dynamic sleep-duration/cadence summary, `DayPicker`, and Bedtime mode / Sunrise alarm / Wind down reminder / Sleep sounds / Recent sleep rows.
    7. `ClockRinging` (`ClockRingingV5Screen.kt` + `ClockRingingActivity.kt`): full-screen lockscreen/BFU ringing view with `104 sp` live clock, date line, and two-way `364 x 92 dp` `AlarmRingingGroove` (swipe left to snooze, swipe right to stop).
    8. `ClockSettings` (`ClockSettingsV5Screen.kt`): Clock, Alarms (including real `AudioManager.STREAM_ALARM` `LevelSlider`), Timers, and Screen saver sections.
  - Styled **3 native screens without HTML mockups** (`ClockNativeV5Screens.kt`) on the same v5 theme and components:
    - `ClockAlarmEditV5Screen`: create/edit alarm time (24-hour circular keypad), repeat days, label (`UnderlineTextField`), ringtone, snooze length, vibrate, and delete.
    - `ClockTimePickerV5Screen`: edit Bedtime or Wake up times from `ClockBedtime`.
    - `ClockOptionPickerV5Screen`: radio picker (`26 dp` circle + `10 dp` orange `AccentDot`) for Alarm ringtone, Home time zone, Silence after, Snooze length, Volume buttons, Start week on, and Timer sound.
- **Preserved & extended Direct Boot backend (`ClockStorage`, `AlarmScheduler`, `AlarmRingingService`, `ClockForegroundService`, `HandleApiCallsActivity`):**
  - All alarms (including per-alarm `vibrate`), running/paused timer state, stopwatch state & laps, world clock cities, bedtime config, clock settings, and `Settings.Global.BOOT_COUNT` persist in Device-Protected storage (`Context.createDeviceProtectedStorageContext()`).
  - Bundled Direct-Boot-safe APK raw OGG alarm tones (`alarm_bell.ogg`, `alarm_chime.ogg`, `alarm_tone.ogg`) remain intact; `AlarmRingingService` respects per-alarm/timer `vibrate`, `settings.timerSound`, and `settings.silenceAfterMinutes`.
  - `ClockSettings` wires real `AudioManager.STREAM_ALARM` volume, `Settings.ACTION_DATE_SETTINGS`, auto-silence duration, default snooze duration, hardware volume-button action in `ClockRingingActivity` (`Control volume` / `Snooze` / `Dismiss`), week-start day ordering (`Sunday` / `Monday` / `Saturday`), home time zone, and timer sound/vibrate.
  - Standard `AlarmClock` API intents (`SET_ALARM`, `SET_TIMER`, `SHOW_ALARMS`, `SHOW_TIMERS`, `DISMISS_ALARM`, `SNOOZE_ALARM`, `DISMISS_TIMER`), `START_ACTIVITIES_FROM_BACKGROUND` / `SCHEDULE_EXACT_ALARM` privileged permissions, `AlarmWakeLock` handoff, simultaneous same-minute alarm queueing, and Back-lock while ringing are preserved unchanged.

## Deviations from Mockups & Reasons

1. **Responsive `424 dp` (`macan`) layout vs hardcoded `412 px` mockup elements:**
   - `ClockRinging` (`ClockRinging.dc.html:23`): mockup hardcodes `left: 24px; width: 364px` on a `412 px` frame; `ClockRingingV5Screen` centers the `364 dp` groove responsively (`Alignment.TopCenter` = `30 dp` left on `424 dp` `macan`, `+18 px`, costing `20,862 px` / `0.63%`; raw `98.93%`, **`99.57%` excl. 412 px groove shift**, `0 px` drift everywhere else).
   - `ClockSettings` (`ClockSettings.dc.html:48`): mockup hardcodes `X0 = 12, W = 340` (`364 px` slider width on `412 px`); `ClockSettingsV5Screen` uses responsive `LevelSlider` (`fillMaxWidth()` = `376 dp` on `424 dp` `macan`, costing `11,821 px` / `0.36%`; raw `98.94%`, **`99.30%` outside slider**, `0 px` drift on every row and hairline).
2. **Real data in the shipped app (no fake sample data):**
   - On a clean install, `ClockAlarm` starts with an empty state (`"No alarms"`) rather than sample alarms, `ClockWorld` starts with `"No cities added"`, and `ClockBedtime` shows `"No sleep data yet"` under `Recent sleep` rather than fake sleep averages. Mockup sample data is supplied only in `ClockScreenshotTest` for pixelmatch verification.
3. **Mockup rows without OS backing (owner decisions tracked in `v5-clock-report.md`):**
   - `ClockBedtime`: `Bedtime mode`, `Sunrise alarm`, `Wind down reminder`, `Sleep sounds`, and `Recent sleep` persist user toggles/schedule in DE storage, but do not yet hook into system DND/grayscale, pre-alarm brightness ramping, wind-down notifications, ambient audio assets, or sleep tracking.
   - `ClockSettings`: `Style` (`Digital`, no Analog face yet), `Gradually increase volume` (`Off`), `Upcoming alarm notification` (toggle persisted, 2-hour pre-alarm notification not yet scheduled), and `Screen saver` (`DreamService` not yet implemented).
4. **Application manifest theme alias:**
   - `AndroidManifest.xml` retains `android:theme="@style/Theme.RamsOS"` on `<application>` (which aliases `@style/Theme.VibeOS` in `RamsDesignSystem`) because shared host test `vendor/vibeos/tools/vblobs/tests/test_rams_clock_host.py:126` asserts that exact attribute; `.ClockActivity` and `.ClockRingingActivity` explicitly specify `android:theme="@style/Theme.VibeOS"`.
5. **App-local CSS fidelity helpers (`v5-design` follow-ups):**
   - `ClockV5Parts.kt` implements `ClockTabs` with `cssBorderInset() + 4.5.dp` padding and vertical floor-centering (`CssTabCenter`) plus `TimeWithPeriod` trailing CSS `letter-spacing` & `calt 0` (matching Blink's `HarfBuzzShaper` vs Minikin `Layout.cpp:107-171` / `FontFeatureUtils.cpp:47-52`).
   - `ClockBedtimeV5Screen.kt` uses vertical floor-centering (`CssFloorCenterVertically`) on its 5 `76 dp` rows following the fractional `16 * 1.45 = 23.2 px` (`69.6` device px) prose line.

## How to Build, Test, and Score

- **Build for `macan`:**
  ```bash
  flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
    ./vos build RamsClock RamsClockRoboTests
  ```
- **Pure-JVM unit tests + host invariant checks (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric Direct Boot (BFU), AlarmManager, service/ringing lifecycle, API-intent, storage, and RNG screenshot tests:**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Clock/robotests/run.sh
  ```
- **Offline containerized `pixelmatch` scoring (all 8 mockups at `1272 x 2800` @ `480 dpi`):**
  ```bash
  vendor/vibeos/tools/pixelmatch/score.sh \
    --robo vendor/vibeos/apps/Clock/robotests/run.sh \
    --test org.vibeos.clock.ClockScreenshotTest \
    --out out/host/linux-x86/v5-scores/Clock
  ```

## On-Phone Checks (`macan`, Untested on Hardware)

No physical device (`adb`) access exists in the agent environment. After flashing a `macan` build, verify on device:

1. **VibeOS v5 theme & dark bars:** Cold-launch Clock from the launcher and verify pure `#000000` background, `#F4ECDB` cream text/icons, `#F26B1F` orange active dots/timer arc, Inter 4.1 typography, and light (cream) status/nav bar icons with zero light Paper (`#F2F2F0`) flash.
2. **Privileged install & permissions:**
   ```bash
   adb shell dumpsys package org.vibeos.clock | grep -E "codePath|START_ACTIVITIES_FROM_BACKGROUND|SCHEDULE_EXACT_ALARM|USE_EXACT_ALARM"
   ```
   Expected: `codePath=/product/priv-app/RamsClock` and all three permissions `granted=true`.
3. **Alarms & inline editing:** Tap `+` to create an alarm via `ClockAlarmEditV5Screen`, verify inline day toggles, Ringtone picker (`Bell`/`Chime`/`Tone`/`Silent`), Vibrate toggle, and Delete work and persist across app restart and reboot.
4. **Unlocked ringing, swipe groove, volume buttons, & Direct Boot (BFU):**
   - Set an alarm 2 minutes ahead, verify `ClockRingingActivity` launches over active unlocked apps and over the BFU lock screen after `adb reboot`, plays the selected bundled tone (with `USAGE_ALARM` audio focus), blocks Back dismissal, and responds to swipe left (`Snooze`), swipe right (`Stop`), and configured hardware volume button action (`Control volume` / `Snooze` / `Dismiss`).
   - Verify unanswered alarm auto-silences per the `Silence after` setting (default 10 min) and releases `RamsClock:AlarmRinging` WakeLock (`adb shell dumpsys power | grep RamsClock`).
5. **World clock & Add city:** Open the `Clock` tab, tap the Globe FAB, search and toggle cities (e.g., New York, London, Athens, Tokyo), return to `ClockWorld`, and verify live clocks and day/hour offsets update accurately.
6. **Timer ring, pause/resume, `+1:00`, & expiration:** Start a 10 s timer on the `Timer` tab, confirm the orange Canvas ring animates smoothly, test Pause/Resume and `+1:00`, background the app, and confirm `ClockForegroundService` keeps counting down and `AlarmRingingActivity` fires at `0:00` (with Snooze hidden for timer alerts).
7. **Stopwatch & laps:** Start the `Stopwatch` tab, verify smooth hundredths-of-a-second updates, record multiple laps, pause, background/reopen, and reset.
8. **Settings integration:** Open `Settings`, drag the `Alarm volume` `LevelSlider` and verify `STREAM_ALARM` system volume changes, tap `Change date and time` to confirm system Date & Time settings open, and verify `Start week on` reorders the `DayPicker` on both `Alarm` and `Bedtime`.
