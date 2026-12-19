/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSettingsLogicTest {

    @Test
    fun importanceToAlertModeAndPopAndMinimizeMappingsMatchAosp() {
        assertFalse(NotificationSettingsLogic.isChannelEnabled(NotificationSettingsLogic.IMPORTANCE_NONE))
        assertTrue(NotificationSettingsLogic.isChannelEnabled(NotificationSettingsLogic.IMPORTANCE_MIN))
        assertTrue(NotificationSettingsLogic.isChannelEnabled(NotificationSettingsLogic.IMPORTANCE_DEFAULT))

        assertEquals(
            NotificationSettingsLogic.ChannelAlertMode.SILENT,
            NotificationSettingsLogic.alertModeForImportance(NotificationSettingsLogic.IMPORTANCE_MIN),
        )
        assertEquals(
            NotificationSettingsLogic.ChannelAlertMode.SILENT,
            NotificationSettingsLogic.alertModeForImportance(NotificationSettingsLogic.IMPORTANCE_LOW),
        )
        assertEquals(
            NotificationSettingsLogic.ChannelAlertMode.ALERTING,
            NotificationSettingsLogic.alertModeForImportance(NotificationSettingsLogic.IMPORTANCE_DEFAULT),
        )
        assertEquals(
            NotificationSettingsLogic.ChannelAlertMode.ALERTING,
            NotificationSettingsLogic.alertModeForImportance(NotificationSettingsLogic.IMPORTANCE_HIGH),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_LOW,
            NotificationSettingsLogic.importanceForAlertMode(NotificationSettingsLogic.ChannelAlertMode.SILENT),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            NotificationSettingsLogic.importanceForAlertMode(NotificationSettingsLogic.ChannelAlertMode.ALERTING),
        )

        // Sound auto-restore when switching Silent -> Alerting with no sound
        assertTrue(
            NotificationSettingsLogic.shouldRestoreDefaultSound(
                previousImportance = NotificationSettingsLogic.IMPORTANCE_LOW,
                newImportance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
                hasValidSound = false,
            ),
        )
        assertFalse(
            NotificationSettingsLogic.shouldRestoreDefaultSound(
                previousImportance = NotificationSettingsLogic.IMPORTANCE_LOW,
                newImportance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
                hasValidSound = true,
            ),
        )
        assertFalse(
            NotificationSettingsLogic.shouldRestoreDefaultSound(
                previousImportance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
                newImportance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                hasValidSound = false,
            ),
        )

        // Pop on screen (HighImportancePreferenceController)
        assertTrue(NotificationSettingsLogic.isPopOnScreen(NotificationSettingsLogic.IMPORTANCE_HIGH))
        assertFalse(NotificationSettingsLogic.isPopOnScreen(NotificationSettingsLogic.IMPORTANCE_DEFAULT))
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_HIGH,
            NotificationSettingsLogic.importanceForPopOnScreen(true),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            NotificationSettingsLogic.importanceForPopOnScreen(false),
        )

        // Minimize (MinImportancePreferenceController)
        assertTrue(NotificationSettingsLogic.isMinimized(NotificationSettingsLogic.IMPORTANCE_MIN))
        assertFalse(NotificationSettingsLogic.isMinimized(NotificationSettingsLogic.IMPORTANCE_LOW))
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_MIN,
            NotificationSettingsLogic.importanceForMinimized(true),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_LOW,
            NotificationSettingsLogic.importanceForMinimized(false),
        )
    }

    @Test
    fun channelToggleAndLegacyAllowSoundMappingsMatchAosp() {
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_NONE,
            NotificationSettingsLogic.importanceForChannelToggle(
                enabled = false,
                originalImportance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                isDefaultChannel = false,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_HIGH,
            NotificationSettingsLogic.importanceForChannelToggle(
                enabled = true,
                originalImportance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                isDefaultChannel = false,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_LOW,
            NotificationSettingsLogic.importanceForChannelToggle(
                enabled = true,
                originalImportance = NotificationSettingsLogic.IMPORTANCE_NONE,
                isDefaultChannel = false,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_UNSPECIFIED,
            NotificationSettingsLogic.importanceForChannelToggle(
                enabled = true,
                originalImportance = NotificationSettingsLogic.IMPORTANCE_NONE,
                isDefaultChannel = true,
            ),
        )

        assertTrue(NotificationSettingsLogic.isAllowSoundChecked(NotificationSettingsLogic.IMPORTANCE_UNSPECIFIED))
        assertTrue(NotificationSettingsLogic.isAllowSoundChecked(NotificationSettingsLogic.IMPORTANCE_DEFAULT))
        assertFalse(NotificationSettingsLogic.isAllowSoundChecked(NotificationSettingsLogic.IMPORTANCE_LOW))
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_UNSPECIFIED,
            NotificationSettingsLogic.importanceForAllowSound(true),
        )
        assertEquals(
            NotificationSettingsLogic.IMPORTANCE_LOW,
            NotificationSettingsLogic.importanceForAllowSound(false),
        )
    }

    @Test
    fun conversationPriorityModesAndBubbleSideEffectsMatchAosp() {
        assertEquals(
            NotificationSettingsLogic.ConversationPriorityMode.SILENT,
            NotificationSettingsLogic.conversationPriorityMode(
                NotificationSettingsLogic.IMPORTANCE_LOW,
                isImportantConversation = false,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.ConversationPriorityMode.DEFAULT,
            NotificationSettingsLogic.conversationPriorityMode(
                NotificationSettingsLogic.IMPORTANCE_DEFAULT,
                isImportantConversation = false,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.ConversationPriorityMode.PRIORITY,
            NotificationSettingsLogic.conversationPriorityMode(
                NotificationSettingsLogic.IMPORTANCE_HIGH,
                isImportantConversation = true,
            ),
        )

        val toPriority = NotificationSettingsLogic.conversationPriorityTransition(
            targetMode = NotificationSettingsLogic.ConversationPriorityMode.PRIORITY,
            originalImportance = NotificationSettingsLogic.IMPORTANCE_LOW,
            wasPriority = false,
        )
        assertEquals(NotificationSettingsLogic.IMPORTANCE_DEFAULT, toPriority.importance)
        assertTrue(toPriority.isImportantConversation)
        assertEquals(true, toPriority.allowBubblesOverride)

        val leavePriority = NotificationSettingsLogic.conversationPriorityTransition(
            targetMode = NotificationSettingsLogic.ConversationPriorityMode.DEFAULT,
            originalImportance = NotificationSettingsLogic.IMPORTANCE_HIGH,
            wasPriority = true,
        )
        assertEquals(NotificationSettingsLogic.IMPORTANCE_HIGH, leavePriority.importance)
        assertFalse(leavePriority.isImportantConversation)
        assertEquals(false, leavePriority.allowBubblesOverride)

        val defaultToSilent = NotificationSettingsLogic.conversationPriorityTransition(
            targetMode = NotificationSettingsLogic.ConversationPriorityMode.SILENT,
            originalImportance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            wasPriority = false,
        )
        assertEquals(NotificationSettingsLogic.IMPORTANCE_LOW, defaultToSilent.importance)
        assertFalse(defaultToSilent.isImportantConversation)
        assertNull(defaultToSilent.allowBubblesOverride)
    }

    @Test
    fun blockableConfigurableAndPostNotificationsLockRulesMatchAosp() {
        // Normal user app is blockable; locked system app is not blockable unless already banned
        assertTrue(NotificationSettingsLogic.isAppBlockable(systemApp = false, banned = false, lockedImportance = false))
        assertFalse(NotificationSettingsLogic.isAppBlockable(systemApp = true, banned = false, lockedImportance = true))
        assertFalse(NotificationSettingsLogic.isAppBlockable(systemApp = true, banned = true, lockedImportance = true))
        assertTrue(NotificationSettingsLogic.isAppBlockable(systemApp = true, banned = true, lockedImportance = false))
        assertFalse(
            NotificationSettingsLogic.isAppBlockable(
                systemApp = false,
                banned = false,
                lockedImportance = false,
                adminRestricted = true,
            ),
        )

        // Channel group blockable
        assertTrue(
            NotificationSettingsLogic.isChannelGroupBlockable(
                systemApp = false,
                lockedImportance = false,
                groupBlocked = false,
            ),
        )
        assertFalse(
            NotificationSettingsLogic.isChannelGroupBlockable(
                systemApp = true,
                lockedImportance = false,
                groupBlocked = false,
            ),
        )
        assertTrue(
            NotificationSettingsLogic.isChannelGroupBlockable(
                systemApp = true,
                lockedImportance = true,
                groupBlocked = true,
            ),
        )

        // Channel blockable & configurable
        assertFalse(
            NotificationSettingsLogic.isChannelBlockable(
                systemApp = true,
                lockedImportance = true,
                channelBlockable = false,
                importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            ),
        )
        assertTrue(
            NotificationSettingsLogic.isChannelBlockable(
                systemApp = true,
                lockedImportance = true,
                channelBlockable = true,
                importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            ),
        )
        assertTrue(
            NotificationSettingsLogic.isChannelBlockable(
                systemApp = true,
                lockedImportance = true,
                channelBlockable = false,
                importance = NotificationSettingsLogic.IMPORTANCE_NONE,
            ),
        )
        assertFalse(NotificationSettingsLogic.isChannelConfigurable(lockedImportance = true, channelBlockable = false))
        assertTrue(NotificationSettingsLogic.isChannelConfigurable(lockedImportance = true, channelBlockable = true))

        // Android 13+ POST_NOTIFICATIONS lock
        assertFalse(NotificationSettingsLogic.isPermissionStateLocked(32, emptyList()))
        assertTrue(NotificationSettingsLogic.isPermissionStateLocked(33, emptyList()))
        assertFalse(
            NotificationSettingsLogic.isPermissionStateLocked(
                35,
                listOf("android.permission.POST_NOTIFICATIONS"),
            ),
        )
    }

    @Test
    fun channelControlVisibilityRulesMatchAosp() {
        // Alerting standard channel
        val alerting = NotificationSettingsLogic.channelControlVisibility(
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
        )
        assertTrue(alerting.showAlertVsSilent)
        assertFalse(alerting.showConversationPriority)
        assertTrue(alerting.showPopOnScreen)
        assertFalse(alerting.showMinimize)
        assertTrue(alerting.showSound)
        assertTrue(alerting.showVibration)
        assertFalse(alerting.showLights)
        assertTrue(alerting.showLockScreenVisibility)
        assertTrue(alerting.showBadge)
        assertTrue(alerting.showOverrideDnd)
        assertFalse(alerting.showBubbleConversation)
        assertFalse(alerting.showDemoteConversation)

        // Silent standard channel hides Pop, Sound, Vibration, Lights and shows Minimize
        val silent = NotificationSettingsLogic.channelControlVisibility(
            appBanned = false,
            groupBlocked = false,
            importance = NotificationSettingsLogic.IMPORTANCE_LOW,
            isDefaultChannel = false,
            isConversation = false,
            isDemotedConversation = false,
            hasVibrator = true,
            globalBadgingOn = false,
            appShowBadge = true,
            hasNotificationLed = true,
            ledPulseOn = true,
            lockScreenSecure = false,
            bubblesGloballyEnabled = true,
            appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL,
        )
        assertTrue(silent.showAlertVsSilent)
        assertFalse(silent.showPopOnScreen)
        assertTrue(silent.showMinimize)
        assertFalse(silent.showSound)
        assertFalse(silent.showVibration)
        assertFalse(silent.showLights)
        assertFalse(silent.showLockScreenVisibility)
        assertFalse(silent.showBadge)
        assertTrue(silent.showOverrideDnd)

        // Active conversation shows Priority selector, Bubble, Demote; hides AlertVsSilent & DND
        val convo = NotificationSettingsLogic.channelControlVisibility(
            appBanned = false,
            groupBlocked = false,
            importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            isDefaultChannel = false,
            isConversation = true,
            isDemotedConversation = false,
            hasVibrator = true,
            globalBadgingOn = true,
            appShowBadge = true,
            hasNotificationLed = false,
            ledPulseOn = false,
            lockScreenSecure = true,
            bubblesGloballyEnabled = true,
            appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED,
        )
        assertFalse(convo.showAlertVsSilent)
        assertTrue(convo.showConversationPriority)
        assertFalse(convo.showOverrideDnd)
        assertTrue(convo.showBubbleConversation)
        assertTrue(convo.showDemoteConversation)
        assertFalse(convo.showPromoteConversation)

        // Demoted conversation offers Promote and standard AlertVsSilent
        val demoted = NotificationSettingsLogic.channelControlVisibility(
            appBanned = false,
            groupBlocked = false,
            importance = NotificationSettingsLogic.IMPORTANCE_DEFAULT,
            isDefaultChannel = false,
            isConversation = true,
            isDemotedConversation = true,
            hasVibrator = false,
            globalBadgingOn = true,
            appShowBadge = false,
            hasNotificationLed = false,
            ledPulseOn = false,
            lockScreenSecure = true,
            bubblesGloballyEnabled = true,
            appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE,
        )
        assertTrue(demoted.showAlertVsSilent)
        assertFalse(demoted.showConversationPriority)
        assertTrue(demoted.showPromoteConversation)
        assertFalse(demoted.showDemoteConversation)
        assertFalse(demoted.showVibration)
        assertFalse(demoted.showBadge)

        // Disabled channel hides everything
        val disabled = NotificationSettingsLogic.channelControlVisibility(
            appBanned = false,
            groupBlocked = false,
            importance = NotificationSettingsLogic.IMPORTANCE_NONE,
            isDefaultChannel = false,
            isConversation = false,
            isDemotedConversation = false,
            hasVibrator = true,
            globalBadgingOn = true,
            appShowBadge = true,
            hasNotificationLed = true,
            ledPulseOn = true,
            lockScreenSecure = true,
            bubblesGloballyEnabled = true,
            appBubblePreference = NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL,
        )
        assertFalse(disabled.showAlertVsSilent)
        assertFalse(disabled.showPopOnScreen)
        assertFalse(disabled.showSound)
        assertFalse(disabled.showLockScreenVisibility)
        assertFalse(disabled.showBadge)
        assertFalse(disabled.showOverrideDnd)
    }

    @Test
    fun lockScreenVisibilityBubblesAndSortingMatchAosp() {
        val globalAll = NotificationSettingsLogic.globalLockScreenVisibility(showNotifications = true, allowPrivate = true)
        assertEquals(NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE, globalAll)
        val allOpts = NotificationSettingsLogic.availableChannelVisibilities(showNotifications = true, allowPrivate = true)
        assertEquals(3, allOpts.size)
        val privateOpts = NotificationSettingsLogic.availableChannelVisibilities(showNotifications = true, allowPrivate = false)
        assertEquals(2, privateOpts.size)
        val secretOnly = NotificationSettingsLogic.availableChannelVisibilities(showNotifications = false, allowPrivate = false)
        assertEquals(1, secretOnly.size)
        assertEquals(NotificationSettingsLogic.VISIBILITY_SECRET, secretOnly[0].value)

        assertEquals(
            NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
            NotificationSettingsLogic.storedChannelVisibility(
                chosenVisibility = NotificationSettingsLogic.VISIBILITY_PRIVATE,
                globalVisibility = NotificationSettingsLogic.VISIBILITY_PRIVATE,
            ),
        )
        assertEquals(
            NotificationSettingsLogic.VISIBILITY_SECRET,
            NotificationSettingsLogic.storedChannelVisibility(
                chosenVisibility = NotificationSettingsLogic.VISIBILITY_SECRET,
                globalVisibility = NotificationSettingsLogic.VISIBILITY_PRIVATE,
            ),
        )

        // Inverted show-seen setting (LockScreenNotificationShowViewedController)
        assertTrue(NotificationSettingsLogic.showSeenFromOnlyUnseenSetting(0))
        assertTrue(NotificationSettingsLogic.showSeenFromOnlyUnseenSetting(2))
        assertFalse(NotificationSettingsLogic.showSeenFromOnlyUnseenSetting(1))
        assertEquals(2, NotificationSettingsLogic.onlyUnseenSettingFromShowSeen(true))
        assertEquals(1, NotificationSettingsLogic.onlyUnseenSettingFromShowSeen(false))

        assertEquals("Don’t show", NotificationSettingsLogic.lockScreenNotificationsSummary(false, false, true, true))
        assertEquals("Hide sensitive", NotificationSettingsLogic.lockScreenNotificationsSummary(true, true, false, true))
        assertEquals("Alerting only", NotificationSettingsLogic.lockScreenNotificationsSummary(true, false, true, true))
        assertEquals("Show all", NotificationSettingsLogic.lockScreenNotificationsSummary(true, true, true, true))

        // Bubble summaries
        assertEquals(
            "Nothing can bubble",
            NotificationSettingsLogic.bubbleAppSummary(false, NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL),
        )
        assertEquals(
            "All conversations can bubble",
            NotificationSettingsLogic.bubbleAppSummary(true, NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL),
        )
        assertEquals(
            "Selected conversations can bubble",
            NotificationSettingsLogic.bubbleAppSummary(true, NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED),
        )

        // Group & channel sorting
        val groups = listOf(null, "b_group", "a_group")
            .sortedWith(NotificationSettingsLogic::compareChannelGroupIds)
        assertEquals(listOf("a_group", "b_group", null), groups)

        val channels = listOf(
            NotificationSettingsLogic.DEFAULT_CHANNEL_ID to false,
            "z_deleted" to true,
            "b_chan" to false,
            "a_chan" to false,
        ).sortedWith { l, r ->
            NotificationSettingsLogic.compareChannels(l.first, l.second, r.first, r.second)
        }
        assertEquals(
            listOf(
                "a_chan" to false,
                "b_chan" to false,
                NotificationSettingsLogic.DEFAULT_CHANNEL_ID to false,
                "z_deleted" to true,
            ),
            channels,
        )

        // Relative times
        assertEquals("Just now", NotificationSettingsLogic.formatRelativeTime(100_000L, 120_000L))
        assertEquals("5m ago", NotificationSettingsLogic.formatRelativeTime(100_000L, 400_000L))
        assertEquals("2h ago", NotificationSettingsLogic.formatRelativeTime(0L, 7_200_000L))
        assertEquals("1d ago", NotificationSettingsLogic.formatRelativeTime(0L, 90_000_000L))
    }
}
