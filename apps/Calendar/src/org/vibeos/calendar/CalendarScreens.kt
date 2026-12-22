/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.CircleButton
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.RowSubtitle
import com.vibeos.ui.components.RowTitle
import com.vibeos.ui.components.RowValue
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.SwitchRow
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Which single text field is being edited on [CalendarRoute.EditField]. */
enum class EditorTextFieldKind(val title: String, val placeholder: String) {
    Location("Location", "Add location"),
    Description("Description", "Add description"),
    People("People", "Name or email, comma separated"),
    VideoLink("Video conferencing", "Meeting URL"),
    AddCalendar("Add calendar", "Calendar name"),
    ;

    companion object {
        fun fromName(name: String?): EditorTextFieldKind =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Location
    }
}

/** Which option list is being chosen on [CalendarRoute.PickOption]. */
enum class OptionPickerKind(val title: String) {
    Repeat("Repeat"),
    Alert("Notification"),
    Calendar("Calendar"),
    Availability("Show me as"),
    TimeZone("Time zone"),
    StartOfWeek("Start of the week"),
    DefaultDuration("Default event duration"),
    DefaultAlert("Default notification"),
    ;

    companion object {
        fun fromName(name: String?): OptionPickerKind =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Repeat
    }
}

/**
 * Navigation routes for VibeCalendar (VibeOS v5).
 */
sealed interface CalendarRoute {
    data class Month(
        val yearMonth: YearMonth,
        val selectedDate: LocalDate? = null,
    ) : CalendarRoute

    data class Week(val anchorDate: LocalDate) : CalendarRoute

    data class Day(val date: LocalDate) : CalendarRoute

    data class Schedule(val anchorDate: LocalDate) : CalendarRoute

    data class EventDetail(
        val eventId: Long,
        val backDate: LocalDate,
        val backTab: CalendarViewTab = CalendarViewTab.Day,
        val occurrenceStartMillis: Long? = null,
        val occurrenceEndMillis: Long? = null,
    ) : CalendarRoute

    data class Editor(
        val draft: EventDraft,
        val backDate: LocalDate? = null,
        val backTab: CalendarViewTab = CalendarViewTab.Month,
    ) : CalendarRoute

    data class Settings(
        val returnTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = LocalDate.now(),
    ) : CalendarRoute

    data class PickDay(
        val draft: EventDraft,
        val backDate: LocalDate?,
        val backTab: CalendarViewTab = CalendarViewTab.Month,
        val viewingMonth: YearMonth,
        val isEnd: Boolean = false,
    ) : CalendarRoute

    data class PickTime(
        val draft: EventDraft,
        val backDate: LocalDate?,
        val backTab: CalendarViewTab = CalendarViewTab.Month,
        val isEnd: Boolean,
        val buffer: TimeInputBuffer,
    ) : CalendarRoute

    data class EditField(
        val kind: EditorTextFieldKind,
        val draft: EventDraft? = null,
        val backDate: LocalDate? = null,
        val backTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = LocalDate.now(),
    ) : CalendarRoute

    data class PickOption(
        val kind: OptionPickerKind,
        val draft: EventDraft? = null,
        val backDate: LocalDate? = null,
        val backTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = LocalDate.now(),
    ) : CalendarRoute

    data class QuickResponses(
        val returnTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = LocalDate.now(),
    ) : CalendarRoute

    data class DeletedList(
        val returnMonth: YearMonth,
        val returnTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = returnMonth.atDay(1),
    ) : CalendarRoute

    data class DeletedDetail(
        val deletedId: Long,
        val returnMonth: YearMonth,
        val returnTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = returnMonth.atDay(1),
    ) : CalendarRoute

    data class EraseConfirm(
        val returnMonth: YearMonth,
        val returnTab: CalendarViewTab = CalendarViewTab.Month,
        val returnDate: LocalDate = returnMonth.atDay(1),
    ) : CalendarRoute
}

/**
 * Root stateful coordinator for VibeCalendar, wired to [CalendarStore] and [CalendarSettings].
 * All [CalendarStore] reads and writes run on [ioDispatcher] (off the main UI thread).
 */
@Composable
fun CalendarApp(
    store: CalendarStore,
    route: CalendarRoute,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    settings: CalendarSettings = CalendarSettings(),
    revision: Int = 0,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onRouteChange: (CalendarRoute) -> Unit,
    onSettingsChange: (CalendarSettings) -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenLocation: (String) -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onDataChanged: () -> Unit,
    onCloseApp: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val effectiveZone = remember(zone, settings.useDeviceTimeZone, settings.customTimeZoneId) {
        if (settings.useDeviceTimeZone || settings.customTimeZoneId.isBlank()) {
            zone
        } else {
            runCatching { ZoneId.of(settings.customTimeZoneId) }.getOrDefault(zone)
        }
    }
    val today = remember(nowMillis, effectiveZone) {
        Instant.ofEpochMilli(nowMillis).atZone(effectiveZone).toLocalDate()
    }
    val currentHour = remember(nowMillis, effectiveZone) {
        val t = Instant.ofEpochMilli(nowMillis).atZone(effectiveZone).toLocalTime()
        t.hour + t.minute / 60f
    }

    var deletedEvents by remember { mutableStateOf<List<CalendarEvent>>(emptyList()) }
    var calendars by remember { mutableStateOf<List<CalendarAccount>>(emptyList()) }
    LaunchedEffect(store, revision) {
        deletedEvents = withContext(ioDispatcher) { store.listDeletedEvents() }
        calendars = withContext(ioDispatcher) { store.queryCalendars() }
    }

    fun routeForTab(tab: CalendarViewTab, date: LocalDate): CalendarRoute = when (tab) {
        CalendarViewTab.Schedule -> CalendarRoute.Schedule(date)
        CalendarViewTab.Day -> CalendarRoute.Day(date)
        CalendarViewTab.Week -> CalendarRoute.Week(date)
        CalendarViewTab.Month -> CalendarRoute.Month(YearMonth.from(date), selectedDate = date)
    }

    fun newDraftForDate(date: LocalDate): EventDraft {
        val defaultCal = calendars.firstOrNull { it.writable && it.isPrimary }
            ?: calendars.firstOrNull { it.writable }
        val startHour = 9
        val endTotalMin = startHour * 60 + settings.defaultDurationMinutes
        val endHour = (endTotalMin / 60).coerceIn(0, 23)
        val endMin = endTotalMin % 60
        return EventDraft(
            day = date,
            startHour = startHour,
            startMinute = 0,
            endHour = endHour,
            endMinute = endMin,
            alert = settings.defaultAlert,
            calendarId = defaultCal?.id,
            calendarName = defaultCal?.displayName.orEmpty(),
            timeZoneId = effectiveZone.id,
        )
    }

    val navigateBack: () -> Unit = {
        when (route) {
            is CalendarRoute.Month,
            is CalendarRoute.Week,
            is CalendarRoute.Day,
            is CalendarRoute.Schedule,
            -> onCloseApp()
            is CalendarRoute.EventDetail -> onRouteChange(routeForTab(route.backTab, route.backDate))
            is CalendarRoute.Editor -> {
                val targetDate = route.backDate ?: route.draft.day
                onRouteChange(routeForTab(route.backTab, targetDate))
            }
            is CalendarRoute.Settings -> onRouteChange(routeForTab(route.returnTab, route.returnDate))
            is CalendarRoute.PickDay -> onRouteChange(CalendarRoute.Editor(route.draft, route.backDate, route.backTab))
            is CalendarRoute.PickTime -> onRouteChange(CalendarRoute.Editor(route.draft, route.backDate, route.backTab))
            is CalendarRoute.EditField -> {
                if (route.draft != null) {
                    onRouteChange(CalendarRoute.Editor(route.draft, route.backDate, route.backTab))
                } else {
                    onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                }
            }
            is CalendarRoute.PickOption -> {
                if (route.draft != null) {
                    onRouteChange(CalendarRoute.Editor(route.draft, route.backDate, route.backTab))
                } else {
                    onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                }
            }
            is CalendarRoute.QuickResponses -> onRouteChange(CalendarRoute.Settings(route.returnTab, route.returnDate))
            is CalendarRoute.DeletedList -> onRouteChange(CalendarRoute.Settings(route.returnTab, route.returnDate))
            is CalendarRoute.DeletedDetail -> onRouteChange(
                CalendarRoute.DeletedList(route.returnMonth, route.returnTab, route.returnDate),
            )
            is CalendarRoute.EraseConfirm -> onRouteChange(
                CalendarRoute.DeletedList(route.returnMonth, route.returnTab, route.returnDate),
            )
        }
    }

    BackHandler(onBack = navigateBack)

    VibeTheme {
        when (route) {
            is CalendarRoute.Month -> {
                val selectedDate = route.selectedDate?.takeIf { YearMonth.from(it) == route.yearMonth }
                    ?: if (YearMonth.from(today) == route.yearMonth) today else route.yearMonth.atDay(1)
                var eventsByDay by remember(route.yearMonth) {
                    mutableStateOf<Map<Int, List<CalendarEvent>>>(emptyMap())
                }
                LaunchedEffect(store, route.yearMonth, effectiveZone, settings.showDeclinedEvents, revision) {
                    eventsByDay = withContext(ioDispatcher) {
                        store.queryMonthEvents(route.yearMonth, effectiveZone, settings.showDeclinedEvents)
                    }
                }
                CalMonthScreenContent(
                    yearMonth = route.yearMonth,
                    today = today,
                    selectedDate = selectedDate,
                    eventsByDay = eventsByDay,
                    zone = effectiveZone,
                    nowMillis = nowMillis,
                    weekStart = settings.startOfWeek,
                    showWeekNumber = settings.showWeekNumber,
                    dimPastEvents = settings.dimPastEvents,
                    onSelectDate = { date ->
                        onRouteChange(CalendarRoute.Month(YearMonth.from(date), selectedDate = date))
                    },
                    onOpenEvent = { ev ->
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = selectedDate,
                                backTab = CalendarViewTab.Month,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onHome = onCloseApp,
                    onToday = { onRouteChange(CalendarRoute.Day(today)) },
                    onSettings = {
                        onRouteChange(CalendarRoute.Settings(CalendarViewTab.Month, selectedDate))
                    },
                    onSelectTab = { tab -> onRouteChange(routeForTab(tab, selectedDate)) },
                    onNewEvent = {
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = newDraftForDate(selectedDate),
                                backDate = selectedDate,
                                backTab = CalendarViewTab.Month,
                            ),
                        )
                    },
                )
            }

            is CalendarRoute.Week -> {
                val weekDates = remember(route.anchorDate, settings.startOfWeek) {
                    CalendarMath.weekDatesContaining(route.anchorDate, settings.startOfWeek)
                }
                var rangeEvents by remember(weekDates.first()) {
                    mutableStateOf<List<CalendarEvent>>(emptyList())
                }
                LaunchedEffect(store, weekDates.first(), effectiveZone, settings.showDeclinedEvents, revision) {
                    rangeEvents = withContext(ioDispatcher) {
                        store.queryRangeEvents(
                            startDate = weekDates.first(),
                            endDateInclusive = weekDates.last(),
                            zone = effectiveZone,
                            showDeclined = settings.showDeclinedEvents,
                        )
                    }
                }
                val eventsByDate = remember(rangeEvents, weekDates, effectiveZone) {
                    weekDates.associateWith { d ->
                        rangeEvents.filter { CalendarMath.eventOccursOnDate(it, d, effectiveZone) }
                    }
                }
                CalWeekScreenContent(
                    weekDates = weekDates,
                    today = today,
                    eventsByDate = eventsByDate,
                    zone = effectiveZone,
                    nowMillis = nowMillis,
                    currentHour = currentHour,
                    dimPastEvents = settings.dimPastEvents,
                    onSelectDay = { date -> onRouteChange(CalendarRoute.Day(date)) },
                    onOpenEvent = { ev, day ->
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = day,
                                backTab = CalendarViewTab.Week,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onHome = onCloseApp,
                    onToday = { onRouteChange(CalendarRoute.Day(today)) },
                    onSettings = {
                        onRouteChange(CalendarRoute.Settings(CalendarViewTab.Week, route.anchorDate))
                    },
                    onSelectTab = { tab -> onRouteChange(routeForTab(tab, route.anchorDate)) },
                    onNewEvent = {
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = newDraftForDate(route.anchorDate),
                                backDate = route.anchorDate,
                                backTab = CalendarViewTab.Week,
                            ),
                        )
                    },
                )
            }

            is CalendarRoute.Day -> {
                var dayEvents by remember(route.date) { mutableStateOf<List<CalendarEvent>>(emptyList()) }
                LaunchedEffect(store, route.date, effectiveZone, settings.showDeclinedEvents, revision) {
                    dayEvents = withContext(ioDispatcher) {
                        store.queryDayEvents(route.date, effectiveZone, settings.showDeclinedEvents)
                    }
                }
                CalDayScreenContent(
                    date = route.date,
                    today = today,
                    events = dayEvents,
                    zone = effectiveZone,
                    nowMillis = nowMillis,
                    currentHour = currentHour,
                    dimPastEvents = settings.dimPastEvents,
                    weatherSummary = null,
                    onOpenEvent = { ev ->
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = route.date,
                                backTab = CalendarViewTab.Day,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onHome = onCloseApp,
                    onToday = { onRouteChange(CalendarRoute.Day(today)) },
                    onSettings = {
                        onRouteChange(CalendarRoute.Settings(CalendarViewTab.Day, route.date))
                    },
                    onSelectTab = { tab -> onRouteChange(routeForTab(tab, route.date)) },
                    onNewEvent = {
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = newDraftForDate(route.date),
                                backDate = route.date,
                                backTab = CalendarViewTab.Day,
                            ),
                        )
                    },
                )
            }

            is CalendarRoute.Schedule -> {
                var upcomingEvents by remember(route.anchorDate) {
                    mutableStateOf<List<CalendarEvent>>(emptyList())
                }
                LaunchedEffect(store, route.anchorDate, effectiveZone, settings.showDeclinedEvents, revision) {
                    upcomingEvents = withContext(ioDispatcher) {
                        store.queryRangeEvents(
                            startDate = route.anchorDate,
                            endDateInclusive = route.anchorDate.plusDays(90),
                            zone = effectiveZone,
                            showDeclined = settings.showDeclinedEvents,
                        )
                    }
                }
                val grouped = remember(upcomingEvents, route.anchorDate, effectiveZone) {
                    val map = linkedMapOf<LocalDate, MutableList<CalendarEvent>>()
                    for (ev in upcomingEvents) {
                        val d = if (ev.allDay) {
                            CalendarMath.allDayStartDate(ev.startMillis)
                        } else {
                            Instant.ofEpochMilli(ev.startMillis).atZone(effectiveZone).toLocalDate()
                        }
                        if (!d.isBefore(route.anchorDate)) {
                            map.getOrPut(d) { mutableListOf() }.add(ev)
                        }
                    }
                    map.toSortedMap()
                }
                CalScheduleScreenContent(
                    anchorDate = route.anchorDate,
                    today = today,
                    eventsByDate = grouped,
                    zone = effectiveZone,
                    nowMillis = nowMillis,
                    dimPastEvents = settings.dimPastEvents,
                    footerNote = null,
                    onOpenEvent = { ev, day ->
                        onRouteChange(
                            CalendarRoute.EventDetail(
                                eventId = ev.id,
                                backDate = day,
                                backTab = CalendarViewTab.Schedule,
                                occurrenceStartMillis = ev.startMillis,
                                occurrenceEndMillis = ev.endMillis,
                            ),
                        )
                    },
                    onHome = onCloseApp,
                    onToday = { onRouteChange(CalendarRoute.Day(today)) },
                    onSettings = {
                        onRouteChange(CalendarRoute.Settings(CalendarViewTab.Schedule, route.anchorDate))
                    },
                    onSelectTab = { tab -> onRouteChange(routeForTab(tab, route.anchorDate)) },
                    onNewEvent = {
                        onRouteChange(
                            CalendarRoute.Editor(
                                draft = newDraftForDate(route.anchorDate),
                                backDate = route.anchorDate,
                                backTab = CalendarViewTab.Schedule,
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
                    CalDeletedDetailMissingFallback(
                        onBack = { onRouteChange(routeForTab(route.backTab, route.backDate)) },
                    )
                } else if (loaded != null) {
                    val displayEvent = if (
                        route.occurrenceStartMillis != null && route.occurrenceEndMillis != null
                    ) {
                        loaded.copy(
                            startMillis = route.occurrenceStartMillis,
                            endMillis = route.occurrenceEndMillis,
                        )
                    } else {
                        loaded
                    }
                    CalEventScreenContent(
                        event = displayEvent,
                        zone = effectiveZone,
                        onBack = navigateBack,
                        onEdit = {
                            val draft = CalendarMath.draftFromEvent(loaded, effectiveZone)
                            onRouteChange(
                                CalendarRoute.Editor(
                                    draft = draft,
                                    backDate = route.backDate,
                                    backTab = route.backTab,
                                ),
                            )
                        },
                        onDelete = {
                            scope.launch {
                                val deleted = withContext(ioDispatcher) {
                                    store.softDeleteEvent(loaded, nowMillis)
                                }
                                if (deleted) {
                                    onDataChanged()
                                    onRouteChange(routeForTab(route.backTab, route.backDate))
                                }
                            }
                        },
                        onMore = {},
                        onOpenVideoCall = { url -> onOpenUrl(url) },
                        onOpenLocation = { loc -> onOpenLocation(loc) },
                        onSelectRsvp = { choice ->
                            scope.launch {
                                withContext(ioDispatcher) { store.updateSelfRsvp(loaded.id, choice) }
                                onDataChanged()
                            }
                        },
                    )
                }
            }

            is CalendarRoute.Editor -> {
                val activeCalendarName = route.draft.calendarName.ifBlank {
                    calendars.firstOrNull { it.id == route.draft.calendarId }?.displayName
                        ?: calendars.firstOrNull { it.writable && it.isPrimary }?.displayName
                        ?: calendars.firstOrNull { it.writable }?.displayName
                        ?: "Calendar"
                }
                CalNewEventScreenContent(
                    draft = route.draft,
                    calendarDisplayName = activeCalendarName,
                    zone = effectiveZone,
                    onDraftChange = { updated -> onRouteChange(route.copy(draft = updated)) },
                    onCancel = navigateBack,
                    onSave = { finalDraft ->
                        if (finalDraft.canSave) {
                            scope.launch {
                                withContext(ioDispatcher) { store.saveEvent(finalDraft, effectiveZone) }
                                onDataChanged()
                                onRouteChange(CalendarRoute.Schedule(finalDraft.day))
                            }
                        }
                    },
                    onPickStart = { currentDraft ->
                        if (currentDraft.allDay) {
                            onRouteChange(
                                CalendarRoute.PickDay(
                                    draft = currentDraft,
                                    backDate = route.backDate,
                                    backTab = route.backTab,
                                    viewingMonth = YearMonth.from(currentDraft.day),
                                    isEnd = false,
                                ),
                            )
                        } else {
                            onRouteChange(
                                CalendarRoute.PickTime(
                                    draft = currentDraft,
                                    backDate = route.backDate,
                                    backTab = route.backTab,
                                    isEnd = false,
                                    buffer = TimeInputBuffer.fromTime(
                                        currentDraft.startHour,
                                        currentDraft.startMinute,
                                    ),
                                ),
                            )
                        }
                    },
                    onPickEnd = { currentDraft ->
                        if (currentDraft.allDay) {
                            onRouteChange(
                                CalendarRoute.PickDay(
                                    draft = currentDraft,
                                    backDate = route.backDate,
                                    backTab = route.backTab,
                                    viewingMonth = YearMonth.from(currentDraft.resolvedEndDay),
                                    isEnd = true,
                                ),
                            )
                        } else {
                            onRouteChange(
                                CalendarRoute.PickTime(
                                    draft = currentDraft,
                                    backDate = route.backDate,
                                    backTab = route.backTab,
                                    isEnd = true,
                                    buffer = TimeInputBuffer.fromTime(
                                        currentDraft.endHour,
                                        currentDraft.endMinute,
                                    ),
                                ),
                            )
                        }
                    },
                    onPickTimeZone = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.TimeZone,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onPickRepeat = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.Repeat,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onEditPeople = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.EditField(
                                kind = EditorTextFieldKind.People,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onEditLocation = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.EditField(
                                kind = EditorTextFieldKind.Location,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onEditVideo = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.EditField(
                                kind = EditorTextFieldKind.VideoLink,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onPickNotification = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.Alert,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onPickCalendar = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.Calendar,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onPickAvailability = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.Availability,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onEditDescription = { currentDraft ->
                        onRouteChange(
                            CalendarRoute.EditField(
                                kind = EditorTextFieldKind.Description,
                                draft = currentDraft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                            ),
                        )
                    },
                    onAddAttachment = {},
                )
            }

            is CalendarRoute.Settings -> {
                CalSettingsScreenContent(
                    settings = settings,
                    deviceZoneName = CalendarMath.formatV5TimeZoneLong(zone),
                    calendars = calendars,
                    deletedCount = deletedEvents.size,
                    onBack = navigateBack,
                    onPickStartOfWeek = {
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.StartOfWeek,
                                backTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onToggleUseDeviceTimeZone = { enabled ->
                        onSettingsChange(settings.copy(useDeviceTimeZone = enabled))
                    },
                    onPickDefaultDuration = {
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.DefaultDuration,
                                backTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onToggleShowDeclined = { enabled ->
                        onSettingsChange(settings.copy(showDeclinedEvents = enabled))
                    },
                    onToggleShowWeekNumber = { enabled ->
                        onSettingsChange(settings.copy(showWeekNumber = enabled))
                    },
                    onToggleDimPast = { enabled ->
                        onSettingsChange(settings.copy(dimPastEvents = enabled))
                    },
                    onPickDefaultAlert = {
                        onRouteChange(
                            CalendarRoute.PickOption(
                                kind = OptionPickerKind.DefaultAlert,
                                backTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenQuickResponses = {
                        onRouteChange(CalendarRoute.QuickResponses(route.returnTab, route.returnDate))
                    },
                    onToggleCalendarVisible = { cal, visible ->
                        scope.launch {
                            withContext(ioDispatcher) { store.setCalendarVisible(cal.id, visible) }
                            onDataChanged()
                        }
                    },
                    onAddCalendar = {
                        onRouteChange(
                            CalendarRoute.EditField(
                                kind = EditorTextFieldKind.AddCalendar,
                                backTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onOpenDeleted = {
                        onRouteChange(
                            CalendarRoute.DeletedList(
                                returnMonth = YearMonth.from(route.returnDate),
                                returnTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                )
            }

            is CalendarRoute.PickDay -> {
                var summary by remember(route.viewingMonth) {
                    mutableStateOf(MonthSummary(emptySet(), 0))
                }
                LaunchedEffect(store, route.viewingMonth, effectiveZone, revision) {
                    summary = withContext(ioDispatcher) {
                        store.queryMonthSummary(route.viewingMonth, effectiveZone)
                    }
                }
                val chosen = if (route.isEnd) route.draft.resolvedEndDay else route.draft.day
                CalPickDayScreenContent(
                    title = if (route.isEnd) "End date" else "Start date",
                    yearMonth = route.viewingMonth,
                    today = today,
                    chosenDate = chosen,
                    eventDays = summary.eventDays,
                    weekStart = settings.startOfWeek,
                    onChooseDay = { picked ->
                        val updated = if (route.isEnd) {
                            route.draft.copy(endDay = picked)
                        } else {
                            route.draft.copy(day = picked)
                        }
                        onRouteChange(
                            route.copy(
                                draft = updated,
                                viewingMonth = YearMonth.from(picked),
                            ),
                        )
                    },
                    onPrevMonth = {
                        onRouteChange(route.copy(viewingMonth = route.viewingMonth.minusMonths(1)))
                    },
                    onNextMonth = {
                        onRouteChange(route.copy(viewingMonth = route.viewingMonth.plusMonths(1)))
                    },
                    onDone = {
                        onRouteChange(CalendarRoute.Editor(route.draft, route.backDate, route.backTab))
                    },
                    onBack = navigateBack,
                )
            }

            is CalendarRoute.PickTime -> {
                CalPickTimeScreenContent(
                    isEnd = route.isEnd,
                    day = if (route.isEnd) route.draft.resolvedEndDay else route.draft.day,
                    buffer = route.buffer,
                    onDigit = { d -> onRouteChange(route.copy(buffer = route.buffer.appendDigit(d))) },
                    onErase = { onRouteChange(route.copy(buffer = route.buffer.erase())) },
                    onPickDate = {
                        val anchor = if (route.isEnd) route.draft.resolvedEndDay else route.draft.day
                        onRouteChange(
                            CalendarRoute.PickDay(
                                draft = route.draft,
                                backDate = route.backDate,
                                backTab = route.backTab,
                                viewingMonth = YearMonth.from(anchor),
                                isEnd = route.isEnd,
                            ),
                        )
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
                            onRouteChange(CalendarRoute.Editor(updatedDraft, route.backDate, route.backTab))
                        }
                    },
                    onBack = navigateBack,
                )
            }

            is CalendarRoute.EditField -> {
                val initial = when (route.kind) {
                    EditorTextFieldKind.Location -> route.draft?.place.orEmpty()
                    EditorTextFieldKind.Description -> route.draft?.description.orEmpty()
                    EditorTextFieldKind.People -> route.draft?.attendees?.joinToString(", ").orEmpty()
                    EditorTextFieldKind.VideoLink -> route.draft?.conferenceUrl.orEmpty()
                    EditorTextFieldKind.AddCalendar -> ""
                }
                CalEditTextScreenContent(
                    title = route.kind.title,
                    placeholder = route.kind.placeholder,
                    initialValue = initial,
                    singleLine = route.kind != EditorTextFieldKind.Description,
                    onBack = navigateBack,
                    onDone = { text ->
                        val trimmed = text.trim()
                        if (route.kind == EditorTextFieldKind.AddCalendar) {
                            if (trimmed.isNotEmpty()) {
                                scope.launch {
                                    withContext(ioDispatcher) {
                                        store.createLocalCalendar(trimmed, effectiveZone)
                                    }
                                    onDataChanged()
                                    onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                                }
                            } else {
                                onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                            }
                        } else if (route.draft != null) {
                            val updated = when (route.kind) {
                                EditorTextFieldKind.Location -> route.draft.copy(place = trimmed)
                                EditorTextFieldKind.Description -> route.draft.copy(description = trimmed)
                                EditorTextFieldKind.People -> route.draft.copy(
                                    attendees = trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                )
                                EditorTextFieldKind.VideoLink -> route.draft.copy(conferenceUrl = trimmed)
                                EditorTextFieldKind.AddCalendar -> route.draft
                            }
                            onRouteChange(CalendarRoute.Editor(updated, route.backDate, route.backTab))
                        }
                    },
                )
            }

            is CalendarRoute.PickOption -> {
                val options: List<Pair<String, Boolean>> = when (route.kind) {
                    OptionPickerKind.Repeat -> RepeatRule.entries.map { r ->
                        r.formLabel to (route.draft?.repeat == r)
                    }
                    OptionPickerKind.Alert -> AlertOption.entries.map { a ->
                        a.factLabel to (route.draft?.alert == a)
                    }
                    OptionPickerKind.Calendar -> calendars.filter { it.writable }.ifEmpty {
                        listOf(CalendarAccount(1L, "Calendar"))
                    }.map { c ->
                        c.displayName to (route.draft?.calendarId == c.id)
                    }
                    OptionPickerKind.Availability -> EventAvailability.entries.map { av ->
                        av.label to (route.draft?.availability == av)
                    }
                    OptionPickerKind.TimeZone -> CommonTimeZones.map { tzId ->
                        val z = ZoneId.of(tzId)
                        val label = "${CalendarMath.formatV5TimeZoneLong(z)} ($tzId)"
                        label to ((route.draft?.timeZoneId?.ifBlank { effectiveZone.id }) == tzId)
                    }
                    OptionPickerKind.StartOfWeek -> WeekStart.entries.map { ws ->
                        ws.label to (settings.startOfWeek == ws)
                    }
                    OptionPickerKind.DefaultDuration -> CalendarSettings.DurationChoices.map { mins ->
                        "$mins minutes" to (settings.defaultDurationMinutes == mins)
                    }
                    OptionPickerKind.DefaultAlert -> AlertOption.entries.map { a ->
                        a.factLabel to (settings.defaultAlert == a)
                    }
                }
                CalPickOptionScreenContent(
                    title = route.kind.title,
                    options = options,
                    onBack = navigateBack,
                    onSelect = { idx ->
                        when (route.kind) {
                            OptionPickerKind.Repeat -> route.draft?.let { d ->
                                val picked = RepeatRule.entries[idx]
                                onRouteChange(
                                    CalendarRoute.Editor(
                                        d.copy(repeat = picked, repeatModified = true),
                                        route.backDate,
                                        route.backTab,
                                    ),
                                )
                            }
                            OptionPickerKind.Alert -> route.draft?.let { d ->
                                val picked = AlertOption.entries[idx]
                                onRouteChange(
                                    CalendarRoute.Editor(
                                        d.copy(alert = picked, alertModified = true),
                                        route.backDate,
                                        route.backTab,
                                    ),
                                )
                            }
                            OptionPickerKind.Calendar -> route.draft?.let { d ->
                                val list = calendars.filter { it.writable }.ifEmpty {
                                    listOf(CalendarAccount(1L, "Calendar"))
                                }
                                val cal = list[idx]
                                onRouteChange(
                                    CalendarRoute.Editor(
                                        d.copy(calendarId = cal.id, calendarName = cal.displayName),
                                        route.backDate,
                                        route.backTab,
                                    ),
                                )
                            }
                            OptionPickerKind.Availability -> route.draft?.let { d ->
                                val picked = EventAvailability.entries[idx]
                                onRouteChange(
                                    CalendarRoute.Editor(
                                        d.copy(availability = picked),
                                        route.backDate,
                                        route.backTab,
                                    ),
                                )
                            }
                            OptionPickerKind.TimeZone -> route.draft?.let { d ->
                                val tzId = CommonTimeZones[idx]
                                onRouteChange(
                                    CalendarRoute.Editor(
                                        d.copy(timeZoneId = tzId),
                                        route.backDate,
                                        route.backTab,
                                    ),
                                )
                            }
                            OptionPickerKind.StartOfWeek -> {
                                onSettingsChange(settings.copy(startOfWeek = WeekStart.entries[idx]))
                                onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                            }
                            OptionPickerKind.DefaultDuration -> {
                                val mins = CalendarSettings.DurationChoices[idx]
                                onSettingsChange(settings.copy(defaultDurationMinutes = mins))
                                onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                            }
                            OptionPickerKind.DefaultAlert -> {
                                onSettingsChange(settings.copy(defaultAlert = AlertOption.entries[idx]))
                                onRouteChange(CalendarRoute.Settings(route.backTab, route.returnDate))
                            }
                        }
                    },
                )
            }

            is CalendarRoute.QuickResponses -> {
                CalQuickResponsesScreenContent(
                    responses = settings.quickResponses,
                    onBack = navigateBack,
                )
            }

            is CalendarRoute.DeletedList -> {
                CalDeletedListScreenContent(
                    deletedEvents = deletedEvents,
                    zone = effectiveZone,
                    onSelectDeleted = { ev ->
                        onRouteChange(
                            CalendarRoute.DeletedDetail(
                                deletedId = ev.id,
                                returnMonth = route.returnMonth,
                                returnTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onRequestErase = {
                        onRouteChange(
                            CalendarRoute.EraseConfirm(
                                returnMonth = route.returnMonth,
                                returnTab = route.returnTab,
                                returnDate = route.returnDate,
                            ),
                        )
                    },
                    onBack = navigateBack,
                )
            }

            is CalendarRoute.DeletedDetail -> {
                val deleted = deletedEvents.firstOrNull { it.id == route.deletedId }
                if (deleted == null) {
                    CalDeletedListScreenContent(
                        deletedEvents = deletedEvents,
                        zone = effectiveZone,
                        onBack = { onRouteChange(CalendarRoute.Settings(route.returnTab, route.returnDate)) },
                    )
                } else {
                    CalDeletedDetailScreenContent(
                        event = deleted,
                        zone = effectiveZone,
                        onPutBack = {
                            scope.launch {
                                val remaining = withContext(ioDispatcher) {
                                    store.putBackDeletedEvent(deleted.id, effectiveZone)
                                    store.listDeletedEvents()
                                }
                                deletedEvents = remaining
                                onDataChanged()
                                if (remaining.isEmpty()) {
                                    onRouteChange(routeForTab(route.returnTab, route.returnDate))
                                } else {
                                    onRouteChange(
                                        CalendarRoute.DeletedList(
                                            returnMonth = route.returnMonth,
                                            returnTab = route.returnTab,
                                            returnDate = route.returnDate,
                                        ),
                                    )
                                }
                            }
                        },
                        onBack = navigateBack,
                    )
                }
            }

            is CalendarRoute.EraseConfirm -> {
                CalEraseConfirmScreenContent(
                    deletedCount = deletedEvents.size,
                    onEraseAll = {
                        scope.launch {
                            withContext(ioDispatcher) { store.eraseAllDeletedEvents() }
                            deletedEvents = emptyList()
                            onDataChanged()
                            onRouteChange(routeForTab(route.returnTab, route.returnDate))
                        }
                    },
                    onBack = navigateBack,
                )
            }
        }
    }
}

private val CommonTimeZones = listOf(
    "America/Los_Angeles",
    "America/Denver",
    "America/Chicago",
    "America/New_York",
    "Europe/London",
    "Europe/Berlin",
    "Europe/Athens",
    "Asia/Tokyo",
    "UTC",
)

// =============================================================================================
// 1. CalMonth (mockup CalMonth.dc.html, ported from handover CalMonthScreen.kt)
// =============================================================================================

/** Calendar › Month (mockup CalMonth). */
@Composable
fun CalMonthScreenContent(
    yearMonth: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate,
    eventsByDay: Map<Int, List<CalendarEvent>>,
    zone: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
    weekStart: WeekStart = WeekStart.Sunday,
    showWeekNumber: Boolean = false,
    dimPastEvents: Boolean = false,
    onSelectDate: (LocalDate) -> Unit = {},
    onOpenEvent: (CalendarEvent) -> Unit = {},
    onHome: () -> Unit = {},
    onToday: () -> Unit = {},
    onSettings: () -> Unit = {},
    onSelectTab: (CalendarViewTab) -> Unit = {},
    onNewEvent: () -> Unit = {},
) {
    val cells = remember(yearMonth, weekStart) { CalendarMath.buildV5MonthCells(yearMonth, weekStart) }
    val weekdayLetters = remember(weekStart) { CalendarMath.v5WeekdayLetters(weekStart) }
    val monthTitle = remember(yearMonth, today) { CalendarMath.formatV5HeaderMonth(yearMonth, today.year) }
    val todayLabel = remember(today) { "Today, ${CalendarMath.formatV5FullDate(today)}" }
    val selectedDayEvents = if (YearMonth.from(selectedDate) == yearMonth) {
        eventsByDay[selectedDate.dayOfMonth].orEmpty()
    } else {
        emptyList()
    }

    CalendarViewScreen(
        currentTab = CalendarViewTab.Month,
        monthTitle = monthTitle,
        todayDayOfMonth = today.dayOfMonth,
        todayAccessibilityLabel = todayLabel,
        onHome = onHome,
        onToday = onToday,
        onSettings = onSettings,
        onSelectTab = onSelectTab,
        onNewEvent = onNewEvent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 12.dp + VibeTheme.dimens.divider),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                if (showWeekNumber) {
                    Spacer(Modifier.width(24.dp))
                }
                weekdayLetters.forEach { letter ->
                    VibeText(
                        text = letter,
                        style = VibeTheme.type.meta,
                        alpha = VibeAlpha.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    if (showWeekNumber) {
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(36.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            VibeText(
                                text = "${CalendarMath.weekNumber(week.first().date, weekStart)}",
                                style = VibeTheme.type.caption,
                                alpha = VibeAlpha.Faint,
                            )
                        }
                    }
                    week.forEach { cell ->
                        val dayEventsCount = if (cell.inMonth) {
                            eventsByDay[cell.date.dayOfMonth]?.size ?: 0
                        } else {
                            0
                        }
                        V5MonthDayCell(
                            date = cell.date,
                            inMonth = cell.inMonth,
                            isToday = cell.inMonth && cell.date == today,
                            isSelected = cell.inMonth && cell.date == selectedDate,
                            eventCount = dayEventsCount,
                            onPick = { onSelectDate(cell.date) },
                        )
                    }
                }
            }
        }
        VibeText(
            text = CalendarMath.formatV5FullDate(selectedDate),
            style = vibeTextStyle(15.sp),
            modifier = Modifier
                .padding(top = 20.dp, bottom = 4.dp)
                .semantics { heading() },
        )
        selectedDayEvents.forEach { event ->
            val isPast = dimPastEvents && event.endMillis < nowMillis
            MonthEventRow(
                title = event.title,
                detail = CalendarMath.formatV5EventDetail(event, zone),
                dimmed = isPast,
                onClick = { onOpenEvent(event) },
            )
        }
        if (selectedDayEvents.isEmpty()) {
            VibeText(
                text = "Nothing planned",
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun RowScope.V5MonthDayCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    eventCount: Int,
    onPick: () -> Unit,
) {
    val colors = VibeTheme.colors
    val dots = eventCount.coerceAtMost(2)
    val circle = when {
        isToday -> colors.content
        isSelected -> colors.content.copy(alpha = 0.16f)
        else -> null
    }
    val accessibility = buildString {
        append(CalendarMath.formatV5FullDate(date))
        if (eventCount == 1) append(", 1 event")
        else if (eventCount > 1) append(", $eventCount events")
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .alpha(if (inMonth) 1f else VibeAlpha.Line)
            .vibeClickable(onPick, label = accessibility)
            .semantics { selected = isSelected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(if (circle != null) Modifier.background(circle, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            VibeText(
                text = "${date.dayOfMonth}",
                style = VibeTheme.type.label.copy(fontFeatureSettings = "tnum"),
                color = if (isToday) colors.onContent else colors.content,
            )
        }
        Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(dots) {
                Box(Modifier.size(5.dp).background(colors.content, CircleShape))
            }
        }
    }
}

@Composable
private fun MonthEventRow(
    title: String,
    detail: String,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) VibeAlpha.Muted else 1f)
            .bottomDivider()
            .vibeClickable(onClick)
            .padding(bottom = VibeTheme.dimens.divider)
            .heightIn(min = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EventBar(Modifier.height(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            VibeText(title, vibeTextStyle(19.sp))
            VibeText(detail, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
        }
    }
}

// =============================================================================================
// 2. CalWeek (mockup CalWeek.dc.html, ported from handover CalWeekScreen.kt)
// =============================================================================================

private val WeekDefaultHours = 8..22
private val WeekHourHeight = 52.dp
private val WeekGridHeight = 740.dp
private val WeekInitialScroll = 52.dp
private val WeekTimeColumn = 40.dp

/** Calendar › Week (mockup CalWeek). */
@Composable
fun CalWeekScreenContent(
    weekDates: List<LocalDate>,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    zone: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
    currentHour: Float = 12f,
    dimPastEvents: Boolean = false,
    onSelectDay: (LocalDate) -> Unit = {},
    onOpenEvent: (CalendarEvent, LocalDate) -> Unit = { _, _ -> },
    onHome: () -> Unit = {},
    onToday: () -> Unit = {},
    onSettings: () -> Unit = {},
    onSelectTab: (CalendarViewTab) -> Unit = {},
    onNewEvent: () -> Unit = {},
) {
    val anchorMonth = YearMonth.from(weekDates.getOrElse(3) { today })
    val monthTitle = remember(anchorMonth, today) { CalendarMath.formatV5HeaderMonth(anchorMonth, today.year) }
    val todayLabel = remember(today) { "Today, ${CalendarMath.formatV5FullDate(today)}" }
    val showNow = currentHour >= WeekDefaultHours.first && currentHour <= WeekDefaultHours.last

    CalendarViewScreen(
        currentTab = CalendarViewTab.Week,
        monthTitle = monthTitle,
        todayDayOfMonth = today.dayOfMonth,
        todayAccessibilityLabel = todayLabel,
        onHome = onHome,
        onToday = onToday,
        onSettings = onSettings,
        onSelectTab = onSelectTab,
        onNewEvent = onNewEvent,
        topPadding = 184.dp,
        scrollState = rememberInitialScroll(WeekInitialScroll),
        pinned = {
            WeekStrip(
                weekDates = weekDates,
                today = today,
                onSelectDay = onSelectDay,
                modifier = Modifier
                    .windowInsetsPadding(vibeTopExtraInsets())
                    .padding(top = 116.dp, start = 24.dp, end = 24.dp)
                    .fillMaxWidth(),
            )
        },
    ) {
        HourGrid(
            hours = WeekDefaultHours,
            hourHeight = WeekHourHeight,
            height = WeekGridHeight,
            lineStart = WeekTimeColumn,
            labelWidth = 36.dp,
            labelRaise = 7.dp,
            labelStyle = vibeTextStyle(11.sp),
            labelSeparator = "",
        ) {
            val columnLine = VibeTheme.colors.content.copy(alpha = 0.15f)
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.width(WeekTimeColumn))
                weekDates.forEachIndexed { idx, day ->
                    val isLast = idx == weekDates.lastIndex
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .drawBehind {
                                val lineW = 1.dp.toPx()
                                drawRect(columnLine, Offset.Zero, Size(lineW, size.height))
                                if (isLast) {
                                    drawRect(
                                        columnLine,
                                        Offset(size.width - lineW, 0f),
                                        Size(lineW, size.height),
                                    )
                                }
                            },
                    ) {
                        eventsByDate[day].orEmpty().forEach { event ->
                            val hours = CalendarMath.eventHoursOnDate(event, day, zone) ?: return@forEach
                            val (start, end) = hours
                            val clampedStart = start.coerceIn(
                                WeekDefaultHours.first.toFloat(),
                                WeekDefaultHours.last.toFloat(),
                            )
                            val clampedEnd = end.coerceIn(
                                clampedStart,
                                WeekDefaultHours.last.toFloat() + 0.5f,
                            )
                            val top = WeekHourHeight * (clampedStart - WeekDefaultHours.first) + 1.5.dp
                            val height = maxOf(20.dp, WeekHourHeight * (clampedEnd - clampedStart) - 3.dp)
                            val isPast = dimPastEvents && event.endMillis < nowMillis
                            val timeStr = CalendarMath.formatV5TimeRange(event.startMillis, event.endMillis, zone)
                            WeekEventBlock(
                                title = event.title,
                                filled = day == today,
                                dimmed = isPast,
                                label = "${event.title}, ${CalendarMath.formatV5Weekday(day)} $timeStr",
                                onClick = { onOpenEvent(event, day) },
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .offset(y = top)
                                    .fillMaxWidth()
                                    .height(height),
                            )
                        }
                        if (day == today && showNow) {
                            NowMarker(WeekHourHeight * (currentHour - WeekDefaultHours.first))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekStrip(
    weekDates: List<LocalDate>,
    today: LocalDate,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    Row(
        modifier
            // Owner 2026-12-20: every halo 2 dp max (was 0 8 12 4, cast downward).
            .blackHalo(RectangleShape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
            .background(colors.background)
            .padding(bottom = 8.dp),
    ) {
        Spacer(Modifier.width(WeekTimeColumn))
        weekDates.forEach { day ->
            val isToday = day == today
            Column(
                Modifier
                    .weight(1f)
                    .vibeClickable(onClick = { onSelectDay(day) }, label = CalendarMath.formatV5FullDate(day)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VibeText(
                    CalendarMath.formatV5Weekday(day).take(1),
                    VibeTheme.type.caption,
                    alpha = VibeAlpha.Muted,
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .then(if (isToday) Modifier.background(colors.content, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    VibeText(
                        text = "${day.dayOfMonth}",
                        style = vibeTextStyle(15.sp),
                        color = if (isToday) colors.onContent else colors.content,
                    )
                }
            }
        }
    }
}

// =============================================================================================
// 3. CalDay (mockup CalDay.dc.html, ported from handover CalDayScreen.kt)
// =============================================================================================

private val DayDefaultHours = 7..23
private val DayHourHeight = 64.dp
private val DayGridHeight = 1040.dp
private val DayInitialScroll = 96.dp
private val DayMinBlockHeight = 28.dp

/** Calendar › Day (mockup CalDay). */
@Composable
fun CalDayScreenContent(
    date: LocalDate,
    today: LocalDate,
    events: List<CalendarEvent>,
    zone: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
    currentHour: Float = 12f,
    dimPastEvents: Boolean = false,
    weatherSummary: String? = null,
    onOpenEvent: (CalendarEvent) -> Unit = {},
    onHome: () -> Unit = {},
    onToday: () -> Unit = {},
    onSettings: () -> Unit = {},
    onSelectTab: (CalendarViewTab) -> Unit = {},
    onNewEvent: () -> Unit = {},
) {
    val colors = VibeTheme.colors
    val monthTitle = remember(date, today) { CalendarMath.formatV5HeaderMonth(YearMonth.from(date), today.year) }
    val todayLabel = remember(today) { "Today, ${CalendarMath.formatV5FullDate(today)}" }
    val isToday = date == today
    val showNow = isToday && currentHour >= DayDefaultHours.first && currentHour <= DayDefaultHours.last
    val allDayEvents = remember(events) { events.filter { it.allDay } }
    val timedEvents = remember(events) { events.filter { !it.allDay } }
    val countText = when (events.size) {
        0 -> "No events"
        1 -> "1 event"
        else -> "${events.size} events"
    }
    val summaryText = if (!weatherSummary.isNullOrBlank()) "$countText \u00B7 $weatherSummary" else countText

    CalendarViewScreen(
        currentTab = CalendarViewTab.Day,
        monthTitle = monthTitle,
        todayDayOfMonth = today.dayOfMonth,
        todayAccessibilityLabel = todayLabel,
        onHome = onHome,
        onToday = onToday,
        onSettings = onSettings,
        onSelectTab = onSelectTab,
        onNewEvent = onNewEvent,
        scrollState = rememberInitialScroll(DayInitialScroll),
    ) {
        Row(
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .then(
                        if (isToday) {
                            Modifier.background(colors.content, CircleShape)
                        } else {
                            Modifier.vibeOutline(CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                VibeText(
                    "${date.dayOfMonth}",
                    vibeTextStyle(22.sp),
                    color = if (isToday) colors.onContent else colors.content,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                VibeText(CalendarMath.formatV5Weekday(date), vibeTextStyle(19.sp))
                VibeText(summaryText, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
            }
        }
        if (allDayEvents.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                allDayEvents.forEach { ev ->
                    MonthEventRow(
                        title = ev.title,
                        detail = CalendarMath.formatV5EventDetail(ev, zone),
                        dimmed = false,
                        onClick = { onOpenEvent(ev) },
                    )
                }
            }
        }
        HourGrid(
            hours = DayDefaultHours,
            hourHeight = DayHourHeight,
            height = DayGridHeight,
            lineStart = 56.dp,
            labelWidth = 48.dp,
            labelRaise = 8.dp,
            labelStyle = VibeTheme.type.caption,
            labelSeparator = " ",
            modifier = Modifier.padding(top = 8.dp),
        ) {
            timedEvents.forEach { event ->
                val hours = CalendarMath.eventHoursOnDate(event, date, zone) ?: return@forEach
                val (start, end) = hours
                val clampedStart = start.coerceIn(DayDefaultHours.first.toFloat(), DayDefaultHours.last.toFloat())
                val clampedEnd = end.coerceIn(clampedStart, DayDefaultHours.last.toFloat() + 0.5f)
                val height = maxOf(DayMinBlockHeight, DayHourHeight * (clampedEnd - clampedStart) - 4.dp)
                val isPast = dimPastEvents && event.endMillis < nowMillis
                val timeOnly = CalendarMath.formatV5TimeRange(event.startMillis, event.endMillis, zone)
                val detail = CalendarMath.formatV5EventDetail(event, zone)
                DayEventBlock(
                    title = event.title,
                    timeOnly = timeOnly,
                    detail = detail,
                    compact = height <= DayMinBlockHeight,
                    dimmed = isPast,
                    onClick = { onOpenEvent(event) },
                    modifier = Modifier
                        .padding(start = 62.dp, end = 4.dp)
                        .offset(y = DayHourHeight * (clampedStart - DayDefaultHours.first) + 2.dp)
                        .fillMaxWidth()
                        .height(height),
                )
            }
            if (showNow) {
                NowMarker(DayHourHeight * (currentHour - DayDefaultHours.first), Modifier.padding(start = 50.dp))
            }
        }
    }
}

// =============================================================================================
// 4. CalSchedule (mockup CalSchedule.dc.html, ported from handover CalScheduleScreen.kt)
// =============================================================================================

/** Calendar › Schedule (mockup CalSchedule). */
@Composable
fun CalScheduleScreenContent(
    anchorDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    zone: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
    dimPastEvents: Boolean = false,
    footerNote: String? = null,
    onOpenEvent: (CalendarEvent, LocalDate) -> Unit = { _, _ -> },
    onHome: () -> Unit = {},
    onToday: () -> Unit = {},
    onSettings: () -> Unit = {},
    onSelectTab: (CalendarViewTab) -> Unit = {},
    onNewEvent: () -> Unit = {},
) {
    val monthTitle = remember(anchorDate, today) {
        CalendarMath.formatV5HeaderMonth(YearMonth.from(anchorDate), today.year)
    }
    val todayLabel = remember(today) { "Today, ${CalendarMath.formatV5FullDate(today)}" }

    CalendarViewScreen(
        currentTab = CalendarViewTab.Schedule,
        monthTitle = monthTitle,
        todayDayOfMonth = today.dayOfMonth,
        todayAccessibilityLabel = todayLabel,
        onHome = onHome,
        onToday = onToday,
        onSettings = onSettings,
        onSelectTab = onSelectTab,
        onNewEvent = onNewEvent,
    ) {
        if (eventsByDate.isEmpty() && footerNote.isNullOrBlank()) {
            VibeText(
                text = "Nothing planned",
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 20.dp),
            )
        } else {
            eventsByDate.forEach { (day, events) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 22.dp, bottom = 6.dp)
                        .semantics(mergeDescendants = true) { heading() },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VibeText("${day.dayOfMonth}", VibeTheme.type.number, Modifier.alignByBaseline())
                    VibeText(
                        CalendarMath.formatV5ScheduleDayHeading(day, today),
                        vibeTextStyle(14.sp),
                        Modifier.alignByBaseline(),
                        alpha = VibeAlpha.Muted,
                    )
                }
                events.forEach { event ->
                    val isPast = dimPastEvents && event.endMillis < nowMillis
                    ListRow(
                        modifier = Modifier.alpha(if (isPast) VibeAlpha.Muted else 1f),
                        height = 72.dp,
                        onClick = { onOpenEvent(event, day) },
                        leading = { EventBar(Modifier.padding(vertical = 14.dp).fillMaxHeight()) },
                    ) {
                        RowTitle(event.title)
                        RowSubtitle(CalendarMath.formatV5EventDetail(event, zone))
                    }
                }
            }
            if (!footerNote.isNullOrBlank()) {
                VibeText(
                    text = footerNote,
                    style = vibeTextStyle(14.sp, lineHeight = 1.45.em),
                    alpha = VibeAlpha.Muted,
                    modifier = Modifier.padding(top = 22.dp),
                )
            }
        }
    }
}

// =============================================================================================
// 5. CalEvent (mockup CalEvent.dc.html, ported from handover CalEventScreen.kt)
// =============================================================================================

private const val EventSubtitleAlpha = 0.85f
private const val EventDescriptionAlpha = 0.9f

/** Calendar › Event details (mockup CalEvent). */
@Composable
fun CalEventScreenContent(
    event: CalendarEvent,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onMore: () -> Unit = {},
    onOpenVideoCall: (String) -> Unit = {},
    onOpenLocation: (String) -> Unit = {},
    onSelectRsvp: (RsvpChoice) -> Unit = {},
) {
    val eventDate = remember(event, zone) {
        if (event.allDay) {
            CalendarMath.allDayStartDate(event.startMillis)
        } else {
            Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        }
    }
    val guests = remember(event.attendeeDetails, event.attendees) {
        if (event.attendeeDetails.isNotEmpty()) {
            event.attendeeDetails
        } else {
            event.attendees.map { EventAttendee(name = it) }
        }
    }
    var rsvp by rememberSaveable(event.id, event.selfRsvp) {
        mutableStateOf(event.selfRsvp ?: RsvpChoice.Yes)
    }

    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                CircleIconButton(VibeIcons.Pen, "Edit event", onEdit)
                CircleIconButton(VibeIcons.Trash, "Delete event", onDelete)
                CircleIconButton(VibeIcons.MoreVertical, "More options", onMore)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider)
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(VibeTheme.colors.content, RoundedCornerShape(3.dp)),
            )
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VibeText(
                    text = event.title.ifBlank { "(No title)" },
                    style = vibeTextStyle(34.sp, FontWeight.ExtraLight, 40.sp),
                    modifier = Modifier.semantics { heading() },
                )
                VibeText(
                    CalendarMath.formatV5FullDate(eventDate),
                    VibeTheme.type.label,
                    alpha = EventSubtitleAlpha,
                )
                VibeText(
                    CalendarMath.formatV5EventTimeAndRepeat(event, zone),
                    VibeTheme.type.label,
                    alpha = EventSubtitleAlpha,
                )
            }
        }

        if (!event.conferenceUrl.isNullOrBlank()) {
            ListRow(
                title = "Join video call",
                subtitle = event.conferenceUrl,
                onClick = { onOpenVideoCall(event.conferenceUrl) },
                leading = { IconBadge(VibeIcons.Video) },
            )
        }
        if (event.location.isNotBlank()) {
            ListRow(
                title = event.location,
                subtitle = "Directions",
                onClick = { onOpenLocation(event.location) },
                leading = { IconBadge(VibeIcons.MapPin) },
            )
        }
        ListRow(
            title = AlertOption.describeAlert(event.alertMinutes),
            subtitle = "Notification",
            onClick = {},
            leading = { IconBadge(VibeIcons.Bell) },
        )
        ListRow(
            title = event.calendarName.ifBlank { "Calendar" },
            subtitle = "Calendar",
            onClick = {},
            leading = { IconBadge(VibeIcons.Calendar) },
        )

        if (guests.isNotEmpty()) {
            SectionLabel(CalendarMath.formatV5GuestSummary(guests), top = 24.dp)
            guests.forEach { guest ->
                val name = guest.displayName
                ListRow(
                    title = name,
                    subtitle = guest.status.label,
                    height = 72.dp,
                    leading = { InitialBadge(name.take(1).uppercase()) },
                )
            }
        }

        if (event.description.isNotBlank()) {
            SectionLabel("Description", top = 24.dp)
            VibeText(
                text = event.description,
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = EventDescriptionAlpha,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        if (guests.isNotEmpty() || event.selfRsvp != null) {
            SectionLabel("Going?", top = 20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RsvpChoice.entries.forEach { choice ->
                    RsvpOption(
                        label = choice.label,
                        selected = rsvp == choice,
                        onSelect = {
                            rsvp = choice
                            onSelectRsvp(choice)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.RsvpOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    val colors = VibeTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(colors.content) else Modifier)
            .vibeOutline(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) {
        VibeTextLine(label, VibeTheme.type.label, color = if (selected) colors.onContent else colors.content)
    }
}

// =============================================================================================
// 6. CalNewEvent (mockup CalNewEvent.dc.html, ported from handover CalNewEventScreen.kt)
// =============================================================================================

/** Calendar › New / Edit event (mockup CalNewEvent). */
@Composable
fun CalNewEventScreenContent(
    draft: EventDraft,
    calendarDisplayName: String = "Calendar",
    zone: ZoneId = ZoneId.systemDefault(),
    onDraftChange: (EventDraft) -> Unit = {},
    onCancel: () -> Unit = {},
    onSave: (EventDraft) -> Unit = {},
    onPickStart: (EventDraft) -> Unit = {},
    onPickEnd: (EventDraft) -> Unit = {},
    onPickTimeZone: (EventDraft) -> Unit = {},
    onPickRepeat: (EventDraft) -> Unit = {},
    onEditPeople: (EventDraft) -> Unit = {},
    onEditLocation: (EventDraft) -> Unit = {},
    onEditVideo: (EventDraft) -> Unit = {},
    onPickNotification: (EventDraft) -> Unit = {},
    onPickCalendar: (EventDraft) -> Unit = {},
    onPickAvailability: (EventDraft) -> Unit = {},
    onEditDescription: (EventDraft) -> Unit = {},
    onAddAttachment: (EventDraft) -> Unit = {},
) {
    val titleState = rememberTextFieldState(initialText = draft.title)
    LaunchedEffect(titleState.text) {
        val current = titleState.text.toString()
        if (current != draft.title) {
            onDraftChange(draft.copy(title = current))
        }
    }

    fun currentDraft(): EventDraft = draft.copy(title = titleState.text.toString())

    val activeZone = remember(draft.timeZoneId, zone) {
        if (draft.timeZoneId.isBlank()) {
            zone
        } else {
            runCatching { ZoneId.of(draft.timeZoneId) }.getOrDefault(zone)
        }
    }
    val headerTitle = if (draft.editingEventId != null) "Edit event" else "New event"
    val repeatValue = RepeatRule.describeForForm(draft.effectiveRrule())
    val alertValue = AlertOption.describeAlert(draft.effectiveAlertMinutes())

    ListScreen(
        header = {
            ScreenHeader(
                title = headerTitle,
                nav = HeaderNav.close(onCancel, label = "Cancel"),
            ) {
                PillButton("Save", onClick = { onSave(currentDraft()) }, filled = true)
            }
        },
    ) {
        CalUnderlineTextField(
            state = titleState,
            placeholder = "Add title",
            height = 52.dp,
            modifier = Modifier.padding(bottom = 12.dp),
            style = vibeTextStyle(30.sp, FontWeight.ExtraLight),
            contentDescription = "Title",
        )
        SwitchRow(
            title = "All day",
            checked = draft.allDay,
            onCheckedChange = { onDraftChange(currentDraft().copy(allDay = it)) },
            leading = { IconBadge(VibeIcons.Clock) },
        )
        ListRow(
            title = "Starts",
            subtitle = CalendarMath.formatV5ShortDate(draft.day),
            onClick = { onPickStart(currentDraft()) },
            trailing = if (!draft.allDay) {
                { RowValue(CalendarMath.formatV5ClockTime(draft.startHour, draft.startMinute, compact = false)) }
            } else {
                null
            },
        )
        ListRow(
            title = "Ends",
            subtitle = CalendarMath.formatV5ShortDate(draft.resolvedEndDay),
            onClick = { onPickEnd(currentDraft()) },
            trailing = if (!draft.allDay) {
                { RowValue(CalendarMath.formatV5ClockTime(draft.endHour, draft.endMinute, compact = false)) }
            } else {
                null
            },
        )
        ListRow(
            title = "Time zone",
            onClick = { onPickTimeZone(currentDraft()) },
            leading = { IconBadge(VibeIcons.Globe) },
            trailing = { RowValue(CalendarMath.formatV5TimeZoneShort(activeZone)) },
        )
        ListRow(
            title = "Repeat",
            onClick = { onPickRepeat(currentDraft()) },
            leading = { IconBadge(VibeIcons.Refresh) },
            trailing = { RowValue(repeatValue) },
        )
        ListRow(
            title = if (draft.attendees.isEmpty()) "Add people" else draft.attendees.joinToString(", "),
            onClick = { onEditPeople(currentDraft()) },
            leading = { IconBadge(VibeIcons.Users) },
        )
        ListRow(
            title = draft.place.ifBlank { "Add location" },
            onClick = { onEditLocation(currentDraft()) },
            leading = { IconBadge(VibeIcons.MapPin) },
        )
        ListRow(
            title = draft.conferenceUrl.ifBlank { "Add video conferencing" },
            onClick = { onEditVideo(currentDraft()) },
            leading = { IconBadge(VibeIcons.Video) },
        )
        ListRow(
            title = "Notification",
            onClick = { onPickNotification(currentDraft()) },
            leading = { IconBadge(VibeIcons.Bell) },
            trailing = { RowValue(alertValue) },
        )
        ListRow(
            title = "Calendar",
            onClick = { onPickCalendar(currentDraft()) },
            leading = { IconBadge(VibeIcons.Calendar) },
            trailing = { RowValue(calendarDisplayName) },
        )
        ListRow(
            title = "Show me as",
            onClick = { onPickAvailability(currentDraft()) },
            leading = { IconBadge(VibeIcons.Eye) },
            trailing = { RowValue(draft.availability.label) },
        )
        ListRow(
            title = draft.description.ifBlank { "Add description" },
            onClick = { onEditDescription(currentDraft()) },
            leading = { IconBadge(VibeIcons.File) },
        )
        ListRow(
            title = "Add attachment",
            onClick = { onAddAttachment(currentDraft()) },
            leading = { IconBadge(VibeIcons.Archive) },
        )
    }
}

// =============================================================================================
// 7. CalSettings (mockup CalSettings.dc.html, ported from handover CalSettingsScreen.kt)
// =============================================================================================

/** Calendar › Settings (mockup CalSettings). */
@Composable
fun CalSettingsScreenContent(
    settings: CalendarSettings,
    deviceZoneName: String,
    calendars: List<CalendarAccount>,
    deletedCount: Int = 0,
    onBack: () -> Unit = {},
    onPickStartOfWeek: () -> Unit = {},
    onToggleUseDeviceTimeZone: (Boolean) -> Unit = {},
    onPickDefaultDuration: () -> Unit = {},
    onToggleShowDeclined: (Boolean) -> Unit = {},
    onToggleShowWeekNumber: (Boolean) -> Unit = {},
    onToggleDimPast: (Boolean) -> Unit = {},
    onPickDefaultAlert: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenQuickResponses: () -> Unit = {},
    onToggleCalendarVisible: (CalendarAccount, Boolean) -> Unit = { _, _ -> },
    onAddCalendar: () -> Unit = {},
    onOpenDeleted: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Settings", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("General", top = 8.dp)
        ListRow(
            title = "Start of the week",
            onClick = onPickStartOfWeek,
            trailing = { RowValue(settings.startOfWeek.label) },
        )
        SwitchRow(
            title = "Use device time zone",
            subtitle = deviceZoneName,
            checked = settings.useDeviceTimeZone,
            onCheckedChange = onToggleUseDeviceTimeZone,
        )
        ListRow(
            title = "Default event duration",
            onClick = onPickDefaultDuration,
            trailing = { RowValue("${settings.defaultDurationMinutes} minutes") },
        )
        SwitchRow(
            title = "Show declined events",
            checked = settings.showDeclinedEvents,
            onCheckedChange = onToggleShowDeclined,
        )
        SwitchRow(
            title = "Show week number",
            checked = settings.showWeekNumber,
            onCheckedChange = onToggleShowWeekNumber,
        )
        SwitchRow(
            title = "Dim past events",
            checked = settings.dimPastEvents,
            onCheckedChange = onToggleDimPast,
        )
        ListRow(
            title = "Default notification",
            onClick = onPickDefaultAlert,
            trailing = { RowValue(settings.defaultAlert.factLabel) },
        )
        ListRow(
            title = "Notification settings",
            onClick = onOpenNotificationSettings,
            leading = { IconBadge(VibeIcons.Bell) },
        )
        ListRow(
            title = "Quick responses",
            subtitle = "Replies to guests",
            onClick = onOpenQuickResponses,
            leading = { IconBadge(VibeIcons.MessageText) },
        )

        SectionLabel("Calendars", top = 28.dp)
        calendars.forEach { cal ->
            ListRow(
                modifier = Modifier.toggleable(
                    value = cal.visible,
                    role = Role.Checkbox,
                    onValueChange = { checked -> onToggleCalendarVisible(cal, checked) },
                ),
                height = 64.dp,
                spacing = 16.dp,
                leading = { CalendarCheck(cal.visible) },
            ) {
                VibeTextLine(cal.displayName, vibeTextStyle(19.sp))
            }
        }
        ListRow(
            title = "Add calendar",
            onClick = onAddCalendar,
            leading = { IconBadge(VibeIcons.Plus) },
        )
        if (deletedCount > 0) {
            ListRow(
                title = "Deleted",
                subtitle = CalendarMath.formatEventCount(deletedCount),
                onClick = onOpenDeleted,
                leading = { IconBadge(VibeIcons.Trash) },
            )
        }
    }
}

/** 24 dp outlined square (radius 7) with the 10 dp orange dot when the calendar is shown. */
@Composable
private fun CalendarCheck(checked: Boolean) {
    Box(
        Modifier
            .size(24.dp)
            .vibeOutline(RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) AccentDot(size = 10.dp)
    }
}

// =============================================================================================
// Native non-mockup VibeOS v5 sub-screens (date/time pickers, field editors, Deleted/Erase)
// =============================================================================================

/** Non-mockup v5 date picker following CalMonth grid patterns. */
@Composable
fun CalPickDayScreenContent(
    title: String,
    yearMonth: YearMonth,
    today: LocalDate,
    chosenDate: LocalDate,
    eventDays: Set<Int>,
    weekStart: WeekStart = WeekStart.Sunday,
    onChooseDay: (LocalDate) -> Unit = {},
    onPrevMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onDone: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val cells = remember(yearMonth, weekStart) { CalendarMath.buildV5MonthCells(yearMonth, weekStart) }
    val weekdayLetters = remember(weekStart) { CalendarMath.v5WeekdayLetters(weekStart) }

    ListScreen(
        header = {
            ScreenHeader(title = title, nav = HeaderNav.back(onBack), titleStyle = VibeTheme.type.titleMedium) {
                PillButton("Done", onClick = onDone, filled = true)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(VibeIcons.ChevronLeft, "Previous month", onPrevMonth, size = 44.dp)
            VibeText(
                CalendarMath.formatMonthTitle(yearMonth),
                VibeTheme.type.body,
            )
            CircleIconButton(VibeIcons.ArrowRight, "Next month", onNextMonth, size = 44.dp)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 12.dp + VibeTheme.dimens.divider),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                weekdayLetters.forEach { letter ->
                    VibeText(
                        text = letter,
                        style = VibeTheme.type.meta,
                        alpha = VibeAlpha.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { cell ->
                        V5MonthDayCell(
                            date = cell.date,
                            inMonth = cell.inMonth,
                            isToday = cell.inMonth && cell.date == today,
                            isSelected = cell.date == chosenDate,
                            eventCount = if (cell.inMonth && cell.date.dayOfMonth in eventDays) 1 else 0,
                            onPick = { onChooseDay(cell.date) },
                        )
                    }
                }
            }
        }
        VibeText(
            text = CalendarMath.formatV5FullDate(chosenDate),
            style = VibeTheme.type.label,
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

/** Non-mockup v5 right-to-left 4-digit HH:MM keypad time picker. */
@Composable
fun CalPickTimeScreenContent(
    isEnd: Boolean,
    day: LocalDate,
    buffer: TimeInputBuffer,
    onDigit: (String) -> Unit = {},
    onErase: () -> Unit = {},
    onPickDate: () -> Unit = {},
    onDone: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val colors = VibeTheme.colors
    ListScreen(
        header = {
            ScreenHeader(
                title = if (isEnd) "Ends" else "Starts",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                PillButton(
                    text = "Done",
                    onClick = if (buffer.isValid) onDone else null,
                    filled = buffer.isValid,
                )
            }
        },
    ) {
        ListRow(
            title = "Date",
            onClick = onPickDate,
            leading = { IconBadge(VibeIcons.Calendar) },
            trailing = { RowValue(CalendarMath.formatV5ShortDate(day)) },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VibeText(
                text = buffer.groups[0],
                style = VibeTheme.type.displayLarge,
                color = if (buffer.typedGroups >= 2) colors.content else colors.content.copy(alpha = VibeAlpha.Line),
            )
            VibeText(
                text = ":",
                style = VibeTheme.type.displayLarge,
                color = colors.content.copy(alpha = VibeAlpha.Muted),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            VibeText(
                text = buffer.groups[1],
                style = VibeTheme.type.displayLarge,
                color = if (buffer.typedGroups >= 1) colors.content else colors.content.copy(alpha = VibeAlpha.Line),
            )
        }
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            rows.forEach { digits ->
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    digits.forEach { d ->
                        CircleButton(
                            onClick = { onDigit(d) },
                            contentDescription = d,
                            size = 68.dp,
                        ) {
                            VibeText(d, VibeTheme.type.number)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Spacer(Modifier.size(68.dp))
                CircleButton(
                    onClick = { onDigit("0") },
                    contentDescription = "0",
                    size = 68.dp,
                ) {
                    VibeText("0", VibeTheme.type.number)
                }
                CircleIconButton(
                    icon = VibeIcons.Backspace,
                    contentDescription = "Erase",
                    onClick = if (buffer.canErase) onErase else null,
                    size = 68.dp,
                    iconSize = 22.dp,
                )
            }
        }
    }
}

/** Non-mockup v5 text field editor for location, description, people, video URL, or new calendar. */
@Composable
fun CalEditTextScreenContent(
    title: String,
    placeholder: String,
    initialValue: String,
    singleLine: Boolean = true,
    onBack: () -> Unit = {},
    onDone: (String) -> Unit = {},
) {
    val state = rememberTextFieldState(initialText = initialValue)
    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                PillButton("Done", onClick = { onDone(state.text.toString()) }, filled = true)
            }
        },
    ) {
        CalUnderlineTextField(
            state = state,
            placeholder = placeholder,
            height = if (singleLine) 52.dp else 120.dp,
            style = if (singleLine) VibeTheme.type.body else VibeTheme.type.label,
            singleLine = singleLine,
            contentDescription = title,
        )
    }
}

/** Non-mockup v5 option selector list (Repeat, Alert, Calendar, Availability, Settings pickers). */
@Composable
fun CalPickOptionScreenContent(
    title: String,
    options: List<Pair<String, Boolean>>,
    onBack: () -> Unit = {},
    onSelect: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        options.forEachIndexed { idx, (label, selected) ->
            ListRow(
                title = label,
                onClick = { onSelect(idx) },
                trailing = if (selected) {
                    { AccentDot(size = 10.dp) }
                } else {
                    null
                },
            )
        }
    }
}

/** Non-mockup v5 quick responses list from CalSettings. */
@Composable
fun CalQuickResponsesScreenContent(
    responses: List<String>,
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Quick responses",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Replies to guests", top = 8.dp)
        responses.forEach { text ->
            ListRow(title = text)
        }
    }
}

/** Non-mockup v5 soft-Deleted events list (`Settings -> Deleted`). */
@Composable
fun CalDeletedListScreenContent(
    deletedEvents: List<CalendarEvent>,
    zone: ZoneId = ZoneId.systemDefault(),
    onSelectDeleted: (CalendarEvent) -> Unit = {},
    onRequestErase: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Deleted",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (deletedEvents.isEmpty()) {
            VibeText(
                text = "No deleted events",
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = VibeAlpha.Muted,
                modifier = Modifier.padding(top = 20.dp),
            )
        } else {
            SectionLabel(CalendarMath.formatEventCount(deletedEvents.size), top = 8.dp)
            deletedEvents.forEach { event ->
                ListRow(
                    height = 72.dp,
                    onClick = { onSelectDeleted(event) },
                    leading = { EventBar(Modifier.padding(vertical = 14.dp).fillMaxHeight()) },
                ) {
                    RowTitle(event.title.ifBlank { "(No title)" })
                    RowSubtitle(CalendarMath.formatEventWhen(event, zone))
                }
            }
            SectionLabel("Permanent removal", top = 28.dp)
            ListRow(
                title = "Erase deleted events",
                subtitle = "Remove them for good",
                onClick = onRequestErase,
                leading = { IconBadge(VibeIcons.Trash) },
            )
        }
    }
}

/** Non-mockup v5 read-only soft-deleted event detail with `Put back`. */
@Composable
fun CalDeletedDetailScreenContent(
    event: CalendarEvent,
    zone: ZoneId = ZoneId.systemDefault(),
    onPutBack: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val eventDate = remember(event, zone) {
        if (event.allDay) {
            CalendarMath.allDayStartDate(event.startMillis)
        } else {
            Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        }
    }
    ListScreen(
        header = {
            ScreenHeader(title = "", nav = HeaderNav.back(onBack)) {
                PillButton("Put back", onClick = onPutBack, filled = true)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(bottom = 20.dp + VibeTheme.dimens.divider)
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(VibeTheme.colors.content, RoundedCornerShape(3.dp)),
            )
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VibeText(
                    text = event.title.ifBlank { "(No title)" },
                    style = vibeTextStyle(34.sp, FontWeight.ExtraLight, 40.sp),
                )
                VibeText(CalendarMath.formatV5FullDate(eventDate), VibeTheme.type.label, alpha = EventSubtitleAlpha)
                VibeText(
                    CalendarMath.formatV5EventTimeAndRepeat(event, zone),
                    VibeTheme.type.label,
                    alpha = EventSubtitleAlpha,
                )
            }
        }
        if (event.location.isNotBlank()) {
            ListRow(title = event.location, subtitle = "Location", leading = { IconBadge(VibeIcons.MapPin) })
        }
        ListRow(
            title = AlertOption.describeAlert(event.alertMinutes),
            subtitle = "Notification",
            leading = { IconBadge(VibeIcons.Bell) },
        )
        if (event.description.isNotBlank()) {
            SectionLabel("Description", top = 24.dp)
            VibeText(
                text = event.description,
                style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
                alpha = EventDescriptionAlpha,
            )
        }
    }
}

/** Non-mockup v5 step-2 permanent erase confirmation screen. */
@Composable
fun CalEraseConfirmScreenContent(
    deletedCount: Int,
    onEraseAll: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val countLabel = if (deletedCount == 1) "1 deleted event" else "$deletedCount deleted events"
    val buttonLabel = if (deletedCount == 1) "Erase 1 event" else "Erase $deletedCount events"
    ListScreen(
        header = {
            ScreenHeader(
                title = "Erase",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        VibeText(
            text = "Erase $countLabel for good? They will be removed from the phone and cannot be put back.",
            style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
            modifier = Modifier.padding(top = 12.dp, bottom = 32.dp),
        )
        PillButton(
            text = buttonLabel,
            onClick = onEraseAll,
            filled = true,
        )
    }
}

@Composable
private fun CalDeletedDetailMissingFallback(onBack: () -> Unit) {
    ListScreen(header = { ScreenHeader(title = "", nav = HeaderNav.back(onBack)) }) {
        VibeText(
            text = "Event not found",
            style = vibeTextStyle(16.sp, lineHeight = 1.45.em),
            alpha = VibeAlpha.Muted,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}
