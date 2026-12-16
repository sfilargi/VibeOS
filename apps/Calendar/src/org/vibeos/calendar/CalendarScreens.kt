/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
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
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RamsScreen
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.SwitchRow
import org.vibeos.rams.design.TimeRow
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Navigation routes for RamsCalendar.
 */
sealed interface CalendarRoute {
    data class Month(val yearMonth: YearMonth) : CalendarRoute
    data class Day(val date: LocalDate) : CalendarRoute
    data class EventDetail(
        val eventId: Long,
        val backDate: LocalDate,
        val occurrenceStartMillis: Long? = null,
        val occurrenceEndMillis: Long? = null,
    ) : CalendarRoute
    data class Editor(val draft: EventDraft, val backDate: LocalDate?) : CalendarRoute
    data class PickDay(
        val draft: EventDraft,
        val backDate: LocalDate?,
        val viewingMonth: YearMonth,
    ) : CalendarRoute
    data class PickTime(
        val draft: EventDraft,
        val backDate: LocalDate?,
        val isEnd: Boolean,
        val buffer: TimeInputBuffer,
    ) : CalendarRoute
    data class DeletedList(val returnMonth: YearMonth) : CalendarRoute
    data class DeletedDetail(val deletedId: Long, val returnMonth: YearMonth) : CalendarRoute
    data class EraseConfirm(val returnMonth: YearMonth) : CalendarRoute
}

/**
 * Root stateful coordinator for RamsCalendar, wired to [CalendarStore].
 * All [CalendarStore] reads and writes run on [ioDispatcher] (off the main UI thread).
 */
@Composable
fun CalendarApp(
    store: CalendarStore,
    route: CalendarRoute,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    revision: Int = 0,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onRouteChange: (CalendarRoute) -> Unit,
    onDataChanged: () -> Unit,
    onCloseApp: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val today = remember(nowMillis, zone) {
        Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    }
    var deletedEvents by remember { mutableStateOf<List<CalendarEvent>>(emptyList()) }
    LaunchedEffect(store, revision) {
        deletedEvents = withContext(ioDispatcher) { store.listDeletedEvents() }
    }

    val navigateBack: () -> Unit = {
        when (route) {
            is CalendarRoute.Month -> onCloseApp()
            is CalendarRoute.Day -> onRouteChange(CalendarRoute.Month(YearMonth.from(route.date)))
            is CalendarRoute.EventDetail -> onRouteChange(CalendarRoute.Day(route.backDate))
            is CalendarRoute.Editor -> {
                if (route.backDate != null) {
                    onRouteChange(CalendarRoute.Day(route.backDate))
                } else {
                    onRouteChange(CalendarRoute.Month(YearMonth.from(route.draft.day)))
                }
            }
            is CalendarRoute.PickDay -> onRouteChange(CalendarRoute.Editor(route.draft, route.backDate))
            is CalendarRoute.PickTime -> onRouteChange(CalendarRoute.Editor(route.draft, route.backDate))
            is CalendarRoute.DeletedList -> onRouteChange(CalendarRoute.Month(route.returnMonth))
            is CalendarRoute.DeletedDetail -> onRouteChange(CalendarRoute.DeletedList(route.returnMonth))
            is CalendarRoute.EraseConfirm -> onRouteChange(CalendarRoute.DeletedList(route.returnMonth))
        }
    }

    BackHandler(onBack = navigateBack)

    RamsScreen {
        when (route) {
            is CalendarRoute.Month -> {
                var summary by remember(route.yearMonth) {
                    mutableStateOf(MonthSummary(emptySet(), 0))
                }
                var nextEvent by remember { mutableStateOf<CalendarEvent?>(null) }
                LaunchedEffect(store, route.yearMonth, zone, revision) {
                    summary = withContext(ioDispatcher) {
                        store.queryMonthSummary(route.yearMonth, zone)
                    }
                }
                LaunchedEffect(store, nowMillis, zone, revision) {
                    nextEvent = withContext(ioDispatcher) {
                        store.queryNextEvent(nowMillis, zone)
                    }
                }
                CalendarMonthContent(
                    yearMonth = route.yearMonth,
                    today = today,
                    eventDays = summary.eventDays,
                    monthEventCount = summary.eventCount,
                    nextEvent = nextEvent,
                    deletedCount = deletedEvents.size,
                    zone = zone,
                    onSelectDay = { day ->
                        onRouteChange(CalendarRoute.Day(route.yearMonth.atDay(day)))
                    },
                    onOpenNextEvent = { ev ->
                        val date = if (ev.allDay) {
                            CalendarMath.allDayStartDate(ev.startMillis)
                        } else {
                            Instant.ofEpochMilli(ev.startMillis).atZone(zone).toLocalDate()
                        }
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = date,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onPrevMonth = {
                        onRouteChange(CalendarRoute.Month(route.yearMonth.minusMonths(1)))
                    },
                    onNextMonth = {
                        onRouteChange(CalendarRoute.Month(route.yearMonth.plusMonths(1)))
                    },
                    onNewEvent = {
                        val defaultDay = if (YearMonth.from(today) == route.yearMonth) {
                            today
                        } else {
                            route.yearMonth.atDay(1)
                        }
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = EventDraft(day = defaultDay),
                                backDate = null,
                            ),
                        )
                    },
                    onOpenDeleted = {
                        onRouteChange(CalendarRoute.DeletedList(route.yearMonth))
                    },
                    onClose = onCloseApp,
                )
            }

            is CalendarRoute.Day -> {
                var dayEvents by remember(route.date) { mutableStateOf<List<CalendarEvent>>(emptyList()) }
                LaunchedEffect(store, route.date, zone, revision) {
                    dayEvents = withContext(ioDispatcher) {
                        store.queryDayEvents(route.date, zone)
                    }
                }
                CalendarDayContent(
                    date = route.date,
                    events = dayEvents,
                    nowMillis = nowMillis,
                    zone = zone,
                    onBack = navigateBack,
                    onClose = onCloseApp,
                    onSelectEvent = { ev ->
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = route.date,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onPrevDay = {
                        onRouteChange(CalendarRoute.Day(route.date.minusDays(1)))
                    },
                    onNextDay = {
                        onRouteChange(CalendarRoute.Day(route.date.plusDays(1)))
                    },
                    onNewEvent = {
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = EventDraft(day = route.date),
                                backDate = route.date,
                            ),
                        )
                    },
                )
            }

            is CalendarRoute.EventDetail -> {
                var masterEvent by remember(route.eventId) { mutableStateOf<CalendarEvent?>(null) }
                var eventLoaded by remember(route.eventId, revision) { mutableStateOf(false) }
                LaunchedEffect(store, route.eventId, revision) {
                    masterEvent = withContext(ioDispatcher) { store.queryEventById(route.eventId) }
                    eventLoaded = true
                }
                val loaded = masterEvent
                if (loaded == null && eventLoaded) {
                    CalendarDayContent(
                        date = route.backDate,
                        events = emptyList(),
                        nowMillis = nowMillis,
                        zone = zone,
                        onBack = { onRouteChange(CalendarRoute.Month(YearMonth.from(route.backDate))) },
                        onClose = onCloseApp,
                    )
                } else if (loaded != null) {
                    val displayEvent = if (route.occurrenceStartMillis != null && route.occurrenceEndMillis != null) {
                        loaded.copy(
                            startMillis = route.occurrenceStartMillis,
                            endMillis = route.occurrenceEndMillis,
                        )
                    } else {
                        loaded
                    }
                    CalendarEventContent(
                        event = displayEvent,
                        backLabel = CalendarMath.formatDayHeader(route.backDate),
                        zone = zone,
                        onBack = navigateBack,
                        onClose = onCloseApp,
                        onEdit = {
                            val draft = CalendarMath.draftFromEvent(loaded, zone)
                            onRouteChange(CalendarRoute.Editor(draft = draft, backDate = route.backDate))
                        },
                        onDelete = {
                            scope.launch {
                                val deleted = withContext(ioDispatcher) {
                                    store.softDeleteEvent(loaded, nowMillis)
                                }
                                if (deleted) {
                                    onDataChanged()
                                    onRouteChange(CalendarRoute.Day(route.backDate))
                                }
                            }
                        },
                    )
                }
            }

            is CalendarRoute.Editor -> {
                val backLabel = route.backDate?.let { CalendarMath.formatDayHeader(it) } ?: "Calendar"
                CalendarEditorContent(
                    draft = route.draft,
                    backLabel = backLabel,
                    onDraftChange = { updated ->
                        onRouteChange(route.copy(draft = updated))
                    },
                    onPickDay = {
                        onRouteChange(
                            CalendarRoute.PickDay(
                                draft = route.draft,
                                backDate = route.backDate,
                                viewingMonth = YearMonth.from(route.draft.day),
                            ),
                        )
                    },
                    onPickStart = {
                        onRouteChange(
                            CalendarRoute.PickTime(
                                draft = route.draft,
                                backDate = route.backDate,
                                isEnd = false,
                                buffer = TimeInputBuffer.fromTime(
                                    route.draft.startHour,
                                    route.draft.startMinute,
                                ),
                            ),
                        )
                    },
                    onPickEnd = {
                        onRouteChange(
                            CalendarRoute.PickTime(
                                draft = route.draft,
                                backDate = route.backDate,
                                isEnd = true,
                                buffer = TimeInputBuffer.fromTime(
                                    route.draft.endHour,
                                    route.draft.endMinute,
                                ),
                            ),
                        )
                    },
                    onSave = {
                        val draftToSave = route.draft
                        if (draftToSave.canSave) {
                            scope.launch {
                                withContext(ioDispatcher) { store.saveEvent(draftToSave, zone) }
                                onDataChanged()
                                onRouteChange(CalendarRoute.Day(draftToSave.day))
                            }
                        }
                    },
                    onBack = navigateBack,
                    onClose = onCloseApp,
                )
            }

            is CalendarRoute.PickDay -> {
                var summary by remember(route.viewingMonth) {
                    mutableStateOf(MonthSummary(emptySet(), 0))
                }
                LaunchedEffect(store, route.viewingMonth, zone, revision) {
                    summary = withContext(ioDispatcher) {
                        store.queryMonthSummary(route.viewingMonth, zone)
                    }
                }
                val editorTitle = if (route.draft.editingEventId != null) "Edit" else "New event"
                CalendarPickDayContent(
                    title = route.draft.title,
                    yearMonth = route.viewingMonth,
                    today = today,
                    chosenDate = route.draft.day,
                    eventDays = summary.eventDays,
                    backLabel = editorTitle,
                    onChooseDay = { day ->
                        val picked = route.viewingMonth.atDay(day)
                        onRouteChange(route.copy(draft = route.draft.copy(day = picked)))
                    },
                    onPrevMonth = {
                        onRouteChange(route.copy(viewingMonth = route.viewingMonth.minusMonths(1)))
                    },
                    onNextMonth = {
                        onRouteChange(route.copy(viewingMonth = route.viewingMonth.plusMonths(1)))
                    },
                    onDone = {
                        onRouteChange(CalendarRoute.Editor(route.draft, route.backDate))
                    },
                    onBack = navigateBack,
                    onClose = onCloseApp,
                )
            }

            is CalendarRoute.PickTime -> {
                val editorTitle = if (route.draft.editingEventId != null) "Edit" else "New event"
                CalendarTimePickerContent(
                    isEnd = route.isEnd,
                    title = route.draft.title,
                    day = route.draft.day,
                    buffer = route.buffer,
                    backLabel = editorTitle,
                    onDigit = { digit ->
                        onRouteChange(route.copy(buffer = route.buffer.appendDigit(digit)))
                    },
                    onErase = {
                        onRouteChange(route.copy(buffer = route.buffer.erase()))
                    },
                    onDone = {
                        if (route.buffer.isValid) {
                            val updatedDraft = if (route.isEnd) {
                                route.draft.copy(
                                    endHour = route.buffer.hour,
                                    endMinute = route.buffer.minute,
                                )
                            } else {
                                route.draft.copy(
                                    startHour = route.buffer.hour,
                                    startMinute = route.buffer.minute,
                                )
                            }
                            onRouteChange(CalendarRoute.Editor(updatedDraft, route.backDate))
                        }
                    },
                    onBack = navigateBack,
                    onClose = onCloseApp,
                )
            }

            is CalendarRoute.DeletedList -> {
                CalendarDeletedListContent(
                    deletedEvents = deletedEvents,
                    zone = zone,
                    onSelectDeleted = { ev ->
                        onRouteChange(CalendarRoute.DeletedDetail(ev.id, route.returnMonth))
                    },
                    onRequestErase = {
                        onRouteChange(CalendarRoute.EraseConfirm(route.returnMonth))
                    },
                    onBack = navigateBack,
                    onClose = onCloseApp,
                )
            }

            is CalendarRoute.DeletedDetail -> {
                val deleted = deletedEvents.firstOrNull { it.id == route.deletedId }
                if (deleted == null) {
                    CalendarDeletedListContent(
                        deletedEvents = deletedEvents,
                        zone = zone,
                        onBack = { onRouteChange(CalendarRoute.Month(route.returnMonth)) },
                        onClose = onCloseApp,
                    )
                } else {
                    CalendarDeletedDetailContent(
                        event = deleted,
                        zone = zone,
                        onPutBack = {
                            scope.launch {
                                val remaining = withContext(ioDispatcher) {
                                    store.putBackDeletedEvent(deleted.id, zone)
                                    store.listDeletedEvents()
                                }
                                deletedEvents = remaining
                                onDataChanged()
                                if (remaining.isEmpty()) {
                                    onRouteChange(CalendarRoute.Month(route.returnMonth))
                                } else {
                                    onRouteChange(CalendarRoute.DeletedList(route.returnMonth))
                                }
                            }
                        },
                        onBack = navigateBack,
                        onClose = onCloseApp,
                    )
                }
            }

            is CalendarRoute.EraseConfirm -> {
                CalendarEraseContent(
                    deletedCount = deletedEvents.size,
                    onEraseAll = {
                        scope.launch {
                            withContext(ioDispatcher) { store.eraseAllDeletedEvents() }
                            deletedEvents = emptyList()
                            onDataChanged()
                            onRouteChange(CalendarRoute.Month(route.returnMonth))
                        }
                    },
                    onBack = navigateBack,
                    onClose = onCloseApp,
                )
            }
        }
    }
}

/**
 * Month view (`calendar-month`): `Next` commitment line, Monday-first table, month-stepping PairRow,
 * event count, and `New event` forward act.
 */
@Composable
fun ColumnScope.CalendarMonthContent(
    yearMonth: YearMonth,
    today: LocalDate,
    eventDays: Set<Int>,
    monthEventCount: Int,
    nextEvent: CalendarEvent?,
    deletedCount: Int = 0,
    zone: ZoneId = ZoneId.systemDefault(),
    onSelectDay: (Int) -> Unit = {},
    onOpenNextEvent: (CalendarEvent) -> Unit = {},
    onPrevMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onNewEvent: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val todayInMonth = if (YearMonth.from(today) == yearMonth) today.dayOfMonth else null
    val prevMonth = yearMonth.minusMonths(1)
    val nextMonth = yearMonth.plusMonths(1)

    Header("Calendar", onClose = onClose)
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = if (nextEvent != null) {
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onOpenNextEvent(nextEvent) }
        } else {
            Modifier.fillMaxWidth()
        },
    ) {
        Label("Next", Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
        if (nextEvent != null) {
            Label(
                CalendarMath.formatNextEvent(nextEvent, zone),
                size = 15.sp,
                tabular = true,
                maxLines = 1,
                ellipsis = true,
            )
        } else {
            Label("No upcoming events", size = 15.sp, color = Rams.QuietInk)
        }
    }
    Spacer(Modifier.height(20.dp))
    Hairline()
    MonthGridView(
        yearMonth = yearMonth,
        events = eventDays,
        today = todayInMonth,
        chosen = null,
        onSelectDay = onSelectDay,
    )
    if (deletedCount > 0) {
        Spacer(Modifier.height(8.dp))
        Hairline()
        PageRow(
            title = "Deleted",
            state = CalendarMath.formatEventCount(deletedCount),
            onClick = onOpenDeleted,
        )
    }
    Spacer(Modifier.weight(1f))
    PairRow(
        {
            HairlineButton(
                CalendarMath.formatMonthButton(prevMonth),
                onClick = onPrevMonth,
                modifier = Modifier.width(Grid.Button),
            )
        },
        {
            HairlineButton(
                CalendarMath.formatMonthButton(nextMonth),
                onClick = onNextMonth,
                modifier = Modifier.width(Grid.Button),
            )
        },
    )
    Footer {
        if (monthEventCount > 0) {
            Label(CalendarMath.formatEventCount(monthEventCount), size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New event", onClick = onNewEvent)
    }
}

/**
 * Day view (`calendar-day` and `calendar-day-empty`): `TimeRow` list with live `"Now, until HH:mm"`
 * wording, day-stepping PairRow, and `New event` forward act.
 */
@Composable
fun ColumnScope.CalendarDayContent(
    date: LocalDate,
    events: List<CalendarEvent>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onSelectEvent: (CalendarEvent) -> Unit = {},
    onPrevDay: () -> Unit = {},
    onNextDay: () -> Unit = {},
    onNewEvent: () -> Unit = {},
) {
    Header(CalendarMath.formatDayHeader(date), back = "Calendar", onBack = onBack, onClose = onClose)
    if (events.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No events.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
    } else {
        Column(
            Modifier
                .weight(1f)
                .clipToBounds()
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(16.dp))
            events.forEachIndexed { index, event ->
                val time = CalendarMath.formatDayEventTime(event, zone)
                val line = CalendarMath.formatDayEventLine(event, nowMillis, zone)
                CalendarDayEventRow(
                    time = time,
                    title = event.title,
                    line = line,
                    onClick = { onSelectEvent(event) },
                )
                if (index < events.lastIndex) {
                    RowLine()
                }
            }
        }
    }
    PairRow(
        {
            HairlineButton(
                CalendarMath.formatDayButton(date.minusDays(1)),
                onClick = onPrevDay,
                modifier = Modifier.width(Grid.Button),
            )
        },
        {
            HairlineButton(
                CalendarMath.formatDayButton(date.plusDays(1)),
                onClick = onNextDay,
                modifier = Modifier.width(Grid.Button),
            )
        },
    )
    Footer {
        if (events.isNotEmpty()) {
            Label(CalendarMath.formatEventCount(events.size), size = 15.sp, color = Rams.QuietInk)
        }
        Spacer(Modifier.weight(1f))
        ForwardButton("New event", onClick = onNewEvent)
    }
}

/**
 * Event detail view (`calendar-event`): untitled header, `Name`, plain facts (`When`, `Where`,
 * `With`, `Repeats`, `Alert`, `Note`), `Edit` PageRow, and red `Delete` side act at footer left.
 */
@Composable
fun ColumnScope.CalendarEventContent(
    event: CalendarEvent,
    backLabel: String,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    Header(null, back = backLabel, onBack = onBack, onClose = onClose)
    Name(event.title)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        CalendarFact("When", CalendarMath.formatEventWhen(event, zone))
        RowLine()
        if (event.location.isNotBlank()) {
            CalendarFact("Where", event.location)
            RowLine()
        }
        if (event.attendees.isNotEmpty()) {
            CalendarFact("With", event.attendees.joinToString(", "))
            RowLine()
        }
        CalendarFact("Repeats", RepeatRule.describeRrule(event.rrule))
        RowLine()
        CalendarFact("Alert", AlertOption.describeAlert(event.alertMinutes))
        RowLine()
        if (event.description.isNotBlank()) {
            CalendarFact("Note", event.description)
            RowLine()
        }
        PageRow("Edit", "Change any of it", onClick = onEdit)
        Hairline()
    }
    Footer {
        HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
    }
}

/**
 * New / Edit event form (`calendar-new`, `calendar-new-empty`): filled `FormField`s, `Day` / `Starts`
 * / `Ends` `PageRow`s, `All day` `SwitchRow`, `Repeats` & `Alert` `Choice`s, `BackNote`, and `Save`.
 */
@Composable
fun ColumnScope.CalendarEditorContent(
    draft: EventDraft,
    backLabel: String,
    onDraftChange: (EventDraft) -> Unit = {},
    onPickDay: () -> Unit = {},
    onPickStart: () -> Unit = {},
    onPickEnd: () -> Unit = {},
    onSave: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val headerTitle = if (draft.editingEventId != null) "Edit" else "New event"
    Header(headerTitle, back = backLabel, onBack = onBack, onClose = onClose)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(16.dp))
        FormField(
            label = "Title",
            text = draft.title,
            onTextChange = { onDraftChange(draft.copy(title = it)) },
            example = "Haircut",
            singleLine = true,
        )
        FormField(
            label = "Place",
            text = draft.place,
            onTextChange = { onDraftChange(draft.copy(place = it)) },
            example = "Brick Lane 91",
            singleLine = true,
        )
        Hairline()
        PageRow(
            title = "Day",
            state = CalendarMath.formatDayHeader(draft.day),
            onClick = onPickDay,
        )
        Hairline()
        SwitchRow(
            title = "All day",
            state = if (draft.allDay) "Runs for the whole day" else "Starts and ends at set times",
            on = draft.allDay,
            onToggle = { onDraftChange(draft.copy(allDay = it)) },
        )
        if (!draft.allDay) {
            Hairline()
            PageRow(
                title = "Starts",
                state = CalendarMath.formatTime(draft.startHour, draft.startMinute),
                onClick = onPickStart,
            )
            Hairline()
            PageRow(
                title = "Ends",
                state = CalendarMath.formatTime(draft.endHour, draft.endMinute),
                onClick = onPickEnd,
            )
        }
        Hairline()
        Spacer(Modifier.height(20.dp))
        Choice(
            label = "Repeats",
            options = RepeatRule.choiceLabels,
            chosen = draft.repeat.ordinal,
            onChoose = {
                onDraftChange(draft.copy(repeat = RepeatRule.fromIndex(it), repeatModified = true))
            },
        )
        Spacer(Modifier.height(20.dp))
        Hairline()
        Spacer(Modifier.height(20.dp))
        Choice(
            label = "Alert",
            options = AlertOption.choiceLabels,
            chosen = draft.alert.ordinal,
            onChoose = {
                onDraftChange(draft.copy(alert = AlertOption.fromIndex(it), alertModified = true))
            },
        )
        Spacer(Modifier.height(20.dp))
        Hairline()
        Spacer(Modifier.height(12.dp))
        BackNote("Back leaves the calendar as it was.")
    }
    Footer {
        Spacer(Modifier.weight(1f))
        if (draft.canSave) {
            ForwardButton("Save", onClick = onSave)
        } else {
            HairlineButton("Save", onClick = {}, color = Rams.QuietInk)
        }
    }
}

/**
 * Start / End time keypad screen (`calendar-starts`): `LargeFigure` filled right-to-left under
 * `Header("Starts"/"Ends")`, unified 5-row `Keypad`, and `Done` at footer right.
 */
@Composable
fun ColumnScope.CalendarTimePickerContent(
    isEnd: Boolean,
    title: String,
    day: LocalDate,
    buffer: TimeInputBuffer,
    backLabel: String = "New event",
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onDone: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header(if (isEnd) "Ends" else "Starts", back = backLabel, onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(8.dp))
    LargeFigure(groups = buffer.groups, typed = buffer.typedGroups)
    Spacer(Modifier.height(20.dp))
    Label(
        CalendarMath.formatTimePickerSubtitle(title, day),
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.weight(1f))
    Keypad(
        starHash = false,
        erase = true,
        eraseEnabled = buffer.canErase,
        onDigit = onDigit,
        onErase = onErase,
    )
    Footer {
        Spacer(Modifier.weight(1f))
        if (buffer.isValid) {
            ForwardButton("Done", onClick = onDone)
        } else {
            HairlineButton("Done", onClick = {}, color = Rams.QuietInk)
        }
    }
}

/**
 * Day picker screen (`calendar-pick-day`): month table with `Light(true)` left of the chosen day,
 * month-stepping PairRow, and `Done` at footer right.
 */
@Composable
fun ColumnScope.CalendarPickDayContent(
    title: String,
    yearMonth: YearMonth,
    today: LocalDate,
    chosenDate: LocalDate,
    eventDays: Set<Int>,
    backLabel: String = "New event",
    onChooseDay: (Int) -> Unit = {},
    onPrevMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onDone: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val todayInMonth = if (YearMonth.from(today) == yearMonth) today.dayOfMonth else null
    val chosenInMonth = if (YearMonth.from(chosenDate) == yearMonth) chosenDate.dayOfMonth else null
    val prevMonth = yearMonth.minusMonths(1)
    val nextMonth = yearMonth.plusMonths(1)

    Header("Day", back = backLabel, onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(12.dp))
    Label(title.trim().ifEmpty { "New event" }, size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(20.dp))
    Hairline()
    MonthGridView(
        yearMonth = yearMonth,
        events = eventDays,
        today = todayInMonth,
        chosen = chosenInMonth,
        onSelectDay = onChooseDay,
    )
    Spacer(Modifier.weight(1f))
    PairRow(
        {
            HairlineButton(
                CalendarMath.formatMonthButton(prevMonth),
                onClick = onPrevMonth,
                modifier = Modifier.width(Grid.Button),
            )
        },
        {
            HairlineButton(
                CalendarMath.formatMonthButton(nextMonth),
                onClick = onNextMonth,
                modifier = Modifier.width(Grid.Button),
            )
        },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Done", onClick = onDone)
    }
}

/**
 * Unified soft-Deleted events list (`Calendar → Deleted`).
 */
@Composable
fun ColumnScope.CalendarDeletedListContent(
    deletedEvents: List<CalendarEvent>,
    zone: ZoneId = ZoneId.systemDefault(),
    onSelectDeleted: (CalendarEvent) -> Unit = {},
    onRequestErase: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header("Deleted", back = "Calendar", onBack = onBack, onClose = onClose)
    if (deletedEvents.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No deleted events.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
    } else {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(16.dp))
            deletedEvents.forEachIndexed { index, event ->
                val dateLabel = if (event.allDay) {
                    CalendarMath.formatDayButton(CalendarMath.allDayStartDate(event.startMillis))
                } else {
                    CalendarMath.formatDayButton(
                        Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate(),
                    )
                }
                CalendarDayEventRow(
                    time = dateLabel,
                    title = event.title,
                    line = CalendarMath.formatEventWhen(event, zone),
                    onClick = { onSelectDeleted(event) },
                )
                if (index < deletedEvents.lastIndex) {
                    RowLine()
                }
            }
            Section("Erase")
            PageRow(
                title = "Erase deleted events",
                state = "Remove them for good",
                onClick = onRequestErase,
            )
            Hairline()
        }
    }
    Footer {
        if (deletedEvents.isNotEmpty()) {
            Label(CalendarMath.formatEventCount(deletedEvents.size), size = 15.sp, color = Rams.QuietInk)
        }
    }
}

/**
 * Read-only view of a soft-deleted event with `Put back` as its forward act.
 */
@Composable
fun ColumnScope.CalendarDeletedDetailContent(
    event: CalendarEvent,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    Name(event.title)
    Spacer(Modifier.height(16.dp))
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        CalendarFact("When", CalendarMath.formatEventWhen(event, zone))
        RowLine()
        if (event.location.isNotBlank()) {
            CalendarFact("Where", event.location)
            RowLine()
        }
        CalendarFact("Repeats", RepeatRule.describeRrule(event.rrule))
        RowLine()
        CalendarFact("Alert", AlertOption.describeAlert(event.alertMinutes))
        if (event.description.isNotBlank()) {
            RowLine()
            CalendarFact("Note", event.description)
        }
    }
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step-2 permanent Erase screen: states exact loss in words with filled red `Erase N events` button.
 */
@Composable
fun ColumnScope.CalendarEraseContent(
    deletedCount: Int,
    onEraseAll: () -> Unit = {},
    onBack: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val countLabel = if (deletedCount == 1) "1 deleted event" else "$deletedCount deleted events"
    val buttonLabel = if (deletedCount == 1) "Erase 1 event" else "Erase $deletedCount events"
    Header("Erase", back = "Deleted", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(28.dp))
    Label(
        "Erase $countLabel for good? They will be removed from the phone and cannot be put back.",
        size = 17.sp,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = buttonLabel,
            onClick = onEraseAll,
            color = Rams.Red,
            main = true,
        )
    }
}

@Composable
private fun MonthGridView(
    yearMonth: YearMonth,
    events: Set<Int>,
    today: Int?,
    chosen: Int?,
    onSelectDay: (Int) -> Unit,
) {
    val grid = remember(yearMonth) { CalendarMath.buildMonthGrid(yearMonth) }
    val cellHeight = if (grid.weeks.size > 5) 54.dp else 64.dp

    Label(
        CalendarMath.formatMonthTitle(yearMonth),
        Modifier.padding(top = 28.dp),
        size = 17.sp,
        weight = FontWeight.Medium,
    )
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth()) {
        CalendarMath.WEEKDAY_HEADERS.forEach { header ->
            Label(
                header,
                Modifier.weight(1f),
                size = 13.sp,
                color = Rams.QuietInk,
                weight = FontWeight.Medium,
                align = TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Hairline()
    Spacer(Modifier.height(4.dp))
    grid.weeks.forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { day ->
                DayCell(
                    day = day,
                    today = day != null && day == today,
                    hasEvents = day != null && day in events,
                    chosen = day != null && day == chosen,
                    cellHeight = cellHeight,
                    onClick = day?.let { d -> { onSelectDay(d) } },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayCell(
    day: Int?,
    today: Boolean,
    hasEvents: Boolean,
    chosen: Boolean,
    cellHeight: androidx.compose.ui.unit.Dp,
    onClick: (() -> Unit)?,
    modifier: Modifier,
) {
    val clickMod = if (day != null && onClick != null) {
        val desc = buildString {
            append(day)
            if (today) append(", today")
            if (hasEvents) append(", has events")
            if (chosen) append(", chosen")
        }
        Modifier
            .semantics { contentDescription = desc }
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(
        modifier.height(cellHeight).then(clickMod),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (day == null) return@Column
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(20.dp, 2.dp).background(if (today) Rams.Ink else Color.Transparent))
        Spacer(Modifier.height(4.dp))
        Box(contentAlignment = Alignment.Center) {
            Label(day.toString(), size = 17.sp, tabular = true)
            if (chosen) {
                Box(Modifier.align(Alignment.CenterStart).offset(x = (-14).dp)) {
                    Light(on = true)
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .size(4.dp)
                .clip(CircleShape)
                .background(if (hasEvents) Rams.Ink else Color.Transparent),
        )
    }
}

@Composable
private fun CalendarDayEventRow(
    time: String,
    title: String,
    line: String?,
    onClick: () -> Unit,
) = TimeRow(time = time, onClick = onClick) {
    Label(title, size = 17.sp, weight = FontWeight.Medium)
    if (line != null) {
        Spacer(Modifier.height(2.dp))
        Label(line, size = 15.sp, color = Rams.QuietInk, tabular = true)
    }
}

@Composable
private fun CalendarFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Label(label, Modifier.width(Grid.Text), size = 15.sp, color = Rams.QuietInk)
        Label(value, Modifier.weight(1f), size = 17.sp, tabular = true)
    }
}
