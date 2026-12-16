/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.os.UserManager
import android.provider.AlarmClock
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowAlarmManager
import java.time.DayOfWeek
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
class ClockDirectBootAndScheduleTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        app.createDeviceProtectedStorageContext()
            .getSharedPreferences(ClockStorage.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    /**
     * Context wrapper that simulates Before First Unlock (BFU): any attempt to access
     * Credential-Encrypted (CE) SharedPreferences without first calling
     * [createDeviceProtectedStorageContext] throws [IllegalStateException], matching AOSP FBE.
     */
    private class BFUEnforcingContext(base: Context) : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            throw IllegalStateException("CE storage accessed while user is locked (BFU): $name")
        }

        override fun createDeviceProtectedStorageContext(): Context =
            baseContext.createDeviceProtectedStorageContext()
    }

    @Test
    fun directBootLockedBootCompletedReschedulesFromDeStorageOnly() {
        val userManager = app.getSystemService(UserManager::class.java)!!
        Shadows.shadowOf(userManager).setUserUnlocked(false)
        assertFalse(userManager.isUserUnlocked)

        val bfuContext = BFUEnforcingContext(app)
        val storage = ClockStorage(bfuContext)
        val saved = storage.upsertAlarm(
            Alarm(
                id = 0L,
                hour = 6,
                minute = 45,
                daysOfWeek = setOf(
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                    DayOfWeek.FRIDAY,
                ),
                label = "Wake up",
                enabled = true,
            ),
        )
        assertTrue(saved.id > 0L)

        // Simulate LOCKED_BOOT_COMPLETED before PIN entry.
        val bootReceiver = AlarmBootReceiver()
        bootReceiver.onReceive(bfuContext, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))

        val alarmManager = app.getSystemService(AlarmManager::class.java)!!
        val nextClock = alarmManager.nextAlarmClock
        assertNotNull("Expected AlarmManager.setAlarmClock() to populate nextAlarmClock in BFU", nextClock)
        assertTrue(nextClock!!.triggerTime > System.currentTimeMillis())

        // Simulate the scheduled alarm firing while still in BFU.
        val triggerReceiver = AlarmTriggerReceiver()
        triggerReceiver.onReceive(
            bfuContext,
            Intent(AlarmScheduler.ACTION_ALARM_TRIGGER).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, saved.id)
            },
        )

        val startedService = Shadows.shadowOf(app).nextStartedService
        assertNotNull("Expected AlarmRingingService to start on alarm trigger in BFU", startedService)
        assertEquals(AlarmRingingService::class.java.name, startedService.component?.className)
        assertEquals(AlarmRingingService.ACTION_START, startedService.action)
        assertEquals("Wake up", startedService.getStringExtra(ClockRingingActivity.EXTRA_LABEL))
    }

    @Test
    fun disablingAllAlarmsClearsNextAlarmClock() {
        val storage = ClockStorage(app)
        val alarm = storage.upsertAlarm(Alarm(id = 0L, hour = 7, minute = 0, enabled = true))
        AlarmScheduler.syncNextAlarm(app, storage)

        val alarmManager = app.getSystemService(AlarmManager::class.java)!!
        assertNotNull(alarmManager.nextAlarmClock)

        storage.setAlarmEnabled(alarm.id, false)
        val scheduled = AlarmScheduler.syncNextAlarm(app, storage)
        assertNull(scheduled)
    }

    @Test
    fun storagePersistsAlarmsTimerAndStopwatchAcrossReopen() {
        val first = ClockStorage(app)
        first.upsertAlarm(
            Alarm(
                id = 0L,
                hour = 8,
                minute = 30,
                daysOfWeek = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                label = "Weekend",
                sound = AlarmSound.CHIME,
                snoozeMinutes = 15,
                enabled = false,
            ),
        )
        first.saveTimer(
            TimerState.Running(
                durationMillis = 600_000L,
                endElapsedRealtime = 1_000_000L,
                ringsAtWallMillis = 2_000_000L,
            ),
        )
        first.saveStopwatch(
            StopwatchState.Stopped(
                elapsedMillis = 252_000L,
                stoppedAtWallMillis = 3_000_000L,
            ),
        )

        val reopened = ClockStorage(app)
        val alarms = reopened.loadAlarms()
        assertEquals(1, alarms.size)
        assertEquals(8, alarms[0].hour)
        assertEquals(30, alarms[0].minute)
        assertEquals(AlarmSound.CHIME, alarms[0].sound)
        assertEquals(15, alarms[0].snoozeMinutes)
        assertFalse(alarms[0].enabled)

        val timer = reopened.loadTimer() as TimerState.Running
        assertEquals(600_000L, timer.durationMillis)
        assertEquals(1_000_000L, timer.endElapsedRealtime)

        val sw = reopened.loadStopwatch() as StopwatchState.Stopped
        assertEquals(252_000L, sw.elapsedMillis)
    }

    @Test
    fun handleApiCallsSupportsStandardAlarmClockIntents() {
        val setAlarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, 7)
            putExtra(AlarmClock.EXTRA_MINUTES, 15)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Train")
            putExtra(AlarmClock.EXTRA_DAYS, arrayListOf(Calendar.MONDAY, Calendar.WEDNESDAY))
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        Robolectric.buildActivity(HandleApiCallsActivity::class.java, setAlarmIntent).setup()

        val storage = ClockStorage(app)
        val alarms = storage.loadAlarms()
        assertEquals(1, alarms.size)
        assertEquals(7, alarms[0].hour)
        assertEquals(15, alarms[0].minute)
        assertEquals("Train", alarms[0].label)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), alarms[0].daysOfWeek)

        val setTimerIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, 180)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        Robolectric.buildActivity(HandleApiCallsActivity::class.java, setTimerIntent).setup()
        val running = storage.loadTimer() as TimerState.Running
        assertEquals(180_000L, running.durationMillis)

        val showAlarmsIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        Robolectric.buildActivity(HandleApiCallsActivity::class.java, showAlarmsIntent).setup()
        val launched = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(launched)
        assertEquals(ClockActivity::class.java.name, launched.component?.className)
        assertEquals(ClockActivity.ROUTE_ALARMS, launched.getStringExtra(ClockActivity.EXTRA_INITIAL_ROUTE))
    }
}
