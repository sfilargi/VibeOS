/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.bouncer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockscreenCredential
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import org.vibeos.rams.systemui.statusbar.RamsStatusLineInputs

/**
 * Host Robolectric Compose, security-interactor, and Native Graphics (RNG) screenshot
 * verification for [RamsBouncer], [RamsPinBouncer], [RamsPasswordBouncer], [RamsPatternBouncer],
 * [RamsSimBouncer], and [RamsBouncerSecurityController] at exact OnePlus 15R (`macan`) geometry
 * (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsBouncerRoboTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val previewStatus = RamsStatusLineInputs(
        showTime = true,
        timeText = "20:39",
        dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
    )

    @Test
    fun pinBouncerMatchesStorybookGolden() {
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "bouncer-pin",
            expectedContent = StorybookScreens.getValue("pin"),
            actualContent = {
                MockScreen(status = "20:39") {
                    RamsPinBouncerContent(
                        enteredDigitsCount = 2,
                        displayMessage = BouncerDisplayMessage(
                            text = "Wrong PIN. 4 tries before a 30-second wait.",
                            tone = BouncerMessageTone.Alert,
                        ),
                        isInputEnabled = true,
                        canSubmit = true,
                        canDismissToLock = true,
                        actionButton = BouncerActionButtonState.EmergencyCall,
                        onBack = {},
                        onDigit = {},
                        onErase = {},
                        onEmergencyCall = {},
                        onReturnToCall = {},
                        onSubmit = {},
                    )
                }
            },
        )
        assertTrue(
            "Expected RamsPinBouncer to match StorybookScreens[\"pin\"], got SSIM=${result.ssim}",
            result.ssim >= 0.99,
        )

        // Verify solid Braun leaf-green Emergency call pixels (#3C7A22) and red warning pixels (#B43619).
        val bmp = screenshotRule.captureScreen("bouncer-pin-palette") {
            MockScreen(status = "20:39") {
                RamsPinBouncerContent(
                    enteredDigitsCount = 2,
                    displayMessage = BouncerDisplayMessage(
                        text = "Wrong PIN. 4 tries before a 30-second wait.",
                        tone = BouncerMessageTone.Alert,
                    ),
                    isInputEnabled = true,
                    canSubmit = true,
                    canDismissToLock = true,
                    actionButton = BouncerActionButtonState.EmergencyCall,
                    onBack = {},
                    onDigit = {},
                    onErase = {},
                    onEmergencyCall = {},
                    onReturnToCall = {},
                    onSubmit = {},
                )
            }
        }
        assertTrue(
            "Expected solid Rams.Green (#3C7A22) pixels in footer Emergency call button",
            countColorPixels(bmp, targetRgb = 0x3C7A22, yStart = 2500, yEnd = 2720) > 5000,
        )
        assertTrue(
            "Expected Rams.Red (#B43619) pixels in wrong-PIN message",
            countColorPixels(bmp, targetRgb = 0xB43619, yStart = 700, yEnd = 1100) > 50,
        )
    }

    @Test
    fun pinBouncerUnlockIdleUntilFourDigitsAndZeroizesCredential() {
        val backend = FakeLockCredentialBackend(expectedPin = "2580")
        val unlocked = AtomicBoolean(false)
        val emergencyCalled = AtomicBoolean(false)
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
            onLaunchEmergencyDialer = { emergencyCalled.set(true) },
        )

        screenshotRule.composeRule.setContent {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }

        val rule = screenshotRule.composeRule
        val unlockButton = rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON)

        // Idle until 4 digits are entered.
        unlockButton.assertIsNotEnabled()
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()

        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("8").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("3 digits entered").assertIsDisplayed()
        unlockButton.assertIsNotEnabled()

        // Wrong 4th digit -> enables Unlock, fails, clears buffer, zeroizes LockscreenCredential.
        rule.onNodeWithText("9").performClick()
        rule.waitForIdle()
        unlockButton.assertIsEnabled()
        unlockButton.performClick()
        rule.waitForIdle()

        assertFalse(unlocked.get())
        assertEquals(1, backend.checkCount.get())
        assertCredentialZeroized(backend.lastCredential)
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
        rule.onNodeWithText("Wrong PIN. 4 tries before a 30-second wait.").assertIsDisplayed()

        // Emergency call button triggers EmergencyDialer callback.
        rule.onNodeWithTag(RamsBouncerTags.EMERGENCY_BUTTON).performClick()
        rule.waitForIdle()
        assertTrue(emergencyCalled.get())

        // Correct 4-digit PIN unlocks and still zeroizes LockscreenCredential.
        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        unlockButton.assertIsEnabled()
        unlockButton.performClick()
        rule.waitForIdle()

        assertTrue(unlocked.get())
        assertEquals(2, backend.checkCount.get())
        assertCredentialZeroized(backend.lastCredential)

        // Even when checkCredential throws, credential.zeroize() MUST still run in finally.
        backend.throwOnCheck = true
        runBlocking {
            try {
                controller.authenticatePin(listOf(1, 2, 3, 4))
                fail("Expected RuntimeException from backend")
            } catch (_: RuntimeException) {
                // expected
            }
        }
        assertCredentialZeroized(backend.lastCredential)
    }

    @Test
    fun lockoutDeadlineDisablesKeypadAndCountsDownUntilExpiry() {
        val clock = AtomicLong(100_000L)
        val backend = FakeLockCredentialBackend(
            expectedPin = "2580",
            lockoutDeadlineMs = 128_500L, // 28.5 s remaining -> rounds up to 29 seconds
            failedAttempts = 5,
        )
        val unlocked = AtomicBoolean(false)
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { clock.get() },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
        )

        screenshotRule.composeRule.setContent {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Too many tries. Try again in 29 seconds.").assertIsDisplayed()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsNotEnabled()

        // Tapping digits while locked out must NOT add dots or invoke checkCredential.
        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
        assertEquals(0, backend.checkCount.get())

        // Direct controller call during lockout must also skip checkCredential.
        val skipped = runBlocking { controller.authenticatePin(listOf(2, 5, 8, 0)) }
        assertEquals(BouncerAuthOutcome.Skipped, skipped)
        assertEquals(0, backend.checkCount.get())

        // Advance clock by 10 s -> live countdown updates automatically to 19 seconds.
        clock.set(110_000L)
        rule.mainClock.advanceTimeBy(1_000L)
        rule.waitForIdle()
        rule.onNodeWithText("Too many tries. Try again in 19 seconds.").assertIsDisplayed()

        // Advance clock past framework lockout deadline -> countdown finishes & input re-enables.
        clock.set(130_000L)
        rule.mainClock.advanceTimeBy(1_000L)
        controller.refreshSecurityState()
        rule.waitForIdle()

        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("4 digits entered").assertIsDisplayed()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        assertTrue(unlocked.get())
        assertEquals(1, backend.checkCount.get())
    }

    @Test
    fun idleTimeoutClearsBufferedPinAndReturnsToLock() {
        val clock = AtomicLong(50_000L)
        val dismissed = AtomicBoolean(false)
        val backend = FakeLockCredentialBackend(expectedPin = "2580")
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { clock.get() },
            backgroundDispatcher = Dispatchers.Unconfined,
            onDismiss = { dismissed.set(true) },
        )

        screenshotRule.composeRule.setContent {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = RamsBouncerLogic.IDLE_TIMEOUT_MS,
            )
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("8").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("3 digits entered").assertIsDisplayed()
        assertFalse(dismissed.get())

        // Advance monotonic clock past 20-second idle threshold and let Compose clock tick.
        clock.addAndGet(RamsBouncerLogic.IDLE_TIMEOUT_MS + 100L)
        rule.mainClock.advanceTimeBy(1_000L)
        rule.waitForIdle()

        assertTrue("Expected 20-second idle timeout to return to Lock", dismissed.get())
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
    }

    @Test
    fun strongAuthBootFlagEnforcesPrimaryPinAndMatchesPlatformBitmasks() {
        // Verify exact bitmask parity with AOSP 17 LockPatternUtils.StrongAuthTracker.
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_NOT_REQUIRED,
            RamsBouncerLogic.STRONG_AUTH_NOT_REQUIRED,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_BOOT,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_BOOT,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_DPM_LOCK_NOW,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_DPM_LOCK_NOW,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.SOME_AUTH_REQUIRED_AFTER_USER_REQUEST,
            RamsBouncerLogic.SOME_AUTH_REQUIRED_AFTER_USER_REQUEST,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_LOCKOUT,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_LOCKOUT,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_TIMEOUT,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_TIMEOUT,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_FOR_UNATTENDED_UPDATE,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_FOR_UNATTENDED_UPDATE,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT,
            RamsBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.PRIMARY_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE,
            RamsBouncerLogic.PRIMARY_AUTH_REQUIRED_FOR_SECURE_LOCK_DEVICE,
        )

        val bootFlags = LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_BOOT
        val eval = RamsBouncerLogic.evaluateStrongAuth(bootFlags)
        assertTrue(eval.requiresPrimaryAuth)
        assertFalse(eval.isBiometricAllowed)
        assertEquals(StrongAuthReason.AfterBoot, eval.reason)

        val backend = FakeLockCredentialBackend(
            expectedPin = "2580",
            strongAuthFlags = bootFlags,
        )
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 5_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
        )

        screenshotRule.composeRule.setContent {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        screenshotRule.composeRule.onNodeWithText("PIN required after restart.").assertIsDisplayed()
    }

    @Test
    fun passwordBouncerZeroizesCharArrayAndLockscreenCredential() {
        val backend = FakeLockCredentialBackend(
            credentialType = LockPatternUtils.CREDENTIAL_TYPE_PASSWORD,
            expectedPassword = "braun-1966",
        )
        val unlocked = AtomicBoolean(false)
        val returnToCall = AtomicBoolean(false)
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
            onShowInCallScreen = { returnToCall.set(true) },
            initialState = RamsBouncerState(
                authMethod = BouncerAuthMethod.Password,
                actionButton = BouncerActionButtonState.ReturnToCall,
            ),
        )

        val bmp = screenshotRule.captureScreen("bouncer-password") {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Enter your password").assertIsDisplayed()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsNotEnabled()

        // Return to call button works when a call is active.
        rule.onNodeWithTag(RamsBouncerTags.RETURN_TO_CALL_BUTTON).performClick()
        rule.waitForIdle()
        assertTrue(returnToCall.get())

        // Type valid password and unlock.
        rule.onNodeWithContentDescription("Password").performTextInput("braun-1966")
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        assertTrue(unlocked.get())
        assertCredentialZeroized(backend.lastCredential)

        // Direct password CharArray is zeroed in place even on failure.
        val raw = "wrong-pass".toCharArray()
        val outcome = runBlocking { controller.authenticatePassword(raw) }
        assertEquals(BouncerAuthOutcome.Failed, outcome)
        assertTrue("Expected CharArray buffer to be zeroized", raw.all { it == '\u0000' })
        assertCredentialZeroized(backend.lastCredential)
    }

    @Test
    fun patternBouncerDrawsMonochromeGridInterpolatesSkippedDotAndHonoursVisibility() {
        val expectedCells = listOf(
            PatternCell(0, 0),
            PatternCell(1, 0),
            PatternCell(2, 0),
            PatternCell(2, 1),
            PatternCell(2, 2),
        )
        val backend = FakeLockCredentialBackend(
            credentialType = LockPatternUtils.CREDENTIAL_TYPE_PATTERN,
            expectedPattern = expectedCells,
            patternVisible = true,
        )
        val unlocked = AtomicBoolean(false)
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
        )

        val bmp = screenshotRule.captureScreen("bouncer-pattern") {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Draw your pattern").assertIsDisplayed()
        val grid = rule.onNodeWithTag(RamsBouncerTags.PATTERN_GRID)

        // Single-dot tap must NOT call checkCredential.
        grid.performTouchInput {
            val cell = width / 3f
            down(Offset(cell * 0.5f, cell * 0.5f))
            up()
        }
        rule.waitForIdle()
        assertEquals(0, backend.checkCount.get())

        // 3-dot pattern shows local error without consuming a LockPatternUtils attempt.
        grid.performTouchInput {
            val cell = width / 3f
            down(Offset(cell * 0.5f, cell * 0.5f))
            moveTo(Offset(cell * 1.5f, cell * 0.5f))
            moveTo(Offset(cell * 2.5f, cell * 0.5f))
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithText("Connect at least 4 dots.").assertIsDisplayed()
        assertEquals(0, backend.checkCount.get())

        // Dragging (0,0) -> (2,0) -> (2,2) interpolates (1,0) and (2,1) -> 5-dot match & zeroize.
        grid.performTouchInput {
            val cell = width / 3f
            down(Offset(cell * 0.5f, cell * 0.5f))
            moveTo(Offset(cell * 2.5f, cell * 0.5f))
            moveTo(Offset(cell * 2.5f, cell * 2.5f))
            up()
        }
        rule.waitForIdle()
        assertTrue("Expected collinear-interpolated pattern to unlock", unlocked.get())
        assertEquals(1, backend.checkCount.get())
        assertCredentialZeroized(backend.lastCredential)

        // Verify invisible-pattern mode draws fewer ink pixels (no connector lines/enlarged dots).
        val visibleShot = screenshotRule.captureScreen("bouncer-pattern-visible") {
            MockScreen(status = "20:39") {
                RamsPatternBouncerContent(
                    selectedCells = expectedCells,
                    dragPosition = null,
                    isPatternVisible = true,
                    displayMessage = null,
                    isInputEnabled = true,
                    onBack = {},
                    onEmergencyCall = {},
                    onReturnToCall = {},
                )
            }
        }
        val hiddenShot = screenshotRule.captureScreen("bouncer-pattern-hidden") {
            MockScreen(status = "20:39") {
                RamsPatternBouncerContent(
                    selectedCells = expectedCells,
                    dragPosition = null,
                    isPatternVisible = false,
                    displayMessage = null,
                    isInputEnabled = true,
                    onBack = {},
                    onEmergencyCall = {},
                    onReturnToCall = {},
                )
            }
        }
        val visibleInk = countColorPixels(visibleShot, targetRgb = 0x262626, yStart = 900, yEnd = 2100)
        val hiddenInk = countColorPixels(hiddenShot, targetRgb = 0x262626, yStart = 900, yEnd = 2100)
        assertTrue(
            "Expected visible pattern ($visibleInk ink px) to draw connectors absent in hidden mode ($hiddenInk ink px)",
            visibleInk > hiddenInk + 500,
        )
    }

    @Test
    fun simBouncerPinAndThreeStepPukTransitionsAndEsimDisable() {
        val simBackend = FakeSimTelephonyBackend(
            expectedPin = "5678",
            expectedPuk = "12345678",
            pinAttemptsRemaining = 1,
        )
        val controller = RamsBouncerSecurityController(
            context = context,
            lockBackend = FakeLockCredentialBackend(),
            simBackend = simBackend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            initialState = RamsBouncerState(
                authMethod = BouncerAuthMethod.Sim,
                simState = RamsBouncerLogic.initialSimFlowState(
                    subscriptionId = 42,
                    isPukLocked = false,
                    isLockedEsim = true,
                    carrierName = "Vibe",
                    activeModemCount = 2,
                ),
            ),
        )

        val bmp = screenshotRule.captureScreen("bouncer-sim-pin") {
            RamsBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Enter SIM PIN").assertIsDisplayed()
        rule.onNodeWithText("Vibe").assertIsDisplayed()

        // Locked eSIM secondary button triggers disableEsim(42).
        rule.onNodeWithTag(RamsBouncerTags.DISABLE_ESIM_BUTTON).performClick()
        rule.waitForIdle()
        assertEquals(42, simBackend.disabledEsimSubId)

        // Wrong SIM PIN with 1 attempt left transitions to 0 remaining -> SIM PUK stage 1.
        listOf("1", "1", "1", "1").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Enter SIM PUK").assertIsDisplayed()
        rule.onNodeWithText("SIM is locked. Enter SIM PUK to unlock.").assertIsDisplayed()

        // PUK Stage 1: enter 8-digit PUK -> New SIM PIN.
        "12345678".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New SIM PIN").assertIsDisplayed()

        // PUK Stage 2: enter new 4-digit PIN -> Confirm SIM PIN.
        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Confirm SIM PIN").assertIsDisplayed()

        // PUK Stage 3 mismatch -> returns to New SIM PIN preserving PUK.
        "9999".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New SIM PIN").assertIsDisplayed()
        rule.onNodeWithText("PINs do not match. Enter a new SIM PIN.").assertIsDisplayed()

        // Re-enter new PIN + matching confirmation -> calls supplyIccLockPuk & reportSimUnlocked(42).
        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(RamsBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()

        assertEquals("12345678", simBackend.lastPuk)
        assertEquals("4321", simBackend.lastNewPin)
        assertEquals(42, simBackend.unlockedSubId)
    }

    private fun assertCredentialZeroized(credential: LockscreenCredential?) {
        assertNotNull("Expected LockscreenCredential to have been passed to checkCredential", credential)
        try {
            credential!!.getCredential()
            fail("Security violation: LockscreenCredential was NOT zeroized after checkCredential!")
        } catch (expected: IllegalStateException) {
            assertTrue(
                "Unexpected IllegalStateException message: ${expected.message}",
                expected.message?.contains("zeroized", ignoreCase = true) == true,
            )
        }
    }

    private fun countColorPixels(
        bmp: Bitmap,
        targetRgb: Int,
        yStart: Int,
        yEnd: Int,
        tolerance: Int = 18,
    ): Int {
        val tr = (targetRgb shr 16) and 0xFF
        val tg = (targetRgb shr 8) and 0xFF
        val tb = targetRgb and 0xFF
        var hits = 0
        val y0 = yStart.coerceIn(0, bmp.height - 1)
        val y1 = yEnd.coerceIn(y0, bmp.height)
        for (y in y0 until y1) {
            for (x in 0 until bmp.width) {
                val px = bmp.getPixel(x, y)
                val dr = kotlin.math.abs(AndroidColor.red(px) - tr)
                val dg = kotlin.math.abs(AndroidColor.green(px) - tg)
                val db = kotlin.math.abs(AndroidColor.blue(px) - tb)
                if (dr <= tolerance && dg <= tolerance && db <= tolerance) {
                    hits++
                }
            }
        }
        return hits
    }

    private class FakeLockCredentialBackend(
        private val credentialType: Int = LockPatternUtils.CREDENTIAL_TYPE_PIN,
        private val expectedPin: String = "2580",
        private val expectedPassword: String = "braun-1966",
        private val expectedPattern: List<PatternCell> = emptyList(),
        private var lockoutDeadlineMs: Long = 0L,
        private var failedAttempts: Int = 0,
        private var strongAuthFlags: Int = LockPatternUtils.StrongAuthTracker.STRONG_AUTH_NOT_REQUIRED,
        private val maxAttemptsForWipe: Int = 0,
        private val patternVisible: Boolean = true,
    ) : LockCredentialBackend {
        val checkCount = AtomicInteger(0)
        var lastCredential: LockscreenCredential? = null
        var throwOnCheck = false

        override fun checkCredential(
            credential: LockscreenCredential,
            userId: Int,
        ): CredentialCheckResponse {
            checkCount.incrementAndGet()
            lastCredential = credential
            if (throwOnCheck) throw RuntimeException("Simulated Gatekeeper IPC error")
            val rawBytes = credential.getCredential()
            val matched = when (credentialType) {
                LockPatternUtils.CREDENTIAL_TYPE_PIN ->
                    rawBytes.decodeToString() == expectedPin
                LockPatternUtils.CREDENTIAL_TYPE_PASSWORD ->
                    rawBytes.decodeToString() == expectedPassword
                LockPatternUtils.CREDENTIAL_TYPE_PATTERN -> {
                    val expectedBytes = expectedPattern.map { (it.y * 3 + it.x + '1'.code).toByte() }.toByteArray()
                    rawBytes.contentEquals(expectedBytes)
                }
                else -> false
            }
            return CredentialCheckResponse(isMatched = matched, timeoutMs = 0L)
        }

        override fun getLockoutEndTimeMs(userId: Int): Long = lockoutDeadlineMs

        override fun reportPasswordLockout(timeoutMs: Long, userId: Int) {
            lockoutDeadlineMs = timeoutMs
        }

        override fun reportFailedPasswordAttempt(userId: Int) {
            failedAttempts++
        }

        override fun reportSuccessfulPasswordAttempt(userId: Int) {
            failedAttempts = 0
            lockoutDeadlineMs = 0L
            strongAuthFlags = LockPatternUtils.StrongAuthTracker.STRONG_AUTH_NOT_REQUIRED
        }

        override fun getCurrentFailedPasswordAttempts(userId: Int): Int = failedAttempts

        override fun getStrongAuthForUser(userId: Int): Int = strongAuthFlags

        override fun getMaximumFailedPasswordsForWipe(userId: Int): Int = maxAttemptsForWipe

        override fun isVisiblePatternEnabled(userId: Int): Boolean = patternVisible

        override fun getCredentialType(userId: Int): Int = credentialType
    }

    private class FakeSimTelephonyBackend(
        private val expectedPin: String,
        private val expectedPuk: String,
        private var pinAttemptsRemaining: Int = 3,
        private var pukAttemptsRemaining: Int = 10,
    ) : SimTelephonyBackend {
        var unlockedSubId: Int = -1
        var disabledEsimSubId: Int = -1
        var lastPuk: String? = null
        var lastNewPin: String? = null

        override fun supplyIccLockPin(subscriptionId: Int, pin: String): SimVerificationResult {
            return if (pin == expectedPin) {
                SimVerificationResult(SimPinResultType.Success)
            } else {
                pinAttemptsRemaining = (pinAttemptsRemaining - 1).coerceAtLeast(0)
                SimVerificationResult(SimPinResultType.Incorrect, pinAttemptsRemaining)
            }
        }

        override fun supplyIccLockPuk(
            subscriptionId: Int,
            puk: String,
            newPin: String,
        ): SimVerificationResult {
            lastPuk = puk
            lastNewPin = newPin
            return if (puk == expectedPuk) {
                SimVerificationResult(SimPinResultType.Success)
            } else {
                pukAttemptsRemaining = (pukAttemptsRemaining - 1).coerceAtLeast(0)
                SimVerificationResult(SimPinResultType.Incorrect, pukAttemptsRemaining)
            }
        }

        override fun reportSimUnlocked(subscriptionId: Int) {
            unlockedSubId = subscriptionId
        }

        override fun disableEsim(subscriptionId: Int) {
            disabledEsimSubId = subscriptionId
        }
    }
}
