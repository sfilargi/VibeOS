/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.launcher.notifications.DotNotificationRecord
import org.vibeos.launcher.notifications.NotificationDotFilter
import org.vibeos.launcher.notifications.NotificationDotState
import org.vibeos.launcher.notifications.NotificationDotStore
import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceItem

/** Pure-JVM host unit tests for notification dot filtering, folder aggregation, and profile scoping. */
class NotificationDotSpecTest {

    private fun sampleRecord(
        key: String = "0|org.vibeos.messages|1|null|10001",
        pkg: String = "org.vibeos.messages",
        userSerial: Long = 0L,
        canShowBadge: Boolean = true,
        channelId: String? = "messages_channel",
        channelCanShowBadge: Boolean = true,
        isSuppressedByDnd: Boolean = false,
        isBubbleSuppressed: Boolean = false,
        isOngoing: Boolean = false,
        isGroupSummary: Boolean = false,
        hasTitleOrText: Boolean = true,
        badgeIconType: Int = DotNotificationRecord.BADGE_ICON_NONE,
    ) = DotNotificationRecord(
        key = key,
        packageName = pkg,
        userSerialNumber = userSerial,
        canShowBadge = canShowBadge,
        channelId = channelId,
        channelCanShowBadge = channelCanShowBadge,
        isSuppressedByDnd = isSuppressedByDnd,
        isBubbleSuppressed = isBubbleSuppressed,
        isOngoing = isOngoing,
        isGroupSummary = isGroupSummary,
        hasTitleOrText = hasTitleOrText,
        badgeIconType = badgeIconType,
    )

    @Test
    fun filterAcceptsStandardNotificationIncludingDefaultBadgeIconNone() {
        assertTrue(NotificationDotFilter.isDotWorthy(sampleRecord(badgeIconType = DotNotificationRecord.BADGE_ICON_NONE)))
        assertTrue(NotificationDotFilter.isDotWorthy(sampleRecord(badgeIconType = DotNotificationRecord.BADGE_ICON_SMALL)))
        assertTrue(NotificationDotFilter.isDotWorthy(sampleRecord(badgeIconType = DotNotificationRecord.BADGE_ICON_LARGE)))
    }

    @Test
    fun filterRejectsIneligibleNotificationsMatchingLauncher3AndBadgeExtractor() {
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(canShowBadge = false)))
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(channelId = null)))
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(channelCanShowBadge = false)))
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(isSuppressedByDnd = true)))
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(isBubbleSuppressed = true)))
        assertFalse(
            NotificationDotFilter.isDotWorthy(
                sampleRecord(
                    channelId = NotificationDotFilter.DEFAULT_CHANNEL_ID,
                    isOngoing = true,
                ),
            ),
        )
        // Ongoing on a non-default channel that explicitly opted in (canShowBadge=true) stays eligible.
        assertTrue(
            NotificationDotFilter.isDotWorthy(
                sampleRecord(
                    channelId = "custom_channel",
                    isOngoing = true,
                    canShowBadge = true,
                    channelCanShowBadge = true,
                ),
            ),
        )
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(isGroupSummary = true)))
        assertFalse(NotificationDotFilter.isDotWorthy(sampleRecord(hasTitleOrText = false)))
    }

    @Test
    fun storeTracksPostedUpdatedRemovedAndFullRefresh() {
        val store = NotificationDotStore()
        val msg1 = sampleRecord(key = "msg-1", pkg = "org.vibeos.messages")
        val msg2 = sampleRecord(key = "msg-2", pkg = "org.vibeos.messages")
        val mail = sampleRecord(key = "mail-1", pkg = "org.vibeos.mail")

        store.onPosted(msg1)
        store.onPosted(msg2)
        store.onPosted(mail)
        var state = NotificationDotState(store.snapshot(), badgingEnabled = true)
        assertTrue(state.hasDot("org.vibeos.messages", 0L))
        assertTrue(state.hasDot("org.vibeos.mail", 0L))

        // Removing one of two notifications keeps the dot.
        store.onRemoved("msg-1")
        state = NotificationDotState(store.snapshot(), badgingEnabled = true)
        assertTrue(state.hasDot("org.vibeos.messages", 0L))

        // Updating the remaining notification to ineligible removes the dot (Launcher3 rule).
        store.onPosted(msg2.copy(canShowBadge = false))
        state = NotificationDotState(store.snapshot(), badgingEnabled = true)
        assertFalse(state.hasDot("org.vibeos.messages", 0L))
        assertTrue(state.hasDot("org.vibeos.mail", 0L))

        // Full refresh replaces stale entries cleanly.
        store.onFullRefresh(listOf(sampleRecord(key = "phone-1", pkg = "org.vibeos.phone")))
        state = NotificationDotState(store.snapshot(), badgingEnabled = true)
        assertFalse(state.hasDot("org.vibeos.mail", 0L))
        assertTrue(state.hasDot("org.vibeos.phone", 0L))
    }

    @Test
    fun profileScopingFolderAggregationShortcutsAndBadgingSetting() {
        val store = NotificationDotStore()
        store.onPosted(sampleRecord(key = "work-mail", pkg = "org.vibeos.mail", userSerial = 10L))
        store.onPosted(sampleRecord(key = "personal-settings", pkg = "org.vibeos.settings", userSerial = 0L))

        val enabledState = NotificationDotState(store.snapshot(), badgingEnabled = true)
        assertFalse("Work notification must not dot personal profile", enabledState.hasDot("org.vibeos.mail", 0L))
        assertTrue("Work notification must dot work profile", enabledState.hasDot("org.vibeos.mail", 10L))

        val settingsApp = WorkspaceItem.App(
            id = 1L,
            container = WorkspaceConstants.CONTAINER_HOTSEAT,
            screen = 3,
            cellX = 3,
            cellY = 0,
            packageName = "org.vibeos.settings",
            className = ".SettingsActivity",
            userSerialNumber = 0L,
            title = "Settings",
        )
        val batteryShortcut = WorkspaceItem.App(
            id = 2L,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 1,
            cellY = 2,
            packageName = "org.vibeos.settings",
            className = ".SettingsActivity",
            userSerialNumber = 0L,
            title = "Battery",
            intentAction = WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BATTERY,
        )
        assertTrue(enabledState.hasDot(settingsApp))
        assertFalse("Direct Settings shortcuts must not inherit Settings dots", enabledState.hasDot(batteryShortcut))

        val workMailApp = WorkspaceItem.App(
            id = 3L,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 0,
            cellY = 0,
            packageName = "org.vibeos.mail",
            className = ".MailActivity",
            userSerialNumber = 10L,
            title = "Mail",
        )
        val notesApp = WorkspaceItem.App(
            id = 4L,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 0,
            cellY = 0,
            packageName = "org.vibeos.notes",
            className = ".NotesActivity",
            userSerialNumber = 0L,
            title = "Notes",
        )
        val folderWithDot = WorkspaceItem.Folder(
            id = 10L,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 0,
            cellY = 0,
            title = "Work",
            items = listOf(notesApp, workMailApp),
        )
        val folderWithoutDot = WorkspaceItem.Folder(
            id = 11L,
            container = WorkspaceConstants.CONTAINER_DESKTOP,
            screen = 0,
            cellX = 1,
            cellY = 0,
            title = "Tools",
            items = listOf(notesApp),
        )
        assertTrue(enabledState.hasFolderDot(folderWithDot))
        assertFalse(enabledState.hasFolderDot(folderWithoutDot))

        // Turning off Settings.Secure.NOTIFICATION_BADGING hides all dots everywhere.
        val disabledState = enabledState.copy(badgingEnabled = false)
        assertFalse(disabledState.hasDot("org.vibeos.mail", 10L))
        assertFalse(disabledState.hasDot(settingsApp))
        assertFalse(disabledState.hasFolderDot(folderWithDot))
    }
}
