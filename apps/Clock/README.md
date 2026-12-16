# RamsClock (`org.vibeos.clock`)

Standalone, Direct Boot aware RamsOS Clock app (alarms, timer, and stopwatch) replacing AOSP `DeskClock` and `AlarmClock`.

## What It Is

- **Package & overrides:** `org.vibeos.clock` (`vendor/vibeos/apps/Clock/`), `overrides: ["DeskClock", "AlarmClock"]`, `product_specific: true`, `certificate: "platform"`, built strictly on `RamsDesignSystem` with zero Material dependencies.
- **Direct Boot safe (`android:directBootAware="true"`):**
  - All alarms, running timer state, and stopwatch state are stored in Device-Protected storage (`Context.createDeviceProtectedStorageContext()` via `ClockStorage.kt`), so alarms survive reboots and ring before first PIN unlock (BFU).
  - `AlarmBootReceiver` reschedules the earliest armed alarm on `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `LOCALE_CHANGED`, and `MY_PACKAGE_REPLACED` via `AlarmManager.setAlarmClock()`.
- **All 8 storybook screens (`ClockScreens.kt`):**
  - `clock-alarms` & `clock-alarms-empty`: `Next` summary (`"Mon 06:45, in 10 h 35 min"`), `62 dp` dual-action alarm rows (touch time/text to edit, right-edge Braun `Toggle` to arm), `Timer` / `Stopwatch` `PairRow`, `"N alarms"` + `New alarm`.
  - `clock-alarm` + inner details page: `88 sp` Light `LargeFigure` filled right-to-left via the unified 5-row `Keypad`, 7 `Mo`..`Su` `LightButton`s, label/sound/snooze inner page (`ClockAlarmDetailsContent`), red `Delete` at footer left, `Save` at footer right.
  - `clock-timer` & `clock-timer-running`: `HH:MM:SS` `LargeFigure` with `"hours"`, `"minutes"`, `"seconds"` sub-labels, right-to-left `Keypad` entry, `"Rings at HH:MM"`, `ClockForegroundService` keeping countdown accurate while backgrounded.
  - `clock-stopwatch` & `clock-stopwatch-stopped`: `HH:MM:SS` `LargeFigure`, `"Started at HH:MM"` / `"Stopped at HH:MM"`, red `Reset` at footer left only when stopped, `Start`/`Stop` at footer right.
  - `clock-ringing` (`ClockRingingActivity` + `AlarmRingingService`): `showWhenLocked="true"` + `turnScreenOn="true"` `fullScreenIntent` activity (`Notification.CATEGORY_ALARM`, suppressed from `RamsLedgerLib`), `STREAM_ALARM` audio + alarm vibration, `Light(true)` + label, `Snooze` in `PairRow` left, `Stop` at footer right.
- **Standard `AlarmClock` API (`HandleApiCallsActivity`):** handles `SET_ALARM`, `SET_TIMER`, `SHOW_ALARMS`, `SHOW_TIMERS`, `DISMISS_ALARM`, `SNOOZE_ALARM`, and `DISMISS_TIMER`.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsClock RamsClockRoboTests
```

## How to Test

- **Pure-JVM unit tests + manifest/Soong checks (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric Direct Boot (BFU), AlarmManager, API-intent, and Native Graphics (RNG) screenshot tests (all 8 screens at `1272 x 2800` `macan` resolution):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Clock/robotests/run.sh
  ```

## What Is Not Done Yet

- Product image wiring into `vendor/vibeos/ui/rams.mk` (owned by Phase 5 wiring task `P5.7`).
- On-device verification on OnePlus 15R (`macan`): scheduling an alarm, rebooting into BFU before PIN unlock, and verifying `ClockRingingActivity` wakes the screen and plays `STREAM_ALARM` audio on time.
