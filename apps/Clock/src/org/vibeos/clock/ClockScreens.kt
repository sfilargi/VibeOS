/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Keypad
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.LargeFigure
import org.vibeos.rams.design.Light
import org.vibeos.rams.design.LightButton
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.SwitchRow
import java.time.DayOfWeek
import java.time.ZoneId

/** Navigation routes within [ClockApp]. */
sealed interface ClockRoute {
    data object Alarms : ClockRoute
    data class AlarmEditor(val alarmId: Long?) : ClockRoute
    data class AlarmDetails(
        val alarmId: Long?,
        val buffer: AlarmDigitBuffer,
        val days: Set<DayOfWeek>,
        val label: String,
        val sound: AlarmSound,
        val snoozeMinutes: Int,
        val enabled: Boolean,
        val onceEpochDay: Long?,
    ) : ClockRoute
    data object Timer : ClockRoute
    data object Stopwatch : ClockRoute
}

private val DURATION_UNITS = listOf("hours", "minutes", "seconds")

/**
 * Top-level stateful RamsClock host inside [RamsScreen].
 */
@Composable
fun ClockApp(
    alarms: List<Alarm>,
    timerState: TimerState,
    stopwatchState: StopwatchState,
    route: ClockRoute,
    nowWallMillis: Long,
    nowElapsedRealtime: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onRouteChange: (ClockRoute) -> Unit,
    onToggleAlarm: (Long, Boolean) -> Unit,
    onSaveAlarm: (Alarm) -> Unit,
    onDeleteAlarm: (Long) -> Unit,
    onStartTimer: (Long) -> Unit,
    onStopTimer: () -> Unit,
    onStartStopwatch: () -> Unit,
    onStopStopwatch: () -> Unit,
    onResetStopwatch: () -> Unit,
    onCloseApp: () -> Unit,
) {
    var timerDraft by remember { mutableStateOf(TimerDigitBuffer()) }

    // Draft state for alarm editor preserved across AlarmEditor <-> AlarmDetails transitions.
    var draftAlarmId by remember { mutableStateOf<Long?>(null) }
    var draftBuffer by remember { mutableStateOf(AlarmDigitBuffer()) }
    var draftDays by remember { mutableStateOf<Set<DayOfWeek>>(emptySet()) }
    var draftLabel by remember { mutableStateOf("") }
    var draftSound by remember { mutableStateOf(AlarmSound.BELL) }
    var draftSnooze by remember { mutableIntStateOf(10) }
    var draftEnabled by remember { mutableStateOf(true) }
    var draftOnceEpochDay by remember { mutableStateOf<Long?>(null) }

    fun openEditor(alarm: Alarm?) {
        if (alarm != null) {
            draftAlarmId = alarm.id
            draftBuffer = AlarmDigitBuffer.fromTime(alarm.hour, alarm.minute)
            draftDays = alarm.daysOfWeek
            draftLabel = alarm.label
            draftSound = alarm.sound
            draftSnooze = alarm.snoozeMinutes
            draftEnabled = alarm.enabled
            draftOnceEpochDay = alarm.onceEpochDay
            onRouteChange(ClockRoute.AlarmEditor(alarm.id))
        } else {
            draftAlarmId = null
            draftBuffer = AlarmDigitBuffer()
            draftDays = emptySet()
            draftLabel = ""
            draftSound = AlarmSound.BELL
            draftSnooze = 10
            draftEnabled = true
            draftOnceEpochDay = null
            onRouteChange(ClockRoute.AlarmEditor(null))
        }
    }

    BackHandler(enabled = route !is ClockRoute.Alarms) {
        when (route) {
            is ClockRoute.AlarmDetails -> onRouteChange(ClockRoute.AlarmEditor(route.alarmId))
            else -> onRouteChange(ClockRoute.Alarms)
        }
    }

    RamsScreen {
        when (route) {
            is ClockRoute.Alarms -> {
                ClockAlarmsContent(
                    alarms = alarms,
                    nowMillis = nowWallMillis,
                    zone = zone,
                    onToggleAlarm = onToggleAlarm,
                    onOpenAlarm = { id -> openEditor(alarms.firstOrNull { it.id == id }) },
                    onNewAlarm = { openEditor(null) },
                    onOpenTimer = { onRouteChange(ClockRoute.Timer) },
                    onOpenStopwatch = { onRouteChange(ClockRoute.Stopwatch) },
                    onClose = onCloseApp,
                )
            }

            is ClockRoute.AlarmEditor -> {
                val previewAlarm = Alarm(
                    id = draftAlarmId ?: -1L,
                    hour = draftBuffer.hour.coerceIn(0, 23),
                    minute = draftBuffer.minute.coerceIn(0, 59),
                    daysOfWeek = draftDays,
                    label = draftLabel,
                    sound = draftSound,
                    snoozeMinutes = draftSnooze,
                    enabled = draftEnabled,
                    onceEpochDay = draftOnceEpochDay,
                )
                ClockAlarmEditorContent(
                    buffer = draftBuffer,
                    selectedDays = draftDays,
                    alarmForDetails = previewAlarm,
                    canDelete = draftAlarmId != null,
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
                    onOpenDetails = {
                        onRouteChange(
                            ClockRoute.AlarmDetails(
                                alarmId = draftAlarmId,
                                buffer = draftBuffer,
                                days = draftDays,
                                label = draftLabel,
                                sound = draftSound,
                                snoozeMinutes = draftSnooze,
                                enabled = draftEnabled,
                                onceEpochDay = draftOnceEpochDay,
                            ),
                        )
                    },
                    onDelete = {
                        draftAlarmId?.let { onDeleteAlarm(it) }
                        onRouteChange(ClockRoute.Alarms)
                    },
                    onSave = {
                        if (draftBuffer.isValid) {
                            onSaveAlarm(
                                Alarm(
                                    id = draftAlarmId ?: 0L,
                                    hour = draftBuffer.hour,
                                    minute = draftBuffer.minute,
                                    daysOfWeek = draftDays,
                                    label = draftLabel.trim(),
                                    sound = draftSound,
                                    snoozeMinutes = draftSnooze,
                                    enabled = true,
                                    snoozedUntilMillis = null,
                                    onceEpochDay = if (draftDays.isEmpty()) draftOnceEpochDay else null,
                                ),
                            )
                            onRouteChange(ClockRoute.Alarms)
                        }
                    },
                    onBack = { onRouteChange(ClockRoute.Alarms) },
                )
            }

            is ClockRoute.AlarmDetails -> {
                ClockAlarmDetailsContent(
                    label = draftLabel,
                    sound = draftSound,
                    snoozeMinutes = draftSnooze,
                    onLabelChange = { draftLabel = it },
                    onSoundChange = { draftSound = it },
                    onSnoozeChange = { draftSnooze = it },
                    onBack = { onRouteChange(ClockRoute.AlarmEditor(route.alarmId)) },
                    onDone = { onRouteChange(ClockRoute.AlarmEditor(route.alarmId)) },
                )
            }

            is ClockRoute.Timer -> {
                when (timerState) {
                    TimerState.Idle -> {
                        ClockTimerSetContent(
                            buffer = timerDraft,
                            onDigit = { timerDraft = timerDraft.append(it) },
                            onErase = { timerDraft = timerDraft.erase() },
                            onStart = {
                                if (timerDraft.isValid) {
                                    val millis = timerDraft.totalMillis
                                    timerDraft = TimerDigitBuffer()
                                    onStartTimer(millis)
                                }
                            },
                            onBack = { onRouteChange(ClockRoute.Alarms) },
                        )
                    }

                    is TimerState.Running -> {
                        val remaining = timerState.remainingMillis(nowElapsedRealtime)
                        ClockTimerRunningContent(
                            remainingMillis = remaining,
                            ringsAtWallMillis = timerState.ringsAtWallMillis,
                            zone = zone,
                            onStop = onStopTimer,
                            onBack = { onRouteChange(ClockRoute.Alarms) },
                        )
                    }
                }
            }

            is ClockRoute.Stopwatch -> {
                ClockStopwatchContent(
                    state = stopwatchState,
                    nowElapsedRealtime = nowElapsedRealtime,
                    zone = zone,
                    onStart = onStartStopwatch,
                    onStop = onStopStopwatch,
                    onReset = onResetStopwatch,
                    onBack = { onRouteChange(ClockRoute.Alarms) },
                )
            }
        }
    }
}

/**
 * Main Clock screen (`clock-alarms` and `clock-alarms-empty`).
 */
@Composable
fun ColumnScope.ClockAlarmsContent(
    alarms: List<Alarm>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onToggleAlarm: (Long, Boolean) -> Unit = { _, _ -> },
    onOpenAlarm: (Long) -> Unit = {},
    onNewAlarm: () -> Unit = {},
    onOpenTimer: () -> Unit = {},
    onOpenStopwatch: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Clock", close = true, onClose = onClose)

    if (alarms.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No alarms.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ClockPair(onOpenTimer = onOpenTimer, onOpenStopwatch = onOpenStopwatch)
        Footer {
            Spacer(Modifier.weight(1f))
            ForwardButton("New alarm", onClick = onNewAlarm)
        }
        return
    }

    val next = AlarmSchedule.nextUpcomingAlarm(alarms, nowMillis, zone)
    if (next != null) {
        Spacer(Modifier.height(12.dp))
        Row {
            Label("Next", Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
            Label(
                AlarmSchedule.formatNextSummary(next.second, nowMillis, zone),
                size = 15.sp,
                tabular = true,
            )
        }
        Spacer(Modifier.height(20.dp))
    } else {
        Spacer(Modifier.height(12.dp))
    }

    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
    ) {
        Hairline()
        alarms.forEach { alarm ->
            val subtitle = AlarmSchedule.formatAlarmSubtitle(alarm, nowMillis, zone)
            SwitchRow(
                title = alarm.formattedTime(),
                state = subtitle,
                on = alarm.enabled,
                onToggle = { enabled -> onToggleAlarm(alarm.id, enabled) },
                onOpen = { onOpenAlarm(alarm.id) },
                tabularTitle = true,
            )
            Hairline()
        }
    }

    ClockPair(onOpenTimer = onOpenTimer, onOpenStopwatch = onOpenStopwatch)
    Footer {
        Label(AlarmSchedule.formatAlarmCount(alarms.size), size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("New alarm", onClick = onNewAlarm)
    }
}

/**
 * Alarm editor screen (`clock-alarm`).
 */
@Composable
fun ColumnScope.ClockAlarmEditorContent(
    buffer: AlarmDigitBuffer,
    selectedDays: Set<DayOfWeek>,
    alarmForDetails: Alarm,
    canDelete: Boolean,
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onToggleDay: (DayOfWeek) -> Unit = {},
    onOpenDetails: () -> Unit = {},
    onDelete: () -> Unit = {},
    onSave: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header(null, back = "Clock", onBack = onBack)
    Spacer(Modifier.height(8.dp))
    LargeFigure(groups = buffer.groups, typed = buffer.typedGroups)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WEEK_DAYS_ORDERED.forEach { day ->
            LightButton(
                text = day.shortTwoLetter(),
                on = day in selectedDays,
                modifier = Modifier.weight(1f),
                onClick = { onToggleDay(day) },
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Hairline()
    val (detailsTitle, detailsState) = AlarmSchedule.formatDetailsRow(alarmForDetails)
    PageRow(title = detailsTitle, state = detailsState, onClick = onOpenDetails)
    Hairline()
    Spacer(Modifier.weight(1f))
    Keypad(
        eraseEnabled = buffer.digits.isNotEmpty(),
        onDigit = onDigit,
        onErase = onErase,
    )
    Footer {
        if (canDelete) {
            HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("Save", onClick = onSave, enabled = buffer.isValid)
    }
}

/**
 * Inner alarm details page: Label, Sound, Snooze.
 */
@Composable
fun ColumnScope.ClockAlarmDetailsContent(
    label: String,
    sound: AlarmSound,
    snoozeMinutes: Int,
    onLabelChange: (String) -> Unit = {},
    onSoundChange: (AlarmSound) -> Unit = {},
    onSnoozeChange: (Int) -> Unit = {},
    onBack: () -> Unit = {},
    onDone: () -> Unit = {},
) {
    Header("Alarm", back = "Clock", onBack = onBack)
    Spacer(Modifier.height(16.dp))
    FormField(
        label = "Label",
        text = label,
        onTextChange = onLabelChange,
        example = "Wake up",
        singleLine = true,
    )
    Choice(
        label = "Sound",
        options = AlarmSound.entries.map { it.displayName },
        chosen = AlarmSound.entries.indexOf(sound).coerceAtLeast(0),
        onChoose = { index -> onSoundChange(AlarmSound.entries[index]) },
    )
    Spacer(Modifier.height(Grid.FieldGap))
    Choice(
        label = "Snooze",
        options = SNOOZE_OPTIONS.map { "$it min" },
        chosen = SNOOZE_OPTIONS.indexOf(snoozeMinutes).let { if (it >= 0) it else 1 },
        onChoose = { index -> onSnoozeChange(SNOOZE_OPTIONS[index]) },
    )
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done", onClick = onDone)
    }
}

/**
 * Timer entry screen (`clock-timer`).
 */
@Composable
fun ColumnScope.ClockTimerSetContent(
    buffer: TimerDigitBuffer,
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onStart: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Timer", back = "Clock", onBack = onBack)
    Spacer(Modifier.height(8.dp))
    LargeFigure(
        groups = buffer.groups,
        units = DURATION_UNITS,
        typed = buffer.typedGroups,
    )
    Spacer(Modifier.weight(1f))
    Keypad(
        eraseEnabled = buffer.digits.isNotEmpty(),
        onDigit = onDigit,
        onErase = onErase,
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Start", onClick = onStart, enabled = buffer.isValid)
    }
}

/**
 * Running timer countdown screen (`clock-timer-running`).
 */
@Composable
fun ColumnScope.ClockTimerRunningContent(
    remainingMillis: Long,
    ringsAtWallMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onStop: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Timer", back = "Clock", onBack = onBack)
    Spacer(Modifier.height(8.dp))
    LargeFigure(
        groups = AlarmSchedule.formatDurationGroups(remainingMillis),
        units = DURATION_UNITS,
    )
    Spacer(Modifier.height(20.dp))
    StateLine("Rings at", AlarmSchedule.formatWallTime(ringsAtWallMillis, zone))
    Spacer(Modifier.weight(1f))
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Stop", onClick = onStop)
    }
}

/**
 * Stopwatch screen (`clock-stopwatch` and `clock-stopwatch-stopped`).
 */
@Composable
fun ColumnScope.ClockStopwatchContent(
    state: StopwatchState,
    nowElapsedRealtime: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onStart: () -> Unit = {},
    onStop: () -> Unit = {},
    onReset: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    Header("Stopwatch", back = "Clock", onBack = onBack)
    Spacer(Modifier.height(8.dp))

    val elapsedMillis = when (state) {
        StopwatchState.Idle -> 0L
        is StopwatchState.Running -> state.elapsedMillis(nowElapsedRealtime)
        is StopwatchState.Stopped -> state.elapsedMillis
    }
    LargeFigure(
        groups = AlarmSchedule.formatDurationGroups(elapsedMillis),
        units = DURATION_UNITS,
    )
    Spacer(Modifier.height(20.dp))

    when (state) {
        StopwatchState.Idle -> Unit
        is StopwatchState.Running -> {
            StateLine("Started at", AlarmSchedule.formatWallTime(state.startedAtWallMillis, zone))
        }
        is StopwatchState.Stopped -> {
            StateLine("Stopped at", AlarmSchedule.formatWallTime(state.stoppedAtWallMillis, zone))
        }
    }

    Spacer(Modifier.weight(1f))
    Footer {
        if (state is StopwatchState.Stopped) {
            HairlineButton("Reset", onClick = onReset, color = Rams.Red)
        }
        Spacer(Modifier.weight(1f))
        if (state is StopwatchState.Running) {
            ForwardButton("Stop", onClick = onStop)
        } else {
            ForwardButton("Start", onClick = onStart)
        }
    }
}

/**
 * Full-screen ringing screen (`clock-ringing`): Home's face in Home's place, lit orange lamp,
 * Snooze in `PairRow` left (for alarms), and Stop at footer right.
 */
@Composable
fun ColumnScope.ClockRingingContent(
    alert: RingingAlert,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onSnooze: (() -> Unit)? = null,
    onStop: () -> Unit = {},
) {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Label(
        AlarmSchedule.formatRingingDate(nowMillis, zone),
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Label(
        AlarmSchedule.formatWallTime(nowMillis, zone),
        Modifier.offset(x = (-4).dp),
        size = 88.sp,
        weight = FontWeight.Light,
        tabular = true,
    )
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(Grid.Text)) { Light(on = true) }
        Label(AlarmSchedule.formatRingingSubtitle(alert), size = 15.sp)
    }
    Spacer(Modifier.weight(1f))
    if (onSnooze != null) {
        PairRow(
            { HairlineButton("Snooze", onClick = onSnooze, Modifier.width(Grid.Button)) },
            {},
        )
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Stop", onClick = onStop)
    }
}

@Composable
private fun ClockPair(
    onOpenTimer: () -> Unit,
    onOpenStopwatch: () -> Unit,
) = PairRow(
    { HairlineButton("Timer", onClick = onOpenTimer, Modifier.width(Grid.Button)) },
    { HairlineButton("Stopwatch", onClick = onOpenStopwatch, Modifier.width(Grid.Button)) },
)

@Composable
private fun StateLine(label: String, time: String) =
    Label("$label $time", size = 15.sp, color = Rams.QuietInk, tabular = true)
