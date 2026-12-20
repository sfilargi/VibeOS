/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.app.AutomaticZenRule
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.provider.Settings
import android.service.notification.ZenModeConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.rams.screenshot.RamsScreenshotRule

/**
 * Robolectric behavior tests for:
 * 1. Action failure display & real-state re-read (fake backend throwing `SecurityException`).
 * 2. All Do Not Disturb / Modes sub-pages and backend round-trips.
 * 3. Production `SettingsRepository.readState()` real values and removal of dead controls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class DndAndFailureSettingsRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private class FakeDndBridge : DndPlatformBridge {
        var currentZenMode: Int = Settings.Global.ZEN_MODE_OFF
        var lastConditionId: Uri? = null
        var throwOnSetZenMode: Throwable? = null
        var throwOnSetPolicy: Throwable? = null
        var policy: NotificationManager.Policy = NotificationManager.Policy(
            NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
                NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA or
                NotificationManager.Policy.PRIORITY_CATEGORY_CALLS or
                NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS,
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED,
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED,
            0,
            NotificationManager.Policy.policyState(true, true),
            NotificationManager.Policy.CONVERSATION_SENDERS_NONE,
        )
        var durationMinutes: Int = DndSettingsLogic.DURATION_FOREVER
        val rules = LinkedHashMap<String, AutomaticZenRule>()
        val channelsByPkg = LinkedHashMap<String, MutableList<NotificationChannelGroup>>()
        var nextRuleCounter = 1

        override fun getZenMode(): Int = currentZenMode
        override fun getZenModeConfig(): ZenModeConfig? = null

        override fun setZenMode(mode: Int, conditionId: Uri?, reason: String) {
            throwOnSetZenMode?.let { throw it }
            currentZenMode = mode
            lastConditionId = conditionId
        }

        override fun getNotificationPolicy(): NotificationManager.Policy = policy

        override fun setNotificationPolicy(policy: NotificationManager.Policy) {
            throwOnSetPolicy?.let { throw it }
            this.policy = policy
        }

        override fun getAutomaticZenRules(): Map<String, AutomaticZenRule> = LinkedHashMap(rules)
        override fun getAutomaticZenRule(id: String): AutomaticZenRule? = rules[id]

        override fun addAutomaticZenRule(rule: AutomaticZenRule): String {
            val id = "rule-${nextRuleCounter++}"
            rules[id] = rule
            return id
        }

        override fun updateAutomaticZenRule(id: String, rule: AutomaticZenRule): Boolean {
            if (id !in rules) return false
            rules[id] = rule
            return true
        }

        override fun removeAutomaticZenRule(id: String): Boolean = rules.remove(id) != null

        override fun getZenDuration(userId: Int): Int = durationMinutes
        override fun setZenDuration(userId: Int, minutes: Int): Boolean {
            durationMinutes = minutes
            return true
        }

        override fun getChannelGroupsForPackage(pkg: String, uid: Int): List<NotificationChannelGroup> =
            channelsByPkg[pkg].orEmpty()

        override fun areNotificationsEnabledForPackage(pkg: String, uid: Int): Boolean = true

        override fun updateChannelForPackage(pkg: String, uid: Int, channel: NotificationChannel) {
            val groups = channelsByPkg[pkg].orEmpty()
            for (g in groups) {
                val list = g.channels
                val idx = list.indexOfFirst { it.id == channel.id }
                if (idx >= 0) {
                    list[idx] = channel
                }
            }
        }
    }

    @Test
    fun refusedDndToggleShowsSecurityExceptionMessageAndPreservesRealState() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bridge = FakeDndBridge().apply {
            currentZenMode = Settings.Global.ZEN_MODE_OFF
            throwOnSetZenMode = SecurityException("does not have STATUS_BAR_SERVICE")
        }
        val repo = SettingsRepository(ctx, dndBridge = bridge)

        var uiState by mutableStateOf(repo.readState())
        var errorMessage by mutableStateOf<String?>(null)

        screenshotRule.composeRule.setContent {
            VibeTheme {
                SettingsActionErrorHost(
                    errorMessage = errorMessage,
                    onDismiss = { errorMessage = null },
                ) {
                    SetDNDScreen(
                        dndOn = uiState.silenceOn,
                        state = uiState.notifications,
                        onToggleDnd = { on ->
                            val result = repo.setSilenceOn(on)
                            errorMessage = (result as? SettingsActionResult.Failed)?.message
                            uiState = repo.readState()
                        },
                    )
                }
            }
        }

        // Initially OFF and no error shown.
        screenshotRule.composeRule.onNodeWithContentDescription("Do Not Disturb").assertIsOff()

        // Tap switch -> backend throws SecurityException -> error message shown, switch remains OFF.
        screenshotRule.composeRule.onNodeWithContentDescription("Do Not Disturb").performClick()
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule
            .onNodeWithText("Couldn’t change Do Not Disturb: does not have STATUS_BAR_SERVICE")
            .assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Do Not Disturb").assertIsOff()

        // Once permission succeeds, toggling turns switch ON and clears the error notice.
        bridge.throwOnSetZenMode = null
        screenshotRule.composeRule.onNodeWithContentDescription("Do Not Disturb").performClick()
        screenshotRule.composeRule.waitForIdle()

        screenshotRule.composeRule.onNodeWithContentDescription("Do Not Disturb").assertIsOn()
        assertNull(errorMessage)
    }

    @Test
    fun dndBackendRoundTripsPeopleAppsAlarmsDisplayDurationAndSchedules() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bridge = FakeDndBridge()

        val clockGroup = NotificationChannelGroup("clock_grp", "Timers & alarms").apply {
            addChannel(
                NotificationChannel("alarms", "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    setBypassDnd(true)
                },
            )
            addChannel(
                NotificationChannel("timers", "Timers", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setBypassDnd(false)
                },
            )
        }
        bridge.channelsByPkg["org.vibeos.clock"] = mutableListOf(clockGroup)

        val dnd = DndBackendRepository(ctx, bridge)
        val apps = listOf(AppEntry("org.vibeos.clock", "Clock", uid = 10110))

        // Initial summaries match real FakeDndBridge state.
        val initial = dnd.loadOverviewSummaries(apps)
        assertEquals("Some people can interrupt", initial.peopleSummary)
        assertEquals("Clock can interrupt", initial.appsSummary)
        assertEquals("Alarms and media can interrupt", initial.alarmsSummary)
        assertEquals("None", initial.schedulesSummary)
        assertEquals("Until you turn off", initial.durationSummary)
        assertEquals("Notifications shown", initial.displayOptionsSummary)

        // People updates
        assertTrue(dnd.setCallSenders(DndSettingsLogic.SENDERS_NONE).isOk)
        assertTrue(dnd.setRepeatCallersAllowed(false).isOk)
        assertTrue(dnd.setMessageSenders(DndSettingsLogic.SENDERS_NONE).isOk)
        assertEquals("No one can interrupt", dnd.loadOverviewSummaries(apps).peopleSummary)

        assertTrue(dnd.setCallSenders(DndSettingsLogic.SENDERS_ANY).isOk)
        assertTrue(dnd.setMessageSenders(DndSettingsLogic.SENDERS_ANY).isOk)
        assertEquals("All people can interrupt", dnd.loadOverviewSummaries(apps).peopleSummary)

        // Apps & channel bypass updates
        assertTrue(dnd.setChannelBypassDnd("org.vibeos.clock", 10110, "timers", true).isOk)
        val detailAfterAll = dnd.loadAppBypassDetail("org.vibeos.clock", 10110)
        assertTrue(detailAfterAll.allChannelsBypass)

        assertTrue(dnd.setAllowPriorityChannels(false).isOk)
        assertEquals("None", dnd.loadOverviewSummaries(apps).appsSummary)
        assertTrue(dnd.setAllowPriorityChannels(true).isOk)

        // Alarms & other interruptions
        assertTrue(dnd.setOtherSoundCategory(DndSettingsLogic.PRIORITY_CATEGORY_EVENTS, true).isOk)
        assertEquals("Alarms, media, and events can interrupt", dnd.loadOverviewSummaries(apps).alarmsSummary)

        // Display options presets + single toggle
        assertTrue(dnd.setVisualPreset(DndSettingsLogic.VisualEffectPreset.NO_VISUALS_OR_SOUND).isOk)
        assertEquals("Notifications hidden", dnd.loadOverviewSummaries(apps).displayOptionsSummary)
        assertTrue(dnd.setVisualPreset(DndSettingsLogic.VisualEffectPreset.NO_SOUND_ONLY).isOk)
        assertTrue(dnd.setVisualEffectSuppressed(DndSettingsLogic.SUPPRESSED_PEEK, true).isOk)
        assertEquals("Notifications partially hidden", dnd.loadOverviewSummaries(apps).displayOptionsSummary)

        // Duration + timed manual activation
        assertTrue(dnd.setDurationMinutes(120).isOk)
        assertEquals("2 hours", dnd.loadOverviewSummaries(apps).durationSummary)
        assertTrue(dnd.setDndEnabled(true).isOk)
        assertEquals(Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS, bridge.currentZenMode)
        assertNotNull("Timed ZEN_DURATION must pass a countdown conditionId", bridge.lastConditionId)

        // Schedules: add, edit, toggle, delete
        assertTrue(
            dnd.saveTimeSchedule(
                ruleId = null,
                name = "Sleeping",
                days = DndSettingsLogic.WEEKDAYS_SUN_THU,
                startHour = 22,
                startMinute = 30,
                endHour = 6,
                endMinute = 30,
                exitAtAlarm = true,
                enabled = true,
                use24Hour = false,
            ).isOk,
        )
        val loadedScheds = dnd.loadSchedulesState(use24Hour = false)
        assertEquals(1, loadedScheds.schedules.size)
        val sched = loadedScheds.schedules[0]
        assertEquals("Sleeping", sched.name)
        assertTrue(sched.enabled)
        assertTrue(sched.exitAtAlarm)
        assertTrue(dnd.loadOverviewSummaries(apps).schedulesSummary.startsWith("Sleeping"))

        assertTrue(dnd.setScheduleEnabled(sched.id, false).isOk)
        assertEquals("None", dnd.loadOverviewSummaries(apps).schedulesSummary)

        assertTrue(dnd.deleteSchedule(sched.id).isOk)
        assertTrue(dnd.loadSchedulesState(use24Hour = false).schedules.isEmpty())
    }

    @Test
    fun repositoryReadsRealValuesAndHidesUnsupportedRowsInProduction() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cr = ctx.contentResolver
        val bridge = FakeDndBridge()
        val repo = SettingsRepository(ctx, dndBridge = bridge)

        // Write real Settings keys and verify readState reflects them accurately.
        Settings.Secure.putInt(cr, Settings.Secure.EMERGENCY_GESTURE_ENABLED, 0)
        Settings.Secure.putInt(cr, Settings.Secure.AUTOMATIC_STORAGE_MANAGER_ENABLED, 1)
        Settings.Global.putInt(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, 5)
        Settings.System.putString(cr, Settings.System.LOCALE_PREFERENCES, "en-US-u-mu-celsius-fw-mon")
        Settings.System.putString(cr, Settings.System.TIME_12_24, null)

        val state = repo.readState()

        // Real values read from system:
        assertEquals("Off", state.safety.emergencySosSummary)
        assertTrue(state.storage.storageManagerOn)
        assertEquals("Digital assistant", state.gestures.powerButtonHoldLabel)
        assertEquals("Celsius (°C)", state.languages.temperatureUnit)
        assertEquals("Monday", state.languages.firstDayOfWeek)
        assertTrue(state.dateTime.localeDefaultOn)
        assertEquals(7, state.wellbeing.week.size)
        assertEquals(1, state.wellbeing.week.count { it.today })
        assertEquals("Solid black", state.wallpaper.wallpaperSummary)
        assertTrue(state.system.systemUpdateSummary.isNotBlank())

        // No dead controls in production:
        assertNull(state.internet.adaptiveConnectivitySummary)
        assertNull(state.bluetooth.quickShareSummary)
        assertFalse(state.display.showOutlineButtonsRow)
        assertFalse(state.keyboard.showExtendedMockupRows)
        assertNull(state.keyboard.keyboardHeightLabel)
        assertFalse(state.wallpaper.showConfigurableStyleRows)
        assertNull(state.wallpaper.appGridSummary)
        assertNull(state.wallpaper.lockClockSummary)
        assertNull(state.wallpaper.lockShortcutsSummary)
        assertFalse(state.wellbeing.showGmsWellbeingRows)
        assertFalse(state.gestures.showFlipToSilenceRow)
        assertFalse(state.gestures.showQuickTapRow)
        assertFalse(state.security.showSensorPrivacyToggles)
        assertNull(state.security.findMyDeviceSummary)
        assertFalse(state.safety.showEmergencyLocationRow)
        assertFalse(state.safety.showCrisisAlertsRow)
        assertFalse(state.safety.showCrashDetectionRow)
        assertNull(state.safety.safetyCheckSummary)
        assertFalse(state.accessibility.showLiveCaptionRow)
        assertNull(state.accessibility.talkBackSummary)
        assertNull(state.accessibility.selectToSpeakSummary)
        assertNull(state.accessibility.switchAccessSummary)
    }
}
