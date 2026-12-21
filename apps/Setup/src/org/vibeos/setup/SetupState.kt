/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/** Ordered steps of the offline-friendly VibeOS v5 first-boot wizard. */
enum class SetupStep(
    val title: String,
    val backTitle: String?,
    val stepIndex: Int?,
) {
    LANGUAGE(title = "Language", backTitle = null, stepIndex = 1),
    NETWORK(title = "Network", backTitle = "Language", stepIndex = 2),
    DATE_TIME(title = "Date and time", backTitle = "Network", stepIndex = 3),
    TIME_ZONE_PICKER(title = "Time zone", backTitle = "Date and time", stepIndex = null),
    LOCK(title = "Lock", backTitle = "Date and time", stepIndex = 4);

    val stepLabel: String?
        get() = stepIndex?.let { "Step $it of 4" }
}

/** Languages offered on step 1, paired with VibeKeyboard's en_US / el_GR subtypes. */
enum class SetupLanguage(
    val label: String,
    val regionLabel: String,
    val locale: Locale,
    val imeSubtypeLocale: String,
    val keyboardSummary: String,
) {
    ENGLISH(
        label = "English",
        regionLabel = "United Kingdom",
        locale = Locale("en", "GB"),
        imeSubtypeLocale = "en_US",
        keyboardSummary = "VibeOS Keyboard · English and Greek",
    ),
    GREEK(
        label = "Ελληνικά",
        regionLabel = "Ελλάδα",
        locale = Locale("el", "GR"),
        imeSubtypeLocale = "el_GR",
        keyboardSummary = "VibeOS Keyboard · Greek and English",
    );

    companion object {
        fun fromLocale(locale: Locale?): SetupLanguage =
            if (locale?.language.equals("el", ignoreCase = true)) GREEK else ENGLISH
    }
}

@Immutable
data class TimeZoneOption(
    val id: String,
    val displayName: String,
    val offsetLabel: String,
)

@Immutable
data class SetupUiState(
    val step: SetupStep = SetupStep.LANGUAGE,
    val language: SetupLanguage = SetupLanguage.ENGLISH,
    val simSummary: String = "No SIM inserted",
    val esimSummary: String = "Add or manage an eSIM",
    val esimAvailable: Boolean = true,
    val wifiEnabled: Boolean = false,
    val wifiSummary: String = "Off",
    val autoTime: Boolean = true,
    val autoTimeZone: Boolean = true,
    val formattedDateTime: String = "",
    val timeZoneId: String = "Europe/London",
    val timeZoneSummary: String = "London · UTC",
    val timeZoneQuery: String = "",
    val timeZones: List<TimeZoneOption> = emptyList(),
    val hasScreenLock: Boolean = false,
    val hasFingerprint: Boolean = false,
    val canEnrollFingerprint: Boolean = true,
    val errorMessage: String? = null,
) {
    fun filteredTimeZones(): List<TimeZoneOption> {
        val q = timeZoneQuery.trim()
        if (q.isEmpty()) return timeZones
        val lower = q.lowercase(Locale.ROOT)
        return timeZones.filter { option ->
            option.displayName.lowercase(Locale.ROOT).contains(lower) ||
                option.id.lowercase(Locale.ROOT).contains(lower) ||
                option.offsetLabel.lowercase(Locale.ROOT).contains(lower)
        }
    }
}

/** Pure date, time, and time-zone formatting helpers (offline, zero network calls). */
object SetupTimeZones {

    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE d MMM yyyy · HH:mm", Locale.UK)

    fun formatDateTime(instant: Instant, zoneId: ZoneId): String =
        ZonedDateTime.ofInstant(instant, zoneId).format(dateTimeFormatter)

    fun formatOffset(zoneId: ZoneId, instant: Instant = Instant.now()): String {
        val totalSeconds = zoneId.rules.getOffset(instant).totalSeconds
        if (totalSeconds == 0) return "UTC"
        val sign = if (totalSeconds > 0) "+" else "−"
        val absSeconds = kotlin.math.abs(totalSeconds)
        val hours = absSeconds / 3600
        val minutes = (absSeconds % 3600) / 60
        return String.format(Locale.ROOT, "UTC%s%02d:%02d", sign, hours, minutes)
    }

    fun cityName(id: String): String {
        val tail = id.substringAfterLast('/')
        return tail.replace('_', ' ')
    }

    fun formatSummary(id: String, instant: Instant = Instant.now()): String {
        val zone = runCatching { ZoneId.of(id) }.getOrElse { ZoneId.of("UTC") }
        return "${cityName(id)} · ${formatOffset(zone, instant)}"
    }

    fun availableOptions(instant: Instant = Instant.now()): List<TimeZoneOption> {
        val ids = TimeZone.getAvailableIDs()
            .asSequence()
            .filter { id ->
                id.contains('/') &&
                    !id.startsWith("Etc/") &&
                    !id.startsWith("SystemV/") &&
                    !id.startsWith("US/") &&
                    !id.startsWith("Canada/")
            }
            .distinct()
            .toList()

        return ids.mapNotNull { id ->
            val zone = runCatching { ZoneId.of(id) }.getOrNull() ?: return@mapNotNull null
            TimeZoneOption(
                id = id,
                displayName = cityName(id),
                offsetLabel = "${id.substringBefore('/')} · ${formatOffset(zone, instant)}",
            )
        }.sortedWith(compareBy<TimeZoneOption> { it.displayName.lowercase(Locale.ROOT) }.thenBy { it.id })
    }
}
