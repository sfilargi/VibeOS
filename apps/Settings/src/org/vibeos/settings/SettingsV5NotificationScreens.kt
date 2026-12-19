/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeTheme

/**
 * VibeOS v5 notification settings sub-pages (v34-notifpages), built strictly from the
 * existing v5 Settings components (`ListScreen`, `ScreenHeader`, `SectionLabel`, `ListRow`,
 * `SettingsSwitchRow`, `SettingsValueRow`, `Chip`, `PillButton`, `IconBadge`, `InitialBadge`,
 * `AccentDot`, `SettingsFootnote`) with zero new visual language.
 *
 * Covers:
 * - Per-app notifications (`SetAppNotificationDetailScreen`)
 * - Channel & conversation channel settings (`SetChannelNotificationScreen`)
 * - Notification history (`SetNotificationHistoryScreen`)
 * - Conversations (`SetConversationsScreen`)
 * - Bubbles & per-app bubbles (`SetBubblesScreen`, `SetAppBubblesScreen`)
 * - Notifications on lock screen (`SetLockScreenNotificationsScreen`)
 */

private fun firstInitial(label: String): String =
    label.trim().firstOrNull()?.uppercase() ?: "?"

/** Settings › Notifications › App notifications › <App> (AOSP AppNotificationSettings). */
@Composable
fun SetAppNotificationDetailScreen(
    state: AppNotificationDetailState,
    onBack: () -> Unit = {},
    onToggleAppNotifications: (Boolean) -> Unit = {},
    onToggleGroupBlocked: (String, Boolean) -> Unit = { _, _ -> },
    onToggleChannel: (String, Boolean) -> Unit = { _, _ -> },
    onOpenChannel: (String, String?) -> Unit = { _, _ -> },
    onShowAllChannels: () -> Unit = {},
    onToggleDefaultAllowSound: (Boolean) -> Unit = {},
    onSelectDefaultVisibility: (Int) -> Unit = {},
    onToggleDefaultOverrideDnd: (Boolean) -> Unit = {},
    onToggleAppBadge: (Boolean) -> Unit = {},
    onOpenAppBubbles: () -> Unit = {},
    onOpenAdditionalSettings: () -> Unit = {},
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
        val masterSubtitle = when {
            state.permissionLocked -> "This app doesn’t send notifications"
            !state.canToggleApp -> "Notifications for this app can’t be turned off"
            else -> null
        }
        SettingsSwitchRow(
            title = "All ${state.appLabel.ifBlank { state.packageName }} notifications",
            subtitle = masterSubtitle,
            checked = state.notificationsEnabled,
            enabled = state.canToggleApp,
            onCheckedChange = onToggleAppNotifications,
            leading = { IconBadge(VibeIcons.Bell) },
        )

        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        if (state.notificationsEnabled) {
            if (state.onlyHasDefaultChannel && state.defaultChannel != null) {
                val def = state.defaultChannel
                SectionLabel("Notification options", top = 20.dp)
                SettingsSwitchRow(
                    title = "Allow sound",
                    checked = NotificationSettingsLogic.isAllowSoundChecked(def.importance),
                    enabled = def.configurable,
                    onCheckedChange = onToggleDefaultAllowSound,
                )
                if (def.visibility.showLockScreenVisibility && def.visibilityOptions.isNotEmpty()) {
                    SectionLabel("Lock screen")
                    def.visibilityOptions.forEach { option ->
                        ListRow(
                            title = option.label,
                            onClick = { onSelectDefaultVisibility(option.value) },
                            trailing = if (option.value == def.effectiveVisibility) {
                                { VibeIcon(VibeIcons.Check, 18.dp) }
                            } else {
                                null
                            },
                        )
                    }
                }
                if (def.visibility.showOverrideDnd) {
                    SettingsSwitchRow(
                        title = "Override Do Not Disturb",
                        subtitle = "Let these notifications interrupt when Do Not Disturb is on",
                        checked = def.bypassDnd,
                        onCheckedChange = onToggleDefaultOverrideDnd,
                    )
                }
            } else {
                if (state.conversations.isNotEmpty()) {
                    SectionLabel("Conversations", top = 20.dp)
                    state.conversations.forEach { convo ->
                        val isHighlighted = state.highlightConversationId != null &&
                            convo.conversationId == state.highlightConversationId
                        ListRow(
                            title = convo.title,
                            subtitle = convo.subtitle.ifBlank { null },
                            leading = { InitialBadge(firstInitial(convo.title)) },
                            trailing = if (convo.isPriority || isHighlighted) {
                                { AccentDot() }
                            } else {
                                null
                            },
                            onClick = { onOpenChannel(convo.parentChannelId, convo.conversationId) },
                        )
                    }
                }

                state.channelGroups.forEach { group ->
                    if (group.id != null) {
                        SettingsSwitchRow(
                            title = group.name,
                            subtitle = if (group.blocked) {
                                "All categories in this group are off"
                            } else {
                                "Category group"
                            },
                            checked = !group.blocked,
                            enabled = group.canToggleGroup,
                            onCheckedChange = { allow -> onToggleGroupBlocked(group.id, !allow) },
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    } else {
                        SectionLabel(group.name, top = 24.dp)
                    }

                    if (!group.blocked) {
                        group.channels.forEach { ch ->
                            val subtitle = ch.description ?: NotificationSettingsLogic.formatChannelSummary(
                                importance = ch.importance,
                            )
                            ListRow(
                                title = ch.name,
                                subtitle = subtitle,
                                leading = if (ch.highlighted) {
                                    { AccentDot() }
                                } else {
                                    null
                                },
                                onClick = { onOpenChannel(ch.id, null) },
                                trailing = {
                                    SettingsSwitch(
                                        checked = ch.enabled,
                                        enabled = ch.canToggle,
                                        onCheckedChange = { on -> onToggleChannel(ch.id, on) },
                                        contentDescription = ch.name,
                                    )
                                },
                            )
                        }
                    }
                }

                if (state.hiddenChannelCount > 0) {
                    PillButton(
                        text = "Show unused categories (${state.hiddenChannelCount})",
                        onClick = onShowAllChannels,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                } else if (state.totalChannelCount == 0 && state.conversations.isEmpty()) {
                    SettingsFootnote("This app hasn’t sent you any notifications.")
                }
            }

            if (state.showAppBadgeRow || state.showAppBubblesRow || state.hasAdditionalSettingsInApp) {
                SectionLabel("Options")
                if (state.showAppBadgeRow) {
                    SettingsSwitchRow(
                        title = "Allow notification dot",
                        checked = state.appShowBadge,
                        onCheckedChange = onToggleAppBadge,
                    )
                }
                if (state.showAppBubblesRow) {
                    SettingsEntryRow(
                        SettingsEntry(
                            VibeIcons.MessageText,
                            "Bubbles",
                            state.appBubbleSummary,
                            onClick = onOpenAppBubbles,
                        ),
                    )
                }
                if (state.hasAdditionalSettingsInApp) {
                    SettingsEntryRow(
                        SettingsEntry(
                            VibeIcons.Gear,
                            "Additional settings in the app",
                            onClick = onOpenAdditionalSettings,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Settings › Notifications › App notifications › <App> › <Channel / Conversation>
 * (AOSP ChannelNotificationSettings & ConversationNotificationSettings).
 */
@Composable
fun SetChannelNotificationScreen(
    state: ChannelNotificationState,
    onBack: () -> Unit = {},
    onToggleChannelEnabled: (Boolean) -> Unit = {},
    onSelectAlertMode: (NotificationSettingsLogic.ChannelAlertMode) -> Unit = {},
    onSelectConversationPriority: (NotificationSettingsLogic.ConversationPriorityMode) -> Unit = {},
    onTogglePopOnScreen: (Boolean) -> Unit = {},
    onToggleMinimized: (Boolean) -> Unit = {},
    onPickSound: () -> Unit = {},
    onToggleVibration: (Boolean) -> Unit = {},
    onToggleLights: (Boolean) -> Unit = {},
    onSelectLockScreenVisibility: (Int) -> Unit = {},
    onToggleBadge: (Boolean) -> Unit = {},
    onToggleOverrideDnd: (Boolean) -> Unit = {},
    onToggleBubbleConversation: (Boolean) -> Unit = {},
    onOpenAppBubbles: () -> Unit = {},
    onDemoteConversation: () -> Unit = {},
    onPromoteConversation: () -> Unit = {},
) {
    val headerTitle = state.conversationTitle?.takeIf { state.isConversation && !state.isDemotedConversation }
        ?: state.channelName.ifBlank { state.channelId }
    val contextParts = listOfNotNull(
        state.appLabel.takeIf { it.isNotBlank() },
        state.groupName,
        state.parentChannelName.takeIf { state.isConversation && !state.isDemotedConversation },
    ).distinct()

    ListScreen(
        header = {
            ScreenHeader(
                title = headerTitle,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (contextParts.isNotEmpty()) {
            SettingsFootnote(contextParts.joinToString(" · "))
        }
        if (state.description != null) {
            SettingsFootnote(state.description)
        }
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SettingsSwitchRow(
            title = "Show notifications",
            checked = state.enabled,
            enabled = state.canToggle && !state.appBanned && !state.groupBlocked,
            onCheckedChange = onToggleChannelEnabled,
            leading = { IconBadge(VibeIcons.Bell) },
        )

        val vis = state.visibility

        if (vis.showConversationPriority) {
            val mode = NotificationSettingsLogic.conversationPriorityMode(
                importance = state.importance,
                isImportantConversation = state.isImportantConversation,
            )
            SectionLabel("Priority", top = 20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Chip(
                    text = "Priority",
                    selected = mode == NotificationSettingsLogic.ConversationPriorityMode.PRIORITY,
                    onClick = if (state.configurable) {
                        { onSelectConversationPriority(NotificationSettingsLogic.ConversationPriorityMode.PRIORITY) }
                    } else {
                        null
                    },
                )
                Chip(
                    text = "Default",
                    selected = mode == NotificationSettingsLogic.ConversationPriorityMode.DEFAULT,
                    onClick = if (state.configurable) {
                        { onSelectConversationPriority(NotificationSettingsLogic.ConversationPriorityMode.DEFAULT) }
                    } else {
                        null
                    },
                )
                Chip(
                    text = "Silent",
                    selected = mode == NotificationSettingsLogic.ConversationPriorityMode.SILENT,
                    onClick = if (state.configurable) {
                        { onSelectConversationPriority(NotificationSettingsLogic.ConversationPriorityMode.SILENT) }
                    } else {
                        null
                    },
                )
            }
            val modeNote = when (mode) {
                NotificationSettingsLogic.ConversationPriorityMode.PRIORITY ->
                    "Appears at top of conversation section, shows on lock screen, and can interrupt Do Not Disturb."
                NotificationSettingsLogic.ConversationPriorityMode.DEFAULT ->
                    "May ring or vibrate based on phone settings."
                NotificationSettingsLogic.ConversationPriorityMode.SILENT ->
                    "No sound or vibration."
            }
            SettingsFootnote(modeNote)
        }

        if (vis.showAlertVsSilent) {
            val alertMode = NotificationSettingsLogic.alertModeForImportance(state.importance)
            SectionLabel("Alerting", top = 20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Chip(
                    text = "Default",
                    selected = alertMode == NotificationSettingsLogic.ChannelAlertMode.ALERTING,
                    onClick = if (state.configurable) {
                        { onSelectAlertMode(NotificationSettingsLogic.ChannelAlertMode.ALERTING) }
                    } else {
                        null
                    },
                )
                Chip(
                    text = "Silent",
                    selected = alertMode == NotificationSettingsLogic.ChannelAlertMode.SILENT,
                    onClick = if (state.configurable) {
                        { onSelectAlertMode(NotificationSettingsLogic.ChannelAlertMode.SILENT) }
                    } else {
                        null
                    },
                )
            }
        }

        if (vis.showPopOnScreen) {
            SettingsSwitchRow(
                title = "Pop on screen",
                subtitle = "Show notifications as a banner across the top of the screen",
                checked = NotificationSettingsLogic.isPopOnScreen(state.importance),
                enabled = state.configurable,
                onCheckedChange = onTogglePopOnScreen,
            )
        }

        if (vis.showMinimize) {
            SettingsSwitchRow(
                title = "Minimize",
                subtitle = "Collapse notifications to one line in the shade",
                checked = NotificationSettingsLogic.isMinimized(state.importance),
                enabled = state.configurable,
                onCheckedChange = onToggleMinimized,
            )
        }

        if (vis.showBubbleConversation) {
            SettingsSwitchRow(
                title = "Bubble this conversation",
                checked = state.allowBubbles,
                onCheckedChange = onToggleBubbleConversation,
                leading = { IconBadge(VibeIcons.MessageText) },
            )
        }

        if (vis.showSound) {
            SettingsValueRow(
                title = "Sound",
                value = state.soundTitle,
                icon = VibeIcons.Volume,
                onClick = onPickSound,
            )
        }

        if (vis.showVibration) {
            SettingsSwitchRow(
                title = "Vibrate",
                checked = state.vibrationOn,
                onCheckedChange = onToggleVibration,
                leading = { IconBadge(VibeIcons.Vibrate) },
            )
        }

        if (vis.showLights) {
            SettingsSwitchRow(
                title = "Blink light",
                checked = state.lightsOn,
                onCheckedChange = onToggleLights,
            )
        }

        if (vis.showLockScreenVisibility && state.visibilityOptions.isNotEmpty()) {
            SectionLabel("Lock screen")
            state.visibilityOptions.forEach { option ->
                ListRow(
                    title = option.label,
                    onClick = { onSelectLockScreenVisibility(option.value) },
                    trailing = if (option.value == state.effectiveVisibility) {
                        { VibeIcon(VibeIcons.Check, 18.dp) }
                    } else {
                        null
                    },
                )
            }
        }

        if (vis.showBadge || vis.showOverrideDnd || state.showBubbleAppLink) {
            SectionLabel("Other")
            if (vis.showBadge) {
                SettingsSwitchRow(
                    title = "Show notification dot",
                    checked = state.showBadge,
                    onCheckedChange = onToggleBadge,
                )
            }
            if (vis.showOverrideDnd) {
                SettingsSwitchRow(
                    title = "Override Do Not Disturb",
                    subtitle = "Let these notifications interrupt when Do Not Disturb is on",
                    checked = state.bypassDnd,
                    onCheckedChange = onToggleOverrideDnd,
                    leading = { IconBadge(VibeIcons.Moon) },
                )
            }
            if (state.showBubbleAppLink) {
                SettingsEntryRow(
                    SettingsEntry(
                        VibeIcons.MessageText,
                        "App bubble settings",
                        "Manage bubbles for ${state.appLabel}",
                        onClick = onOpenAppBubbles,
                    ),
                )
            }
        }

        if (vis.showDemoteConversation) {
            SectionLabel("Conversation")
            ListRow(
                title = "Not a conversation",
                subtitle = "Remove from the Conversations section",
                leading = { IconBadge(VibeIcons.Ban) },
                onClick = onDemoteConversation,
            )
        } else if (vis.showPromoteConversation) {
            SectionLabel("Conversation")
            ListRow(
                title = "This is a conversation",
                subtitle = "Move back to the Conversations section",
                leading = { IconBadge(VibeIcons.Message) },
                onClick = onPromoteConversation,
            )
        }
    }
}

/** Settings › Notifications › Notification history (AOSP NotificationHistoryActivity). */
@Composable
fun SetNotificationHistoryScreen(
    state: NotificationHistoryState,
    onBack: () -> Unit = {},
    onToggleHistory: (Boolean) -> Unit = {},
    onOpenItem: (NotificationHistoryItemUi) -> Unit = {},
) {
    val expandedApps = remember { mutableStateMapOf<String, Boolean>() }

    ListScreen(
        header = {
            ScreenHeader(
                title = "Notification history",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use notification history",
            checked = state.enabled,
            onCheckedChange = onToggleHistory,
            leading = { IconBadge(VibeIcons.Clock) },
        )

        if (!state.enabled) {
            SettingsFootnote("Your recent and snoozed notifications will appear here.")
            return@ListScreen
        }

        if (state.accessError != null) {
            SettingsFootnote(state.accessError)
        }

        if (state.snoozed.isNotEmpty()) {
            SectionLabel("Snoozed", top = 20.dp)
            state.snoozed.forEach { item ->
                HistoryNotificationRow(item = item, onClick = { onOpenItem(item) })
            }
        }

        if (state.recentlyDismissed.isNotEmpty()) {
            SectionLabel("Recently dismissed", top = 20.dp)
            state.recentlyDismissed.forEach { item ->
                HistoryNotificationRow(item = item, onClick = { onOpenItem(item) })
            }
        }

        if (state.last24HoursByApp.isNotEmpty()) {
            SectionLabel("Last 24 hours", top = 24.dp)
            state.last24HoursByApp.forEachIndexed { idx, group ->
                val groupKey = "${group.packageName}|${group.uid}"
                val expanded = expandedApps[groupKey] ?: (idx == 0)
                val countLabel = if (group.items.size == 1) {
                    "1 notification"
                } else {
                    "${group.items.size} notifications"
                }
                ListRow(
                    title = group.appLabel,
                    subtitle = countLabel,
                    leading = { InitialBadge(firstInitial(group.appLabel)) },
                    trailing = { RowValue(if (expanded) "Hide" else "Show") },
                    onClick = { expandedApps[groupKey] = !expanded },
                )
                if (expanded) {
                    group.items.forEach { item ->
                        HistoryNotificationRow(item = item, onClick = { onOpenItem(item) })
                    }
                }
            }
        }

        if (state.snoozed.isEmpty() &&
            state.recentlyDismissed.isEmpty() &&
            state.last24HoursByApp.isEmpty() &&
            state.accessError == null
        ) {
            SettingsFootnote("No recent notifications.")
        }
    }
}

@Composable
private fun HistoryNotificationRow(
    item: NotificationHistoryItemUi,
    onClick: () -> Unit,
) {
    val sub = listOfNotNull(
        item.appLabel.takeIf { it.isNotBlank() && it != item.title },
        item.text.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    ListRow(
        title = item.title,
        subtitle = sub.ifBlank { null },
        trailing = { RowValue(item.relativeTime) },
        onClick = onClick,
    )
}

/** Settings › Notifications › Conversations (AOSP ConversationListSettings). */
@Composable
fun SetConversationsScreen(
    state: ConversationsState,
    onBack: () -> Unit = {},
    onOpenConversation: (ConversationEntryUi) -> Unit = {},
    onOpenRecentConversation: (ConversationEntryUi) -> Unit = {},
    onRemoveRecent: (ConversationEntryUi) -> Unit = {},
    onClearAllRecent: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Conversations", nav = HeaderNav.back(onBack))
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        if (state.priority.isNotEmpty()) {
            SectionLabel("Priority conversations", top = 8.dp)
            state.priority.forEach { entry ->
                ListRow(
                    title = entry.title,
                    subtitle = entry.subtitle.ifBlank { null },
                    leading = { InitialBadge(firstInitial(entry.title)) },
                    trailing = { AccentDot() },
                    onClick = { onOpenConversation(entry) },
                )
            }
        }

        if (state.modified.isNotEmpty()) {
            SectionLabel(
                "Modified conversations",
                top = if (state.priority.isEmpty()) 8.dp else 28.dp,
            )
            state.modified.forEach { entry ->
                ListRow(
                    title = entry.title,
                    subtitle = entry.subtitle.ifBlank { null },
                    leading = { InitialBadge(firstInitial(entry.title)) },
                    onClick = { onOpenConversation(entry) },
                )
            }
        }

        if (state.recent.isNotEmpty()) {
            SectionLabel(
                "Recent conversations",
                top = if (state.priority.isEmpty() && state.modified.isEmpty()) 8.dp else 28.dp,
            )
            state.recent.forEach { entry ->
                ListRow(
                    title = entry.title,
                    subtitle = entry.subtitle.ifBlank { null },
                    leading = { InitialBadge(firstInitial(entry.title)) },
                    trailing = if (entry.canRemoveRecent) {
                        {
                            CircleIconButton(
                                icon = VibeIcons.Close,
                                contentDescription = "Remove ${entry.title}",
                                onClick = { onRemoveRecent(entry) },
                                size = 36.dp,
                                iconSize = 16.dp,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = { onOpenRecentConversation(entry) },
                )
            }
            if (state.canClearRecent) {
                PillButton(
                    text = "Clear all",
                    onClick = onClearAllRecent,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }

        if (state.priority.isEmpty() &&
            state.modified.isEmpty() &&
            state.recent.isEmpty() &&
            state.errorMessage == null
        ) {
            SettingsFootnote("Your priority and modified conversations will appear here.")
        }
    }
}

/** Settings › Notifications › Bubbles (AOSP BubbleNotificationSettings + per-app list). */
@Composable
fun SetBubblesScreen(
    state: BubblesState,
    onBack: () -> Unit = {},
    onToggleGlobalBubbles: (Boolean) -> Unit = {},
    onOpenAppBubbles: (BubbleAppItemUi) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Bubbles", nav = HeaderNav.back(onBack))
        },
    ) {
        if (!state.supported) {
            SettingsFootnote("Bubbles aren’t supported on this device.")
            return@ListScreen
        }

        SettingsSwitchRow(
            title = "Allow apps to show bubbles",
            subtitle = "Some conversations can appear as floating icons on top of other apps",
            checked = state.globallyEnabled,
            onCheckedChange = onToggleGlobalBubbles,
            leading = { IconBadge(VibeIcons.MessageText) },
        )

        if (state.apps.isNotEmpty()) {
            SectionLabel("Apps", top = 24.dp)
            state.apps.forEach { app ->
                ListRow(
                    title = app.label,
                    subtitle = app.summary,
                    leading = { InitialBadge(firstInitial(app.label)) },
                    onClick = { onOpenAppBubbles(app) },
                )
            }
        }
    }
}

/** Settings › Notifications › Bubbles › <App> (AOSP AppBubbleNotificationSettings). */
@Composable
fun SetAppBubblesScreen(
    state: AppBubblesState,
    onBack: () -> Unit = {},
    onSelectPreference: (Int) -> Unit = {},
    onResetConversationBubble: (ConversationEntryUi) -> Unit = {},
) {
    val effectivePref = if (state.globallyEnabled) {
        state.preference
    } else {
        NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
    }
    ListScreen(
        header = {
            ScreenHeader(
                title = state.appLabel.ifBlank { state.packageName },
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Bubbles", top = 8.dp)
        ListRow(
            title = "All conversations can bubble",
            onClick = { onSelectPreference(NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL) },
            trailing = if (effectivePref == NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL) {
                { VibeIcon(VibeIcons.Check, 18.dp) }
            } else {
                null
            },
        )
        if (state.showSelectedOption) {
            ListRow(
                title = "Selected conversations can bubble",
                onClick = { onSelectPreference(NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED) },
                trailing = if (effectivePref == NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED) {
                    { VibeIcon(VibeIcons.Check, 18.dp) }
                } else {
                    null
                },
            )
        }
        ListRow(
            title = "Nothing can bubble",
            onClick = { onSelectPreference(NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE) },
            trailing = if (effectivePref == NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE) {
                { VibeIcon(VibeIcons.Check, 18.dp) }
            } else {
                null
            },
        )

        if (state.exceptionConversations.isNotEmpty()) {
            val sectionTitle = if (effectivePref == NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL) {
                "Excluded conversations"
            } else {
                "Selected conversations"
            }
            SectionLabel(sectionTitle)
            state.exceptionConversations.forEach { convo ->
                ListRow(
                    title = convo.title,
                    subtitle = convo.subtitle.ifBlank { null },
                    leading = { InitialBadge(firstInitial(convo.title)) },
                    trailing = {
                        CircleIconButton(
                            icon = VibeIcons.Close,
                            contentDescription = "Reset ${convo.title}",
                            onClick = { onResetConversationBubble(convo) },
                            size = 36.dp,
                            iconSize = 16.dp,
                        )
                    },
                )
            }
        }
    }
}

/** Settings › Notifications › Notifications on lock screen (AOSP LockScreenNotificationsPreferencePageFragment). */
@Composable
fun SetLockScreenNotificationsScreen(
    state: LockScreenNotificationsState,
    onBack: () -> Unit = {},
    onToggleShowNotifications: (Boolean) -> Unit = {},
    onToggleShowSilent: (Boolean) -> Unit = {},
    onToggleShowSensitive: (Boolean) -> Unit = {},
    onToggleShowSeen: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Lock screen",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Show notifications on lock screen",
            checked = state.showNotifications,
            enabled = state.canToggleShowNotifications,
            onCheckedChange = onToggleShowNotifications,
            leading = { IconBadge(VibeIcons.Lock) },
        )

        if (!state.canToggleShowNotifications) {
            SettingsFootnote("Lock screen notifications are disabled by your administrator.")
        }

        if (state.showNotifications) {
            SectionLabel("What to show")
            SettingsSwitchRow(
                title = "Show silent notifications",
                subtitle = "Show silent conversations and notifications on the lock screen",
                checked = state.showSilent,
                onCheckedChange = onToggleShowSilent,
            )
            val sensitiveSubtitle = when {
                state.sensitiveRestrictedByAdmin -> "Disabled by your administrator"
                !state.lockScreenSecure -> "Set a screen lock to hide sensitive content"
                else -> "Show sensitive content when locked"
            }
            SettingsSwitchRow(
                title = "Sensitive notifications",
                subtitle = sensitiveSubtitle,
                checked = state.showSensitive,
                enabled = state.canToggleShowSensitive,
                onCheckedChange = onToggleShowSensitive,
            )
            if (state.showSeenRowVisible) {
                SettingsSwitchRow(
                    title = "Show seen notifications",
                    subtitle = "Keep notifications you’ve already seen on the lock screen",
                    checked = state.showSeenNotifications,
                    onCheckedChange = onToggleShowSeen,
                )
            }
        }
    }
}
