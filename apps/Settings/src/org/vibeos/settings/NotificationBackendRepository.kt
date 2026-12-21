/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationHistory
import android.app.NotificationManager
import android.app.INotificationManager
import android.app.admin.DevicePolicyManager
import android.app.people.ConversationChannel
import android.app.people.IPeopleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ParceledListSlice
import android.content.res.Resources
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.ServiceManager
import android.os.UserHandle
import android.os.Vibrator
import android.provider.Settings
import android.service.notification.ConversationChannelWrapper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.text.Collator

/**
 * Platform notification settings backend mirroring AOSP 17 `NotificationBackend.java` and its
 * per-page controllers (`packages/apps/Settings/src/com/android/settings/notification/`).
 *
 * Uses `INotificationManager` and `IPeopleManager` directly (VibeSettings is a platform-signed
 * priv-app with `platform_apis` and `STATUS_BAR_SERVICE` / `ACCESS_NOTIFICATIONS`).
 * Both AIDL handles are injectable for Robolectric testing.
 */
class NotificationBackendRepository(
    private val context: Context,
    private val inmProvider: () -> INotificationManager? = {
        ServiceManager.getService(Context.NOTIFICATION_SERVICE)?.let {
            INotificationManager.Stub.asInterface(it)
        }
    },
    private val peopleProvider: () -> IPeopleManager? = {
        ServiceManager.getService(Context.PEOPLE_SERVICE)?.let {
            IPeopleManager.Stub.asInterface(it)
        }
    },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val cr = context.contentResolver
    private val pm = context.packageManager
    private val keyguardManager: KeyguardManager? =
        context.getSystemService(KeyguardManager::class.java)
    private val devicePolicyManager: DevicePolicyManager? =
        context.getSystemService(DevicePolicyManager::class.java)
    private val vibrator: Vibrator? =
        context.getSystemService(Vibrator::class.java)
    private val activityManager: ActivityManager? =
        context.getSystemService(ActivityManager::class.java)

    var lastActionResult: SettingsActionResult = SettingsActionResult.Ok
        private set

    private fun succeed(): Boolean {
        lastActionResult = SettingsActionResult.Ok
        return true
    }

    private fun fail(actionLabel: String, cause: Throwable? = null, detail: String? = null): Boolean {
        lastActionResult = SettingsActionResult.failed(actionLabel, cause = cause, detail = detail)
        return false
    }

    private fun currentUserId(): Int = try {
        ActivityManager.getCurrentUser()
    } catch (_: Throwable) {
        UserHandle.myUserId()
    }

    private fun inm(): INotificationManager? = try {
        inmProvider()
    } catch (e: Throwable) {
        Log.e(TAG, "Unable to obtain INotificationManager", e)
        null
    }

    private fun people(): IPeopleManager? = try {
        peopleProvider()
    } catch (e: Throwable) {
        Log.e(TAG, "Unable to obtain IPeopleManager", e)
        null
    }

    // --- Shared helpers ---

    fun resolveUid(packageName: String, fallbackUid: Int = -1): Int {
        if (fallbackUid >= 0) return fallbackUid
        return try {
            pm.getPackageUidAsUser(packageName, currentUserId())
        } catch (e: Throwable) {
            try {
                pm.getApplicationInfo(packageName, 0).uid
            } catch (e2: Throwable) {
                Log.e(TAG, "Failed to resolve uid for $packageName", e2)
                -1
            }
        }
    }

    private fun loadPackageInfo(packageName: String): PackageInfo? = try {
        pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to load PackageInfo for $packageName", e)
        null
    }

    private fun loadAppLabel(packageName: String, appInfo: ApplicationInfo? = null): String {
        val info = appInfo ?: try {
            pm.getApplicationInfo(
                packageName,
                PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS,
            )
        } catch (_: Throwable) {
            null
        }
        return info?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
    }

    private fun isDeviceLockSecure(userId: Int): Boolean = try {
        if (userId == UserHandle.myUserId()) {
            keyguardManager?.isDeviceSecure == true
        } else {
            keyguardManager?.isDeviceSecure(userId) == true
        }
    } catch (_: Throwable) {
        try {
            keyguardManager?.isDeviceSecure == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun keyguardDisabledFeatures(): Int = try {
        devicePolicyManager?.getKeyguardDisabledFeatures(null) ?: 0
    } catch (_: Throwable) {
        0
    }

    private fun isPermissionPolicyAdminLocked(): Boolean = try {
        val policy = devicePolicyManager?.getPermissionPolicy(null)
            ?: DevicePolicyManager.PERMISSION_POLICY_PROMPT
        policy != DevicePolicyManager.PERMISSION_POLICY_PROMPT
    } catch (_: Throwable) {
        false
    }

    /** Matches BubbleHelper.isSupportedByDevice (BubbleHelper.java:44-53). */
    fun isBubblesSupported(): Boolean {
        if (activityManager?.isLowRamDevice == true) return false
        return try {
            Resources.getSystem().getBoolean(com.android.internal.R.bool.config_supportsBubble)
        } catch (_: Throwable) {
            true
        }
    }

    /** Matches BubbleHelper.isEnabledUserWide (BubbleHelper.java:61-72). */
    fun isBubblesGloballyEnabled(userId: Int = currentUserId()): Boolean =
        isBubblesSupported() &&
            Settings.Secure.getIntForUser(cr, Settings.Secure.NOTIFICATION_BUBBLES, 1, userId) == 1

    fun setBubblesGloballyEnabled(enabled: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.NOTIFICATION_BUBBLES,
            if (enabled) 1 else 0,
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t change Bubbles", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setBubblesGloballyEnabled($enabled) failed", e)
        fail("Couldn’t change Bubbles", e)
    }

    private fun isGlobalBadgingEnabled(userId: Int): Boolean =
        Settings.Secure.getIntForUser(cr, "notification_badging", 1, userId) != 0

    private fun hasNotificationLed(): Boolean = try {
        context.resources.getBoolean(com.android.internal.R.bool.config_intrusiveNotificationLed)
    } catch (_: Throwable) {
        false
    }

    private fun isLedPulseEnabled(userId: Int): Boolean =
        Settings.System.getIntForUser(cr, Settings.System.NOTIFICATION_LIGHT_PULSE, 0, userId) == 1

    private fun readAppImportanceLocked(
        nm: INotificationManager?,
        pkg: String,
        uid: Int,
        pkgInfo: PackageInfo?,
    ): Pair<Boolean, Boolean> {
        var systemLocked = false
        if (nm != null && uid >= 0) {
            try {
                systemLocked = nm.isImportanceLocked(pkg, uid)
            } catch (e: Throwable) {
                Log.e(TAG, "isImportanceLocked failed for $pkg", e)
            }
        }
        val permLocked = pkgInfo?.applicationInfo?.let { appInfo ->
            NotificationSettingsLogic.isPermissionStateLocked(
                targetSdkVersion = appInfo.targetSdkVersion,
                requestedPermissions = pkgInfo.requestedPermissions?.toList(),
            )
        } ?: false
        return Pair(systemLocked || permLocked, permLocked)
    }

    private fun readGroupsForPackage(
        nm: INotificationManager,
        pkg: String,
        uid: Int,
        recentBlockedOnly: Boolean,
    ): List<NotificationChannelGroup> {
        return try {
            @Suppress("UNCHECKED_CAST")
            val slice = (if (recentBlockedOnly) {
                nm.getRecentBlockedNotificationChannelGroupsForPackage(pkg, uid)
            } else {
                nm.getNotificationChannelGroupsForPackage(pkg, uid, false)
            }) as? ParceledListSlice<NotificationChannelGroup>
            slice?.list.orEmpty()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load channel groups for $pkg (recentOnly=$recentBlockedOnly)", e)
            emptyList()
        }
    }

    private fun readConversationsForPackage(
        nm: INotificationManager,
        pkg: String,
        uid: Int,
    ): List<ConversationChannelWrapper> {
        return try {
            @Suppress("UNCHECKED_CAST")
            val slice = nm.getConversationsForPackage(pkg, uid) as? ParceledListSlice<ConversationChannelWrapper>
            slice?.list.orEmpty()
        } catch (e: Throwable) {
            Log.e(TAG, "getConversationsForPackage failed for $pkg", e)
            emptyList()
        }
    }

    private fun findAdditionalSettingsIntent(pkg: String, channelId: String? = null): Intent? {
        val query = Intent(Intent.ACTION_MAIN)
            .addCategory(Notification.INTENT_CATEGORY_NOTIFICATION_PREFERENCES)
            .setPackage(pkg)
        val resolved = try {
            pm.queryIntentActivities(query, 0)
        } catch (e: Throwable) {
            Log.e(TAG, "queryIntentActivities(NOTIFICATION_PREFERENCES) failed for $pkg", e)
            emptyList()
        }
        val activityInfo = resolved.firstOrNull()?.activityInfo ?: return null
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Notification.INTENT_CATEGORY_NOTIFICATION_PREFERENCES)
            .setClassName(activityInfo.packageName, activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply {
                if (!channelId.isNullOrBlank()) {
                    putExtra(Notification.EXTRA_CHANNEL_ID, channelId)
                }
            }
    }

    // --- Summaries for top-level SetNotificationsScreen ---

    fun loadNotificationsOverview(userId: Int): Triple<String, String, List<AppEntry>> {
        val nm = inm()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = try {
            pm.queryIntentActivities(launcherIntent, 0)
                .mapNotNull { ri ->
                    val ai = ri.activityInfo ?: return@mapNotNull null
                    val pkg = ai.packageName ?: return@mapNotNull null
                    val uid = ai.applicationInfo?.uid ?: resolveUid(pkg)
                    val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    val enabled = if (nm != null && uid >= 0) {
                        try {
                            nm.areNotificationsEnabledForPackage(pkg, uid)
                        } catch (e: Throwable) {
                            Log.e(TAG, "areNotificationsEnabledForPackage failed for $pkg", e)
                            true
                        }
                    } else {
                        true
                    }
                    val pkgInfo = loadPackageInfo(pkg)
                    val (locked, _) = readAppImportanceLocked(nm, pkg, uid, pkgInfo)
                    val canToggle = NotificationSettingsLogic.isAppBlockable(
                        systemApp = locked,
                        banned = !enabled,
                        lockedImportance = locked,
                        adminRestricted = isPermissionPolicyAdminLocked(),
                    )
                    AppEntry(
                        packageName = pkg,
                        label = label,
                        subtitle = if (enabled) "On" else "Off",
                        notificationsEnabled = enabled,
                        uid = uid,
                        canToggleNotifications = canToggle,
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to query launchable apps for notifications", e)
            emptyList()
        }

        val conversationsSummary = loadConversationsSummary(nm)
        val lockState = loadLockScreenNotificationsState(userId)
        val lockSummary = NotificationSettingsLogic.lockScreenNotificationsSummary(
            showNotifications = lockState.showNotifications,
            showSilent = lockState.showSilent,
            allowPrivate = lockState.showSensitive,
            lockScreenSecure = lockState.lockScreenSecure,
        )
        return Triple(conversationsSummary, lockSummary, apps)
    }

    private fun loadConversationsSummary(nm: INotificationManager?): String {
        if (nm == null) return "No priority conversations"
        return try {
            @Suppress("UNCHECKED_CAST")
            val all = (nm.getConversations(false) as? ParceledListSlice<ConversationChannelWrapper>)
                ?.list.orEmpty()
                .filter { it.notificationChannel != null && !it.notificationChannel.isDemoted }
            val priority = all.filter { it.notificationChannel.isImportantConversation }
            when {
                priority.size == 1 -> {
                    val name = priority[0].shortcutInfo?.label?.toString()
                        ?.takeIf { it.isNotBlank() }
                        ?: priority[0].notificationChannel.name?.toString()
                        ?: "1 conversation"
                    "$name is a priority conversation"
                }
                priority.size > 1 -> "${priority.size} priority conversations"
                all.size == 1 -> "1 modified conversation"
                all.size > 1 -> "${all.size} modified conversations"
                else -> "No priority conversations"
            }
        } catch (e: Throwable) {
            Log.e(TAG, "loadConversationsSummary failed", e)
            "No priority conversations"
        }
    }

    // --- 1. Per-app notifications (AppNotificationSettings) ---

    fun loadAppNotificationDetail(
        packageName: String,
        requestedUid: Int = -1,
        showAllChannels: Boolean = false,
        highlightChannelId: String? = null,
        highlightConversationId: String? = null,
    ): AppNotificationDetailState {
        val userId = currentUserId()
        val uid = resolveUid(packageName, requestedUid)
        val pkgInfo = loadPackageInfo(packageName)
        val appLabel = loadAppLabel(packageName, pkgInfo?.applicationInfo)
        val nm = inm()
        if (nm == null || uid < 0) {
            Log.e(TAG, "Cannot load app notification detail: nm=$nm uid=$uid pkg=$packageName")
            return AppNotificationDetailState(
                packageName = packageName,
                uid = uid,
                appLabel = appLabel,
                errorMessage = "Notification service unavailable for $appLabel.",
            )
        }

        val enabled = try {
            nm.areNotificationsEnabledForPackage(packageName, uid)
        } catch (e: Throwable) {
            Log.e(TAG, "areNotificationsEnabledForPackage failed for $packageName", e)
            true
        }
        val banned = !enabled
        val (lockedImportance, permLocked) = readAppImportanceLocked(nm, packageName, uid, pkgInfo)
        val adminRestricted = isPermissionPolicyAdminLocked()
        val canToggleApp = NotificationSettingsLogic.isAppBlockable(
            systemApp = lockedImportance,
            banned = banned,
            lockedImportance = lockedImportance,
            adminRestricted = adminRestricted,
        )

        val onlyDefault = try {
            nm.onlyHasDefaultChannel(packageName, uid)
        } catch (e: Throwable) {
            Log.e(TAG, "onlyHasDefaultChannel failed for $packageName", e)
            false
        }
        val totalChannelCount = try {
            nm.getNumNotificationChannelsForPackage(packageName, uid, false)
        } catch (e: Throwable) {
            Log.e(TAG, "getNumNotificationChannelsForPackage failed for $packageName", e)
            0
        }

        // Auto-expand when arriving from SystemUI gear for a specific channel so it is visible.
        val effectiveShowAll = showAllChannels || !highlightChannelId.isNullOrBlank()
        val rawGroups = if (!banned && !onlyDefault) {
            val loaded = readGroupsForPackage(nm, packageName, uid, recentBlockedOnly = !effectiveShowAll)
            // If recent-blocked filter returns empty even though channels exist, load all channels
            // or show "Show unused categories" matching ChannelListPreferenceController.java:140-207.
            loaded
        } else {
            emptyList()
        }

        val sortedGroups = rawGroups.sortedWith { a, b ->
            NotificationSettingsLogic.compareChannelGroupIds(a.id, b.id)
        }

        var visibleNonConvoChannelCount = 0
        val groupUis = sortedGroups.mapNotNull { group ->
            val groupBlocked = group.isBlocked
            val canToggleGroup = if (group.id != null) {
                NotificationSettingsLogic.isChannelGroupBlockable(
                    systemApp = lockedImportance,
                    lockedImportance = lockedImportance,
                    groupBlocked = groupBlocked,
                    adminRestricted = adminRestricted,
                )
            } else {
                false
            }
            val channels = if (groupBlocked) {
                emptyList()
            } else {
                group.channels.orEmpty()
                    .filter { ch ->
                        // Skip active conversation channels; they live in the Conversations section
                        // (ChannelListPreferenceController.java:320-328).
                        ch.conversationId.isNullOrEmpty() || ch.isDemoted
                    }
                    .sortedWith { a, b ->
                        NotificationSettingsLogic.compareChannels(a.id, a.isDeleted, b.id, b.isDeleted)
                    }
                    .map { ch ->
                        visibleNonConvoChannelCount++
                        val chEnabled = NotificationSettingsLogic.isChannelEnabled(ch.importance)
                        val chBlockable = NotificationSettingsLogic.isChannelBlockable(
                            systemApp = lockedImportance,
                            lockedImportance = lockedImportance,
                            channelBlockable = ch.isBlockable,
                            importance = ch.importance,
                            adminRestricted = adminRestricted,
                        )
                        val chConfigurable = NotificationSettingsLogic.isChannelConfigurable(
                            lockedImportance = lockedImportance,
                            channelBlockable = ch.isBlockable,
                            adminRestricted = adminRestricted,
                        )
                        NotificationChannelItemUi(
                            id = ch.id,
                            name = ch.name?.toString()?.takeIf { it.isNotBlank() } ?: ch.id,
                            description = ch.description?.takeIf { it.isNotBlank() },
                            importance = ch.importance,
                            enabled = chEnabled,
                            canToggle = chBlockable && chConfigurable && !groupBlocked,
                            alerting = ch.importance > NotificationSettingsLogic.IMPORTANCE_LOW,
                            highlighted = highlightChannelId != null && ch.id == highlightChannelId,
                        )
                    }
            }
            if (group.id == null && channels.isEmpty()) {
                null
            } else {
                val title = when {
                    !group.name.isNullOrBlank() -> group.name.toString()
                    sortedGroups.size > 1 -> "Other"
                    else -> "Categories"
                }
                NotificationChannelGroupUi(
                    id = group.id,
                    name = title,
                    blocked = groupBlocked,
                    canToggleGroup = canToggleGroup,
                    channels = channels,
                )
            }
        }

        // Conversations of this app (AppConversationListPreferenceController.java:58-195)
        val conversations = if (!banned && !onlyDefault) {
            readConversationsForPackage(nm, packageName, uid)
                .filter { it.notificationChannel != null && !it.notificationChannel.isDemoted }
                .sortedWith(
                    compareByDescending<ConversationChannelWrapper> {
                        it.notificationChannel.isImportantConversation
                    }.thenBy { it.notificationChannel.id },
                )
                .map { wrapper -> wrapperToConversationUi(wrapper, appLabel) }
        } else {
            emptyList()
        }

        val visibleTotal = visibleNonConvoChannelCount + conversations.size
        val hiddenCount = if (!effectiveShowAll && !banned && !onlyDefault) {
            (totalChannelCount - visibleTotal).coerceAtLeast(0)
        } else {
            0
        }

        // App-level notification dot (BadgePreferenceController.java:46-110).
        // NMS.canShowBadge (STATUS_BAR_SERVICE callers since patches/frameworks/base 0090); hide
        // the control if the call fails rather than rendering a dead switch.
        val globalBadging = isGlobalBadgingEnabled(userId)
        var showAppBadgeRow = false
        var appShowBadge = true
        if (!banned && globalBadging && totalChannelCount > 0) {
            try {
                appShowBadge = nm.canShowBadge(packageName, uid)
                showAppBadgeRow = true
            } catch (e: Throwable) {
                Log.e(TAG, "canShowBadge failed for $packageName", e)
            }
        }

        // App-level bubbles preference (BubbleSummaryPreferenceController.java:40-108).
        val bubblesGlobalOn = isBubblesGloballyEnabled(userId)
        val bubblePref = try {
            nm.getBubblePreferenceForPackage(packageName, uid)
        } catch (e: Throwable) {
            Log.e(TAG, "getBubblePreferenceForPackage failed for $packageName", e)
            NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
        }
        val hasSentValidBubble = try {
            nm.hasSentValidBubble(packageName, uid)
        } catch (e: Throwable) {
            Log.e(TAG, "hasSentValidBubble failed for $packageName", e)
            false
        }
        val showAppBubblesRow = !banned && bubblesGlobalOn && (onlyDefault || hasSentValidBubble)

        // Legacy default-channel inline controls (NotificationSettings.java:293-305)
        val defaultChannelState = if (!banned && onlyDefault) {
            loadChannelDetail(packageName, uid, NotificationSettingsLogic.DEFAULT_CHANNEL_ID, null)
        } else {
            null
        }

        val additionalSettingsIntent = if (!banned) findAdditionalSettingsIntent(packageName) else null

        return AppNotificationDetailState(
            packageName = packageName,
            uid = uid,
            appLabel = appLabel,
            notificationsEnabled = enabled,
            canToggleApp = canToggleApp,
            permissionLocked = permLocked,
            onlyHasDefaultChannel = onlyDefault,
            defaultChannel = defaultChannelState,
            channelGroups = groupUis,
            hiddenChannelCount = hiddenCount,
            showAllChannels = effectiveShowAll,
            totalChannelCount = totalChannelCount,
            conversations = conversations,
            showAppBadgeRow = showAppBadgeRow,
            appShowBadge = appShowBadge,
            showAppBubblesRow = showAppBubblesRow,
            appBubbleSummary = NotificationSettingsLogic.bubbleAppSummary(bubblesGlobalOn, bubblePref),
            hasAdditionalSettingsInApp = additionalSettingsIntent != null,
            highlightChannelId = highlightChannelId,
            highlightConversationId = highlightConversationId,
        )
    }

    /** Matches NotificationBackend.setNotificationsEnabledForPackage (NotificationBackend.java:182-196). */
    fun setAppNotificationsEnabled(packageName: String, uid: Int, enabled: Boolean): Boolean {
        val nm = inm() ?: return fail("Couldn’t update app notifications", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update app notifications", detail = "app UID not found")
        return try {
            if (nm.onlyHasDefaultChannel(packageName, resolvedUid)) {
                val defaultCh = findChannel(nm, packageName, resolvedUid, NotificationSettingsLogic.DEFAULT_CHANNEL_ID, null)
                if (defaultCh != null) {
                    defaultCh.importance = if (enabled) {
                        NotificationManager.IMPORTANCE_UNSPECIFIED
                    } else {
                        NotificationManager.IMPORTANCE_NONE
                    }
                    nm.updateNotificationChannelForPackage(packageName, resolvedUid, defaultCh)
                }
            }
            nm.setNotificationsEnabledForPackage(packageName, resolvedUid, enabled)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "setNotificationsEnabledForPackage failed for $packageName enabled=$enabled", e)
            fail("Couldn’t update app notifications", e)
        }
    }

    /** Matches ChannelListPreferenceController group toggle (ChannelListPreferenceController.java:365-391). */
    fun setChannelGroupBlocked(packageName: String, uid: Int, groupId: String, blocked: Boolean): Boolean {
        val nm = inm() ?: return fail("Couldn’t update notification group", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update notification group", detail = "app UID not found")
        val group = readGroupsForPackage(nm, packageName, resolvedUid, recentBlockedOnly = false)
            .firstOrNull { it.id == groupId }
            ?: return fail("Couldn’t update notification group", detail = "group not found")
        return try {
            group.isBlocked = blocked
            nm.updateNotificationChannelGroupForPackage(packageName, resolvedUid, group)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "updateNotificationChannelGroupForPackage failed for $packageName/$groupId", e)
            fail("Couldn’t update notification group", e)
        }
    }

    /** Matches ChannelListPreferenceController channel switch (ChannelListPreferenceController.java:427-441). */
    fun setChannelEnabled(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        enabled: Boolean,
    ): Boolean {
        val nm = inm() ?: return fail("Couldn’t update notification category", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update notification category", detail = "app UID not found")
        val channel = findChannel(nm, packageName, resolvedUid, channelId, conversationId)
            ?: return fail("Couldn’t update notification category", detail = "category not found")
        val isDefault = channel.id == NotificationSettingsLogic.DEFAULT_CHANNEL_ID
        val newImportance = NotificationSettingsLogic.importanceForChannelToggle(
            enabled = enabled,
            originalImportance = channel.originalImportance,
            isDefaultChannel = isDefault,
        )
        return try {
            channel.importance = newImportance
            channel.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
            nm.updateNotificationChannelForPackage(packageName, resolvedUid, channel)
            if (isDefault && nm.onlyHasDefaultChannel(packageName, resolvedUid)) {
                nm.setNotificationsEnabledForPackage(packageName, resolvedUid, enabled)
            }
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "setChannelEnabled failed for $packageName/$channelId", e)
            fail("Couldn’t update notification category", e)
        }
    }

    fun setAppShowBadge(packageName: String, uid: Int, showBadge: Boolean): Boolean {
        val nm = inm() ?: return fail("Couldn’t update notification dot", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update notification dot", detail = "app UID not found")
        return try {
            nm.setShowBadge(packageName, resolvedUid, showBadge)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "setShowBadge failed for $packageName showBadge=$showBadge", e)
            fail("Couldn’t update notification dot", e)
        }
    }

    fun launchAdditionalAppSettings(packageName: String, channelId: String? = null): Boolean {
        val intent = findAdditionalSettingsIntent(packageName, channelId)
            ?: return fail("Couldn’t open app notification settings", detail = "no settings screen found")
        return try {
            context.startActivity(intent)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to launch additional notification settings for $packageName", e)
            fail("Couldn’t open app notification settings", e)
        }
    }

    // --- 1b. Channel / Conversation page (ChannelNotificationSettings / ConversationNotificationSettings) ---

    private fun findChannel(
        nm: INotificationManager,
        pkg: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
    ): NotificationChannel? {
        // Read via getNotificationChannelGroupsForPackage / getConversationsForPackage (authorized by
        // STATUS_BAR_SERVICE, avoiding getNotificationChannelForPackage's SYSTEM_UID-only check).
        if (!conversationId.isNullOrEmpty()) {
            val convo = readConversationsForPackage(nm, pkg, uid)
                .mapNotNull { it.notificationChannel }
                .firstOrNull { ch ->
                    ch.conversationId == conversationId &&
                        (ch.id == channelId || ch.parentChannelId == channelId)
                }
            if (convo != null) return convo
        }
        val allChannels = readGroupsForPackage(nm, pkg, uid, recentBlockedOnly = false)
            .flatMap { it.channels.orEmpty() }
        if (!conversationId.isNullOrEmpty()) {
            allChannels.firstOrNull { ch ->
                ch.conversationId == conversationId &&
                    (ch.id == channelId || ch.parentChannelId == channelId)
            }?.let { return it }
        }
        return allChannels.firstOrNull { it.id == channelId }
    }

    fun loadChannelDetail(
        packageName: String,
        requestedUid: Int,
        channelId: String,
        conversationId: String? = null,
    ): ChannelNotificationState {
        val userId = currentUserId()
        val uid = resolveUid(packageName, requestedUid)
        val pkgInfo = loadPackageInfo(packageName)
        val appLabel = loadAppLabel(packageName, pkgInfo?.applicationInfo)
        val nm = inm()
        if (nm == null || uid < 0) {
            return ChannelNotificationState(
                packageName = packageName,
                uid = uid,
                appLabel = appLabel,
                channelId = channelId,
                errorMessage = "Notification service unavailable.",
            )
        }

        val groups = readGroupsForPackage(nm, packageName, uid, recentBlockedOnly = false)
        val convos = if (!conversationId.isNullOrEmpty()) {
            readConversationsForPackage(nm, packageName, uid)
        } else {
            emptyList()
        }
        val matchedWrapper = if (!conversationId.isNullOrEmpty()) {
            convos.firstOrNull { w ->
                val ch = w.notificationChannel
                ch != null && ch.conversationId == conversationId &&
                    (ch.id == channelId || ch.parentChannelId == channelId)
            }
        } else {
            null
        }
        val channel = matchedWrapper?.notificationChannel
            ?: groups.flatMap { it.channels.orEmpty() }.firstOrNull { ch ->
                if (!conversationId.isNullOrEmpty()) {
                    ch.conversationId == conversationId &&
                        (ch.id == channelId || ch.parentChannelId == channelId)
                } else {
                    ch.id == channelId
                }
            }
            ?: groups.flatMap { it.channels.orEmpty() }.firstOrNull { it.id == channelId }

        if (channel == null) {
            Log.w(TAG, "Channel not found: pkg=$packageName channelId=$channelId convoId=$conversationId")
            return ChannelNotificationState(
                packageName = packageName,
                uid = uid,
                appLabel = appLabel,
                channelId = channelId,
                channelName = channelId,
                errorMessage = "Notification category not found.",
            )
        }

        val group = groups.firstOrNull { it.id != null && it.id == channel.group }
        val groupBlocked = group?.isBlocked == true
        val appEnabled = try {
            nm.areNotificationsEnabledForPackage(packageName, uid)
        } catch (_: Throwable) {
            true
        }
        val appBanned = !appEnabled
        val (lockedImportance, _) = readAppImportanceLocked(nm, packageName, uid, pkgInfo)
        val adminRestricted = isPermissionPolicyAdminLocked()
        val canToggle = NotificationSettingsLogic.isChannelBlockable(
            systemApp = lockedImportance,
            lockedImportance = lockedImportance,
            channelBlockable = channel.isBlockable,
            importance = channel.importance,
            adminRestricted = adminRestricted,
        ) && NotificationSettingsLogic.isChannelConfigurable(
            lockedImportance = lockedImportance,
            channelBlockable = channel.isBlockable,
            adminRestricted = adminRestricted,
        )
        val configurable = NotificationSettingsLogic.isChannelConfigurable(
            lockedImportance = lockedImportance,
            channelBlockable = channel.isBlockable,
            adminRestricted = adminRestricted,
        )

        val isDefault = channel.id == NotificationSettingsLogic.DEFAULT_CHANNEL_ID
        val isConversation = !channel.conversationId.isNullOrEmpty()
        val isDemoted = channel.isDemoted
        val globalBadging = isGlobalBadgingEnabled(userId)
        val appShowBadge = try {
            nm.canShowBadge(packageName, uid)
        } catch (e: Throwable) {
            // BadgePreferenceController shows the channel dot only when the app may show badges.
            Log.e(TAG, "canShowBadge failed for $packageName", e)
            false
        }
        val lockState = loadLockScreenNotificationsState(userId)
        val disabledFeatures = keyguardDisabledFeatures()
        val secureDisabledByAdmin =
            (disabledFeatures and DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS) != 0
        val unredactedDisabledByAdmin =
            (disabledFeatures and DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS) != 0
        val globalVis = NotificationSettingsLogic.globalLockScreenVisibility(
            showNotifications = lockState.showNotifications,
            allowPrivate = lockState.showSensitive,
        )
        val visOptions = NotificationSettingsLogic.availableChannelVisibilities(
            showNotifications = lockState.showNotifications,
            allowPrivate = lockState.showSensitive,
            secureNotificationsDisabledByAdmin = secureDisabledByAdmin,
            unredactedDisabledByAdmin = unredactedDisabledByAdmin,
        )
        val effectiveVis = NotificationSettingsLogic.effectiveChannelVisibility(
            storedVisibility = channel.lockscreenVisibility,
            globalVisibility = globalVis,
        )

        val bubblesGlobalOn = isBubblesGloballyEnabled(userId)
        val appBubblePref = try {
            nm.getBubblePreferenceForPackage(packageName, uid)
        } catch (_: Throwable) {
            NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
        }

        val controlVis = NotificationSettingsLogic.channelControlVisibility(
            appBanned = appBanned,
            groupBlocked = groupBlocked,
            importance = channel.importance,
            isDefaultChannel = isDefault,
            isConversation = isConversation,
            isDemotedConversation = isDemoted,
            hasVibrator = vibrator?.hasVibrator() == true,
            globalBadgingOn = globalBadging,
            appShowBadge = appShowBadge,
            hasNotificationLed = hasNotificationLed(),
            ledPulseOn = isLedPulseEnabled(userId),
            lockScreenSecure = lockState.lockScreenSecure,
            bubblesGloballyEnabled = bubblesGlobalOn,
            appBubblePreference = appBubblePref,
        )

        val ringtoneType = ringtoneTypeForChannel(channel)
        val soundUri = channel.sound
        val soundTitle = soundTitleForUri(soundUri)
        val convoTitle = matchedWrapper?.shortcutInfo?.label?.toString()?.takeIf { it.isNotBlank() }
            ?: channel.name?.toString()?.takeIf { it.isNotBlank() }

        return ChannelNotificationState(
            packageName = packageName,
            uid = uid,
            appLabel = appLabel,
            channelId = channel.id,
            channelName = channel.name?.toString()?.takeIf { it.isNotBlank() } ?: channel.id,
            description = channel.description?.takeIf { it.isNotBlank() },
            groupName = group?.name?.toString()?.takeIf { it.isNotBlank() },
            conversationId = channel.conversationId,
            conversationTitle = convoTitle,
            parentChannelName = matchedWrapper?.parentChannelLabel?.toString()?.takeIf { it.isNotBlank() },
            isConversation = isConversation,
            isDemotedConversation = isDemoted,
            isImportantConversation = channel.isImportantConversation,
            isDefaultChannel = isDefault,
            appBanned = appBanned,
            groupBlocked = groupBlocked,
            importance = channel.importance,
            enabled = !appBanned && NotificationSettingsLogic.isChannelEnabled(channel.importance),
            canToggle = canToggle,
            configurable = configurable,
            soundTitle = soundTitle,
            soundUri = soundUri?.toString(),
            ringtoneType = ringtoneType,
            vibrationOn = channel.shouldVibrate(),
            lightsOn = channel.shouldShowLights(),
            effectiveVisibility = effectiveVis,
            globalVisibility = globalVis,
            visibilityOptions = visOptions,
            showBadge = channel.canShowBadge(),
            bypassDnd = channel.canBypassDnd(),
            allowBubbles = channel.canBubble() && bubblesGlobalOn,
            showBubbleAppLink = isConversation && !isDemoted && bubblesGlobalOn,
            visibility = controlVis,
        )
    }

    private fun updateChannel(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        mutate: (NotificationChannel) -> Unit,
    ): Boolean {
        val nm = inm() ?: return fail("Couldn’t update notification category", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update notification category", detail = "app UID not found")
        val channel = findChannel(nm, packageName, resolvedUid, channelId, conversationId)
            ?: return fail("Couldn’t update notification category", detail = "category not found")
        return try {
            mutate(channel)
            nm.updateNotificationChannelForPackage(packageName, resolvedUid, channel)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "updateNotificationChannelForPackage failed for $packageName/$channelId", e)
            fail("Couldn’t update notification category", e)
        }
    }

    /** Matches ImportancePreferenceController.java:75-97. */
    fun setChannelAlertMode(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        mode: NotificationSettingsLogic.ChannelAlertMode,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        val prev = ch.importance
        val next = NotificationSettingsLogic.importanceForAlertMode(mode)
        val hasValidSound = ch.sound != null && ch.sound != Uri.EMPTY
        if (NotificationSettingsLogic.shouldRestoreDefaultSound(prev, next, hasValidSound)) {
            ch.setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                ch.audioAttributes,
            )
            ch.lockFields(NotificationChannel.USER_LOCKED_SOUND)
        }
        ch.importance = next
        ch.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
    }

    /** Matches HighImportancePreferenceController.java:70-82. */
    fun setChannelPopOnScreen(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        popOnScreen: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.importance = NotificationSettingsLogic.importanceForPopOnScreen(popOnScreen)
        ch.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
    }

    /** Matches MinImportancePreferenceController.java:70-82. */
    fun setChannelMinimized(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        minimized: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.importance = NotificationSettingsLogic.importanceForMinimized(minimized)
        ch.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
    }

    /** Matches AllowSoundPreferenceController.java:74-89 (legacy default channel). */
    fun setDefaultChannelAllowSound(packageName: String, uid: Int, allowSound: Boolean): Boolean =
        updateChannel(packageName, uid, NotificationSettingsLogic.DEFAULT_CHANNEL_ID, null) { ch ->
            ch.importance = NotificationSettingsLogic.importanceForAllowSound(allowSound)
            ch.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
        }

    /** Matches SoundPreferenceController.java:113-139. */
    fun setChannelSound(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        uri: Uri?,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.setSound(uri, ch.audioAttributes)
        ch.lockFields(NotificationChannel.USER_LOCKED_SOUND)
    }

    /** Matches VibrationPreferenceController.java:66-78. */
    fun setChannelVibration(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        vibrate: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.enableVibration(vibrate)
        ch.lockFields(NotificationChannel.USER_LOCKED_VIBRATION)
    }

    /** Matches LightsPreferenceController.java:66-78. */
    fun setChannelLights(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        lights: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.enableLights(lights)
        ch.lockFields(NotificationChannel.USER_LOCKED_LIGHTS)
    }

    /** Matches VisibilityPreferenceController.java:124-134. */
    fun setChannelLockScreenVisibility(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        chosenVisibility: Int,
        globalVisibility: Int,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        val stored = NotificationSettingsLogic.storedChannelVisibility(chosenVisibility, globalVisibility)
        ch.lockscreenVisibility = stored
        ch.lockFields(NotificationChannel.USER_LOCKED_VISIBILITY)
    }

    /** Matches BadgePreferenceController.java:96-102. */
    fun setChannelShowBadge(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        showBadge: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.setShowBadge(showBadge)
        ch.lockFields(NotificationChannel.USER_LOCKED_SHOW_BADGE)
    }

    /** Matches DndPreferenceController.java:63-75. */
    fun setChannelBypassDnd(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String?,
        bypass: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.setBypassDnd(bypass)
        ch.lockFields(NotificationChannel.USER_LOCKED_PRIORITY)
    }

    /** Matches ConversationPriorityPreferenceController.java:76-93. */
    fun setConversationPriority(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String,
        mode: NotificationSettingsLogic.ConversationPriorityMode,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        val transition = NotificationSettingsLogic.conversationPriorityTransition(
            targetMode = mode,
            originalImportance = ch.originalImportance,
            wasPriority = ch.isImportantConversation,
        )
        ch.importance = transition.importance
        ch.setImportantConversation(transition.isImportantConversation)
        transition.allowBubblesOverride?.let { ch.setAllowBubbles(it) }
        ch.lockFields(NotificationChannel.USER_LOCKED_IMPORTANCE)
    }

    /** Matches BubblePreferenceController.java:104-113 (conversation page). */
    fun setConversationAllowBubbles(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String,
        allow: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.setAllowBubbles(allow)
        ch.lockFields(NotificationChannel.USER_LOCKED_ALLOW_BUBBLE)
    }

    /** Matches ConversationDemotePreferenceController & ConversationPromotePreferenceController. */
    fun setConversationDemoted(
        packageName: String,
        uid: Int,
        channelId: String,
        conversationId: String,
        demoted: Boolean,
    ): Boolean = updateChannel(packageName, uid, channelId, conversationId) { ch ->
        ch.setDemoted(demoted)
        if (!demoted) {
            ch.setBypassDnd(false)
        }
    }

    /** Builds the AOSP ringtone picker intent (RingtonePreference.java:172-187). */
    fun createSoundPickerIntent(state: ChannelNotificationState): Intent {
        val existingUri = state.soundUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(state.ringtoneType),
            )
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, state.ringtoneType)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, state.channelName)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_AUDIO_ATTRIBUTES_FLAGS,
                AudioAttributes.FLAG_BYPASS_INTERRUPTION_POLICY,
            )
        }
    }

    private fun ringtoneTypeForChannel(channel: NotificationChannel): Int {
        val usage = channel.audioAttributes?.usage ?: AudioAttributes.USAGE_NOTIFICATION
        return when (usage) {
            AudioAttributes.USAGE_ALARM -> RingtoneManager.TYPE_ALARM
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> RingtoneManager.TYPE_RINGTONE
            else -> RingtoneManager.TYPE_NOTIFICATION
        }
    }

    private fun soundTitleForUri(uri: Uri?): String {
        if (uri == null || uri == Uri.EMPTY) return "None"
        if (RingtoneManager.isDefault(uri)) return "Default notification sound"
        if (uri.scheme == "android.resource") return "App-provided sound"
        return try {
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() }
                ?: "Default notification sound"
        } catch (_: Throwable) {
            "Default notification sound"
        }
    }

    // --- 2. Notification history (NotificationHistoryActivity / HistoryLoader) ---

    fun isNotificationHistoryEnabled(userId: Int = currentUserId()): Boolean =
        Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.NOTIFICATION_HISTORY_ENABLED,
            0,
            userId,
        ) == 1

    fun setNotificationHistoryEnabled(enabled: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.NOTIFICATION_HISTORY_ENABLED,
            if (enabled) 1 else 0,
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t change Notification history", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setNotificationHistoryEnabled($enabled) failed", e)
        fail("Couldn’t change Notification history", e)
    }

    fun loadNotificationHistory(
        snoozedSbns: List<StatusBarNotification> = emptyList(),
        liveDismissedSbns: List<StatusBarNotification> = emptyList(),
    ): NotificationHistoryState {
        val userId = currentUserId()
        val enabled = isNotificationHistoryEnabled(userId)
        if (!enabled) {
            return NotificationHistoryState(enabled = false)
        }
        val nm = inm()
        if (nm == null) {
            return NotificationHistoryState(
                enabled = true,
                accessError = "Notification service unavailable.",
            )
        }

        val nowMs = nowMsProvider()
        val redacted = isDeviceLockSecure(userId) &&
            Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
                1,
                userId,
            ) == 0

        val snoozedItems = snoozedSbns
            .filter { !isGroupSummarySbn(it) }
            .sortedByDescending { it.postTime }
            .map { sbn -> sbnToHistoryItem(sbn, nowMs, redacted, isSnoozed = true) }

        // NMS lets STATUS_BAR_SERVICE holders read history (patches/frameworks/base 0090);
        // a real failure is reported below with its cause.
        var accessError: String? = null

        val historicalDismissed = try {
            nm.getHistoricalNotificationsWithAttribution(
                context.packageName,
                context.attributionTag,
                MAX_RECENT_DISMISS_ITEMS,
                false,
            )?.toList().orEmpty()
        } catch (e: Throwable) {
            Log.e(TAG, "getHistoricalNotificationsWithAttribution failed", e)
            if (accessError == null) accessError = "Could not load recently dismissed notifications: ${e.message}"
            emptyList()
        }

        val combinedDismissed = (liveDismissedSbns + historicalDismissed)
            .filter { !isGroupSummarySbn(it) }
            .distinctBy { "${it.packageName}|${it.id}|${it.postTime}" }
            .sortedByDescending { it.postTime }
            .take(MAX_RECENT_DISMISS_ITEMS)
            .map { sbn -> sbnToHistoryItem(sbn, nowMs, redacted, isSnoozed = false) }

        val groupsByApp = try {
            val history: NotificationHistory? = nm.getNotificationHistory(
                context.packageName,
                context.attributionTag,
            )
            groupHistoricalNotifications(history, nowMs, redacted)
        } catch (e: Throwable) {
            Log.e(TAG, "getNotificationHistory failed", e)
            if (accessError == null) accessError = "Could not load 24-hour history: ${e.message}"
            emptyList()
        }

        return NotificationHistoryState(
            enabled = true,
            snoozed = snoozedItems,
            recentlyDismissed = combinedDismissed,
            last24HoursByApp = groupsByApp,
            accessError = accessError,
        )
    }

    fun deleteHistoryItem(packageName: String, uid: Int, postedTimeMs: Long): Boolean {
        val nm = inm() ?: return false
        return try {
            nm.deleteNotificationHistoryItem(packageName, uid, postedTimeMs)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "deleteNotificationHistoryItem failed for $packageName", e)
            false
        }
    }

    private fun isGroupSummarySbn(sbn: StatusBarNotification): Boolean =
        sbn.isGroup && sbn.notification != null &&
            (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0

    private fun sbnToHistoryItem(
        sbn: StatusBarNotification,
        nowMs: Long,
        redacted: Boolean,
        isSnoozed: Boolean,
    ): NotificationHistoryItemUi {
        val n = sbn.notification
        val extras = n?.extras
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val rawText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val appLabel = loadAppLabel(sbn.packageName)
        return NotificationHistoryItemUi(
            key = "${sbn.key}:${sbn.postTime}",
            packageName = sbn.packageName,
            uid = sbn.uid,
            appLabel = appLabel,
            title = if (redacted) appLabel else rawTitle.ifBlank { appLabel },
            text = if (redacted) "Sensitive notification content hidden" else rawText,
            postedTimeMs = sbn.postTime,
            relativeTime = NotificationSettingsLogic.formatRelativeTime(sbn.postTime, nowMs),
            channelId = n?.channelId,
            conversationId = n?.shortcutId,
            redacted = redacted,
            isSnoozed = isSnoozed,
            isDismissed = !isSnoozed,
            canDelete = false,
        )
    }

    /** Groups NotificationHistory by pkg|uid, descending by newest item (HistoryLoader.java:55-66). */
    private fun groupHistoricalNotifications(
        history: NotificationHistory?,
        nowMs: Long,
        redacted: Boolean,
    ): List<NotificationHistoryAppGroupUi> {
        if (history == null) return emptyList()
        val byKey = LinkedHashMap<String, MutableList<NotificationHistory.HistoricalNotification>>()
        while (history.hasNextNotification()) {
            val hn = history.nextNotification ?: continue
            val key = "${hn.`package`}|${hn.uid}"
            byKey.getOrPut(key) { mutableListOf() }.add(hn)
        }
        return byKey.values
            .map { list ->
                val sorted = list.sortedByDescending { it.postedTimeMs }
                val first = sorted.first()
                val appLabel = loadAppLabel(first.`package`)
                NotificationHistoryAppGroupUi(
                    packageName = first.`package`,
                    uid = first.uid,
                    appLabel = appLabel,
                    items = sorted.map { hn ->
                        NotificationHistoryItemUi(
                            key = "${hn.`package`}|${hn.uid}|${hn.postedTimeMs}",
                            packageName = hn.`package`,
                            uid = hn.uid,
                            appLabel = appLabel,
                            title = if (redacted) {
                                appLabel
                            } else {
                                hn.title?.takeIf { it.isNotBlank() } ?: appLabel
                            },
                            text = if (redacted) {
                                "Sensitive notification content hidden"
                            } else {
                                hn.text.orEmpty()
                            },
                            postedTimeMs = hn.postedTimeMs,
                            relativeTime = NotificationSettingsLogic.formatRelativeTime(hn.postedTimeMs, nowMs),
                            channelId = hn.channelId,
                            conversationId = hn.conversationId,
                            redacted = redacted,
                            isSnoozed = false,
                            isDismissed = false,
                            canDelete = false,
                        )
                    },
                )
            }
            .sortedByDescending { it.items.firstOrNull()?.postedTimeMs ?: 0L }
    }

    // --- 3. Conversations (ConversationListSettings) ---

    fun loadConversationsState(): ConversationsState {
        val nm = inm() ?: return ConversationsState(errorMessage = "Notification service unavailable.")
        val collator = Collator.getInstance()
        val allWrappers = try {
            @Suppress("UNCHECKED_CAST")
            (nm.getConversations(false) as? ParceledListSlice<ConversationChannelWrapper>)
                ?.list.orEmpty()
                .filter { it.notificationChannel != null && !it.notificationChannel.isDemoted }
        } catch (e: Throwable) {
            Log.e(TAG, "getConversations(false) failed", e)
            return ConversationsState(errorMessage = "Could not load conversations: ${e.message}")
        }

        val sortWrapper = Comparator<ConversationChannelWrapper> { a, b ->
            val aHas = a.shortcutInfo != null
            val bHas = b.shortcutInfo != null
            if (aHas != bHas) return@Comparator if (aHas) -1 else 1
            val aLabel = a.shortcutInfo?.label?.toString() ?: a.notificationChannel.id
            val bLabel = b.shortcutInfo?.label?.toString() ?: b.notificationChannel.id
            collator.compare(aLabel, bLabel)
        }

        val priority = allWrappers
            .filter { it.notificationChannel.isImportantConversation }
            .sortedWith(sortWrapper)
            .map { w -> wrapperToConversationUi(w, loadAppLabel(w.pkg)) }

        val modified = allWrappers
            .filter { !it.notificationChannel.isImportantConversation }
            .sortedWith(sortWrapper)
            .map { w -> wrapperToConversationUi(w, loadAppLabel(w.pkg)) }

        val recent = loadRecentConversations(collator)

        return ConversationsState(
            priority = priority,
            modified = modified,
            recent = recent,
            canClearRecent = recent.any { it.canRemoveRecent },
        )
    }

    private fun loadRecentConversations(collator: Collator): List<ConversationEntryUi> {
        val pmService = people() ?: return emptyList()
        return try {
            @Suppress("UNCHECKED_CAST")
            val raw = (pmService.recentConversations as? ParceledListSlice<ConversationChannel>)
                ?.list.orEmpty()
            raw.filter { convo ->
                val ch = convo.notificationChannel
                val grp = convo.notificationChannelGroup
                ch != null &&
                    ch.importance != NotificationManager.IMPORTANCE_NONE &&
                    (grp == null || !grp.isBlocked) &&
                    convo.shortcutInfo != null
            }
                .sortedWith { a, b ->
                    val aLabel = a.shortcutInfo?.label?.toString() ?: a.notificationChannel.id
                    val bLabel = b.shortcutInfo?.label?.toString() ?: b.notificationChannel.id
                    collator.compare(aLabel, bLabel)
                }
                .map { convo ->
                    val si = convo.shortcutInfo!!
                    val pkg = si.`package`
                    val appLabel = loadAppLabel(pkg)
                    val ch = convo.notificationChannel
                    val grpName = convo.notificationChannelGroup?.name?.toString()
                    val sub = buildString {
                        append(appLabel)
                        if (!grpName.isNullOrBlank()) {
                            append(" · ").append(grpName)
                        } else if (!ch.name.isNullOrBlank()) {
                            append(" · ").append(ch.name)
                        }
                    }
                    ConversationEntryUi(
                        packageName = pkg,
                        uid = convo.uid,
                        appLabel = appLabel,
                        channelId = ch.id,
                        parentChannelId = ch.parentChannelId ?: ch.id,
                        conversationId = si.id,
                        title = si.label?.toString()?.takeIf { it.isNotBlank() } ?: si.id,
                        subtitle = sub,
                        isPriority = ch.isImportantConversation,
                        isRecent = true,
                        canRemoveRecent = !convo.hasActiveNotifications(),
                        isBubble = ch.canBubble(),
                    )
                }
        } catch (e: Throwable) {
            Log.e(TAG, "IPeopleManager.getRecentConversations failed", e)
            emptyList()
        }
    }

    /** Matches RecentConversationsPreferenceController.java:192-199. */
    fun materializeRecentConversationChannel(entry: ConversationEntryUi): Boolean {
        val nm = inm() ?: return fail("Couldn’t open conversation", detail = "notification service unavailable")
        val parent = findChannel(nm, entry.packageName, entry.uid, entry.parentChannelId, null)
            ?: return fail("Couldn’t open conversation", detail = "parent category not found")
        return try {
            nm.createConversationNotificationChannelForPackage(
                entry.packageName,
                entry.uid,
                parent,
                entry.conversationId,
            )
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "createConversationNotificationChannelForPackage failed for ${entry.packageName}", e)
            fail("Couldn’t open conversation", e)
        }
    }

    fun removeRecentConversation(entry: ConversationEntryUi): Boolean {
        val pmService = people() ?: return fail("Couldn’t remove conversation", detail = "people service unavailable")
        return try {
            pmService.removeRecentConversation(
                entry.packageName,
                UserHandle.getUserId(entry.uid),
                entry.conversationId,
            )
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "removeRecentConversation failed for ${entry.packageName}/${entry.conversationId}", e)
            fail("Couldn’t remove conversation", e)
        }
    }

    fun removeAllRecentConversations(): Boolean {
        val pmService = people() ?: return fail("Couldn’t clear conversations", detail = "people service unavailable")
        return try {
            pmService.removeAllRecentConversations()
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "removeAllRecentConversations failed", e)
            fail("Couldn’t clear conversations", e)
        }
    }

    private fun wrapperToConversationUi(
        w: ConversationChannelWrapper,
        appLabel: String,
    ): ConversationEntryUi {
        val ch = w.notificationChannel
        val title = w.shortcutInfo?.label?.toString()?.takeIf { it.isNotBlank() }
            ?: ch.name?.toString()?.takeIf { it.isNotBlank() }
            ?: ch.id
        val parentName = w.parentChannelLabel?.toString()?.takeIf { it.isNotBlank() }
        val groupName = w.groupLabel?.toString()?.takeIf { it.isNotBlank() }
        val subtitle = listOfNotNull(appLabel, groupName, parentName)
            .distinct()
            .joinToString(" · ")
        return ConversationEntryUi(
            packageName = w.pkg,
            uid = w.uid,
            appLabel = appLabel,
            channelId = ch.id,
            parentChannelId = ch.parentChannelId ?: ch.id,
            conversationId = ch.conversationId.orEmpty(),
            title = title,
            subtitle = subtitle,
            isPriority = ch.isImportantConversation,
            isRecent = false,
            canRemoveRecent = false,
            isBubble = ch.canBubble(),
        )
    }

    // --- 4. Bubbles (BubbleNotificationSettings + AppBubbleNotificationSettings) ---

    fun loadBubblesState(): BubblesState {
        val userId = currentUserId()
        val supported = isBubblesSupported()
        val globalOn = isBubblesGloballyEnabled(userId)
        val nm = inm()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (supported && nm != null) {
            try {
                pm.queryIntentActivities(launcherIntent, 0)
                    .mapNotNull { ri ->
                        val ai = ri.activityInfo ?: return@mapNotNull null
                        val pkg = ai.packageName ?: return@mapNotNull null
                        val uid = ai.applicationInfo?.uid ?: resolveUid(pkg)
                        if (uid < 0) return@mapNotNull null
                        val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                        val pref = try {
                            nm.getBubblePreferenceForPackage(pkg, uid)
                        } catch (_: Throwable) {
                            NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
                        }
                        BubbleAppItemUi(
                            packageName = pkg,
                            uid = uid,
                            label = label,
                            preference = pref,
                            summary = NotificationSettingsLogic.bubbleAppSummary(globalOn, pref),
                        )
                    }
                    .distinctBy { it.packageName }
                    .sortedWith(
                        compareByDescending<BubbleAppItemUi> {
                            it.preference != NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
                        }.thenBy { it.label.lowercase() },
                    )
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to load per-app bubbles list", e)
                emptyList()
            }
        } else {
            emptyList()
        }
        return BubblesState(
            supported = supported,
            globallyEnabled = globalOn,
            apps = apps,
        )
    }

    fun loadAppBubblesState(packageName: String, requestedUid: Int): AppBubblesState {
        val userId = currentUserId()
        val uid = resolveUid(packageName, requestedUid)
        val appLabel = loadAppLabel(packageName)
        val globalOn = isBubblesGloballyEnabled(userId)
        val nm = inm() ?: return AppBubblesState(
            packageName = packageName,
            uid = uid,
            appLabel = appLabel,
            globallyEnabled = globalOn,
        )
        val pref = try {
            nm.getBubblePreferenceForPackage(packageName, uid)
        } catch (e: Throwable) {
            Log.e(TAG, "getBubblePreferenceForPackage failed for $packageName", e)
            NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE
        }
        val convos = readConversationsForPackage(nm, packageName, uid)
            .filter { it.notificationChannel != null && !it.notificationChannel.isDemoted }
        val inInvalidMsg = try {
            nm.isInInvalidMsgState(packageName, uid)
        } catch (_: Throwable) {
            false
        }
        // Matches BubblePreferenceController.java:88-96
        val showSelected = !(inInvalidMsg && convos.isEmpty())
        // Matches AppBubbleListPreferenceController.java:81-145
        val exceptions = when (pref) {
            NotificationSettingsLogic.BUBBLE_PREFERENCE_SELECTED ->
                convos.filter { it.notificationChannel.canBubble() }
            NotificationSettingsLogic.BUBBLE_PREFERENCE_ALL ->
                convos.filter { it.notificationChannel.allowBubbles == NotificationSettingsLogic.ALLOW_BUBBLE_OFF }
            else -> emptyList()
        }.map { wrapperToConversationUi(it, appLabel) }

        return AppBubblesState(
            packageName = packageName,
            uid = uid,
            appLabel = appLabel,
            globallyEnabled = globalOn,
            preference = pref,
            showSelectedOption = showSelected,
            exceptionConversations = exceptions,
        )
    }

    /** Matches BubblePreferenceController.java:119-125, 165-173. */
    fun setAppBubblePreference(packageName: String, uid: Int, preference: Int): Boolean {
        val nm = inm() ?: return fail("Couldn’t update app bubbles", detail = "notification service unavailable")
        val resolvedUid = resolveUid(packageName, uid)
        if (resolvedUid < 0) return fail("Couldn’t update app bubbles", detail = "app UID not found")
        return try {
            if (!isBubblesGloballyEnabled() && preference != NotificationSettingsLogic.BUBBLE_PREFERENCE_NONE) {
                setBubblesGloballyEnabled(true)
            }
            nm.setBubblesAllowed(packageName, resolvedUid, preference)
            succeed()
        } catch (e: Throwable) {
            Log.e(TAG, "setBubblesAllowed failed for $packageName pref=$preference", e)
            fail("Couldn’t update app bubbles", e)
        }
    }

    /** Matches AppBubbleListPreferenceController.java:135-145: resets per-conversation bubble override. */
    fun resetConversationBubbleOverride(entry: ConversationEntryUi): Boolean =
        updateChannel(entry.packageName, entry.uid, entry.channelId, entry.conversationId) { ch ->
            ch.setAllowBubbles(NotificationChannel.DEFAULT_ALLOW_BUBBLE)
        }

    // --- 5. Notifications on lock screen (LockScreenNotificationsPreferencePageFragment) ---

    fun loadLockScreenNotificationsState(userId: Int = currentUserId()): LockScreenNotificationsState {
        val disabledFeatures = keyguardDisabledFeatures()
        val secureDisabledByAdmin =
            (disabledFeatures and DevicePolicyManager.KEYGUARD_DISABLE_SECURE_NOTIFICATIONS) != 0
        val unredactedDisabledByAdmin =
            (disabledFeatures and DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS) != 0
        val lockSecure = isDeviceLockSecure(userId)

        val showNotifications = if (secureDisabledByAdmin) {
            false
        } else {
            Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
                1,
                userId,
            ) != 0
        }
        val showSilent = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_SHOW_SILENT_NOTIFICATIONS,
            0,
            userId,
        ) != 0
        val sensitiveAdminRestricted = secureDisabledByAdmin || unredactedDisabledByAdmin
        val showSensitive = when {
            sensitiveAdminRestricted -> false
            !lockSecure -> true
            else -> Settings.Secure.getIntForUser(
                cr,
                Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
                1,
                userId,
            ) != 0
        }
        val onlyUnseenRaw = Settings.Secure.getIntForUser(
            cr,
            "lock_screen_show_only_unseen_notifications",
            NotificationSettingsLogic.ONLY_UNSEEN_UNSET,
            userId,
        )
        val showSeen = NotificationSettingsLogic.showSeenFromOnlyUnseenSetting(onlyUnseenRaw)
        return LockScreenNotificationsState(
            showNotifications = showNotifications,
            canToggleShowNotifications = !secureDisabledByAdmin,
            showSilent = showSilent,
            showSensitive = showSensitive,
            canToggleShowSensitive = lockSecure && !sensitiveAdminRestricted,
            lockScreenSecure = lockSecure,
            sensitiveRestrictedByAdmin = sensitiveAdminRestricted,
            showSeenNotifications = showSeen,
            showSeenRowVisible = onlyUnseenRaw != NotificationSettingsLogic.ONLY_UNSEEN_UNSET,
        )
    }

    fun setLockScreenShowNotifications(enabled: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_SHOW_NOTIFICATIONS,
            if (enabled) 1 else 0,
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t update lock screen notifications", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setLockScreenShowNotifications($enabled) failed", e)
        fail("Couldn’t update lock screen notifications", e)
    }

    fun setLockScreenShowSilent(enabled: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_SHOW_SILENT_NOTIFICATIONS,
            if (enabled) 1 else 0,
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t update silent notifications setting", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setLockScreenShowSilent($enabled) failed", e)
        fail("Couldn’t update silent notifications setting", e)
    }

    fun setLockScreenShowSensitive(enabled: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS,
            if (enabled) 1 else 0,
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t update sensitive notifications setting", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setLockScreenShowSensitive($enabled) failed", e)
        fail("Couldn’t update sensitive notifications setting", e)
    }

    fun setLockScreenShowSeen(showSeen: Boolean): Boolean = try {
        val ok = Settings.Secure.putIntForUser(
            cr,
            "lock_screen_show_only_unseen_notifications",
            NotificationSettingsLogic.onlyUnseenSettingFromShowSeen(showSeen),
            currentUserId(),
        )
        if (ok) succeed() else fail("Couldn’t update seen notifications setting", detail = "rejected by system")
    } catch (e: Throwable) {
        Log.e(TAG, "setLockScreenShowSeen($showSeen) failed", e)
        fail("Couldn’t update seen notifications setting", e)
    }

    /**
     * Inline privileged NotificationListenerService registered while the Notification History page
     * is visible, matching `NotificationHistoryActivity.mListener` (lines 272-277, 376-449).
     */
    fun registerHistoryListener(
        onChanged: (snoozed: List<StatusBarNotification>, liveDismissed: List<StatusBarNotification>) -> Unit,
    ): HistoryListenerHandle? {
        val snoozed = mutableListOf<StatusBarNotification>()
        val dismissed = mutableListOf<StatusBarNotification>()
        val listener = object : NotificationListenerService() {
            override fun onListenerConnected() {
                try {
                    snoozed.clear()
                    snoozed.addAll(getSnoozedNotifications().orEmpty())
                    onChanged(snoozed.toList(), dismissed.toList())
                } catch (e: Throwable) {
                    Log.e(TAG, "HistoryListener.onListenerConnected failed", e)
                }
            }

            override fun onNotificationRemoved(
                sbn: StatusBarNotification?,
                rankingMap: RankingMap?,
                reason: Int,
            ) {
                if (sbn == null) return
                if (reason == REASON_SNOOZED) {
                    snoozed.add(0, sbn)
                } else {
                    dismissed.add(0, sbn)
                }
                onChanged(snoozed.toList(), dismissed.toList())
            }
        }
        return try {
            listener.registerAsSystemService(
                context,
                ComponentName(context.packageName, SettingsActivity::class.java.name),
                currentUserId(),
            )
            HistoryListenerHandle(listener)
        } catch (e: Throwable) {
            Log.e(TAG, "NotificationListenerService.registerAsSystemService failed", e)
            null
        }
    }

    class HistoryListenerHandle(private val listener: NotificationListenerService) {
        fun unregister() {
            try {
                listener.unregisterAsSystemService()
            } catch (e: Throwable) {
                Log.w(TAG, "unregisterAsSystemService failed: ${e.message}")
            }
        }
    }

    companion object {
        private const val TAG = "VibeNotifBackend"
        private const val MAX_RECENT_DISMISS_ITEMS = 50
    }
}
