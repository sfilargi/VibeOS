/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-JVM classifier turning an Android notification signal into either `null` (suppressed)
 * or a classified [LedgerEntry] under [LedgerBucket.PEOPLE] or [LedgerBucket.MACHINES].
 */
object LedgerClassifier {
    // Standard Android Notification.CATEGORY_* string values (mirrored here for pure-JVM tests).
    const val CATEGORY_CALL = "call"
    const val CATEGORY_MISSED_CALL = "missed_call"
    const val CATEGORY_MESSAGE = "msg"
    const val CATEGORY_EMAIL = "email"
    const val CATEGORY_EVENT = "event"
    const val CATEGORY_REMINDER = "reminder"
    const val CATEGORY_ALARM = "alarm"
    const val CATEGORY_PROMO = "promo"
    const val CATEGORY_RECOMMENDATION = "recommendation"
    const val CATEGORY_SOCIAL = "social"
    const val CATEGORY_STATUS = "status"
    const val CATEGORY_SYSTEM = "sys"
    const val CATEGORY_SERVICE = "service"
    const val CATEGORY_TRANSPORT = "transport"
    const val CATEGORY_NAVIGATION = "navigation"
    const val CATEGORY_PROGRESS = "progress"
    const val CATEGORY_ERROR = "err"
    const val CATEGORY_STOPWATCH = "stopwatch"
    const val CATEGORY_LOCATION_SHARING = "location_sharing"
    const val CATEGORY_WORKOUT = "workout"

    private const val SELF_LAUNCHER_PACKAGE = "org.vibeos.launcher"

    val PHONE_PACKAGES = setOf(
        "org.vibeos.phone",
        "com.android.dialer",
        "com.android.server.telecom",
        "com.android.phone",
    )

    val MESSAGES_PACKAGES = setOf(
        "org.vibeos.messages",
        "com.android.messaging",
        "com.android.mms",
    )

    val MAIL_PACKAGES = setOf(
        "org.vibeos.mail",
        "com.android.email",
        "com.fsck.k9",
        "net.thunderbird.android",
    )

    private val MULTI_SENDER_COMM_PACKAGES = PHONE_PACKAGES + MESSAGES_PACKAGES + MAIL_PACKAGES

    private val KNOWN_APP_LABELS = mapOf(
        "org.vibeos.phone" to "Phone",
        "com.android.dialer" to "Phone",
        "com.android.server.telecom" to "Phone",
        "com.android.phone" to "Phone",
        "org.vibeos.messages" to "Messages",
        "com.android.messaging" to "Messages",
        "com.android.mms" to "Messages",
        "org.vibeos.mail" to "Mail",
        "com.android.email" to "Mail",
        "org.vibeos.calendar" to "Calendar",
        "com.android.calendar" to "Calendar",
        "org.vibeos.clock" to "Clock",
        "com.android.deskclock" to "Clock",
        "org.vibeos.people" to "People",
        "com.android.contacts" to "People",
        "org.vibeos.listen" to "Listen",
        "com.android.music" to "Listen",
        "org.vibeos.photos" to "Photos",
        "com.android.gallery3d" to "Photos",
        "org.vibeos.files" to "Files",
        "com.android.documentsui" to "Files",
        "org.vibeos.notes" to "Notes",
        "org.vibeos.maps" to "Maps",
        "org.vibeos.browser" to "Browser",
        "org.vibeos.appstore" to "App store",
        "org.fdroid.fdroid" to "App store",
        "org.vibeos.settings" to "Settings",
        "com.android.settings" to "Settings",
        "org.vibeos.updater" to "System",
        "android" to "System",
        "com.android.systemui" to "System",
    )

    private val MACHINE_ONLY_CATEGORIES = setOf(
        CATEGORY_EVENT,
        CATEGORY_REMINDER,
        CATEGORY_ALARM,
        CATEGORY_PROMO,
        CATEGORY_RECOMMENDATION,
        CATEGORY_SOCIAL,
        CATEGORY_STATUS,
        CATEGORY_SYSTEM,
        CATEGORY_ERROR,
    )

    private val ONGOING_SURFACE_CATEGORIES = setOf(
        CATEGORY_CALL,
        CATEGORY_TRANSPORT,
        CATEGORY_SERVICE,
        CATEGORY_NAVIGATION,
        CATEGORY_PROGRESS,
        CATEGORY_STOPWATCH,
        CATEGORY_LOCATION_SHARING,
        CATEGORY_WORKOUT,
    )

    private val SHORTCODE_REGEX = Regex("^\\d{4,6}$")

    /**
     * Returns `true` when [signal] represents an ongoing surface (active call, media playback,
     * foreground service, navigation, progress bar) or a group summary that must not enter the
     * Ledger.
     */
    fun shouldSuppress(signal: NotificationSignal): Boolean {
        if (signal.isPrivateProfile) return true
        if (signal.packageName == SELF_LAUNCHER_PACKAGE) return true
        if (signal.isGroupSummary) return true

        // Media transport already has Listen's player surface.
        if (signal.hasMediaStyle) return true
        if (signal.category == CATEGORY_TRANSPORT) return true

        // Active / incoming call surfaces are owned by RamsPhone + StatusLine "On a call".
        // Missed calls (CATEGORY_MISSED_CALL or non-ongoing call notice) are NOT suppressed.
        if (signal.hasCallStyle && (signal.isOngoing || signal.hasFullScreenIntent)) return true
        if (signal.category == CATEGORY_CALL && (signal.isOngoing || signal.hasFullScreenIntent)) return true

        // Ringing alarm full-screen alert is owned by RamsClock (not a waiting Ledger entry).
        if (signal.category == CATEGORY_ALARM && (signal.isOngoing || signal.hasFullScreenIntent)) return true

        // Ongoing foreground services (VPN, USB, screen recording, timer, download bar, nav).
        if (signal.isForegroundService) return true
        if (signal.isOngoing && (signal.category in ONGOING_SURFACE_CATEGORIES || signal.isNoClear)) {
            return true
        }
        if (signal.isOngoing) return true

        // Nothing is invented: never create a blank row with neither title nor body.
        val resolvedTitle = signal.title?.trim().orEmpty()
        val resolvedBody = (signal.bigText ?: signal.text)?.trim().orEmpty()
        if (resolvedTitle.isEmpty() && resolvedBody.isEmpty()) return true

        return false
    }

    /**
     * Classifies [signal] strictly into [LedgerBucket.PEOPLE] or [LedgerBucket.MACHINES].
     * Returns `null` if [shouldSuppress] is true.
     */
    fun classifyBucket(signal: NotificationSignal): LedgerBucket? {
        if (shouldSuppress(signal)) return null

        // Explicit automation or bot flag always routes to From machines.
        if (signal.extraAutomated == true || signal.senderIsBot) {
            return LedgerBucket.MACHINES
        }

        // Explicit machine-only categories always route to From machines.
        if (signal.category in MACHINE_ONLY_CATEGORIES) {
            return LedgerBucket.MACHINES
        }

        // Missed calls and non-ongoing call notices are always From people.
        if (signal.category == CATEGORY_MISSED_CALL) {
            return LedgerBucket.PEOPLE
        }
        if (signal.category == CATEGORY_CALL && !signal.isOngoing) {
            return LedgerBucket.PEOPLE
        }
        if (signal.packageName in PHONE_PACKAGES) {
            return LedgerBucket.PEOPLE
        }

        // Human messages (SMS / MessagingStyle / CATEGORY_MESSAGE).
        val isMessage = signal.category == CATEGORY_MESSAGE ||
            signal.hasMessagingStyle ||
            signal.packageName in MESSAGES_PACKAGES
        if (isMessage) {
            // If explicitly marked non-automated, always PEOPLE; otherwise filter 4-6 digit
            // SMS shortcodes only when extraAutomated wasn't explicitly false.
            val titleTrimmed = signal.title?.trim().orEmpty()
            if (signal.extraAutomated == null && SHORTCODE_REGEX.matches(titleTrimmed)) {
                return LedgerBucket.MACHINES
            }
            return LedgerBucket.PEOPLE
        }

        // Human mail.
        val isMail = signal.category == CATEGORY_EMAIL || signal.packageName in MAIL_PACKAGES
        if (isMail) {
            return LedgerBucket.PEOPLE
        }

        // Calendar reminders, system updates, delivery/banking, and all other apps -> From machines.
        return LedgerBucket.MACHINES
    }

    /**
     * Resolves a full [LedgerEntry] from [signal], or `null` if suppressed.
     */
    fun classify(signal: NotificationSignal): LedgerEntry? {
        val bucket = classifyBucket(signal) ?: return null
        val appName = resolveAppName(signal)
        val rawTitle = signal.title?.trim().orEmpty()
        val rawBody = (signal.bigText ?: signal.text)?.trim().orEmpty()

        val from = when {
            rawTitle.isNotEmpty() -> rawTitle
            appName.isNotEmpty() -> appName
            else -> signal.packageName
        }
        val text = when {
            rawBody.isNotEmpty() -> rawBody
            else -> from
        }

        // Where an entry is kept is said once beside the name ("Phone", "Mail", "Messages").
        // An app writing about itself (e.g. Calendar) needs no second name.
        val keptIn = if (appName.isEmpty() || from.equals(appName, ignoreCase = true)) {
            null
        } else {
            appName
        }

        val isMultiSenderComm = signal.packageName in MULTI_SENDER_COMM_PACKAGES ||
            signal.category == CATEGORY_MESSAGE ||
            signal.category == CATEGORY_EMAIL ||
            signal.hasMessagingStyle

        val controlScope = if (bucket == LedgerBucket.MACHINES && isMultiSenderComm) {
            MachineControlScope.PER_SENDER
        } else {
            MachineControlScope.PER_PACKAGE
        }

        val senderKey = if (controlScope == MachineControlScope.PER_SENDER) {
            val prefix = "${signal.packageName}|"
            val raw = signal.extraSenderKey?.trim()?.takeIf { it.isNotEmpty() }
            when {
                raw == null -> "$prefix${from.lowercase(Locale.ROOT)}"
                raw.startsWith(prefix) -> raw
                else -> "$prefix$raw"
            }
        } else {
            null
        }

        val targetAppName = appName.takeIf { it.isNotEmpty() && it != "System" }

        return LedgerEntry(
            notificationKey = signal.key,
            bucket = bucket,
            from = from,
            keptIn = keptIn,
            targetAppName = targetAppName,
            targetSubtitle = signal.extraKeptSubtitle?.trim()?.takeIf { it.isNotEmpty() },
            text = text,
            postedAtMillis = signal.postedAtMillis,
            isNew = true,
            isAutomated = (bucket == LedgerBucket.MACHINES),
            packageName = signal.packageName,
            uid = signal.uid,
            senderKey = senderKey,
            machineControlScope = controlScope,
        )
    }

    fun resolveAppName(signal: NotificationSignal): String {
        signal.extraKeptApp?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        KNOWN_APP_LABELS[signal.packageName]?.let { return it }
        return signal.appLabel.trim()
    }
}

/**
 * Pure-JVM British-English timestamp and subtitle formatting matching `mockup/apps/Ledger.kt`.
 */
object LedgerTimeFormatter {
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)

    /** Margin timestamp on list rows: "HH:MM" for today, "d MMM" for earlier days. */
    fun formatRowTime(
        postedAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val posted = Instant.ofEpochMilli(postedAtMillis).atZone(zoneId)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        return if (posted.toLocalDate().isEqual(today)) {
            posted.format(TIME_FMT)
        } else {
            posted.format(DATE_FMT)
        }
    }

    /** Full timestamp on an opened entry: "Today at HH:MM", "Yesterday at HH:MM", or "d MMM at HH:MM". */
    fun formatOpenedWhen(
        postedAtMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val posted = Instant.ofEpochMilli(postedAtMillis).atZone(zoneId)
        val postedDate: LocalDate = posted.toLocalDate()
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val time = posted.format(TIME_FMT)
        return when {
            postedDate.isEqual(today) -> "Today at $time"
            postedDate.isEqual(today.minusDays(1)) -> "Yesterday at $time"
            else -> "${posted.format(DATE_FMT)} at $time"
        }
    }

    /** State line directly below [Name] on an opened entry page. */
    fun formatOpenedState(
        entry: LedgerEntry,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val whenText = formatOpenedWhen(entry.postedAtMillis, nowMillis, zoneId)
        return if (entry.bucket == LedgerBucket.MACHINES) {
            "Automated  ·  $whenText"
        } else {
            whenText
        }
    }

    /** Default subtitle for the "In <App>" PageRow when [LedgerEntry.targetSubtitle] is null. */
    fun formatOpenInAppSubtitle(
        entry: LedgerEntry,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        entry.targetSubtitle?.let { return it }
        val app = entry.targetAppName
        val whenLower = formatOpenedWhen(entry.postedAtMillis, nowMillis, zoneId)
            .replaceFirstChar { it.lowercase(Locale.UK) }
        return when (app) {
            "Messages" -> if (entry.bucket == LedgerBucket.MACHINES) {
                "The conversation with ${entry.from}"
            } else {
                "The conversation, the last $whenLower"
            }
            "Phone" -> "Calls with ${entry.from}"
            "Mail" -> "The message from ${entry.from}"
            "Calendar" -> "The event in Calendar"
            null -> "Open the app"
            else -> "Open in $app"
        }
    }

    /** Footer-above note explaining what Done keeps. */
    fun formatDoneNote(entry: LedgerEntry): String {
        val app = entry.targetAppName
        return if (app != null) {
            "Done takes it out of the Ledger. $app keeps it."
        } else {
            "Done takes it out of the Ledger."
        }
    }

    /** State line for the machine entry's "Ledger entries" SwitchRow. */
    fun formatMachineToggleState(entry: LedgerEntry, enabled: Boolean): String =
        if (entry.machineControlScope == MachineControlScope.PER_SENDER) {
            if (enabled) {
                "Its messages wait here as they arrive"
            } else {
                "Its messages do not appear in the Ledger"
            }
        } else {
            if (enabled) {
                "Its notices wait here as they arrive"
            } else {
                "It cannot write to the Ledger"
            }
        }
}
