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
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import android.os.UserManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowAlarmManager
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ClockDirectBootAndScheduleTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        AlarmRingingService.resetStateForTests()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        app.createDeviceProtectedStorageContext()
            .getSharedPreferences(ClockStorage.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        AlarmRingingService.resetStateForTests()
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

    @Test
    fun bundledAlarmSoundsOpenInBfuAndServiceRequestsAndAbandonsAudioFocus() {
        val bellRes = AlarmRingingService.rawResIdFor(AlarmSound.BELL)
        val chimeRes = AlarmRingingService.rawResIdFor(AlarmSound.CHIME)
        val toneRes = AlarmRingingService.rawResIdFor(AlarmSound.TONE)
        assertNotNull(bellRes)
        assertNotNull(chimeRes)
        assertNotNull(toneRes)
        assertNull(AlarmRingingService.rawResIdFor(AlarmSound.SILENT))
        assertEquals(3, setOf(bellRes, chimeRes, toneRes).size)

        for (resId in listOf(bellRes!!, chimeRes!!, toneRes!!)) {
            app.resources.openRawResource(resId).use { stream ->
                val header = ByteArray(4)
                assertEquals(4, stream.read(header))
                assertEquals("OggS", String(header, Charsets.US_ASCII))
            }
        }

        val audioManager = app.getSystemService(AudioManager::class.java)!!
        val shadowAudio = Shadows.shadowOf(audioManager)

        val serviceController = Robolectric.buildService(AlarmRingingService::class.java).create()
        val service = serviceController.get()
        val startIntent = Intent(app, AlarmRingingService::class.java).apply {
            action = AlarmRingingService.ACTION_START
            putExtra(ClockRingingActivity.EXTRA_IS_TIMER, false)
            putExtra(ClockRingingActivity.EXTRA_ALARM_ID, 42L)
            putExtra(ClockRingingActivity.EXTRA_LABEL, "Morning")
            putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, 10)
            putExtra(ClockRingingActivity.EXTRA_SOUND, AlarmSound.CHIME.name)
            putExtra(ClockRingingActivity.EXTRA_FIRED_AT, System.currentTimeMillis())
        }
        service.onStartCommand(startIntent, 0, 1)

        val focusReq = shadowAudio.lastAudioFocusRequest?.audioFocusRequest
        assertNotNull("Expected transient alarm audio focus request", focusReq)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, focusReq!!.focusGain)
        assertEquals(AudioAttributes.USAGE_ALARM, focusReq.audioAttributes.usage)

        // Notification has both fullScreenIntent and contentIntent, and launches ringing UI.
        val notif = Shadows.shadowOf(service).lastForegroundNotification
        assertNotNull(notif)
        assertNotNull("Expected fullScreenIntent on ringing notification", notif.fullScreenIntent)
        assertNotNull("Expected contentIntent on ringing notification", notif.contentIntent)

        val launchedActivity = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(launchedActivity)
        assertEquals(ClockRingingActivity::class.java.name, launchedActivity.component?.className)

        // Stopping abandons audio focus and clears activeAlert.
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply { action = AlarmRingingService.ACTION_STOP },
            0,
            2,
        )
        assertEquals(focusReq, shadowAudio.lastAbandonedAudioFocusRequest)
        assertNull(AlarmRingingService.activeAlert.value)
        assertFalse(AlarmWakeLock.isHeld())
    }

    @Test
    fun clockRingingActivityBlocksBackAndFinishesOnExternalStop() {
        val service = Robolectric.buildService(AlarmRingingService::class.java).create().get()
        val now = System.currentTimeMillis()
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_START
                putExtra(ClockRingingActivity.EXTRA_IS_TIMER, false)
                putExtra(ClockRingingActivity.EXTRA_ALARM_ID, 7L)
                putExtra(ClockRingingActivity.EXTRA_LABEL, "Wake up")
                putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, 10)
                putExtra(ClockRingingActivity.EXTRA_SOUND, AlarmSound.BELL.name)
                putExtra(ClockRingingActivity.EXTRA_FIRED_AT, now)
            },
            0,
            1,
        )
        assertNotNull(AlarmRingingService.activeAlert.value)

        val activityController = Robolectric.buildActivity(
            ClockRingingActivity::class.java,
            ClockRingingActivity.createIntent(app, AlarmRingingService.activeAlert.value!!),
        ).setup()
        val activity = activityController.get()
        assertFalse(activity.isFinishing)

        // Predictive/gesture Back must not dismiss the ringing screen.
        activity.onBackPressedDispatcher.onBackPressed()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse("Back must not finish ClockRingingActivity", activity.isFinishing)

        // External stop clears activeAlert and closes ClockRingingActivity.
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply { action = AlarmRingingService.ACTION_STOP },
            0,
            2,
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("External stop must finish ClockRingingActivity", activity.isFinishing)
    }

    @Test
    fun alarmRingingServiceAutoSilencesAfterTenMinutes() {
        val service = Robolectric.buildService(AlarmRingingService::class.java).create().get()
        val now = System.currentTimeMillis()
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_START
                putExtra(ClockRingingActivity.EXTRA_IS_TIMER, false)
                putExtra(ClockRingingActivity.EXTRA_ALARM_ID, 8L)
                putExtra(ClockRingingActivity.EXTRA_LABEL, "Unanswered")
                putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, 10)
                putExtra(ClockRingingActivity.EXTRA_SOUND, AlarmSound.TONE.name)
                putExtra(ClockRingingActivity.EXTRA_FIRED_AT, now)
            },
            0,
            1,
        )
        assertNotNull(AlarmRingingService.activeAlert.value)
        assertTrue(AlarmWakeLock.isHeld())

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            AlarmRingingService.AUTO_SILENCE_MILLIS,
            TimeUnit.MILLISECONDS,
        )
        assertNull("Alarm must auto-silence after 10 minutes", AlarmRingingService.activeAlert.value)
        assertFalse("WakeLock must be released on auto-silence", AlarmWakeLock.isHeld())
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun clockForegroundServiceCallsStartForegroundBeforeStoppingWhenIdle() {
        val service = Robolectric.buildService(ClockForegroundService::class.java).create().get()
        service.onStartCommand(Intent(app, ClockForegroundService::class.java), 0, 1)

        val shadowService = Shadows.shadowOf(service)
        assertEquals(
            "Must call startForeground() before stopSelf() to avoid ForegroundServiceDidNotStartInTimeException",
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            service.foregroundServiceType,
        )
        assertTrue(shadowService.lastForegroundNotificationId > 0)
        assertNull(shadowService.lastForegroundNotification)
        assertTrue(shadowService.isForegroundStopped)
        assertTrue(shadowService.isStoppedBySelf)
    }

    @Test
    fun simultaneousSameMinuteAlarmsAcquireWakeLockAndRingSequentially() {
        val storage = ClockStorage.getInstance(app)
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone).withSecond(0).withNano(0)
        val triggerMillis = now.toInstant().toEpochMilli()

        val first = storage.upsertAlarm(
            Alarm(
                id = 0L,
                hour = now.hour,
                minute = now.minute,
                label = "First",
                sound = AlarmSound.BELL,
                enabled = true,
            ),
        )
        val second = storage.upsertAlarm(
            Alarm(
                id = 0L,
                hour = now.hour,
                minute = now.minute,
                label = "Second",
                sound = AlarmSound.CHIME,
                enabled = true,
            ),
        )

        val receiver = AlarmTriggerReceiver()
        receiver.onReceive(
            app,
            Intent(AlarmScheduler.ACTION_ALARM_TRIGGER).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, first.id)
                putExtra(AlarmScheduler.EXTRA_TRIGGER_MILLIS, triggerMillis)
            },
        )

        assertTrue("AlarmTriggerReceiver must hold handoff WakeLock", AlarmWakeLock.isHeld())
        // Both one-shot alarms should be disarmed once processed.
        assertFalse(storage.findAlarm(first.id)!!.enabled)
        assertFalse(storage.findAlarm(second.id)!!.enabled)

        val startIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(startIntent)
        assertEquals("First", startIntent.getStringExtra(ClockRingingActivity.EXTRA_LABEL))
        assertNotNull(startIntent.getStringExtra(AlarmRingingService.EXTRA_QUEUED_ALERTS_JSON))

        val service = Robolectric.buildService(AlarmRingingService::class.java).create().get()
        service.onStartCommand(startIntent, 0, 1)
        assertEquals("First", AlarmRingingService.activeAlert.value?.label)
        assertTrue(AlarmRingingService.hasPendingAlerts())

        // Stopping First immediately advances to Second.
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply { action = AlarmRingingService.ACTION_STOP },
            0,
            2,
        )
        assertEquals("Second", AlarmRingingService.activeAlert.value?.label)
        assertFalse(AlarmRingingService.hasPendingAlerts())

        // Stopping Second ends ringing and releases WakeLock.
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply { action = AlarmRingingService.ACTION_STOP },
            0,
            3,
        )
        assertNull(AlarmRingingService.activeAlert.value)
        assertFalse(AlarmWakeLock.isHeld())
    }

    @Test
    fun bootReceiverClearsPreBootStateOnlyWhenBootCountIncrements() {
        val storage = ClockStorage.getInstance(app)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 1)
        storage.saveBootCount(1)
        storage.saveTimer(TimerState.Running(60_000L, 500_000L, 600_000L))
        storage.saveStopwatch(StopwatchState.Running(0L, 100_000L, 200_000L))

        val receiver = AlarmBootReceiver()

        // Reboot increments BOOT_COUNT to 2 -> LOCKED_BOOT_COMPLETED clears pre-boot timer/stopwatch.
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 2)
        receiver.onReceive(app, Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED))
        assertEquals(TimerState.Idle, storage.loadTimer())
        assertEquals(StopwatchState.Idle, storage.loadStopwatch())
        assertEquals(2, storage.loadBootCount())

        // User starts a timer and stopwatch in BFU (still BOOT_COUNT = 2).
        val bfuTimer = TimerState.Running(120_000L, 900_000L, 1_000_000L)
        val bfuStopwatch = StopwatchState.Running(0L, 300_000L, 400_000L)
        storage.saveTimer(bfuTimer)
        storage.saveStopwatch(bfuStopwatch)

        // Unlock delivers BOOT_COMPLETED at same BOOT_COUNT = 2 -> BFU timer & stopwatch preserved.
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(bfuTimer, storage.loadTimer())
        assertEquals(bfuStopwatch, storage.loadStopwatch())

        // Spoofed explicit ACTION_BOOT_COMPLETED at same BOOT_COUNT = 2 -> state still preserved.
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(bfuTimer, storage.loadTimer())
        assertEquals(bfuStopwatch, storage.loadStopwatch())
    }

    @Test
    fun handleApiCallsDismissesOneShotSnoozeAndIsolatesTimerFromAlarm() {
        val storage = ClockStorage.getInstance(app)
        assertSame(storage, ClockStorage.getInstance(app))

        val snoozedOneShot = storage.upsertAlarm(
            Alarm(
                id = 0L,
                hour = 7,
                minute = 0,
                daysOfWeek = emptySet(),
                label = "Flight",
                enabled = true,
                snoozedUntilMillis = System.currentTimeMillis() + 5 * 60_000L,
            ),
        )

        Robolectric.buildActivity(
            HandleApiCallsActivity::class.java,
            Intent(AlarmClock.ACTION_DISMISS_ALARM),
        ).setup()

        val afterDismiss = storage.findAlarm(snoozedOneShot.id)!!
        assertFalse("Dismissing snoozed one-shot alarm must disable it", afterDismiss.enabled)
        assertNull(afterDismiss.snoozedUntilMillis)

        // Start ringing an ALARM (isTimer = false), then invoke DISMISS_TIMER.
        val service = Robolectric.buildService(AlarmRingingService::class.java).create().get()
        service.onStartCommand(
            Intent(app, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_START
                putExtra(ClockRingingActivity.EXTRA_IS_TIMER, false)
                putExtra(ClockRingingActivity.EXTRA_ALARM_ID, 99L)
                putExtra(ClockRingingActivity.EXTRA_LABEL, "Real Alarm")
                putExtra(ClockRingingActivity.EXTRA_SNOOZE_MINUTES, 10)
                putExtra(ClockRingingActivity.EXTRA_SOUND, AlarmSound.BELL.name)
                putExtra(ClockRingingActivity.EXTRA_FIRED_AT, System.currentTimeMillis())
            },
            0,
            1,
        )
        // Drain any prior started services.
        while (Shadows.shadowOf(app).nextStartedService != null) {
            // drain
        }

        Robolectric.buildActivity(
            HandleApiCallsActivity::class.java,
            Intent(AlarmClock.ACTION_DISMISS_TIMER),
        ).setup()

        var sentStopToRinging = false
        while (true) {
            val svc = Shadows.shadowOf(app).nextStartedService ?: break
            if (svc.component?.className == AlarmRingingService::class.java.name &&
                svc.action == AlarmRingingService.ACTION_STOP
            ) {
                sentStopToRinging = true
            }
        }
        assertFalse("DISMISS_TIMER must not stop a ringing alarm", sentStopToRinging)

        // Background timer expiry via AlarmTriggerReceiver updates singleton ClockStorage StateFlow.
        storage.saveTimer(TimerState.Running(10_000L, 50_000L, 60_000L))
        assertTrue(storage.timer.value is TimerState.Running)
        AlarmTriggerReceiver().onReceive(app, Intent(AlarmScheduler.ACTION_TIMER_EXPIRED))
        assertEquals(TimerState.Idle, storage.timer.value)
    }

    @Test
    fun exactAlarmSchedulingNeverSilentlyDowngradesToInexact() {
        val storage = ClockStorage(app)
        storage.upsertAlarm(Alarm(id = 0L, hour = 7, minute = 30, enabled = true))

        // Even if canScheduleExactAlarms() reports false, VibeClock holds USE_EXACT_ALARM and
        // must still call setAlarmClock / setExactAndAllowWhileIdle rather than branching to
        // inexact setAndAllowWhileIdle.
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val alarmManager = app.getSystemService(AlarmManager::class.java)!!
        val shadowAm = Shadows.shadowOf(alarmManager)

        val scheduled = AlarmScheduler.syncNextAlarm(app, storage)
        assertNotNull(scheduled)
        assertNotNull("Expected setAlarmClock() to populate nextAlarmClock", alarmManager.nextAlarmClock)

        val timerOk = AlarmScheduler.scheduleTimerExpiration(app, 999_999L)
        assertTrue(timerOk)
        val timerAlarm = shadowAm.scheduledAlarms.lastOrNull { it.triggerAtTime == 999_999L }
        assertNotNull("Expected timer expiration alarm to be scheduled", timerAlarm)
        assertTrue("Expected exact allowWhileIdle timer alarm", timerAlarm!!.allowWhileIdle)

        // When AlarmManager is unavailable, both helpers return failure cleanly without faking success.
        val noAlarmCtx = object : ContextWrapper(app) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.ALARM_SERVICE) null else super.getSystemService(name)
        }
        assertNull(AlarmScheduler.syncNextAlarm(noAlarmCtx, storage))
        assertFalse(AlarmScheduler.scheduleTimerExpiration(noAlarmCtx, 999_999L))
    }

    @Test
    fun storagePersistsV5WorldCitiesBedtimeSettingsPausedTimerAndLaps() {
        val first = ClockStorage(app)
        first.upsertAlarm(Alarm(id = 0L, hour = 6, minute = 30, label = "Wake", vibrate = false))
        first.saveTimer(TimerState.Paused(durationMillis = 300_000L, remainingMillis = 120_000L))
        first.saveStopwatch(
            StopwatchState.Stopped(
                elapsedMillis = 84_360L,
                stoppedAtWallMillis = 5_000_000L,
                laps = listOf(84_360L, 57_120L, 28_940L),
            ),
        )
        first.saveWorldCities(listOf("New York", "London", "Tokyo"))
        first.saveBedtime(
            BedtimeConfig(
                bedtimeHour = 23,
                bedtimeMinute = 15,
                wakeHour = 7,
                wakeMinute = 0,
                daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
                bedtimeMode = true,
                sunriseAlarm = true,
                windDownReminder = false,
                sleepSound = "Rain",
            ),
        )
        first.saveSettings(
            ClockSettingsState(
                autoHomeClock = false,
                homeTimeZoneId = "Europe/London",
                silenceAfterMinutes = 15,
                defaultSnoozeMinutes = 5,
                volumeButtonAction = VolumeButtonAction.SNOOZE,
                startWeekOn = DayOfWeek.MONDAY,
                upcomingAlarmNotification = false,
                timerSound = AlarmSound.CHIME,
                timerVibrate = false,
            ),
        )

        val reopened = ClockStorage(app)
        assertFalse(reopened.loadAlarms().single().vibrate)
        assertEquals(TimerState.Paused(300_000L, 120_000L), reopened.loadTimer())
        val sw = reopened.loadStopwatch() as StopwatchState.Stopped
        assertEquals(listOf(84_360L, 57_120L, 28_940L), sw.laps)
        assertEquals(listOf("New York", "London", "Tokyo"), reopened.loadWorldCities())

        val bedtime = reopened.loadBedtime()
        assertEquals(23, bedtime.bedtimeHour)
        assertEquals(15, bedtime.bedtimeMinute)
        assertEquals(7, bedtime.wakeHour)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), bedtime.daysOfWeek)
        assertTrue(bedtime.bedtimeMode)
        assertTrue(bedtime.sunriseAlarm)
        assertFalse(bedtime.windDownReminder)

        val settings = reopened.loadSettings()
        assertFalse(settings.autoHomeClock)
        assertEquals("Europe/London", settings.homeTimeZoneId)
        assertEquals(15, settings.silenceAfterMinutes)
        assertEquals(5, settings.defaultSnoozeMinutes)
        assertEquals(VolumeButtonAction.SNOOZE, settings.volumeButtonAction)
        assertEquals(DayOfWeek.MONDAY, settings.startWeekOn)
        assertFalse(settings.upcomingAlarmNotification)
        assertEquals(AlarmSound.CHIME, settings.timerSound)
        assertFalse(settings.timerVibrate)
    }

    @Test
    fun legacyClockPrefsAndChannels_migrateOnceAndIdempotently() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val deCtx = ctx.createDeviceProtectedStorageContext()

        // 1. ClockStorage DE SharedPreferences migration.
        deCtx.getSharedPreferences(ClockStorage.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        deCtx.getSharedPreferences(ClockStorage.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt("boot_count", 42)
            .commit()
        val migrated = ClockStorage(ctx)
        assertEquals(42, migrated.loadBootCount())
        assertTrue(deCtx.getSharedPreferences(ClockStorage.LEGACY_PREFS_NAME, Context.MODE_PRIVATE).all.isEmpty())
        assertEquals(42, ClockStorage(ctx).loadBootCount())

        // 2. Clock notification channels migration.
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)!!
        nm.deleteNotificationChannel(AlarmRingingService.CHANNEL_RINGING)
        nm.deleteNotificationChannel(ClockForegroundService.CHANNEL_ONGOING)
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                AlarmRingingService.LEGACY_CHANNEL_RINGING,
                "Alarms",
                android.app.NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                ClockForegroundService.LEGACY_CHANNEL_ONGOING,
                "Timer and stopwatch",
                android.app.NotificationManager.IMPORTANCE_MIN,
            ),
        )
        AlarmRingingService.ensureChannel(ctx)
        ClockForegroundService.ensureChannel(ctx)
        assertNull(nm.getNotificationChannel(AlarmRingingService.LEGACY_CHANNEL_RINGING))
        assertNull(nm.getNotificationChannel(ClockForegroundService.LEGACY_CHANNEL_ONGOING))
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_DEFAULT,
            nm.getNotificationChannel(AlarmRingingService.CHANNEL_RINGING)!!.importance,
        )
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_MIN,
            nm.getNotificationChannel(ClockForegroundService.CHANNEL_ONGOING)!!.importance,
        )
        // Idempotent second call.
        AlarmRingingService.ensureChannel(ctx)
        ClockForegroundService.ensureChannel(ctx)
        assertNull(nm.getNotificationChannel(AlarmRingingService.LEGACY_CHANNEL_RINGING))
        assertNull(nm.getNotificationChannel(ClockForegroundService.LEGACY_CHANNEL_ONGOING))
    }
}
