/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

/**
 * Pure-Kotlin launcher specification shared between Android runtime code
 * ([InstalledAppsRepository], [LauncherRoot]) and fast pure-JVM host tests.
 *
 * Intentionally holds zero Android framework or Compose imports so `./vos test`
 * executes this exact production logic directly on the host JVM.
 */

/** Canonical RamsOS tool identities mapped to [org.vibeos.rams.design.Glyph] in Android code. */
enum class KnownTool {
    Phone,
    Messages,
    People,
    Mail,
    Camera,
    Photos,
    Listen,
    Calendar,
    Notes,
    Clock,
    Calculator,
    Maps,
    Browser,
    Files,
    Settings,
    AppStore,
    Monogram,
}

/**
 * Home screen layout mode (Owner DECISION-1):
 *  - [FiveTools]: Option A (default for Phases 2–5) — Five-Tools Index + alphabetical All apps.
 *  - [FourPlaces]: Phase 6 (`P6.6`) — three human Places + Machine at the bottom.
 */
enum class HomeLayoutMode(val storageValue: String) {
    FiveTools("five_tools"),
    FourPlaces("four_places"),
    ;

    companion object {
        fun fromStorage(value: String?): HomeLayoutMode =
            entries.firstOrNull { it.storageValue == value } ?: FiveTools
    }
}

/** Pure-Kotlin descriptor of a launchable activity entry across any user profile. */
data class AppEntrySpec(
    val packageName: String,
    val className: String,
    val userSerialNumber: Long,
    val label: String,
    val isWorkProfile: Boolean,
    val tool: KnownTool = LauncherCatalogSpec.resolveTool(packageName),
    val monogram: Char = LauncherCatalogSpec.monogramChar(label),
) {
    /** Stable key persisted in DeviceProtectedStorage for user-chosen primary tools. */
    val storageKey: String
        get() = LauncherCatalogSpec.formatStorageKey(userSerialNumber, packageName, className)

    /** Spoken/printed profile suffix (words, never badges). */
    val profileWord: String?
        get() = LauncherCatalogSpec.profileWord(isWorkProfile)
}

object LauncherCatalogSpec {
    const val LAUNCHER_PACKAGE = "org.vibeos.launcher"
    const val MAX_PRIMARY_TOOLS = 5
    const val WORK_PROFILE_WORD = "Work"

    /**
     * Authoritative package-to-glyph mapping covering both RamsOS `org.vibeos.*` apps
     * (Phases 4–6) and the stock AOSP / VibeOS packages installed today (Phase 2).
     * Any package not present in this map renders as [KnownTool.Monogram] (never vendor icons).
     */
    val PACKAGE_TO_TOOL: Map<String, KnownTool> = mapOf(
        // Phone
        "org.vibeos.phone" to KnownTool.Phone,
        "com.android.dialer" to KnownTool.Phone,
        // Messages
        "org.vibeos.messages" to KnownTool.Messages,
        "com.android.messaging" to KnownTool.Messages,
        // People / Contacts
        "org.vibeos.people" to KnownTool.People,
        "com.android.contacts" to KnownTool.People,
        // Mail
        "org.vibeos.mail" to KnownTool.Mail,
        // Camera (OnePlus 15R macan ODM package com.oplus.camera + AOSP fallback)
        "com.oplus.camera" to KnownTool.Camera,
        "com.android.camera2" to KnownTool.Camera,
        // Photos / Gallery
        "org.vibeos.photos" to KnownTool.Photos,
        "com.android.gallery3d" to KnownTool.Photos,
        // Listen / Music
        "org.vibeos.listen" to KnownTool.Listen,
        "com.android.music" to KnownTool.Listen,
        // Calendar
        "org.vibeos.calendar" to KnownTool.Calendar,
        "com.android.calendar" to KnownTool.Calendar,
        // Notes
        "org.vibeos.notes" to KnownTool.Notes,
        // Clock
        "org.vibeos.clock" to KnownTool.Clock,
        "com.android.deskclock" to KnownTool.Clock,
        // Calculator
        "org.vibeos.calculator" to KnownTool.Calculator,
        "com.android.calculator2" to KnownTool.Calculator,
        // Maps
        "org.vibeos.maps" to KnownTool.Maps,
        // Browser
        "org.vibeos.browser" to KnownTool.Browser,
        "org.chromium.webview_shell" to KnownTool.Browser,
        // Files
        "org.vibeos.files" to KnownTool.Files,
        "com.android.documentsui" to KnownTool.Files,
        "com.google.android.documentsui" to KnownTool.Files,
        // Settings
        "org.vibeos.settings" to KnownTool.Settings,
        "com.android.settings" to KnownTool.Settings,
        // App store (RamsAppStore + preinstalled F-Droid)
        "org.vibeos.appstore" to KnownTool.AppStore,
        "org.fdroid.fdroid" to KnownTool.AppStore,
    )

    /** Fixed default primary tool order on Home (matching Catalog.primary / HomeMockup). */
    val DEFAULT_PRIMARY_TOOLS: List<KnownTool> = listOf(
        KnownTool.Phone,
        KnownTool.Messages,
        KnownTool.Camera,
        KnownTool.Notes,
        KnownTool.Maps,
    )

    /** Resolves a package name to its RamsOS [KnownTool], or [KnownTool.Monogram] for 3rd-party apps. */
    fun resolveTool(packageName: String): KnownTool =
        PACKAGE_TO_TOOL[packageName] ?: KnownTool.Monogram

    /** Extracts a single uppercase monogram character from an app's display label. */
    fun monogramChar(label: String): Char {
        val trimmed = label.trim()
        val ch = trimmed.firstOrNull { it.isLetterOrDigit() } ?: trimmed.firstOrNull() ?: '?'
        return ch.uppercaseChar()
    }

    /** Returns the word suffix for managed-profile apps ("Work") or null for personal apps. */
    fun profileWord(isWorkProfile: Boolean): String? =
        if (isWorkProfile) WORK_PROFILE_WORD else null

    /** Formats a stable storage key for a launchable component in a specific user profile. */
    fun formatStorageKey(userSerialNumber: Long, packageName: String, className: String): String =
        "$userSerialNumber/$packageName/$className"

    /** Serializes custom primary tool storage keys for DeviceProtectedStorage SharedPreferences. */
    fun encodePrimaryKeys(keys: List<String>): String =
        keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_PRIMARY_TOOLS)
            .joinToString("\n")

    /** Deserializes custom primary tool storage keys from DeviceProtectedStorage. */
    fun decodePrimaryKeys(encoded: String?): List<String> {
        if (encoded.isNullOrBlank()) return emptyList()
        return encoded.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_PRIMARY_TOOLS)
            .toList()
    }

    /**
     * Sorts installed apps alphabetically for All apps:
     * case-insensitive display label, personal profile before work profile on ties,
     * then package and class name for deterministic ordering.
     */
    fun sortAllApps(entries: List<AppEntrySpec>): List<AppEntrySpec> =
        entries
            .filterNot { it.packageName == LAUNCHER_PACKAGE }
            .sortedWith(
                compareBy<AppEntrySpec>(
                    { it.label.lowercase() },
                    { it.label },
                    { it.isWorkProfile },
                    { it.packageName },
                    { it.className },
                    { it.userSerialNumber },
                ),
            )

    /**
     * Resolves the ordered list of primary tools shown on Home:
     *  - When [configuredKeys] is non-empty (person chose their own tools in DeviceProtectedStorage),
     *    returns the matching installed apps in that exact saved order (max [MAX_PRIMARY_TOOLS]).
     *  - Otherwise resolves [DEFAULT_PRIMARY_TOOLS] (`Phone, Messages, Camera, Notes, Maps`) in fixed
     *    order, preferring personal-profile and `org.vibeos.*` implementations. Uninstalled tools are
     *    omitted rather than invented (DESIGN-RULES Rule 7).
     */
    fun resolvePrimaryEntries(
        allApps: List<AppEntrySpec>,
        configuredKeys: List<String> = emptyList(),
    ): List<AppEntrySpec> {
        val eligible = allApps.filterNot { it.packageName == LAUNCHER_PACKAGE }
        if (configuredKeys.isNotEmpty()) {
            val byKey = eligible.associateBy { it.storageKey }
            return configuredKeys.asSequence()
                .distinct()
                .mapNotNull { byKey[it] }
                .take(MAX_PRIMARY_TOOLS)
                .toList()
        }

        return DEFAULT_PRIMARY_TOOLS.mapNotNull { tool ->
            eligible
                .filter { it.tool == tool }
                .sortedWith(
                    compareBy<AppEntrySpec>(
                        { it.isWorkProfile },
                        { !it.packageName.startsWith("org.vibeos.") },
                        { it.packageName },
                        { it.className },
                    ),
                )
                .firstOrNull()
        }
    }
}

/**
 * Pure-Kotlin state machine for launcher overlay layers and HOME intent reset semantics.
 * Used directly by [MainActivity] and [LauncherRoot] and exercised by unit tests.
 */
data class LauncherLayerState(
    val drawerOpen: Boolean = false,
    val ledgerOpen: Boolean = false,
    val controlsOpen: Boolean = false,
    val activePlaceName: String? = null,
    val searchQuery: String = "",
    val keyboardVisible: Boolean = false,
) {
    /** True when Home is unobstructed by any launcher layer. */
    val isAtHome: Boolean
        get() = !drawerOpen && !ledgerOpen && !controlsOpen && activePlaceName == null

    /** Pressing HOME closes every open launcher layer and clears transient drawer search state. */
    fun resetToHome(): LauncherLayerState = copy(
        drawerOpen = false,
        ledgerOpen = false,
        controlsOpen = false,
        activePlaceName = null,
        searchQuery = "",
        keyboardVisible = false,
    )

    /** Opening All apps dismisses Ledger/Controls/Place layers so only one layer is active. */
    fun openDrawer(): LauncherLayerState = copy(
        drawerOpen = true,
        ledgerOpen = false,
        controlsOpen = false,
        activePlaceName = null,
    )

    /** Closing All apps forgets the search query and hides the keyboard. */
    fun closeDrawer(): LauncherLayerState = copy(
        drawerOpen = false,
        searchQuery = "",
        keyboardVisible = false,
    )
}

object HomeIntentClassifier {
    const val ACTION_MAIN = "android.intent.action.MAIN"
    const val ACTION_ALL_APPS = "android.intent.action.ALL_APPS"
    const val CATEGORY_HOME = "android.intent.category.HOME"

    /** True when an intent represents a Home press that must return to the Index. */
    fun isHomeResetIntent(action: String?, categories: Set<String>?): Boolean =
        categories != null &&
            CATEGORY_HOME in categories &&
            (action == null || action == ACTION_MAIN)

    /** True when an intent explicitly asks to open the All apps drawer. */
    fun isAllAppsIntent(action: String?): Boolean =
        action == ACTION_ALL_APPS
}

/** A contiguous alphabetical letter group displayed in the All apps drawer. */
data class AllAppsSection<T>(
    val letter: String,
    val apps: List<T>,
)

/**
 * Pure-Kotlin search, prefix-first ordering, and letter-sectioning specification for
 * `AllAppsDrawer`, executed directly by `./vos test` on the host JVM.
 */
object AllAppsSearchSpec {
    private val WHITESPACE = Regex("\\s+")

    /** Uppercase leading letter for section headers ("A".."Z", or "#" for digits/symbols). */
    fun sectionLetter(label: String): String {
        val first = label.trim().firstOrNull()
        return if (first != null && first.isLetter()) {
            first.uppercaseChar().toString()
        } else {
            "#"
        }
    }

    /**
     * Filters [apps] by case-insensitive substring match against [query], placing prefix matches
     * strictly ahead of non-prefix matches while preserving the input's alphabetical order within
     * each tier.
     */
    fun <T> filterAndOrder(
        apps: List<T>,
        query: String,
        labelOf: (T) -> String,
    ): List<T> {
        val q = query.trim()
        if (q.isEmpty()) return apps
        val prefix = mutableListOf<T>()
        val substring = mutableListOf<T>()
        for (app in apps) {
            val label = labelOf(app)
            if (label.startsWith(q, ignoreCase = true)) {
                prefix.add(app)
            } else if (label.contains(q, ignoreCase = true)) {
                substring.add(app)
            }
        }
        return if (substring.isEmpty()) prefix else prefix + substring
    }

    /**
     * Groups [orderedApps] into contiguous [AllAppsSection]s keyed by [sectionLetter].
     * Preserves the exact input order (alphabetical when browsing, prefix-first when searching).
     */
    fun <T> groupIntoSections(
        orderedApps: List<T>,
        labelOf: (T) -> String,
    ): List<AllAppsSection<T>> {
        if (orderedApps.isEmpty()) return emptyList()
        val sections = mutableListOf<AllAppsSection<T>>()
        var currentLetter = sectionLetter(labelOf(orderedApps.first()))
        var currentApps = mutableListOf(orderedApps.first())
        for (i in 1 until orderedApps.size) {
            val app = orderedApps[i]
            val letter = sectionLetter(labelOf(app))
            if (letter == currentLetter) {
                currentApps.add(app)
            } else {
                sections.add(AllAppsSection(currentLetter, currentApps))
                currentLetter = letter
                currentApps = mutableListOf(app)
            }
        }
        sections.add(AllAppsSection(currentLetter, currentApps))
        return sections
    }

    /** Plain-sentence empty state per DESIGN-RULES.md ("No app called “<q>”."). */
    fun emptyMessage(query: String): String {
        val q = query.trim()
        return if (q.isEmpty()) "No apps installed." else "No app called “$q”."
    }

    /** Appends typed text from the embedded keyboard, collapsing whitespace runs to a single space. */
    fun appendQuery(current: String, input: String): String =
        current + input.replace(WHITESPACE, " ")

    /** Removes the last Unicode code point from [current]. */
    fun backspaceQuery(current: String): String {
        if (current.isEmpty()) return current
        val prevIndex = Character.offsetByCodePoints(current, current.length, -1)
        return current.substring(0, prevIndex)
    }
}
