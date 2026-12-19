/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/** UI models for the VibeOS v5 notification settings sub-pages (v34-notifpages). */

data class NotificationChannelItemUi(
    val id: String,
    val name: String,
    val description: String? = null,
    val importance: Int = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
    val enabled: Boolean = true,
    val canToggle: Boolean = true,
    val alerting: Boolean = true,
    val highlighted: Boolean = false,
)

data class NotificationChannelGroupUi(
    val id: String?,
    val name: String,
    val blocked: Boolean = false,
    val canToggleGroup: Boolean = true,
    val channels: List<NotificationChannelItemUi> = emptyList(),
)

data class ConversationEntryUi(
    val packageName: String,
    val uid: Int,
    val appLabel: String,
    val channelId: String,
    val parentChannelId: String,
    val conversationId: String,
    val title: String,
    val subtitle: String,
    val isPriority: Boolean = false,
    val isRecent: Boolean = false,
    val canRemoveRecent: Boolean = false,
    val isBubble: Boolean = false,
)

data class ChannelNotificationState(
    val packageName: String = "",
    val uid: Int = -1,
    val appLabel: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val description: String? = null,
    val groupName: String? = null,
    val conversationId: String? = null,
    val conversationTitle: String? = null,
    val parentChannelName: String? = null,
    val isConversation: Boolean = false,
    val isDemotedConversation: Boolean = false,
    val isImportantConversation: Boolean = false,
    val isDefaultChannel: Boolean = false,
    val appBanned: Boolean = false,
    val groupBlocked: Boolean = false,
    val importance: Int = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
    val enabled: Boolean = true,
    val canToggle: Boolean = true,
    val configurable: Boolean = true,
    val soundTitle: String = "Default notification sound",
    val soundUri: String? = null,
    val ringtoneType: Int = 2, // RingtoneManager.TYPE_NOTIFICATION
    val vibrationOn: Boolean = false,
    val lightsOn: Boolean = false,
    val effectiveVisibility: Int = NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
    val globalVisibility: Int = NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
    val visibilityOptions: List<NotificationSettingsLogic.ChannelVisibilityOption> = emptyList(),
    val showBadge: Boolean = true,
    val bypassDnd: Boolean = false,
    val allowBubbles: Boolean = false,
    val showBubbleAppLink: Boolean = false,
    val visibility: NotificationSettingsLogic.ChannelControlVisibility =
        NotificationSettingsLogic.channelControlVisibility(
            appBanned = false,
            groupBlocked = false,
            importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            isDefaultChannel = false,
            isConversation = false,
            isDemotedConversation = false,
            hasVibrator = true,
            globalBadgingOn = true,
            appShowBadge = true,
            hasNotificationLed = false,
            ledPulseOn = false,
            lockScreenSecure = true,
            bubblesGloballyEnabled = true,
            appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL,
        ),
    val errorMessage: String? = null,
)

data class AppNotificationDetailState(
    val packageName: String = "",
    val uid: Int = -1,
    val appLabel: String = "",
    val notificationsEnabled: Boolean = true,
    val canToggleApp: Boolean = true,
    val permissionLocked: Boolean = false,
    val onlyHasDefaultChannel: Boolean = false,
    val defaultChannel: ChannelNotificationState? = null,
    val channelGroups: List<NotificationChannelGroupUi> = emptyList(),
    val hiddenChannelCount: Int = 0,
    val showAllChannels: Boolean = false,
    val totalChannelCount: Int = 0,
    val conversations: List<ConversationEntryUi> = emptyList(),
    val showAppBadgeRow: Boolean = false,
    val appShowBadge: Boolean = true,
    val showAppBubblesRow: Boolean = false,
    val appBubbleSummary: String = "Nothing can bubble",
    val hasAdditionalSettingsInApp: Boolean = false,
    val highlightChannelId: String? = null,
    val highlightConversationId: String? = null,
    val errorMessage: String? = null,
)

data class NotificationHistoryItemUi(
    val key: String,
    val packageName: String,
    val uid: Int,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedTimeMs: Long,
    val relativeTime: String,
    val channelId: String? = null,
    val conversationId: String? = null,
    val redacted: Boolean = false,
    val isSnoozed: Boolean = false,
    val isDismissed: Boolean = false,
    val canDelete: Boolean = false,
)

data class NotificationHistoryAppGroupUi(
    val packageName: String,
    val uid: Int,
    val appLabel: String,
    val items: List<NotificationHistoryItemUi> = emptyList(),
)

data class NotificationHistoryState(
    val enabled: Boolean = false,
    val snoozed: List<NotificationHistoryItemUi> = emptyList(),
    val recentlyDismissed: List<NotificationHistoryItemUi> = emptyList(),
    val last24HoursByApp: List<NotificationHistoryAppGroupUi> = emptyList(),
    val accessError: String? = null,
)

data class ConversationsState(
    val priority: List<ConversationEntryUi> = emptyList(),
    val modified: List<ConversationEntryUi> = emptyList(),
    val recent: List<ConversationEntryUi> = emptyList(),
    val canClearRecent: Boolean = false,
    val errorMessage: String? = null,
)

data class BubbleAppItemUi(
    val packageName: String,
    val uid: Int,
    val label: String,
    val preference: Int,
    val summary: String,
)

data class BubblesState(
    val supported: Boolean = true,
    val globallyEnabled: Boolean = true,
    val apps: List<BubbleAppItemUi> = emptyList(),
)

data class AppBubblesState(
    val packageName: String = "",
    val uid: Int = -1,
    val appLabel: String = "",
    val globallyEnabled: Boolean = true,
    val preference: Int = NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE,
    val showSelectedOption: Boolean = true,
    val exceptionConversations: List<ConversationEntryUi> = emptyList(),
)

data class LockScreenNotificationsState(
    val showNotifications: Boolean = true,
    val canToggleShowNotifications: Boolean = true,
    val showSilent: Boolean = false,
    val showSensitive: Boolean = true,
    val canToggleShowSensitive: Boolean = true,
    val lockScreenSecure: Boolean = false,
    val sensitiveRestrictedByAdmin: Boolean = false,
    val showSeenNotifications: Boolean = true,
    val showSeenRowVisible: Boolean = true,
)
