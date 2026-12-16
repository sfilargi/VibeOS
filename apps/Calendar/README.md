# RamsCalendar (`org.vibeos.calendar`)

Standalone RamsOS Calendar app for VibeOS (Phase 5, Task `P5.4`), overriding AOSP `Calendar` (`overrides: ["Calendar"]`) while keeping system `CalendarProvider` (`content://com.android.calendar`) intact for `RamsLauncher` / `RamsLockscreen` `Next` event queries and third-party sync (e.g. DAVx5).

## What It Is

Built strictly on `RamsDesignSystem` (zero Material dependencies, `#F2F2F0` Paper surface, `Theme.RamsOS`), implementing all 8 storybook screens from `mockup/apps/Calendar.kt` plus unified 1-step soft `Delete` (`Put back`) and 2-step permanent `Erase`:

- **Month (`calendar-month`)**: `Next` commitment row, symmetric Monday-first 7-column month table (`20 × 2 dp` ink bar above today, `4 dp` ink dot below days with events), month-stepping `PairRow` (`Nov 2026` / `Jan 2027`, no horizontal swipe), `"N events"` footer count, optional `Deleted` `PageRow` when soft-deleted events exist, and `New event` forward act.
- **Day (`calendar-day`, `calendar-day-empty`)**: `TimeRow` list (`All day` or `HH:mm`, live `"Now, until HH:mm"` wording), day-stepping `PairRow` (`Sat 12` / `Mon 14`), `"No events."` empty state.
- **Event detail (`calendar-event`)**: untitled header, `Name`, plain facts (`When`, `Where`, `With`, `Repeats`, `Alert`, `Note`), `Edit` `PageRow`, and red `Delete` side act at footer left.
- **New / Edit form (`calendar-new`, `calendar-new-empty`)**: filled `FormField`s (`Title`, `Place`), `Day` / `Starts` / `Ends` `PageRow`s, `All day` `SwitchRow`, `Repeats` (`Once / Weekly / Monthly / Yearly` → RFC 5545 `RRULE` + `DURATION`) and `Alert` (`None / 15 min / 1 hour / 1 day` → `CalendarContract.Reminders`) `Choice`s, `BackNote`, and `Save`.
- **Start / End time entry (`calendar-starts`)**: right-to-left `88 sp` Light `LargeFigure` under the unified 5-row round-ended `Keypad`.
- **Day picker (`calendar-pick-day`)**: Monday-first month table with `Light(true)` left of the chosen day.
- **Soft-`Deleted` & 2-step `Erase`**: `Delete` snapshots the event into local SQLite (`rams_calendar_deleted.db`) and removes it from `CalendarProvider` immediately; `Put back` restores it into `CalendarProvider`; `Erase` permanently wipes deleted snapshots after explicit step-2 confirmation.
- **Reminders (`CalendarReminderReceiver`)**: receives `android.intent.action.EVENT_REMINDER` from `CalendarProvider`, queries `CalendarAlerts`, and posts `Notification.CATEGORY_REMINDER` notifications routed to `Ledger` (`From machines`). `org.vibeos.calendar` is marked `stopped="false"` in `vendor/vibeos/ui/config/sysconfig-vibeos-rams.xml` so reminders work from first boot.

## How to Build

```bash
flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_macan-cp4a-userdebug \
  ./vos build RamsCalendar RamsCalendarRoboTests
```

## How to Test

```bash
# Pure-JVM month-grid, RRULE/DURATION, keypad buffer, and formatting tests + manifest/config checks
./vos test

# Host Robolectric Native Graphics (8-screen golden diff + CalendarProvider + Reminder + UI flow)
./vos shell bash vendor/vibeos/apps/Calendar/robotests/run.sh
```

## What Is Not Done Yet

- Product image wiring (`PRODUCT_PACKAGES += RamsCalendar` in `vendor/vibeos/ui/rams.mk` is owned by Phase 5 task `P5.7`).
- On-device verification on OnePlus 15R (`macan`) confirming live `CalendarProvider` sync with `RamsLauncher` Home / `RamsLockscreen` `Next` event rows and live `EVENT_REMINDER` delivery into `Ledger`.
