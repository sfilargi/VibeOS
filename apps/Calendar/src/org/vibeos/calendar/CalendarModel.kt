/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import java.time.LocalDate

/**
 * Supported recurrence choices in the RamsOS Calendar form, mapped to RFC 5545 RRULE strings.
 */
enum class RepeatRule(val label: String, val rrule: String?) {
    Once("Once", null),
    Weekly("Weekly", "FREQ=WEEKLY"),
    Monthly("Monthly", "FREQ=MONTHLY"),
    Yearly("Yearly", "FREQ=YEARLY"),
    ;

    companion object {
        val choiceLabels: List<String> = entries.map { it.label }

        fun fromIndex(index: Int): RepeatRule = entries.getOrElse(index) { Once }

        fun fromRrule(rrule: String?): RepeatRule {
            val normalized = rrule?.trim()?.uppercase().orEmpty()
            return when {
                normalized.isEmpty() -> Once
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
    }
}

/**
 * Supported reminder lead-time choices in the RamsOS Calendar form.
 */
enum class AlertOption(
    val choiceLabel: String,
    val factLabel: String,
    val minutes: Int?,
) {
    None("None", "None", null),
    FifteenMin("15 min", "15 minutes before", 15),
    OneHour("1 hour", "1 hour before", 60),
    OneDay("1 day", "1 day before", 1440),
    ;

    companion object {
        val choiceLabels: List<String> = entries.map { it.choiceLabel }

        fun fromIndex(index: Int): AlertOption = entries.getOrElse(index) { None }

        fun fromMinutes(minutes: Int?): AlertOption = when (minutes) {
            null -> None
            15 -> FifteenMin
            60 -> OneHour
            1440 -> OneDay
            else -> entries.minByOrNull { opt ->
                if (opt.minutes == null) Int.MAX_VALUE else kotlin.math.abs(opt.minutes - minutes)
            } ?: None
        }

        /** Human-readable alert description for the event detail Fact row. */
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
) {
    val canSave: Boolean
        get() = title.trim().isNotEmpty()

    fun effectiveRrule(): String? =
        if (editingEventId != null && !repeatModified) originalRrule else repeat.rrule

    fun effectiveAlertMinutes(): Int? =
        if (editingEventId != null && !alertModified) originalAlertMinutes else alert.minutes
}
