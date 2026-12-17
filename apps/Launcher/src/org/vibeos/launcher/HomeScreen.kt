/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.CalendarContract
import android.view.View
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
 * Defaults to [HomeLayoutMode.FourPlaces] in Phase 6 (`P6.6`, Owner DECISION-1 Option A),
 * omitting [Place.Machine] by default ([showMachine] = `false`) per Owner DECISION-2 & Rule 7.
 */
@Immutable
data class HomeUiState(
    val time: String,
    val date: String,
    val nextEvent: String?,
    val primaryApps: List<InstalledApp>,
    val layoutMode: HomeLayoutMode = HomeLayoutMode.FourPlaces,
    val dayOfMonth: Int? = null,
    val showMachine: Boolean = false,
    val showMachineSignal: Boolean = false,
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
 * Full-screen production Home surface wrapped in transparent [RamsScreen] over the system
 * wallpaper.
 *
 * Text, hairlines, and optional text shadow adapt to the wallpaper's `HINT_SUPPORTS_DARK_TEXT`
 * flag (matching stock OplusLauncher `Themes.java:14-31` / `oplauncher-res.txt:13205-13208,
 * 133645-133662` and AOSP Launcher3 `Themes.java:45-60` / `styles.xml:62-66, 111-116`).
 * StatusLine time/date is omitted on Home (the large 88 sp clock gives the time there),
 * keeping the top 59 dp band clear of the camera punch-hole.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onControls: () -> Unit,
    onLedger: () -> Unit,
    onAllApps: () -> Unit,
    modifier: Modifier = Modifier,
    supportsDarkText: Boolean = false,
    onOpenPlace: (Place) -> Unit = {},
) {
    val density = LocalDensity.current.density
    val surfaceColors = remember(supportsDarkText, density) {
        HomeSurfaceColors.fromWallpaperHints(supportsDarkText, density)
    }
    RamsScreen(
        modifier = modifier,
        status = null,
        background = Color.Transparent,
    ) {
        HomeScreenContent(
            state = state,
            onLaunchApp = onLaunchApp,
            onControls = onControls,
            onLedger = onLedger,
            onAllApps = onAllApps,
            onOpenPlace = onOpenPlace,
            colors = surfaceColors,
        )
    }
}

private const val MAX_CLOCK_FONT_SCALE = 1.3f

/**
 * Non-state mutable holder for tile screen bounds so `.onGloballyPositioned` updates
 * without allocating `IntArray(2)` / `Rect` or triggering Compose snapshot invalidations
 * on scroll frames.
 */
internal class TileBoundsHolder {
    private val screenOrigin = IntArray(2)
    private val rect = Rect()
    private var hasBounds: Boolean = false

    fun update(view: View, coords: LayoutCoordinates, tileSizePx: Int): Rect {
        val windowPos = coords.positionInWindow()
        view.getLocationOnScreen(screenOrigin)
        val left = screenOrigin[0] + windowPos.x.roundToInt()
        val top = screenOrigin[1] + windowPos.y.roundToInt() +
            ((coords.size.height - tileSizePx) / 2).coerceAtLeast(0)
        rect.set(left, top, left + tileSizePx, top + tileSizePx)
        hasBounds = true
        return rect
    }

    fun copyFrom(source: Rect) {
        rect.set(source)
        hasBounds = true
    }

    fun clear() {
        hasBounds = false
    }

    fun snapshotOrNull(): Rect? = if (hasBounds) Rect(rect) else null
}

/**
 * Caps font scaling for display-scale numerals (the 88 sp Home clock face) so large
 * accessibility font scales (1.5x–2.0x) stay legible without pushing controls off-screen.
 * At 1.0x font scale this is a strict no-op.
 */
@Composable
private fun WithCappedFontScale(
    maxScale: Float,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    if (density.fontScale <= maxScale) {
        content()
    } else {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, maxScale),
            content = content,
        )
    }
}

/**
 * Pure slot-map body of Home, composable inside either [RamsScreen] (production) or
 * [org.vibeos.rams.design.MockScreen] (host RNG golden screenshot tests).
 *
 * Matches `HomeMockup` (`Screens.kt:57-67`) in [HomeLayoutMode.FiveTools] and
 * `CategoryHomeMockup` (`CategoryStudy.kt:108-116`) in [HomeLayoutMode.FourPlaces].
 *
 * Keeps the bottom controls (`Controls`, `Ledger`, `All apps ↑`, or `Machine`) pinned while
 * making the upper face + app list vertically scrollable whenever viewport height is tight
 * (landscape or 1.5x–2.0x font scale). At 1.0x portrait `scrollState.maxValue == 0`, so
 * vertical scrolling is disabled and swipe gestures on Home pass cleanly to [LauncherRoot].
 */
@Composable
fun ColumnScope.HomeScreenContent(
    state: HomeUiState,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
    onControls: () -> Unit,
    onLedger: () -> Unit,
    onAllApps: () -> Unit,
    onOpenPlace: (Place) -> Unit = {},
    colors: HomeSurfaceColors = HomeSurfaceColors.Paper,
) {
    val scrollState = rememberScrollState()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val topGap = if (maxHeight < 500.dp) 16.dp else Grid.Band + 66.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = scrollState.maxValue > 0),
        ) {
            Spacer(Modifier.height(topGap))
            WithCappedFontScale(maxScale = MAX_CLOCK_FONT_SCALE) {
                Face(
                    time = state.time,
                    date = state.date,
                    nextEvent = state.nextEvent,
                    textColor = colors.primaryText,
                    quietColor = colors.secondaryText,
                    hairlineColor = colors.hairline,
                    textShadow = colors.textShadow,
                )
            }
            when (state.layoutMode) {
                HomeLayoutMode.FiveTools -> {
                    FiveToolsPrimaryList(
                        primaryApps = state.primaryApps,
                        dayOfMonth = state.dayOfMonth,
                        colors = colors,
                        onLaunchApp = onLaunchApp,
                    )
                }
                HomeLayoutMode.FourPlaces -> {
                    FourPlacesUpperList(
                        descriptions = state.placeDescriptions,
                        colors = colors,
                        onOpenPlace = onOpenPlace,
                    )
                }
            }
        }
    }

    when {
        state.layoutMode == HomeLayoutMode.FourPlaces && state.showMachine -> {
            PlaceRow(
                place = Place.Machine,
                description = state.placeDescriptions.machine,
                showSignal = state.showMachineSignal,
                line = false,
                onClick = { onOpenPlace(Place.Machine) },
                textColor = colors.primaryText,
                quietColor = colors.secondaryText,
                hairlineColor = colors.hairline,
                textShadow = colors.textShadow,
            )
        }
        else -> {
            PairRow(
                left = {
                    HairlineButton(
                        "Controls",
                        onClick = onControls,
                        modifier = Modifier.width(Grid.Button),
                    )
                },
                right = {
                    HairlineButton(
                        "Ledger",
                        onClick = onLedger,
                        modifier = Modifier.width(Grid.Button),
                    )
                },
            )
            Footer {
                Spacer(Modifier.weight(1f))
                ForwardButton("All apps", "↑", onClick = onAllApps)
            }
        }
    }
}

@Composable
private fun FiveToolsPrimaryList(
    primaryApps: List<InstalledApp>,
    dayOfMonth: Int?,
    colors: HomeSurfaceColors,
    onLaunchApp: (InstalledApp, Rect?) -> Unit,
) {
    val view = LocalView.current
    val tileSizePx = with(LocalDensity.current) { Grid.Tile.roundToPx() }

    primaryApps.forEach { app ->
        val boundsHolder = remember(app.storageKey) { TileBoundsHolder() }
        AppRow(
            name = app.label,
            glyph = app.glyph,
            monogram = app.monogram,
            badgeText = app.profileWord,
            line = true,
            day = dayOfMonth,
            modifier = Modifier.onGloballyPositioned { coords ->
                boundsHolder.update(view, coords, tileSizePx)
            },
            onClick = { onLaunchApp(app, boundsHolder.snapshotOrNull()) },
            textColor = colors.primaryText,
            quietColor = colors.secondaryText,
            hairlineColor = colors.hairline,
            textShadow = colors.textShadow,
        )
    }
}

@Composable
private fun FourPlacesUpperList(
    descriptions: PlaceDescriptions,
    colors: HomeSurfaceColors,
    onOpenPlace: (Place) -> Unit,
) {
    PlaceRow(
        place = Place.Communication,
        description = descriptions.communication,
        onClick = { onOpenPlace(Place.Communication) },
        textColor = colors.primaryText,
        quietColor = colors.secondaryText,
        hairlineColor = colors.hairline,
        textShadow = colors.textShadow,
    )
    PlaceRow(
        place = Place.Entertainment,
        description = descriptions.entertainment,
        onClick = { onOpenPlace(Place.Entertainment) },
        textColor = colors.primaryText,
        quietColor = colors.secondaryText,
        hairlineColor = colors.hairline,
        textShadow = colors.textShadow,
    )
    PlaceRow(
        place = Place.Tools,
        description = descriptions.tools,
        line = false,
        onClick = { onOpenPlace(Place.Tools) },
        textColor = colors.primaryText,
        quietColor = colors.secondaryText,
        hairlineColor = colors.hairline,
        textShadow = colors.textShadow,
    )
}

private data class LocaleDateFormatters(
    val homeDate: DateTimeFormatter,
    val nextDayPrefix: DateTimeFormatter,
    val statusFullDate: DateTimeFormatter,
    val statusMediumDate: DateTimeFormatter,
    val statusDayOnly: DateTimeFormatter,
)

private val HOME_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

private val LOCALE_FORMATTERS_CACHE = ConcurrentHashMap<Locale, LocaleDateFormatters>()

private fun formattersFor(locale: Locale): LocaleDateFormatters =
    LOCALE_FORMATTERS_CACHE.computeIfAbsent(locale) { loc ->
        LocaleDateFormatters(
            homeDate = DateTimeFormatter.ofPattern("EEEE d MMMM", loc),
            nextDayPrefix = DateTimeFormatter.ofPattern("EEE ", loc),
            statusFullDate = DateTimeFormatter.ofPattern("EEE d MMM", loc),
            statusMediumDate = DateTimeFormatter.ofPattern("d MMM", loc),
            statusDayOnly = DateTimeFormatter.ofPattern("d", loc),
        )
    }

/**
 * Yields the current local date/time while the host lifecycle is at least [Lifecycle.State.STARTED].
 *
 * Updates immediately on resume/start, on system time/timezone/date/locale broadcasts
 * (`ACTION_TIME_TICK`, `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`, `ACTION_DATE_CHANGED`,
 * `ACTION_LOCALE_CHANGED`), and on minute boundaries — never polling every second or waking while
 * backgrounded.
 */
@Composable
fun rememberLiveClock(): LocalDateTime {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }

    LaunchedEffect(context, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = LocalDateTime.now()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    now = LocalDateTime.now()
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }
            val registered = runCatching {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                true
            }.getOrDefault(false)
            try {
                while (true) {
                    delay(AllAppsSearchSpec.millisUntilNextMinute(System.currentTimeMillis()))
                    now = LocalDateTime.now()
                }
            } finally {
                if (registered) {
                    runCatching { context.unregisterReceiver(receiver) }
                }
            }
        }
    }
    return now
}

/** Formats [now] for the 88 sp Home clock face (`"HH:mm"`). */
fun formatHomeTime(now: LocalDateTime): String = now.format(HOME_TIME_FORMATTER)

/** Formats [now] for the quiet Home date line (`"Sunday 13 December"`) in [locale]. */
fun formatHomeDate(now: LocalDateTime, locale: Locale = Locale.getDefault()): String =
    now.format(formattersFor(locale).homeDate)

/** Formats the `"EEE "` day prefix for next-day calendar commitments in [locale]. */
internal fun formatNextDayPrefix(begin: LocalDateTime, locale: Locale = Locale.getDefault()): String =
    begin.format(formattersFor(locale).nextDayPrefix)

/**
 * Formats longest-first short date candidates (`"Sun 13 Dec"`, `"13 Dec"`, `"13"`) in [locale]
 * for [org.vibeos.rams.design.StatusLine].
 */
fun formatStatusDateCandidates(
    date: LocalDate,
    locale: Locale = Locale.getDefault(),
): List<String> {
    val f = formattersFor(locale)
    return listOf(
        date.format(f.statusFullDate),
        date.format(f.statusMediumDate),
        date.format(f.statusDayOnly),
    )
}

/**
 * Queries the next non-all-day calendar event in the coming 7 days (`CalendarContract.Instances`)
 * off the main thread on [Dispatchers.IO].
 *
 * Re-queries on minute boundaries, locale/timezone changes, `CalendarContract` content updates,
 * and `ACTION_USER_UNLOCKED` (Direct Boot unlock). Respects DESIGN-RULES Rule 7 (returns `null`
 * when `READ_CALENDAR` is not granted or no event exists — nothing is invented).
 */
@Composable
fun rememberNextEvent(now: LocalDateTime): String? {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val locale = remember(config) {
        val locales = config.locales
        if (!locales.isEmpty) locales[0] else Locale.getDefault()
    }
    val minute = now.withSecond(0).withNano(0)
    var refreshNonce by remember { mutableIntStateOf(0) }
    var nextEvent by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        val handler = Handler(Looper.getMainLooper())
        val calendarObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                refreshNonce++
            }
        }
        val observerRegistered = runCatching {
            context.contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI,
                /* notifyForDescendants = */ true,
                calendarObserver,
            )
            true
        }.getOrDefault(false)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                refreshNonce++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val receiverRegistered = runCatching {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            true
        }.getOrDefault(false)

        onDispose {
            if (observerRegistered) {
                runCatching { context.contentResolver.unregisterContentObserver(calendarObserver) }
            }
            if (receiverRegistered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    LaunchedEffect(context, minute, locale, refreshNonce) {
        nextEvent = withContext(Dispatchers.IO) {
            queryNextCalendarEvent(context, now, locale)
        }
    }
    return nextEvent
}

internal fun queryNextCalendarEvent(
    context: Context,
    now: LocalDateTime,
    locale: Locale = Locale.getDefault(),
): String? {
    val userManager = context.getSystemService(UserManager::class.java)
    if (userManager != null && !userManager.isUserUnlocked) {
        return null
    }
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return null
    }
    val startMs = System.currentTimeMillis()
    val endMs = startMs + 7L * 24L * 3600L * 1000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
        .appendPath(startMs.toString())
        .appendPath(endMs.toString())
        .build()
    return runCatching {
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
                formatNextDayPrefix(begin, locale)
            }
            "$dayPrefix${formatHomeTime(begin)}  $title"
        }
    }.getOrNull()
}
