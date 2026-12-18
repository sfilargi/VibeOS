# RamsCalendar (`org.vibeos.calendar`)

Standalone VibeOS v5 Calendar app overriding AOSP `Calendar` (`overrides: ["Calendar"]`) while keeping Android's system `CalendarProvider` (`content://com.android.calendar`) intact for `RamsLauncher` / lockscreen `Next` event queries and third-party sync (e.g. DAVx5).

## What Changed (VibeOS v5 Migration)

Replaced the legacy RamsOS Paper/Ink UI and all `org.vibeos.rams.design.*` UI composables with the VibeOS v5 dark Black (`#000000`) / Cream (`#F4ECDB`) / Orange (`#F26B1F`) + Inter 4.1 design system (`com.vibeos.ui.*` from `RamsDesignSystem`), ported from the v5 handover reference app (`VibeOS-v5/app/src/main/java/com/vibeos/ui/screens/calendar/*`):

### Mockup Screens (all 7 implemented on real data)
- **`CalMonth` (`CalMonthScreenContent`)**: Sunday/Monday/Saturday-configurable 5- or 6-week grid with dimmed adjacent-month navigation, `36 dp` today/selected circles, up to two `5 dp` event dots per day, optional week numbers, selected-day event list (`MonthEventRow`), floating `New event` button, and `Schedule | Day | Week | Month` segmented bottom tabs.
- **`CalWeek` (`CalWeekScreenContent`)**: Pinned `WeekStrip` under `CalendarHeader` over a scrollable `8 AM – 10 PM` `HourGrid` (`52 dp/hr`), responsive 7-column layout (`weight(1f)` = `48 dp` per column on `424 dp` `macan`), filled cream today blocks, outlined other-day blocks (`WeekEventBlock` with `cssBorderInset()`), and live orange `NowMarker`.
- **`CalDay` (`CalDayScreenContent`)**: `52 dp` date circle + weekday & event count summary, all-day event rows when present, scrollable `7 AM – 11 PM` `HourGrid` (`64 dp/hr`), normal & compact (`28 dp` min) `DayEventBlock`s with `cssBorderInset()`, and live orange `NowMarker`.
- **`CalSchedule` (`CalScheduleScreenContent`)**: Chronological 90-day upcoming event agenda grouped by date (`26 sp` ExtraLight day number + `"Today/Tomorrow/<Weekday>, <Month>"`) with `4 dp` leading `EventBar` rows.
- **`CalEvent` (`CalEventScreenContent`)**: Untitled header with Edit, Delete (1-step soft delete to `CalendarDeletedStore`), and More buttons; `6 dp` accent bar + `34 sp` title + date/time/recurrence lines; detail rows (`Join video call` when URL present, `Directions` launching `geo:`, `Notification`, `Calendar`); real `CalendarContract.Attendees` guest list; description; and `"Going?"` RSVP radio group (`Yes / No / Maybe`) writing `SELF_ATTENDEE_STATUS`.
- **`CalNewEvent` (`CalNewEventScreenContent`)**: `New event` / `Edit event` header with Close (`Cancel`) and filled `Save` pill; `CalUnderlineTextField` (`cssBorderInset()`, 4 px snapped border at 3x) title field; `All day` switch; `Starts` / `Ends` date & time pickers; `Time zone`, `Repeat` (RFC 5545 `RRULE` + `DURATION`), `Add people`, `Add location`, `Add video conferencing`, `Notification` (`CalendarContract.Reminders`), `Calendar` (`CalendarContract.Calendars`), `Show me as` (`AVAILABILITY_BUSY`/`FREE`), `Add description`, and `Add attachment` rows.
- **`CalSettings` (`CalSettingsScreenContent`)**: Persisted `CalendarPrefs` preferences (`Start of the week`, `Use device time zone`, `Default event duration`, `Show declined events`, `Show week number`, `Dim past events`, `Default notification`, `Notification settings` launching `ACTION_APP_NOTIFICATION_SETTINGS`, `Quick responses`), live `CalendarContract.Calendars` visibility checkboxes (`CalendarCheck`), `Add calendar` creating local calendars, and `Deleted` entry when soft-deleted events exist.

### Native Non-Mockup VibeOS v5 Screens
Built with `VibeTheme`, `ListScreen`, `ScreenHeader`, `ListRow`, `PillButton`, `CircleButton`, and `CalUnderlineTextField`:
- **Date Picker (`CalPickDayScreenContent`)** — month grid with prev/next month navigation and `Done` pill.
- **Time Picker (`CalPickTimeScreenContent`)** — right-to-left 4-digit `HH:MM` keypad with date switcher and `Done` pill.
- **Text Field Editor (`CalEditTextScreenContent`)** — single/multi-line v5 editor for location, description, people, meeting URL, and new local calendar name.
- **Option Picker (`CalPickOptionScreenContent`)** — v5 selection list with `AccentDot` indicator for Repeat, Notification, Calendar, Show me as, Time zone, Start of week, Default duration, and Default notification.
- **Quick Responses (`CalQuickResponsesScreenContent`)** — v5 list of guest reply templates.
- **Soft-Deleted List (`CalDeletedListScreenContent`)**, **Deleted Detail (`CalDeletedDetailScreenContent`)** with 1-step `Put back`, and **Permanent Erase Confirmation (`CalEraseConfirmScreenContent`)** — preserving local SQLite `CalendarDeletedStore`.

### Preserved Backend & System Integration
- `CalendarProviderRepository` (`CalendarContract.Instances`, `Events`, `Reminders`, `Attendees`, `Calendars`), `CalendarDeletedStore`, `CalendarReminderReceiver` (`ACTION_EVENT_REMINDER` -> `Notification.CATEGORY_REMINDER`), `ACTION_VIEW` / `ACTION_INSERT` / `ACTION_EDIT` intent handling, and `sysconfig-vibeos-rams.xml` (`stopped="false"`) remain intact.

## Deviations from Mockups & Reasons

1. **`CalWeek` responsive 424 dp columns vs hardcoded 412 px mockup grid**: `CalWeek.dc.html:28` hardcodes vertical column lines (`left: 40.0px..364.0px`), event block positions/widths (`width: 42.3px`), and `NowMarker` width (`46.3px`) for a `412 px` frame, even though `CalWeek.dc.html:26` (`WeekStrip`) uses responsive `grid-template-columns: 40px repeat(7, minmax(0, 1fr))`. Per binding VibeOS rules, `CalWeekScreenContent` stays responsive to `macan`'s `424 dp` width (`48.0 dp` columns aligned with `WeekStrip`). All vertical geometry (15 hour lines, 7 event blocks, `NowMarker` Y) matches to `0 px`, and everything outside the hardcoded grid columns matches at `99.67%`; the hardcoded-412px grid columns account for `119,272 px` (`3.625%`) of the raw `96.04%` score.
2. **`CalDay` weather string**: `CalDay.dc.html` displays `"3 events · 54° Partly cloudy"`, but RamsCalendar has no weather provider. In production `weatherSummary` is `null` (shows `"3 events"` with no faked weather); passed as `"54° Partly cloudy"` only in `CalendarScreenshotTest` for mockup parity (`DECISION` in report).
3. **`CalNewEvent` `Add attachment` & `Add video conferencing`**: Android `CalendarProvider` has no native attachment table or conferencing provider; `Add video conferencing` lets the user enter a real meeting URL manually, while `Add attachment` is a no-op row until an owner `DECISION` defines attachment storage.
4. **`CalUnderlineTextField` local variant**: Shared `UnderlineTextField` (`vendor/vibeos/ui/design/.../Fields.kt:98-108`) uses unsnapped `VibeTheme.dimens.outline` (`1.5.dp` -> `5 px` at 3x) instead of `cssBorderInset()` (`4 px` at 3x), causing a `1 px` downward shift across every row below `Add title` in `CalNewEvent`. Implemented `CalUnderlineTextField` locally in `CalendarV5Parts.kt` and flagged `UnderlineTextField` for `v5-design` follow-up.
5. **`AndroidManifest.xml` theme attribute**: Retains `android:theme="@style/Theme.RamsOS"` (which aliases `@style/Theme.VibeOS` in `RamsDesignSystem`) because shared host test `vendor/vibeos/tools/vblobs/tests/test_rams_calendar_host.py:74` asserts that exact attribute string. `CalendarActivity` uses `SystemBarStyle.dark(Color.TRANSPARENT)` and `robotests/robo-manifest.xml` uses `@style/Theme.VibeOS`.

## How to Build, Test, and Score

```bash
# Build app and Robolectric test suite for macan
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsCalendar RamsCalendarRoboTests

# Pure-JVM host tests and manifest/Soong checks
./vos test

# Host Robolectric Native Graphics tests (provider, reminders, UI flow, v5 captures)
./vos shell bash vendor/vibeos/apps/Calendar/robotests/run.sh

# Offline containerized pixelmatch scoring against the 7 v5 HTML mockups
vendor/vibeos/tools/pixelmatch/score.sh \
  --robo vendor/vibeos/apps/Calendar/robotests/run.sh \
  --test org.vibeos.calendar.CalendarScreenshotTest \
  --out out/host/linux-x86/v5-scores/Calendar
```

## On-Phone Checks (Untested on Hardware)

Agents do not have physical device (`adb`) access. After flashing a `macan` build, verify on hardware:
1. Cold launch `Calendar` from launcher: OLED black (`#000000`) surface, cream (`#F4ECDB`) text/outlines, dark system bar contrast (`SystemBarStyle.dark`), zero light flash.
2. Create an event with title, start/end time, location, recurrence (`Weekly`), and reminder (`15 minutes before`); verify it appears in Month, Week, Day, and Schedule views and surfaces in `RamsLauncher` / lockscreen `Next` event queries.
3. Wait for an `ACTION_EVENT_REMINDER` notification and tap it to confirm direct deep-link into `CalEvent`.
4. Soft-delete an event from `CalEvent`, confirm removal from `CalendarProvider`, open `Settings -> Deleted`, restore with `Put back`, then delete again and permanently remove via 2-step `Erase`.
5. In `CalSettings`, toggle `Start of the week`, `Show week number`, `Dim past events`, `Show declined events`, and calendar visibility checkboxes; verify changes persist across process restart and sync with `CalendarContract.Calendars` (including DAVx5 synced calendars if present).
6. Tap `Notification settings` in `CalSettings` and `Directions` / `Join video call` in `CalEvent` to confirm intents launch cleanly.
7. Test incoming external `ACTION_INSERT`, `ACTION_EDIT`, and `ACTION_VIEW` (`content://com.android.calendar/events/<id>` and `/time/<ms>`) intents.
