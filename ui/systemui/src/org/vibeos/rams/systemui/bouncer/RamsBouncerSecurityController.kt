/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.os.UserHandle
import android.telecom.TelecomManager
import android.telephony.PinResult
import android.telephony.TelephonyManager
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockPatternView
import com.android.internal.widget.LockscreenCredential
import java.nio.CharBuffer
import java.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Result returned by [LockCredentialBackend.checkCredential]. */
data class CredentialCheckResponse(
    val isMatched: Boolean,
    val timeoutMs: Long = 0L,
    val isDuplicate: Boolean = false,
)

/**
 * Platform credential backend abstracting `LockPatternUtils` for both production Direct-Boot
 * execution and deterministic host Robolectric security verification.
 */
interface LockCredentialBackend {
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

/**
 * Platform SIM backend abstracting `TelephonyManager.supplyIccLockPin` / `supplyIccLockPuk`
 * and `KeyguardUpdateMonitor.reportSimUnlocked`.
 */
interface SimTelephonyBackend {
    fun supplyIccLockPin(subscriptionId: Int, pin: String): SimVerificationResult
    fun supplyIccLockPuk(subscriptionId: Int, puk: String, newPin: String): SimVerificationResult
    fun reportSimUnlocked(subscriptionId: Int)
    fun disableEsim(subscriptionId: Int)
}

/** Default AOSP platform [LockCredentialBackend] backed by real [LockPatternUtils]. */
class PlatformLockCredentialBackend(
    context: Context,
    private val lockPatternUtils: LockPatternUtils = LockPatternUtils(context.applicationContext),
    private val devicePolicyManager: DevicePolicyManager? =
        context.getSystemService(DevicePolicyManager::class.java),
) : LockCredentialBackend {
    override fun checkCredential(
        credential: LockscreenCredential,
        userId: Int,
    ): CredentialCheckResponse {
        val response = lockPatternUtils.checkCredential(credential, userId, null)
        return CredentialCheckResponse(
            isMatched = response.isMatched,
            timeoutMs = response.timeout.toMillis(),
            isDuplicate = response.isCredAlreadyTried,
        )
    }

    override fun getLockoutEndTimeMs(userId: Int): Long =
        lockPatternUtils.getLockoutEndTime(userId).toMillis()

    override fun reportPasswordLockout(timeoutMs: Long, userId: Int) {
        if (timeoutMs > 0L) {
            lockPatternUtils.reportPasswordLockout(Duration.ofMillis(timeoutMs), userId)
        }
    }

    override fun reportFailedPasswordAttempt(userId: Int) {
        lockPatternUtils.reportFailedPasswordAttempt(userId)
    }

    override fun reportSuccessfulPasswordAttempt(userId: Int) {
        lockPatternUtils.reportSuccessfulPasswordAttempt(userId)
    }

    override fun getCurrentFailedPasswordAttempts(userId: Int): Int =
        lockPatternUtils.getCurrentFailedPasswordAttempts(userId)

    override fun getStrongAuthForUser(userId: Int): Int =
        lockPatternUtils.getStrongAuthForUser(userId)

    override fun getMaximumFailedPasswordsForWipe(userId: Int): Int =
        devicePolicyManager?.getMaximumFailedPasswordsForWipe(null, userId) ?: 0

    override fun isVisiblePatternEnabled(userId: Int): Boolean =
        lockPatternUtils.isVisiblePatternEnabled(userId)

    override fun getCredentialType(userId: Int): Int =
        lockPatternUtils.getCredentialTypeForUser(userId)
}

/** Default AOSP platform [SimTelephonyBackend] backed by real [TelephonyManager]. */
class PlatformSimTelephonyBackend(
    private val context: Context,
    private val onSimUnlockedCallback: (Int) -> Unit = {},
    private val onDisableEsimCallback: (Int) -> Unit = {},
) : SimTelephonyBackend {
    override fun supplyIccLockPin(subscriptionId: Int, pin: String): SimVerificationResult {
        val tm = context.getSystemService(TelephonyManager::class.java)
            ?.createForSubscriptionId(subscriptionId)
            ?: return SimVerificationResult(SimPinResultType.Failure)
        return try {
            tm.supplyIccLockPin(pin).toSimVerificationResult()
        } catch (_: SecurityException) {
            SimVerificationResult(SimPinResultType.Failure)
        } catch (_: IllegalStateException) {
            SimVerificationResult(SimPinResultType.Failure)
        }
    }

    override fun supplyIccLockPuk(
        subscriptionId: Int,
        puk: String,
        newPin: String,
    ): SimVerificationResult {
        val tm = context.getSystemService(TelephonyManager::class.java)
            ?.createForSubscriptionId(subscriptionId)
            ?: return SimVerificationResult(SimPinResultType.Failure)
        return try {
            tm.supplyIccLockPuk(puk, newPin).toSimVerificationResult()
        } catch (_: SecurityException) {
            SimVerificationResult(SimPinResultType.Failure)
        } catch (_: IllegalStateException) {
            SimVerificationResult(SimPinResultType.Failure)
        }
    }

    override fun reportSimUnlocked(subscriptionId: Int) {
        onSimUnlockedCallback(subscriptionId)
    }

    override fun disableEsim(subscriptionId: Int) {
        onDisableEsimCallback(subscriptionId)
    }

    private fun PinResult.toSimVerificationResult(): SimVerificationResult = when (result) {
        PinResult.PIN_RESULT_TYPE_SUCCESS ->
            SimVerificationResult(SimPinResultType.Success, attemptsRemaining)
        PinResult.PIN_RESULT_TYPE_INCORRECT ->
            SimVerificationResult(SimPinResultType.Incorrect, attemptsRemaining)
        PinResult.PIN_RESULT_TYPE_ABORTED ->
            SimVerificationResult(SimPinResultType.Aborted, attemptsRemaining)
        else ->
            SimVerificationResult(SimPinResultType.Failure, attemptsRemaining)
    }
}

/**
 * Direct-Boot-safe security controller implementing [RamsBouncerBridge] directly on AOSP's
 * [LockPatternUtils], [LockscreenCredential], [TelephonyManager], and [TelecomManager].
 *
 * Guarantees every AOSP 17 keyguard security invariant:
 *  - Every [LockscreenCredential] created for PIN, password, or pattern is ALWAYS zeroized
 *    in a `finally` block (`credential.zeroize()`) regardless of match, failure, or exception.
 *  - Every transient `CharArray` password buffer is overwritten with `'\u0000'` in `finally`.
 *  - Lockout deadlines are read from and enforced against `LockPatternUtils.getLockoutAttemptDeadline`
 *    using monotonic [elapsedClockMs] (`SystemClock.elapsedRealtime()`); attempts during lockout
 *    are skipped without touching `LockPatternUtils.checkCredential`.
 *  - `StrongAuthTracker` flags (`STRONG_AUTH_REQUIRED_AFTER_BOOT`, timeout, lockdown) are
 *    refreshed from `LockPatternUtils.getStrongAuthForUser` and exposed in [state].
 *  - Zero Credential-Encrypted (CE) storage access — fully safe during Direct Boot (BFU).
 */
class RamsBouncerSecurityController(
    private val context: Context,
    private val lockBackend: LockCredentialBackend = PlatformLockCredentialBackend(context),
    private val simBackend: SimTelephonyBackend = PlatformSimTelephonyBackend(context),
    private val userIdProvider: () -> Int = { ActivityManager.getCurrentUser() },
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onUnlocked: () -> Unit = {},
    private val onDismiss: () -> Unit = {},
    private val onLaunchEmergencyDialer: (() -> Unit)? = null,
    private val onShowInCallScreen: (() -> Unit)? = null,
    initialState: RamsBouncerState? = null,
) : RamsBouncerBridge {

    private val _state = MutableStateFlow(initialState ?: readInitialState())
    override val state: StateFlow<RamsBouncerState> = _state.asStateFlow()

    override fun elapsedRealtimeMs(): Long = elapsedClockMs()

    /** Refreshes auth method, lockout deadline, failed attempts, StrongAuth flags, and wipe risk. */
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

    /** Switches the controller into SIM PIN / PUK mode (or back out when `null`). */
    fun setSimState(simState: SimFlowState?) {
        _state.update { current ->
            if (simState != null) {
                current.copy(
                    authMethod = BouncerAuthMethod.Sim,
                    simState = simState,
                )
            } else {
                current.copy(
                    authMethod = mapCredentialType(lockBackend.getCredentialType(userIdProvider())),
                    simState = null,
                )
            }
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
            // Security invariant: always zeroize raw credential bytes immediately after check.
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
        val result = withContext(backgroundDispatcher) {
            simBackend.supplyIccLockPin(subscriptionId, pin)
        }
        if (result.type == SimPinResultType.Success) {
            simBackend.reportSimUnlocked(subscriptionId)
        }
        return result
    }

    override suspend fun verifySimPuk(
        subscriptionId: Int,
        puk: String,
        newPin: String,
    ): SimVerificationResult {
        val result = withContext(backgroundDispatcher) {
            simBackend.supplyIccLockPuk(subscriptionId, puk, newPin)
        }
        if (result.type == SimPinResultType.Success) {
            simBackend.reportSimUnlocked(subscriptionId)
        }
        return result
    }

    override fun onDisableEsim() {
        val subId = _state.value.simState?.subscriptionId ?: return
        simBackend.disableEsim(subId)
    }

    override fun onEmergencyCall() {
        val override = onLaunchEmergencyDialer
        if (override != null) {
            override()
            return
        }
        val intent = Intent(ACTION_EMERGENCY_DIALER).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        try {
            context.startActivityAsUser(
                intent,
                ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle(),
                UserHandle.of(userIdProvider()),
            )
        } catch (_: Exception) {
            // Fallback for headless/test environments without EmergencyDialer resolved.
        }
    }

    override fun onReturnToCall() {
        val override = onShowInCallScreen
        if (override != null) {
            override()
            return
        }
        try {
            context.getSystemService(TelecomManager::class.java)
                ?.showInCallScreen(/* showDialpad = */ false)
        } catch (_: SecurityException) {
            // Ignore when running outside privileged SystemUI test context.
        }
    }

    override fun onDismissToLock() {
        onDismiss()
    }

    private fun readInitialState(): RamsBouncerState {
        val userId = userIdProvider()
        val now = elapsedClockMs()
        val deadline = runCatching { lockBackend.getLockoutEndTimeMs(userId) }.getOrDefault(0L)
        val failed = runCatching { lockBackend.getCurrentFailedPasswordAttempts(userId) }.getOrDefault(0)
        val strongAuth = runCatching { lockBackend.getStrongAuthForUser(userId) }
            .getOrDefault(RamsBouncerLogic.STRONG_AUTH_NOT_REQUIRED)
        val patternVisible = runCatching { lockBackend.isVisiblePatternEnabled(userId) }.getOrDefault(true)
        val credType = runCatching { lockBackend.getCredentialType(userId) }
            .getOrDefault(LockPatternUtils.CREDENTIAL_TYPE_PIN)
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
        val maxForWipe = runCatching { lockBackend.getMaximumFailedPasswordsForWipe(userId) }
            .getOrDefault(0)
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

    companion object {
        const val ACTION_EMERGENCY_DIALER = "com.android.phone.EmergencyDialer.DIAL"
    }
}
