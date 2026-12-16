/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.places

import java.text.NumberFormat
import java.util.Locale
import org.vibeos.launcher.AppEntrySpec
import org.vibeos.launcher.KnownTool
import org.vibeos.launcher.LauncherCatalogSpec

/**
 * Pure-Kotlin Four-Places specification shared between `RamsLauncher` runtime code
 * and fast pure-JVM host unit tests (`apps/Launcher/tests/run.sh`).
 *
 * Owner decisions implemented here:
 *  - DECISION-1 Option A (P6.6): Four Places promoted as the default Home & All apps layout;
 *    Files, App store, Settings, and Browser remain standalone apps shelved in Tools.
 *  - DECISION-2: Machine is NOT built; Watch, Read, and Machine tiles are hidden in production
 *    (DESIGN-RULES Rule 7: nothing is invented).
 */
enum class PlaceId(val title: String) {
    Communication("Communication"),
    Entertainment("Entertainment"),
    Tools("Tools"),
}

/** Built-in virtual controls surfaced alongside apps in Tools (Torch & Controls). */
enum class PlaceSpecialAction {
    Torch,
    Controls,
}

/** A single item on an All apps shelf (either an installed app or a built-in tool action). */
data class ShelfEntrySpec(
    val label: String,
    val tool: KnownTool?,
    val app: AppEntrySpec? = null,
    val specialAction: PlaceSpecialAction? = null,
)

/** One titled shelf in Four-Places All apps (4 tiles per row). */
data class AppShelfSpec(
    val title: String,
    val placeId: PlaceId?,
    val entries: List<ShelfEntrySpec>,
)

/** Computed honest subtitle lines for Home `PlaceRow`s based on installed apps. */
data class HomePlaceSubtitles(
    val communication: String,
    val entertainment: String,
    val tools: String,
)

/** Honest network transport summary for `Tools -> Controls`. */
enum class ControlsNetworkState {
    Wifi,
    MobileData,
    Connected,
    Offline,
}

/** Pure-Kotlin missed-call notice descriptor for summarizing `Communication -> Phone`. */
data class MissedCallNotice(
    val packageName: String,
    val from: String,
    val text: String,
)

object PlacesSpec {
    const val INSTALLED_SHELF_TITLE = "Installed"
    const val PRIVATE_SHELF_TITLE = "Private"

    /** Ordered system tools belonging to Communication. */
    val COMMUNICATION_TOOLS: List<KnownTool> = listOf(
        KnownTool.Phone,
        KnownTool.Messages,
        KnownTool.Mail,
        KnownTool.People,
    )

    /**
     * Ordered system tools belonging to Entertainment.
     * Watch and Read are intentionally omitted until their storybooks and apps exist (Rule 7).
     */
    val ENTERTAINMENT_TOOLS: List<KnownTool> = listOf(
        KnownTool.Listen,
        KnownTool.Photos,
    )

    /**
     * Ordered system tools belonging to Tools.
     * Standalone Browser, Files, App store, and Settings stay in Tools per DECISION-1 Option A.
     */
    val TOOLS_PRIMARY_ORDER: List<KnownTool> = listOf(
        KnownTool.Maps,
        KnownTool.Camera,
        KnownTool.Clock,
        KnownTool.Calendar,
        KnownTool.Notes,
        KnownTool.Calculator,
    )

    val TOOLS_STANDALONE_ORDER: List<KnownTool> = listOf(
        KnownTool.Browser,
        KnownTool.Files,
        KnownTool.AppStore,
        KnownTool.Settings,
    )

    /** Resolves which Place owns a personal-profile system tool, or null for 3rd-party apps. */
    fun placeForTool(tool: KnownTool): PlaceId? = when (tool) {
        KnownTool.Phone,
        KnownTool.Messages,
        KnownTool.Mail,
        KnownTool.People,
        -> PlaceId.Communication
        KnownTool.Listen,
        KnownTool.Photos,
        -> PlaceId.Entertainment
        KnownTool.Maps,
        KnownTool.Camera,
        KnownTool.Clock,
        KnownTool.Calendar,
        KnownTool.Notes,
        KnownTool.Calculator,
        KnownTool.Browser,
        KnownTool.Files,
        KnownTool.AppStore,
        KnownTool.Settings,
        -> PlaceId.Tools
        KnownTool.Monogram -> null
    }

    /**
     * Picks the canonical personal-profile app for each [KnownTool], preferring `org.vibeos.*`
     * implementations over legacy AOSP fallbacks.
     */
    fun canonicalPersonalApps(allApps: List<AppEntrySpec>): Map<KnownTool, AppEntrySpec> {
        val personal = allApps.filterNot {
            it.packageName == LauncherCatalogSpec.LAUNCHER_PACKAGE ||
                it.isWorkProfile ||
                it.isPrivateProfile
        }
        val result = LinkedHashMap<KnownTool, AppEntrySpec>()
        for (tool in COMMUNICATION_TOOLS + ENTERTAINMENT_TOOLS + TOOLS_PRIMARY_ORDER + TOOLS_STANDALONE_ORDER) {
            val match = personal
                .filter { it.tool == tool }
                .sortedWith(
                    compareBy<AppEntrySpec>(
                        { !it.packageName.startsWith("org.vibeos.") },
                        { it.packageName },
                        { it.className },
                    ),
                )
                .firstOrNull()
            if (match != null) {
                result[tool] = match
            }
        }
        return result
    }

    /**
     * Builds the Four-Places All apps shelves from [allApps]:
     *  - `Communication`: installed apps from [COMMUNICATION_TOOLS]
     *  - `Entertainment`: installed apps from [ENTERTAINMENT_TOOLS] (no unbuilt Watch/Read)
     *  - `Tools`: Maps, Camera, Clock, Torch, Calendar, Notes, Calculator, Controls, then
     *    standalone Browser, Files, App store, Settings (matching CategoryAppsMockup order)
     *  - `Installed`: remaining personal & work-profile apps (e.g. third-party F-Droid apps)
     *  - `Private`: unlocked Private Space apps (omitted when empty)
     */
    fun buildShelves(allApps: List<AppEntrySpec>): List<AppShelfSpec> {
        val sorted = LauncherCatalogSpec.sortAllApps(allApps)
        val canonical = canonicalPersonalApps(sorted)
        val placedKeys = canonical.values.map { it.storageKey }.toHashSet()

        val shelves = mutableListOf<AppShelfSpec>()

        val commEntries = COMMUNICATION_TOOLS.mapNotNull { tool ->
            canonical[tool]?.let { ShelfEntrySpec(it.label, tool, app = it) }
        }
        if (commEntries.isNotEmpty()) {
            shelves.add(AppShelfSpec(PlaceId.Communication.title, PlaceId.Communication, commEntries))
        }

        val entEntries = ENTERTAINMENT_TOOLS.mapNotNull { tool ->
            canonical[tool]?.let { ShelfEntrySpec(it.label, tool, app = it) }
        }
        if (entEntries.isNotEmpty()) {
            shelves.add(AppShelfSpec(PlaceId.Entertainment.title, PlaceId.Entertainment, entEntries))
        }

        // Tools shelf follows CategoryAppsMockup: Maps, Camera, Clock, Torch, Calendar, Notes,
        // Calculator, Controls, followed by standalone Browser, Files, App store, Settings.
        val toolsEntries = mutableListOf<ShelfEntrySpec>()
        for (tool in listOf(KnownTool.Maps, KnownTool.Camera, KnownTool.Clock)) {
            canonical[tool]?.let { toolsEntries.add(ShelfEntrySpec(it.label, tool, app = it)) }
        }
        toolsEntries.add(
            ShelfEntrySpec(
                label = "Torch",
                tool = null,
                specialAction = PlaceSpecialAction.Torch,
            ),
        )
        for (tool in listOf(KnownTool.Calendar, KnownTool.Notes, KnownTool.Calculator)) {
            canonical[tool]?.let { toolsEntries.add(ShelfEntrySpec(it.label, tool, app = it)) }
        }
        toolsEntries.add(
            ShelfEntrySpec(
                label = "Controls",
                tool = KnownTool.Settings,
                specialAction = PlaceSpecialAction.Controls,
            ),
        )
        for (tool in TOOLS_STANDALONE_ORDER) {
            canonical[tool]?.let { toolsEntries.add(ShelfEntrySpec(it.label, tool, app = it)) }
        }
        shelves.add(AppShelfSpec(PlaceId.Tools.title, PlaceId.Tools, toolsEntries))

        val (privateApps, remainingRegular) = sorted
            .filterNot { it.storageKey in placedKeys }
            .partition { it.isPrivateProfile }

        if (remainingRegular.isNotEmpty()) {
            shelves.add(
                AppShelfSpec(
                    title = INSTALLED_SHELF_TITLE,
                    placeId = null,
                    entries = remainingRegular.map { app ->
                        ShelfEntrySpec(app.label, app.tool, app = app)
                    },
                ),
            )
        }

        if (privateApps.isNotEmpty()) {
            shelves.add(
                AppShelfSpec(
                    title = PRIVATE_SHELF_TITLE,
                    placeId = null,
                    entries = privateApps.map { app ->
                        ShelfEntrySpec(app.label, app.tool, app = app)
                    },
                ),
            )
        }

        return shelves
    }

    /**
     * Builds honest Home subtitle descriptions for the three human Places from [allApps],
     * omitting unbuilt Watch/Read and any uninstalled apps (Rule 7).
     *
     * When [catalogLoaded] is `false` (initial async load still in flight), returns empty strings
     * rather than flashing temporary `"Torch, Controls"` or hardcoded defaults.
     */
    fun buildHomeSubtitles(
        allApps: List<AppEntrySpec>,
        catalogLoaded: Boolean = true,
    ): HomePlaceSubtitles {
        if (!catalogLoaded) {
            return HomePlaceSubtitles(
                communication = "",
                entertainment = "",
                tools = "",
            )
        }
        val shelves = buildShelves(allApps)
        fun subtitleFor(placeId: PlaceId): String {
            val labels = shelves.firstOrNull { it.placeId == placeId }
                ?.entries
                ?.map { it.label }
                .orEmpty()
            return summarizeLabels(labels, maxListed = 4, fallback = "")
        }
        return HomePlaceSubtitles(
            communication = subtitleFor(PlaceId.Communication),
            entertainment = subtitleFor(PlaceId.Entertainment),
            tools = subtitleFor(PlaceId.Tools),
        )
    }

    /** Formats up to [maxListed] labels as `"A, B, C, D"` or `"A, B, C, D and N more"`. */
    fun summarizeLabels(
        labels: List<String>,
        maxListed: Int = 4,
        fallback: String = "",
    ): String {
        if (labels.isEmpty()) return fallback
        if (labels.size <= maxListed) return labels.joinToString(", ")
        val shown = labels.take(maxListed).joinToString(", ")
        val remaining = labels.size - maxListed
        return "$shown and $remaining more"
    }

    private const val TELECOM_PACKAGE = "com.android.server.telecom"
    private val GENERIC_MISSED_CALL_TITLES = setOf(
        "missed call",
        "missed calls",
        "missed work call",
        "missed work calls",
    )
    private val MISSED_CALL_COUNT_REGEX = Regex("^(\\d+)\\s+missed\\s+calls?$", RegexOption.IGNORE_CASE)

    /**
     * Extracts the caller display string from a missed-call Ledger entry.
     *
     * AOSP Telecom (`com.android.server.telecom`) posts `title = "Missed call"` and
     * `text = "<caller name>"` for a single missed call, or `title = "Missed calls"` and
     * `text = "<N> missed calls"` when multiple calls are coalesced.
     */
    fun extractMissedCallCaller(notice: MissedCallNotice): String? {
        val fromTrimmed = notice.from.trim()
        val textTrimmed = notice.text.trim()
        val isTelecomOrGenericTitle = notice.packageName == TELECOM_PACKAGE ||
            fromTrimmed.lowercase(Locale.ROOT) in GENERIC_MISSED_CALL_TITLES
        return if (isTelecomOrGenericTitle) {
            when {
                textTrimmed.isEmpty() -> null
                textTrimmed.equals(fromTrimmed, ignoreCase = true) -> null
                MISSED_CALL_COUNT_REGEX.matches(textTrimmed) -> null
                else -> textTrimmed
            }
        } else {
            fromTrimmed.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * Summarizes unread missed-call notices (newest first) into the `Communication -> Phone`
     * subtitle, handling both direct dialer notifications and AOSP Telecom notifications.
     */
    fun summarizeMissedCalls(notices: List<MissedCallNotice>): String {
        if (notices.isEmpty()) return formatPhoneSummary(0, null)
        var count = notices.size
        for (notice in notices) {
            val match = MISSED_CALL_COUNT_REGEX.matchEntire(notice.text.trim())
            val parsed = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (parsed != null && parsed > count) {
                count = parsed
            }
        }
        val latestCaller = notices.firstNotNullOfOrNull(::extractMissedCallCaller)
        return formatPhoneSummary(missedCount = count, latestCaller = latestCaller)
    }

    fun formatPhoneSummary(missedCount: Int, latestCaller: String?): String = when {
        missedCount <= 0 -> "No missed calls"
        !latestCaller.isNullOrBlank() -> "$missedCount missed, ${latestCaller.trim()}"
        else -> "$missedCount missed"
    }

    fun formatNewCountSummary(newCount: Int): String =
        if (newCount <= 0) "All read" else "$newCount new"

    fun formatPeopleSummary(
        contactCount: Int?,
        locale: Locale = Locale.getDefault(),
    ): String = when {
        contactCount == null -> "Address book"
        contactCount <= 0 -> "No people"
        contactCount == 1 -> "1 person"
        else -> "${formatNumber(contactCount, locale)} people"
    }

    fun formatListenSummary(isPlaying: Boolean, trackTitle: String?): String = when {
        !trackTitle.isNullOrBlank() && isPlaying -> "Playing, ${trackTitle.trim()}"
        !trackTitle.isNullOrBlank() -> "Paused, ${trackTitle.trim()}"
        isPlaying -> "Playing"
        else -> "Nothing playing"
    }

    fun formatPhotosSummary(
        photoCount: Int?,
        locale: Locale = Locale.getDefault(),
    ): String = when {
        photoCount == null -> "Photos"
        photoCount <= 0 -> "No photos"
        photoCount == 1 -> "1 photo"
        else -> "${formatNumber(photoCount, locale)} photos"
    }

    fun formatAlarmSummary(nextAlarmTime: String?): String =
        if (nextAlarmTime.isNullOrBlank()) "No alarm" else "Alarm $nextAlarmTime"

    fun formatCalendarSummary(nextEvent: String?): String =
        if (nextEvent.isNullOrBlank()) "No upcoming events" else nextEvent.replace("  ", ", ")

    fun formatControlsSummary(
        flightMode: Boolean,
        ringerLabel: String,
        wifiConnected: Boolean,
    ): String = formatControlsSummary(
        flightMode = flightMode,
        ringerLabel = ringerLabel,
        networkState = if (wifiConnected) ControlsNetworkState.Wifi else ControlsNetworkState.Offline,
    )

    fun formatControlsSummary(
        flightMode: Boolean,
        ringerLabel: String,
        networkState: ControlsNetworkState,
    ): String {
        if (flightMode) return "Flight mode"
        val network = when (networkState) {
            ControlsNetworkState.Wifi -> "Wi-Fi on"
            ControlsNetworkState.MobileData -> "Mobile data"
            ControlsNetworkState.Connected -> "Online"
            ControlsNetworkState.Offline -> "Offline"
        }
        return "$ringerLabel, $network"
    }

    fun formatFooterNewCount(totalNew: Int): String? =
        if (totalNew > 0) "$totalNew new" else null

    fun formatNumber(value: Int, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getIntegerInstance(locale).format(value)
}
