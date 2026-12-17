# RamsClock (`org.vibeos.clock`)

Standalone, Direct Boot aware RamsOS Clock app (alarms, timer, and stopwatch) replacing AOSP `DeskClock` and `AlarmClock`.

## What It Is

- **Package & overrides:** `org.vibeos.clock` (`vendor/vibeos/apps/Clock/`), `overrides: ["DeskClock", "AlarmClock"]`, `privileged: true`, `product_specific: true`, `certificate: "platform"`, wired via `vendor/vibeos/ui/rams.mk`, built strictly on `RamsDesignSystem` with zero Material dependencies.
- **Privileged permissions (`etc/privapp-permissions-org.vibeos.clock.xml`):**
  - `android.permission.START_ACTIVITIES_FROM_BACKGROUND`: allows `AlarmRingingService` to present `ClockRingingActivity` over active apps while unlocked even with RamsOS's `heads_up_notifications_enabled = 0` policy.
  - `android.permission.SCHEDULE_EXACT_ALARM`: paired with `USE_EXACT_ALARM` for reliable `setAlarmClock()` and `setExactAndAllowWhileIdle()` scheduling.
- **Direct Boot safe (`android:directBootAware="true"`):**
  - All alarms, running timer state, stopwatch state, and `Settings.Global.BOOT_COUNT` are stored in Device-Protected storage (`Context.createDeviceProtectedStorageContext()` via singleton `ClockStorage.getInstance()`), so alarms survive reboots and ring before first PIN unlock (BFU).
  - Bundled APK raw OGG tones (`res/raw/alarm_bell.ogg`, `res/raw/alarm_chime.ogg`, `res/raw/alarm_tone.ogg`, from Apache-2.0 AOSP alarm assets) are opened via `resources.openRawResourceFd(...)` so BFU alarms ring audibly without `MediaProvider` and each `AlarmSound` choice plays a distinct tone.
  - `AlarmBootReceiver` reschedules the earliest armed alarm on `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `LOCALE_CHANGED`, and `MY_PACKAGE_REPLACED`, and clears pre-boot running timer/stopwatch state only when `Settings.Global.BOOT_COUNT` increments (preserving BFU-started timers/stopwatches across `BOOT_COMPLETED` and ignoring spoofed explicit boot intents).
- **Ringing lifecycle & reliability:**
  - `AlarmTriggerReceiver` acquires a shared `AlarmWakeLock` before starting `AlarmRingingService` and collects all enabled alarms due in the same trigger minute (ordering audible alarms before `SILENT`) so simultaneous alarms ring sequentially with their own label, tone, and snooze duration.
  - `AlarmRingingService` requests `AUDIOFOCUS_GAIN_TRANSIENT` with `USAGE_ALARM`, abandons focus on stop, auto-silences unanswered alerts after 10 minutes (matching AOSP DeskClock), posts a `CATEGORY_ALARM` notification with both `fullScreenIntent` and `contentIntent`, and publishes `activeAlert: StateFlow<RingingAlert?>`.
  - `ClockRingingActivity` blocks Back/predictive-back dismissal while ringing and observes `AlarmRingingService.activeAlert` so external Stop/Snooze actions or auto-silence immediately close it and clear `FLAG_KEEP_SCREEN_ON`.
  - `ClockForegroundService` always fulfills the `startForeground()` contract before `stopForeground()` / `stopSelf()` when state becomes idle before `onStartCommand()` executes.
- **All 8 storybook screens (`ClockScreens.kt`):**
  - `clock-alarms` & `clock-alarms-empty`: `Next` summary (`"Mon 06:45, in 10 h 35 min"`), `62 dp` dual-action alarm rows (touch time/text to edit, right-edge Braun `Toggle` to arm), `Timer` / `Stopwatch` `PairRow`, `"N alarms"` + `New alarm`.
  - `clock-alarm` + inner details page: `88 sp` Light `LargeFigure` filled right-to-left via the unified 5-row `Keypad` (with pristine-buffer replacement when editing an existing alarm), 7 `Mo`..`Su` `LightButton`s, label/sound/snooze inner page (`ClockAlarmDetailsContent`), red `Delete` at footer left, `Save` at footer right.
  - `clock-timer` & `clock-timer-running`: `HH:MM:SS` `LargeFigure` with `"hours"`, `"minutes"`, `"seconds"` sub-labels, right-to-left `Keypad` entry, `"Rings at HH:MM"`, `ClockForegroundService` keeping countdown accurate while backgrounded.
  - `clock-stopwatch` & `clock-stopwatch-stopped`: `HH:MM:SS` `LargeFigure`, `"Started at HH:MM"` / `"Stopped at HH:MM"`, red `Reset` at footer left only when stopped, `Start`/`Stop` at footer right.
  - `clock-ringing` (`ClockRingingActivity` + `AlarmRingingService`): `showWhenLocked="true"` + `turnScreenOn="true"`, `Light(true)` + label, `Snooze` in `PairRow` left, `Stop` at footer right.
- **Standard `AlarmClock` API (`HandleApiCallsActivity`):** handles `SET_ALARM`, `SET_TIMER`, `SHOW_ALARMS`, `SHOW_TIMERS`, `DISMISS_ALARM`, `SNOOZE_ALARM`, and `DISMISS_TIMER`.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsClock RamsClockRoboTests
```

## How to Test

- **Pure-JVM unit tests + manifest/privapp/Soong checks (`./vos test`):**
  ```bash
  ./vos test
  ```
- **Host Robolectric Direct Boot (BFU), AlarmManager, service/ringing lifecycle, API-intent, and Native Graphics (RNG) screenshot tests (all 8 screens at `1272 x 2800` `macan` resolution):**
  ```bash
  ./vos shell bash vendor/vibeos/apps/Clock/robotests/run.sh
  ```

## On-Phone Verification (`macan`)

1. **Privileged install & permissions:**
   ```bash
   adb shell dumpsys package org.vibeos.clock | grep -E "codePath|START_ACTIVITIES_FROM_BACKGROUND|SCHEDULE_EXACT_ALARM|USE_EXACT_ALARM"
   ```
   Expected: `codePath=/product/priv-app/RamsClock` and all three permissions `granted=true`.
2. **Unlocked alarm & timer UI + Back lock:**
   - Keep the phone unlocked inside another app (e.g., Settings or Notes), set a 10 s timer and a 1-minute alarm.
   - Expected: `ClockRingingActivity` appears automatically over the active app, plays audible alarm audio (pausing background media via `USAGE_ALARM` audio focus), ignores Back swipes, and stops cleanly when tapping `Stop` or `Snooze`.
3. **Distinct alarm tones & Direct Boot (BFU) ringing:**
   - Create alarms with `Bell`, `Chime`, and `Tone`, schedule one 2 minutes ahead, reboot (`adb reboot`), and leave the phone at the BFU PIN screen.
   - Expected: the alarm wakes the screen over the BFU lock screen and rings audibly with the selected bundled tone (not silent).
4. **Same-minute alarms & auto-silence:**
   - Arm two alarms for the same minute (`Alarm A` and `Alarm B`); verify stopping `Alarm A` immediately rings `Alarm B`.
   - Leave a test alarm unanswered for 10 minutes; verify `AlarmRingingService` stops audio/vibration, releases `RamsClock:AlarmRinging` WakeLock (`adb shell dumpsys power | grep RamsClock`), and closes `ClockRingingActivity`.
5. **BFU timer across unlock & rapid Start→Stop:**
   - Start a 2-minute timer while unlocked or before unlock, unlock the phone (firing `BOOT_COMPLETED`), and confirm the timer keeps running.
   - Rapidly tap `Start` then `Stop` on Timer/Stopwatch and check `adb logcat -d | grep ForegroundServiceDidNotStartInTimeException` returns no matches.
6. **Exact alarm scheduling & diagnostics (W-42):**
   - Schedule an alarm and a timer, then run `adb shell dumpsys alarm | grep org.vibeos.clock` and `adb logcat -d -s RamsClockScheduler RamsClockRinging RamsClock:AlarmRinging`.
   - Expected: alarm is registered via `setAlarmClock`, timer via `setExactAndAllowWhileIdle` (no silent downgrade to inexact `setAndAllowWhileIdle`), and any audio/vibrator/wakelock error is logged explicitly.
