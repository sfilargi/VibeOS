/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.ActivityManager
import android.app.AutomaticZenRule
import android.app.INotificationManager
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ServiceManager
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.ZenModeConfig
import android.util.Log

/**
 * Injectable platform bridge for Do Not Disturb / Modes operations so production code calls
 * AOSP 17 `NotificationManager` / `INotificationManager` / `Settings.Secure` directly while
 * Robolectric behavior tests can inject fakes (including throwing `SecurityException`).
 */
interface DndPlatformBridge {
    fun getZenMode(): Int
    fun getZenModeConfig(): ZenModeConfig?
    fun setZenMode(mode: Int, conditionId: Uri?, reason: String)
    fun getNotificationPolicy(): NotificationManager.Policy?
    fun setNotificationPolicy(policy: NotificationManager.Policy)
    fun getAutomaticZenRules(): Map<String, AutomaticZenRule>
    fun getAutomaticZenRule(id: String): AutomaticZenRule?
    fun addAutomaticZenRule(rule: AutomaticZenRule): String?
    fun updateAutomaticZenRule(id: String, rule: AutomaticZenRule): Boolean
    fun removeAutomaticZenRule(id: String): Boolean
    fun getZenDuration(userId: Int): Int
    fun setZenDuration(userId: Int, minutes: Int): Boolean
    fun getChannelGroupsForPackage(pkg: String, uid: Int): List<NotificationChannelGroup>
    fun areNotificationsEnabledForPackage(pkg: String, uid: Int): Boolean
    fun updateChannelForPackage(pkg: String, uid: Int, channel: NotificationChannel)
}

/**
 * Default production bridge backed by AOSP 17 `NotificationManager` (routed to
 * `ContextualModeManagerService` under `refactor_modes_code=true`), `INotificationManager`,
 * and `Settings.Secure.ZEN_DURATION`.
 *
 * References:
 * - `frameworks/base/packages/SettingsLib/src/com/android/settingslib/notification/modes/ZenModesBackend.java:53-221`
 * - `packages/apps/Settings/src/com/android/settings/notification/modes/ZenModeButtonPreferenceController.java:65-86`
 * - `packages/apps/Settings/src/com/android/settings/notification/modes/ManualDurationHelper.java:43-77`
 * - `packages/apps/Settings/src/com/android/settings/notification/modes/AppChannelsBypassingDndPreferenceController.java:78-235`
 */
class AndroidDndPlatformBridge(
    private val context: Context,
    private val nmProvider: () -> NotificationManager? = {
        context.getSystemService(NotificationManager::class.java)
    },
    private val inmProvider: () -> INotificationManager? = {
        ServiceManager.getService(Context.NOTIFICATION_SERVICE)?.let {
            INotificationManager.Stub.asInterface(it)
        }
    },
) : DndPlatformBridge {
    private val cr = context.contentResolver

    private fun requireNm(): NotificationManager =
        nmProvider() ?: throw IllegalStateException("NotificationManager unavailable")

    private fun requireInm(): INotificationManager =
        inmProvider() ?: throw IllegalStateException("INotificationManager unavailable")

    override fun getZenMode(): Int =
        nmProvider()?.zenMode ?: Settings.Global.getInt(cr, "zen_mode", Settings.Global.ZEN_MODE_OFF)

    override fun getZenModeConfig(): ZenModeConfig? = nmProvider()?.zenModeConfig

    override fun setZenMode(mode: Int, conditionId: Uri?, reason: String) {
        requireNm().setZenMode(mode, conditionId, reason, /* fromUser= */ true)
    }

    override fun getNotificationPolicy(): NotificationManager.Policy? =
        nmProvider()?.notificationPolicy

    override fun setNotificationPolicy(policy: NotificationManager.Policy) {
        requireNm().setNotificationPolicy(policy, /* fromUser= */ true)
    }

    override fun getAutomaticZenRules(): Map<String, AutomaticZenRule> =
        nmProvider()?.automaticZenRules.orEmpty()

    override fun getAutomaticZenRule(id: String): AutomaticZenRule? =
        nmProvider()?.getAutomaticZenRule(id)

    override fun addAutomaticZenRule(rule: AutomaticZenRule): String? =
        requireNm().addAutomaticZenRule(rule, /* fromUser= */ true)

    override fun updateAutomaticZenRule(id: String, rule: AutomaticZenRule): Boolean =
        requireNm().updateAutomaticZenRule(id, rule, /* fromUser= */ true)

    override fun removeAutomaticZenRule(id: String): Boolean =
        requireNm().removeAutomaticZenRule(id, /* fromUser= */ true)

    override fun getZenDuration(userId: Int): Int =
        Settings.Secure.getIntForUser(cr, Settings.Secure.ZEN_DURATION, DndSettingsLogic.DURATION_FOREVER, userId)

    override fun setZenDuration(userId: Int, minutes: Int): Boolean =
        Settings.Secure.putIntForUser(cr, Settings.Secure.ZEN_DURATION, minutes, userId)

    override fun getChannelGroupsForPackage(pkg: String, uid: Int): List<NotificationChannelGroup> =
        inmProvider()?.getNotificationChannelGroupsForPackage(pkg, uid, false)
            ?.list
            .orEmpty()
            .filterIsInstance<NotificationChannelGroup>()

    override fun areNotificationsEnabledForPackage(pkg: String, uid: Int): Boolean =
        inmProvider()?.areNotificationsEnabledForPackage(pkg, uid) ?: true

    override fun updateChannelForPackage(pkg: String, uid: Int, channel: NotificationChannel) {
        requireInm().updateNotificationChannelForPackage(pkg, uid, channel)
    }
}

/**
 * Platform Do Not Disturb / Modes repository for VibeOS v5 Settings.
 *
 * Uses `NotificationManager` (`STATUS_BAR_SERVICE` + `MANAGE_NOTIFICATIONS`) for manual DND,
 * `NotificationManager.Policy`, and `AutomaticZenRule` schedules, and
 * `INotificationManager.getNotificationChannelGroupsForPackage` (which accepts
 * `STATUS_BAR_SERVICE`, whereas `INotificationManager.getPackagesBypassingDnd` requires
 * `SYSTEM_UID` in `NotificationManagerService.java:6028-6052`) for per-app DND bypass channels.
 */
class DndBackendRepository(
    private val context: Context,
    private val bridge: DndPlatformBridge = AndroidDndPlatformBridge(context),
) {
    private val pm = context.packageManager

    private fun currentUserId(): Int = try {
        ActivityManager.getCurrentUser()
    } catch (_: Throwable) {
        UserHandle.myUserId()
    }

    private fun hasNotificationLed(): Boolean = try {
        context.resources.getBoolean(com.android.internal.R.bool.config_intrusiveNotificationLed)
    } catch (_: Throwable) {
        false
    }

    private fun repeatCallersThresholdMinutes(): Int = try {
        context.resources.getInteger(com.android.internal.R.integer.config_zen_repeat_callers_threshold)
    } catch (_: Throwable) {
        15
    }

    fun isDndOn(): Boolean {
        val config = try {
            bridge.getZenModeConfig()
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read ZenModeConfig", e)
            null
        }
        if (config != null) {
            return config.isManualActive || config.automaticRules.values.any { it.isActive }
        }
        return try {
            bridge.getZenMode() != Settings.Global.ZEN_MODE_OFF
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read zen mode", e)
            false
        }
    }

    /**
     * Toggles manual Do Not Disturb, honoring `Settings.Secure.ZEN_DURATION` when turning on,
     * matching `ZenModeButtonPreferenceController.java:65-86` & `ZenModesBackend.java:165-196`.
     */
    fun setDndEnabled(enabled: Boolean): SettingsActionResult {
        val userId = currentUserId()
        return try {
            if (enabled) {
                val durationMin = try {
                    bridge.getZenDuration(userId)
                } catch (_: Throwable) {
                    DndSettingsLogic.DURATION_FOREVER
                }
                val conditionId = if (durationMin > 0) {
                    ZenModeConfig.toTimeCondition(context, durationMin, userId, true)?.id
                } else {
                    null
                }
                bridge.setZenMode(
                    Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS,
                    conditionId,
                    TAG,
                )
            } else {
                bridge.setZenMode(Settings.Global.ZEN_MODE_OFF, null, TAG)
            }
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "NotificationManager.setZenMode failed for enabled=$enabled", e)
            SettingsActionResult.failed("Couldn’t change Do Not Disturb", e)
        }
    }

    fun loadPolicyState(): DndPolicyState {
        val userId = currentUserId()
        val hasLed = hasNotificationLed()
        val threshold = repeatCallersThresholdMinutes()
        val dndOn = isDndOn()
        val duration = try {
            bridge.getZenDuration(userId)
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read ZEN_DURATION", e)
            DndSettingsLogic.DURATION_FOREVER
        }
        return try {
            val policy = bridge.getNotificationPolicy()
                ?: return DndPolicyState(
                    dndOn = dndOn,
                    hasNotificationLed = hasLed,
                    repeatCallersThresholdMinutes = threshold,
                    durationMinutes = duration,
                    errorMessage = "Could not load Do Not Disturb policy.",
                )
            policyToState(
                policy = policy,
                dndOn = dndOn,
                hasLed = hasLed,
                repeatThreshold = threshold,
                durationMinutes = duration,
            )
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to read NotificationPolicy", e)
            DndPolicyState(
                dndOn = dndOn,
                hasNotificationLed = hasLed,
                repeatCallersThresholdMinutes = threshold,
                durationMinutes = duration,
                errorMessage = SettingsActionResult.failed("Couldn’t load Do Not Disturb settings", e).message,
            )
        }
    }

    fun loadOverviewSummaries(apps: List<AppEntry> = emptyList()): DndOverviewSummaries {
        val policy = loadPolicyState()
        val appsState = loadDndAppsState(apps, preloadedPolicy = policy)
        val schedulesState = loadSchedulesState(use24Hour = false)

        val enabledSchedules = schedulesState.schedules
            .filter { it.enabled }
            .map { it.name to it.triggerDescription }

        // Check for a Bedtime mode rule (AutomaticZenRule.TYPE_BEDTIME, ZenModeUtils.kt:34-37).
        var bedtimeSummary: String? = null
        var bedtimeRuleId: String? = null
        try {
            val rules = bridge.getAutomaticZenRules()
            val bedtimeEntry = rules.entries.firstOrNull { (id, rule) ->
                !ZenModeConfig.isImplicitRuleId(id) && rule.type == AutomaticZenRule.TYPE_BEDTIME
            }
            if (bedtimeEntry != null) {
                bedtimeRuleId = bedtimeEntry.key
                val rule = bedtimeEntry.value
                val trig = scheduleTriggerDescription(rule, use24Hour = false)
                bedtimeSummary = when {
                    rule.isEnabled && trig.isNotBlank() -> "On · $trig"
                    rule.isEnabled -> "On"
                    else -> "Off"
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to check Bedtime mode rule", e)
        }

        return DndOverviewSummaries(
            peopleSummary = DndSettingsLogic.formatPeopleSummary(
                callSenders = policy.callSenders,
                messageSenders = policy.messageSenders,
                conversationSenders = policy.conversationSenders,
                repeatCallersAllowed = policy.repeatCallersAllowed,
            ),
            appsSummary = DndSettingsLogic.formatAppsSummary(
                allowPriorityChannels = policy.allowPriorityChannels,
                bypassingAppNames = appsState.bypassingApps.map { it.label },
            ),
            alarmsSummary = DndSettingsLogic.formatOtherSoundsSummary(
                alarms = policy.alarmsAllowed,
                media = policy.mediaAllowed,
                touchSounds = policy.touchSoundsAllowed,
                events = policy.eventsAllowed,
                reminders = policy.remindersAllowed,
            ),
            schedulesSummary = DndSettingsLogic.formatSchedulesSummary(enabledSchedules),
            durationSummary = DndSettingsLogic.formatDurationSummary(policy.durationMinutes),
            displayOptionsSummary = DndSettingsLogic.formatDisplayOptionsSummary(
                suppressedVisualEffects = policy.suppressedVisualEffects,
                hasLed = policy.hasNotificationLed,
            ),
            bedtimeSummary = bedtimeSummary,
            bedtimeRuleId = bedtimeRuleId,
        )
    }

    // --- Policy Mutations ---

    fun setCallSenders(senders: Int): SettingsActionResult = updatePolicy("Couldn’t update call exceptions") { cur ->
        cur.copy(callSenders = senders)
    }

    fun setRepeatCallersAllowed(allowed: Boolean): SettingsActionResult =
        updatePolicy("Couldn’t update repeat callers") { cur ->
            cur.copy(repeatCallersAllowed = allowed)
        }

    fun setMessageSenders(senders: Int): SettingsActionResult =
        updatePolicy("Couldn’t update message exceptions") { cur ->
            val (nextMsg, nextConvo) = DndSettingsLogic.applyMessageSenderSelection(
                currentMessages = cur.messageSenders,
                currentConversations = cur.conversationSenders,
                newMessages = senders,
            )
            cur.copy(messageSenders = nextMsg, conversationSenders = nextConvo)
        }

    fun setConversationSenders(senders: Int): SettingsActionResult =
        updatePolicy("Couldn’t update conversation exceptions") { cur ->
            val (nextMsg, nextConvo) = DndSettingsLogic.applyConversationSenderSelection(
                currentMessages = cur.messageSenders,
                newConversations = senders,
            )
            cur.copy(messageSenders = nextMsg, conversationSenders = nextConvo)
        }

    fun setAllowPriorityChannels(allow: Boolean): SettingsActionResult =
        updatePolicy("Couldn’t update app exceptions") { cur ->
            cur.copy(allowPriorityChannels = allow)
        }

    fun setOtherSoundCategory(category: Int, allowed: Boolean): SettingsActionResult =
        updatePolicy("Couldn’t update interruption sound setting") { cur ->
            when (category) {
                DndSettingsLogic.PRIORITY_CATEGORY_ALARMS -> cur.copy(alarmsAllowed = allowed)
                DndSettingsLogic.PRIORITY_CATEGORY_MEDIA -> cur.copy(mediaAllowed = allowed)
                DndSettingsLogic.PRIORITY_CATEGORY_SYSTEM -> cur.copy(touchSoundsAllowed = allowed)
                DndSettingsLogic.PRIORITY_CATEGORY_REMINDERS -> cur.copy(remindersAllowed = allowed)
                DndSettingsLogic.PRIORITY_CATEGORY_EVENTS -> cur.copy(eventsAllowed = allowed)
                else -> cur
            }
        }

    fun setVisualPreset(preset: DndSettingsLogic.VisualEffectPreset): SettingsActionResult =
        updatePolicy("Couldn’t update display options") { cur ->
            val nextMask = DndSettingsLogic.applyVisualPreset(
                preset = preset,
                currentMask = cur.suppressedVisualEffects,
                hasLed = cur.hasNotificationLed,
            )
            cur.copy(suppressedVisualEffects = nextMask)
        }

    fun setVisualEffectSuppressed(effectBit: Int, suppressed: Boolean): SettingsActionResult =
        updatePolicy("Couldn’t update display option") { cur ->
            val nextMask = DndSettingsLogic.toggleVisualEffect(
                currentMask = cur.suppressedVisualEffects,
                effectBit = effectBit,
                suppressed = suppressed,
            )
            cur.copy(suppressedVisualEffects = nextMask)
        }

    fun setDurationMinutes(minutes: Int): SettingsActionResult {
        val userId = currentUserId()
        return try {
            val ok = bridge.setZenDuration(userId, minutes)
            if (ok) {
                SettingsActionResult.Ok
            } else {
                SettingsActionResult.failed("Couldn’t update quick settings duration", detail = "setting rejected")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to write ZEN_DURATION=$minutes", e)
            SettingsActionResult.failed("Couldn’t update quick settings duration", e)
        }
    }

    // --- Apps & Channels Bypassing DND ---

    fun loadDndAppsState(
        knownApps: List<AppEntry> = emptyList(),
        preloadedPolicy: DndPolicyState? = null,
    ): DndAppsState {
        val policy = preloadedPolicy ?: loadPolicyState()
        val candidates = if (knownApps.isNotEmpty()) knownApps else queryLaunchableApps()
        val bypassing = mutableListOf<DndBypassAppUi>()
        val addable = mutableListOf<DndBypassAppUi>()
        var loadErr: String? = null

        for (app in candidates) {
            val uid = if (app.uid >= 0) app.uid else resolveUid(app.packageName)
            if (uid < 0) continue
            try {
                if (!bridge.areNotificationsEnabledForPackage(app.packageName, uid)) continue
                val channels = eligibleBypassChannels(bridge.getChannelGroupsForPackage(app.packageName, uid))
                if (channels.isEmpty()) continue
                val bypassCount = channels.count { it.canBypassDnd() }
                val ui = DndBypassAppUi(
                    packageName = app.packageName,
                    uid = uid,
                    label = app.label,
                    bypassingChannelCount = bypassCount,
                    totalChannelCount = channels.size,
                    allChannelsBypass = bypassCount == channels.size,
                )
                if (bypassCount > 0) {
                    bypassing.add(ui)
                } else {
                    addable.add(ui)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to inspect DND bypass channels for ${app.packageName}", e)
                if (loadErr == null) {
                    loadErr = SettingsActionResult.failed("Couldn’t read app notification channels", e).message
                }
            }
        }
        return DndAppsState(
            allowPriorityChannels = policy.allowPriorityChannels,
            bypassingApps = bypassing.sortedBy { it.label.lowercase() },
            addableApps = addable.sortedBy { it.label.lowercase() },
            errorMessage = loadErr,
        )
    }

    fun loadAppBypassDetail(packageName: String, requestedUid: Int = -1): DndAppBypassDetailState {
        val uid = if (requestedUid >= 0) requestedUid else resolveUid(packageName)
        val label = resolveAppLabel(packageName)
        val policy = loadPolicyState()
        if (uid < 0) {
            return DndAppBypassDetailState(
                packageName = packageName,
                uid = uid,
                appLabel = label,
                allowPriorityChannels = policy.allowPriorityChannels,
                errorMessage = "Could not resolve app UID for $packageName.",
            )
        }
        return try {
            val groups = bridge.getChannelGroupsForPackage(packageName, uid)
            val rows = mutableListOf<DndBypassChannelUi>()
            for (group in groups) {
                if (group.isBlocked) continue
                val groupName = group.name?.toString()?.takeIf { it.isNotBlank() }
                for (ch in group.channels.orEmpty()) {
                    if (!isEligibleBypassChannel(ch)) continue
                    rows.add(
                        DndBypassChannelUi(
                            id = ch.id,
                            name = ch.name?.toString()?.takeIf { it.isNotBlank() } ?: ch.id,
                            groupName = groupName,
                            bypassDnd = ch.canBypassDnd(),
                            configurable = !ch.isImportanceLockedByCriticalDeviceFunction,
                        ),
                    )
                }
            }
            DndAppBypassDetailState(
                packageName = packageName,
                uid = uid,
                appLabel = label,
                allowPriorityChannels = policy.allowPriorityChannels,
                channels = rows.sortedWith(compareBy<DndBypassChannelUi> { it.groupName.orEmpty() }.thenBy { it.name.lowercase() }),
            )
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load DND bypass channels for $packageName", e)
            DndAppBypassDetailState(
                packageName = packageName,
                uid = uid,
                appLabel = label,
                allowPriorityChannels = policy.allowPriorityChannels,
                errorMessage = SettingsActionResult.failed("Couldn’t load channels for $label", e).message,
            )
        }
    }

    /**
     * Toggles DND bypass for all eligible channels of [packageName], matching
     * `AppChannelsBypassingDndPreferenceController.java:102-122`.
     */
    fun setAllAppChannelsBypassDnd(packageName: String, uid: Int, bypass: Boolean): SettingsActionResult {
        val resolvedUid = if (uid >= 0) uid else resolveUid(packageName)
        if (resolvedUid < 0) {
            return SettingsActionResult.failed("Couldn’t update app exceptions", detail = "app UID not found")
        }
        return try {
            val groups = bridge.getChannelGroupsForPackage(packageName, resolvedUid)
            for (group in groups) {
                if (group.isBlocked) continue
                for (ch in group.channels.orEmpty()) {
                    if (!isEligibleBypassChannel(ch) || ch.isImportanceLockedByCriticalDeviceFunction) continue
                    ch.setBypassDnd(bypass)
                    ch.lockFields(NotificationChannel.USER_LOCKED_PRIORITY)
                    bridge.updateChannelForPackage(packageName, resolvedUid, ch)
                }
            }
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to update all DND bypass channels for $packageName", e)
            SettingsActionResult.failed("Couldn’t update app exceptions", e)
        }
    }

    /**
     * Toggles DND bypass for one channel, matching `AppChannelsBypassingDndPreferenceController.java:202-220`.
     */
    fun setChannelBypassDnd(
        packageName: String,
        uid: Int,
        channelId: String,
        bypass: Boolean,
    ): SettingsActionResult {
        val resolvedUid = if (uid >= 0) uid else resolveUid(packageName)
        if (resolvedUid < 0) {
            return SettingsActionResult.failed("Couldn’t update channel exception", detail = "app UID not found")
        }
        return try {
            val groups = bridge.getChannelGroupsForPackage(packageName, resolvedUid)
            val target = groups.asSequence()
                .flatMap { it.channels.orEmpty().asSequence() }
                .firstOrNull { it.id == channelId }
                ?: return SettingsActionResult.failed("Couldn’t update channel exception", detail = "channel not found")
            target.setBypassDnd(bypass)
            target.lockFields(NotificationChannel.USER_LOCKED_PRIORITY)
            bridge.updateChannelForPackage(packageName, resolvedUid, target)
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to update DND bypass for $packageName/$channelId", e)
            SettingsActionResult.failed("Couldn’t update channel exception", e)
        }
    }

    // --- Schedules (AutomaticZenRules / Modes) ---

    fun loadSchedulesState(use24Hour: Boolean): DndSchedulesState {
        return try {
            val rules = bridge.getAutomaticZenRules()
            val config = try {
                bridge.getZenModeConfig()
            } catch (_: Throwable) {
                null
            }
            val items = rules.entries
                .filterNot { (id, _) -> ZenModeConfig.isImplicitRuleId(id) }
                .map { (id, rule) ->
                    val sched = ZenModeConfig.tryParseScheduleConditionId(rule.conditionId)
                    val active = config?.automaticRules?.get(id)?.isActive == true
                    val trigger = scheduleTriggerDescription(rule, use24Hour)
                    val ownerPkg = rule.packageName ?: rule.owner?.packageName
                    val ownerLabel = ownerPkg?.takeIf { it != "android" && it != context.packageName }
                        ?.let { resolveAppLabel(it) }
                    DndScheduleItemUi(
                        id = id,
                        name = rule.name?.takeIf { it.isNotBlank() } ?: "Schedule",
                        enabled = rule.isEnabled,
                        active = active,
                        triggerDescription = trigger,
                        isTimeSchedule = sched != null,
                        days = sched?.days?.toList()?.filter { it in 1..7 } ?: DndSettingsLogic.ALL_DAYS,
                        startHour = sched?.startHour ?: 22,
                        startMinute = sched?.startMinute ?: 0,
                        endHour = sched?.endHour ?: 7,
                        endMinute = sched?.endMinute ?: 0,
                        exitAtAlarm = sched?.exitAtAlarm ?: false,
                        canDelete = true,
                        ownerLabel = ownerLabel,
                    )
                }
                .sortedWith(compareByDescending<DndScheduleItemUi> { it.enabled }.thenBy { it.name.lowercase() })
            DndSchedulesState(schedules = items, use24Hour = use24Hour)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load automatic zen rules", e)
            DndSchedulesState(
                use24Hour = use24Hour,
                errorMessage = SettingsActionResult.failed("Couldn’t load schedules", e).message,
            )
        }
    }

    fun setScheduleEnabled(ruleId: String, enabled: Boolean): SettingsActionResult {
        return try {
            val existing = bridge.getAutomaticZenRule(ruleId)
                ?: return SettingsActionResult.failed("Couldn’t update schedule", detail = "schedule not found")
            val updated = AutomaticZenRule.Builder(existing)
                .setEnabled(enabled)
                .build()
            val ok = bridge.updateAutomaticZenRule(ruleId, updated)
            if (ok) {
                SettingsActionResult.Ok
            } else {
                SettingsActionResult.failed("Couldn’t update schedule", detail = "rejected by system")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "updateAutomaticZenRule failed for $ruleId enabled=$enabled", e)
            SettingsActionResult.failed("Couldn’t update schedule", e)
        }
    }

    fun saveTimeSchedule(
        ruleId: String?,
        name: String,
        days: List<Int>,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        exitAtAlarm: Boolean,
        enabled: Boolean,
        use24Hour: Boolean,
    ): SettingsActionResult {
        val cleanName = name.trim().ifEmpty { "Time schedule" }
        val cleanDays = days.filter { it in 1..7 }.distinct().sorted().ifEmpty { DndSettingsLogic.ALL_DAYS }
        return try {
            val info = ZenModeConfig.ScheduleInfo().apply {
                this.days = cleanDays.toIntArray()
                this.startHour = startHour.coerceIn(0, 23)
                this.startMinute = startMinute.coerceIn(0, 59)
                this.endHour = endHour.coerceIn(0, 23)
                this.endMinute = endMinute.coerceIn(0, 59)
                this.exitAtAlarm = exitAtAlarm
            }
            val conditionId = ZenModeConfig.toScheduleConditionId(info)
            val trigger = DndSettingsLogic.formatScheduleWindow(
                days = cleanDays,
                startHour = info.startHour,
                startMinute = info.startMinute,
                endHour = info.endHour,
                endMinute = info.endMinute,
                use24Hour = use24Hour,
            )
            if (ruleId == null) {
                val rule = AutomaticZenRule.Builder(cleanName, conditionId)
                    .setType(AutomaticZenRule.TYPE_SCHEDULE_TIME)
                    .setOwner(ZenModeConfig.getScheduleConditionProvider())
                    .setTriggerDescription(trigger)
                    .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    .setEnabled(enabled)
                    .setManualInvocationAllowed(true)
                    .build()
                val newId = bridge.addAutomaticZenRule(rule)
                if (!newId.isNullOrBlank()) {
                    SettingsActionResult.Ok
                } else {
                    SettingsActionResult.failed("Couldn’t add schedule", detail = "system returned no ID")
                }
            } else {
                val existing = bridge.getAutomaticZenRule(ruleId)
                    ?: return SettingsActionResult.failed("Couldn’t update schedule", detail = "schedule not found")
                val updated = AutomaticZenRule.Builder(existing)
                    .setName(cleanName)
                    .setConditionId(conditionId)
                    .setTriggerDescription(trigger)
                    .setEnabled(enabled)
                    .build()
                val ok = bridge.updateAutomaticZenRule(ruleId, updated)
                if (ok) {
                    SettingsActionResult.Ok
                } else {
                    SettingsActionResult.failed("Couldn’t update schedule", detail = "rejected by system")
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save time schedule ruleId=$ruleId", e)
            SettingsActionResult.failed("Couldn’t save schedule", e)
        }
    }

    fun deleteSchedule(ruleId: String): SettingsActionResult {
        return try {
            val ok = bridge.removeAutomaticZenRule(ruleId)
            if (ok) {
                SettingsActionResult.Ok
            } else {
                SettingsActionResult.failed("Couldn’t delete schedule", detail = "rejected by system")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "removeAutomaticZenRule failed for $ruleId", e)
            SettingsActionResult.failed("Couldn’t delete schedule", e)
        }
    }

    // --- Internal helpers ---

    private fun updatePolicy(
        actionLabel: String,
        transform: (DndPolicyState) -> DndPolicyState,
    ): SettingsActionResult {
        return try {
            val currentPolicy = bridge.getNotificationPolicy()
                ?: return SettingsActionResult.failed(actionLabel, detail = "policy unavailable")
            val curState = policyToState(
                policy = currentPolicy,
                dndOn = isDndOn(),
                hasLed = hasNotificationLed(),
                repeatThreshold = repeatCallersThresholdMinutes(),
                durationMinutes = DndSettingsLogic.DURATION_FOREVER,
            )
            val nextState = transform(curState)
            val hasPriorityChannels =
                (currentPolicy.state and NotificationManager.Policy.STATE_HAS_PRIORITY_CHANNELS) != 0
            val newPolicy = stateToPolicy(nextState, hasPriorityChannels)
            bridge.setNotificationPolicy(newPolicy)
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "NotificationManager.setNotificationPolicy failed ($actionLabel)", e)
            SettingsActionResult.failed(actionLabel, e)
        }
    }

    private fun policyToState(
        policy: NotificationManager.Policy,
        dndOn: Boolean,
        hasLed: Boolean,
        repeatThreshold: Int,
        durationMinutes: Int,
    ): DndPolicyState {
        val cats = policy.priorityCategories
        val callSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS) != 0) {
            policy.priorityCallSenders
        } else {
            DndSettingsLogic.SENDERS_NONE
        }
        val msgSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES) != 0) {
            policy.priorityMessageSenders
        } else {
            DndSettingsLogic.SENDERS_NONE
        }
        val convoSenders = if ((cats and NotificationManager.Policy.PRIORITY_CATEGORY_CONVERSATIONS) != 0) {
            when (policy.priorityConversationSenders) {
                NotificationManager.Policy.CONVERSATION_SENDERS_ANYONE -> DndSettingsLogic.CONVO_ANYONE
                NotificationManager.Policy.CONVERSATION_SENDERS_IMPORTANT -> DndSettingsLogic.CONVO_IMPORTANT
                else -> DndSettingsLogic.CONVO_NONE
            }
        } else {
            DndSettingsLogic.CONVO_NONE
        }
        return DndPolicyState(
            dndOn = dndOn,
            callSenders = callSenders,
            repeatCallersAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS) != 0,
            repeatCallersThresholdMinutes = repeatThreshold,
            messageSenders = msgSenders,
            conversationSenders = convoSenders,
            allowPriorityChannels = policy.allowPriorityChannels(),
            alarmsAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS) != 0,
            mediaAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA) != 0,
            touchSoundsAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM) != 0,
            remindersAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_REMINDERS) != 0,
            eventsAllowed = (cats and NotificationManager.Policy.PRIORITY_CATEGORY_EVENTS) != 0,
            suppressedVisualEffects = policy.suppressedVisualEffects,
            hasNotificationLed = hasLed,
            durationMinutes = durationMinutes,
        )
    }

    private fun stateToPolicy(
        state: DndPolicyState,
        hasPriorityChannels: Boolean,
    ): NotificationManager.Policy {
        var cats = 0
        if (state.callSenders != DndSettingsLogic.SENDERS_NONE) {
            cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
        }
        if (state.repeatCallersAllowed) {
            cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS
        }
        if (state.messageSenders != DndSettingsLogic.SENDERS_NONE) {
            cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES
        }
        if (state.conversationSenders != DndSettingsLogic.CONVO_NONE) {
            cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_CONVERSATIONS
        }
        if (state.alarmsAllowed) cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS
        if (state.mediaAllowed) cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA
        if (state.touchSoundsAllowed) cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_SYSTEM
        if (state.remindersAllowed) cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_REMINDERS
        if (state.eventsAllowed) cats = cats or NotificationManager.Policy.PRIORITY_CATEGORY_EVENTS

        val callSenders = if (state.callSenders == DndSettingsLogic.SENDERS_NONE) {
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED
        } else {
            state.callSenders
        }
        val messageSenders = if (state.messageSenders == DndSettingsLogic.SENDERS_NONE) {
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED
        } else {
            state.messageSenders
        }
        val convoSenders = when (state.conversationSenders) {
            DndSettingsLogic.CONVO_ANYONE -> NotificationManager.Policy.CONVERSATION_SENDERS_ANYONE
            DndSettingsLogic.CONVO_IMPORTANT -> NotificationManager.Policy.CONVERSATION_SENDERS_IMPORTANT
            else -> NotificationManager.Policy.CONVERSATION_SENDERS_NONE
        }
        val policyState = NotificationManager.Policy.policyState(
            hasPriorityChannels,
            state.allowPriorityChannels,
        )
        return NotificationManager.Policy(
            cats,
            callSenders,
            messageSenders,
            DndSettingsLogic.normalizeSuppressedVisualEffects(state.suppressedVisualEffects),
            policyState,
            convoSenders,
        )
    }

    private fun scheduleTriggerDescription(rule: AutomaticZenRule, use24Hour: Boolean): String {
        val sched = ZenModeConfig.tryParseScheduleConditionId(rule.conditionId)
        if (sched != null) {
            return DndSettingsLogic.formatScheduleWindow(
                days = sched.days?.toList().orEmpty(),
                startHour = sched.startHour,
                startMinute = sched.startMinute,
                endHour = sched.endHour,
                endMinute = sched.endMinute,
                use24Hour = use24Hour,
            )
        }
        return rule.triggerDescription?.takeIf { it.isNotBlank() }.orEmpty()
    }

    private fun eligibleBypassChannels(groups: List<NotificationChannelGroup>): List<NotificationChannel> =
        groups.asSequence()
            .filterNot { it.isBlocked }
            .flatMap { it.channels.orEmpty().asSequence() }
            .filter { isEligibleBypassChannel(it) }
            .toList()

    private fun isEligibleBypassChannel(ch: NotificationChannel): Boolean =
        ch.importance != NotificationManager.IMPORTANCE_NONE &&
            !ch.isDemoted &&
            ch.conversationId.isNullOrEmpty()

    private fun queryLaunchableApps(): List<AppEntry> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(launcherIntent, 0)
        } catch (_: Throwable) {
            emptyList()
        }
        return resolved.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            val pkg = ai.packageName ?: return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val uid = ai.applicationInfo?.uid ?: resolveUid(pkg)
            AppEntry(packageName = pkg, label = label, uid = uid)
        }.distinctBy { it.packageName }
    }

    private fun resolveUid(packageName: String): Int = try {
        pm.getPackageUidAsUser(packageName, currentUserId())
    } catch (_: Throwable) {
        try {
            pm.getApplicationInfo(packageName, 0).uid
        } catch (_: Throwable) {
            -1
        }
    }

    private fun resolveAppLabel(packageName: String): String = try {
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
    } catch (_: Throwable) {
        packageName
    }

    companion object {
        private const val TAG = "DndBackendRepository"
    }
}
