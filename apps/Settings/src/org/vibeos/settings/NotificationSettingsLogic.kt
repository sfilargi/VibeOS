/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * Pure-JVM notification settings state mappings, importance/visibility rules, sorting
 * comparators, and copy formatters matching AOSP 17 Settings
 * (`packages/apps/Settings/src/com/android/settings/notification/`).
 *
 * Zero Android framework or Compose imports so host JUnit tests run directly on the JVM.
 */
object NotificationSettingsLogic {

    // Matches android.app.NotificationManager.IMPORTANCE_*
    const val IMPORTANCE_UNSPECIFIED = -1000
    const val IMPORTANCE_NONE = 0
    const val IMPORTANCE_MIN = 1
    const val IMPORTANCE_LOW = 2
    const val IMPORTANCE_DEFAULT = 3
    const val IMPORTANCE_HIGH = 4

    // Matches android.app.Notification.VISIBILITY_* & NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
    const val VISIBILITY_NO_OVERRIDE = -1000
    const val VISIBILITY_SECRET = -1
    const val VISIBILITY_PRIVATE = 0
    const val VISIBILITY_PUBLIC = 1

    // Matches android.app.NotificationManager.BUBBLE_PREFERENCE_*
    const val BUBBLE_PREFERENCE_NONE = 0
    const val BUBBLE_PREFERENCE_ALL = 1
    const val BUBBLE_PREFERENCE_SELECTED = 2

    // Matches android.app.NotificationChannel.DEFAULT_CHANNEL_ID
    const val DEFAULT_CHANNEL_ID = "miscellaneous"

    // Matches android.app.NotificationChannel.ALLOW_BUBBLE_*
    const val ALLOW_BUBBLE_DEFAULT = -1
    const val ALLOW_BUBBLE_OFF = 0
    const val ALLOW_BUBBLE_ON = 1

    // Matches android.provider.Settings.Secure.LOCK_SCREEN_SHOW_ONLY_UNSEEN_NOTIFICATIONS values
    // (LockScreenNotificationShowViewedController.java:48-179)
    const val ONLY_UNSEEN_UNSET = 0
    const val ONLY_UNSEEN_ON = 1
    const val ONLY_UNSEEN_OFF = 2

    /** Standard channel alerting mode (ImportancePreferenceController.java:46-97). */
    enum class ChannelAlertMode {
        ALERTING,
        SILENT,
    }

    /** Conversation channel priority mode (ConversationPriorityPreferenceController.java:43-94). */
    enum class ConversationPriorityMode {
        PRIORITY,
        DEFAULT,
        SILENT,
    }

    /** Result of switching conversation priority mode. */
    data class ConversationPriorityTransition(
        val importance: Int,
        val isImportantConversation: Boolean,
        /** Non-null when AOSP changes channel allowBubbles as a side effect (entering/leaving Priority). */
        val allowBubblesOverride: Boolean?,
    )

    /** Lock screen visibility option on a channel page (VisibilityPreferenceController.java:80-112). */
    data class ChannelVisibilityOption(
        val value: Int,
        val label: String,
    )

    /** Computed visibility flags for every control on a channel / conversation page. */
    data class ChannelControlVisibility(
        val showAlertVsSilent: Boolean,
        val showConversationPriority: Boolean,
        val showPopOnScreen: Boolean,
        val showMinimize: Boolean,
        val showSound: Boolean,
        val showVibration: Boolean,
        val showLights: Boolean,
        val showLockScreenVisibility: Boolean,
        val showBadge: Boolean,
        val showOverrideDnd: Boolean,
        val showBubbleConversation: Boolean,
        val showDemoteConversation: Boolean,
        val showPromoteConversation: Boolean,
    )

    // --- Importance <-> UI mapping ---

    fun isChannelEnabled(importance: Int): Boolean = importance != IMPORTANCE_NONE

    /** Maps channel importance to Alerting vs Silent (ImportancePreference.java:96-136). */
    fun alertModeForImportance(importance: Int): ChannelAlertMode = when (importance) {
        IMPORTANCE_MIN, IMPORTANCE_LOW -> ChannelAlertMode.SILENT
        else -> ChannelAlertMode.ALERTING
    }

    /** Maps Alerting vs Silent tap to target importance (ImportancePreference.java:105-121). */
    fun importanceForAlertMode(mode: ChannelAlertMode): Int = when (mode) {
        ChannelAlertMode.SILENT -> IMPORTANCE_LOW
        ChannelAlertMode.ALERTING -> IMPORTANCE_DEFAULT
    }

    /**
     * When promoting a channel from Silent (< IMPORTANCE_DEFAULT) to Alerting (>= IMPORTANCE_DEFAULT),
     * AOSP restores the default notification sound if the channel currently has no valid sound
     * (ImportancePreferenceController.java:81-89).
     */
    fun shouldRestoreDefaultSound(
        previousImportance: Int,
        newImportance: Int,
        hasValidSound: Boolean,
    ): Boolean = previousImportance < IMPORTANCE_DEFAULT &&
        newImportance >= IMPORTANCE_DEFAULT &&
        !hasValidSound

    /** Pop on screen toggle state (HighImportancePreferenceController.java:63-74). */
    fun isPopOnScreen(importance: Int): Boolean = importance >= IMPORTANCE_HIGH

    fun importanceForPopOnScreen(popOnScreen: Boolean): Int =
        if (popOnScreen) IMPORTANCE_HIGH else IMPORTANCE_DEFAULT

    /** Minimize toggle state when Silent (MinImportancePreferenceController.java:63-74). */
    fun isMinimized(importance: Int): Boolean = importance == IMPORTANCE_MIN

    fun importanceForMinimized(minimized: Boolean): Int =
        if (minimized) IMPORTANCE_MIN else IMPORTANCE_LOW

    /**
     * Target importance when toggling a channel switch on or off
     * (BlockPreferenceController.java:116-134, ChannelListPreferenceController.java:433).
     */
    fun importanceForChannelToggle(
        enabled: Boolean,
        originalImportance: Int,
        isDefaultChannel: Boolean,
    ): Int {
        if (!enabled) return IMPORTANCE_NONE
        if (isDefaultChannel) return IMPORTANCE_UNSPECIFIED
        return maxOf(originalImportance, IMPORTANCE_LOW)
    }

    /** Legacy default-channel "Allow sound" switch (AllowSoundPreferenceController.java:65-89). */
    fun isAllowSoundChecked(importance: Int): Boolean =
        importance >= IMPORTANCE_DEFAULT || importance == IMPORTANCE_UNSPECIFIED

    fun importanceForAllowSound(allowSound: Boolean): Int =
        if (allowSound) IMPORTANCE_UNSPECIFIED else IMPORTANCE_LOW

    /** Conversation 3-way priority mapping (ConversationPriorityPreference.java:96-149). */
    fun conversationPriorityMode(
        importance: Int,
        isImportantConversation: Boolean,
    ): ConversationPriorityMode = when {
        importance in IMPORTANCE_MIN..IMPORTANCE_LOW -> ConversationPriorityMode.SILENT
        isImportantConversation -> ConversationPriorityMode.PRIORITY
        else -> ConversationPriorityMode.DEFAULT
    }

    /**
     * Computes the new importance, important-conversation flag, and bubbles side effect when
     * choosing Priority / Default / Silent (ConversationPriorityPreferenceController.java:76-93).
     */
    fun conversationPriorityTransition(
        targetMode: ConversationPriorityMode,
        originalImportance: Int,
        wasPriority: Boolean,
    ): ConversationPriorityTransition = when (targetMode) {
        ConversationPriorityMode.SILENT -> ConversationPriorityTransition(
            importance = IMPORTANCE_LOW,
            isImportantConversation = false,
            allowBubblesOverride = if (wasPriority) false else null,
        )
        ConversationPriorityMode.DEFAULT -> ConversationPriorityTransition(
            importance = maxOf(originalImportance, IMPORTANCE_DEFAULT),
            isImportantConversation = false,
            allowBubblesOverride = if (wasPriority) false else null,
        )
        ConversationPriorityMode.PRIORITY -> ConversationPriorityTransition(
            importance = maxOf(originalImportance, IMPORTANCE_DEFAULT),
            isImportantConversation = true,
            allowBubblesOverride = true,
        )
    }

    // --- Blockable & configurable rules (NotificationPreferenceController.java:144-203) ---

    fun isAppBlockable(
        systemApp: Boolean,
        banned: Boolean,
        lockedImportance: Boolean,
        adminRestricted: Boolean = false,
    ): Boolean {
        if (adminRestricted) return false
        val systemBlockable = !systemApp || banned
        return systemBlockable && !lockedImportance
    }

    fun isChannelGroupBlockable(
        systemApp: Boolean,
        lockedImportance: Boolean,
        groupBlocked: Boolean,
        adminRestricted: Boolean = false,
    ): Boolean {
        if (adminRestricted) return false
        return (!systemApp && !lockedImportance) || groupBlocked
    }

    fun isChannelBlockable(
        systemApp: Boolean,
        lockedImportance: Boolean,
        channelBlockable: Boolean,
        importance: Int,
        adminRestricted: Boolean = false,
    ): Boolean {
        if (adminRestricted) return false
        return if (lockedImportance) {
            channelBlockable || importance == IMPORTANCE_NONE
        } else {
            channelBlockable || !systemApp || importance == IMPORTANCE_NONE
        }
    }

    fun isChannelConfigurable(
        lockedImportance: Boolean,
        channelBlockable: Boolean,
        adminRestricted: Boolean = false,
    ): Boolean {
        if (adminRestricted) return false
        return !lockedImportance || channelBlockable
    }

    /**
     * Android 13+ (T+) POST_NOTIFICATIONS lock check (NotificationBackend.java:118-124):
     * apps targeting > API 32 that do not declare POST_NOTIFICATIONS cannot have their
     * notification switch toggled.
     */
    fun isPermissionStateLocked(
        targetSdkVersion: Int,
        requestedPermissions: Collection<String>?,
    ): Boolean {
        if (targetSdkVersion <= 32) return false
        return requestedPermissions?.contains("android.permission.POST_NOTIFICATIONS") != true
    }

    /**
     * Matches NotificationPreferenceController.checkCanBeVisible(minImportance):
     * returns true when importance is UNSPECIFIED or >= minImportance.
     */
    fun checkCanBeVisible(importance: Int, minImportance: Int): Boolean =
        importance == IMPORTANCE_UNSPECIFIED || importance >= minImportance

    // --- Channel control visibility matrix ---

    fun channelControlVisibility(
        appBanned: Boolean,
        groupBlocked: Boolean,
        importance: Int,
        isDefaultChannel: Boolean,
        isConversation: Boolean,
        isDemotedConversation: Boolean,
        hasVibrator: Boolean,
        globalBadgingOn: Boolean,
        appShowBadge: Boolean,
        hasNotificationLed: Boolean,
        ledPulseOn: Boolean,
        lockScreenSecure: Boolean,
        bubblesGloballyEnabled: Boolean,
        appBubblePreference: Int,
    ): ChannelControlVisibility {
        val active = !appBanned && !groupBlocked && importance != IMPORTANCE_NONE
        val activeConversation = isConversation && !isDemotedConversation
        val alertingVisible = checkCanBeVisible(importance, IMPORTANCE_DEFAULT)
        return ChannelControlVisibility(
            showAlertVsSilent = active && !isDefaultChannel && !activeConversation,
            showConversationPriority = active && activeConversation,
            showPopOnScreen = active && !isDefaultChannel && importance >= IMPORTANCE_DEFAULT,
            showMinimize = active && !isDefaultChannel && !activeConversation &&
                importance in IMPORTANCE_MIN..IMPORTANCE_LOW,
            showSound = active && !isDefaultChannel && alertingVisible,
            showVibration = active && !isDefaultChannel && hasVibrator && alertingVisible,
            showLights = active && !isDefaultChannel && hasNotificationLed && ledPulseOn && alertingVisible,
            showLockScreenVisibility = active && checkCanBeVisible(importance, IMPORTANCE_LOW) && lockScreenSecure,
            showBadge = active && globalBadgingOn && (isDefaultChannel || appShowBadge),
            showOverrideDnd = active && !activeConversation,
            showBubbleConversation = active && activeConversation && bubblesGloballyEnabled &&
                (isDefaultChannel || appBubblePreference != BUBBLE_PREFERENCE_NONE),
            showDemoteConversation = active && activeConversation,
            showPromoteConversation = active && isConversation && isDemotedConversation,
        )
    }

    // --- Lock screen visibility rules (VisibilityPreferenceController.java:80-134) ---

    fun globalLockScreenVisibility(
        showNotifications: Boolean,
        allowPrivate: Boolean,
    ): Int = when {
        !showNotifications -> VISIBILITY_SECRET
        !allowPrivate -> VISIBILITY_PRIVATE
        else -> VISIBILITY_NO_OVERRIDE
    }

    fun availableChannelVisibilities(
        showNotifications: Boolean,
        allowPrivate: Boolean,
        secureNotificationsDisabledByAdmin: Boolean = false,
        unredactedDisabledByAdmin: Boolean = false,
    ): List<ChannelVisibilityOption> = buildList {
        if (showNotifications && allowPrivate && !secureNotificationsDisabledByAdmin && !unredactedDisabledByAdmin) {
            add(ChannelVisibilityOption(VISIBILITY_NO_OVERRIDE, "Show all content"))
        }
        if (showNotifications && !secureNotificationsDisabledByAdmin) {
            add(ChannelVisibilityOption(VISIBILITY_PRIVATE, "Hide sensitive content"))
        }
        add(ChannelVisibilityOption(VISIBILITY_SECRET, "Don’t show"))
    }

    fun effectiveChannelVisibility(storedVisibility: Int, globalVisibility: Int): Int =
        if (storedVisibility == VISIBILITY_NO_OVERRIDE) globalVisibility else storedVisibility

    fun storedChannelVisibility(chosenVisibility: Int, globalVisibility: Int): Int =
        if (chosenVisibility == globalVisibility) VISIBILITY_NO_OVERRIDE else chosenVisibility

    fun channelVisibilityLabel(effectiveVisibility: Int): String = when (effectiveVisibility) {
        VISIBILITY_SECRET -> "Don’t show"
        VISIBILITY_PRIVATE -> "Hide sensitive content"
        else -> "Show all content"
    }

    // --- Global lock screen notifications rules ---

    /**
     * Inverted semantics from LockScreenNotificationShowViewedController.java:48-179:
     * 0 (UNSET) or 2 (OFF) -> show seen ON; 1 (ON) -> show seen OFF (only unseen).
     */
    fun showSeenFromOnlyUnseenSetting(raw: Int): Boolean = raw != ONLY_UNSEEN_ON

    fun onlyUnseenSettingFromShowSeen(showSeen: Boolean): Int =
        if (showSeen) ONLY_UNSEEN_OFF else ONLY_UNSEEN_ON

    fun lockScreenNotificationsSummary(
        showNotifications: Boolean,
        showSilent: Boolean,
        allowPrivate: Boolean,
        lockScreenSecure: Boolean,
    ): String = when {
        !showNotifications -> "Don’t show"
        lockScreenSecure && !allowPrivate -> "Hide sensitive"
        !showSilent -> "Alerting only"
        else -> "Show all"
    }

    // --- Bubbles rules (BubbleSummaryPreferenceController.java:86-99) ---

    fun bubbleAppSummary(globalEnabled: Boolean, preference: Int): String {
        if (!globalEnabled || preference == BUBBLE_PREFERENCE_NONE) {
            return "Nothing can bubble"
        }
        return when (preference) {
            BUBBLE_PREFERENCE_ALL -> "All conversations can bubble"
            BUBBLE_PREFERENCE_SELECTED -> "Selected conversations can bubble"
            else -> "Nothing can bubble"
        }
    }

    // --- Sorting & formatting ---

    /**
     * Channel group ordering matching NotificationPreferenceController.CHANNEL_GROUP_COMPARATOR:
     * non-null group IDs sorted ascending, ungrouped (null ID) last.
     */
    fun compareChannelGroupIds(leftId: String?, rightId: String?): Int = when {
        leftId == null && rightId == null -> 0
        leftId == null -> 1
        rightId == null -> -1
        else -> leftId.compareTo(rightId)
    }

    /**
     * Channel ordering matching NotificationPreferenceController.CHANNEL_COMPARATOR:
     * non-deleted before deleted, DEFAULT_CHANNEL_ID last, then ID ascending.
     */
    fun compareChannels(
        leftId: String,
        leftDeleted: Boolean,
        rightId: String,
        rightDeleted: Boolean,
    ): Int {
        if (leftDeleted != rightDeleted) return if (leftDeleted) 1 else -1
        val leftDefault = leftId == DEFAULT_CHANNEL_ID
        val rightDefault = rightId == DEFAULT_CHANNEL_ID
        if (leftDefault != rightDefault) return if (leftDefault) 1 else -1
        return leftId.compareTo(rightId)
    }

    fun formatChannelSummary(importance: Int, isImportantConversation: Boolean = false): String = when {
        importance == IMPORTANCE_NONE -> "Off"
        isImportantConversation -> "Priority"
        importance >= IMPORTANCE_HIGH -> "Alerting · Pop on screen"
        importance >= IMPORTANCE_DEFAULT || importance == IMPORTANCE_UNSPECIFIED -> "Alerting"
        importance == IMPORTANCE_MIN -> "Silent · Minimized"
        else -> "Silent"
    }

    fun formatRelativeTime(postedTimeMs: Long, nowMs: Long): String {
        val diffMs = (nowMs - postedTimeMs).coerceAtLeast(0L)
        val mins = diffMs / 60_000L
        val hours = diffMs / 3_600_000L
        val days = diffMs / 86_400_000L
        return when {
            mins < 1L -> "Just now"
            mins < 60L -> "${mins}m ago"
            hours < 24L -> "${hours}h ago"
            else -> "${days}d ago"
        }
    }
}
