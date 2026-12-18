/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Supported recurrence choices in the Calendar form, mapped to RFC 5545 RRULE strings.
 */
enum class RepeatRule(
    val label: String,
    val rrule: String?,
    val formLabel: String = label,
) {
    Once("Once", null, "Does not repeat"),
    Weekly("Weekly", "FREQ=WEEKLY", "Weekly"),
    Monthly("Monthly", "FREQ=MONTHLY", "Monthly"),
    Yearly("Yearly", "FREQ=YEARLY", "Yearly"),
    Daily("Daily", "FREQ=DAILY", "Daily"),
    ;

    companion object {
        val choiceLabels: List<String> = entries.map { it.label }

        fun fromIndex(index: Int): RepeatRule = entries.getOrElse(index) { Once }

        fun fromRrule(rrule: String?): RepeatRule {
            val normalized = rrule?.trim()?.uppercase().orEmpty()
            return when {
                normalized.isEmpty() -> Once
                normalized.contains("FREQ=DAILY") -> Daily
                normalized.contains("FREQ=WEEKLY") -> Weekly
                normalized.contains("FREQ=MONTHLY") -> Monthly
                normalized.contains("FREQ=YEARLY") -> Yearly
                else -> Once
            }
        }

        /** Human-readable description for the event detail Fact row, preserving synced custom rules. */
        fun describeRrule(rrule: String?): String {
            val normalized = rrule?.trim()?.uppercase().orEmpty()
            return when {
                normalized.isEmpty() -> "Once"
                normalized.contains("FREQ=DAILY") -> "Daily"
                normalized.contains("FREQ=WEEKLY") -> "Weekly"
                normalized.contains("FREQ=MONTHLY") -> "Monthly"
                normalized.contains("FREQ=YEARLY") -> "Yearly"
                else -> "Repeats"
            }
        }

        /** Form display label matching v5 mockups ("Does not repeat", "Daily", "Weekly", etc.). */
        fun describeForForm(rrule: String?): String {
            val normalized = rrule?.trim()?.uppercase().orEmpty()
            return when {
                normalized.isEmpty() -> "Does not repeat"
                else -> describeRrule(rrule)
            }
        }
    }
}

/**
 * Supported reminder lead-time choices in the Calendar form.
 */
enum class AlertOption(
    val choiceLabel: String,
    val factLabel: String,
    val minutes: Int?,
) {
    None("None", "None", null),
    TenMin("10 min", "10 minutes before", 10),
    FifteenMin("15 min", "15 minutes before", 15),
    ThirtyMin("30 min", "30 minutes before", 30),
    OneHour("1 hour", "1 hour before", 60),
    OneDay("1 day", "1 day before", 1440),
    ;

    companion object {
        val choiceLabels: List<String> = entries.map { it.choiceLabel }

        fun fromIndex(index: Int): AlertOption = entries.getOrElse(index) { None }

        fun fromMinutes(minutes: Int?): AlertOption = when (minutes) {
            null -> None
            10 -> TenMin
            15 -> FifteenMin
            30 -> ThirtyMin
            60 -> OneHour
            1440 -> OneDay
            else -> entries.minByOrNull { opt ->
                if (opt.minutes == null) Int.MAX_VALUE else kotlin.math.abs(opt.minutes - minutes)
            } ?: None
        }

        /** Human-readable alert description for the event detail row. */
        fun describeAlert(minutes: Int?): String = when {
            minutes == null || minutes < 0 -> "None"
            minutes == 0 -> "At the time"
            minutes == 1 -> "1 minute before"
            minutes < 60 -> "$minutes minutes before"
            minutes == 60 -> "1 hour before"
            minutes % 1440 == 0 -> {
                val days = minutes / 1440
                if (days == 1) "1 day before" else "$days days before"
            }
            minutes % 60 == 0 -> "${minutes / 60} hours before"
            else -> "$minutes minutes before"
        }
    }
}

/** Attendee participation status mapped from CalendarContract.Attendees. */
enum class AttendeeStatus(val label: String) {
    Organizer("Organizer"),
    Accepted("Going"),
    Declined("Not going"),
    Tentative("Maybe"),
    Invited("Awaiting reply"),
}

/** Rich attendee row for CalEvent guest list. */
data class EventAttendee(
    val name: String,
    val email: String = "",
    val status: AttendeeStatus = AttendeeStatus.Invited,
    val isSelf: Boolean = false,
) {
    val displayName: String
        get() = name.trim().ifEmpty { email.trim() }
}

/** Event availability mapped to CalendarContract.Events.AVAILABILITY_*. */
enum class EventAvailability(val label: String, val providerValue: Int) {
    Busy("Busy", 0),
    Free("Free", 1),
    ;

    companion object {
        fun fromProviderValue(value: Int): EventAvailability =
            if (value == Free.providerValue) Free else Busy
    }
}

/** RSVP response choices matching CalEvent mockup ("Yes" / "No" / "Maybe"). */
enum class RsvpChoice(val id: String, val label: String) {
    Yes("yes", "Yes"),
    No("no", "No"),
    Maybe("maybe", "Maybe"),
    ;

    companion object {
        fun fromId(id: String?): RsvpChoice? = entries.firstOrNull { it.id == id }
    }
}

/** A calendar from CalendarContract.Calendars shown in CalSettings and CalNewEvent. */
data class CalendarAccount(
    val id: Long,
    val displayName: String,
    val accountName: String = "",
    val visible: Boolean = true,
    val writable: Boolean = true,
    val isPrimary: Boolean = false,
)

/** Configurable first day of the week in CalSettings. */
enum class WeekStart(val label: String, val dayOfWeek: DayOfWeek) {
    Sunday("Sunday", DayOfWeek.SUNDAY),
    Monday("Monday", DayOfWeek.MONDAY),
    Saturday("Saturday", DayOfWeek.SATURDAY),
    ;

    companion object {
        fun fromName(name: String?): WeekStart =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Sunday
    }
}

/** User preferences persisted in SharedPreferences and displayed in CalSettings. */
data class CalendarSettings(
    val startOfWeek: WeekStart = WeekStart.Sunday,
    val useDeviceTimeZone: Boolean = true,
    val customTimeZoneId: String = "",
    val defaultDurationMinutes: Int = 60,
    val showDeclinedEvents: Boolean = false,
    val showWeekNumber: Boolean = false,
    val dimPastEvents: Boolean = true,
    val defaultAlert: AlertOption = AlertOption.ThirtyMin,
    val quickResponses: List<String> = DefaultQuickResponses,
) {
    companion object {
        val DefaultQuickResponses = listOf(
            "Running a few minutes late.",
            "On my way.",
            "Can we reschedule?",
        )
        val DurationChoices = listOf(15, 30, 60, 90, 120)
    }
}

/**
 * A single calendar event (or expanded occurrence from CalendarContract.Instances).
 */
data class CalendarEvent(
    val id: Long,
    val calendarId: Long = 1L,
    val title: String,
    val location: String = "",
    val description: String = "",
    val attendees: List<String> = emptyList(),
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean = false,
    val rrule: String? = null,
    val alertMinutes: Int? = null,
    val timeZone: String = "UTC",
    val deletedAtMillis: Long? = null,
    val calendarName: String = "",
    val attendeeDetails: List<EventAttendee> = emptyList(),
    val availability: EventAvailability = EventAvailability.Busy,
    val selfRsvp: RsvpChoice? = null,
    val conferenceUrl: String? = null,
)

/**
 * Editable form state for creating a new event or editing an existing one.
 */
data class EventDraft(
    val editingEventId: Long? = null,
    val title: String = "",
    val place: String = "",
    val description: String = "",
    val day: LocalDate,
    val endDay: LocalDate? = null,
    val allDay: Boolean = false,
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val endHour: Int = 10,
    val endMinute: Int = 0,
    val repeat: RepeatRule = RepeatRule.Once,
    val alert: AlertOption = AlertOption.None,
    val originalRrule: String? = null,
    val repeatModified: Boolean = false,
    val originalAlertMinutes: Int? = null,
    val alertModified: Boolean = false,
    val calendarId: Long? = null,
    val calendarName: String = "",
    val timeZoneId: String = "",
    val availability: EventAvailability = EventAvailability.Busy,
    val attendees: List<String> = emptyList(),
    val conferenceUrl: String = "",
) {
    val resolvedEndDay: LocalDate
        get() = endDay?.takeIf { !it.isBefore(day) } ?: day

    val canSave: Boolean
        get() = title.trim().isNotEmpty()

    fun effectiveRrule(): String? =
        if (editingEventId != null && !repeatModified) originalRrule else repeat.rrule

    fun effectiveAlertMinutes(): Int? =
        if (editingEventId != null && !alertModified) originalAlertMinutes else alert.minutes
}
