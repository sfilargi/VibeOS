/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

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
 * Home screen layout mode (Owner DECISION-1 Option A):
 *  - [FourPlaces]: Default in Phase 6 (`P6.6`) — three human Places on Home + shelved All apps
 *    (Machine, Watch, and Read hidden per DECISION-2 & Rule 7). Both clean installs and
 *    Release 18 -> 19 OTAs land here automatically because Release 18 never wrote a preference;
 *    an explicit user switch back to [FiveTools] is persisted and never overridden.
 *  - [FiveTools]: Five-Tools Index + alphabetical All apps.
 */
enum class HomeLayoutMode(val storageValue: String) {
    FiveTools("five_tools"),
    FourPlaces("four_places"),
    ;

    companion object {
        fun fromStorage(value: String?): HomeLayoutMode =
            entries.firstOrNull { it.storageValue == value } ?: FourPlaces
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
    val isPrivateProfile: Boolean = false,
    val isProfilePaused: Boolean = false,
) {
    /** Stable key persisted in DeviceProtectedStorage for user-chosen primary tools. */
    val storageKey: String
        get() = LauncherCatalogSpec.formatStorageKey(userSerialNumber, packageName, className)

    /** Spoken/printed profile suffix (words, never badges). */
    val profileWord: String?
        get() = LauncherCatalogSpec.profileWord(isWorkProfile, isProfilePaused)
}

object LauncherCatalogSpec {
    const val LAUNCHER_PACKAGE = "org.vibeos.launcher"
    const val MAX_PRIMARY_TOOLS = 5
    const val WORK_PROFILE_WORD = "Work"
    const val WORK_PROFILE_PAUSED_WORD = "Work · Paused"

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
        // Camera (VibeOS Camera + AOSP Camera2; any system camera resolved via
        // MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA is also mapped in resolveTool)
        "org.vibeos.camera" to KnownTool.Camera,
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

    /**
     * Resolves a package name to its RamsOS [KnownTool], or [KnownTool.Monogram] for 3rd-party apps.
     * Any package listed in [cameraPackages] (resolved dynamically via
     * `MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA`) maps to [KnownTool.Camera].
     */
    fun resolveTool(
        packageName: String,
        cameraPackages: Set<String> = emptySet(),
    ): KnownTool = when {
        packageName in cameraPackages -> KnownTool.Camera
        else -> PACKAGE_TO_TOOL[packageName] ?: KnownTool.Monogram
    }

    /** Extracts a single uppercase monogram character from an app's display label. */
    fun monogramChar(label: String): Char {
        val trimmed = label.trim()
        val ch = trimmed.firstOrNull { it.isLetterOrDigit() } ?: trimmed.firstOrNull() ?: '?'
        return ch.uppercaseChar()
    }

    /** Returns the word suffix for managed-profile apps ("Work" / "Work · Paused") or null. */
    fun profileWord(isWorkProfile: Boolean, isProfilePaused: Boolean = false): String? = when {
        !isWorkProfile -> null
        isProfilePaused -> WORK_PROFILE_PAUSED_WORD
        else -> WORK_PROFILE_WORD
    }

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
     * Sorts installed apps alphabetically for All apps using locale-aware [Collator] ordering:
     * personal/work profiles before private profile, primary (accent- and case-insensitive)
     * collation first, tertiary collation for tie-breaking, personal profile before work profile,
     * then package, class name, and user serial for deterministic ordering.
     */
    fun sortAllApps(
        entries: List<AppEntrySpec>,
        locale: Locale = Locale.getDefault(),
    ): List<AppEntrySpec> {
        val primaryCollator = Collator.getInstance(locale).apply {
            strength = Collator.PRIMARY
            decomposition = Collator.CANONICAL_DECOMPOSITION
        }
        val tertiaryCollator = Collator.getInstance(locale).apply {
            strength = Collator.TERTIARY
            decomposition = Collator.CANONICAL_DECOMPOSITION
        }
        return entries
            .filterNot { it.packageName == LAUNCHER_PACKAGE }
            .sortedWith(
                Comparator { a, b ->
                    var cmp = a.isPrivateProfile.compareTo(b.isPrivateProfile)
                    if (cmp != 0) return@Comparator cmp
                    cmp = primaryCollator.compare(a.label, b.label)
                    if (cmp != 0) return@Comparator cmp
                    cmp = tertiaryCollator.compare(a.label, b.label)
                    if (cmp != 0) return@Comparator cmp
                    cmp = a.isWorkProfile.compareTo(b.isWorkProfile)
                    if (cmp != 0) return@Comparator cmp
                    cmp = a.packageName.compareTo(b.packageName)
                    if (cmp != 0) return@Comparator cmp
                    cmp = a.className.compareTo(b.className)
                    if (cmp != 0) return@Comparator cmp
                    a.userSerialNumber.compareTo(b.userSerialNumber)
                },
            )
    }

    /**
     * Resolves the ordered list of primary tools shown on Home:
     *  - Private Space apps are always excluded (per `UserProperties.areItemsRestrictedOnHomeScreen`).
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
        val eligible = allApps.filterNot {
            it.packageName == LAUNCHER_PACKAGE || it.isPrivateProfile
        }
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
    val controlsOpen: Boolean = false,
    val activePlaceName: String? = null,
    val searchQuery: String = "",
    val keyboardVisible: Boolean = false,
    val recentsOpen: Boolean = false,
    val searchOpen: Boolean = false,
    val widgetPickerOpen: Boolean = false,
    val homeOptionsOpen: Boolean = false,
    val openFolderId: Long? = null,
) {
    /** True when Home is unobstructed by any launcher layer. */
    val isAtHome: Boolean
        get() = !drawerOpen &&
            !controlsOpen &&
            !recentsOpen &&
            !searchOpen &&
            !widgetPickerOpen &&
            !homeOptionsOpen &&
            openFolderId == null &&
            activePlaceName == null

    /** Pressing HOME closes every open launcher layer and clears transient drawer search state. */
    fun resetToHome(): LauncherLayerState = copy(
        drawerOpen = false,
        controlsOpen = false,
        activePlaceName = null,
        searchQuery = "",
        keyboardVisible = false,
        recentsOpen = false,
        searchOpen = false,
        widgetPickerOpen = false,
        homeOptionsOpen = false,
        openFolderId = null,
    )

    /** Opening All apps dismisses Controls/Place/Recents/Search/WidgetPicker/Folder layers. */
    fun openDrawer(): LauncherLayerState = copy(
        drawerOpen = true,
        controlsOpen = false,
        activePlaceName = null,
        recentsOpen = false,
        searchOpen = false,
        widgetPickerOpen = false,
        homeOptionsOpen = false,
        openFolderId = null,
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
    const val PRIVATE_SECTION_TITLE = "Private"
    private val WHITESPACE = Regex("\\s+")

    /** Strips Unicode combining diacritical marks after NFD canonical decomposition. */
    internal fun stripDiacritics(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        val out = StringBuilder(normalized.length)
        for (ch in normalized) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                out.append(ch)
            }
        }
        return out.toString()
    }

    /**
     * Uppercase base leading letter for section headers ("A".."Z", "Α".."Ω", or "#" for
     * digits/symbols). Accented initials (e.g. `Άλμπουμ`, `Έγγραφα`, `Éclair`) fold to their
     * unaccented base letter (`Α`, `Ε`, `E`).
     */
    fun sectionLetter(label: String): String {
        val first = label.trim().firstOrNull() ?: return "#"
        if (!first.isLetter()) return "#"
        val base = stripDiacritics(first.toString()).firstOrNull { it.isLetter() } ?: first
        return base.uppercaseChar().toString()
    }

    /**
     * Filters [apps] by case- and diacritic-insensitive substring match against [query], placing
     * prefix matches strictly ahead of non-prefix matches while preserving the input's order within
     * each tier.
     */
    fun <T> filterAndOrder(
        apps: List<T>,
        query: String,
        labelOf: (T) -> String,
    ): List<T> {
        val q = stripDiacritics(query.trim()).lowercase(Locale.ROOT)
        if (q.isEmpty()) return apps
        val prefix = mutableListOf<T>()
        val substring = mutableListOf<T>()
        for (app in apps) {
            val normalizedLabel = stripDiacritics(labelOf(app)).lowercase(Locale.ROOT)
            if (normalizedLabel.startsWith(q)) {
                prefix.add(app)
            } else if (normalizedLabel.contains(q)) {
                substring.add(app)
            }
        }
        return if (substring.isEmpty()) prefix else prefix + substring
    }

    /**
     * Builds the full All apps section list:
     *  - Personal and work-profile apps filtered and grouped under alphabetical letter sections.
     *  - Unlocked Private Space apps filtered and grouped into a single [PRIVATE_SECTION_TITLE]
     *    (`"Private"`) section at the bottom, omitted completely when empty (or while locked).
     */
    fun <T> buildSections(
        apps: List<T>,
        query: String,
        labelOf: (T) -> String,
        isPrivate: (T) -> Boolean,
    ): List<AllAppsSection<T>> {
        val (privateApps, regularApps) = apps.partition(isPrivate)
        val filteredRegular = filterAndOrder(regularApps, query, labelOf)
        val filteredPrivate = filterAndOrder(privateApps, query, labelOf)
        val sections = groupIntoSections(filteredRegular, labelOf).toMutableList()
        if (filteredPrivate.isNotEmpty()) {
            sections.add(AllAppsSection(PRIVATE_SECTION_TITLE, filteredPrivate))
        }
        return sections
    }

    /** Enter launches the top match only when the user has entered a non-blank query and a match exists. */
    fun shouldLaunchOnEnter(query: String, hasTopMatch: Boolean): Boolean =
        query.trim().isNotEmpty() && hasTopMatch

    /** Milliseconds until the next wall-clock minute boundary (with a 50 ms safety floor). */
    fun millisUntilNextMinute(nowEpochMs: Long): Long =
        (60_000L - (nowEpochMs % 60_000L) + 50L).coerceAtLeast(50L)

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
