/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.updater

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class UpdaterPhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    PREPARING,
    DOWNLOADING,
    VERIFYING,
    FINALIZING,
    NEED_REBOOT,
    ERROR,
}

data class UpdaterUiState(
    val currentBuild: String,
    val channel: String,
    val phase: UpdaterPhase = UpdaterPhase.IDLE,
    val availableBuild: Long? = null,
    val availableIncremental: Boolean = false,
    val progressFraction: Float = 0f,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null,
) {
    val progressPercent: Int
        get() = (progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    val statusText: String
        get() = when (phase) {
            UpdaterPhase.IDLE -> "This phone checks once a day, or when you ask."
            UpdaterPhase.CHECKING -> "Checking for an update."
            UpdaterPhase.UP_TO_DATE -> "Your system is up to date."
            UpdaterPhase.AVAILABLE -> {
                val build = availableBuild?.toString() ?: "?"
                val kind = if (availableIncremental) "incremental" else "full update"
                "Build $build is ready ($kind)."
            }
            UpdaterPhase.PREPARING -> "Preparing update."
            UpdaterPhase.DOWNLOADING -> {
                if (totalBytes > 0L) {
                    val arrived = (totalBytes.toDouble() * progressFraction.coerceIn(0f, 1f))
                        .roundToLong()
                        .coerceIn(0L, totalBytes)
                    "Downloading · ${UpdaterFormat.bytes(arrived)} of ${UpdaterFormat.bytes(totalBytes)}"
                } else {
                    "Downloading · $progressPercent%"
                }
            }
            UpdaterPhase.VERIFYING -> "Verifying · $progressPercent%"
            UpdaterPhase.FINALIZING -> "Finishing · $progressPercent%"
            UpdaterPhase.NEED_REBOOT -> "The update is installed. Restart to finish."
            UpdaterPhase.ERROR -> errorMessage ?: "The update failed."
        }

    val secondaryNote: String?
        get() = when (phase) {
            UpdaterPhase.AVAILABLE ->
                "The update installs in the background while you use the phone."
            UpdaterPhase.PREPARING,
            UpdaterPhase.DOWNLOADING,
            UpdaterPhase.VERIFYING,
            UpdaterPhase.FINALIZING ->
                "You can leave this screen. The update continues in the background."
            else -> null
        }

    val actionLabel: String
        get() = when (phase) {
            UpdaterPhase.NEED_REBOOT -> "Restart"
            UpdaterPhase.AVAILABLE,
            UpdaterPhase.PREPARING,
            UpdaterPhase.DOWNLOADING,
            UpdaterPhase.VERIFYING,
            UpdaterPhase.FINALIZING -> "Install"
            UpdaterPhase.ERROR -> if (availableBuild != null) "Install" else "Check now"
            UpdaterPhase.IDLE,
            UpdaterPhase.CHECKING,
            UpdaterPhase.UP_TO_DATE -> "Check now"
        }

    val actionEnabled: Boolean
        get() = when (phase) {
            UpdaterPhase.CHECKING,
            UpdaterPhase.PREPARING,
            UpdaterPhase.DOWNLOADING,
            UpdaterPhase.VERIFYING,
            UpdaterPhase.FINALIZING -> false
            else -> true
        }

    val isError: Boolean
        get() = phase == UpdaterPhase.ERROR

    val isQuietStatus: Boolean
        get() = phase == UpdaterPhase.IDLE || phase == UpdaterPhase.UP_TO_DATE

    val showProgressMeter: Boolean
        get() = phase == UpdaterPhase.DOWNLOADING ||
            phase == UpdaterPhase.VERIFYING ||
            phase == UpdaterPhase.FINALIZING

    val heroHeadline: String
        get() = when (phase) {
            UpdaterPhase.IDLE -> "Ready"
            UpdaterPhase.CHECKING -> "Checking"
            UpdaterPhase.UP_TO_DATE -> "Up to date"
            UpdaterPhase.AVAILABLE -> "Available"
            UpdaterPhase.PREPARING -> "Preparing"
            UpdaterPhase.DOWNLOADING,
            UpdaterPhase.VERIFYING,
            UpdaterPhase.FINALIZING -> "$progressPercent%"
            UpdaterPhase.NEED_REBOOT -> "Installed"
            UpdaterPhase.ERROR -> "Failed"
        }
}

object UpdaterFormat {
    private const val KB = 1_000L
    private const val MB = 1_000_000L
    private const val GB = 1_000_000_000L

    fun bytes(value: Long): String {
        val safe = value.coerceAtLeast(0L)
        return when {
            safe >= GB -> String.format(Locale.US, "%.1f GB", safe.toDouble() / GB.toDouble())
            safe >= MB -> "${(safe.toDouble() / MB.toDouble()).roundToLong()} MB"
            safe >= KB -> "${(safe.toDouble() / KB.toDouble()).roundToLong()} KB"
            else -> "$safe B"
        }
    }

    fun channel(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "Stable"
        return trimmed.replaceFirstChar { it.titlecase(Locale.US) }
    }

    fun currentBuild(version: String, build: String, slot: String): String {
        val v = version.ifBlank { "?" }
        val b = build.ifBlank { "?" }
        val s = slot.ifBlank { "?" }
        return "VibeOS $v · build $b · slot $s"
    }
}

object UpdaterReducer {
    // Mirrors android.os.UpdateEngine.UpdateStatusConstants so pure-JVM tests need no stubs.
    const val STATUS_IDLE = 0
    const val STATUS_DOWNLOADING = 3
    const val STATUS_VERIFYING = 4
    const val STATUS_FINALIZING = 5
    const val STATUS_UPDATED_NEED_REBOOT = 6

    // Mirrors android.os.UpdateEngine.ErrorCodeConstants.
    const val ERROR_SUCCESS = 0
    const val ERROR_UPDATED_BUT_NOT_ACTIVE = 52

    fun onEngineStatus(
        state: UpdaterUiState,
        status: Int,
        percent: Float,
        knownTotalBytes: Long = state.totalBytes,
    ): UpdaterUiState {
        val clamped = percent.coerceIn(0f, 1f)
        val total = if (knownTotalBytes > 0L) knownTotalBytes else state.totalBytes
        return when (status) {
            STATUS_DOWNLOADING -> state.copy(
                phase = UpdaterPhase.DOWNLOADING,
                progressFraction = clamped,
                totalBytes = total,
                errorMessage = null,
            )
            STATUS_VERIFYING -> state.copy(
                phase = UpdaterPhase.VERIFYING,
                progressFraction = clamped,
                totalBytes = total,
                errorMessage = null,
            )
            STATUS_FINALIZING -> state.copy(
                phase = UpdaterPhase.FINALIZING,
                progressFraction = clamped,
                totalBytes = total,
                errorMessage = null,
            )
            STATUS_UPDATED_NEED_REBOOT -> state.copy(
                phase = UpdaterPhase.NEED_REBOOT,
                progressFraction = 1f,
                errorMessage = null,
            )
            else -> state
        }
    }

    fun onEngineComplete(state: UpdaterUiState, errorCode: Int): UpdaterUiState {
        if (errorCode == ERROR_SUCCESS || errorCode == ERROR_UPDATED_BUT_NOT_ACTIVE) {
            return state
        }
        return state.copy(
            phase = UpdaterPhase.ERROR,
            errorMessage = "The update failed (error $errorCode).",
        )
    }

    fun onStartError(state: UpdaterUiState, reason: String?): UpdaterUiState {
        val detail = reason?.trim()?.ifEmpty { null } ?: "Unknown error"
        return state.copy(
            phase = UpdaterPhase.ERROR,
            errorMessage = "Could not start update: $detail",
        )
    }
}
