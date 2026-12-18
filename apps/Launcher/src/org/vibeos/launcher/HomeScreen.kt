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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle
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

/** One centred glance line shown below the Home clock (weather or next calendar event). */
@Immutable
data class HomeGlanceData(
    val primary: String,
    val detail: String,
)

/**
 * Snapshot rendered by [HomeScreen] (mockup `Home.dc.html`).
 *
 * [weather] is `null` in production until a real weather data source exists (no fake data).
 * [calendarEvent] is populated from `CalendarContract.Instances` when `READ_CALENDAR` is granted.
 */
@Immutable
data class HomeUiState(
    val clockText: String,
    val weather: HomeGlanceData? = null,
    val calendarEvent: HomeGlanceData? = null,
)

private data class HomeGroupSpec(
    val title: String,
    val top: Dp,
    val targets: List<HomeAppTarget>,
)

/** Exact four groups and vertical positions from `Home.dc.html` (source of truth). */
private val HomeGroups = listOf(
    HomeGroupSpec(
        title = "Communication",
        top = 244.dp,
        targets = listOf(
            HomeAppTarget.Phone,
            HomeAppTarget.Messages,
            HomeAppTarget.Mail,
            HomeAppTarget.Contacts,
        ),
    ),
    HomeGroupSpec(
        title = "Entertainment",
        top = 372.dp,
        targets = listOf(
            HomeAppTarget.Camera,
            HomeAppTarget.Photos,
            HomeAppTarget.Videos,
            HomeAppTarget.Music,
            HomeAppTarget.Podcasts,
        ),
    ),
    HomeGroupSpec(
        title = "Tools",
        top = 500.dp,
        targets = listOf(
            HomeAppTarget.Calendar,
            HomeAppTarget.Calculator,
            HomeAppTarget.Notes,
            HomeAppTarget.Clock,
        ),
    ),
    HomeGroupSpec(
        title = "Machine",
        top = 771.dp,
        targets = listOf(
            HomeAppTarget.Settings,
            HomeAppTarget.Files,
            HomeAppTarget.Battery,
            HomeAppTarget.Network,
        ),
    ),
)

/** Home glance text: 16 / 22, 300, tabular numbers (`Home.dc.html:22,27`). */
private val HomeLine: TextStyle = vibeTextStyle(16.sp, FontWeight.Light, 22.sp, tabularNumbers = true)

/**
 * VibeOS v5 categorised Home screen (mockup `Home.dc.html`, ported from handover `HomeScreen.kt`).
 *
 * - Top grabber (`top = 8.dp`, `120 x 36 dp` hit area, `48 x 4 dp` bar at `VibeAlpha.Faint`)
 *   opens notifications and quick settings (`onExpandNotifications`).
 * - Live clock (`top = 72.dp`), optional weather glance (`top = 132.dp`), and next calendar
 *   event glance (`top = 164.dp`).
 * - Four categorised app rows (`Communication`, `Entertainment`, `Tools`, `Machine`) at exact
 *   mockup coordinates (`244`, `372`, `500`, `771.dp`), with `64 dp` `CircleIconButton`s (`26 dp`
 *   icons). Tapping `"Communication"` opens the v5 [CommunicationScreen].
 *
 * When [transparentBackground] is `true` (inside `MainActivity` with `Theme.RamsLauncher.Home`),
 * the root renders transparently over the pure `#000000` default system wallpaper.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenTarget: (HomeAppTarget, Rect?) -> Unit,
    onExpandNotifications: () -> Unit,
    onOpenCommunication: () -> Unit,
    modifier: Modifier = Modifier,
    onLedger: () -> Unit = onExpandNotifications,
    transparentBackground: Boolean = false,
) {
    val colors = VibeTheme.colors
    val margin = VibeTheme.dimens.pageMargin
    val view = LocalView.current
    val buttonSizePx = with(LocalDensity.current) { 64.dp.roundToPx() }
    val bgColor = if (transparentBackground) Color.Transparent else colors.background

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        if (maxHeight >= 880.dp) {
            // Exact mockup coordinates (412 x 915 frame on 424 x 933 dp macan).
            HomeTopGrabber(
                onExpandNotifications = onLedger,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            )

            VibeText(
                text = state.clockText,
                style = VibeTheme.type.displayClock,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 72.dp)
                    .fillMaxWidth(),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )

            state.weather?.let { weather ->
                HomeGlanceLine(
                    icon = VibeIcons.CloudSun,
                    iconSize = 20.dp,
                    gap = 8.dp,
                    style = HomeLine,
                    text = weather.primary,
                    detail = weather.detail,
                    modifier = Modifier.align(Alignment.TopStart).padding(top = 132.dp),
                )
            }

            state.calendarEvent?.let { event ->
                HomeGlanceLine(
                    icon = VibeIcons.Calendar,
                    iconSize = 18.dp,
                    gap = 8.dp,
                    style = HomeLine,
                    text = event.primary,
                    detail = event.detail,
                    onClick = { onOpenTarget(HomeAppTarget.Calendar, null) },
                    modifier = Modifier.align(Alignment.TopStart).padding(top = 164.dp),
                )
            }

            HomeGroups.forEach { group ->
                HomeCategoryGroup(
                    group = group,
                    view = view,
                    buttonSizePx = buttonSizePx,
                    onOpenTarget = onOpenTarget,
                    onGroupClick = if (group.title == "Communication") onOpenCommunication else null,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = group.top, start = margin, end = margin)
                        .fillMaxWidth(),
                )
            }
        } else {
            // Compact / landscape viewport fallback so all controls remain reachable.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HomeTopGrabber(
                    onExpandNotifications = onLedger,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(20.dp))
                VibeText(
                    text = state.clockText,
                    style = VibeTheme.type.displayClock,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                state.weather?.let { weather ->
                    Spacer(Modifier.height(12.dp))
                    HomeGlanceLine(
                        icon = VibeIcons.CloudSun,
                        iconSize = 20.dp,
                        gap = 8.dp,
                        style = HomeLine,
                        text = weather.primary,
                        detail = weather.detail,
                    )
                }
                state.calendarEvent?.let { event ->
                    Spacer(Modifier.height(10.dp))
                    HomeGlanceLine(
                        icon = VibeIcons.Calendar,
                        iconSize = 18.dp,
                        gap = 8.dp,
                        style = HomeLine,
                        text = event.primary,
                        detail = event.detail,
                        onClick = { onOpenTarget(HomeAppTarget.Calendar, null) },
                    )
                }
                HomeGroups.forEach { group ->
                    Spacer(Modifier.height(28.dp))
                    HomeCategoryGroup(
                        group = group,
                        view = view,
                        buttonSizePx = buttonSizePx,
                        onOpenTarget = onOpenTarget,
                        onGroupClick = if (group.title == "Communication") onOpenCommunication else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = margin),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTopGrabber(
    onExpandNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VibeTheme.colors
    Box(
        modifier = modifier
            .size(width = 120.dp, height = 36.dp)
            .vibeClickable(onExpandNotifications, label = "Open notifications and quick settings"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 48.dp, height = 4.dp)
                .background(colors.content.copy(alpha = VibeAlpha.Faint), RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
private fun HomeGlanceLine(
    icon: ImageVector,
    iconSize: Dp,
    gap: Dp,
    style: TextStyle,
    text: String,
    detail: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.vibeClickable(onClick) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VibeIcon(icon, iconSize)
        VibeText(text, style)
        if (detail.isNotEmpty()) {
            VibeText(detail, style, alpha = VibeAlpha.Soft)
        }
    }
}

@Composable
private fun HomeCategoryGroup(
    group: HomeGroupSpec,
    view: View,
    buttonSizePx: Int,
    onOpenTarget: (HomeAppTarget, Rect?) -> Unit,
    onGroupClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VibeText(
            text = group.title,
            style = VibeTheme.type.group,
            alpha = VibeAlpha.Muted,
            modifier = Modifier
                .semantics { heading() }
                .then(if (onGroupClick != null) Modifier.vibeClickable(onGroupClick) else Modifier),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            group.targets.forEach { target ->
                val boundsHolder = remember(target) { TileBoundsHolder() }
                OutlinedCircleIconButton(
                    icon = target.icon,
                    contentDescription = target.label,
                    onClick = { onOpenTarget(target, boundsHolder.snapshotOrNull()) },
                    size = 64.dp,
                    iconSize = 26.dp,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        boundsHolder.update(view, coords, buttonSizePx)
                    },
                )
            }
        }
    }
}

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

private data class LocaleDateFormatters(
    val homeDate: DateTimeFormatter,
    val nextDayPrefix: DateTimeFormatter,
    val statusFullDate: DateTimeFormatter,
    val statusMediumDate: DateTimeFormatter,
    val statusDayOnly: DateTimeFormatter,
    val eventTime12h: DateTimeFormatter,
)

private val HOME_TIME_24H_FORMATTER: DateTimeFormatter =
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
            eventTime12h = DateTimeFormatter.ofPattern("h:mm a", loc),
        )
    }

/**
 * Yields the current local date/time while the host lifecycle is at least [Lifecycle.State.STARTED].
 *
 * Updates immediately on resume/start, on system time/timezone/date/locale broadcasts,
 * and on minute boundaries — never polling every second or waking while backgrounded.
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

/**
 * Formats [now] for the VibeOS v5 Home clock (`Home.dc.html:80-82`): 12-hour, no leading zero,
 * no AM/PM (e.g. `"8:23"`, `"12:05"`).
 */
fun formatV5HomeClock(now: LocalDateTime): String {
    val h = now.hour % 12
    val hour12 = if (h == 0) 12 else h
    return "$hour12:${now.minute.toString().padStart(2, '0')}"
}

/** Formats [now] in 24-hour `"HH:mm"` format. */
fun formatHomeTime(now: LocalDateTime): String = now.format(HOME_TIME_24H_FORMATTER)

/** Formats [now] for locale date strings (`"Sunday 13 December"`). */
fun formatHomeDate(now: LocalDateTime, locale: Locale = Locale.getDefault()): String =
    now.format(formattersFor(locale).homeDate)

/** Formats the `"EEE "` day prefix for next-day calendar commitments in [locale]. */
internal fun formatNextDayPrefix(begin: LocalDateTime, locale: Locale = Locale.getDefault()): String =
    begin.format(formattersFor(locale).nextDayPrefix)

/** Formats longest-first short date candidates (`"Sun 13 Dec"`, `"13 Dec"`, `"13"`) in [locale]. */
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
 * off the main thread on [Dispatchers.IO]. Returns `null` when `READ_CALENDAR` is not granted or
 * no upcoming event exists (never invents fake events).
 */
@Composable
fun rememberNextHomeEvent(now: LocalDateTime): HomeGlanceData? {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val locale = remember(config) {
        val locales = config.locales
        if (!locales.isEmpty) locales[0] else Locale.getDefault()
    }
    val minute = now.withSecond(0).withNano(0)
    var refreshNonce by remember { mutableIntStateOf(0) }
    var nextEvent by remember { mutableStateOf<HomeGlanceData?>(null) }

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
            queryNextHomeEvent(context, now, locale)
        }
    }
    return nextEvent
}

internal fun queryNextHomeEvent(
    context: Context,
    now: LocalDateTime,
    locale: Locale = Locale.getDefault(),
): HomeGlanceData? {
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
            val timeStr = begin.format(formattersFor(locale).eventTime12h)
            val detail = if (begin.toLocalDate() == now.toLocalDate()) {
                timeStr
            } else {
                "${formatNextDayPrefix(begin, locale)}$timeStr"
            }
            HomeGlanceData(primary = title, detail = detail)
        }
    }.getOrNull()
}
