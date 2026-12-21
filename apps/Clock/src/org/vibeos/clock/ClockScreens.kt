/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.time.DayOfWeek
import java.time.ZoneId

/** Navigation routes within [ClockApp] (VibeOS v5). */
sealed interface ClockRoute {
    data object Alarms : ClockRoute
    data object World : ClockRoute
    data object AddCity : ClockRoute
    data object Timer : ClockRoute
    data object Stopwatch : ClockRoute
    data object Bedtime : ClockRoute
    data object Settings : ClockRoute
    data class AlarmEditor(val alarmId: Long?) : ClockRoute
    data class BedtimeTimePicker(val editingWakeUp: Boolean) : ClockRoute
    data class OptionPicker(val kind: ClockOptionKind) : ClockRoute
}

/** Sub-pickers launched from Clock Settings or Alarm Ringtone rows. */
enum class ClockOptionKind {
    ALARM_RINGTONE,
    HOME_TIME_ZONE,
    SILENCE_AFTER,
    SNOOZE_LENGTH,
    VOLUME_BUTTONS,
    START_WEEK_ON,
    TIMER_SOUND,
}

/**
 * Top-level stateful VibeClock UI host wrapped in [VibeTheme].
 */
@Composable
fun ClockApp(
    alarms: List<Alarm>,
    timerState: TimerState,
    stopwatchState: StopwatchState,
    worldCityNames: List<String>,
    bedtimeConfig: BedtimeConfig,
    settings: ClockSettingsState,
    alarmVolumePercent: Int,
    route: ClockRoute,
    nowWallMillis: Long,
    nowElapsedRealtime: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onRouteChange: (ClockRoute) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onSaveAlarm: (Alarm) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onStartTimer: (Long) -> Unit,
    onPauseResumeTimer: () -> Unit,
    onAddTimerMinute: () -> Unit,
    onCancelTimer: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onLapOrResetStopwatch: () -> Unit,
    onToggleWorldCity: (String) -> Unit,
    onUpdateBedtime: (BedtimeConfig) -> Unit,
    onUpdateSettings: (ClockSettingsState) -> Unit,
    onAlarmVolumeChange: (Int) -> Unit,
    onOpenSystemDateTimeSettings: () -> Unit,
    onCloseApp: () -> Unit,
) {
    var timerEntry by remember { mutableStateOf("") }
    var expandedAlarmId by remember { mutableStateOf<Long?>(null) }
    var ringtoneTargetAlarmId by remember { mutableStateOf<Long?>(null) }
    var lastTab by remember { mutableStateOf(ClockTab.Alarm) }

    // Draft state for native v5 Alarm Editor.
    var draftAlarmId by remember { mutableStateOf<Long?>(null) }
    var draftBuffer by remember { mutableStateOf(AlarmDigitBuffer()) }
    var draftDays by remember { mutableStateOf<Set<DayOfWeek>>(emptySet()) }
    val draftLabelState = rememberTextFieldState()
    var draftSound by remember { mutableStateOf(AlarmSound.BELL) }
    var draftSnooze by remember { mutableIntStateOf(settings.defaultSnoozeMinutes) }
    var draftVibrate by remember { mutableStateOf(true) }
    var draftOnceEpochDay by remember { mutableStateOf<Long?>(null) }

    // Draft state for Bedtime / Wake-up time picker.
    var bedtimeBuffer by remember { mutableStateOf(AlarmDigitBuffer.fromTime(22, 30)) }

    // Keep expandedAlarmId pointing at a valid alarm (defaulting to first).
    val resolvedExpandedId = when {
        alarms.isEmpty() -> null
        expandedAlarmId != null && alarms.any { it.id == expandedAlarmId } -> expandedAlarmId
        else -> alarms.first().id
    }

    fun selectTab(tab: ClockTab) {
        lastTab = tab
        onRouteChange(
            when (tab) {
                ClockTab.Alarm -> ClockRoute.Alarms
                ClockTab.World -> ClockRoute.World
                ClockTab.Timer -> ClockRoute.Timer
                ClockTab.Stopwatch -> ClockRoute.Stopwatch
                ClockTab.Bedtime -> ClockRoute.Bedtime
            },
        )
    }

    fun routeForTab(tab: ClockTab): ClockRoute = when (tab) {
        ClockTab.Alarm -> ClockRoute.Alarms
        ClockTab.World -> ClockRoute.World
        ClockTab.Timer -> ClockRoute.Timer
        ClockTab.Stopwatch -> ClockRoute.Stopwatch
        ClockTab.Bedtime -> ClockRoute.Bedtime
    }

    fun openAlarmEditor(alarm: Alarm?) {
        if (alarm != null) {
            draftAlarmId = alarm.id
            draftBuffer = AlarmDigitBuffer.fromTime(alarm.hour, alarm.minute)
            draftDays = alarm.daysOfWeek
            draftLabelState.setTextAndPlaceCursorAtEnd(alarm.label)
            draftSound = alarm.sound
            draftSnooze = alarm.snoozeMinutes
            draftVibrate = alarm.vibrate
            draftOnceEpochDay = alarm.onceEpochDay
            onRouteChange(ClockRoute.AlarmEditor(alarm.id))
        } else {
            draftAlarmId = null
            draftBuffer = AlarmDigitBuffer()
            draftDays = emptySet()
            draftLabelState.setTextAndPlaceCursorAtEnd("")
            draftSound = AlarmSound.BELL
            draftSnooze = settings.defaultSnoozeMinutes
            draftVibrate = true
            draftOnceEpochDay = null
            onRouteChange(ClockRoute.AlarmEditor(null))
        }
    }

    val homeZone: ZoneId = remember(settings.homeTimeZoneId, zone) {
        if (settings.homeTimeZoneId.isNotEmpty()) {
            runCatching { ZoneId.of(settings.homeTimeZoneId) }.getOrDefault(zone)
        } else {
            zone
        }
    }

    LaunchedEffect(route) {
        when (route) {
            ClockRoute.Alarms -> lastTab = ClockTab.Alarm
            ClockRoute.World -> lastTab = ClockTab.World
            ClockRoute.Timer -> lastTab = ClockTab.Timer
            ClockRoute.Stopwatch -> lastTab = ClockTab.Stopwatch
            ClockRoute.Bedtime -> lastTab = ClockTab.Bedtime
            else -> Unit
        }
    }

    BackHandler(enabled = route !is ClockRoute.Alarms) {
        when (route) {
            ClockRoute.AddCity -> onRouteChange(ClockRoute.World)
            ClockRoute.Settings -> onRouteChange(routeForTab(lastTab))
            is ClockRoute.AlarmEditor -> onRouteChange(ClockRoute.Alarms)
            is ClockRoute.BedtimeTimePicker -> onRouteChange(ClockRoute.Bedtime)
            is ClockRoute.OptionPicker -> {
                if (route.kind == ClockOptionKind.ALARM_RINGTONE) {
                    onRouteChange(ClockRoute.Alarms)
                } else {
                    onRouteChange(ClockRoute.Settings)
                }
            }
            else -> onRouteChange(ClockRoute.Alarms)
        }
    }

    VibeTheme {
        when (route) {
            ClockRoute.Alarms -> {
                val models = alarms.map { alarm ->
                    alarm.toRowModel(
                        nowMillis = nowWallMillis,
                        zone = zone,
                        startWeekOn = settings.startWeekOn,
                        isExpanded = alarm.id == resolvedExpandedId,
                    )
                }
                ClockAlarmV5Screen(
                    alarms = models,
                    expandedAlarmId = resolvedExpandedId,
                    startWeekOn = settings.startWeekOn,
                    onSelectExpanded = { id -> expandedAlarmId = id },
                    onToggleAlarm = onToggleAlarm,
                    onToggleDay = { id, day ->
                        val target = alarms.firstOrNull { it.id == id } ?: return@ClockAlarmV5Screen
                        val nextDays = if (day in target.daysOfWeek) target.daysOfWeek - day else target.daysOfWeek + day
                        onSaveAlarm(
                            target.copy(
                                daysOfWeek = nextDays,
                                onceEpochDay = if (nextDays.isNotEmpty()) null else target.onceEpochDay,
                            ),
                        )
                    },
                    onClickRingtone = { id ->
                        ringtoneTargetAlarmId = id
                        onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.ALARM_RINGTONE))
                    },
                    onToggleVibrate = { id, vib ->
                        val target = alarms.firstOrNull { it.id == id } ?: return@ClockAlarmV5Screen
                        onSaveAlarm(target.copy(vibrate = vib))
                    },
                    onDeleteAlarm = onDeleteAlarm,
                    onEditAlarm = { id -> openAlarmEditor(alarms.firstOrNull { it.id == id }) },
                    onAddAlarm = { openAlarmEditor(null) },
                    onSelectTab = ::selectTab,
                    onHome = onCloseApp,
                    onSettings = { onRouteChange(ClockRoute.Settings) },
                )
            }

            ClockRoute.World -> {
                val displayZone = if (settings.autoHomeClock) homeZone else zone
                val (homeTime, homePeriod) = AlarmSchedule.formatTime12h(nowWallMillis, displayZone)
                val homeDate = AlarmSchedule.formatUsFullDate(nowWallMillis, displayZone)
                val homeCity = AlarmSchedule.displayZoneCity(displayZone)
                val cities = computeWorldCityTimes(worldCityNames, nowWallMillis, displayZone)
                ClockWorldV5Screen(
                    homeTime = homeTime,
                    homePeriod = homePeriod,
                    homeDateAndCity = "$homeDate · $homeCity",
                    cities = cities,
                    onAddCity = { onRouteChange(ClockRoute.AddCity) },
                    onSelectTab = ::selectTab,
                    onHome = onCloseApp,
                    onSettings = { onRouteChange(ClockRoute.Settings) },
                )
            }

            ClockRoute.AddCity -> {
                val queryState = rememberTextFieldState()
                val pickedSet = worldCityNames.toSet()
                val rows = WORLD_CITY_CATALOG
                    .filter { it.name != "Los Angeles" }
                    .map { city ->
                        AddCityRowModel(
                            name = city.name,
                            zoneSubtitle = AlarmSchedule.formatCityZoneSubtitle(city, nowWallMillis),
                            picked = city.name in pickedSet,
                        )
                    }
                ClockAddCityV5Screen(
                    rows = rows,
                    query = queryState,
                    onToggleCity = onToggleWorldCity,
                    onBack = { onRouteChange(ClockRoute.World) },
                )
            }

            ClockRoute.Timer -> {
                ClockTimerV5Screen(
                    entryDigits = timerEntry,
                    timerState = timerState,
                    nowElapsedRealtime = nowElapsedRealtime,
                    onAppendKey = { k ->
                        val next = (timerEntry + k).trimStart('0')
                        if (next.length <= 6) timerEntry = next
                    },
                    onDeleteDigit = { timerEntry = timerEntry.dropLast(1) },
                    onStartTimer = {
                        val padded = timerEntry.padStart(6, '0')
                        val totalSec = padded.substring(0, 2).toLong() * 3600L +
                            padded.substring(2, 4).toLong() * 60L +
                            padded.substring(4, 6).toLong()
                        if (totalSec > 0L) {
                            timerEntry = ""
                            onStartTimer(totalSec * 1000L)
                        }
                    },
                    onCancelTimer = onCancelTimer,
                    onTogglePause = onPauseResumeTimer,
                    onAddMinute = onAddTimerMinute,
                    onSelectTab = ::selectTab,
                    onHome = onCloseApp,
                    onSettings = { onRouteChange(ClockRoute.Settings) },
                )
            }

            ClockRoute.Stopwatch -> {
                val elapsedMillis = when (stopwatchState) {
                    StopwatchState.Idle -> 0L
                    is StopwatchState.Running -> stopwatchState.elapsedMillis(nowElapsedRealtime)
                    is StopwatchState.Stopped -> stopwatchState.elapsedMillis
                }
                val laps = when (stopwatchState) {
                    StopwatchState.Idle -> emptyList()
                    is StopwatchState.Running -> stopwatchState.laps
                    is StopwatchState.Stopped -> stopwatchState.laps
                }
                ClockStopwatchV5Screen(
                    elapsedMillis = elapsedMillis,
                    running = stopwatchState is StopwatchState.Running,
                    laps = laps,
                    onToggleStartPause = onToggleStopwatch,
                    onLapOrReset = onLapOrResetStopwatch,
                    onSelectTab = ::selectTab,
                    onHome = onCloseApp,
                    onSettings = { onRouteChange(ClockRoute.Settings) },
                )
            }

            ClockRoute.Bedtime -> {
                ClockBedtimeV5Screen(
                    config = bedtimeConfig,
                    recentSleepSubtitle = "No sleep data yet",
                    startWeekOn = settings.startWeekOn,
                    onEditBedtime = {
                        bedtimeBuffer = AlarmDigitBuffer.fromTime(bedtimeConfig.bedtimeHour, bedtimeConfig.bedtimeMinute)
                        onRouteChange(ClockRoute.BedtimeTimePicker(editingWakeUp = false))
                    },
                    onEditWakeUp = {
                        bedtimeBuffer = AlarmDigitBuffer.fromTime(bedtimeConfig.wakeHour, bedtimeConfig.wakeMinute)
                        onRouteChange(ClockRoute.BedtimeTimePicker(editingWakeUp = true))
                    },
                    onToggleDay = { day ->
                        val next = if (day in bedtimeConfig.daysOfWeek) {
                            bedtimeConfig.daysOfWeek - day
                        } else {
                            bedtimeConfig.daysOfWeek + day
                        }
                        onUpdateBedtime(bedtimeConfig.copy(daysOfWeek = next))
                    },
                    onBedtimeModeChange = { onUpdateBedtime(bedtimeConfig.copy(bedtimeMode = it)) },
                    onSunriseAlarmChange = { onUpdateBedtime(bedtimeConfig.copy(sunriseAlarm = it)) },
                    onWindDownChange = { onUpdateBedtime(bedtimeConfig.copy(windDownReminder = it)) },
                    onClickSleepSounds = {},
                    onClickRecentSleep = {},
                    onSelectTab = ::selectTab,
                    onHome = onCloseApp,
                    onSettings = { onRouteChange(ClockRoute.Settings) },
                )
            }

            ClockRoute.Settings -> {
                ClockSettingsV5Screen(
                    settings = settings,
                    homeTimeZoneLabel = AlarmSchedule.displayZoneCity(homeZone),
                    alarmVolumePercent = alarmVolumePercent,
                    onAutoHomeClockChange = { onUpdateSettings(settings.copy(autoHomeClock = it)) },
                    onClickStyle = {},
                    onClickHomeTimeZone = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.HOME_TIME_ZONE)) },
                    onClickChangeDateTime = onOpenSystemDateTimeSettings,
                    onClickSilenceAfter = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.SILENCE_AFTER)) },
                    onClickSnoozeLength = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.SNOOZE_LENGTH)) },
                    onAlarmVolumeChange = onAlarmVolumeChange,
                    onClickGradualVolume = {},
                    onClickVolumeButtons = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.VOLUME_BUTTONS)) },
                    onClickStartWeekOn = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.START_WEEK_ON)) },
                    onUpcomingAlarmNotifChange = { onUpdateSettings(settings.copy(upcomingAlarmNotification = it)) },
                    onClickTimerSound = { onRouteChange(ClockRoute.OptionPicker(ClockOptionKind.TIMER_SOUND)) },
                    onTimerVibrateChange = { onUpdateSettings(settings.copy(timerVibrate = it)) },
                    onClickScreenSaver = {},
                    onBack = { onRouteChange(routeForTab(lastTab)) },
                )
            }

            is ClockRoute.AlarmEditor -> {
                ClockAlarmEditV5Screen(
                    isNew = draftAlarmId == null,
                    buffer = draftBuffer,
                    selectedDays = draftDays,
                    labelState = draftLabelState,
                    sound = draftSound,
                    snoozeMinutes = draftSnooze,
                    vibrate = draftVibrate,
                    startWeekOn = settings.startWeekOn,
                    onDigit = {
                        draftBuffer = draftBuffer.append(it)
                        draftOnceEpochDay = null
                    },
                    onErase = {
                        draftBuffer = draftBuffer.erase()
                        draftOnceEpochDay = null
                    },
                    onToggleDay = { day ->
                        draftDays = if (day in draftDays) draftDays - day else draftDays + day
                        if (draftDays.isNotEmpty()) draftOnceEpochDay = null
                    },
                    onCycleSound = {
                        val all = AlarmSound.entries
                        draftSound = all[(all.indexOf(draftSound) + 1) % all.size]
                    },
                    onCycleSnooze = {
                        val idx = SNOOZE_OPTIONS.indexOf(draftSnooze)
                        draftSnooze = SNOOZE_OPTIONS[(idx + 1) % SNOOZE_OPTIONS.size]
                    },
                    onVibrateChange = { draftVibrate = it },
                    onDelete = draftAlarmId?.let { id ->
                        {
                            onDeleteAlarm(id)
                            onRouteChange(ClockRoute.Alarms)
                        }
                    },
                    onSave = {
                        if (draftBuffer.isValid) {
                            val saved = Alarm(
                                id = draftAlarmId ?: 0L,
                                hour = draftBuffer.hour,
                                minute = draftBuffer.minute,
                                daysOfWeek = draftDays,
                                label = draftLabelState.text.toString().trim(),
                                sound = draftSound,
                                snoozeMinutes = draftSnooze,
                                enabled = true,
                                snoozedUntilMillis = null,
                                onceEpochDay = if (draftDays.isEmpty()) draftOnceEpochDay else null,
                                vibrate = draftVibrate,
                            )
                            onSaveAlarm(saved)
                            onRouteChange(ClockRoute.Alarms)
                        }
                    },
                    onClose = { onRouteChange(ClockRoute.Alarms) },
                )
            }

            is ClockRoute.BedtimeTimePicker -> {
                ClockTimePickerV5Screen(
                    title = if (route.editingWakeUp) "Wake up time" else "Bedtime",
                    buffer = bedtimeBuffer,
                    onDigit = { bedtimeBuffer = bedtimeBuffer.append(it) },
                    onErase = { bedtimeBuffer = bedtimeBuffer.erase() },
                    onSave = {
                        if (bedtimeBuffer.isValid) {
                            val updated = if (route.editingWakeUp) {
                                bedtimeConfig.copy(wakeHour = bedtimeBuffer.hour, wakeMinute = bedtimeBuffer.minute)
                            } else {
                                bedtimeConfig.copy(bedtimeHour = bedtimeBuffer.hour, bedtimeMinute = bedtimeBuffer.minute)
                            }
                            onUpdateBedtime(updated)
                            onRouteChange(ClockRoute.Bedtime)
                        }
                    },
                    onBack = { onRouteChange(ClockRoute.Bedtime) },
                )
            }

            is ClockRoute.OptionPicker -> {
                when (route.kind) {
                    ClockOptionKind.ALARM_RINGTONE -> {
                        val alarm = alarms.firstOrNull { it.id == ringtoneTargetAlarmId }
                        val currentSound = alarm?.sound ?: AlarmSound.BELL
                        ClockOptionPickerV5Screen(
                            title = "Ringtone",
                            options = AlarmSound.entries.map { it.displayName to null },
                            selectedIndex = AlarmSound.entries.indexOf(currentSound).coerceAtLeast(0),
                            onSelect = { idx ->
                                if (alarm != null) {
                                    onSaveAlarm(alarm.copy(sound = AlarmSound.entries[idx]))
                                }
                                onRouteChange(ClockRoute.Alarms)
                            },
                            onBack = { onRouteChange(ClockRoute.Alarms) },
                        )
                    }

                    ClockOptionKind.HOME_TIME_ZONE -> {
                        val options = WORLD_CITY_CATALOG.map { city ->
                            city.name to AlarmSchedule.formatCityZoneSubtitle(city, nowWallMillis)
                        }
                        val currentZoneId = homeZone.id
                        val selected = WORLD_CITY_CATALOG.indexOfFirst { it.zoneId == currentZoneId }
                        ClockOptionPickerV5Screen(
                            title = "Home time zone",
                            options = options,
                            selectedIndex = selected,
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(homeTimeZoneId = WORLD_CITY_CATALOG[idx].zoneId))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }

                    ClockOptionKind.SILENCE_AFTER -> {
                        ClockOptionPickerV5Screen(
                            title = "Silence after",
                            options = SILENCE_AFTER_OPTIONS.map { mins ->
                                (if (mins == 0) "Never" else "$mins minutes") to null
                            },
                            selectedIndex = SILENCE_AFTER_OPTIONS.indexOf(settings.silenceAfterMinutes).coerceAtLeast(0),
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(silenceAfterMinutes = SILENCE_AFTER_OPTIONS[idx]))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }

                    ClockOptionKind.SNOOZE_LENGTH -> {
                        ClockOptionPickerV5Screen(
                            title = "Snooze length",
                            options = SNOOZE_OPTIONS.map { "$it minutes" to null },
                            selectedIndex = SNOOZE_OPTIONS.indexOf(settings.defaultSnoozeMinutes).coerceAtLeast(0),
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(defaultSnoozeMinutes = SNOOZE_OPTIONS[idx]))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }

                    ClockOptionKind.VOLUME_BUTTONS -> {
                        ClockOptionPickerV5Screen(
                            title = "Volume buttons",
                            options = VolumeButtonAction.entries.map { it.displayName to null },
                            selectedIndex = VolumeButtonAction.entries.indexOf(settings.volumeButtonAction).coerceAtLeast(0),
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(volumeButtonAction = VolumeButtonAction.entries[idx]))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }

                    ClockOptionKind.START_WEEK_ON -> {
                        ClockOptionPickerV5Screen(
                            title = "Start week on",
                            options = START_WEEK_OPTIONS.map { it.fullEnglishName() to null },
                            selectedIndex = START_WEEK_OPTIONS.indexOf(settings.startWeekOn).coerceAtLeast(0),
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(startWeekOn = START_WEEK_OPTIONS[idx]))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }

                    ClockOptionKind.TIMER_SOUND -> {
                        ClockOptionPickerV5Screen(
                            title = "Timer sound",
                            options = AlarmSound.entries.map { it.displayName to null },
                            selectedIndex = AlarmSound.entries.indexOf(settings.timerSound).coerceAtLeast(0),
                            onSelect = { idx ->
                                onUpdateSettings(settings.copy(timerSound = AlarmSound.entries[idx]))
                                onRouteChange(ClockRoute.Settings)
                            },
                            onBack = { onRouteChange(ClockRoute.Settings) },
                        )
                    }
                }
            }
        }
    }
}
