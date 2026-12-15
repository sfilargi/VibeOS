/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.UserManager
import android.provider.CalendarContract
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.vibeos.rams.design.AppRow
import org.vibeos.rams.design.Face
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.PairRow
import org.vibeos.rams.design.Place
import org.vibeos.rams.design.PlaceRow
import org.vibeos.rams.design.RamsScreen

/**
 * Snapshot rendered by [HomeScreen] and [HomeScreenContent].
 *
 * Defaults to [HomeLayoutMode.FiveTools] per Owner DECISION-1 Option A, while retaining
 * [HomeLayoutMode.FourPlaces] behind a clean toggle for Phase 6 (`P6.6`).
 */
@Immutable
data class HomeUiState(
    val time: String,
    val date: String,
    val nextEvent: String?,
    val primaryApps: List<InstalledApp>,
    val layoutMode: HomeLayoutMode = HomeLayoutMode.FiveTools,
    val dayOfMonth: Int? = null,
    val showMachineSignal: Boolean = true,
    val placeDescriptions: PlaceDescriptions = PlaceDescriptions(),
)

/** Subtitle lines for the Four-Places layout (matching `CategoryStudy.kt`). */
@Immutable
data class PlaceDescriptions(
    val communication: String = "Phone, Messages, Mail, People",
    val entertainment: String = "Listen, Watch, Read, Photos",
    val tools: String = "Maps, Camera, Clock, Torch and 4 more",
    val machine: String = "Ask for anything else",
)

/**
 * Full-screen production Home surface wrapped in [RamsScreen].
 *
 * StatusLine time/date is omitted on Home (the large 88 sp clock gives the time there,
 * per DESIGN-RULES.md), keeping the top 59 dp band clear of the camera punch-hole.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onControls: () -> Unit,
    onLedger: () -> Unit,
    onAllApps: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPlace: (Place) -> Unit = {},
) {
    RamsScreen(
        modifier = modifier,
        status = null,
    ) {
        HomeScreenContent(
            state = state,
            onLaunchApp = onLaunchApp,
            onControls = onControls,
            onLedger = onLedger,
            onAllApps = onAllApps,
            onOpenPlace = onOpenPlace,
        )
    }
}

/**
 * Pure slot-map body of Home, composable inside either [RamsScreen] (production) or
 * [org.vibeos.rams.design.MockScreen] (host RNG golden screenshot tests).
 *
 * Matches `HomeMockup` (`Screens.kt:57-67`) in [HomeLayoutMode.FiveTools] and
 * `CategoryHomeMockup` (`CategoryStudy.kt:108-116`) in [HomeLayoutMode.FourPlaces].
 */
@Composable
fun ColumnScope.HomeScreenContent(
    state: HomeUiState,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onControls: () -> Unit,
    onLedger: () -> Unit,
    onAllApps: () -> Unit,
    onOpenPlace: (Place) -> Unit = {},
) {
    Spacer(Modifier.height(Grid.Band + 66.dp))
    Face(
        time = state.time,
        date = state.date,
        nextEvent = state.nextEvent,
    )
    when (state.layoutMode) {
        HomeLayoutMode.FiveTools -> {
            FiveToolsHomeBody(
                primaryApps = state.primaryApps,
                dayOfMonth = state.dayOfMonth,
                onLaunchApp = onLaunchApp,
                onControls = onControls,
                onLedger = onLedger,
                onAllApps = onAllApps,
            )
        }
        HomeLayoutMode.FourPlaces -> {
            FourPlacesHomeBody(
                descriptions = state.placeDescriptions,
                showMachineSignal = state.showMachineSignal,
                onOpenPlace = onOpenPlace,
            )
        }
    }
}

@Composable
private fun ColumnScope.FiveToolsHomeBody(
    primaryApps: List<InstalledApp>,
    dayOfMonth: Int?,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onControls: () -> Unit,
    onLedger: () -> Unit,
    onAllApps: () -> Unit,
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    primaryApps.forEach { app ->
        var tileBounds by remember(app.storageKey) { mutableStateOf<Rect?>(null) }
        AppRow(
            name = app.label,
            glyph = app.glyph,
            monogram = app.monogram,
            badgeText = app.profileWord,
            line = true,
            day = dayOfMonth,
            modifier = Modifier.onGloballyPositioned { coords ->
                val windowPos = coords.positionInWindow()
                val origin = IntArray(2)
                view.getLocationOnScreen(origin)
                val left = origin[0] + windowPos.x.roundToInt()
                val top = origin[1] + windowPos.y.roundToInt() +
                    ((coords.size.height - tileSizePx) / 2).coerceAtLeast(0)
                tileBounds = Rect(left, top, left + tileSizePx, top + tileSizePx)
            },
            onClick = { onLaunchApp(app, tileBounds) },
        )
    }

    Spacer(Modifier.weight(1f))
    PairRow(
        left = { HairlineButton("Controls", onClick = onControls, modifier = Modifier.width(Grid.Button)) },
        right = { HairlineButton("Ledger", onClick = onLedger, modifier = Modifier.width(Grid.Button)) },
    )
    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("All apps", "↑", onClick = onAllApps)
    }
}

@Composable
private fun ColumnScope.FourPlacesHomeBody(
    descriptions: PlaceDescriptions,
    showMachineSignal: Boolean,
    onOpenPlace: (Place) -> Unit,
) {
    PlaceRow(
        place = Place.Communication,
        description = descriptions.communication,
        onClick = { onOpenPlace(Place.Communication) },
    )
    PlaceRow(
        place = Place.Entertainment,
        description = descriptions.entertainment,
        onClick = { onOpenPlace(Place.Entertainment) },
    )
    PlaceRow(
        place = Place.Tools,
        description = descriptions.tools,
        line = false,
        onClick = { onOpenPlace(Place.Tools) },
    )
    Spacer(Modifier.weight(1f))
    PlaceRow(
        place = Place.Machine,
        description = descriptions.machine,
        showSignal = showMachineSignal,
        line = false,
        onClick = { onOpenPlace(Place.Machine) },
    )
}

private val HOME_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val HOME_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM")
private val NEXT_DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE ")

/** Ticks on the second boundary and yields the current local date/time. */
@Composable
fun rememberLiveClock(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val waitMs = (1000L - System.currentTimeMillis() % 1000L + 5L).coerceAtLeast(50L)
            delay(waitMs)
            now = LocalDateTime.now()
        }
    }
    return now
}

/** Formats [now] for the 88 sp Home clock face (`"HH:mm"`). */
fun formatHomeTime(now: LocalDateTime): String = now.format(HOME_TIME_FORMATTER)

/** Formats [now] for the quiet Home date line (`"Sunday 13 December"`). */
fun formatHomeDate(now: LocalDateTime): String = now.format(HOME_DATE_FORMATTER)

/**
 * Queries the next non-all-day calendar event in the coming 7 days (`CalendarContract.Instances`).
 *
 * Respects Direct Boot (returns `null` while CE storage is locked) and DESIGN-RULES Rule 7
 * (returns `null` when `READ_CALENDAR` is not granted or no event exists — nothing is invented).
 */
@Composable
fun rememberNextEvent(now: LocalDateTime): String? {
    val context = LocalContext.current
    val minute = now.withSecond(0).withNano(0)
    return remember(minute) {
        val userManager = context.getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return@remember null
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@remember null
        }
        val startMs = System.currentTimeMillis()
        val endMs = startMs + 7L * 24L * 3600L * 1000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(startMs.toString())
            .appendPath(endMs.toString())
            .build()
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
                "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.BEGIN} >= ?",
                arrayOf(startMs.toString()),
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val title = cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() } ?: return@use null
                val begin = Instant.ofEpochMilli(cursor.getLong(1))
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                val dayPrefix = if (begin.toLocalDate() == now.toLocalDate()) {
                    ""
                } else {
                    begin.format(NEXT_DAY_FORMATTER)
                }
                "$dayPrefix${begin.format(HOME_TIME_FORMATTER)}  $title"
            }
        }.getOrNull()
    }
}
