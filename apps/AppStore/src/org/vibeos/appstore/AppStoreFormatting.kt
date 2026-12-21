/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Pure British-English formatting and plain-words policy copy matching `mockup/apps/AppStore.kt`
 * and `DESIGN-RULES.md`.
 */
object AppStoreFormatting {

    private const val ONE_MB = 1_000_000L
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DAY_MONTH_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val DAY_MONTH_YEAR_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

    /** Formats a byte size in megabytes with tabular numerals (`"4 MB"`, `"96 MB"`, `"< 1 MB"`). */
    fun formatSizeMb(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        if (bytes < ONE_MB) return "< 1 MB"
        val mb = (bytes.toDouble() / ONE_MB).roundToLong().coerceAtLeast(1L)
        return "$mb MB"
    }

    fun formatAppCount(count: Int): String = if (count == 1) "1 app" else "$count apps"

    fun formatAppCountAndSize(count: Int, totalBytes: Long): String =
        "${formatAppCount(count)}, ${formatSizeMb(totalBytes)}"

    fun formatUpdateCountAndSize(count: Int, totalBytes: Long): String {
        val word = if (count == 1) "1 update" else "$count updates"
        return "$word, ${formatSizeMb(totalBytes)}"
    }

    fun formatInstalledRowSubtitle(app: InstalledAppRecord): String {
        val upd = app.update
        return if (upd != null) {
            "Version ${app.versionName}  ·  ${upd.toVersionName} is ready"
        } else {
            "Version ${app.versionName}"
        }
    }

    fun formatUpdateRowSubtitle(update: UpdateCandidate): String {
        val reachNote = if (update.newReach.isEmpty()) {
            "Asks for nothing new"
        } else {
            "Asks to reach ${joinWords(update.newReach.map { it.title })}"
        }
        return "${update.fromVersionName} to ${update.toVersionName}  ·  $reachNote"
    }

    fun formatDeletedPageRowState(deletedApps: List<DeletedAppRecord>): String {
        val count = deletedApps.size
        val totalBytes = deletedApps.sumOf { it.totalSizeBytes }
        val pronoun = if (count == 1) "it" else "them"
        return "${formatAppCountAndSize(count, totalBytes)}, kept until you erase $pronoun"
    }

    fun formatDeletedRowSubtitle(
        deletedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId,
    ): String = "Deleted ${formatRelativeDate(deletedAtMillis, nowMillis, zone)}, with what it kept"

    fun formatDeletedDetailState(
        deletedAtMillis: Long,
        nowMillis: Long,
        zone: ZoneId,
    ): String = "Deleted ${formatRelativeDate(deletedAtMillis, nowMillis, zone)}. Kept here until erased."

    fun formatEraseRowState(deletedApps: List<DeletedAppRecord>): String {
        val total = formatSizeMb(deletedApps.sumOf { it.totalSizeBytes })
        return when (deletedApps.size) {
            1 -> "$total, with what it kept, for good"
            2 -> "Both, $total, with what they kept, for good"
            else -> "All ${deletedApps.size}, $total, with what they kept, for good"
        }
    }

    fun formatEraseStatement(deletedApps: List<DeletedAppRecord>): String {
        if (deletedApps.isEmpty()) return ""
        val total = formatSizeMb(deletedApps.sumOf { it.totalSizeBytes })
        val names = joinWords(deletedApps.map { it.name })
        return when (deletedApps.size) {
            1 -> "$names is erased from this phone, with everything it kept, $total. " +
                "It cannot be undone. It can be installed again from the store, empty."
            2 -> "$names are erased from this phone, with everything they kept, $total. " +
                "It cannot be undone. Either can be installed again from the store, empty."
            else -> "$names are erased from this phone, with everything they kept, $total. " +
                "It cannot be undone. Any of them can be installed again from the store, empty."
        }
    }

    fun formatEraseButtonLabel(count: Int): String =
        if (count == 1) "Erase 1 app" else "Erase $count apps"

    fun formatNoUpdatesLine(lastCheckedMillis: Long?, nowMillis: Long, zone: ZoneId): String {
        if (lastCheckedMillis == null || lastCheckedMillis <= 0L) {
            return "No updates."
        }
        return "No updates. The store last looked ${formatRelativeDate(lastCheckedMillis, nowMillis, zone)}."
    }

    fun formatDetailHeadState(detail: AppDetailState): String {
        val progress = detail.progress
        if (progress != null) {
            return when (progress.stage) {
                InstallProgress.Stage.Downloading ->
                    "Installing  ·  ${formatSizeMb(progress.downloadedBytes)} of ${formatSizeMb(progress.totalBytes)}"
                InstallProgress.Stage.Verifying ->
                    "Checking  ·  ${formatSizeMb(progress.totalBytes)}"
                InstallProgress.Stage.Installing ->
                    "Installing  ·  ${formatSizeMb(progress.totalBytes)}"
            }
        }
        if (!detail.installed) {
            return "Not installed  ·  Version ${detail.versionName}  ·  ${formatSizeMb(detail.sizeBytes)}"
        }
        val upd = detail.update
        return if (upd != null) {
            "Version ${detail.versionName}  ·  ${formatSizeMb(detail.sizeBytes)}  ·  " +
                "${upd.toVersionName} is ready, ${formatSizeMb(upd.downloadSizeBytes)}"
        } else {
            "Version ${detail.versionName}  ·  ${formatSizeMb(detail.sizeBytes)}"
        }
    }

    fun formatAntiFeatures(antiFeatures: List<String>): String {
        if (antiFeatures.isEmpty()) return "None"
        return antiFeatures.map { key ->
            when (key) {
                "Ads" -> "Ads"
                "Tracking" -> "Tracking"
                "NonFreeNet" -> "Non-free network services"
                "NonFreeAdd" -> "Non-free add-ons"
                "NonFreeDep" -> "Non-free dependencies"
                "NonFreeAssets" -> "Non-free assets"
                "UpstreamNonFree" -> "Non-free upstream"
                "TetheredNet" -> "Tethered network"
                "NoSourceSince" -> "Source no longer published"
                "KnownVuln" -> "Known security issue"
                "NSFW" -> "Mature content"
                else -> key
            }
        }.joinToString(", ")
    }

    fun formatReachSummary(reachStates: Map<ReachKind, Boolean>): String {
        if (reachStates.isEmpty()) return "Nothing"
        return ReachKind.entries
            .filter { it in reachStates }
            .joinToString("  ·  ") { kind ->
                val word = if (reachStates[kind] == true) "on" else "off"
                "${kind.title}, $word"
            }
    }

    fun formatDefaultReachStateLine(
        kind: ReachKind,
        enabled: Boolean?,
        askedForByVersion: String? = null,
    ): String {
        val base = if (enabled == null) {
            "Unknown."
        } else {
            when (kind) {
                ReachKind.Internet ->
                    if (enabled) "It connects to the internet." else "It cannot connect."
                ReachKind.Notifications ->
                    if (enabled) "It can send you notifications." else "It cannot send you notifications."
                ReachKind.Location ->
                    if (enabled) "It sees where you are." else "It cannot see where you are."
                ReachKind.Camera ->
                    if (enabled) "It uses the camera." else "It cannot use the camera."
                ReachKind.Microphone ->
                    if (enabled) "It uses the microphone." else "It cannot use the microphone."
                ReachKind.People ->
                    if (enabled) "It reads People." else "It cannot read People."
            }
        }
        return if (askedForByVersion != null && enabled != true) {
            "Asked for by $askedForByVersion. $base"
        } else {
            base
        }
    }

    fun formatRelativeDate(epochMillis: Long, nowMillis: Long, zone: ZoneId): String {
        val then = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        return when {
            then.toLocalDate().isEqual(now.toLocalDate()) -> "today at ${TIME_FMT.format(then)}"
            then.year == now.year -> DAY_MONTH_FMT.format(then)
            else -> DAY_MONTH_YEAR_FMT.format(then)
        }
    }

    fun formatSourceLine(repoDisplayName: String): String = "From $repoDisplayName"

    fun formatSignerMismatchNote(repoNames: List<String>): String {
        val sources = joinWords(repoNames)
        return "No update available. This copy has a different signing key from $sources."
    }

    fun formatRepoError(repo: StoreRepoSpec, error: Throwable): String = when (error) {
        is FDroidSignatureVerifier.VerificationException ->
            "${repo.displayName} could not be verified. ${error.message ?: "Signature check failed."}"
        else -> {
            if (repo.requiresVpn) {
                "${repo.displayName} not reachable. It needs the VPN."
            } else {
                "${repo.displayName} not reachable."
            }
        }
    }

    fun joinWords(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        2 -> "${items[0]} and ${items[1]}"
        else -> items.dropLast(1).joinToString(", ") + " and ${items.last()}"
    }
}
