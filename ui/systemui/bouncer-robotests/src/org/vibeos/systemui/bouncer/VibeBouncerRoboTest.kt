/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.systemui.bouncer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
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
import org.vibeos.screenshot.VibeScreenshotRule
import org.vibeos.systemui.statusbar.VibeStatusLineInputs

/**
 * Host Robolectric Compose, security-interactor, and Native Graphics (RNG) verification for
 * VibeOS v5 [VibeBouncer], [VibePinBouncer] (mockup `Pin`), [VibePasswordBouncer],
 * [VibePatternBouncer], and [VibeSimBouncer].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeBouncerRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val previewStatus = VibeStatusLineInputs(
        showTime = true,
        timeText = "20:39",
        dateCandidates = listOf("Sun 13 Dec", "13 Dec", "13"),
    )

    @Test
    fun pinBouncerRendersV5BlackCanvasCreamKeypadAndEmergencyGroove() {
        val bmp = screenshotRule.captureScreen("bouncer-v5-pin") {
            VibeBouncerFrame(
                statusInputs = previewStatus,
                showStatusLine = false,
            ) {
                VibePinBouncerContent(
                    enteredDigitsCount = 2,
                    displayMessage = BouncerDisplayMessage(
                        text = "Wrong PIN. 4 tries before a 30-second wait.",
                        tone = BouncerMessageTone.Alert,
                    ),
                    isInputEnabled = true,
                    canSubmit = false,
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
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        assertEquals("v5 bouncer canvas must be pure black", AndroidColor.BLACK, bmp.getPixel(10, 10))
        // Orange alert message pixels (#F26B1F) above PIN dots.
        assertTrue(
            "Expected VibeOS v5 orange (#F26B1F) pixels in wrong-PIN message",
            countColorPixels(bmp, targetRgb = 0xF26B1F, yStart = 550, yEnd = 700, tolerance = 35) > 30,
        )
        // Cream emergency knob pixels (#F4ECDB) at bottom left.
        assertTrue(
            "Expected VibeOS v5 cream (#F4ECDB) pixels in emergency groove",
            countColorPixels(bmp, targetRgb = 0xF4ECDB, yStart = 2350, yEnd = 2700, tolerance = 25) > 5000,
        )
    }

    /**
     * Owner 2026-12-22: "numpad, on the left of 0 backspace, on the right of 0 'ok'/'enter'/'=>'
     * ... top left the 'back' button"; the emergency swipe track stays.
     */
    @Test
    fun pinBouncerBottomRowIsBackspaceZeroEnterWithBackTopLeft() {
        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeBouncerFrame(statusInputs = previewStatus, showStatusLine = false) {
                VibePinBouncerContent(
                    enteredDigitsCount = 0,
                    displayMessage = null,
                    isInputEnabled = true,
                    canSubmit = false,
                    onBack = {},
                    onDigit = {},
                    onErase = {},
                    onEmergencyCall = {},
                    onReturnToCall = {},
                    onSubmit = {},
                )
            }
        }
        val backspace = rule.onNodeWithContentDescription("Backspace").getUnclippedBoundsInRoot()
        val zero = rule.onNodeWithText("0").getUnclippedBoundsInRoot()
        val enter = rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).getUnclippedBoundsInRoot()
        val back = rule.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
        val eight = rule.onNodeWithText("8").getUnclippedBoundsInRoot()

        assertTrue("Backspace left of 0", backspace.right <= zero.left)
        assertTrue("Enter right of 0", enter.left >= zero.right)
        assertEquals("Backspace, 0 and Enter share one row", zero.top, backspace.top)
        assertEquals("Backspace, 0 and Enter share one row", zero.top, enter.top)
        assertTrue("0 is under 8", zero.top > eight.bottom)
        assertTrue("Back button above the keypad", back.bottom < eight.top)
        rule.onNodeWithContentDescription("Unlock").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Reset").assertDoesNotExist()
        rule.onNodeWithContentDescription("Swipe right to make an emergency call").assertIsDisplayed()
    }

    @Test
    fun pinBouncerUnlockIdleUntilFourDigitsZeroizesCredentialAndEmergencySwipeWorks() {
        val backend = FakeLockCredentialBackend(expectedPin = "2580")
        val unlocked = AtomicBoolean(false)
        val emergencyCalled = AtomicBoolean(false)
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
            onLaunchEmergencyDialer = { emergencyCalled.set(true) },
        )

        screenshotRule.composeRule.setContent {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }

        val rule = screenshotRule.composeRule

        // Idle until 4 digits are entered: the Enter key (right of 0) is dimmed, 0 digits entered.
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsNotEnabled()
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()

        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("8").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("3 digits entered").assertIsDisplayed()
        // Each key press is reported before the key consumes it, so falsing skips it
        // (AOSP PinBouncerViewModel.onDigitButtonDown -> BouncerInteractor.onDown).
        assertEquals(3, controller.pointerDowns)
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsNotEnabled()

        // Wrong 4th digit -> Enter goes live, fails, clears buffer, zeroizes LockscreenCredential.
        rule.onNodeWithText("9").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertFalse(unlocked.get())
        assertEquals(1, backend.checkCount.get())
        assertCredentialZeroized(backend.lastCredential)
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
        rule.onNodeWithText("Wrong PIN. 4 tries before a 30-second wait.").assertIsDisplayed()

        // Swipe right on emergency call groove triggers EmergencyDialer callback.
        rule.onNodeWithContentDescription("Swipe right to make an emergency call").performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 1000f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertTrue(emergencyCalled.get())

        // Correct 4-digit PIN unlocks and zeroizes LockscreenCredential.
        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsDisplayed().performClick()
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
    fun pinBouncerAcquiresFocusAndAcceptsHardwareKeysAndEnter() {
        val backend = FakeLockCredentialBackend(expectedPin = "2580")
        val unlocked = AtomicBoolean(false)
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
        )

        screenshotRule.composeRule.setContent {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }

        val rule = screenshotRule.composeRule
        rule.waitForIdle()
        // Root automatically requests focus so `adb shell input text` + ENTER and physical
        // keyboards reach `onPreviewKeyEvent` without touching the screen first.
        val root = rule.onNodeWithTag(VibeBouncerTags.ROOT)
        root.assertIsFocused()

        fun sendKey(keyCode: Int) {
            root.performKeyPress(
                androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode)),
            )
            root.performKeyPress(
                androidx.compose.ui.input.key.KeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode)),
            )
        }

        sendKey(KeyEvent.KEYCODE_2)
        sendKey(KeyEvent.KEYCODE_5)
        sendKey(KeyEvent.KEYCODE_9)
        sendKey(KeyEvent.KEYCODE_DEL)
        sendKey(KeyEvent.KEYCODE_8)
        sendKey(KeyEvent.KEYCODE_0)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("4 digits entered").assertIsDisplayed()

        sendKey(KeyEvent.KEYCODE_ENTER)
        rule.waitForIdle()
        assertTrue("Expected hardware digit keys + ENTER to unlock PIN bouncer", unlocked.get())
        assertEquals(1, backend.checkCount.get())
        assertCredentialZeroized(backend.lastCredential)
    }

    @Test
    fun lockoutDeadlineDisablesKeypadAndCountsDownUntilExpiry() {
        val clock = AtomicLong(100_000L)
        val backend = FakeLockCredentialBackend(
            expectedPin = "2580",
            lockoutDeadlineMs = 128_500L,
            failedAttempts = 5,
        )
        val unlocked = AtomicBoolean(false)
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { clock.get() },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
        )

        screenshotRule.composeRule.setContent {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Too many tries. Try again in 29 seconds.").assertIsDisplayed()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsNotEnabled()

        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
        assertEquals(0, backend.checkCount.get())

        val skipped = runBlocking { controller.authenticatePin(listOf(2, 5, 8, 0)) }
        assertEquals(BouncerAuthOutcome.Skipped, skipped)
        assertEquals(0, backend.checkCount.get())

        clock.set(110_000L)
        rule.mainClock.advanceTimeBy(1_000L)
        rule.waitForIdle()
        rule.onNodeWithText("Too many tries. Try again in 19 seconds.").assertIsDisplayed()

        clock.set(130_000L)
        rule.mainClock.advanceTimeBy(1_000L)
        controller.refreshSecurityState()
        rule.waitForIdle()

        listOf("2", "5", "8", "0").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("4 digits entered").assertIsDisplayed()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        assertTrue(unlocked.get())
        assertEquals(1, backend.checkCount.get())
    }

    @Test
    fun idleTimeoutClearsBufferedPinAndReturnsToLock() {
        val clock = AtomicLong(50_000L)
        val dismissed = AtomicBoolean(false)
        val backend = FakeLockCredentialBackend(expectedPin = "2580")
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { clock.get() },
            backgroundDispatcher = Dispatchers.Unconfined,
            onDismiss = { dismissed.set(true) },
        )

        screenshotRule.composeRule.setContent {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = VibeBouncerLogic.IDLE_TIMEOUT_MS,
            )
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("8").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("3 digits entered").assertIsDisplayed()
        assertFalse(dismissed.get())

        clock.addAndGet(VibeBouncerLogic.IDLE_TIMEOUT_MS + 100L)
        rule.mainClock.advanceTimeBy(VibeBouncerLogic.IDLE_TIMEOUT_MS + 100L)
        rule.waitForIdle()

        assertTrue("Expected 20-second idle timeout to return to Lock", dismissed.get())
        rule.onNodeWithContentDescription("0 digits entered").assertIsDisplayed()
    }

    @Test
    fun strongAuthBootFlagEnforcesPrimaryPinAndMatchesPlatformBitmasks() {
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_NOT_REQUIRED,
            VibeBouncerLogic.STRONG_AUTH_NOT_REQUIRED,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_BOOT,
            VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_BOOT,
        )
        assertEquals(
            LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN,
            VibeBouncerLogic.STRONG_AUTH_REQUIRED_AFTER_USER_LOCKDOWN,
        )

        val bootFlags = LockPatternUtils.StrongAuthTracker.STRONG_AUTH_REQUIRED_AFTER_BOOT
        val eval = VibeBouncerLogic.evaluateStrongAuth(bootFlags)
        assertTrue(eval.requiresPrimaryAuth)
        assertFalse(eval.isBiometricAllowed)
        assertEquals(StrongAuthReason.AfterBoot, eval.reason)

        val backend = FakeLockCredentialBackend(
            expectedPin = "2580",
            strongAuthFlags = bootFlags,
        )
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 5_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
        )

        screenshotRule.composeRule.setContent {
            VibeBouncer(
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
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
            onShowInCallScreen = { returnToCall.set(true) },
            initialState = VibeBouncerState(
                authMethod = BouncerAuthMethod.Password,
                actionButton = BouncerActionButtonState.ReturnToCall,
            ),
        )

        val bmp = screenshotRule.captureScreen("bouncer-v5-password") {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        assertEquals(AndroidColor.BLACK, bmp.getPixel(10, 10))

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Enter your password").assertIsDisplayed()

        // Swipe right on Return to call groove triggers returnToCall.
        rule.onNodeWithContentDescription("Swipe right to return to call").performTouchInput {
            swipeRight(startX = centerX, endX = centerX + 1000f)
        }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertTrue(returnToCall.get())

        // Type valid password and unlock.
        rule.onNodeWithTag(VibeBouncerTags.PASSWORD_FIELD).performTextInput("braun-1966")
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        assertTrue(unlocked.get())
        assertCredentialZeroized(backend.lastCredential)

        val raw = "wrong-pass".toCharArray()
        val outcome = runBlocking { controller.authenticatePassword(raw) }
        assertEquals(BouncerAuthOutcome.Failed, outcome)
        assertTrue("Expected CharArray buffer to be zeroized", raw.all { it == '\u0000' })
        assertCredentialZeroized(backend.lastCredential)
    }

    @Test
    fun patternBouncerDrawsV5GridInterpolatesSkippedDotAndHonoursVisibility() {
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
        val controller = TestBouncerBridge(
            lockBackend = backend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            onUnlocked = { unlocked.set(true) },
        )

        val bmp = screenshotRule.captureScreen("bouncer-v5-pattern") {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        assertEquals(AndroidColor.BLACK, bmp.getPixel(10, 10))

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Draw your pattern").assertIsDisplayed()
        val grid = rule.onNodeWithTag(VibeBouncerTags.PATTERN_GRID)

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

        // Dragging (0,0) -> (2,0) -> (2,2) interpolates (1,0) and (2,1) -> unlocks.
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

        // Verify invisible-pattern mode draws fewer cream pixels (no connector lines/rings).
        val visibleShot = screenshotRule.captureScreen("bouncer-v5-pattern-visible") {
            VibeBouncerFrame(statusInputs = previewStatus, showStatusLine = false) {
                VibePatternBouncerContent(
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
        val hiddenShot = screenshotRule.captureScreen("bouncer-v5-pattern-hidden") {
            VibeBouncerFrame(statusInputs = previewStatus, showStatusLine = false) {
                VibePatternBouncerContent(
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
        val visibleCream = countColorPixels(visibleShot, targetRgb = 0xF4ECDB, yStart = 950, yEnd = 2050, tolerance = 25)
        val hiddenCream = countColorPixels(hiddenShot, targetRgb = 0xF4ECDB, yStart = 950, yEnd = 2050, tolerance = 25)
        assertTrue(
            "Expected visible pattern ($visibleCream cream px) to draw connectors absent in hidden mode ($hiddenCream cream px)",
            visibleCream > hiddenCream + 500,
        )
    }

    @Test
    fun simBouncerPinAndThreeStepPukTransitionsAndEsimDisable() {
        val simBackend = FakeSimTelephonyBackend(
            expectedPin = "5678",
            expectedPuk = "12345678",
            pinAttemptsRemaining = 1,
        )
        val controller = TestBouncerBridge(
            lockBackend = FakeLockCredentialBackend(),
            simBackend = simBackend,
            userIdProvider = { 0 },
            elapsedClockMs = { 10_000L },
            backgroundDispatcher = Dispatchers.Unconfined,
            initialState = VibeBouncerState(
                authMethod = BouncerAuthMethod.Sim,
                simState = VibeBouncerLogic.initialSimFlowState(
                    subscriptionId = 42,
                    isPukLocked = false,
                    isLockedEsim = true,
                    carrierName = "Vibe",
                    activeModemCount = 2,
                ),
            ),
        )

        val bmp = screenshotRule.captureScreen("bouncer-v5-sim-pin") {
            VibeBouncer(
                bridge = controller,
                statusInputs = previewStatus,
                idleTimeoutMs = 0L,
            )
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
        assertEquals(AndroidColor.BLACK, bmp.getPixel(10, 10))

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Enter SIM PIN").assertIsDisplayed()
        rule.onNodeWithText("Vibe").assertIsDisplayed()

        rule.onNodeWithTag(VibeBouncerTags.DISABLE_ESIM_BUTTON).performClick()
        rule.waitForIdle()
        assertEquals(42, simBackend.disabledEsimSubId)

        listOf("1", "1", "1", "1").forEach { rule.onNodeWithText(it).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onNodeWithText("Enter SIM PUK").assertIsDisplayed()
        rule.onNodeWithText("SIM is locked. Enter SIM PUK to unlock.").assertIsDisplayed()

        "12345678".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New SIM PIN").assertIsDisplayed()

        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Confirm SIM PIN").assertIsDisplayed()

        "9999".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New SIM PIN").assertIsDisplayed()
        rule.onNodeWithText("PINs do not match. Enter a new SIM PIN.").assertIsDisplayed()

        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).performClick()
        rule.waitForIdle()
        "4321".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(VibeBouncerTags.SUBMIT_BUTTON).performClick()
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
    ) : TestLockCredentialBackend {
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
        override fun reportPasswordLockout(timeoutMs: Long, userId: Int) { lockoutDeadlineMs = timeoutMs }
        override fun reportFailedPasswordAttempt(userId: Int) { failedAttempts++ }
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
    ) : TestSimTelephonyBackend {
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

        override fun reportSimUnlocked(subscriptionId: Int) { unlockedSubId = subscriptionId }
        override fun disableEsim(subscriptionId: Int) { disabledEsimSubId = subscriptionId }
    }
}
