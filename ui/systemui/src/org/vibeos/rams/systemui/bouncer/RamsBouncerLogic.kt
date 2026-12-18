/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Active authentication challenge presented by [RamsBouncer]. */
enum class BouncerAuthMethod {
    Pin,
    Password,
    Pattern,
    Sim,
    None,
}

/** Outcome of an authentication check via AOSP `AuthenticationInteractor` / `LockPatternUtils`. */
enum class BouncerAuthOutcome {
    Succeeded,
    Failed,
    Skipped,
}

/**
 * Footer-left action button state matching `BouncerActionButtonInteractor`.
 *  - [EmergencyCall]: launches `com.android.phone.EmergencyDialer.DIAL`.
 *  - [ReturnToCall]: invokes `TelecomManager.showInCallScreen(false)`.
 *  - [None]: omitted (e.g. non-telephony device or carrier disallowing emergency calls on SIM lock).
 */
enum class BouncerActionButtonState {
    EmergencyCall,
    ReturnToCall,
    None,
}

/** DevicePolicyManager wipe target matching `AuthenticationWipeModel.WipeTarget`. */
enum class BouncerWipeTarget {
    WholeDevice,
    User,
    ManagedProfile,
}

/** Imminent wipe risk reported by `AuthenticationInteractor.upcomingWipe`. */
data class BouncerWipeWarning(
    val target: BouncerWipeTarget,
    val failedAttempts: Int,
    val remainingAttempts: Int,
)

/**
 * Result of evaluating AOSP `LockPatternUtils.StrongAuthTracker` flags.
 * Mirrors `LockPatternUtils.StrongAuthTracker.ALLOWING_BIOMETRIC`.
 */
enum class StrongAuthReason {
    None,
    AfterBoot,
    UserLockdown,
    PolicyLockdown,
    AfterLockout,
    AfterTimeout,
    NonStrongBiometricTimeout,
    UnattendedUpdate,
    SecureLockDevice,
}

data class StrongAuthRequirement(
    val requiresPrimaryAuth: Boolean,
    val isBiometricAllowed: Boolean,
    val reason: StrongAuthReason,
)

/** Tone of the single-line bouncer status/error readout. */
enum class BouncerMessageTone {
    /** Quiet informational line (e.g. StrongAuth boot reason, multi-SIM label). */
    Quiet,
    /** Error, lockout countdown, or wipe warning rendered in VibeOS v5 orange accent. */
    Alert,
}

data class BouncerDisplayMessage(
    val text: String,
    val tone: BouncerMessageTone,
)

/**
 * Zero-based coordinate on the 3 × 3 lock pattern grid.
 * Matches `AuthenticationPatternCoordinate(x, y)` where [x] is column (`0..2`)
 * and [y] is row (`0..2`), mapping to `LockPatternView.Cell.of(row = y, column = x)`.
 */
data class PatternCell(val x: Int, val y: Int) {
    init {
        require(x in 0..2 && y in 0..2) { "PatternCell out of 3x3 bounds: ($x, $y)" }
    }

    /** 1-based accessibility dot number matching Android's row-major pattern cells (1..9). */
    fun cellNumber(): Int = y * 3 + x + 1
}

/** Stage of the SIM PIN / 3-step SIM PUK unlock flow matching `SimBouncerInteractor`. */
enum class SimLockStage {
    /** Standard 4–8 digit SIM PIN verification (`supplyIccLockPin`). */
    Pin,
    /** Step 1 of PUK flow: enter >= 8 digit PUK code. */
    PukCode,
    /** Step 2 of PUK flow: choose new 4–8 digit SIM PIN. */
    PukNewPin,
    /** Step 3 of PUK flow: re-enter new SIM PIN to confirm before `supplyIccLockPuk`. */
    PukConfirmPin,
}

/** Result returned by `TelephonyManager.supplyIccLockPin` / `supplyIccLockPuk`. */
enum class SimPinResultType {
    Success,
    Incorrect,
    Failure,
    Aborted,
}

data class SimVerificationResult(
    val type: SimPinResultType,
    val attemptsRemaining: Int = -1,
)

/**
 * Pure immutable state for the SIM PIN / 3-step SIM PUK state machine.
 * Sensitive codes are cleared from memory as soon as verification completes or resets.
 */
data class SimFlowState(
    val subscriptionId: Int = -1,
    val isPukLocked: Boolean = false,
    val isLockedEsim: Boolean = false,
    val carrierName: String? = null,
    val activeModemCount: Int = 1,
    val stage: SimLockStage = if (isPukLocked) SimLockStage.PukCode else SimLockStage.Pin,
    val enteredPuk: String? = null,
    val enteredNewPin: String? = null,
    val isVerifying: Boolean = false,
    val errorMessage: String? = null,
    val isUnlocked: Boolean = false,
)

/** Next step emitted by [RamsBouncerLogic.advanceSimFlow]. */
sealed interface SimFlowStep {
    /** Transitioned locally (validation error or advanced to next PUK entry stage). */
    data class StateChanged(val state: SimFlowState, val isError: Boolean) : SimFlowStep

    /** Ready to invoke `TelephonyManager.supplyIccLockPin(pin)`. */
    data class SubmitPin(val state: SimFlowState, val pin: String) : SimFlowStep

    /** Ready to invoke `TelephonyManager.supplyIccLockPuk(puk, newPin)`. */
    data class SubmitPuk(
        val state: SimFlowState,
        val puk: String,
        val newPin: String,
    ) : SimFlowStep
}

/**
 * Pure-JVM security, lockout, StrongAuth, inactivity, pattern geometry, and SIM PIN/PUK
 * logic for `RamsBouncer`. Contains zero Android or Compose dependencies so all security
 * invariants are exhaustively tested on the Linux host JVM and shared directly by the
 * Compose bouncer UI and Android controller.
 */
object RamsBouncerLogic {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 16
    const val MIN_PASSWORD_LENGTH = 4
    const val MIN_PATTERN_LENGTH = 4
    const val MIN_SIM_PIN_LENGTH = 4
    const val MAX_SIM_PIN_LENGTH = 8
    const val MIN_SIM_PUK_LENGTH = 8
    const val MAX_SIM_PUK_LENGTH = 16
    const val PATTERN_GRID_SIZE = 3
    const val DEFAULT_PATTERN_HIT_FACTOR = 0.6f
    const val MIN_PATTERN_HIT_FACTOR = 0.2f

    /** Number of failed attempts before a 30-second framework lockout window. */
    const val FAILED_ATTEMPTS_PER_LOCKOUT_WINDOW = 5
    const val DEFAULT_LOCKOUT_SECONDS = 30

    /**
     * Touch-inactivity timeout (20 seconds): leaving the bouncer untouched clears any
     * buffered credential input and returns to `Scenes.Lockscreen`.
     */
    const val IDLE_TIMEOUT_MS = 20_000L

    // Exact bitmask constants from LockPatternUtils.StrongAuthTracker (verified by host tests).
    const val STRONG_AUTH_NOT_REQUIRED = 0x0
    const val STRONG_AUTH_REQUIRED_AFTER_BOOT = 0x1
    const val STRONG_AUTH_REQUIRED_AFTER_DPM_LOCK_NOW = 0x2
    const val SOME_AUTH_REQUIRED_AFTER_USER_REQUEST = 0x4
    const val STRONG_AUTH_REQUIRED_AFTER_LOCKOUT = 0x8
    const val STRONG_AUTH_REQUIRED_AFTER_TIMEOUT = 0x10
    const val STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN = 0x20
    const val STRONG_AUTH_REQUIRED_FOR_UNATTENDED_UPDATE = 0x40
    const val STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT = 0x80
    const val SOME_AUTH_REQUIRED_AFTER_TRUSTAGENT_EXPIRED = 0x100
    const val SOME_AUTH_REQUIRED_AFTER_ADAPTIVE_AUTH_REQUEST = 0x200
    const val SOME_AUTH_REQUIRED_AFTER_WATCH_DISCONNECTED = 0x400
    const val PRIMARY_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE = 0x800
    const val STRONG_BIOMETRIC_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE = 0x1000

    /** Mirrors `LockPatternUtils.StrongAuthTracker.ALLOWING_BIOMETRIC`. */
    const val STRONG_AUTH_ALLOWING_BIOMETRIC =
        STRONG_AUTH_NOT_REQUIRED or
            SOME_AUTH_REQUIRED_AFTER_USER_REQUEST or
            SOME_AUTH_REQUIRED_AFTER_TRUSTAGENT_EXPIRED or
            SOME_AUTH_REQUIRED_AFTER_ADAPTIVE_AUTH_REQUEST or
            SOME_AUTH_REQUIRED_AFTER_WATCH_DISCONNECTED or
            STRONG_BIOMETRIC_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE

    // -------------------------------------------------------------------------
    // Lockout deadline & countdown (monotonic SystemClock.elapsedRealtime())
    // -------------------------------------------------------------------------

    /**
     * Computes remaining lockout time in milliseconds from a framework deadline
     * (`LockPatternUtils.getLockoutAttemptDeadline` / `AuthenticationInteractor.lockoutEndTime`).
     * Returns `0L` when no lockout is active or the deadline has elapsed.
     */
    fun remainingLockoutMs(lockoutEndElapsedMs: Long?, nowElapsedMs: Long): Long {
        if (lockoutEndElapsedMs == null || lockoutEndElapsedMs <= 0L) return 0L
        val diff = lockoutEndElapsedMs - nowElapsedMs
        return if (diff > 0L) diff else 0L
    }

    /** Returns `true` while a hardware/framework lockout deadline is actively blocking input. */
    fun isLockedOut(lockoutEndElapsedMs: Long?, nowElapsedMs: Long): Boolean =
        remainingLockoutMs(lockoutEndElapsedMs, nowElapsedMs) > 0L

    /**
     * Rounds remaining lockout milliseconds up to whole seconds (`>= 1` while locked out, `0`
     * once expired) so the user never sees `"0 seconds"` while input is still blocked.
     */
    fun remainingLockoutSeconds(lockoutEndElapsedMs: Long?, nowElapsedMs: Long): Int {
        val ms = remainingLockoutMs(lockoutEndElapsedMs, nowElapsedMs)
        if (ms <= 0L) return 0
        return (((ms - 1L) / 1000L) + 1L).toInt()
    }

    fun isInputEnabled(
        lockoutEndElapsedMs: Long?,
        nowElapsedMs: Long,
        isAuthenticating: Boolean = false,
    ): Boolean = !isAuthenticating && !isLockedOut(lockoutEndElapsedMs, nowElapsedMs)

    // -------------------------------------------------------------------------
    // 20-second touch-inactivity timeout
    // -------------------------------------------------------------------------

    fun isIdleExpired(
        lastInteractionElapsedMs: Long,
        nowElapsedMs: Long,
        timeoutMs: Long = IDLE_TIMEOUT_MS,
    ): Boolean = (nowElapsedMs - lastInteractionElapsedMs) >= timeoutMs

    fun remainingIdleMs(
        lastInteractionElapsedMs: Long,
        nowElapsedMs: Long,
        timeoutMs: Long = IDLE_TIMEOUT_MS,
    ): Long {
        val elapsed = (nowElapsedMs - lastInteractionElapsedMs).coerceAtLeast(0L)
        return (timeoutMs - elapsed).coerceAtLeast(0L)
    }

    // -------------------------------------------------------------------------
    // Input readiness & buffer checks
    // -------------------------------------------------------------------------

    fun canSubmitPin(
        digitCount: Int,
        minPinLength: Int = MIN_PIN_LENGTH,
        isLockedOut: Boolean = false,
        isAuthenticating: Boolean = false,
    ): Boolean = !isLockedOut && !isAuthenticating && digitCount >= minPinLength

    fun canSubmitPassword(
        length: Int,
        minPasswordLength: Int = MIN_PASSWORD_LENGTH,
        isLockedOut: Boolean = false,
        isAuthenticating: Boolean = false,
    ): Boolean = !isLockedOut && !isAuthenticating && length >= minPasswordLength

    fun canSubmitPattern(
        cellCount: Int,
        minPatternLength: Int = MIN_PATTERN_LENGTH,
        isLockedOut: Boolean = false,
        isAuthenticating: Boolean = false,
    ): Boolean = !isLockedOut && !isAuthenticating && cellCount >= minPatternLength

    fun canSubmitSimInput(
        stage: SimLockStage,
        digitCount: Int,
        isVerifying: Boolean = false,
    ): Boolean {
        if (isVerifying) return false
        return when (stage) {
            SimLockStage.Pin,
            SimLockStage.PukNewPin,
            SimLockStage.PukConfirmPin,
            -> digitCount in MIN_SIM_PIN_LENGTH..MAX_SIM_PIN_LENGTH
            SimLockStage.PukCode -> digitCount in MIN_SIM_PUK_LENGTH..MAX_SIM_PUK_LENGTH
        }
    }

    /** Zeroes a mutable character buffer in place (defense-in-depth for password/PIN buffers). */
    fun zeroizeChars(buffer: CharArray) {
        buffer.fill('\u0000')
    }

    /** Zeroes a mutable integer digit list in place before clearing. */
    fun zeroizeDigits(buffer: MutableList<Int>) {
        for (i in buffer.indices) {
            buffer[i] = 0
        }
        buffer.clear()
    }

    // -------------------------------------------------------------------------
    // StrongAuthTracker evaluation (boot PIN, lockdown, timeout)
    // -------------------------------------------------------------------------

    /**
     * Evaluates `LockPatternUtils.StrongAuthTracker` flags.
     * Any flag outside [STRONG_AUTH_ALLOWING_BIOMETRIC] disables biometric unlock and enforces
     * primary authentication (PIN, password, or pattern).
     */
    fun evaluateStrongAuth(flags: Int): StrongAuthRequirement {
        val biometricAllowed = (flags and STRONG_AUTH_ALLOWING_BIOMETRIC.inv()) == 0
        val reason = when {
            (flags and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 -> StrongAuthReason.AfterBoot
            (flags and STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN) != 0 -> StrongAuthReason.UserLockdown
            (flags and STRONG_AUTH_REQUIRED_AFTER_DPM_LOCK_NOW) != 0 -> StrongAuthReason.PolicyLockdown
            (flags and PRIMARY_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE) != 0 -> StrongAuthReason.SecureLockDevice
            (flags and STRONG_AUTH_REQUIRED_AFTER_LOCKOUT) != 0 -> StrongAuthReason.AfterLockout
            (flags and STRONG_AUTH_REQUIRED_AFTER_TIMEOUT) != 0 -> StrongAuthReason.AfterTimeout
            (flags and STRONG_AUTH_REQUIRED_FOR_UNATTENDED_UPDATE) != 0 -> StrongAuthReason.UnattendedUpdate
            (flags and STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT) != 0 ->
                StrongAuthReason.NonStrongBiometricTimeout
            else -> StrongAuthReason.None
        }
        return StrongAuthRequirement(
            requiresPrimaryAuth = !biometricAllowed,
            isBiometricAllowed = biometricAllowed,
            reason = reason,
        )
    }

    // -------------------------------------------------------------------------
    // Calm British-English messages (lockout, wipe risk, wrong attempt, StrongAuth)
    // -------------------------------------------------------------------------

    fun headerTitle(method: BouncerAuthMethod, simStage: SimLockStage = SimLockStage.Pin): String =
        when (method) {
            BouncerAuthMethod.Pin -> "Enter your PIN"
            BouncerAuthMethod.Password -> "Enter your password"
            BouncerAuthMethod.Pattern -> "Draw your pattern"
            BouncerAuthMethod.Sim -> simHeaderTitle(simStage)
            BouncerAuthMethod.None -> ""
        }

    fun simHeaderTitle(stage: SimLockStage): String = when (stage) {
        SimLockStage.Pin -> "Enter SIM PIN"
        SimLockStage.PukCode -> "Enter SIM PUK"
        SimLockStage.PukNewPin -> "New SIM PIN"
        SimLockStage.PukConfirmPin -> "Confirm SIM PIN"
    }

    fun simFooterActionLabel(stage: SimLockStage): Pair<String, String> = when (stage) {
        SimLockStage.Pin -> "Unlock" to "↑"
        SimLockStage.PukCode -> "Next" to "→"
        SimLockStage.PukNewPin -> "Next" to "→"
        SimLockStage.PukConfirmPin -> "Unlock" to "↑"
    }

    fun formatLockoutMessage(remainingSeconds: Int): String {
        val secs = remainingSeconds.coerceAtLeast(1)
        val unit = if (secs == 1) "second" else "seconds"
        return "Too many tries. Try again in $secs $unit."
    }

    fun formatWrongCredentialMessage(
        method: BouncerAuthMethod,
        failedAttempts: Int,
        lockoutWindow: Int = FAILED_ATTEMPTS_PER_LOCKOUT_WINDOW,
        waitSeconds: Int = DEFAULT_LOCKOUT_SECONDS,
    ): String {
        val prefix = when (method) {
            BouncerAuthMethod.Pin -> "Wrong PIN."
            BouncerAuthMethod.Password -> "Wrong password."
            BouncerAuthMethod.Pattern -> "Wrong pattern."
            BouncerAuthMethod.Sim -> "Wrong SIM PIN."
            BouncerAuthMethod.None -> ""
        }
        if (prefix.isEmpty()) return ""
        if (failedAttempts <= 0 || lockoutWindow <= 0) return prefix
        val rem = lockoutWindow - (failedAttempts % lockoutWindow)
        val triesLeft = if (rem == lockoutWindow) 1 else rem
        val triesWord = if (triesLeft == 1) "try" else "tries"
        return "$prefix $triesLeft $triesWord before a $waitSeconds-second wait."
    }

    fun formatWipeWarningMessage(warning: BouncerWipeWarning): String {
        val triesWord = if (warning.remainingAttempts == 1) "try" else "tries"
        val targetPhrase = when (warning.target) {
            BouncerWipeTarget.WholeDevice -> "this phone is erased"
            BouncerWipeTarget.User -> "this user is erased"
            BouncerWipeTarget.ManagedProfile -> "work data is erased"
        }
        return if (warning.remainingAttempts <= 0) {
            "Too many tries. Data will be erased."
        } else {
            "${warning.remainingAttempts} $triesWord left before $targetPhrase."
        }
    }

    fun formatStrongAuthMessage(method: BouncerAuthMethod, reason: StrongAuthReason): String? {
        val noun = when (method) {
            BouncerAuthMethod.Pin -> "PIN"
            BouncerAuthMethod.Password -> "Password"
            BouncerAuthMethod.Pattern -> "Pattern"
            BouncerAuthMethod.Sim,
            BouncerAuthMethod.None,
            -> return null
        }
        return when (reason) {
            StrongAuthReason.AfterBoot -> "$noun required after restart."
            StrongAuthReason.UserLockdown -> "$noun required after lockdown."
            StrongAuthReason.PolicyLockdown -> "$noun required by device policy."
            StrongAuthReason.AfterLockout -> "$noun required after too many tries."
            StrongAuthReason.AfterTimeout,
            StrongAuthReason.NonStrongBiometricTimeout,
            -> "$noun required for added security."
            StrongAuthReason.UnattendedUpdate -> "$noun required after update."
            StrongAuthReason.SecureLockDevice -> "$noun required to unlock."
            StrongAuthReason.None -> null
        }
    }

    /**
     * Resolves the single status/error line displayed on PIN, Password, or Pattern bouncer.
     * Priority order matches AOSP security severity:
     * 1. Active hardware/framework lockout countdown (orange accent)
     * 2. DevicePolicyManager imminent wipe warning (orange accent)
     * 3. Explicit transient error (e.g. pattern too short, wrong credential) (orange accent)
     * 4. Wrong-attempt feedback with remaining tries (orange accent)
     * 5. StrongAuth reason prompt (muted cream, e.g. after boot/lockdown)
     */
    fun resolveDisplayMessage(
        method: BouncerAuthMethod,
        lockoutEndElapsedMs: Long?,
        nowElapsedMs: Long,
        failedAttempts: Int,
        showFailureMessage: Boolean,
        upcomingWipe: BouncerWipeWarning? = null,
        transientError: String? = null,
        strongAuthFlags: Int = STRONG_AUTH_NOT_REQUIRED,
    ): BouncerDisplayMessage? {
        val lockSeconds = remainingLockoutSeconds(lockoutEndElapsedMs, nowElapsedMs)
        if (lockSeconds > 0) {
            return BouncerDisplayMessage(
                text = formatLockoutMessage(lockSeconds),
                tone = BouncerMessageTone.Alert,
            )
        }
        if (upcomingWipe != null) {
            return BouncerDisplayMessage(
                text = formatWipeWarningMessage(upcomingWipe),
                tone = BouncerMessageTone.Alert,
            )
        }
        if (!transientError.isNullOrBlank()) {
            return BouncerDisplayMessage(
                text = transientError,
                tone = BouncerMessageTone.Alert,
            )
        }
        if (showFailureMessage && failedAttempts > 0) {
            return BouncerDisplayMessage(
                text = formatWrongCredentialMessage(method, failedAttempts),
                tone = BouncerMessageTone.Alert,
            )
        }
        val strongAuth = evaluateStrongAuth(strongAuthFlags)
        val strongPrompt = formatStrongAuthMessage(method, strongAuth.reason)
        if (strongPrompt != null) {
            return BouncerDisplayMessage(
                text = strongPrompt,
                tone = BouncerMessageTone.Quiet,
            )
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Pattern 3 × 3 hit-testing & collinear skipped-dot interpolation
    // -------------------------------------------------------------------------

    /**
     * Resolves which cell of a `3 × 3` square grid of side [gridSizePx] is hit by pointer
     * `([xPx], [yPx])`, using AOSP `PatternBouncerViewModel`'s hit-factor radius check.
     */
    fun hitTestPatternCell(
        xPx: Float,
        yPx: Float,
        gridSizePx: Float,
        hitFactor: Float = DEFAULT_PATTERN_HIT_FACTOR,
    ): PatternCell? {
        if (gridSizePx <= 0f || xPx < 0f || yPx < 0f || xPx >= gridSizePx || yPx >= gridSizePx) {
            return null
        }
        val clampedHitFactor = hitFactor.coerceIn(MIN_PATTERN_HIT_FACTOR, 1f)
        val cellSize = gridSizePx / PATTERN_GRID_SIZE
        val col = (xPx / cellSize).toInt().coerceIn(0, PATTERN_GRID_SIZE - 1)
        val row = (yPx / cellSize).toInt().coerceIn(0, PATTERN_GRID_SIZE - 1)
        val centerX = col * cellSize + cellSize / 2f
        val centerY = row * cellSize + cellSize / 2f
        val distance = sqrt((xPx - centerX).pow(2) + (yPx - centerY).pow(2))
        val hitRadius = clampedHitFactor * min(cellSize, cellSize) / 2f
        return if (distance <= hitRadius) PatternCell(x = col, y = row) else null
    }

    /**
     * Appends [hit] to [selected], automatically inserting any unvisited collinear intermediate
     * cell lying strictly on the segment from `selected.last()` to [hit] (matching AOSP
     * `PatternBouncerViewModel.onDrag` lines 149-180).
     *
     * Returns the updated list (unchanged if [hit] is already in [selected]).
     */
    fun appendPatternCell(selected: List<PatternCell>, hit: PatternCell): List<PatternCell> {
        if (hit in selected) return selected
        val previous = selected.lastOrNull() ?: return listOf(hit)
        val added = ArrayList<PatternCell>(2)
        val dx = hit.x - previous.x
        val dy = hit.y - previous.y
        // On a 3x3 grid, the only collinear midpoint between two distinct cells occurs when
        // both dx and dy are even (e.g. (0,0)->(2,0), (0,0)->(2,2), (0,2)->(2,0), (1,0)->(1,2)).
        if (dx % 2 == 0 && dy % 2 == 0) {
            val mid = PatternCell(previous.x + dx / 2, previous.y + dy / 2)
            if (mid != previous && mid != hit && mid !in selected) {
                added.add(mid)
            }
        }
        added.add(hit)
        return selected + added
    }

    // -------------------------------------------------------------------------
    // SIM PIN & 3-step SIM PUK state machine (mirrors SimBouncerInteractor)
    // -------------------------------------------------------------------------

    fun initialSimFlowState(
        subscriptionId: Int,
        isPukLocked: Boolean,
        isLockedEsim: Boolean = false,
        carrierName: String? = null,
        activeModemCount: Int = 1,
    ): SimFlowState = SimFlowState(
        subscriptionId = subscriptionId,
        isPukLocked = isPukLocked,
        isLockedEsim = isLockedEsim,
        carrierName = carrierName,
        activeModemCount = activeModemCount,
        stage = if (isPukLocked) SimLockStage.PukCode else SimLockStage.Pin,
    )

    fun simContextLabel(state: SimFlowState): String? {
        val name = state.carrierName?.takeIf { it.isNotBlank() }
        return when {
            state.activeModemCount >= 2 && name != null -> name
            state.isLockedEsim && name != null -> "$name · eSIM"
            state.isLockedEsim -> "eSIM"
            else -> null
        }
    }

    /**
     * Processes a user submission in the SIM PIN / PUK flow.
     * Mirrors `SimBouncerInteractor.verifySimPin` & `verifySimPuk` (GSM 02.17 §5.6):
     *  - SIM PIN: 4..8 digits → [SimFlowStep.SubmitPin].
     *  - SIM PUK Stage 1 (`PukCode`): >= 8 digits → advances to `PukNewPin`.
     *  - SIM PUK Stage 2 (`PukNewPin`): 4..8 digits → advances to `PukConfirmPin`.
     *  - SIM PUK Stage 3 (`PukConfirmPin`):
     *      - mismatch → resets to `PukNewPin` (keeping `enteredPuk`) with red error;
     *      - match → [SimFlowStep.SubmitPuk].
     */
    fun advanceSimFlow(state: SimFlowState, entry: String): SimFlowStep {
        return when (state.stage) {
            SimLockStage.Pin -> {
                if (entry.length !in MIN_SIM_PIN_LENGTH..MAX_SIM_PIN_LENGTH) {
                    SimFlowStep.StateChanged(
                        state = state.copy(errorMessage = "Enter a SIM PIN of 4 to 8 digits."),
                        isError = true,
                    )
                } else {
                    SimFlowStep.SubmitPin(
                        state = state.copy(isVerifying = true, errorMessage = null),
                        pin = entry,
                    )
                }
            }

            SimLockStage.PukCode -> {
                if (entry.length < MIN_SIM_PUK_LENGTH) {
                    SimFlowStep.StateChanged(
                        state = state.copy(errorMessage = "Enter a SIM PUK of at least 8 digits."),
                        isError = true,
                    )
                } else {
                    SimFlowStep.StateChanged(
                        state = state.copy(
                            stage = SimLockStage.PukNewPin,
                            enteredPuk = entry,
                            enteredNewPin = null,
                            errorMessage = null,
                        ),
                        isError = false,
                    )
                }
            }

            SimLockStage.PukNewPin -> {
                if (entry.length !in MIN_SIM_PIN_LENGTH..MAX_SIM_PIN_LENGTH) {
                    SimFlowStep.StateChanged(
                        state = state.copy(errorMessage = "Enter a new SIM PIN of 4 to 8 digits."),
                        isError = true,
                    )
                } else {
                    SimFlowStep.StateChanged(
                        state = state.copy(
                            stage = SimLockStage.PukConfirmPin,
                            enteredNewPin = entry,
                            errorMessage = null,
                        ),
                        isError = false,
                    )
                }
            }

            SimLockStage.PukConfirmPin -> {
                val puk = state.enteredPuk
                val newPin = state.enteredNewPin
                if (puk.isNullOrEmpty() || newPin.isNullOrEmpty()) {
                    SimFlowStep.StateChanged(
                        state = state.copy(
                            stage = SimLockStage.PukCode,
                            enteredPuk = null,
                            enteredNewPin = null,
                            errorMessage = "Enter your SIM PUK again.",
                        ),
                        isError = true,
                    )
                } else if (entry != newPin) {
                    SimFlowStep.StateChanged(
                        state = state.copy(
                            stage = SimLockStage.PukNewPin,
                            enteredNewPin = null,
                            errorMessage = "PINs do not match. Enter a new SIM PIN.",
                        ),
                        isError = true,
                    )
                } else {
                    SimFlowStep.SubmitPuk(
                        state = state.copy(
                            isVerifying = true,
                            errorMessage = null,
                        ),
                        puk = puk,
                        newPin = newPin,
                    )
                }
            }
        }
    }

    /**
     * Applies the TelephonyManager [result] for either `supplyIccLockPin` or `supplyIccLockPuk`,
     * clearing sensitive `enteredPuk` / `enteredNewPin` buffers from state.
     */
    fun applySimVerificationResult(
        state: SimFlowState,
        result: SimVerificationResult,
    ): SimFlowState {
        return when (result.type) {
            SimPinResultType.Success -> state.copy(
                isVerifying = false,
                enteredPuk = null,
                enteredNewPin = null,
                errorMessage = null,
                isUnlocked = true,
            )

            SimPinResultType.Incorrect -> {
                if (state.isPukLocked || state.stage != SimLockStage.Pin) {
                    val msg = when {
                        result.attemptsRemaining == 0 ->
                            "SIM is permanently blocked."
                        result.attemptsRemaining == 1 ->
                            "Wrong SIM PUK. 1 try left before SIM is permanently blocked."
                        result.attemptsRemaining > 1 ->
                            "Wrong SIM PUK. ${result.attemptsRemaining} tries left."
                        else -> "Wrong SIM PUK."
                    }
                    state.copy(
                        isVerifying = false,
                        isPukLocked = true,
                        stage = SimLockStage.PukCode,
                        enteredPuk = null,
                        enteredNewPin = null,
                        errorMessage = msg,
                        isUnlocked = false,
                    )
                } else {
                    if (result.attemptsRemaining == 0) {
                        state.copy(
                            isVerifying = false,
                            isPukLocked = true,
                            stage = SimLockStage.PukCode,
                            enteredPuk = null,
                            enteredNewPin = null,
                            errorMessage = "SIM is locked. Enter SIM PUK to unlock.",
                            isUnlocked = false,
                        )
                    } else {
                        val msg = when {
                            result.attemptsRemaining == 1 ->
                                "Wrong SIM PIN. 1 try left before SIM is locked."
                            result.attemptsRemaining > 1 ->
                                "Wrong SIM PIN. ${result.attemptsRemaining} tries left."
                            else -> "Wrong SIM PIN."
                        }
                        state.copy(
                            isVerifying = false,
                            errorMessage = msg,
                            isUnlocked = false,
                        )
                    }
                }
            }

            SimPinResultType.Failure,
            SimPinResultType.Aborted,
            -> state.copy(
                isVerifying = false,
                enteredPuk = null,
                enteredNewPin = null,
                stage = if (state.isPukLocked) SimLockStage.PukCode else SimLockStage.Pin,
                errorMessage = if (state.isPukLocked) "Could not unlock SIM with PUK." else "Could not verify SIM PIN.",
                isUnlocked = false,
            )
        }
    }

    /**
     * Merges updated repository metadata from [base] into the active [current] SIM flow state.
     *
     * Promotes [SimLockStage.Pin] -> [SimLockStage.PukCode] when Telephony reports `PUK_REQUIRED`,
     * without resetting `errorMessage` or clobbering in-progress 3-step PUK entry (`PukCode`,
     * `NewPin`, `ConfirmPin`).
     */
    fun syncSimFlowMetadata(
        current: SimFlowState,
        base: SimFlowState,
    ): SimFlowState {
        val promotedToPuk = base.isPukLocked && current.stage == SimLockStage.Pin
        return current.copy(
            isPukLocked = current.isPukLocked || base.isPukLocked,
            stage = if (promotedToPuk) SimLockStage.PukCode else current.stage,
            carrierName = base.carrierName,
            isLockedEsim = base.isLockedEsim,
            activeModemCount = base.activeModemCount,
        )
    }
}
