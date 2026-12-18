/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.content.ContentUris
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Standalone VibeOS v5 Calendar activity (`org.vibeos.calendar/.CalendarActivity`), backed by
 * Android's system `CalendarProvider`.
 *
 * Handles normal launch (`ACTION_MAIN`), event viewing (`ACTION_VIEW`), and external event
 * creation/editing (`ACTION_INSERT`, `ACTION_EDIT`).
 */
class CalendarActivity : ComponentActivity() {

    lateinit var store: CalendarStore
        private set

    private lateinit var prefs: CalendarPrefs
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var route by mutableStateOf<CalendarRoute>(
        CalendarRoute.Month(YearMonth.now(), LocalDate.now()),
    )
    private var settings by mutableStateOf(CalendarSettings())
    private var revision by mutableIntStateOf(0)

    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            revision++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        store = CalendarProviderRepository(this)
        prefs = CalendarPrefs(this)
        settings = prefs.load()

        if (savedInstanceState != null) {
            route = restoreRoute(savedInstanceState)
        } else {
            handleIncomingIntent(intent)
        }

        runCatching {
            contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI,
                true,
                calendarObserver,
            )
        }.onFailure { Log.w(TAG, "Failed to register CalendarContract observer", it) }

        setContent {
            var nowMillis by rememberNowMillis()
            CalendarApp(
                store = store,
                route = route,
                nowMillis = nowMillis,
                zone = ZoneId.systemDefault(),
                settings = settings,
                revision = revision,
                onRouteChange = { next ->
                    nowMillis = System.currentTimeMillis()
                    route = next
                },
                onSettingsChange = { updated ->
                    settings = updated
                    prefs.save(updated)
                    revision++
                },
                onOpenNotificationSettings = { openNotificationSettings() },
                onOpenLocation = { location -> openLocation(location) },
                onOpenUrl = { url -> openUrl(url) },
                onDataChanged = { revision++ },
                onCloseApp = { finish() },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        revision++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        when (val r = route) {
            is CalendarRoute.Month -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_MONTH)
                outState.putInt(KEY_YEAR, r.yearMonth.year)
                outState.putInt(KEY_MONTH, r.yearMonth.monthValue)
                r.selectedDate?.let { outState.putLong(KEY_DAY_EPOCH, it.toEpochDay()) }
            }
            is CalendarRoute.Week -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_WEEK)
                outState.putLong(KEY_DAY_EPOCH, r.anchorDate.toEpochDay())
            }
            is CalendarRoute.Day -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_DAY)
                outState.putLong(KEY_DAY_EPOCH, r.date.toEpochDay())
            }
            is CalendarRoute.Schedule -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_SCHEDULE)
                outState.putLong(KEY_DAY_EPOCH, r.anchorDate.toEpochDay())
            }
            is CalendarRoute.EventDetail -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_EVENT_DETAIL)
                outState.putLong(KEY_EVENT_ID, r.eventId)
                outState.putLong(KEY_BACK_DAY_EPOCH, r.backDate.toEpochDay())
                outState.putString(KEY_BACK_TAB, r.backTab.name)
                r.occurrenceStartMillis?.let { outState.putLong(KEY_OCC_START, it) }
                r.occurrenceEndMillis?.let { outState.putLong(KEY_OCC_END, it) }
            }
            is CalendarRoute.Editor -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_EDITOR)
                saveDraft(outState, r.draft)
                r.backDate?.let { outState.putLong(KEY_BACK_DAY_EPOCH, it.toEpochDay()) }
                outState.putString(KEY_BACK_TAB, r.backTab.name)
            }
            is CalendarRoute.Settings -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_SETTINGS)
                outState.putString(KEY_BACK_TAB, r.returnTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.PickDay -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_PICK_DAY)
                saveDraft(outState, r.draft)
                r.backDate?.let { outState.putLong(KEY_BACK_DAY_EPOCH, it.toEpochDay()) }
                outState.putString(KEY_BACK_TAB, r.backTab.name)
                outState.putInt(KEY_YEAR, r.viewingMonth.year)
                outState.putInt(KEY_MONTH, r.viewingMonth.monthValue)
                outState.putBoolean(KEY_IS_END, r.isEnd)
            }
            is CalendarRoute.PickTime -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_PICK_TIME)
                saveDraft(outState, r.draft)
                r.backDate?.let { outState.putLong(KEY_BACK_DAY_EPOCH, it.toEpochDay()) }
                outState.putString(KEY_BACK_TAB, r.backTab.name)
                outState.putBoolean(KEY_IS_END, r.isEnd)
                outState.putString(KEY_TIME_DIGITS, r.buffer.digits)
                outState.putBoolean(KEY_TIME_PRISTINE, r.buffer.pristine)
            }
            is CalendarRoute.EditField -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_EDIT_FIELD)
                outState.putString(KEY_SUB_KIND, r.kind.name)
                r.draft?.let {
                    outState.putBoolean(KEY_HAS_DRAFT, true)
                    saveDraft(outState, it)
                }
                r.backDate?.let { outState.putLong(KEY_BACK_DAY_EPOCH, it.toEpochDay()) }
                outState.putString(KEY_BACK_TAB, r.backTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.PickOption -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_PICK_OPTION)
                outState.putString(KEY_SUB_KIND, r.kind.name)
                r.draft?.let {
                    outState.putBoolean(KEY_HAS_DRAFT, true)
                    saveDraft(outState, it)
                }
                r.backDate?.let { outState.putLong(KEY_BACK_DAY_EPOCH, it.toEpochDay()) }
                outState.putString(KEY_BACK_TAB, r.backTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.QuickResponses -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_QUICK_RESPONSES)
                outState.putString(KEY_BACK_TAB, r.returnTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.DeletedList -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_DELETED_LIST)
                outState.putInt(KEY_YEAR, r.returnMonth.year)
                outState.putInt(KEY_MONTH, r.returnMonth.monthValue)
                outState.putString(KEY_BACK_TAB, r.returnTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.DeletedDetail -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_DELETED_DETAIL)
                outState.putLong(KEY_EVENT_ID, r.deletedId)
                outState.putInt(KEY_YEAR, r.returnMonth.year)
                outState.putInt(KEY_MONTH, r.returnMonth.monthValue)
                outState.putString(KEY_BACK_TAB, r.returnTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
            is CalendarRoute.EraseConfirm -> {
                outState.putString(KEY_ROUTE_KIND, ROUTE_ERASE_CONFIRM)
                outState.putInt(KEY_YEAR, r.returnMonth.year)
                outState.putInt(KEY_MONTH, r.returnMonth.monthValue)
                outState.putString(KEY_BACK_TAB, r.returnTab.name)
                outState.putLong(KEY_DAY_EPOCH, r.returnDate.toEpochDay())
            }
        }
    }

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(calendarObserver) }
        if (::store.isInitialized) {
            ioExecutor.execute { store.close() }
        }
        ioExecutor.shutdown()
        super.onDestroy()
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }
            .onFailure { Log.w(TAG, "Unable to open notification settings", it) }
    }

    private fun openLocation(location: String) {
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(location)}")
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            .onFailure { Log.w(TAG, "Unable to open location intent for $location", it) }
    }

    private fun openUrl(rawUrl: String) {
        val normalized = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized))) }
            .onFailure { Log.w(TAG, "Unable to open meeting URL $normalized", it) }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val zone = ZoneId.systemDefault()
        val action = intent.action

        // Direct event open from reminder notification or VIEW content://com.android.calendar/events/<id>
        val explicitEventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        if (explicitEventId > 0L) {
            openEventById(explicitEventId, zone)
            return
        }

        when (action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null) {
                    val path = uri.path.orEmpty()
                    if (path.contains("/events/")) {
                        val id = runCatching { ContentUris.parseId(uri) }.getOrDefault(-1L)
                        if (id > 0L) {
                            openEventById(id, zone)
                            return
                        }
                    } else if (path.contains("/time/")) {
                        val epoch = uri.lastPathSegment?.toLongOrNull()
                        if (epoch != null && epoch > 0L) {
                            val date = Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate()
                            route = CalendarRoute.Day(date)
                            return
                        }
                    }
                }
            }

            Intent.ACTION_INSERT, Intent.ACTION_EDIT -> {
                val titleExtra = if (intent.hasExtra(CalendarContract.Events.TITLE)) {
                    intent.getStringExtra(CalendarContract.Events.TITLE)
                } else {
                    null
                }
                val placeExtra = if (intent.hasExtra(CalendarContract.Events.EVENT_LOCATION)) {
                    intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION)
                } else {
                    null
                }
                val descExtra = if (intent.hasExtra(CalendarContract.Events.DESCRIPTION)) {
                    intent.getStringExtra(CalendarContract.Events.DESCRIPTION)
                } else {
                    null
                }
                val allDayExtra = if (intent.hasExtra(CalendarContract.EXTRA_EVENT_ALL_DAY)) {
                    intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
                } else {
                    null
                }
                val beginMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L)
                val endMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L)

                val editEventId = if (action == Intent.ACTION_EDIT) {
                    intent.data?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
                        ?.takeIf { it > 0L }
                } else {
                    null
                }

                if (editEventId != null) {
                    ioExecutor.execute {
                        val existing = store.queryEventById(editEventId)
                        val draft = CalendarMath.draftFromIntentExtras(
                            title = titleExtra,
                            place = placeExtra,
                            description = descExtra,
                            allDay = allDayExtra,
                            beginMillis = beginMillis,
                            endMillis = endMillis,
                            zone = zone,
                            baseEvent = existing,
                        )
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                route = CalendarRoute.Editor(draft = draft, backDate = null)
                            }
                        }
                    }
                } else {
                    val draft = CalendarMath.draftFromIntentExtras(
                        title = titleExtra,
                        place = placeExtra,
                        description = descExtra,
                        allDay = allDayExtra,
                        beginMillis = beginMillis,
                        endMillis = endMillis,
                        zone = zone,
                        baseEvent = null,
                    )
                    route = CalendarRoute.Editor(draft = draft, backDate = null)
                }
            }
        }
    }

    private fun openEventById(eventId: Long, zone: ZoneId) {
        ioExecutor.execute {
            val ev = store.queryEventById(eventId)
            if (ev != null) {
                val backDate = if (ev.allDay) {
                    CalendarMath.allDayStartDate(ev.startMillis)
                } else {
                    Instant.ofEpochMilli(ev.startMillis).atZone(zone).toLocalDate()
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        route = CalendarRoute.EventDetail(ev.id, backDate, CalendarViewTab.Day)
                    }
                }
            }
        }
    }

    private fun saveDraft(out: Bundle, draft: EventDraft) {
        draft.editingEventId?.let { out.putLong(KEY_DRAFT_EDIT_ID, it) }
        out.putString(KEY_DRAFT_TITLE, draft.title)
        out.putString(KEY_DRAFT_PLACE, draft.place)
        out.putString(KEY_DRAFT_DESC, draft.description)
        out.putLong(KEY_DRAFT_DAY_EPOCH, draft.day.toEpochDay())
        draft.endDay?.let { out.putLong(KEY_DRAFT_END_DAY_EPOCH, it.toEpochDay()) }
        out.putBoolean(KEY_DRAFT_ALL_DAY, draft.allDay)
        out.putInt(KEY_DRAFT_START_H, draft.startHour)
        out.putInt(KEY_DRAFT_START_M, draft.startMinute)
        out.putInt(KEY_DRAFT_END_H, draft.endHour)
        out.putInt(KEY_DRAFT_END_M, draft.endMinute)
        out.putInt(KEY_DRAFT_REPEAT, draft.repeat.ordinal)
        out.putInt(KEY_DRAFT_ALERT, draft.alert.ordinal)
        draft.originalRrule?.let { out.putString(KEY_DRAFT_ORIG_RRULE, it) }
        out.putBoolean(KEY_DRAFT_REPEAT_MOD, draft.repeatModified)
        draft.originalAlertMinutes?.let { out.putInt(KEY_DRAFT_ORIG_ALERT, it) }
        out.putBoolean(KEY_DRAFT_ALERT_MOD, draft.alertModified)
        draft.calendarId?.let { out.putLong(KEY_DRAFT_CAL_ID, it) }
        out.putString(KEY_DRAFT_CAL_NAME, draft.calendarName)
        out.putString(KEY_DRAFT_TZ_ID, draft.timeZoneId)
        out.putInt(KEY_DRAFT_AVAIL, draft.availability.providerValue)
        out.putStringArrayList(KEY_DRAFT_ATTENDEES, ArrayList(draft.attendees))
        out.putString(KEY_DRAFT_CONF_URL, draft.conferenceUrl)
    }

    private fun restoreDraft(state: Bundle): EventDraft = EventDraft(
        editingEventId = if (state.containsKey(KEY_DRAFT_EDIT_ID)) state.getLong(KEY_DRAFT_EDIT_ID) else null,
        title = state.getString(KEY_DRAFT_TITLE).orEmpty(),
        place = state.getString(KEY_DRAFT_PLACE).orEmpty(),
        description = state.getString(KEY_DRAFT_DESC).orEmpty(),
        day = LocalDate.ofEpochDay(state.getLong(KEY_DRAFT_DAY_EPOCH, LocalDate.now().toEpochDay())),
        endDay = if (state.containsKey(KEY_DRAFT_END_DAY_EPOCH)) {
            LocalDate.ofEpochDay(state.getLong(KEY_DRAFT_END_DAY_EPOCH))
        } else {
            null
        },
        allDay = state.getBoolean(KEY_DRAFT_ALL_DAY, false),
        startHour = state.getInt(KEY_DRAFT_START_H, 9),
        startMinute = state.getInt(KEY_DRAFT_START_M, 0),
        endHour = state.getInt(KEY_DRAFT_END_H, 10),
        endMinute = state.getInt(KEY_DRAFT_END_M, 0),
        repeat = RepeatRule.fromIndex(state.getInt(KEY_DRAFT_REPEAT, 0)),
        alert = AlertOption.fromIndex(state.getInt(KEY_DRAFT_ALERT, 0)),
        originalRrule = state.getString(KEY_DRAFT_ORIG_RRULE),
        repeatModified = state.getBoolean(KEY_DRAFT_REPEAT_MOD, false),
        originalAlertMinutes = if (state.containsKey(KEY_DRAFT_ORIG_ALERT)) {
            state.getInt(KEY_DRAFT_ORIG_ALERT)
        } else {
            null
        },
        alertModified = state.getBoolean(KEY_DRAFT_ALERT_MOD, false),
        calendarId = if (state.containsKey(KEY_DRAFT_CAL_ID)) state.getLong(KEY_DRAFT_CAL_ID) else null,
        calendarName = state.getString(KEY_DRAFT_CAL_NAME).orEmpty(),
        timeZoneId = state.getString(KEY_DRAFT_TZ_ID).orEmpty(),
        availability = EventAvailability.fromProviderValue(state.getInt(KEY_DRAFT_AVAIL, 0)),
        attendees = state.getStringArrayList(KEY_DRAFT_ATTENDEES)?.toList().orEmpty(),
        conferenceUrl = state.getString(KEY_DRAFT_CONF_URL).orEmpty(),
    )

    private fun restoreYearMonth(state: Bundle): YearMonth {
        val now = YearMonth.now()
        val year = state.getInt(KEY_YEAR, now.year)
        val month = state.getInt(KEY_MONTH, now.monthValue).coerceIn(1, 12)
        return YearMonth.of(year, month)
    }

    private fun restoreBackDate(state: Bundle): LocalDate? =
        if (state.containsKey(KEY_BACK_DAY_EPOCH)) {
            LocalDate.ofEpochDay(state.getLong(KEY_BACK_DAY_EPOCH))
        } else {
            null
        }

    private fun restoreDay(state: Bundle): LocalDate =
        LocalDate.ofEpochDay(state.getLong(KEY_DAY_EPOCH, LocalDate.now().toEpochDay()))

    private fun restoreBackTab(state: Bundle): CalendarViewTab =
        CalendarViewTab.fromName(state.getString(KEY_BACK_TAB))

    private fun restoreRoute(state: Bundle): CalendarRoute = when (state.getString(KEY_ROUTE_KIND)) {
        ROUTE_MONTH -> CalendarRoute.Month(
            yearMonth = restoreYearMonth(state),
            selectedDate = if (state.containsKey(KEY_DAY_EPOCH)) restoreDay(state) else null,
        )
        ROUTE_WEEK -> CalendarRoute.Week(restoreDay(state))
        ROUTE_DAY -> CalendarRoute.Day(restoreDay(state))
        ROUTE_SCHEDULE -> CalendarRoute.Schedule(restoreDay(state))
        ROUTE_EVENT_DETAIL -> CalendarRoute.EventDetail(
            eventId = state.getLong(KEY_EVENT_ID, -1L),
            backDate = restoreBackDate(state) ?: LocalDate.now(),
            backTab = restoreBackTab(state),
            occurrenceStartMillis = if (state.containsKey(KEY_OCC_START)) state.getLong(KEY_OCC_START) else null,
            occurrenceEndMillis = if (state.containsKey(KEY_OCC_END)) state.getLong(KEY_OCC_END) else null,
        )
        ROUTE_EDITOR -> CalendarRoute.Editor(
            draft = restoreDraft(state),
            backDate = restoreBackDate(state),
            backTab = restoreBackTab(state),
        )
        ROUTE_SETTINGS -> CalendarRoute.Settings(
            returnTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_PICK_DAY -> CalendarRoute.PickDay(
            draft = restoreDraft(state),
            backDate = restoreBackDate(state),
            backTab = restoreBackTab(state),
            viewingMonth = restoreYearMonth(state),
            isEnd = state.getBoolean(KEY_IS_END, false),
        )
        ROUTE_PICK_TIME -> CalendarRoute.PickTime(
            draft = restoreDraft(state),
            backDate = restoreBackDate(state),
            backTab = restoreBackTab(state),
            isEnd = state.getBoolean(KEY_IS_END, false),
            buffer = TimeInputBuffer(
                digits = state.getString(KEY_TIME_DIGITS).orEmpty(),
                pristine = state.getBoolean(KEY_TIME_PRISTINE, false),
            ),
        )
        ROUTE_EDIT_FIELD -> CalendarRoute.EditField(
            kind = EditorTextFieldKind.fromName(state.getString(KEY_SUB_KIND)),
            draft = if (state.getBoolean(KEY_HAS_DRAFT, false)) restoreDraft(state) else null,
            backDate = restoreBackDate(state),
            backTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_PICK_OPTION -> CalendarRoute.PickOption(
            kind = OptionPickerKind.fromName(state.getString(KEY_SUB_KIND)),
            draft = if (state.getBoolean(KEY_HAS_DRAFT, false)) restoreDraft(state) else null,
            backDate = restoreBackDate(state),
            backTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_QUICK_RESPONSES -> CalendarRoute.QuickResponses(
            returnTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_DELETED_LIST -> CalendarRoute.DeletedList(
            returnMonth = restoreYearMonth(state),
            returnTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_DELETED_DETAIL -> CalendarRoute.DeletedDetail(
            deletedId = state.getLong(KEY_EVENT_ID, -1L),
            returnMonth = restoreYearMonth(state),
            returnTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        ROUTE_ERASE_CONFIRM -> CalendarRoute.EraseConfirm(
            returnMonth = restoreYearMonth(state),
            returnTab = restoreBackTab(state),
            returnDate = restoreDay(state),
        )
        else -> CalendarRoute.Month(YearMonth.now(), LocalDate.now())
    }

    @androidx.compose.runtime.Composable
    private fun rememberNowMillis() = androidx.compose.runtime.remember {
        mutableLongStateOf(System.currentTimeMillis())
    }.also { state ->
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000L)
                state.longValue = System.currentTimeMillis()
            }
        }
    }

    companion object {
        private const val TAG = "CalendarActivity"
        const val EXTRA_EVENT_ID = "org.vibeos.calendar.EXTRA_EVENT_ID"

        private const val KEY_ROUTE_KIND = "cal_route_kind"
        private const val KEY_YEAR = "cal_year"
        private const val KEY_MONTH = "cal_month"
        private const val KEY_DAY_EPOCH = "cal_day_epoch"
        private const val KEY_BACK_DAY_EPOCH = "cal_back_day_epoch"
        private const val KEY_BACK_TAB = "cal_back_tab"
        private const val KEY_EVENT_ID = "cal_event_id"
        private const val KEY_OCC_START = "cal_occ_start"
        private const val KEY_OCC_END = "cal_occ_end"
        private const val KEY_IS_END = "cal_is_end"
        private const val KEY_TIME_DIGITS = "cal_time_digits"
        private const val KEY_TIME_PRISTINE = "cal_time_pristine"
        private const val KEY_SUB_KIND = "cal_sub_kind"
        private const val KEY_HAS_DRAFT = "cal_has_draft"

        private const val KEY_DRAFT_EDIT_ID = "cal_draft_edit_id"
        private const val KEY_DRAFT_TITLE = "cal_draft_title"
        private const val KEY_DRAFT_PLACE = "cal_draft_place"
        private const val KEY_DRAFT_DESC = "cal_draft_desc"
        private const val KEY_DRAFT_DAY_EPOCH = "cal_draft_day_epoch"
        private const val KEY_DRAFT_END_DAY_EPOCH = "cal_draft_end_day_epoch"
        private const val KEY_DRAFT_ALL_DAY = "cal_draft_all_day"
        private const val KEY_DRAFT_START_H = "cal_draft_start_h"
        private const val KEY_DRAFT_START_M = "cal_draft_start_m"
        private const val KEY_DRAFT_END_H = "cal_draft_end_h"
        private const val KEY_DRAFT_END_M = "cal_draft_end_m"
        private const val KEY_DRAFT_REPEAT = "cal_draft_repeat"
        private const val KEY_DRAFT_ALERT = "cal_draft_alert"
        private const val KEY_DRAFT_ORIG_RRULE = "cal_draft_orig_rrule"
        private const val KEY_DRAFT_REPEAT_MOD = "cal_draft_repeat_mod"
        private const val KEY_DRAFT_ORIG_ALERT = "cal_draft_orig_alert"
        private const val KEY_DRAFT_ALERT_MOD = "cal_draft_alert_mod"
        private const val KEY_DRAFT_CAL_ID = "cal_draft_cal_id"
        private const val KEY_DRAFT_CAL_NAME = "cal_draft_cal_name"
        private const val KEY_DRAFT_TZ_ID = "cal_draft_tz_id"
        private const val KEY_DRAFT_AVAIL = "cal_draft_avail"
        private const val KEY_DRAFT_ATTENDEES = "cal_draft_attendees"
        private const val KEY_DRAFT_CONF_URL = "cal_draft_conf_url"

        private const val ROUTE_MONTH = "month"
        private const val ROUTE_WEEK = "week"
        private const val ROUTE_DAY = "day"
        private const val ROUTE_SCHEDULE = "schedule"
        private const val ROUTE_EVENT_DETAIL = "event_detail"
        private const val ROUTE_EDITOR = "editor"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_PICK_DAY = "pick_day"
        private const val ROUTE_PICK_TIME = "pick_time"
        private const val ROUTE_EDIT_FIELD = "edit_field"
        private const val ROUTE_PICK_OPTION = "pick_option"
        private const val ROUTE_QUICK_RESPONSES = "quick_responses"
        private const val ROUTE_DELETED_LIST = "deleted_list"
        private const val ROUTE_DELETED_DETAIL = "deleted_detail"
        private const val ROUTE_ERASE_CONFIRM = "erase_confirm"
    }
}
