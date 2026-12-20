/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * UI state models for VibeOS v5 Do Not Disturb / Modes sub-pages.
 */
data class DndPolicyState(
    val dndOn: Boolean = false,
    val callSenders: Int = DndSettingsLogic.SENDERS_STARRED,
    val repeatCallersAllowed: Boolean = true,
    val repeatCallersThresholdMinutes: Int = 15,
    val messageSenders: Int = DndSettingsLogic.SENDERS_NONE,
    val conversationSenders: Int = DndSettingsLogic.CONVO_NONE,
    val allowPriorityChannels: Boolean = true,
    val alarmsAllowed: Boolean = true,
    val mediaAllowed: Boolean = true,
    val touchSoundsAllowed: Boolean = false,
    val remindersAllowed: Boolean = false,
    val eventsAllowed: Boolean = false,
    val suppressedVisualEffects: Int = 0,
    val hasNotificationLed: Boolean = false,
    val durationMinutes: Int = DndSettingsLogic.DURATION_FOREVER,
    val errorMessage: String? = null,
)

data class DndOverviewSummaries(
    val peopleSummary: String,
    val appsSummary: String,
    val alarmsSummary: String,
    val schedulesSummary: String,
    val durationSummary: String,
    val displayOptionsSummary: String,
    val bedtimeSummary: String? = null,
    val bedtimeRuleId: String? = null,
)

data class DndBypassAppUi(
    val packageName: String,
    val uid: Int,
    val label: String,
    val bypassingChannelCount: Int,
    val totalChannelCount: Int,
    val allChannelsBypass: Boolean,
) {
    val summary: String
        get() = when {
            bypassingChannelCount <= 0 -> "None"
            allChannelsBypass -> "All notifications"
            else -> "Some notifications"
        }
}

data class DndAppsState(
    val allowPriorityChannels: Boolean = true,
    val bypassingApps: List<DndBypassAppUi> = emptyList(),
    val addableApps: List<DndBypassAppUi> = emptyList(),
    val errorMessage: String? = null,
)

data class DndBypassChannelUi(
    val id: String,
    val name: String,
    val groupName: String? = null,
    val bypassDnd: Boolean = false,
    val configurable: Boolean = true,
)

data class DndAppBypassDetailState(
    val packageName: String,
    val uid: Int,
    val appLabel: String,
    val allowPriorityChannels: Boolean = true,
    val channels: List<DndBypassChannelUi> = emptyList(),
    val errorMessage: String? = null,
) {
    val allChannelsBypass: Boolean
        get() = channels.isNotEmpty() && channels.all { it.bypassDnd }
}

data class DndScheduleItemUi(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val active: Boolean,
    val triggerDescription: String,
    val isTimeSchedule: Boolean,
    val days: List<Int> = DndSettingsLogic.ALL_DAYS,
    val startHour: Int = 22,
    val startMinute: Int = 0,
    val endHour: Int = 7,
    val endMinute: Int = 0,
    val exitAtAlarm: Boolean = false,
    val canDelete: Boolean = true,
    val ownerLabel: String? = null,
)

data class DndSchedulesState(
    val schedules: List<DndScheduleItemUi> = emptyList(),
    val use24Hour: Boolean = false,
    val errorMessage: String? = null,
)
