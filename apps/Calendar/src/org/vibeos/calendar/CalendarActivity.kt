/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import android.content.ContentUris
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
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

/**
 * Standalone RamsOS Calendar activity (`org.vibeos.calendar/.CalendarActivity`), backed by
 * Android's system `CalendarProvider`.
 *
 * Handles normal launch (`ACTION_MAIN`), event viewing (`ACTION_VIEW`), and external event
 * creation/editing (`ACTION_INSERT`, `ACTION_EDIT`).
 */
class CalendarActivity : ComponentActivity() {

    lateinit var store: CalendarStore
        private set

    private var route by mutableStateOf<CalendarRoute>(
        CalendarRoute.Month(YearMonth.now()),
    )
    private var revision by mutableIntStateOf(0)

    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            revision++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        store = CalendarProviderRepository(this)
        handleIncomingIntent(intent)

        runCatching {
            contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI,
                true,
                calendarObserver,
            )
        }

        setContent {
            var nowMillis by rememberNowMillis()
            CalendarApp(
                store = store,
                route = route,
                nowMillis = nowMillis,
                zone = ZoneId.systemDefault(),
                revision = revision,
                onRouteChange = { next ->
                    nowMillis = System.currentTimeMillis()
                    route = next
                },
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

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(calendarObserver) }
        if (::store.isInitialized) {
            store.close()
        }
        super.onDestroy()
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
                val title = intent.getStringExtra(CalendarContract.Events.TITLE).orEmpty()
                val place = intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION).orEmpty()
                val description = intent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty()
                val allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
                val beginMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1L)
                val endMillis = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, -1L)

                val day: LocalDate
                val startHour: Int
                val startMinute: Int
                val endHour: Int
                val endMinute: Int
                if (beginMillis > 0L) {
                    val startZdt = Instant.ofEpochMilli(beginMillis).atZone(zone)
                    day = startZdt.toLocalDate()
                    startHour = startZdt.hour
                    startMinute = startZdt.minute
                    val endZdt = if (endMillis > beginMillis) {
                        Instant.ofEpochMilli(endMillis).atZone(zone)
                    } else {
                        startZdt.plusHours(1)
                    }
                    endHour = endZdt.hour
                    endMinute = endZdt.minute
                } else {
                    day = LocalDate.now(zone)
                    startHour = 9
                    startMinute = 0
                    endHour = 10
                    endMinute = 0
                }
                route = CalendarRoute.Editor(
                    draft = EventDraft(
                        title = title,
                        place = place,
                        description = description,
                        day = day,
                        allDay = allDay,
                        startHour = startHour,
                        startMinute = startMinute,
                        endHour = endHour,
                        endMinute = endMinute,
                    ),
                    backDate = null,
                )
            }
        }
    }

    private fun openEventById(eventId: Long, zone: ZoneId) {
        val ev = store.queryEventById(eventId)
        if (ev != null) {
            val backDate = if (ev.allDay) {
                CalendarMath.allDayStartDate(ev.startMillis)
            } else {
                Instant.ofEpochMilli(ev.startMillis).atZone(zone).toLocalDate()
            }
            route = CalendarRoute.EventDetail(ev.id, backDate)
        }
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
        const val EXTRA_EVENT_ID = "org.vibeos.calendar.EXTRA_EVENT_ID"
    }
}
