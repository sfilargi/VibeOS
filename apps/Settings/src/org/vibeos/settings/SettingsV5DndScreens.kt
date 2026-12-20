/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.UnderlineTextField
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/**
 * VibeOS v5 Do Not Disturb / Modes sub-pages (AOSP 17 `notification/modes/`),
 * built strictly from the existing v5 Settings components (`ListScreen`, `ScreenHeader`,
 * `SectionLabel`, `ListRow`, `SettingsSwitchRow`, `SettingsValueRow`, `Chip`, `PillButton`,
 * `CircleIconButton`, `IconBadge`, `AccentDot`, `SettingsFootnote`, `UnderlineTextField`)
 * with zero new visual language.
 */

@Composable
private fun DndChoiceRow(
    title: String,
    selected: Boolean,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailing = if (selected) {
            { VibeIcon(VibeIcons.Check, 18.dp) }
        } else {
            null
        },
    )
}

/** Settings › Sound / Notifications › Do Not Disturb › People (AOSP ZenModePeople/Calls/Messages). */
@Composable
fun SetDndPeopleScreen(
    state: DndPolicyState,
    onBack: () -> Unit = {},
    onSelectCallSenders: (Int) -> Unit = {},
    onToggleRepeatCallers: (Boolean) -> Unit = {},
    onSelectMessageSenders: (Int) -> Unit = {},
    onSelectConversationSenders: (Int) -> Unit = {},
) {
    val callsSummary = DndSettingsLogic.formatCallsSummary(state.callSenders, state.repeatCallersAllowed)
    val messagesSummary = DndSettingsLogic.formatMessagesSummary(state.messageSenders, state.conversationSenders)

    ListScreen(
        header = {
            ScreenHeader(
                title = "People",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SectionLabel("Calls · $callsSummary", top = 8.dp)
        DndChoiceRow(
            title = "Starred contacts",
            selected = state.callSenders == DndSettingsLogic.SENDERS_STARRED,
            onClick = { onSelectCallSenders(DndSettingsLogic.SENDERS_STARRED) },
        )
        DndChoiceRow(
            title = "Contacts",
            selected = state.callSenders == DndSettingsLogic.SENDERS_CONTACTS,
            onClick = { onSelectCallSenders(DndSettingsLogic.SENDERS_CONTACTS) },
        )
        DndChoiceRow(
            title = "Anyone",
            selected = state.callSenders == DndSettingsLogic.SENDERS_ANY,
            onClick = { onSelectCallSenders(DndSettingsLogic.SENDERS_ANY) },
        )
        DndChoiceRow(
            title = "None",
            selected = state.callSenders == DndSettingsLogic.SENDERS_NONE,
            onClick = { onSelectCallSenders(DndSettingsLogic.SENDERS_NONE) },
        )
        val repeatForced = state.callSenders == DndSettingsLogic.SENDERS_ANY
        SettingsSwitchRow(
            title = "Allow repeat callers",
            subtitle = "If the same person calls a second time within a ${state.repeatCallersThresholdMinutes}-minute period",
            checked = repeatForced || state.repeatCallersAllowed,
            enabled = !repeatForced,
            onCheckedChange = onToggleRepeatCallers,
        )

        SectionLabel("Messages · $messagesSummary")
        DndChoiceRow(
            title = "Starred contacts",
            selected = state.messageSenders == DndSettingsLogic.SENDERS_STARRED,
            onClick = { onSelectMessageSenders(DndSettingsLogic.SENDERS_STARRED) },
        )
        DndChoiceRow(
            title = "Contacts",
            selected = state.messageSenders == DndSettingsLogic.SENDERS_CONTACTS,
            onClick = { onSelectMessageSenders(DndSettingsLogic.SENDERS_CONTACTS) },
        )
        DndChoiceRow(
            title = "Anyone",
            selected = state.messageSenders == DndSettingsLogic.SENDERS_ANY,
            onClick = { onSelectMessageSenders(DndSettingsLogic.SENDERS_ANY) },
        )
        DndChoiceRow(
            title = "None",
            selected = state.messageSenders == DndSettingsLogic.SENDERS_NONE,
            onClick = { onSelectMessageSenders(DndSettingsLogic.SENDERS_NONE) },
        )

        SectionLabel("Conversations")
        DndChoiceRow(
            title = "All conversations",
            selected = state.conversationSenders == DndSettingsLogic.CONVO_ANYONE,
            onClick = { onSelectConversationSenders(DndSettingsLogic.CONVO_ANYONE) },
        )
        DndChoiceRow(
            title = "Priority conversations",
            selected = state.conversationSenders == DndSettingsLogic.CONVO_IMPORTANT,
            onClick = { onSelectConversationSenders(DndSettingsLogic.CONVO_IMPORTANT) },
        )
        DndChoiceRow(
            title = "None",
            selected = state.conversationSenders == DndSettingsLogic.CONVO_NONE,
            onClick = { onSelectConversationSenders(DndSettingsLogic.CONVO_NONE) },
        )
    }
}

/** Settings › Do Not Disturb › Apps (AOSP ZenModeAppsFragment & ZenModeSelectBypassingAppsFragment). */
@Composable
fun SetDndAppsScreen(
    state: DndAppsState,
    onBack: () -> Unit = {},
    onSetAllowPriorityChannels: (Boolean) -> Unit = {},
    onOpenAppChannels: (DndBypassAppUi) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Apps",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SectionLabel("Apps that can interrupt", top = 8.dp)
        DndChoiceRow(
            title = "Selected apps",
            subtitle = "Apps with channels allowed to override Do Not Disturb",
            selected = state.allowPriorityChannels,
            onClick = { onSetAllowPriorityChannels(true) },
        )
        DndChoiceRow(
            title = "None",
            subtitle = "No apps can interrupt when Do Not Disturb is on",
            selected = !state.allowPriorityChannels,
            onClick = { onSetAllowPriorityChannels(false) },
        )

        if (state.allowPriorityChannels) {
            SectionLabel("Can interrupt")
            if (state.bypassingApps.isEmpty()) {
                SettingsFootnote("No apps are currently allowed to interrupt Do Not Disturb.")
            } else {
                state.bypassingApps.forEach { app ->
                    ListRow(
                        title = app.label,
                        subtitle = app.summary,
                        leading = { IconBadge(VibeIcons.Grid) },
                        onClick = { onOpenAppChannels(app) },
                    )
                }
            }

            if (state.addableApps.isNotEmpty()) {
                SectionLabel("Add apps")
                state.addableApps.forEach { app ->
                    ListRow(
                        title = app.label,
                        leading = { IconBadge(VibeIcons.Plus) },
                        onClick = { onOpenAppChannels(app) },
                    )
                }
            }
        }
    }
}

/** Settings › Do Not Disturb › Apps › <App> (AOSP AppChannelsBypassingDndPreferenceController). */
@Composable
fun SetDndAppChannelsScreen(
    state: DndAppBypassDetailState,
    onBack: () -> Unit = {},
    onToggleAllChannels: (Boolean) -> Unit = {},
    onToggleChannel: (String, Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.appLabel.ifBlank { state.packageName },
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        if (!state.allowPriorityChannels) {
            SettingsFootnote("App interruptions are currently set to None for Do Not Disturb.")
        }

        SettingsSwitchRow(
            title = "Allow all notifications",
            subtitle = "Let every notification category from this app interrupt Do Not Disturb",
            checked = state.allChannelsBypass,
            enabled = state.channels.isNotEmpty(),
            onCheckedChange = onToggleAllChannels,
            leading = { IconBadge(VibeIcons.Bell) },
        )

        if (state.channels.isEmpty()) {
            SettingsFootnote("This app has no active notification categories.")
        } else {
            SectionLabel("Categories")
            state.channels.forEach { ch ->
                SettingsSwitchRow(
                    title = ch.name,
                    subtitle = ch.groupName,
                    checked = ch.bypassDnd,
                    enabled = ch.configurable,
                    onCheckedChange = { on -> onToggleChannel(ch.id, on) },
                )
            }
        }
    }
}

/** Settings › Do Not Disturb › Alarms and other interruptions (AOSP ZenModeOtherFragment). */
@Composable
fun SetDndAlarmsScreen(
    state: DndPolicyState,
    onBack: () -> Unit = {},
    onToggleCategory: (Int, Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Alarms & other interruptions",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SettingsSwitchRow(
            title = "Alarms",
            checked = state.alarmsAllowed,
            onCheckedChange = { onToggleCategory(DndSettingsLogic.PRIORITY_CATEGORY_ALARMS, it) },
            leading = { IconBadge(VibeIcons.AlarmClock) },
        )
        SettingsSwitchRow(
            title = "Media sounds",
            subtitle = "Sounds from videos, games, and other media",
            checked = state.mediaAllowed,
            onCheckedChange = { onToggleCategory(DndSettingsLogic.PRIORITY_CATEGORY_MEDIA, it) },
            leading = { IconBadge(VibeIcons.Volume) },
        )
        SettingsSwitchRow(
            title = "Touch sounds",
            subtitle = "Sounds from the keyboard and other buttons",
            checked = state.touchSoundsAllowed,
            onCheckedChange = { onToggleCategory(DndSettingsLogic.PRIORITY_CATEGORY_SYSTEM, it) },
        )
        SettingsSwitchRow(
            title = "Reminders",
            checked = state.remindersAllowed,
            onCheckedChange = { onToggleCategory(DndSettingsLogic.PRIORITY_CATEGORY_REMINDERS, it) },
        )
        SettingsSwitchRow(
            title = "Calendar events",
            checked = state.eventsAllowed,
            onCheckedChange = { onToggleCategory(DndSettingsLogic.PRIORITY_CATEGORY_EVENTS, it) },
            leading = { IconBadge(VibeIcons.Calendar) },
        )
    }
}

/** Settings › Do Not Disturb › Display options for hidden notifications (AOSP ZenModeNotifVisFragment). */
@Composable
fun SetDndDisplayOptionsScreen(
    state: DndPolicyState,
    onBack: () -> Unit = {},
    onSelectPreset: (DndSettingsLogic.VisualEffectPreset) -> Unit = {},
    onToggleEffect: (Int, Boolean) -> Unit = { _, _ -> },
) {
    val preset = DndSettingsLogic.detectVisualPreset(
        suppressedVisualEffects = state.suppressedVisualEffects,
        hasLed = state.hasNotificationLed,
    )
    ListScreen(
        header = {
            ScreenHeader(
                title = "Display options",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SectionLabel("Hidden notifications", top = 8.dp)
        DndChoiceRow(
            title = "No sound from notifications",
            subtitle = "Notifications are shown on screen as usual",
            selected = preset == DndSettingsLogic.VisualEffectPreset.NO_SOUND_ONLY,
            onClick = { onSelectPreset(DndSettingsLogic.VisualEffectPreset.NO_SOUND_ONLY) },
        )
        DndChoiceRow(
            title = "No visuals or sound from notifications",
            subtitle = "Hide notifications from screen, status bar, and shade",
            selected = preset == DndSettingsLogic.VisualEffectPreset.NO_VISUALS_OR_SOUND,
            onClick = { onSelectPreset(DndSettingsLogic.VisualEffectPreset.NO_VISUALS_OR_SOUND) },
        )

        SectionLabel("When the screen is off")
        SettingsSwitchRow(
            title = "Don’t turn on screen",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_FULL_SCREEN_INTENT,
            ),
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_FULL_SCREEN_INTENT, it) },
        )
        if (state.hasNotificationLed) {
            SettingsSwitchRow(
                title = "Don’t blink light",
                checked = DndSettingsLogic.isEffectChecked(
                    state.suppressedVisualEffects,
                    DndSettingsLogic.SUPPRESSED_LIGHTS,
                ),
                onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_LIGHTS, it) },
            )
        }
        SettingsSwitchRow(
            title = "Don’t wake for notifications",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_AMBIENT,
            ),
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_AMBIENT, it) },
        )

        SectionLabel("When the screen is on")
        SettingsSwitchRow(
            title = "Hide notification dots on app icons",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_BADGE,
            ),
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_BADGE, it) },
        )
        val statusBarForced = DndSettingsLogic.isEffectControlledByShadeSuppression(
            state.suppressedVisualEffects,
            DndSettingsLogic.SUPPRESSED_STATUS_BAR,
        )
        SettingsSwitchRow(
            title = "Hide status bar icons at top of screen",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_STATUS_BAR,
            ),
            enabled = !statusBarForced,
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_STATUS_BAR, it) },
        )
        val peekForced = DndSettingsLogic.isEffectControlledByShadeSuppression(
            state.suppressedVisualEffects,
            DndSettingsLogic.SUPPRESSED_PEEK,
        )
        SettingsSwitchRow(
            title = "Don’t pop notifications on screen",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_PEEK,
            ),
            enabled = !peekForced,
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_PEEK, it) },
        )
        SettingsSwitchRow(
            title = "Hide from pull-down shade",
            checked = DndSettingsLogic.isEffectChecked(
                state.suppressedVisualEffects,
                DndSettingsLogic.SUPPRESSED_NOTIFICATION_LIST,
            ),
            onCheckedChange = { onToggleEffect(DndSettingsLogic.SUPPRESSED_NOTIFICATION_LIST, it) },
        )
    }
}

/** Settings › Do Not Disturb › Duration for quick settings (AOSP DndDurationDialogFactory). */
@Composable
fun SetDndDurationScreen(
    durationMinutes: Int,
    onBack: () -> Unit = {},
    onSelectDuration: (Int) -> Unit = {},
) {
    val isTimed = durationMinutes > 0
    val timedValue = if (isTimed) durationMinutes else DndSettingsLogic.DEFAULT_TIMED_DURATION_MINUTES

    ListScreen(
        header = {
            ScreenHeader(
                title = "Duration",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsFootnote("Choose how long Do Not Disturb stays on when you turn it on from Quick Settings.")
        DndChoiceRow(
            title = "Until you turn off",
            selected = durationMinutes == DndSettingsLogic.DURATION_FOREVER,
            onClick = { onSelectDuration(DndSettingsLogic.DURATION_FOREVER) },
        )
        DndChoiceRow(
            title = "For ${DndSettingsLogic.formatDurationSummary(timedValue)}",
            selected = isTimed,
            onClick = { onSelectDuration(timedValue) },
        )
        if (isTimed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = VibeIcons.ArrowLeft,
                    contentDescription = "Shorter duration",
                    onClick = {
                        onSelectDuration(DndSettingsLogic.stepDurationBucket(timedValue, -1))
                    },
                    size = 44.dp,
                )
                VibeText(
                    text = DndSettingsLogic.formatDurationSummary(timedValue),
                    style = VibeTheme.type.bodyMedium,
                )
                CircleIconButton(
                    icon = VibeIcons.ArrowRight,
                    contentDescription = "Longer duration",
                    onClick = {
                        onSelectDuration(DndSettingsLogic.stepDurationBucket(timedValue, +1))
                    },
                    size = 44.dp,
                )
            }
        }
        DndChoiceRow(
            title = "Ask every time",
            selected = durationMinutes < 0,
            onClick = { onSelectDuration(DndSettingsLogic.DURATION_PROMPT) },
        )
    }
}

/** Settings › Do Not Disturb › Schedules (AOSP ZenModesListFragment / AutomaticZenRules). */
@Composable
fun SetDndSchedulesScreen(
    state: DndSchedulesState,
    onBack: () -> Unit = {},
    onToggleSchedule: (String, Boolean) -> Unit = { _, _ -> },
    onOpenSchedule: (String) -> Unit = {},
    onAddSchedule: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Schedules",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        if (state.schedules.isEmpty()) {
            SettingsFootnote("No schedules set. Add a time schedule to turn on Do Not Disturb automatically.")
        } else {
            state.schedules.forEach { sched ->
                val subtitle = buildList {
                    if (sched.active) add("Active")
                    if (sched.triggerDescription.isNotBlank()) add(sched.triggerDescription)
                    if (!sched.ownerLabel.isNullOrBlank()) add(sched.ownerLabel)
                }.joinToString(" · ").ifEmpty { if (sched.enabled) "On" else "Off" }

                ListRow(
                    title = sched.name,
                    subtitle = subtitle,
                    leading = if (sched.active) {
                        { AccentDot() }
                    } else {
                        { IconBadge(VibeIcons.Clock) }
                    },
                    onClick = { onOpenSchedule(sched.id) },
                    trailing = {
                        SettingsSwitch(
                            checked = sched.enabled,
                            onCheckedChange = { on -> onToggleSchedule(sched.id, on) },
                            contentDescription = sched.name,
                        )
                    },
                )
            }
        }

        ListRow(
            title = "Add schedule",
            subtitle = "Turn on Do Not Disturb on selected days and times",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onAddSchedule,
        )
    }
}

private val DayChipLabels = listOf(
    1 to "Sun",
    2 to "Mon",
    3 to "Tue",
    4 to "Wed",
    5 to "Thu",
    6 to "Fri",
    7 to "Sat",
)

/** Settings › Do Not Disturb › Schedules › Edit / Add schedule (AOSP ZenModeSetScheduleFragment). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetDndScheduleDetailScreen(
    schedule: DndScheduleItemUi?,
    use24Hour: Boolean,
    onBack: () -> Unit = {},
    onSaveTimeSchedule: (
        ruleId: String?,
        name: String,
        days: List<Int>,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        exitAtAlarm: Boolean,
        enabled: Boolean,
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onToggleSchedule: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteSchedule: (String) -> Unit = {},
) {
    val isNew = schedule == null
    val isTime = schedule == null || schedule.isTimeSchedule
    val nameFieldState = rememberTextFieldState(initialText = schedule?.name ?: "Sleeping")
    var days by remember(schedule?.id) {
        mutableStateOf(schedule?.days?.toSet() ?: DndSettingsLogic.WEEKDAYS_SUN_THU.toSet())
    }
    var startHour by remember(schedule?.id) { mutableIntStateOf(schedule?.startHour ?: 22) }
    var startMinute by remember(schedule?.id) { mutableIntStateOf(schedule?.startMinute ?: 0) }
    var endHour by remember(schedule?.id) { mutableIntStateOf(schedule?.endHour ?: 7) }
    var endMinute by remember(schedule?.id) { mutableIntStateOf(schedule?.endMinute ?: 0) }
    var exitAtAlarm by remember(schedule?.id) { mutableStateOf(schedule?.exitAtAlarm ?: false) }
    var enabled by remember(schedule?.id) { mutableStateOf(schedule?.enabled ?: true) }

    ListScreen(
        header = {
            ScreenHeader(
                title = if (isNew) "Add schedule" else (schedule?.name ?: "Schedule"),
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (!isTime && schedule != null) {
            SettingsSwitchRow(
                title = "Use schedule",
                subtitle = schedule.triggerDescription.ifBlank { null },
                checked = schedule.enabled,
                onCheckedChange = { on -> onToggleSchedule(schedule.id, on) },
            )
            if (!schedule.ownerLabel.isNullOrBlank()) {
                SettingsFootnote("Managed by ${schedule.ownerLabel}.")
            }
            if (schedule.canDelete) {
                PillButton(
                    text = "Delete schedule",
                    onClick = { onDeleteSchedule(schedule.id) },
                    modifier = Modifier.padding(top = 20.dp),
                )
            }
        } else {
            SectionLabel("Name", top = 8.dp)
            UnderlineTextField(
                state = nameFieldState,
                placeholder = "Schedule name",
                height = 48.dp,
                contentDescription = "Schedule name",
            )

            SectionLabel("Days")
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DayChipLabels.forEach { (dayNum, label) ->
                    val selected = dayNum in days
                    Chip(
                        text = label,
                        selected = selected,
                        onClick = {
                            val next = if (selected && days.size > 1) days - dayNum else days + dayNum
                            days = next
                        },
                    )
                }
            }

            SectionLabel("Time")
            TimeStepRow(
                label = "Start time",
                timeText = DndSettingsLogic.formatScheduleTime(startHour, startMinute, use24Hour),
                onStepMinutes = { delta ->
                    val total = ((startHour * 60 + startMinute + delta) % 1440 + 1440) % 1440
                    startHour = total / 60
                    startMinute = total % 60
                },
            )
            TimeStepRow(
                label = "End time",
                timeText = DndSettingsLogic.formatScheduleTime(endHour, endMinute, use24Hour),
                onStepMinutes = { delta ->
                    val total = ((endHour * 60 + endMinute + delta) % 1440 + 1440) % 1440
                    endHour = total / 60
                    endMinute = total % 60
                },
            )

            SettingsSwitchRow(
                title = "Alarm can override end time",
                subtitle = "Turn off early when your next alarm rings",
                checked = exitAtAlarm,
                onCheckedChange = { exitAtAlarm = it },
            )

            if (!isNew) {
                SettingsSwitchRow(
                    title = "Enabled",
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PillButton(
                    text = "Save",
                    filled = true,
                    onClick = {
                        onSaveTimeSchedule(
                            schedule?.id,
                            nameFieldState.text.toString(),
                            days.toList().sorted(),
                            startHour,
                            startMinute,
                            endHour,
                            endMinute,
                            exitAtAlarm,
                            enabled,
                        )
                    },
                )
                if (schedule != null && schedule.canDelete) {
                    PillButton(
                        text = "Delete",
                        onClick = { onDeleteSchedule(schedule.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeStepRow(
    label: String,
    timeText: String,
    onStepMinutes: (Int) -> Unit,
) {
    ListRow(
        title = label,
        subtitle = timeText,
        trailing = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = VibeIcons.ArrowLeft,
                    contentDescription = "$label earlier",
                    onClick = { onStepMinutes(-30) },
                    size = 40.dp,
                )
                CircleIconButton(
                    icon = VibeIcons.ArrowRight,
                    contentDescription = "$label later",
                    onClick = { onStepMinutes(+30) },
                    size = 40.dp,
                )
            }
        },
    )
}
