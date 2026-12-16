/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import org.vibeos.phone.NumberPresentation

/** Lifecycle phase of the primary live Telecom call. */
enum class ActiveCallPhase {
    INCOMING,
    DIALING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED,
}

/** Active audio output route reported by Telecom's CallEndpoint. */
enum class AudioOutputRoute {
    EARPIECE,
    SPEAKER,
    BLUETOOTH,
    WIRED_HEADSET,
    UNKNOWN,
}

/**
 * Immutable summary of a secondary call (either an incoming Call Waiting call or a background
 * call currently on hold) shown alongside the primary call in [ActiveCallUiState].
 */
data class SecondaryCallUiState(
    val callId: String,
    val phase: ActiveCallPhase,
    val rawNumber: String = "",
    val formattedNumber: String = "",
    val presentation: NumberPresentation = NumberPresentation.ALLOWED,
    val contactName: String? = null,
    val contactLabel: String? = null,
) {
    val isKnownContact: Boolean
        get() = !contactName.isNullOrBlank()

    val isIncoming: Boolean
        get() = phase == ActiveCallPhase.INCOMING

    val displayTitle: String
        get() = when {
            isKnownContact -> contactName!!
            presentation == NumberPresentation.RESTRICTED -> "Withheld number"
            presentation == NumberPresentation.UNKNOWN -> "Unknown number"
            presentation == NumberPresentation.PAYPHONE -> "Payphone"
            else -> formattedNumber.ifBlank { rawNumber }.ifBlank { "Unknown number" }
        }

    val isTitleTabular: Boolean
        get() = !isKnownContact &&
            presentation == NumberPresentation.ALLOWED &&
            (formattedNumber.isNotBlank() || rawNumber.isNotBlank())

    val subtitleLine: String
        get() = InCallFormatting.formatCallerSubtitle(
            contactName = contactName,
            contactLabel = contactLabel,
            formattedNumber = formattedNumber.ifBlank { rawNumber },
            presentation = presentation,
        )
}

/**
 * Immutable snapshot of the active or incoming call rendered by InCallActivity and
 * mirrored into the CallStyle notification / StatusLine bridge.
 */
data class ActiveCallUiState(
    val callId: String,
    val phase: ActiveCallPhase,
    val rawNumber: String = "",
    val formattedNumber: String = "",
    val presentation: NumberPresentation = NumberPresentation.ALLOWED,
    val contactName: String? = null,
    val contactLabel: String? = null,
    val connectTimeMillis: Long = 0L,
    val isMuted: Boolean = false,
    val audioRoute: AudioOutputRoute = AudioOutputRoute.EARPIECE,
    val bluetoothDeviceName: String? = null,
    val dtmfTones: String = "",
    val ringerSilenced: Boolean = false,
    val isEmergency: Boolean = false,
    val waitingCall: SecondaryCallUiState? = null,
    val heldCall: SecondaryCallUiState? = null,
) {
    val isKnownContact: Boolean
        get() = !contactName.isNullOrBlank()

    val isIncoming: Boolean
        get() = phase == ActiveCallPhase.INCOMING

    val isOngoing: Boolean
        get() = phase == ActiveCallPhase.DIALING ||
            phase == ActiveCallPhase.ACTIVE ||
            phase == ActiveCallPhase.HOLDING

    val isSpeakerOn: Boolean
        get() = audioRoute == AudioOutputRoute.SPEAKER

    val displayTitle: String
        get() = when {
            isKnownContact -> contactName!!
            presentation == NumberPresentation.RESTRICTED -> "Withheld number"
            presentation == NumberPresentation.UNKNOWN -> "Unknown number"
            presentation == NumberPresentation.PAYPHONE -> "Payphone"
            else -> formattedNumber.ifBlank { rawNumber }.ifBlank { "Unknown number" }
        }

    val isTitleTabular: Boolean
        get() = !isKnownContact &&
            presentation == NumberPresentation.ALLOWED &&
            (formattedNumber.isNotBlank() || rawNumber.isNotBlank())

    val subtitleLine: String
        get() = InCallFormatting.formatCallerSubtitle(
            contactName = contactName,
            contactLabel = contactLabel,
            formattedNumber = formattedNumber.ifBlank { rawNumber },
            presentation = presentation,
        )

    val isSubtitleTabular: Boolean
        get() = isKnownContact && formattedNumber.ifBlank { rawNumber }.isNotBlank()
}

/**
 * Pure-JVM formatting and policy helpers for RamsPhone's in-call experience.
 * Zero Android dependencies so host unit tests exercise the exact production logic.
 */
object InCallFormatting {
    private const val SEP = "  \u00B7  "

    /**
     * Formats caller metadata beneath [ActiveCallUiState.displayTitle].
     * Matches `mockup/apps/Phone.kt`:
     * - Known contact with label and number: `"Mobile  ·  +44 7700 900 412"`
     * - Known contact with number only: `"+44 7700 900 412"`
     * - Unknown allowed number: `"Not in People"`
     * - Withheld/unknown/payphone presentation: `"Not in People"`
     */
    fun formatCallerSubtitle(
        contactName: String?,
        contactLabel: String?,
        formattedNumber: String,
        presentation: NumberPresentation,
    ): String {
        if (!contactName.isNullOrBlank()) {
            val label = contactLabel?.trim().orEmpty()
            val number = formattedNumber.trim()
            return when {
                label.isNotEmpty() && number.isNotEmpty() -> "$label$SEP$number"
                number.isNotEmpty() -> number
                label.isNotEmpty() -> label
                else -> ""
            }
        }
        return when (presentation) {
            NumberPresentation.ALLOWED -> "Not in People"
            NumberPresentation.RESTRICTED -> "Number withheld"
            NumberPresentation.UNKNOWN -> "Not in People"
            NumberPresentation.PAYPHONE -> "Not in People"
        }
    }

    /** Plain-English call phase readout shown above the timer / controls. */
    fun formatPhaseLabel(phase: ActiveCallPhase): String = when (phase) {
        ActiveCallPhase.INCOMING -> "Incoming call"
        ActiveCallPhase.DIALING -> "Calling"
        ActiveCallPhase.ACTIVE -> "On the call"
        ActiveCallPhase.HOLDING -> "On hold"
        ActiveCallPhase.DISCONNECTING,
        ActiveCallPhase.DISCONNECTED,
        -> "Call ended"
    }

    /** Formats call duration in seconds as `MM:SS`, or `H:MM:SS` once an hour has elapsed. */
    fun formatCallElapsed(elapsedSeconds: Long): String {
        val clamped = elapsedSeconds.coerceAtLeast(0L)
        val hours = clamped / 3600L
        val minutes = (clamped % 3600L) / 60L
        val seconds = clamped % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    /** Computes elapsed timer text from `connectTimeMillis` and current wall clock `nowMillis`. */
    fun formatElapsedSince(connectTimeMillis: Long, nowMillis: Long): String {
        if (connectTimeMillis <= 0L) return "00:00"
        val elapsedSec = ((nowMillis - connectTimeMillis).coerceAtLeast(0L)) / 1000L
        return formatCallElapsed(elapsedSec)
    }

    /** Honest state sentence under the Mute toggle (`PhoneCallMockup`). */
    fun formatMuteSubtitle(isMuted: Boolean): String =
        if (isMuted) "They cannot hear you" else "Microphone on"

    /** Honest state sentence under the Speaker toggle (`PhoneCallMockup`). */
    fun formatSpeakerSubtitle(route: AudioOutputRoute, bluetoothDeviceName: String? = null): String =
        when (route) {
            AudioOutputRoute.SPEAKER -> "Sound from the speaker"
            AudioOutputRoute.BLUETOOTH -> {
                val device = bluetoothDeviceName?.trim().orEmpty()
                if (device.isNotEmpty()) "Sound from $device" else "Sound from Bluetooth"
            }
            AudioOutputRoute.WIRED_HEADSET -> "Sound from the headset"
            AudioOutputRoute.EARPIECE,
            AudioOutputRoute.UNKNOWN,
            -> "Sound from the earpiece"
        }

    /** Formats sent DTMF tones spaced cleanly as in `PhoneCallKeypadMockup` (`"1 4 #"`). */
    fun formatDtmfTones(rawTones: String): String {
        if (rawTones.isEmpty()) return ""
        val filtered = rawTones.filter { isValidDtmfChar(it) }
        if (filtered.isEmpty()) return ""
        val out = StringBuilder(filtered.length * 2 - 1)
        for (i in filtered.indices) {
            if (i > 0) out.append(' ')
            out.append(filtered[i])
        }
        return out.toString()
    }

    /** Whether a character is a valid Telecom DTMF keypad tone. */
    fun isValidDtmfChar(ch: Char): Boolean =
        ch in '0'..'9' || ch == '*' || ch == '#'

    /**
     * Policy for holding `PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK`:
     * matches stock AOSP Dialer (`ProximitySensor.updateProximitySensorMode`) — active whenever
     * audio is routed to the earpiece and a call is dialing, active, or on hold, even when
     * `InCallActivity` is closed or stopped. Released on speaker, Bluetooth, wired headset,
     * incoming ringing, or disconnect.
     */
    fun shouldAcquireProximityWakeLock(
        phase: ActiveCallPhase,
        route: AudioOutputRoute,
        @Suppress("UNUSED_PARAMETER") inCallUiVisible: Boolean = true,
    ): Boolean {
        if (route != AudioOutputRoute.EARPIECE) return false
        return phase == ActiveCallPhase.DIALING ||
            phase == ActiveCallPhase.ACTIVE ||
            phase == ActiveCallPhase.HOLDING
    }

    /**
     * Selects the primary call to show when multiple calls exist simultaneously:
     * prefers an active call, then an incoming ringing call, then dialing,
     * then holding, then disconnecting.
     */
    fun selectPrimaryCallIndex(phases: List<ActiveCallPhase>): Int {
        if (phases.isEmpty()) return -1
        val priority = listOf(
            ActiveCallPhase.ACTIVE,
            ActiveCallPhase.INCOMING,
            ActiveCallPhase.DIALING,
            ActiveCallPhase.HOLDING,
            ActiveCallPhase.DISCONNECTING,
            ActiveCallPhase.DISCONNECTED,
        )
        for (target in priority) {
            val idx = phases.indexOfFirst { it == target }
            if (idx >= 0) return idx
        }
        return 0
    }

    /**
     * Selects a secondary incoming Call Waiting call (distinct from [primaryIndex]), or `-1`
     * when no waiting incoming call exists.
     */
    fun selectWaitingCallIndex(phases: List<ActiveCallPhase>, primaryIndex: Int): Int {
        for (i in phases.indices) {
            if (i != primaryIndex && phases[i] == ActiveCallPhase.INCOMING) {
                return i
            }
        }
        return -1
    }

    /**
     * Selects a secondary call currently on hold (distinct from [primaryIndex]), or `-1`
     * when no secondary held call exists.
     */
    fun selectHeldCallIndex(phases: List<ActiveCallPhase>, primaryIndex: Int): Int {
        for (i in phases.indices) {
            if (i != primaryIndex && phases[i] == ActiveCallPhase.HOLDING) {
                return i
            }
        }
        return -1
    }
}
