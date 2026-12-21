/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Pure-JVM date, month-grid, time-entry, RFC 5545 duration, and British-English formatting logic
 * for VibeCalendar.
 */
object CalendarMath {

    val WEEKDAY_HEADERS: List<String> = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

    private val MONTH_TITLE_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
    private val MONTH_BUTTON_FMT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.UK)
    private val DAY_HEADER_FMT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val DAY_BUTTON_FMT = DateTimeFormatter.ofPattern("EEE d", Locale.UK)
    private val DAY_SHORT_FMT = DateTimeFormatter.ofPattern("EEE", Locale.UK)
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

    /**
     * A Monday-first calendar grid for [yearMonth]. Days outside the month are `null`.
     * Produces 4, 5, or 6 rows depending on the month's length and starting weekday.
     */
    data class MonthGrid(
        val yearMonth: YearMonth,
        val weeks: List<List<Int?>>,
    )

    fun buildMonthGrid(yearMonth: YearMonth): MonthGrid {
        val firstOffset = yearMonth.atDay(1).dayOfWeek.mondayZeroIndex()
        val length = yearMonth.lengthOfMonth()
        val totalCells = firstOffset + length
        val weekCount = (totalCells + 6) / 7
        val weeks = (0 until weekCount).map { week ->
            (0 until 7).map { col ->
                val day = week * 7 + col - firstOffset + 1
                if (day in 1..length) day else null
            }
        }
        return MonthGrid(yearMonth = yearMonth, weeks = weeks)
    }

    /** Monday = 0, Tuesday = 1, ..., Sunday = 6. */
    fun DayOfWeek.mondayZeroIndex(): Int = this.value - 1

    fun formatMonthTitle(yearMonth: YearMonth): String = yearMonth.format(MONTH_TITLE_FMT)

    fun formatMonthButton(yearMonth: YearMonth): String = yearMonth.format(MONTH_BUTTON_FMT)

    fun formatDayHeader(date: LocalDate): String = date.format(DAY_HEADER_FMT)

    fun formatDayButton(date: LocalDate): String = date.format(DAY_BUTTON_FMT)

    fun formatTime(hour: Int, minute: Int): String =
        String.format(Locale.UK, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun formatTime(millis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(TIME_FMT)

    fun formatEventCount(count: Int): String = when {
        count <= 0 -> ""
        count == 1 -> "1 event"
        else -> "$count events"
    }

    /**
     * Formats the `Next` commitment line on the month screen: `"Mon 09:30  Design review"`.
     */
    fun formatNextEvent(event: CalendarEvent, zone: ZoneId): String {
        val start = Instant.ofEpochMilli(event.startMillis).atZone(zone)
        val day = start.format(DAY_SHORT_FMT)
        val time = start.format(TIME_FMT)
        return "$day $time  ${event.title}"
    }

    /**
     * Formats the leading margin label for a day-list row (`"All day"` or `"HH:mm"`).
     */
    fun formatDayEventTime(event: CalendarEvent, zone: ZoneId): String =
        if (event.allDay) "All day" else formatTime(event.startMillis, zone)

    /**
     * Formats the secondary quiet line on a day-list row.
     * - All-day events show only location (or `null` if blank).
     * - Timed events show `"Now, until HH:mm"` while running, or `"Until HH:mm"` otherwise,
     *   followed by `"  ·  <location>"` when a location is present.
     */
    fun formatDayEventLine(event: CalendarEvent, nowMillis: Long, zone: ZoneId): String? {
        val loc = event.location.trim()
        if (event.allDay) {
            return loc.ifEmpty { null }
        }
        val endText = formatTime(event.endMillis, zone)
        val isNow = nowMillis >= event.startMillis && nowMillis < event.endMillis
        val timePart = if (isNow) "Now, until $endText" else "Until $endText"
        return if (loc.isNotEmpty()) "$timePart  ·  $loc" else timePart
    }

    /**
     * Formats the `When` fact row on the event detail screen:
     * - All-day: `"Sun 13 Dec, All day"`
     * - Timed same-day: `"Mon 14 Dec, 09:30 to 11:00"`
     * - Timed multi-day: `"Mon 14 Dec, 09:30 to Tue 15 Dec, 11:00"`
     */
    fun formatEventWhen(event: CalendarEvent, zone: ZoneId): String {
        if (event.allDay) {
            val date = allDayStartDate(event.startMillis)
            return "${formatDayHeader(date)}, All day"
        }
        val start = Instant.ofEpochMilli(event.startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(event.endMillis).atZone(zone)
        val startDay = formatDayHeader(start.toLocalDate())
        val startTime = start.format(TIME_FMT)
        val endTime = end.format(TIME_FMT)
        return if (start.toLocalDate().isEqual(end.toLocalDate())) {
            "$startDay, $startTime to $endTime"
        } else {
            val endDay = formatDayHeader(end.toLocalDate())
            "$startDay, $startTime to $endDay, $endTime"
        }
    }

    /**
     * Computes UTC midnight start and next-day UTC midnight end for an all-day event,
     * matching Android CalendarContract.Events.ALL_DAY requirements.
     */
    fun allDayUtcBounds(date: LocalDate): Pair<Long, Long> {
        val start = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return start to end
    }

    /** Extracts the LocalDate of an all-day event stored at UTC midnight. */
    fun allDayStartDate(startMillis: Long): LocalDate =
        Instant.ofEpochMilli(startMillis).atZone(ZoneOffset.UTC).toLocalDate()

    /**
     * Computes start and end epoch milliseconds for an [EventDraft] in [zone].
     * If a timed event has end <= start, clamps end to start + 30 minutes (or 23:59 if late).
     */
    fun draftBounds(draft: EventDraft, zone: ZoneId): Pair<Long, Long> {
        val endDate = draft.resolvedEndDay
        if (draft.allDay) {
            val start = draft.day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val end = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            return start to end
        }
        val effectiveZone = runCatching {
            if (draft.timeZoneId.isNotBlank()) ZoneId.of(draft.timeZoneId) else zone
        }.getOrDefault(zone)
        val startZdt = ZonedDateTime.of(
            draft.day,
            LocalTime.of(draft.startHour.coerceIn(0, 23), draft.startMinute.coerceIn(0, 59)),
            effectiveZone,
        )
        var endZdt = ZonedDateTime.of(
            endDate,
            LocalTime.of(draft.endHour.coerceIn(0, 23), draft.endMinute.coerceIn(0, 59)),
            effectiveZone,
        )
        if (!endZdt.isAfter(startZdt)) {
            endZdt = startZdt.plusMinutes(30)
        }
        return startZdt.toInstant().toEpochMilli() to endZdt.toInstant().toEpochMilli()
    }

    /**
     * Builds an RFC 5545 DURATION string required by CalendarProvider when RRULE is set.
     */
    fun rfc5545Duration(startMillis: Long, endMillis: Long, allDay: Boolean): String {
        if (allDay) {
            val days = ((endMillis - startMillis) / 86_400_000L).coerceAtLeast(1L)
            return "P${days}D"
        }
        val totalMinutes = ((endMillis - startMillis) / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0 && mins > 0 -> "PT${hours}H${mins}M"
            hours > 0 -> "PT${hours}H"
            else -> "PT${mins}M"
        }
    }

    /**
     * Parses RFC 5545 DURATION strings used by Android CalendarProvider (`P1W`, `P3D`, `P3600S`,
     * `P1DT2H30M`, `PT1H30M`, etc.). Falls back to 1 day for all-day events or 1 hour for timed.
     */
    fun parseRfc5545DurationMillis(duration: String?, allDay: Boolean): Long {
        val defaultMs = if (allDay) 86_400_000L else 3_600_000L
        val raw = duration?.trim()?.uppercase(Locale.US).orEmpty()
        if (raw.isEmpty()) return defaultMs
        val body = when {
            raw.startsWith("+P") -> raw.substring(2)
            raw.startsWith("P") -> raw.substring(1)
            else -> return defaultMs
        }
        if (body.isEmpty()) return defaultMs

        var totalSeconds = 0L
        var inTime = false
        var numStart = -1
        var matchedAny = false

        for (i in body.indices) {
            val ch = body[i]
            if (ch == 'T') {
                if (numStart != -1 || inTime) return defaultMs
                inTime = true
                continue
            }
            if (ch in '0'..'9') {
                if (numStart == -1) numStart = i
                continue
            }
            if (numStart == -1) return defaultMs
            val value = body.substring(numStart, i).toLongOrNull() ?: return defaultMs
            numStart = -1
            val mult = when (ch) {
                'W' -> if (inTime) return defaultMs else 7L * 86_400L
                'D' -> if (inTime) return defaultMs else 86_400L
                'H' -> 3_600L
                'M' -> 60L
                'S' -> 1L
                else -> return defaultMs
            }
            totalSeconds += value * mult
            matchedAny = true
        }
        if (!matchedAny || numStart != -1 || totalSeconds <= 0L) return defaultMs
        return totalSeconds * 1_000L
    }

    fun draftFromEvent(event: CalendarEvent, zone: ZoneId): EventDraft {
        val startZdt = Instant.ofEpochMilli(event.startMillis).atZone(zone)
        val endZdt = Instant.ofEpochMilli(event.endMillis).atZone(zone)
        val day = if (event.allDay) {
            allDayStartDate(event.startMillis)
        } else {
            startZdt.toLocalDate()
        }
        val endDay = if (event.allDay) {
            val exclusive = allDayStartDate(event.endMillis)
            if (exclusive.isAfter(day)) exclusive.minusDays(1) else day
        } else {
            endZdt.toLocalDate()
        }
        return EventDraft(
            editingEventId = event.id,
            title = event.title,
            place = event.location,
            description = event.description,
            day = day,
            endDay = endDay.takeIf { !it.isEqual(day) },
            allDay = event.allDay,
            startHour = if (event.allDay) 9 else startZdt.hour,
            startMinute = if (event.allDay) 0 else startZdt.minute,
            endHour = if (event.allDay) 10 else endZdt.hour,
            endMinute = if (event.allDay) 0 else endZdt.minute,
            repeat = RepeatRule.fromRrule(event.rrule),
            alert = AlertOption.fromMinutes(event.alertMinutes),
            originalRrule = event.rrule,
            repeatModified = false,
            originalAlertMinutes = event.alertMinutes,
            alertModified = false,
            calendarId = event.calendarId,
            calendarName = event.calendarName,
            timeZoneId = event.timeZone,
            availability = event.availability,
            attendees = event.attendees,
            conferenceUrl = event.conferenceUrl.orEmpty(),
        )
    }

    /**
     * Builds an [EventDraft] from `ACTION_INSERT` / `ACTION_EDIT` extras, converting all-day
     * `EXTRA_EVENT_BEGIN_TIME` in [ZoneOffset.UTC] so UTC- timezones never shift back a day.
     */
    fun draftFromIntentExtras(
        title: String?,
        place: String?,
        description: String?,
        allDay: Boolean?,
        beginMillis: Long,
        endMillis: Long,
        zone: ZoneId,
        baseEvent: CalendarEvent? = null,
    ): EventDraft {
        val base = baseEvent?.let { draftFromEvent(it, zone) }
        val resolvedAllDay = allDay ?: base?.allDay ?: false
        val day: LocalDate
        val startHour: Int
        val startMinute: Int
        val endHour: Int
        val endMinute: Int
        if (beginMillis > 0L) {
            if (resolvedAllDay) {
                day = allDayStartDate(beginMillis)
                startHour = base?.startHour ?: 9
                startMinute = base?.startMinute ?: 0
                endHour = base?.endHour ?: 10
                endMinute = base?.endMinute ?: 0
            } else {
                val startZdt = Instant.ofEpochMilli(beginMillis).atZone(zone)
                day = startZdt.toLocalDate()
                startHour = startZdt.hour
                startMinute = startZdt.minute
                val endZdt = if (endMillis > beginMillis) {
                    Instant.ofEpochMilli(endMillis).atZone(zone)
                } else {
                    startZdt.plusHours(1)
                }
                endHour = endZdt.hour
                endMinute = endZdt.minute
            }
        } else if (base != null) {
            day = base.day
            startHour = base.startHour
            startMinute = base.startMinute
            endHour = base.endHour
            endMinute = base.endMinute
        } else {
            day = LocalDate.now(zone)
            startHour = 9
            startMinute = 0
            endHour = 10
            endMinute = 0
        }
        return EventDraft(
            editingEventId = base?.editingEventId,
            title = title ?: base?.title.orEmpty(),
            place = place ?: base?.place.orEmpty(),
            description = description ?: base?.description.orEmpty(),
            day = day,
            allDay = resolvedAllDay,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            repeat = base?.repeat ?: RepeatRule.Once,
            alert = base?.alert ?: AlertOption.None,
            originalRrule = base?.originalRrule,
            repeatModified = false,
            originalAlertMinutes = base?.originalAlertMinutes,
            alertModified = false,
        )
    }

    /**
     * Returns all local calendar dates in [yearMonth] overlapped by [event].
     */
    fun eventDaysInMonth(event: CalendarEvent, yearMonth: YearMonth, zone: ZoneId): Set<Int> {
        val monthStart = yearMonth.atDay(1)
        val monthEnd = yearMonth.atEndOfMonth()
        val (firstDay, lastDay) = if (event.allDay) {
            val startDate = allDayStartDate(event.startMillis)
            val endExclusive = allDayStartDate(event.endMillis)
            val endInclusive = if (endExclusive.isAfter(startDate)) endExclusive.minusDays(1) else startDate
            startDate to endInclusive
        } else {
            val startDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
            val endInstant = if (event.endMillis > event.startMillis) event.endMillis - 1L else event.startMillis
            val endDate = Instant.ofEpochMilli(endInstant).atZone(zone).toLocalDate()
            startDate to endDate
        }
        val clampedStart = if (firstDay.isBefore(monthStart)) monthStart else firstDay
        val clampedEnd = if (lastDay.isAfter(monthEnd)) monthEnd else lastDay
        if (clampedStart.isAfter(clampedEnd)) return emptySet()
        val result = mutableSetOf<Int>()
        var cursor = clampedStart
        while (!cursor.isAfter(clampedEnd)) {
            result.add(cursor.dayOfMonth)
            cursor = cursor.plusDays(1)
        }
        return result
    }

    /**
     * Checks whether [event] occurs on [date] in [zone] (handling all-day UTC storage accurately).
     */
    fun eventOccursOnDate(event: CalendarEvent, date: LocalDate, zone: ZoneId): Boolean {
        if (event.allDay) {
            val startDate = allDayStartDate(event.startMillis)
            val endExclusive = allDayStartDate(event.endMillis)
            val endInclusive = if (endExclusive.isAfter(startDate)) endExclusive.minusDays(1) else startDate
            return !date.isBefore(startDate) && !date.isAfter(endInclusive)
        }
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val effectiveEnd = if (event.endMillis > event.startMillis) event.endMillis else event.startMillis + 1L
        return event.startMillis < dayEnd && effectiveEnd > dayStart
    }

    /**
     * Formats the subtitle on the `Starts` / `Ends` keypad screen: `"Haircut  ·  Fri 18 Dec"`
     * or `"Fri 18 Dec"` when the title is blank.
     */
    fun formatTimePickerSubtitle(title: String, day: LocalDate): String {
        val dayText = formatDayHeader(day)
        val trimmed = title.trim()
        return if (trimmed.isNotEmpty()) "$trimmed  ·  $dayText" else dayText
    }

    // -----------------------------------------------------------------------------------------
    // VibeOS v5 grid, week, and US-locale formatting helpers (matching Cal*.dc.html mockups)
    // -----------------------------------------------------------------------------------------

    private val V5_FULL_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)
    private val V5_SHORT_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)
    private val V5_MONTH_ONLY_FMT = DateTimeFormatter.ofPattern("MMMM", Locale.US)
    private val V5_MONTH_YEAR_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val V5_WEEKDAY_FMT = DateTimeFormatter.ofPattern("EEEE", Locale.US)
    private val URL_REGEX = Regex("""(https?://\S+|meet\.[a-zA-Z0-9.-]+/\S+)""")

    /** One cell in a 5- or 6-week v5 month grid (including dimmed leading/trailing month days). */
    data class V5MonthCell(
        val date: LocalDate,
        val inMonth: Boolean,
    )

    /** Single-letter weekday column headers starting on [weekStart]. */
    fun v5WeekdayLetters(weekStart: WeekStart): List<String> {
        val letters = mapOf(
            DayOfWeek.SUNDAY to "S",
            DayOfWeek.MONDAY to "M",
            DayOfWeek.TUESDAY to "T",
            DayOfWeek.WEDNESDAY to "W",
            DayOfWeek.THURSDAY to "T",
            DayOfWeek.FRIDAY to "F",
            DayOfWeek.SATURDAY to "S",
        )
        return (0 until 7).map { offset ->
            val dow = weekStart.dayOfWeek.plus(offset.toLong())
            letters.getValue(dow)
        }
    }

    /** Builds 35 or 42 [V5MonthCell]s covering [yearMonth] starting on [weekStart]. */
    fun buildV5MonthCells(yearMonth: YearMonth, weekStart: WeekStart): List<V5MonthCell> {
        val firstOfMonth = yearMonth.atDay(1)
        val leading = (firstOfMonth.dayOfWeek.value - weekStart.dayOfWeek.value + 7) % 7
        val totalDays = leading + yearMonth.lengthOfMonth()
        val cellCount = ((totalDays + 6) / 7) * 7
        val start = firstOfMonth.minusDays(leading.toLong())
        return (0 until cellCount).map { idx ->
            val d = start.plusDays(idx.toLong())
            V5MonthCell(date = d, inMonth = YearMonth.from(d).equals(yearMonth))
        }
    }

    /** Returns the 7 dates of the week containing [date], starting on [weekStart]. */
    fun weekDatesContaining(date: LocalDate, weekStart: WeekStart): List<LocalDate> {
        val offset = (date.dayOfWeek.value - weekStart.dayOfWeek.value + 7) % 7
        val first = date.minusDays(offset.toLong())
        return (0 until 7).map { first.plusDays(it.toLong()) }
    }

    /** ISO/locale week number of [date] respecting [weekStart]. */
    fun weekNumber(date: LocalDate, weekStart: WeekStart): Int {
        val wf = WeekFields.of(weekStart.dayOfWeek, 1)
        return date.get(wf.weekOfWeekBasedYear())
    }

    fun formatV5HeaderMonth(yearMonth: YearMonth, referenceYear: Int): String =
        if (yearMonth.year == referenceYear) {
            yearMonth.format(V5_MONTH_ONLY_FMT)
        } else {
            yearMonth.format(V5_MONTH_YEAR_FMT)
        }

    fun formatV5FullDate(date: LocalDate): String = date.format(V5_FULL_DATE_FMT)

    fun formatV5ShortDate(date: LocalDate): String = date.format(V5_SHORT_DATE_FMT)

    fun formatV5Weekday(date: LocalDate): String = date.format(V5_WEEKDAY_FMT)

    fun formatV5ScheduleDayHeading(date: LocalDate, today: LocalDate): String {
        val month = date.format(V5_MONTH_ONLY_FMT)
        val prefix = when {
            date.isEqual(today) -> "Today"
            date.isEqual(today.plusDays(1)) -> "Tomorrow"
            else -> date.format(V5_WEEKDAY_FMT)
        }
        return if (date.year == today.year) "$prefix, $month" else "$prefix, $month ${date.year}"
    }

    /** Formats a clock time as `"5:00 PM"` ([compact] = false) or `"10 AM"` / `"9:30 AM"` ([compact] = true). */
    fun formatV5ClockTime(hour: Int, minute: Int, compact: Boolean = false): String {
        val h24 = hour.coerceIn(0, 23)
        val min = minute.coerceIn(0, 59)
        val suffix = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return if (compact && min == 0) {
            "$h12 $suffix"
        } else {
            String.format(Locale.US, "%d:%02d %s", h12, min, suffix)
        }
    }

    /** Formats a timed range for rows/blocks: `"9:30 AM – 9:45 AM"` or `"10 AM – 11 AM"`. */
    fun formatV5TimeRange(startMillis: Long, endMillis: Long, zone: ZoneId): String {
        val start = Instant.ofEpochMilli(startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(endMillis).atZone(zone)
        return "${formatV5ClockTime(start.hour, start.minute, compact = true)} \u2013 " +
            formatV5ClockTime(end.hour, end.minute, compact = true)
    }

    /** Formats a timed range for CalEvent detail: `"3:30 – 4:30 PM"` (shared meridian when same half-day). */
    fun formatV5EventTimeRange(startMillis: Long, endMillis: Long, zone: ZoneId): String {
        val start = Instant.ofEpochMilli(startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(endMillis).atZone(zone)
        val startPm = start.hour >= 12
        val endPm = end.hour >= 12
        val endText = formatV5ClockTime(end.hour, end.minute, compact = false)
        if (startPm == endPm) {
            val sh12 = when {
                start.hour == 0 -> 12
                start.hour > 12 -> start.hour - 12
                else -> start.hour
            }
            val startText = String.format(Locale.US, "%d:%02d", sh12, start.minute)
            return "$startText \u2013 $endText"
        }
        val startText = formatV5ClockTime(start.hour, start.minute, compact = false)
        return "$startText \u2013 $endText"
    }

    /** Formats the `"time · place"` detail line used in Month, Day, and Schedule views. */
    fun formatV5EventDetail(event: CalendarEvent, zone: ZoneId): String {
        val timePart = if (event.allDay) "All day" else formatV5TimeRange(event.startMillis, event.endMillis, zone)
        val loc = event.location.trim()
        return if (loc.isNotEmpty()) "$timePart \u00B7 $loc" else timePart
    }

    /** Formats the CalEvent second subtitle line: `"3:30 – 4:30 PM · Weekly on Thursday"`. */
    fun formatV5EventTimeAndRepeat(event: CalendarEvent, zone: ZoneId): String {
        val timePart = if (event.allDay) {
            "All day"
        } else {
            formatV5EventTimeRange(event.startMillis, event.endMillis, zone)
        }
        val rrule = event.rrule?.trim().orEmpty()
        if (rrule.isEmpty()) return timePart
        val startDate = if (event.allDay) {
            allDayStartDate(event.startMillis)
        } else {
            Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        }
        val repeatDesc = when {
            rrule.uppercase(Locale.US).contains("FREQ=WEEKLY") ->
                "Weekly on ${formatV5Weekday(startDate)}"
            else -> RepeatRule.describeRrule(rrule)
        }
        return "$timePart \u00B7 $repeatDesc"
    }

    /** Computes fractional start and end hours (`0f..24f`) for [event] on [date], or null for all-day. */
    fun eventHoursOnDate(event: CalendarEvent, date: LocalDate, zone: ZoneId): Pair<Float, Float>? {
        if (event.allDay) return null
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val clampedStart = maxOf(event.startMillis, dayStart)
        val clampedEnd = minOf(maxOf(event.endMillis, event.startMillis + 60_000L), dayEnd)
        if (clampedEnd <= clampedStart) return null
        val startHour = (clampedStart - dayStart) / 3_600_000f
        val endHour = (clampedEnd - dayStart) / 3_600_000f
        return startHour to endHour
    }

    /** Extracts a real video meeting URL if present in [location] or [description]. */
    fun extractConferenceUrl(location: String, description: String): String? {
        val fromLoc = URL_REGEX.find(location)?.value
        if (fromLoc != null) return fromLoc
        return URL_REGEX.find(description)?.value
    }

    /** Short friendly time zone name (e.g. `"Pacific"` for America/Los_Angeles). */
    fun formatV5TimeZoneShort(zone: ZoneId): String {
        val full = zone.getDisplayName(TextStyle.FULL, Locale.US)
        return when {
            full.startsWith("Pacific ") -> "Pacific"
            full.startsWith("Mountain ") -> "Mountain"
            full.startsWith("Central ") -> "Central"
            full.startsWith("Eastern ") -> "Eastern"
            full.startsWith("Greenwich ") -> "GMT"
            full.startsWith("Coordinated Universal") -> "UTC"
            else -> zone.getDisplayName(TextStyle.SHORT, Locale.US)
        }
    }

    /** Full display name of [zone] for CalSettings ("Pacific Standard Time"). */
    fun formatV5TimeZoneLong(zone: ZoneId): String =
        zone.getDisplayName(TextStyle.FULL, Locale.US)

    /** Formats guest summary header on CalEvent: `"4 guests · 3 yes, 1 awaiting"`. */
    fun formatV5GuestSummary(attendees: List<EventAttendee>): String {
        val total = attendees.size
        val guestWord = if (total == 1) "1 guest" else "$total guests"
        val yesCount = attendees.count {
            it.status == AttendeeStatus.Organizer || it.status == AttendeeStatus.Accepted
        }
        val awaitingCount = attendees.count { it.status == AttendeeStatus.Invited }
        val maybeCount = attendees.count { it.status == AttendeeStatus.Tentative }
        val noCount = attendees.count { it.status == AttendeeStatus.Declined }
        val parts = buildList {
            if (yesCount > 0) add("$yesCount yes")
            if (maybeCount > 0) add("$maybeCount maybe")
            if (noCount > 0) add("$noCount no")
            if (awaitingCount > 0) add("$awaitingCount awaiting")
        }
        return if (parts.isEmpty()) guestWord else "$guestWord \u00B7 ${parts.joinToString(", ")}"
    }
}

/**
 * Right-to-left 4-digit HH:MM keypad buffer (matching Clock alarm entry and CalendarStartsMockup).
 *
 * Starts in a `pristine` state showing the initial time (e.g. `10:00` with both groups in ink).
 * Typing a digit while pristine replaces the old value from the right; tapping Erase deletes
 * the rightmost digit.
 */
data class TimeInputBuffer(
    val digits: String,
    val pristine: Boolean = false,
) {
    val groups: List<String>
        get() {
            val padded = digits.padStart(4, '0')
            return listOf(padded.substring(0, 2), padded.substring(2, 4))
        }

    /**
     * Number of rightmost 2-digit groups reached by input (0 = both quiet, 1 = minutes ink, 2 = both ink).
     */
    val typedGroups: Int
        get() = when {
            pristine -> 2
            digits.isEmpty() -> 0
            digits.length <= 2 -> 1
            else -> 2
        }

    val hour: Int
        get() = groups[0].toIntOrNull() ?: 0

    val minute: Int
        get() = groups[1].toIntOrNull() ?: 0

    val isValid: Boolean
        get() = (pristine || digits.isNotEmpty()) && hour in 0..23 && minute in 0..59

    val canErase: Boolean
        get() = digits.isNotEmpty()

    fun appendDigit(digit: String): TimeInputBuffer {
        if (digit.length != 1 || !digit[0].isDigit()) return this
        val base = if (pristine) "" else digits
        if (base.length >= 4) return TimeInputBuffer(base, pristine = false)
        return TimeInputBuffer(base + digit, pristine = false)
    }

    fun erase(): TimeInputBuffer {
        if (digits.isEmpty()) return this
        return TimeInputBuffer(digits.dropLast(1), pristine = false)
    }

    companion object {
        fun fromTime(hour: Int, minute: Int): TimeInputBuffer = TimeInputBuffer(
            digits = String.format(Locale.UK, "%02d%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
            pristine = true,
        )
    }
}
