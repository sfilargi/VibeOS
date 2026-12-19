/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.graphics.Rect
import android.view.View
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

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
    val statusFullDate: DateTimeFormatter,
    val statusMediumDate: DateTimeFormatter,
    val statusDayOnly: DateTimeFormatter,
)

private val HOME_TIME_24H_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

private val LOCALE_FORMATTERS_CACHE = ConcurrentHashMap<Locale, LocaleDateFormatters>()

private fun formattersFor(locale: Locale): LocaleDateFormatters =
    LOCALE_FORMATTERS_CACHE.computeIfAbsent(locale) { loc ->
        LocaleDateFormatters(
            homeDate = DateTimeFormatter.ofPattern("EEEE d MMMM", loc),
            statusFullDate = DateTimeFormatter.ofPattern("EEE d MMM", loc),
            statusMediumDate = DateTimeFormatter.ofPattern("d MMM", loc),
            statusDayOnly = DateTimeFormatter.ofPattern("d", loc),
        )
    }

/** Formats [now] in 12-hour format without leading zero (e.g. `"8:23"`, `"12:05"`). */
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
