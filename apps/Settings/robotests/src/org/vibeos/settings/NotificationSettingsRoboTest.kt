/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.INotificationManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationHistory
import android.app.NotificationManager
import android.app.people.ConversationChannel
import android.app.people.IPeopleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ParceledListSlice
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.provider.Settings
import android.service.notification.ConversationChannelWrapper
import android.service.notification.StatusBarNotification
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NotificationSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeNotificationManager : INotificationManager.Default() {
        val enabledByPkg = mutableMapOf<String, Boolean>()
        val lockedByPkg = mutableMapOf<String, Boolean>()
        val badgeByPkg = mutableMapOf<String, Boolean>()
        val bubblePrefByPkg = mutableMapOf<String, Int>()
        val hasValidBubbleByPkg = mutableMapOf<String, Boolean>()
        val onlyDefaultByPkg = mutableMapOf<String, Boolean>()
        val groupsByPkg = mutableMapOf<String, MutableList<NotificationChannelGroup>>()
        val recentGroupsByPkg = mutableMapOf<String, MutableList<NotificationChannelGroup>>()
        val conversations = mutableListOf<ConversationChannelWrapper>()
        var history: NotificationHistory = NotificationHistory()
        var historicalDismissed: Array<StatusBarNotification> = emptyArray()
        val updatedChannels = mutableListOf<NotificationChannel>()
        val updatedGroups = mutableListOf<NotificationChannelGroup>()
        val createdConvoChannels = mutableListOf<Pair<String, String>>()

        override fun areNotificationsEnabledForPackage(pkg: String, uid: Int): Boolean =
            enabledByPkg[pkg] ?: true

        override fun setNotificationsEnabledForPackage(pkg: String, uid: Int, enabled: Boolean) {
            enabledByPkg[pkg] = enabled
        }

        override fun isImportanceLocked(pkg: String, uid: Int): Boolean =
            lockedByPkg[pkg] ?: false

        override fun canShowBadge(pkg: String, uid: Int): Boolean =
            badgeByPkg[pkg] ?: true

        override fun setShowBadge(pkg: String, uid: Int, showBadge: Boolean) {
            badgeByPkg[pkg] = showBadge
        }

        override fun getBubblePreferenceForPackage(pkg: String, uid: Int): Int =
            bubblePrefByPkg[pkg] ?: NotificationManager.BUBBLE_PREFERENCE_NONE

        override fun setBubblesAllowed(pkg: String, uid: Int, bubblePreference: Int) {
            bubblePrefByPkg[pkg] = bubblePreference
        }

        override fun hasSentValidBubble(pkg: String, uid: Int): Boolean =
            hasValidBubbleByPkg[pkg] ?: false

        override fun onlyHasDefaultChannel(pkg: String, uid: Int): Boolean =
            onlyDefaultByPkg[pkg] ?: false

        override fun getNumNotificationChannelsForPackage(
            pkg: String,
            uid: Int,
            includeDeleted: Boolean,
        ): Int = groupsByPkg[pkg].orEmpty().sumOf { it.channels.size }

        override fun getNotificationChannelGroupsForPackage(
            pkg: String,
            uid: Int,
            includeDeleted: Boolean,
        ): ParceledListSlice<NotificationChannelGroup> =
            ParceledListSlice(groupsByPkg[pkg].orEmpty().toList())

        override fun getRecentBlockedNotificationChannelGroupsForPackage(
            pkg: String,
            uid: Int,
        ): ParceledListSlice<NotificationChannelGroup> =
            ParceledListSlice((recentGroupsByPkg[pkg] ?: groupsByPkg[pkg]).orEmpty().toList())

        override fun updateNotificationChannelGroupForPackage(
            pkg: String,
            uid: Int,
            group: NotificationChannelGroup,
        ) {
            updatedGroups.add(group)
            val list = groupsByPkg.getOrPut(pkg) { mutableListOf() }
            val idx = list.indexOfFirst { it.id == group.id }
            if (idx >= 0) list[idx] = group
        }

        override fun updateNotificationChannelForPackage(
            pkg: String,
            uid: Int,
            channel: NotificationChannel,
        ) {
            updatedChannels.add(channel)
            groupsByPkg[pkg]?.forEach { g ->
                val idx = g.channels.indexOfFirst { it.id == channel.id }
                if (idx >= 0) {
                    g.channels[idx] = channel
                }
            }
            val cIdx = conversations.indexOfFirst {
                it.pkg == pkg && it.notificationChannel?.id == channel.id
            }
            if (cIdx >= 0) {
                conversations[cIdx].notificationChannel = channel
            }
        }

        override fun getConversations(onlyImportant: Boolean): ParceledListSlice<ConversationChannelWrapper> {
            val filtered = if (onlyImportant) {
                conversations.filter { it.notificationChannel?.isImportantConversation == true }
            } else {
                conversations.toList()
            }
            return ParceledListSlice(filtered)
        }

        override fun getConversationsForPackage(
            pkg: String,
            uid: Int,
        ): ParceledListSlice<ConversationChannelWrapper> =
            ParceledListSlice(conversations.filter { it.pkg == pkg })

        override fun createConversationNotificationChannelForPackage(
            pkg: String,
            uid: Int,
            parentChannel: NotificationChannel,
            conversationId: String,
        ) {
            createdConvoChannels.add(pkg to conversationId)
        }

        override fun getNotificationHistory(
            callingPkg: String?,
            callingAttributionTag: String?,
        ): NotificationHistory = history

        override fun getHistoricalNotificationsWithAttribution(
            callingPkg: String?,
            callingAttributionTag: String?,
            count: Int,
            includeSnoozed: Boolean,
        ): Array<StatusBarNotification> = historicalDismissed
    }

    private class FakePeopleManager : IPeopleManager.Default() {
        val recent = mutableListOf<ConversationChannel>()
        val removed = mutableListOf<Triple<String, Int, String>>()
        var clearedAll = false

        override fun getRecentConversations(): ParceledListSlice<ConversationChannel> =
            ParceledListSlice(recent.toList())

        override fun removeRecentConversation(packageName: String, userId: Int, shortcutId: String) {
            removed.add(Triple(packageName, userId, shortcutId))
            recent.removeAll { it.shortcutInfo?.id == shortcutId && it.shortcutInfo?.`package` == packageName }
        }

        override fun removeAllRecentConversations() {
            clearedAll = true
            recent.removeAll { !it.hasActiveNotifications() }
        }
    }

    private fun installTestPackage(ctx: Context, pkg: String, uid: Int, label: String, withNotifPrefsActivity: Boolean = false) {
        val shadowPm = shadowOf(ctx.packageManager)
        val appInfo = ApplicationInfo().apply {
            packageName = pkg
            this.uid = uid
            nonLocalizedLabel = label
            targetSdkVersion = 35
        }
        val pkgInfo = PackageInfo().apply {
            packageName = pkg
            applicationInfo = appInfo
            requestedPermissions = arrayOf("android.permission.POST_NOTIFICATIONS")
        }
        shadowPm.installPackage(pkgInfo)
        if (withNotifPrefsActivity) {
            val comp = ComponentName(pkg, "$pkg.NotifPrefsActivity")
            shadowPm.addOrUpdateActivity(
                ActivityInfo().apply {
                    packageName = pkg
                    name = "$pkg.NotifPrefsActivity"
                    exported = true
                    enabled = true
                },
            )
            val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Notification.INTENT_CATEGORY_NOTIFICATION_PREFERENCES)
            }
            shadowPm.addIntentFilterForActivity(comp, filter)
        }
    }

    @Test
    fun perAppAndChannelBackendPersistsAllAospMutations() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        installTestPackage(ctx, "com.example.chat", 10200, "Chat", withNotifPrefsActivity = true)

        val fakeNm = FakeNotificationManager()
        val chAlerts = NotificationChannel("alerts", "Alerts", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            group = "g1"
        }
        val chConvo = NotificationChannel("alerts:alice", "Alice", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setConversationId("alerts", "alice")
            group = "g1"
        }
        val group = NotificationChannelGroup("g1", "Messaging").apply {
            channels.add(chAlerts)
            channels.add(chConvo)
        }
        fakeNm.groupsByPkg["com.example.chat"] = mutableListOf(group)
        fakeNm.badgeByPkg["com.example.chat"] = true
        fakeNm.hasValidBubbleByPkg["com.example.chat"] = true
        fakeNm.bubblePrefByPkg["com.example.chat"] = NotificationManager.BUBBLE_PREFERENCE_SELECTED
        fakeNm.conversations.add(
            ConversationChannelWrapper().apply {
                pkg = "com.example.chat"
                uid = 10200
                notificationChannel = chConvo
                parentChannelLabel = "Alerts"
                groupLabel = "Messaging"
            },
        )

        val backend = NotificationBackendRepository(
            context = ctx,
            inmProvider = { fakeNm },
            peopleProvider = { FakePeopleManager() },
        )

        val detail = backend.loadAppNotificationDetail("com.example.chat", 10200, highlightChannelId = "alerts")
        assertTrue(detail.notificationsEnabled)
        assertTrue(detail.showAppBadgeRow)
        assertTrue(detail.showAppBubblesRow)
        assertTrue(detail.hasAdditionalSettingsInApp)
        assertEquals(1, detail.conversations.size)
        // Conversation channel is excluded from regular channel group list (AOSP ChannelListPreferenceController)
        assertEquals(1, detail.channelGroups.size)
        assertEquals(1, detail.channelGroups[0].channels.size)
        assertEquals("alerts", detail.channelGroups[0].channels[0].id)
        assertTrue(detail.channelGroups[0].channels[0].highlighted)

        // Switching Silent -> Alerting restores default sound and sets IMPORTANCE_DEFAULT
        assertTrue(
            backend.setChannelAlertMode(
                "com.example.chat",
                10200,
                "alerts",
                null,
                NotificationSettingsLogic.ChannelAlertMode.ALERTING,
            ),
        )
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, chAlerts.importance)
        assertNotNull(chAlerts.sound)

        // Pop on screen sets IMPORTANCE_HIGH; Vibration, Badge, DND, Visibility persist
        assertTrue(backend.setChannelPopOnScreen("com.example.chat", 10200, "alerts", null, true))
        assertEquals(NotificationManager.IMPORTANCE_HIGH, chAlerts.importance)

        assertTrue(backend.setChannelVibration("com.example.chat", 10200, "alerts", null, true))
        assertTrue(chAlerts.shouldVibrate())

        assertTrue(backend.setChannelShowBadge("com.example.chat", 10200, "alerts", null, false))
        assertFalse(chAlerts.canShowBadge())

        assertTrue(backend.setChannelBypassDnd("com.example.chat", 10200, "alerts", null, true))
        assertTrue(chAlerts.canBypassDnd())

        assertTrue(
            backend.setChannelLockScreenVisibility(
                "com.example.chat",
                10200,
                "alerts",
                null,
                Notification.VISIBILITY_PRIVATE,
                NotificationSettingsLogic.VISIBILITY_NO_OVERRIDE,
            ),
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, chAlerts.lockscreenVisibility)

        // Conversation Priority enables bubbles as AOSP side effect; Demote marks isDemoted
        assertTrue(
            backend.setConversationPriority(
                "com.example.chat",
                10200,
                "alerts:alice",
                "alice",
                NotificationSettingsLogic.ConversationPriorityMode.PRIORITY,
            ),
        )
        assertTrue(chConvo.isImportantConversation)
        assertTrue(chConvo.canBubble())

        assertTrue(backend.setConversationDemoted("com.example.chat", 10200, "alerts:alice", "alice", true))
        assertTrue(chConvo.isDemoted)

        // App-level badge and master toggle persist
        assertTrue(backend.setAppShowBadge("com.example.chat", 10200, false))
        assertEquals(false, fakeNm.badgeByPkg["com.example.chat"])
        assertTrue(backend.setAppNotificationsEnabled("com.example.chat", 10200, false))
        assertEquals(false, fakeNm.enabledByPkg["com.example.chat"])
    }

    @Test
    fun historyBubblesConversationsAndLockScreenSettingsPersist() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cr = ctx.contentResolver
        shadowOf(ctx.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        installTestPackage(ctx, "com.example.chat", 10200, "Chat")

        val fakeNm = FakeNotificationManager()
        val fakePeople = FakePeopleManager()
        val chParent = NotificationChannel("msgs", "Messages", NotificationManager.IMPORTANCE_DEFAULT)
        fakeNm.groupsByPkg["com.example.chat"] = mutableListOf(
            NotificationChannelGroup(null, "").apply { channels.add(chParent) },
        )
        val convoCh = NotificationChannel("msgs:bob", "Bob", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setConversationId("msgs", "bob")
            setImportantConversation(true)
        }
        fakeNm.conversations.add(
            ConversationChannelWrapper().apply {
                pkg = "com.example.chat"
                uid = 10200
                notificationChannel = convoCh
                parentChannelLabel = "Messages"
            },
        )
        val chatCtx = object : android.content.ContextWrapper(ctx) {
            override fun getPackageName(): String = "com.example.chat"
        }
        val recentShortcut = ShortcutInfo.Builder(chatCtx, "carol").setShortLabel("Carol").build()
        fakePeople.recent.add(
            ConversationChannel(
                recentShortcut,
                10200,
                chParent,
                null,
                1000L,
                false,
            ),
        )

        val backend = NotificationBackendRepository(
            context = ctx,
            inmProvider = { fakeNm },
            peopleProvider = { fakePeople },
            nowMsProvider = { 120_000L },
        )

        // Notification history switch writes Settings.Secure.NOTIFICATION_HISTORY_ENABLED
        assertFalse(backend.isNotificationHistoryEnabled())
        backend.setNotificationHistoryEnabled(true)
        assertEquals(1, Settings.Secure.getInt(cr, Settings.Secure.NOTIFICATION_HISTORY_ENABLED, -1))
        assertTrue(backend.isNotificationHistoryEnabled())

        // Bubbles global switch writes Settings.Secure.NOTIFICATION_BUBBLES
        backend.setBubblesGloballyEnabled(false)
        assertEquals(0, Settings.Secure.getInt(cr, Settings.Secure.NOTIFICATION_BUBBLES, -1))
        // Setting app preference to ALL re-enables global bubbles (matching BubblePreferenceController)
        assertTrue(
            backend.setAppBubblePreference(
                "com.example.chat",
                10200,
                NotificationManager.BUBBLE_PREFERENCE_ALL,
            ),
        )
        assertEquals(1, Settings.Secure.getInt(cr, Settings.Secure.NOTIFICATION_BUBBLES, -1))
        assertEquals(NotificationManager.BUBBLE_PREFERENCE_ALL, fakeNm.bubblePrefByPkg["com.example.chat"])

        // Lock screen notifications switches persist exact AOSP Settings.Secure keys
        backend.setLockScreenShowNotifications(true)
        backend.setLockScreenShowSilent(true)
        backend.setLockScreenShowSensitive(false)
        backend.setLockScreenShowSeen(false)
        assertEquals(1, Settings.Secure.getInt(cr, Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS, -1))
        assertEquals(1, Settings.Secure.getInt(cr, Settings.Secure.LOCK_SCREEN_SHOW_SILENT_NOTIFICATIONS, -1))
        assertEquals(0, Settings.Secure.getInt(cr, Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, -1))
        assertEquals(1, Settings.Secure.getInt(cr, "lock_screen_show_only_unseen_notifications", -1))

        val lockState = backend.loadLockScreenNotificationsState()
        assertTrue(lockState.showNotifications)
        assertTrue(lockState.showSilent)
        assertFalse(lockState.showSensitive)
        assertFalse(lockState.showSeenNotifications)

        // Conversations loads priority + recent and materializes recent channel on click
        val convoState = backend.loadConversationsState()
        assertEquals(1, convoState.priority.size)
        assertEquals("Bob", convoState.priority[0].title)
        assertEquals(1, convoState.recent.size)
        assertTrue(backend.materializeRecentConversationChannel(convoState.recent[0]))
        assertEquals(listOf("com.example.chat" to "carol"), fakeNm.createdConvoChannels)
        assertTrue(backend.removeAllRecentConversations())
        assertTrue(fakePeople.clearedAll)
    }

    @Test
    fun newNotificationScreensHandleUserInteractions() {
        var openedChannel: Pair<String, String?>? = null
        var toggledChannel: Pair<String, Boolean>? = null
        var bubblesToggled: Boolean? = null
        var lockSilentToggled: Boolean? = null

        val appBmp = screenshotRule.captureScreen("settings-app-notif-interaction-v5") {
            VibeTheme {
                SetAppNotificationDetailScreen(
                    state = AppNotificationDetailState(
                        packageName = "org.vibeos.messages",
                        uid = 10123,
                        appLabel = "Messages",
                        notificationsEnabled = true,
                        canToggleApp = true,
                        channelGroups = listOf(
                            NotificationChannelGroupUi(
                                id = null,
                                name = "Categories",
                                channels = listOf(
                                    NotificationChannelItemUi(
                                        id = "sms",
                                        name = "SMS messages",
                                        importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                                        enabled = true,
                                        canToggle = true,
                                    ),
                                ),
                            ),
                        ),
                        totalChannelCount = 1,
                    ),
                    onOpenChannel = { ch, convo -> openedChannel = ch to convo },
                    onToggleChannel = { ch, on -> toggledChannel = ch to on },
                )
            }
        }
        appBmp.recycle()
        screenshotRule.composeRule.onNodeWithText("SMS messages").assertIsDisplayed().performClick()
        assertEquals("sms" to null, openedChannel)
        screenshotRule.composeRule.onNodeWithContentDescription("SMS messages").performClick()
        assertEquals("sms" to false, toggledChannel)

        val bubblesBmp = screenshotRule.captureScreen("settings-bubbles-interaction-v5") {
            VibeTheme {
                SetBubblesScreen(
                    state = BubblesState(supported = true, globallyEnabled = true, apps = emptyList()),
                    onToggleGlobalBubbles = { bubblesToggled = it },
                )
            }
        }
        bubblesBmp.recycle()
        screenshotRule.composeRule.onNodeWithContentDescription("Allow apps to show bubbles").performClick()
        assertEquals(false, bubblesToggled)

        val lockBmp = screenshotRule.captureScreen("settings-lockscreen-notifs-interaction-v5") {
            VibeTheme {
                SetLockScreenNotificationsScreen(
                    state = LockScreenNotificationsState(
                        showNotifications = true,
                        showSilent = false,
                        showSensitive = true,
                        lockScreenSecure = true,
                        canToggleShowSensitive = true,
                    ),
                    onToggleShowSilent = { lockSilentToggled = it },
                )
            }
        }
        lockBmp.recycle()
        screenshotRule.composeRule.onNodeWithContentDescription("Show silent notifications")
            .performScrollTo()
            .performClick()
        assertEquals(true, lockSilentToggled)
    }

    @Test
    fun settingsActionsNeverUseAndroidSettingsPrefix() {
        val actions = listOf(
            SettingsActions.ACTION_INTERNET,
            SettingsActions.ACTION_BLUETOOTH,
            SettingsActions.ACTION_HARDWARE,
            SettingsActions.ACTION_BATTERY,
            SettingsActions.ACTION_NOTIFICATIONS,
            SettingsActions.ACTION_APP_NOTIFICATIONS,
            SettingsActions.ACTION_CONVERSATIONS,
            SettingsActions.ACTION_NOTIFICATION_HISTORY,
            SettingsActions.ACTION_BUBBLES,
            SettingsActions.ACTION_LOCK_SCREEN_NOTIFICATIONS,
        )
        for (action in actions) {
            assertTrue("Action must use org.vibeos.settings.*: $action", action.startsWith("org.vibeos.settings."))
            assertFalse("Action must not hijack android.settings.*: $action", action.startsWith("android.settings."))
        }
    }

    @Test
    fun appNotificationDetailEntryShowsHighlightedChannelFromGutsExtras() {
        val detail = AppNotificationDetailState(
            packageName = "org.vibeos.messages",
            uid = 10123,
            appLabel = "Messages",
            notificationsEnabled = true,
            canToggleApp = true,
            channelGroups = listOf(
                NotificationChannelGroupUi(
                    id = null,
                    name = "Categories",
                    channels = listOf(
                        NotificationChannelItemUi(
                            id = "default_msg",
                            name = "Default messages",
                            importance = NotificationSettingsLogic.IMPORTANCE_HIGH,
                            enabled = true,
                            canToggle = true,
                            highlighted = true,
                        ),
                    ),
                ),
            ),
            totalChannelCount = 1,
            highlightChannelId = "default_msg",
        )
        val bmp = screenshotRule.captureScreen("settings-app-notif-guts-entry-v5") {
            VibeTheme {
                SetAppNotificationDetailScreen(state = detail)
            }
        }
        bmp.recycle()
        screenshotRule.composeRule.onNodeWithText("All Messages notifications").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Default messages").assertIsDisplayed()
    }
}
