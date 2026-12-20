/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.os.SystemClock
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockPatternView
import com.android.internal.widget.LockscreenCredential
import java.nio.CharBuffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Test-only result returned by [TestLockCredentialBackend.checkCredential]. */
internal data class CredentialCheckResponse(
    val isMatched: Boolean,
    val timeoutMs: Long = 0L,
    val isDuplicate: Boolean = false,
)

/** Test-only credential backend interface for host Robolectric bouncer tests. */
internal interface TestLockCredentialBackend {
    fun checkCredential(credential: LockscreenCredential, userId: Int): CredentialCheckResponse
    fun getLockoutEndTimeMs(userId: Int): Long
    fun reportPasswordLockout(timeoutMs: Long, userId: Int)
    fun reportFailedPasswordAttempt(userId: Int)
    fun reportSuccessfulPasswordAttempt(userId: Int)
    fun getCurrentFailedPasswordAttempts(userId: Int): Int
    fun getStrongAuthForUser(userId: Int): Int
    fun getMaximumFailedPasswordsForWipe(userId: Int): Int
    fun isVisiblePatternEnabled(userId: Int): Boolean
    fun getCredentialType(userId: Int): Int
}

/** Test-only SIM telephony backend interface for host Robolectric bouncer tests. */
internal interface TestSimTelephonyBackend {
    fun supplyIccLockPin(subscriptionId: Int, pin: String): SimVerificationResult
    fun supplyIccLockPuk(subscriptionId: Int, puk: String, newPin: String): SimVerificationResult
    fun reportSimUnlocked(subscriptionId: Int)
    fun disableEsim(subscriptionId: Int)
}

/**
 * Host-test [RamsBouncerBridge] double exercising credential zeroization, lockout deadlines,
 * StrongAuth flags, wipe warnings, and SIM PIN/PUK transitions in `RamsBouncerRoboTest`.
 *
 * Production SystemUI wires `RamsBouncer` directly through `RamsBouncerHost` onto AOSP's
 * `BouncerInteractor`, `AuthenticationInteractor`, `SimBouncerInteractor`, and
 * `BouncerActionButtonInteractor`.
 */
internal class TestBouncerBridge(
    private val lockBackend: TestLockCredentialBackend,
    private val simBackend: TestSimTelephonyBackend? = null,
    private val userIdProvider: () -> Int = { 0 },
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onUnlocked: () -> Unit = {},
    private val onDismiss: () -> Unit = {},
    private val onLaunchEmergencyDialer: () -> Unit = {},
    private val onShowInCallScreen: () -> Unit = {},
    initialState: RamsBouncerState? = null,
) : RamsBouncerBridge {

    private val _state = MutableStateFlow(initialState ?: readInitialState())
    override val state: StateFlow<RamsBouncerState> = _state.asStateFlow()

    override fun elapsedRealtimeMs(): Long = elapsedClockMs()

    /** Pointer downs reported to SystemUI's falsing system (`BouncerInteractor.onDown`). */
    var pointerDowns = 0
        private set

    override fun onPointerDown() {
        pointerDowns++
    }

    fun refreshSecurityState() {
        val userId = userIdProvider()
        val now = elapsedClockMs()
        val deadline = lockBackend.getLockoutEndTimeMs(userId)
        val activeDeadline = deadline.takeIf { it > now }
        val failed = lockBackend.getCurrentFailedPasswordAttempts(userId)
        val strongAuth = lockBackend.getStrongAuthForUser(userId)
        val patternVisible = lockBackend.isVisiblePatternEnabled(userId)
        val wipeWarning = computeWipeWarning(userId, failed)
        _state.update { current ->
            val method = if (current.authMethod == BouncerAuthMethod.Sim) {
                BouncerAuthMethod.Sim
            } else {
                mapCredentialType(lockBackend.getCredentialType(userId))
            }
            current.copy(
                authMethod = method,
                lockoutEndElapsedMs = activeDeadline,
                failedAttempts = failed,
                upcomingWipe = wipeWarning,
                strongAuthFlags = strongAuth,
                isPatternVisible = patternVisible,
            )
        }
    }

    override suspend fun authenticatePin(
        digits: List<Int>,
        tryAutoConfirm: Boolean,
    ): BouncerAuthOutcome {
        val current = _state.value
        val now = elapsedClockMs()
        if (RamsBouncerLogic.isLockedOut(current.lockoutEndElapsedMs, now)) {
            return BouncerAuthOutcome.Skipped
        }
        if (tryAutoConfirm && !current.isAutoConfirmEnabled) {
            return BouncerAuthOutcome.Skipped
        }
        val requiredMin = if (tryAutoConfirm) {
            current.hintedPinLength ?: current.minPinLength
        } else {
            current.minPinLength
        }
        if (digits.size < requiredMin) {
            return BouncerAuthOutcome.Skipped
        }
        val chars = CharArray(digits.size) { index -> ('0'.code + digits[index]).toChar() }
        return try {
            val credential = LockscreenCredential.createPin(CharBuffer.wrap(chars))
            verifyAndZeroize(credential)
        } finally {
            RamsBouncerLogic.zeroizeChars(chars)
        }
    }

    override suspend fun authenticatePassword(password: CharArray): BouncerAuthOutcome {
        return try {
            val current = _state.value
            val now = elapsedClockMs()
            if (RamsBouncerLogic.isLockedOut(current.lockoutEndElapsedMs, now)) {
                return BouncerAuthOutcome.Skipped
            }
            if (password.size < current.minPasswordLength) {
                return BouncerAuthOutcome.Skipped
            }
            val credential = LockscreenCredential.createPassword(CharBuffer.wrap(password))
            verifyAndZeroize(credential)
        } finally {
            RamsBouncerLogic.zeroizeChars(password)
        }
    }

    override suspend fun authenticatePattern(cells: List<PatternCell>): BouncerAuthOutcome {
        val current = _state.value
        val now = elapsedClockMs()
        if (RamsBouncerLogic.isLockedOut(current.lockoutEndElapsedMs, now)) {
            return BouncerAuthOutcome.Skipped
        }
        if (cells.size < current.minPatternLength) {
            return BouncerAuthOutcome.Skipped
        }
        val lockCells = cells.map { LockPatternView.Cell.of(it.y, it.x) }
        val credential = LockscreenCredential.createPattern(lockCells)
        return verifyAndZeroize(credential)
    }

    private suspend fun verifyAndZeroize(credential: LockscreenCredential): BouncerAuthOutcome {
        val userId = userIdProvider()
        val response = try {
            withContext(backgroundDispatcher) {
                lockBackend.checkCredential(credential, userId)
            }
        } finally {
            credential.zeroize()
        }

        return if (response.isMatched) {
            withContext(backgroundDispatcher) {
                lockBackend.reportSuccessfulPasswordAttempt(userId)
            }
            val strongAuth = withContext(backgroundDispatcher) {
                lockBackend.getStrongAuthForUser(userId)
            }
            _state.update {
                it.copy(
                    lockoutEndElapsedMs = null,
                    failedAttempts = 0,
                    upcomingWipe = null,
                    strongAuthFlags = strongAuth,
                )
            }
            onUnlocked()
            BouncerAuthOutcome.Succeeded
        } else {
            val (failed, deadline, strongAuth) = withContext(backgroundDispatcher) {
                if (!response.isDuplicate) {
                    lockBackend.reportFailedPasswordAttempt(userId)
                }
                if (response.timeoutMs > 0L) {
                    lockBackend.reportPasswordLockout(response.timeoutMs, userId)
                }
                val newDeadline = lockBackend.getLockoutEndTimeMs(userId)
                Triple(
                    lockBackend.getCurrentFailedPasswordAttempts(userId),
                    newDeadline,
                    lockBackend.getStrongAuthForUser(userId),
                )
            }
            val now = elapsedClockMs()
            _state.update {
                it.copy(
                    lockoutEndElapsedMs = deadline.takeIf { d -> d > now },
                    failedAttempts = failed,
                    upcomingWipe = computeWipeWarning(userId, failed),
                    strongAuthFlags = strongAuth,
                )
            }
            BouncerAuthOutcome.Failed
        }
    }

    override suspend fun verifySimPin(
        subscriptionId: Int,
        pin: String,
    ): SimVerificationResult {
        val backend = simBackend ?: return SimVerificationResult(SimPinResultType.Failure)
        val result = withContext(backgroundDispatcher) {
            backend.supplyIccLockPin(subscriptionId, pin)
        }
        if (result.type == SimPinResultType.Success) {
            backend.reportSimUnlocked(subscriptionId)
        }
        return result
    }

    override suspend fun verifySimPuk(
        subscriptionId: Int,
        puk: String,
        newPin: String,
    ): SimVerificationResult {
        val backend = simBackend ?: return SimVerificationResult(SimPinResultType.Failure)
        val result = withContext(backgroundDispatcher) {
            backend.supplyIccLockPuk(subscriptionId, puk, newPin)
        }
        if (result.type == SimPinResultType.Success) {
            backend.reportSimUnlocked(subscriptionId)
        }
        return result
    }

    override fun onDisableEsim() {
        val subId = _state.value.simState?.subscriptionId ?: return
        simBackend?.disableEsim(subId)
    }

    override fun onEmergencyCall() = onLaunchEmergencyDialer()

    override fun onReturnToCall() = onShowInCallScreen()

    override fun onDismissToLock() = onDismiss()

    private fun readInitialState(): RamsBouncerState {
        val userId = userIdProvider()
        val now = elapsedClockMs()
        val deadline = lockBackend.getLockoutEndTimeMs(userId)
        val failed = lockBackend.getCurrentFailedPasswordAttempts(userId)
        val strongAuth = lockBackend.getStrongAuthForUser(userId)
        val patternVisible = lockBackend.isVisiblePatternEnabled(userId)
        val credType = lockBackend.getCredentialType(userId)
        return RamsBouncerState(
            authMethod = mapCredentialType(credType),
            lockoutEndElapsedMs = deadline.takeIf { it > now },
            failedAttempts = failed,
            upcomingWipe = computeWipeWarning(userId, failed),
            strongAuthFlags = strongAuth,
            isPatternVisible = patternVisible,
        )
    }

    private fun computeWipeWarning(userId: Int, failedAttempts: Int): BouncerWipeWarning? {
        val maxForWipe = lockBackend.getMaximumFailedPasswordsForWipe(userId)
        if (maxForWipe <= 0) return null
        val remaining = (maxForWipe - failedAttempts).coerceAtLeast(0)
        if (remaining >= LockPatternUtils.FAILED_ATTEMPTS_BEFORE_WIPE_GRACE) return null
        return BouncerWipeWarning(
            target = BouncerWipeTarget.WholeDevice,
            failedAttempts = failedAttempts,
            remainingAttempts = remaining,
        )
    }

    private fun mapCredentialType(type: Int): BouncerAuthMethod = when (type) {
        LockPatternUtils.CREDENTIAL_TYPE_PIN -> BouncerAuthMethod.Pin
        LockPatternUtils.CREDENTIAL_TYPE_PASSWORD -> BouncerAuthMethod.Password
        LockPatternUtils.CREDENTIAL_TYPE_PATTERN -> BouncerAuthMethod.Pattern
        else -> BouncerAuthMethod.None
    }
}
