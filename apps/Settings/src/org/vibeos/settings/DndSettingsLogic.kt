/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * Pure-JVM Do Not Disturb / Modes policy logic, summary formatters, and visual-effect rules
 * mirroring AOSP 17 `ZenModeSummaryHelper.java`, `ManualDurationHelper.java`,
 * `ZenModeNotifVisFragment.java`, `ZenModePrioritySendersPreferenceController.java`,
 * `ZenModeConfig.java`, and `DndDurationDialogFactory.java`.
 *
 * Zero Android framework or Compose imports so host JUnit tests run directly against production code.
 */
object DndSettingsLogic {

    // Priority categories matching NotificationManager.Policy.PRIORITY_CATEGORY_*
    const val PRIORITY_CATEGORY_REMINDERS = 1 shl 0
    const val PRIORITY_CATEGORY_EVENTS = 1 shl 1
    const val PRIORITY_CATEGORY_MESSAGES = 1 shl 2
    const val PRIORITY_CATEGORY_CALLS = 1 shl 3
    const val PRIORITY_CATEGORY_REPEAT_CALLERS = 1 shl 4
    const val PRIORITY_CATEGORY_ALARMS = 1 shl 5
    const val PRIORITY_CATEGORY_MEDIA = 1 shl 6
    const val PRIORITY_CATEGORY_SYSTEM = 1 shl 7
    const val PRIORITY_CATEGORY_CONVERSATIONS = 1 shl 8

    // Senders matching NotificationManager.Policy.PRIORITY_SENDERS_* (plus NONE sentinel)
    const val SENDERS_NONE = -1
    const val SENDERS_ANY = 0
    const val SENDERS_CONTACTS = 1
    const val SENDERS_STARRED = 2

    // Conversation senders matching NotificationManager.Policy.CONVERSATION_SENDERS_*
    const val CONVO_ANYONE = 1
    const val CONVO_IMPORTANT = 2
    const val CONVO_NONE = 3

    // Suppressed visual effect bitmask matching NotificationManager.Policy.SUPPRESSED_EFFECT_*
    const val SUPPRESSED_SCREEN_OFF = 1 shl 0
    const val SUPPRESSED_SCREEN_ON = 1 shl 1
    const val SUPPRESSED_FULL_SCREEN_INTENT = 1 shl 2
    const val SUPPRESSED_LIGHTS = 1 shl 3
    const val SUPPRESSED_PEEK = 1 shl 4
    const val SUPPRESSED_STATUS_BAR = 1 shl 5
    const val SUPPRESSED_BADGE = 1 shl 6
    const val SUPPRESSED_AMBIENT = 1 shl 7
    const val SUPPRESSED_NOTIFICATION_LIST = 1 shl 8

    // Policy state bits matching NotificationManager.Policy.STATE_*
    const val STATE_HAS_PRIORITY_CHANNELS = 1 shl 0
    const val STATE_PRIORITY_CHANNELS_BLOCKED = 1 shl 1

    // Settings.Secure.ZEN_DURATION values matching Settings.Secure.ZEN_DURATION_*
    const val DURATION_PROMPT = -1
    const val DURATION_FOREVER = 0
    const val DEFAULT_TIMED_DURATION_MINUTES = 60

    /** Exact buckets from AOSP `ZenModeConfig.MINUTE_BUCKETS` (`ZenModeConfig.java:541-551`). */
    val MINUTE_BUCKETS: List<Int> = listOf(
        15, 30, 45, 60, 120, 180, 240, 300, 360, 420, 480, 540, 600, 660, 720,
    )

    /** Calendar.SUNDAY..Calendar.SATURDAY (1..7). */
    val ALL_DAYS: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7)
    val WEEKDAYS_SUN_THU: List<Int> = listOf(1, 2, 3, 4, 5)

    enum class VisualEffectPreset {
        NO_SOUND_ONLY,
        NO_VISUALS_OR_SOUND,
        CUSTOM,
    }

    /**
     * Exact mask of visual effects considered on this device, matching
     * `ZenModeSummaryHelper.getBlockedEffectsSummary` (`ZenModeSummaryHelper.java:168-206`).
     */
    fun relevantVisualEffectsMask(hasLed: Boolean): Int {
        var mask = SUPPRESSED_FULL_SCREEN_INTENT or
            SUPPRESSED_PEEK or
            SUPPRESSED_STATUS_BAR or
            SUPPRESSED_BADGE or
            SUPPRESSED_AMBIENT or
            SUPPRESSED_NOTIFICATION_LIST
        if (hasLed) mask = mask or SUPPRESSED_LIGHTS
        return mask
    }

    /**
     * Computes `suppressedVisualEffects` including legacy `SCREEN_OFF`/`SCREEN_ON` bits,
     * matching `ZenModeConfig.toNotificationPolicy` (`ZenModeConfig.java:1611-1627`).
     */
    fun normalizeSuppressedVisualEffects(rawMask: Int): Int {
        var mask = rawMask and (SUPPRESSED_SCREEN_OFF or SUPPRESSED_SCREEN_ON).inv()
        val fullScreen = (mask and SUPPRESSED_FULL_SCREEN_INTENT) != 0
        val lights = (mask and SUPPRESSED_LIGHTS) != 0
        val ambient = (mask and SUPPRESSED_AMBIENT) != 0
        val peek = (mask and SUPPRESSED_PEEK) != 0
        if (fullScreen && lights && ambient) {
            mask = mask or SUPPRESSED_SCREEN_OFF
        }
        if (peek) {
            mask = mask or SUPPRESSED_SCREEN_ON
        }
        return mask
    }

    /**
     * Detects which preset corresponds to [suppressedVisualEffects].
     * Matches `ZenModeSummaryHelper.getBlockedEffectsSummary` (`ZenModeSummaryHelper.java:168-206`).
     */
    fun detectVisualPreset(suppressedVisualEffects: Int, hasLed: Boolean): VisualEffectPreset {
        val relevant = relevantVisualEffectsMask(hasLed)
        val active = suppressedVisualEffects and relevant
        return when (active) {
            0 -> VisualEffectPreset.NO_SOUND_ONLY
            relevant -> VisualEffectPreset.NO_VISUALS_OR_SOUND
            else -> VisualEffectPreset.CUSTOM
        }
    }

    /**
     * Applies a visual suppression preset, returning the normalized `suppressedVisualEffects` bitmask.
     */
    fun applyVisualPreset(preset: VisualEffectPreset, currentMask: Int, hasLed: Boolean): Int =
        when (preset) {
            VisualEffectPreset.NO_SOUND_ONLY -> 0
            VisualEffectPreset.NO_VISUALS_OR_SOUND -> normalizeSuppressedVisualEffects(
                SUPPRESSED_FULL_SCREEN_INTENT or
                    SUPPRESSED_LIGHTS or
                    SUPPRESSED_PEEK or
                    SUPPRESSED_STATUS_BAR or
                    SUPPRESSED_BADGE or
                    SUPPRESSED_AMBIENT or
                    SUPPRESSED_NOTIFICATION_LIST,
            )
            VisualEffectPreset.CUSTOM -> {
                if (detectVisualPreset(currentMask, hasLed) == VisualEffectPreset.CUSTOM) {
                    currentMask
                } else {
                    // Entering custom from all-shown or all-hidden preserves current bits.
                    currentMask
                }
            }
        }

    /**
     * Toggles a single `SUPPRESSED_EFFECT_*` bit and re-normalizes legacy bits.
     */
    fun toggleVisualEffect(currentMask: Int, effectBit: Int, suppressed: Boolean): Int {
        val updated = if (suppressed) {
            currentMask or effectBit
        } else {
            currentMask and effectBit.inv()
        }
        return normalizeSuppressedVisualEffects(updated)
    }

    /**
     * Parent dependency from `ZenModeNotifVisFragment.java:40-45` &
     * `ZenModeNotifVisPreferenceController.java:62-78`:
     * when `SUPPRESSED_NOTIFICATION_LIST` (Hide from pull-down shade) is enabled,
     * `SUPPRESSED_STATUS_BAR` and `SUPPRESSED_PEEK` are forced checked and disabled.
     */
    fun isEffectControlledByShadeSuppression(suppressedVisualEffects: Int, effectBit: Int): Boolean =
        (suppressedVisualEffects and SUPPRESSED_NOTIFICATION_LIST) != 0 &&
            (effectBit == SUPPRESSED_STATUS_BAR || effectBit == SUPPRESSED_PEEK)

    fun isEffectChecked(suppressedVisualEffects: Int, effectBit: Int): Boolean =
        (suppressedVisualEffects and effectBit) != 0 ||
            isEffectControlledByShadeSuppression(suppressedVisualEffects, effectBit)

    /**
     * People summary matching `ZenModeSummaryHelper.getPeopleSummary` (`ZenModeSummaryHelper.java:423-444`).
     */
    fun formatPeopleSummary(
        callSenders: Int,
        messageSenders: Int,
        conversationSenders: Int,
        repeatCallersAllowed: Boolean,
    ): String {
        val callsAny = callSenders == SENDERS_ANY
        val msgsAny = messageSenders == SENDERS_ANY
        val convsAny = conversationSenders == CONVO_ANYONE
        if (callsAny && msgsAny && convsAny) {
            return "All people can interrupt"
        }
        val callsNone = callSenders == SENDERS_NONE
        val msgsNone = messageSenders == SENDERS_NONE
        val convsNone = conversationSenders == CONVO_NONE
        if (callsNone && msgsNone && convsNone) {
            return if (repeatCallersAllowed) {
                "Repeat callers can interrupt"
            } else {
                "No one can interrupt"
            }
        }
        return "Some people can interrupt"
    }

    /**
     * Calls sub-summary matching `ZenModeSummaryHelper.getCallsSettingSummary`
     * (`ZenModeSummaryHelper.java:125-140`).
     */
    fun formatCallsSummary(callSenders: Int, repeatCallersAllowed: Boolean): String {
        if (callSenders == SENDERS_ANY) return "Anyone"
        val base = when (callSenders) {
            SENDERS_CONTACTS -> "Contacts"
            SENDERS_STARRED -> "Starred contacts"
            else -> null
        }
        return when {
            base != null && repeatCallersAllowed -> "$base and repeat callers"
            base != null -> base
            repeatCallersAllowed -> "Repeat callers"
            else -> "None"
        }
    }

    /**
     * Messages & conversations sub-summary matching `ZenModeSummaryHelper.getMessagesSettingSummary`
     * (`ZenModeSummaryHelper.java:142-166`).
     */
    fun formatMessagesSummary(messageSenders: Int, conversationSenders: Int): String {
        if (messageSenders == SENDERS_ANY) return "Anyone"
        val parts = mutableListOf<String>()
        when (messageSenders) {
            SENDERS_CONTACTS -> parts.add("Contacts")
            SENDERS_STARRED -> parts.add("Starred contacts")
        }
        when (conversationSenders) {
            CONVO_ANYONE -> parts.add("All conversations")
            CONVO_IMPORTANT -> parts.add("Priority conversations")
        }
        return when (parts.size) {
            0 -> "None"
            1 -> parts[0]
            else -> "${parts[0]} and ${parts[1].lowercase()}"
        }
    }

    /**
     * Apps summary matching `ZenModeSummaryHelper.getAppsSummary` & `formatAppsList`
     * (`ZenModeSummaryHelper.java:450-492`, `strings.xml:11011-11024`).
     */
    fun formatAppsSummary(allowPriorityChannels: Boolean, bypassingAppNames: List<String>): String {
        if (!allowPriorityChannels) return "None"
        val names = bypassingAppNames.filter { it.isNotBlank() }
        return when (names.size) {
            0 -> "No apps can interrupt"
            1 -> "${names[0]} can interrupt"
            2 -> "${names[0]} and ${names[1]} can interrupt"
            3 -> "${names[0]}, ${names[1]}, and ${names[2]} can interrupt"
            else -> "${names[0]}, ${names[1]}, and ${names.size - 2} more can interrupt"
        }
    }

    /**
     * Alarms & other interruptions summary matching `ZenModeSummaryHelper.getOtherSoundCategoriesSummary`
     * (`ZenModeSummaryHelper.java:84-123, 270-377`, `strings.xml:10969-11004, 11072-11080`).
     */
    fun formatOtherSoundsSummary(
        alarms: Boolean,
        media: Boolean,
        touchSounds: Boolean,
        events: Boolean,
        reminders: Boolean,
    ): String {
        val enabled = mutableListOf<String>()
        if (alarms) enabled.add("alarms")
        if (media) enabled.add("media")
        if (touchSounds) enabled.add("touch sounds")
        if (events) enabled.add("events")
        if (reminders) enabled.add("reminders")
        if (enabled.isEmpty()) return "Nothing can interrupt"
        val first = enabled[0].replaceFirstChar { it.uppercaseChar() }
        return when (enabled.size) {
            1 -> "$first can interrupt"
            2 -> "$first and ${enabled[1]} can interrupt"
            3 -> "$first, ${enabled[1]}, and ${enabled[2]} can interrupt"
            else -> "$first, ${enabled[1]}, and ${enabled.size - 2} more can interrupt"
        }
    }

    /**
     * Display options summary matching `ZenModeSummaryHelper.getBlockedEffectsSummary`
     * (`ZenModeSummaryHelper.java:168-206`, `strings.xml:9815-9820`).
     */
    fun formatDisplayOptionsSummary(suppressedVisualEffects: Int, hasLed: Boolean): String =
        when (detectVisualPreset(suppressedVisualEffects, hasLed)) {
            VisualEffectPreset.NO_SOUND_ONLY -> "Notifications shown"
            VisualEffectPreset.NO_VISUALS_OR_SOUND -> "Notifications hidden"
            VisualEffectPreset.CUSTOM -> "Notifications partially hidden"
        }

    /**
     * Duration summary matching `ManualDurationHelper.getSummary` (`ManualDurationHelper.java:43-77`,
     * `strings.xml:9852-9871`).
     */
    fun formatDurationSummary(durationMinutes: Int): String = when {
        durationMinutes < 0 -> "Ask every time"
        durationMinutes == 0 -> "Until you turn off"
        durationMinutes >= 60 && durationMinutes % 60 == 0 -> {
            val hours = durationMinutes / 60
            if (hours == 1) "1 hour" else "$hours hours"
        }
        durationMinutes > 60 -> {
            val hours = durationMinutes / 60
            val mins = durationMinutes % 60
            "$hours h $mins min"
        }
        durationMinutes == 1 -> "1 minute"
        else -> "$durationMinutes minutes"
    }

    /**
     * Steps through `ZenModeConfig.MINUTE_BUCKETS` (`DndDurationDialogFactory.java:55, 200-204`).
     */
    fun stepDurationBucket(currentMinutes: Int, delta: Int): Int {
        val current = if (currentMinutes <= 0) DEFAULT_TIMED_DURATION_MINUTES else currentMinutes
        val exactIdx = MINUTE_BUCKETS.indexOf(current)
        val baseIdx = if (exactIdx >= 0) {
            exactIdx
        } else {
            MINUTE_BUCKETS.indexOfFirst { it > current }.let { idx ->
                if (idx < 0) MINUTE_BUCKETS.lastIndex else (idx - 1).coerceAtLeast(0)
            }
        }
        val nextIdx = (baseIdx + delta).coerceIn(0, MINUTE_BUCKETS.lastIndex)
        return MINUTE_BUCKETS[nextIdx]
    }

    /**
     * Schedules summary for SetDND's Schedules row.
     */
    fun formatSchedulesSummary(enabledSchedules: List<Pair<String, String>>): String = when (enabledSchedules.size) {
        0 -> "None"
        1 -> {
            val (name, trigger) = enabledSchedules[0]
            if (trigger.isNotBlank()) "$name · $trigger" else name
        }
        2 -> "${enabledSchedules[0].first} and ${enabledSchedules[1].first}"
        else -> "${enabledSchedules.size} schedules on"
    }

    /**
     * Applies AOSP 17 message-sender selection overlap rules
     * (`ZenModePrioritySendersPreferenceController.java:400-465`).
     */
    fun applyMessageSenderSelection(
        currentMessages: Int,
        currentConversations: Int,
        newMessages: Int,
    ): Pair<Int, Int> = when (newMessages) {
        SENDERS_ANY -> Pair(SENDERS_ANY, CONVO_ANYONE)
        SENDERS_NONE -> Pair(SENDERS_NONE, CONVO_NONE)
        else -> {
            val nextConvo = if (currentMessages == SENDERS_ANY) CONVO_NONE else currentConversations
            Pair(newMessages, nextConvo)
        }
    }

    /**
     * Applies AOSP 17 conversation-sender selection overlap rules
     * (`ZenModePrioritySendersPreferenceController.java:400-465`).
     */
    fun applyConversationSenderSelection(
        currentMessages: Int,
        newConversations: Int,
    ): Pair<Int, Int> {
        val nextMessages = if (currentMessages == SENDERS_ANY && newConversations != CONVO_ANYONE) {
            SENDERS_NONE
        } else {
            currentMessages
        }
        return Pair(nextMessages, newConversations)
    }

    /** Formats schedule days (`Calendar.SUNDAY=1 .. Calendar.SATURDAY=7`). */
    fun formatScheduleDays(days: List<Int>): String {
        val sorted = days.filter { it in 1..7 }.distinct().sorted()
        if (sorted.isEmpty()) return "No days"
        if (sorted == ALL_DAYS) return "Every day"
        if (sorted == listOf(2, 3, 4, 5, 6)) return "Mon–Fri"
        if (sorted == listOf(1, 7)) return "Weekends"
        val names = mapOf(
            1 to "Sun",
            2 to "Mon",
            3 to "Tue",
            4 to "Wed",
            5 to "Thu",
            6 to "Fri",
            7 to "Sat",
        )
        return sorted.mapNotNull { names[it] }.joinToString(", ")
    }

    /** Formats hour/minute into 12-hour or 24-hour clock string. */
    fun formatScheduleTime(hour: Int, minute: Int, use24Hour: Boolean = false): String {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        return if (use24Hour) {
            "%02d:%02d".format(java.util.Locale.US, h, m)
        } else {
            val amPm = if (h < 12) "AM" else "PM"
            val h12 = when {
                h == 0 -> 12
                h > 12 -> h - 12
                else -> h
            }
            "%d:%02d %s".format(java.util.Locale.US, h12, m, amPm)
        }
    }

    /** Formats a full schedule time window (e.g. `"Sun–Thu · 10:00 PM – 7:00 AM"`). */
    fun formatScheduleWindow(
        days: List<Int>,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        use24Hour: Boolean = false,
    ): String {
        val dayText = formatScheduleDays(days)
        val start = formatScheduleTime(startHour, startMinute, use24Hour)
        val end = formatScheduleTime(endHour, endMinute, use24Hour)
        return "$dayText · $start – $end"
    }
}
