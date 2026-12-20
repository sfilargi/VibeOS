/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow

/**
 * Snapshot of security & UI state pushed into [RamsBouncer] by SystemUI's
 * `AuthenticationInteractor`, `BouncerOverlayContentViewModel`, `SimBouncerInteractor`,
 * `DeviceUnlockedInteractor`, and `BouncerActionButtonInteractor` (wired in P3.7).
 *
 * Strictly Direct-Boot safe: never carries CE-only data or plaintext credentials.
 */
@Immutable
data class RamsBouncerState(
    val authMethod: BouncerAuthMethod = BouncerAuthMethod.Pin,
    /**
     * Monotonic `SystemClock.elapsedRealtime()` deadline in ms when lockout expires, or `null`
     * when no hardware/framework lockout is active. Sourced exclusively from
     * `AuthenticationInteractor.lockoutEndTime` / `LockPatternUtils.getLockoutAttemptDeadline`.
     */
    val lockoutEndElapsedMs: Long? = null,
    /** Failed attempt count from `AuthenticationInteractor.failedAuthenticationAttempts`. */
    val failedAttempts: Int = 0,
    /** Imminent DPM wipe warning from `AuthenticationInteractor.upcomingWipe`. */
    val upcomingWipe: BouncerWipeWarning? = null,
    /** StrongAuthTracker flags from `DeviceUnlockedInteractor` / `LockPatternUtils`. */
    val strongAuthFlags: Int = RamsBouncerLogic.STRONG_AUTH_NOT_REQUIRED,
    val minPinLength: Int = RamsBouncerLogic.MIN_PIN_LENGTH,
    val minPasswordLength: Int = RamsBouncerLogic.MIN_PASSWORD_LENGTH,
    val minPatternLength: Int = RamsBouncerLogic.MIN_PATTERN_LENGTH,
    val isAutoConfirmEnabled: Boolean = false,
    val hintedPinLength: Int? = null,
    val isPinEnhancedPrivacyEnabled: Boolean = false,
    val isPatternVisible: Boolean = true,
    val actionButton: BouncerActionButtonState = BouncerActionButtonState.EmergencyCall,
    val simState: SimFlowState? = null,
    val canDismissToLock: Boolean = true,
    /** Optional externally supplied error/prompt (e.g. `SimBouncerInteractor.errorDialogMessage`). */
    val externalMessage: String? = null,
)

/**
 * Clean SystemUI interactor contract decoupling `RamsSystemUILib` from `SystemUI-core`
 * (avoiding a circular Soong dependency while preserving 100% AOSP 17 security parity).
 *
 * In P3.7 (`0021-systemui-rams-surfaces.patch`), `BouncerOverlay` binds this interface
 * directly to:
 *  - `AuthenticationInteractor` (authenticate, lockoutEndTime, failedAuthenticationAttempts,
 *    upcomingWipe, isPatternVisible, isAutoConfirmEnabled, hintedPinLength)
 *  - `BouncerOverlayContentViewModel` / `BouncerInteractor` (onDown, onFalseUserInput, dismiss)
 *  - `SimBouncerInteractor` (verifySim, resetSimPukUserInput, disableEsim, reportSimUnlocked)
 *  - `DeviceUnlockedInteractor` (StrongAuthTracker / DeviceEntryRestrictionReason)
 *  - `BouncerActionButtonInteractor` (EmergencyDialer.DIAL / TelecomManager.showInCallScreen)
 */
interface RamsBouncerBridge {
    val state: StateFlow<RamsBouncerState>

    /** Monotonic clock used for lockout countdown and 20-second idle timeout. */
    fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    /**
     * Authenticates a numeric PIN via `AuthenticationInteractor.authenticate(digits, tryAutoConfirm)`
     * which checks `LockPatternUtils.checkCredential()` off-thread and calls `credential.zeroize()`.
     */
    suspend fun authenticatePin(
        digits: List<Int>,
        tryAutoConfirm: Boolean = false,
    ): BouncerAuthOutcome

    /**
     * Authenticates an alphanumeric password. Implementations MUST zeroize [password] in a
     * `finally` block (in addition to `LockscreenCredential.zeroize()`).
     */
    suspend fun authenticatePassword(password: CharArray): BouncerAuthOutcome

    /** Authenticates a 3 × 3 lock pattern (`x = col`, `y = row`). */
    suspend fun authenticatePattern(cells: List<PatternCell>): BouncerAuthOutcome

    /**
     * Verifies a 4–8 digit SIM PIN (`TelephonyManager.supplyIccLockPin`) and reports unlock to
     * `KeyguardUpdateMonitor.reportSimUnlocked(subId)` on success.
     */
    suspend fun verifySimPin(subscriptionId: Int, pin: String): SimVerificationResult

    /**
     * Verifies a SIM PUK + new SIM PIN (`TelephonyManager.supplyIccLockPuk`), clears PUK buffers,
     * and reports unlock to `KeyguardUpdateMonitor.reportSimUnlocked(subId)` on success.
     */
    suspend fun verifySimPuk(
        subscriptionId: Int,
        puk: String,
        newPin: String,
    ): SimVerificationResult

    /** Disables a locked eSIM via `SimBouncerInteractor.disableEsim()`. */
    fun onDisableEsim() = Unit

    /** Resets transient PUK state via `SimBouncerInteractor.resetSimPukUserInput()`. */
    fun onResetSimPukInput() = Unit

    /** Launches `com.android.phone.EmergencyDialer.DIAL` via `BouncerActionButtonInteractor`. */
    fun onEmergencyCall()

    /** Optional long-press emergency affordance hook (`BouncerActionButtonInteractor`). */
    fun onEmergencyCallLongPress() = Unit

    /** Returns to an active call via `TelecomManager.showInCallScreen(false)`. */
    fun onReturnToCall()

    /** Dismisses `Overlays.Bouncer` back to `Scenes.Lockscreen`. */
    fun onDismissToLock()

    /** Notifies SystemUI of intentional user input (resets screen-off/falsing timers). */
    fun onUserInteraction() = Unit

    /**
     * Notifies SystemUI that a pointer went down on the bouncer (`BouncerInteractor.onDown`,
     * which calls `FalsingInteractor.avoidGesture()`), so the falsing system does not classify
     * bouncer input as a lock-screen gesture. AOSP calls it on every PIN key, backspace and
     * enter press (`PinBouncerViewModel.onDigitButtonDown` / `onBackspaceButtonPressed`) and
     * on pattern drag start (`PatternBouncerViewModel.onDragStart`).
     */
    fun onPointerDown() = Unit

    /** Notifies SystemUI of erroneous/false single-dot pattern tap (`BouncerInteractor.onFalseUserInput`). */
    fun onFalseInput() = Unit

    /** Called when the bouncer UI leaves composition (`BouncerOverlayContentViewModel.onUiDestroyed`). */
    fun onUiDestroyed() = Unit
}
