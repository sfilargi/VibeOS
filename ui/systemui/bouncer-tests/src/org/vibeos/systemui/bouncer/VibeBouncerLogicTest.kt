/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeBouncerLogicTest {

    @Test
    fun lockoutDeadlineDisablesInputAndCountsDownToZero() {
        val now = 100_000L
        val deadline = now + 29_200L

        assertTrue(VibeBouncerLogic.isLockedOut(deadline, now))
        assertFalse(VibeBouncerLogic.isInputEnabled(deadline, now))
        assertFalse(VibeBouncerLogic.canSubmitPin(digitCount = 6, isLockedOut = true))
        assertFalse(VibeBouncerLogic.canSubmitPassword(length = 8, isLockedOut = true))
        assertFalse(VibeBouncerLogic.canSubmitPattern(cellCount = 5, isLockedOut = true))
        assertEquals(30, VibeBouncerLogic.remainingLockoutSeconds(deadline, now))
        assertEquals(
            "Too many tries. Try again in 30 seconds.",
            VibeBouncerLogic.formatLockoutMessage(30),
        )

        // Sub-second remaining still rounds up to 1 second (singular).
        assertEquals(1, VibeBouncerLogic.remainingLockoutSeconds(deadline, deadline - 150L))
        assertEquals(
            "Too many tries. Try again in 1 second.",
            VibeBouncerLogic.formatLockoutMessage(1),
        )

        // At and after deadline, input re-enables immediately.
        assertFalse(VibeBouncerLogic.isLockedOut(deadline, deadline))
        assertEquals(0, VibeBouncerLogic.remainingLockoutSeconds(deadline, deadline))
        assertTrue(VibeBouncerLogic.isInputEnabled(deadline, deadline))
        assertTrue(VibeBouncerLogic.isInputEnabled(null, now))
    }

    @Test
    fun idleTimeoutClearsAt20Seconds() {
        val t0 = 50_000L
        assertEquals(20_000L, VibeBouncerLogic.IDLE_TIMEOUT_MS)
        assertFalse(VibeBouncerLogic.isIdleExpired(t0, t0 + 19_999L))
        assertEquals(1L, VibeBouncerLogic.remainingIdleMs(t0, t0 + 19_999L))
        assertTrue(VibeBouncerLogic.isIdleExpired(t0, t0 + 20_000L))
        assertEquals(0L, VibeBouncerLogic.remainingIdleMs(t0, t0 + 25_000L))
    }

    @Test
    fun bufferZeroizationOverwritesSensitiveContents() {
        val password = charArrayOf('s', 'e', 'c', 'r', 'e', 't')
        VibeBouncerLogic.zeroizeChars(password)
        assertTrue(password.all { it == '\u0000' })

        val digits = mutableListOf(2, 5, 8, 0)
        VibeBouncerLogic.zeroizeDigits(digits)
        assertTrue(digits.isEmpty())
    }

    @Test
    fun strongAuthBootLockdownAndTimeoutEnforcePrimaryAuth() {
        val boot = VibeBouncerLogic.evaluateStrongAuth(VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_BOOT)
        assertTrue(boot.requiresPrimaryAuth)
        assertFalse(boot.isBiometricAllowed)
        assertEquals(StrongAuthReason.AfterBoot, boot.reason)
        assertEquals(
            "PIN required after restart.",
            VibeBouncerLogic.formatStrongAuthMessage(BouncerAuthMethod.Pin, boot.reason),
        )
        assertEquals(
            "Password required after restart.",
            VibeBouncerLogic.formatStrongAuthMessage(BouncerAuthMethod.Password, boot.reason),
        )
        assertEquals(
            "Pattern required after restart.",
            VibeBouncerLogic.formatStrongAuthMessage(BouncerAuthMethod.Pattern, boot.reason),
        )

        val lockdown = VibeBouncerLogic.evaluateStrongAuth(
            VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN,
        )
        assertTrue(lockdown.requiresPrimaryAuth)
        assertFalse(lockdown.isBiometricAllowed)
        assertEquals(StrongAuthReason.UserLockdown, lockdown.reason)

        val timeout = VibeBouncerLogic.evaluateStrongAuth(
            VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_TIMEOUT,
        )
        assertTrue(timeout.requiresPrimaryAuth)
        assertFalse(timeout.isBiometricAllowed)
        assertEquals(StrongAuthReason.AfterTimeout, timeout.reason)

        val none = VibeBouncerLogic.evaluateStrongAuth(VibeBouncerLogic.STRONG_AUTH_NOT_REQUIRED)
        assertFalse(none.requiresPrimaryAuth)
        assertTrue(none.isBiometricAllowed)
        assertEquals(StrongAuthReason.None, none.reason)
        assertNull(VibeBouncerLogic.formatStrongAuthMessage(BouncerAuthMethod.Pin, none.reason))

        // Flags in ALLOWING_BIOMETRIC must NOT block biometrics.
        val trustExpired = VibeBouncerLogic.evaluateStrongAuth(
            VibeBouncerLogic.SOME_AUTH_REQUIRED_AFTER_TRUSTAGENT_EXPIRED,
        )
        assertFalse(trustExpired.requiresPrimaryAuth)
        assertTrue(trustExpired.isBiometricAllowed)
    }

    @Test
    fun displayMessageRespectsSecuritySeverityPriority() {
        val now = 10_000L
        val wipe = BouncerWipeWarning(
            target = BouncerWipeTarget.WholeDevice,
            failedAttempts = 9,
            remainingAttempts = 1,
        )

        // 1. Lockout beats wipe warning, wrong attempts, and StrongAuth.
        val locked = VibeBouncerLogic.resolveDisplayMessage(
            method = BouncerAuthMethod.Pin,
            lockoutEndElapsedMs = now + 15_000L,
            nowElapsedMs = now,
            failedAttempts = 5,
            showFailureMessage = true,
            upcomingWipe = wipe,
            strongAuthFlags = VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_BOOT,
        )
        assertEquals(
            BouncerDisplayMessage("Too many tries. Try again in 15 seconds.", BouncerMessageTone.Alert),
            locked,
        )

        // 2. Wipe warning beats normal wrong-PIN text once lockout clears.
        val wipeMsg = VibeBouncerLogic.resolveDisplayMessage(
            method = BouncerAuthMethod.Pin,
            lockoutEndElapsedMs = null,
            nowElapsedMs = now,
            failedAttempts = 9,
            showFailureMessage = true,
            upcomingWipe = wipe,
        )
        assertEquals(
            BouncerDisplayMessage("1 try left before this phone is erased.", BouncerMessageTone.Alert),
            wipeMsg,
        )

        // 3. Wrong PIN text matches PinMockup exact phrasing.
        val wrong = VibeBouncerLogic.resolveDisplayMessage(
            method = BouncerAuthMethod.Pin,
            lockoutEndElapsedMs = null,
            nowElapsedMs = now,
            failedAttempts = 1,
            showFailureMessage = true,
        )
        assertEquals(
            BouncerDisplayMessage("Wrong PIN. 4 tries before a 30-second wait.", BouncerMessageTone.Alert),
            wrong,
        )

        // 4. StrongAuth boot prompt shows quietly when no error/lockout is active.
        val bootQuiet = VibeBouncerLogic.resolveDisplayMessage(
            method = BouncerAuthMethod.Pin,
            lockoutEndElapsedMs = null,
            nowElapsedMs = now,
            failedAttempts = 0,
            showFailureMessage = false,
            strongAuthFlags = VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_BOOT,
        )
        assertEquals(
            BouncerDisplayMessage("PIN required after restart.", BouncerMessageTone.Quiet),
            bootQuiet,
        )
    }

    @Test
    fun patternHitTestingAndCollinearInterpolationMatchAosp() {
        val grid = 300f // 100 px per cell; cell centers at 50, 150, 250.
        assertEquals(PatternCell(0, 0), VibeBouncerLogic.hitTestPatternCell(50f, 50f, grid))
        assertEquals(PatternCell(2, 1), VibeBouncerLogic.hitTestPatternCell(250f, 150f, grid))
        // Corner far from dot center misses hit radius (0.6 * 50 = 30 px).
        assertNull(VibeBouncerLogic.hitTestPatternCell(5f, 5f, grid))
        assertNull(VibeBouncerLogic.hitTestPatternCell(-1f, 50f, grid))
        assertNull(VibeBouncerLogic.hitTestPatternCell(301f, 50f, grid))

        // Horizontal skip (0,0) -> (2,0) inserts (1,0).
        var cells = listOf(PatternCell(0, 0))
        cells = VibeBouncerLogic.appendPatternCell(cells, PatternCell(2, 0))
        assertEquals(listOf(PatternCell(0, 0), PatternCell(1, 0), PatternCell(2, 0)), cells)

        // Diagonal skip (2,0) -> (0,2) inserts (1,1).
        cells = VibeBouncerLogic.appendPatternCell(cells, PatternCell(0, 2))
        assertEquals(
            listOf(
                PatternCell(0, 0),
                PatternCell(1, 0),
                PatternCell(2, 0),
                PatternCell(1, 1),
                PatternCell(0, 2),
            ),
            cells,
        )

        // Re-hitting an existing cell is a no-op.
        val unchanged = VibeBouncerLogic.appendPatternCell(cells, PatternCell(1, 1))
        assertEquals(cells, unchanged)
    }

    @Test
    fun simPinAndThreeStepPukStateMachineTransitions() {
        val initialPin = VibeBouncerLogic.initialSimFlowState(
            subscriptionId = 7,
            isPukLocked = false,
            carrierName = "Vibe",
            activeModemCount = 2,
        )
        assertEquals(SimLockStage.Pin, initialPin.stage)
        assertEquals("Enter SIM PIN", VibeBouncerLogic.simHeaderTitle(initialPin.stage))
        assertEquals("Vibe", VibeBouncerLogic.simContextLabel(initialPin))

        // Too-short SIM PIN rejected locally.
        val tooShort = VibeBouncerLogic.advanceSimFlow(initialPin, "123")
        assertTrue(tooShort is SimFlowStep.StateChanged)
        assertTrue((tooShort as SimFlowStep.StateChanged).isError)

        // Valid 4-digit SIM PIN triggers SubmitPin.
        val submitPin = VibeBouncerLogic.advanceSimFlow(initialPin, "1234")
        assertTrue(submitPin is SimFlowStep.SubmitPin)
        assertEquals("1234", (submitPin as SimFlowStep.SubmitPin).pin)

        // Incorrect with 2 tries left stays in Pin stage.
        val wrong1 = VibeBouncerLogic.applySimVerificationResult(
            submitPin.state,
            SimVerificationResult(SimPinResultType.Incorrect, attemptsRemaining = 2),
        )
        assertEquals(SimLockStage.Pin, wrong1.stage)
        assertEquals("Wrong SIM PIN. 2 tries left.", wrong1.errorMessage)

        // 0 attempts left escalates directly to SIM PUK Stage 1 (PukCode).
        val pukked = VibeBouncerLogic.applySimVerificationResult(
            submitPin.state,
            SimVerificationResult(SimPinResultType.Incorrect, attemptsRemaining = 0),
        )
        assertTrue(pukked.isPukLocked)
        assertEquals(SimLockStage.PukCode, pukked.stage)
        assertEquals("Enter SIM PUK", VibeBouncerLogic.simHeaderTitle(pukked.stage))
        assertEquals("SIM is locked. Enter SIM PUK to unlock.", pukked.errorMessage)

        // PUK Stage 1: < 8 digits rejected.
        val shortPuk = VibeBouncerLogic.advanceSimFlow(pukked, "1234567")
        assertTrue(shortPuk is SimFlowStep.StateChanged && shortPuk.isError)

        // PUK Stage 1: 8-digit PUK advances to PukNewPin.
        val step1 = VibeBouncerLogic.advanceSimFlow(pukked, "12345678") as SimFlowStep.StateChanged
        assertFalse(step1.isError)
        assertEquals(SimLockStage.PukNewPin, step1.state.stage)
        assertEquals("New SIM PIN", VibeBouncerLogic.simHeaderTitle(step1.state.stage))

        // PUK Stage 2: valid 4-digit new PIN advances to PukConfirmPin.
        val step2 = VibeBouncerLogic.advanceSimFlow(step1.state, "4321") as SimFlowStep.StateChanged
        assertFalse(step2.isError)
        assertEquals(SimLockStage.PukConfirmPin, step2.state.stage)
        assertEquals("Confirm SIM PIN", VibeBouncerLogic.simHeaderTitle(step2.state.stage))

        // PUK Stage 3 mismatch returns to PukNewPin while preserving enteredPuk.
        val mismatch = VibeBouncerLogic.advanceSimFlow(step2.state, "9999") as SimFlowStep.StateChanged
        assertTrue(mismatch.isError)
        assertEquals(SimLockStage.PukNewPin, mismatch.state.stage)
        assertEquals("12345678", mismatch.state.enteredPuk)
        assertNull(mismatch.state.enteredNewPin)
        assertEquals("PINs do not match. Enter a new SIM PIN.", mismatch.state.errorMessage)

        // Re-enter new PIN and confirm -> SubmitPuk.
        val step2b = VibeBouncerLogic.advanceSimFlow(mismatch.state, "4321") as SimFlowStep.StateChanged
        val submitPuk = VibeBouncerLogic.advanceSimFlow(step2b.state, "4321") as SimFlowStep.SubmitPuk
        assertEquals("12345678", submitPuk.puk)
        assertEquals("4321", submitPuk.newPin)

        // Wrong PUK wipes buffered PUK/PIN and returns to PukCode with remaining count.
        val wrongPuk = VibeBouncerLogic.applySimVerificationResult(
            submitPuk.state,
            SimVerificationResult(SimPinResultType.Incorrect, attemptsRemaining = 9),
        )
        assertEquals(SimLockStage.PukCode, wrongPuk.stage)
        assertNull(wrongPuk.enteredPuk)
        assertNull(wrongPuk.enteredNewPin)
        assertEquals("Wrong SIM PUK. 9 tries left.", wrongPuk.errorMessage)

        // Success clears buffered PUK/PIN and marks unlocked.
        val unlocked = VibeBouncerLogic.applySimVerificationResult(
            submitPuk.state,
            SimVerificationResult(SimPinResultType.Success),
        )
        assertTrue(unlocked.isUnlocked)
        assertNull(unlocked.enteredPuk)
        assertNull(unlocked.enteredNewPin)
        assertNull(unlocked.errorMessage)
        assertNotNull(VibeBouncerLogic.simFooterActionLabel(SimLockStage.PukConfirmPin))
    }

    @Test
    fun syncSimFlowMetadataPreservesErrorAndPukProgressOnPukRequiredBroadcast() {
        val afterThirdWrongPin = VibeBouncerLogic.applySimVerificationResult(
            VibeBouncerLogic.initialSimFlowState(subscriptionId = 2, isPukLocked = false),
            SimVerificationResult(SimPinResultType.Incorrect, attemptsRemaining = 0),
        )
        assertEquals(SimLockStage.PukCode, afterThirdWrongPin.stage)
        assertEquals("SIM is locked. Enter SIM PUK to unlock.", afterThirdWrongPin.errorMessage)

        // Telephony subsequently broadcasts SIM_STATE_PUK_REQUIRED -> baseSim has isPukLocked=true,
        // errorMessage=null. Sync must preserve the local errorMessage and stage.
        val broadcastBase = VibeBouncerLogic.initialSimFlowState(
            subscriptionId = 2,
            isPukLocked = true,
            carrierName = "Carrier",
        )
        val synced = VibeBouncerLogic.syncSimFlowMetadata(afterThirdWrongPin, broadcastBase)
        assertTrue(synced.isPukLocked)
        assertEquals(SimLockStage.PukCode, synced.stage)
        assertEquals("SIM is locked. Enter SIM PUK to unlock.", synced.errorMessage)
        assertEquals("Carrier", synced.carrierName)

        // If the user already progressed to PukNewPin, broadcast must not reset stage or enteredPuk.
        val inNewPin = (VibeBouncerLogic.advanceSimFlow(synced, "12345678") as SimFlowStep.StateChanged).state
        assertEquals(SimLockStage.PukNewPin, inNewPin.stage)
        val syncedInNewPin = VibeBouncerLogic.syncSimFlowMetadata(inNewPin, broadcastBase)
        assertEquals(SimLockStage.PukNewPin, syncedInNewPin.stage)
        assertEquals("12345678", syncedInNewPin.enteredPuk)

        // External transition while still in Pin stage promotes cleanly to PukCode.
        val pinState = VibeBouncerLogic.initialSimFlowState(subscriptionId = 2, isPukLocked = false)
        val promoted = VibeBouncerLogic.syncSimFlowMetadata(pinState, broadcastBase)
        assertTrue(promoted.isPukLocked)
        assertEquals(SimLockStage.PukCode, promoted.stage)
    }
}
