/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.content.Intent
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vibeos.screenshot.VibeScreenshotRule
import java.io.File
import java.util.concurrent.Executor
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Robolectric behavior, safety, intent-resolution, failure-handling, and RNG screenshot tests
 * for all native VibeOS v5 Screen lock and Fingerprint pages (`v36-native-security`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class NativeSecuritySettingsRoboTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

    private class FakeSecurityBridge : SecurityPlatformBridge {
        var lockKind: SecuritySettingsLogic.ScreenLockKind = SecuritySettingsLogic.ScreenLockKind.PIN
        var storedSecret: String? = "2580"
        var storedPattern: List<Int>? = null
        var lockScreenDisabled: Boolean = false
        var adminComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE
        var adminCredType: Int = SecuritySettingsLogic.CREDENTIAL_TYPE_NONE
        var credentialsDisabled: Boolean = false
        var lockoutRemainingMs: Long = 0L
        var failedAttempts: Int = 0
        var nextVerifyTimeoutMs: Long = 0L

        var visiblePattern: Boolean = true
        var pinEnhancedPrivacy: Boolean = false
        var autoPinConfirm: Boolean = false
        var powerButtonLocks: Boolean = true
        var lockAfterMs: Int = 0

        var hasFingerprintHw: Boolean = true
        var fpAdminDisabled: Boolean = false
        var sensorInfo = FingerprintSensorInfoUi(
            sensorId = 1,
            isUdfps = true,
            isUltrasonic = true,
            centerXPx = 636,
            centerYPx = 2089,
            radiusPx = 98,
            scaleFactor = 1f,
            naturalWidthPx = 1272,
            naturalHeightPx = 2800,
            maxTemplates = 5,
            supportsScreenOffUdfps = true,
        )
        val fingerprints = mutableListOf(
            SecurityPlatformBridge.FingerprintRecord(1, 0, 100L, "Right thumb"),
            SecurityPlatformBridge.FingerprintRecord(2, 0, 100L, "Left thumb"),
        )
        var fpKeyguardOn: Boolean = true
        var fpAppOn: Boolean = true
        var screenOffUdfpsOn: Boolean = true

        // Observability counters & injectable failures
        var setLockCallCount = 0
        var verifyCallCount = 0
        var lastGkHandle: Long = 1000L
        val activeGkHandles = mutableSetOf<Long>()
        val revokedChallenges = mutableListOf<Long>()
        var lastEnrollListener: SecurityPlatformBridge.EnrollListener? = null
        var lastEnrollCanceled = false
        var enrollStartCount = 0

        var throwOnSetLock: Throwable? = null
        var throwOnRename: Throwable? = null
        var throwOnTogglePowerLock: Throwable? = null
        var throwOnToggleScreenOffUdfps: Throwable? = null

        override fun myUserId(): Int = 0
        override fun isSecure(userId: Int): Boolean = lockKind.isSecure
        override fun isLockScreenDisabled(userId: Int): Boolean = lockScreenDisabled
        override fun getStoredPasswordQuality(userId: Int): Int = lockKind.defaultQuality

        override fun getAdminPolicyInfo(
            userId: Int,
            appRequestedMinComplexity: Int,
            devicePasswordRequirementOnly: Boolean,
        ): SecurityPlatformBridge.AdminPolicyInfo {
            val sanitized = SecuritySettingsLogic.sanitizeComplexityLevel(appRequestedMinComplexity)
            val agg = maxOf(sanitized, adminComplexity)
            val restricted = adminCredType != SecuritySettingsLogic.CREDENTIAL_TYPE_NONE ||
                (agg > sanitized && agg > SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE)
            return SecurityPlatformBridge.AdminPolicyInfo(
                credentialsDisabledForUser = credentialsDisabled,
                adminCredType = adminCredType,
                aggregatedComplexity = agg,
                isRestrictedByAdmin = restricted,
                isManagedProfile = false,
                hasSecureLockScreen = true,
            )
        }

        override fun getLockoutRemainingMs(userId: Int): Long = lockoutRemainingMs
        override fun getCurrentFailedPasswordAttempts(userId: Int): Int = failedAttempts

        override fun verifyCredential(
            credential: SecurityPlatformBridge.CredentialInput,
            userId: Int,
            requestGatekeeperPasswordHandle: Boolean,
        ): SecurityPlatformBridge.VerifyResult {
            verifyCallCount++
            val matched = when (lockKind) {
                SecuritySettingsLogic.ScreenLockKind.PIN,
                SecuritySettingsLogic.ScreenLockKind.PASSWORD ->
                    credential.kind == lockKind &&
                        credential.secretChars?.concatToString() == storedSecret
                SecuritySettingsLogic.ScreenLockKind.PATTERN ->
                    credential.kind == SecuritySettingsLogic.ScreenLockKind.PATTERN &&
                        credential.patternCells == storedPattern
                else -> true
            }
            return if (matched) {
                val handle = if (requestGatekeeperPasswordHandle) {
                    val h = ++lastGkHandle
                    activeGkHandles += h
                    h
                } else {
                    null
                }
                SecurityPlatformBridge.VerifyResult(matched = true, gatekeeperPasswordHandle = handle)
            } else {
                if (nextVerifyTimeoutMs > 0L) {
                    lockoutRemainingMs = nextVerifyTimeoutMs
                }
                SecurityPlatformBridge.VerifyResult(matched = false, timeoutMs = nextVerifyTimeoutMs)
            }
        }

        override fun reportSuccessfulAttempt(userId: Int) {
            failedAttempts = 0
            lockoutRemainingMs = 0L
        }

        override fun reportFailedAttempt(userId: Int) {
            failedAttempts++
        }

        override fun validateNewSecret(
            candidate: SecurityPlatformBridge.CredentialInput,
            currentCredential: SecurityPlatformBridge.CredentialInput?,
            userId: Int,
            appRequestedMinComplexity: Int,
            devicePasswordRequirementOnly: Boolean,
        ): List<SecuritySettingsLogic.ValidationIssue> {
            val isAlpha = candidate.kind == SecuritySettingsLogic.ScreenLockKind.PASSWORD
            val spec = SecuritySettingsLogic.PasswordRequirementSpec(
                adminCredType = adminCredType,
                minComplexity = maxOf(
                    SecuritySettingsLogic.sanitizeComplexityLevel(appRequestedMinComplexity),
                    adminComplexity,
                ),
            )
            return SecuritySettingsLogic.validatePinOrPasswordPure(
                input = candidate.secretChars?.concatToString().orEmpty(),
                isAlphaMode = isAlpha,
                spec = spec,
            )
        }

        override fun setLockCredential(
            newCredential: SecurityPlatformBridge.CredentialInput,
            currentCredential: SecurityPlatformBridge.CredentialInput?,
            disableLockScreenWhenNone: Boolean,
            autoPinConfirm: Boolean?,
            requestGatekeeperPasswordHandle: Boolean,
            userId: Int,
        ): Pair<SettingsActionResult, Long?> {
            setLockCallCount++
            throwOnSetLock?.let {
                return Pair(SettingsActionResult.failed("Couldn’t save screen lock", it), null)
            }
            // Enforce real LockSettingsService rule: current credential must match when secure.
            if (lockKind.isSecure) {
                val ok = when (lockKind) {
                    SecuritySettingsLogic.ScreenLockKind.PIN,
                    SecuritySettingsLogic.ScreenLockKind.PASSWORD ->
                        currentCredential?.secretChars?.concatToString() == storedSecret
                    SecuritySettingsLogic.ScreenLockKind.PATTERN ->
                        currentCredential?.patternCells == storedPattern
                    else -> false
                }
                if (!ok) {
                    return Pair(
                        SettingsActionResult.failed("Couldn’t save screen lock", detail = "current credential mismatch"),
                        null,
                    )
                }
            }
            if (autoPinConfirm != null && newCredential.kind == SecuritySettingsLogic.ScreenLockKind.PIN) {
                this.autoPinConfirm = autoPinConfirm
            }
            lockKind = newCredential.kind
            if (!newCredential.kind.isSecure) {
                storedSecret = null
                storedPattern = null
                lockScreenDisabled = disableLockScreenWhenNone
                fingerprints.clear()
                return Pair(SettingsActionResult.Ok, null)
            }
            lockScreenDisabled = false
            when (newCredential.kind) {
                SecuritySettingsLogic.ScreenLockKind.PIN,
                SecuritySettingsLogic.ScreenLockKind.PASSWORD -> {
                    storedSecret = newCredential.secretChars?.concatToString()
                    storedPattern = null
                }
                SecuritySettingsLogic.ScreenLockKind.PATTERN -> {
                    storedPattern = newCredential.patternCells?.toList()
                    storedSecret = null
                }
                else -> {}
            }
            val handle = if (requestGatekeeperPasswordHandle) {
                val h = ++lastGkHandle
                activeGkHandles += h
                h
            } else {
                null
            }
            return Pair(SettingsActionResult.Ok, handle)
        }

        override fun removeGatekeeperPasswordHandle(handle: Long) {
            activeGkHandles.remove(handle)
        }

        override fun isVisiblePatternEnabled(userId: Int): Boolean = visiblePattern
        override fun setVisiblePatternEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            visiblePattern = enabled
            return SettingsActionResult.Ok
        }

        override fun isPinEnhancedPrivacyEnabled(userId: Int): Boolean = pinEnhancedPrivacy
        override fun setPinEnhancedPrivacyEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            pinEnhancedPrivacy = enabled
            return SettingsActionResult.Ok
        }

        override fun isAutoPinConfirmEnabled(userId: Int): Boolean = autoPinConfirm
        override fun setAutoPinConfirmEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            autoPinConfirm = enabled
            return SettingsActionResult.Ok
        }

        override fun getPowerButtonInstantlyLocks(userId: Int): Boolean = powerButtonLocks
        override fun setPowerButtonInstantlyLocks(enabled: Boolean, userId: Int): SettingsActionResult {
            throwOnTogglePowerLock?.let {
                return SettingsActionResult.failed("Couldn’t update power button lock", it)
            }
            powerButtonLocks = enabled
            return SettingsActionResult.Ok
        }

        override fun getLockAfterTimeoutMs(userId: Int): Int = lockAfterMs
        override fun setLockAfterTimeoutMs(timeoutMs: Int, userId: Int): SettingsActionResult {
            lockAfterMs = timeoutMs
            return SettingsActionResult.Ok
        }

        override fun hasFingerprintHardware(): Boolean = hasFingerprintHw
        override fun getFingerprintSensorInfo(): FingerprintSensorInfoUi = sensorInfo
        override fun isFingerprintDisabledByAdmin(userId: Int): Boolean = fpAdminDisabled
        override fun getEnrolledFingerprints(userId: Int): List<SecurityPlatformBridge.FingerprintRecord> =
            fingerprints.toList()

        override fun generateChallengeAndRequestHat(
            userId: Int,
            gkPwHandle: Long,
            onResult: (challenge: Long?, hat: ByteArray?, error: String?) -> Unit,
        ) {
            if (gkPwHandle !in activeGkHandles) {
                onResult(null, null, "Invalid Gatekeeper handle")
                return
            }
            activeGkHandles.remove(gkPwHandle)
            onResult(4242L, ByteArray(69) { 7 }, null)
        }

        override fun revokeChallenge(userId: Int, challenge: Long) {
            revokedChallenges += challenge
        }

        override fun startFingerprintEnrollment(
            hat: ByteArray,
            userId: Int,
            listener: SecurityPlatformBridge.EnrollListener,
        ): SecurityPlatformBridge.EnrollHandle {
            enrollStartCount++
            lastEnrollCanceled = false
            lastEnrollListener = listener
            return object : SecurityPlatformBridge.EnrollHandle {
                override fun cancel() {
                    lastEnrollCanceled = true
                }
            }
        }

        override fun renameFingerprint(biometricId: Int, userId: Int, newName: String): SettingsActionResult {
            throwOnRename?.let { return SettingsActionResult.failed("Couldn’t rename fingerprint", it) }
            val idx = fingerprints.indexOfFirst { it.biometricId == biometricId }
            if (idx < 0) return SettingsActionResult.failed("Couldn’t rename fingerprint", detail = "not found")
            fingerprints[idx] = fingerprints[idx].copy(name = newName.trim())
            return SettingsActionResult.Ok
        }

        override fun removeFingerprint(
            record: SecurityPlatformBridge.FingerprintRecord,
            userId: Int,
            onResult: (SettingsActionResult) -> Unit,
        ) {
            fingerprints.removeAll { it.biometricId == record.biometricId }
            onResult(SettingsActionResult.Ok)
        }

        override fun isFingerprintKeyguardEnabled(userId: Int): Boolean = fpKeyguardOn
        override fun setFingerprintKeyguardEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            fpKeyguardOn = enabled
            return SettingsActionResult.Ok
        }

        override fun isFingerprintAppEnabled(userId: Int): Boolean = fpAppOn
        override fun setFingerprintAppEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            fpAppOn = enabled
            return SettingsActionResult.Ok
        }

        override fun isScreenOffUdfpsEnabled(userId: Int): Boolean = screenOffUdfpsOn
        override fun setScreenOffUdfpsEnabled(enabled: Boolean, userId: Int): SettingsActionResult {
            throwOnToggleScreenOffUdfps?.let {
                return SettingsActionResult.failed("Couldn’t update screen-off fingerprint unlock", it)
            }
            screenOffUdfpsOn = enabled
            return SettingsActionResult.Ok
        }
    }

    private fun directRepo(bridge: FakeSecurityBridge): SecurityBackendRepository =
        SecurityBackendRepository(
            bridge = bridge,
            workerExecutor = Executor { it.run() },
            mainExecutor = Executor { it.run() },
        )

    private fun setThemedContent(content: @Composable () -> Unit) {
        screenshotRule.composeRule.setContent {
            VibeTheme { content() }
        }
    }

    @Test
    fun wrongCurrentCredentialRefusesChangeAndSurfacesLockout() {
        val bridge = FakeSecurityBridge()
        bridge.nextVerifyTimeoutMs = 30_000L
        val repo = directRepo(bridge)

        // Attempt to clear or save credential BEFORE verifying current credential -> refused!
        var clearRes: SettingsActionResult? = null
        repo.clearScreenLock(disableLockScreen = true) { clearRes = it }
        assertFalse(clearRes!!.isOk)
        assertEquals(0, bridge.setLockCallCount)
        assertEquals("2580", bridge.storedSecret)

        var saveRes: SettingsActionResult? = null
        repo.saveNewCredential(
            SecurityPlatformBridge.CredentialInput(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                secretChars = "9191".toCharArray(),
            ),
        ) { saveRes = it }
        assertFalse(saveRes!!.isOk)
        assertEquals(0, bridge.setLockCallCount)
        assertEquals("2580", bridge.storedSecret)

        // UI confirm screen with wrong PIN shows "Wrong PIN" + lockout countdown
        var state by mutableStateOf(repo.loadConfirmCredentialState())
        setThemedContent {
            SetConfirmCredentialScreen(
                state = state,
                onSubmitPinOrPassword = { chars ->
                    repo.verifyCurrentCredential(
                        input = SecurityPlatformBridge.CredentialInput(
                            kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                            secretChars = chars,
                        ),
                        requestGatekeeperPasswordHandle = false,
                    ) { result ->
                        chars.fill('\u0000')
                        if (!result.matched) {
                            state = state.copy(
                                errorMessage = "Wrong PIN",
                                lockoutRemainingMs = result.timeoutMs,
                            )
                        }
                    }
                },
            )
        }

        val rule = screenshotRule.composeRule
        // The shared PIN pad (no text field): tap the keys, then Enter ("Next").
        rule.tapPin("0000")
        rule.onNodeWithContentDescription("Next").performClick()
        rule.waitForIdle()

        assertFalse(repo.hasVerifiedSession())
        assertEquals(1, bridge.failedAttempts)
        assertEquals("2580", bridge.storedSecret)
        rule.onNodeWithText("Try again in 30 seconds").assertIsDisplayed()
        rule.onNodeWithContentDescription("Next").assertIsNotEnabled()
    }

    @Test
    fun pinComplexityRejectionConfirmMismatchAndCancelPreserveOldCredential() {
        val bridge = FakeSecurityBridge()
        bridge.adminComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_MEDIUM
        val repo = directRepo(bridge)

        // Verify current PIN first
        var verified = false
        repo.verifyCurrentCredential(
            SecurityPlatformBridge.CredentialInput(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                secretChars = "2580".toCharArray(),
            ),
            requestGatekeeperPasswordHandle = false,
        ) { verified = it.matched }
        assertTrue(verified)

        var draft: CharArray? = null
        var canceled = false
        var state by mutableStateOf(
            ChoosePinPasswordUiState(
                isAlphaMode = false,
                stage = ChooseSecretStage.ENTER,
                validationMessages = repo.validateNewPinOrPassword(CharArray(0), isAlphaMode = false),
            ),
        )
        setThemedContent {
            SetChoosePinPasswordScreen(
                state = state,
                onInputChanged = { chars ->
                    val errs = repo.validateNewPinOrPassword(chars, isAlphaMode = false)
                    state = state.copy(
                        validationMessages = errs,
                        isCurrentInputValid = errs.isEmpty() && chars.isNotEmpty(),
                    )
                },
                onSubmitFirst = { chars ->
                    draft = chars
                    state = state.copy(stage = ChooseSecretStage.CONFIRM, validationMessages = emptyList())
                },
                onSubmitConfirm = { chars ->
                    if (draft?.contentEquals(chars) != true) {
                        chars.fill('\u0000')
                        state = state.copy(stage = ChooseSecretStage.CONFIRM_MISMATCH)
                    } else {
                        repo.saveNewCredential(
                            SecurityPlatformBridge.CredentialInput(
                                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                                secretChars = chars,
                            ),
                        ) {}
                    }
                },
                onCancel = {
                    draft?.fill('\u0000')
                    draft = null
                    canceled = true
                },
            )
        }

        val rule = screenshotRule.composeRule
        // 1. Sequential PIN "1234" rejected under PASSWORD_COMPLEXITY_MEDIUM
        rule.tapPin("1234")
        rule.waitForIdle()
        rule.onNodeWithText("Ascending, descending, or repeated sequence of digits isn’t allowed", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithContentDescription("Next").assertIsNotEnabled()

        // 2. Backspace it all and enter valid PIN "3691" -> advance to Confirm
        repeat(4) { rule.onNodeWithContentDescription("Backspace").performClick() }
        rule.waitForIdle()
        rule.tapPin("3691")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Next").assertIsEnabled().performClick()
        rule.waitForIdle()

        // 3. Mismatch on confirm ("9999") shows "PINs don’t match" and leaves old PIN untouched
        rule.onNodeWithText("Re-enter your PIN").assertIsDisplayed()
        rule.tapPin("9999")
        rule.onNodeWithContentDescription("Confirm").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("PINs don’t match").assertIsDisplayed()
        assertEquals("2580", bridge.storedSecret)
        assertEquals(0, bridge.setLockCallCount)

        // 4. Back (top left) leaves old credential untouched
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        assertTrue(canceled)
        assertEquals("2580", bridge.storedSecret)
        assertEquals(0, bridge.setLockCallCount)
    }

    @Test
    fun patternTooShortMismatchAndSuccessfulSaveFlow() {
        val bridge = FakeSecurityBridge()
        val repo = directRepo(bridge)
        repo.verifyCurrentCredential(
            SecurityPlatformBridge.CredentialInput(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                secretChars = "2580".toCharArray(),
            ),
            requestGatekeeperPasswordHandle = false,
        ) {}

        var firstPattern: List<Int>? = null
        var drawn by mutableStateOf<List<Int>>(emptyList())
        var state by mutableStateOf(ChoosePatternUiState(stage = ChoosePatternStage.DRAW))
        setThemedContent {
            SetChoosePatternScreen(
                state = state,
                drawnCells = drawn,
                onCellsChange = { drawn = it },
                onClear = { drawn = emptyList() },
                onNextOrConfirm = {
                    if (state.stage == ChoosePatternStage.DRAW || state.stage == ChoosePatternStage.TOO_SHORT) {
                        if (!SecuritySettingsLogic.isPatternValid(drawn)) {
                            drawn = emptyList()
                            state = state.copy(stage = ChoosePatternStage.TOO_SHORT)
                        } else {
                            firstPattern = drawn.toList()
                            drawn = emptyList()
                            state = state.copy(stage = ChoosePatternStage.CONFIRM)
                        }
                    } else {
                        if (drawn != firstPattern) {
                            drawn = emptyList()
                            state = state.copy(stage = ChoosePatternStage.CONFIRM_MISMATCH)
                        } else {
                            repo.saveNewCredential(
                                SecurityPlatformBridge.CredentialInput(
                                    kind = SecuritySettingsLogic.ScreenLockKind.PATTERN,
                                    patternCells = drawn,
                                ),
                            ) {}
                        }
                    }
                },
            )
        }

        val rule = screenshotRule.composeRule
        // Only 3 dots -> Next disabled
        rule.onNodeWithContentDescription("Pattern dot 1").performClick()
        rule.onNodeWithContentDescription("Pattern dot 2").performClick()
        rule.onNodeWithContentDescription("Pattern dot 3").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Next").assertIsNotEnabled()

        // 4th dot enables Next -> Confirm stage
        rule.onNodeWithContentDescription("Pattern dot 6").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Next").assertIsEnabled().performClick()
        rule.waitForIdle()

        // Wrong confirmation pattern -> mismatch error, old PIN untouched
        rule.onNodeWithContentDescription("Pattern dot 1").performClick()
        rule.onNodeWithContentDescription("Pattern dot 4").performClick()
        rule.onNodeWithContentDescription("Pattern dot 7").performClick()
        rule.onNodeWithContentDescription("Pattern dot 8").performClick()
        rule.onNodeWithText("Confirm").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Try again — patterns don’t match").assertIsDisplayed()
        assertEquals(SecuritySettingsLogic.ScreenLockKind.PIN, bridge.lockKind)

        // Matching confirmation pattern -> saves Pattern
        rule.onNodeWithContentDescription("Pattern dot 1").performClick()
        rule.onNodeWithContentDescription("Pattern dot 2").performClick()
        rule.onNodeWithContentDescription("Pattern dot 3").performClick()
        rule.onNodeWithContentDescription("Pattern dot 6").performClick()
        rule.onNodeWithText("Confirm").performClick()
        rule.waitForIdle()
        assertEquals(SecuritySettingsLogic.ScreenLockKind.PATTERN, bridge.lockKind)
        assertEquals(listOf(0, 1, 2, 5), bridge.storedPattern)
    }

    @Test
    fun removeScreenLockShowsFingerprintWarningAndCancelPreservesLock() {
        val bridge = FakeSecurityBridge()
        val repo = directRepo(bridge)
        repo.verifyCurrentCredential(
            SecurityPlatformBridge.CredentialInput(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                secretChars = "2580".toCharArray(),
            ),
            requestGatekeeperPasswordHandle = false,
        ) {}

        var state by mutableStateOf(repo.loadScreenLockPickerState())
        var errorBanner by mutableStateOf<String?>(null)
        setThemedContent {
            SettingsActionErrorHost(errorMessage = errorBanner, onDismiss = { errorBanner = null }) {
                SetScreenLockScreen(
                    state = state,
                    onConfirmRemoveLock = { disable ->
                        repo.clearScreenLock(disableLockScreen = disable) { res ->
                            errorBanner = (res as? SettingsActionResult.Failed)?.message
                            state = repo.loadScreenLockPickerState()
                        }
                    },
                    onTogglePowerButtonLocks = { on ->
                        val res = repo.setPowerButtonInstantlyLocks(on)
                        errorBanner = (res as? SettingsActionResult.Failed)?.message
                        state = repo.loadScreenLockPickerState()
                    },
                )
            }
        }

        val rule = screenshotRule.composeRule
        // Tapping None shows confirmation sheet mentioning Fingerprint Unlock
        rule.onNodeWithText("None").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Remove screen lock?").assertIsDisplayed()

        // Cancel preserves old PIN and enrolled fingerprints
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertEquals(SecuritySettingsLogic.ScreenLockKind.PIN, bridge.lockKind)
        assertEquals(2, bridge.fingerprints.size)

        // Backend failure on toggle shows real error and preserves real state
        bridge.throwOnTogglePowerLock = SecurityException("admin blocked")
        rule.onNodeWithContentDescription("Power button instantly locks").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Couldn’t update power button lock: admin blocked").assertIsDisplayed()
        assertTrue(bridge.powerButtonLocks)
        bridge.throwOnTogglePowerLock = null

        // Confirm Delete removes screen lock cleanly
        rule.onNodeWithText("None").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        assertEquals(SecuritySettingsLogic.ScreenLockKind.NONE, bridge.lockKind)
        assertTrue(bridge.lockScreenDisabled)
    }

    @Test
    fun fingerprintManagementRenameDeleteAndUdfpsEnrollmentLifecycle() {
        val bridge = FakeSecurityBridge()
        val repo = directRepo(bridge)

        // Confirm credential + request Gatekeeper handle + mint TEE challenge/HAT
        var hatRes: SettingsActionResult? = null
        repo.verifyCurrentCredential(
            SecurityPlatformBridge.CredentialInput(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                secretChars = "2580".toCharArray(),
            ),
            requestGatekeeperPasswordHandle = true,
        ) {
            repo.ensureFingerprintChallengeAndHat { hatRes = it }
        }
        assertEquals(SettingsActionResult.Ok, hatRes)
        assertTrue(repo.hasActiveFingerprintToken())

        // FingerprintSettings: rename + delete + failure banner
        var fpState by mutableStateOf(repo.loadFingerprintSettingsState())
        var errorBanner by mutableStateOf<String?>(null)
        setThemedContent {
            SettingsActionErrorHost(errorMessage = errorBanner, onDismiss = { errorBanner = null }) {
                SetFingerprintSettingsScreen(
                    state = fpState,
                    onRenameFingerprint = { id, newName ->
                        val res = repo.renameFingerprint(id, newName)
                        errorBanner = (res as? SettingsActionResult.Failed)?.message
                        fpState = repo.loadFingerprintSettingsState()
                    },
                    onDeleteFingerprint = { entry ->
                        repo.removeFingerprint(entry) { res ->
                            errorBanner = (res as? SettingsActionResult.Failed)?.message
                            fpState = repo.loadFingerprintSettingsState()
                        }
                    },
                    onToggleScreenOffUdfps = { on ->
                        val res = repo.setScreenOffUdfpsEnabled(on)
                        errorBanner = (res as? SettingsActionResult.Failed)?.message
                        fpState = repo.loadFingerprintSettingsState()
                    },
                )
            }
        }

        val rule = screenshotRule.composeRule
        rule.onNodeWithText("Right thumb").assertIsDisplayed()
        rule.onNodeWithText("Left thumb").assertIsDisplayed()

        // Backend rename failure surfaces visible error and keeps original name
        bridge.throwOnRename = IllegalStateException("HAL busy")
        rule.onNodeWithText("Right thumb").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Couldn’t rename fingerprint: HAL busy").assertIsDisplayed()
        assertEquals("Right thumb", bridge.fingerprints[0].name)
        bridge.throwOnRename = null

        // Delete one fingerprint through confirmation sheet
        rule.onNodeWithContentDescription("Delete Left thumb").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Remove fingerprint?").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        assertEquals(1, bridge.fingerprints.size)

        // Start UDFPS enrollment and drive HAL callbacks through stages to completion
        var lastRemaining = -1
        var sawOverlay = false
        var sawDown = false
        val startRes = repo.startEnrollment(
            object : SecurityPlatformBridge.EnrollListener {
                override fun onEnrollmentHelp(helpMsgId: Int, helpString: String?) {}
                override fun onEnrollmentError(errMsgId: Int, errString: String?) {}
                override fun onEnrollmentProgress(remaining: Int) { lastRemaining = remaining }
                override fun onAcquired(isAcquiredGood: Boolean) {}
                override fun onUdfpsPointerDown(sensorId: Int) { sawDown = true }
                override fun onUdfpsPointerUp(sensorId: Int) {}
                override fun onUdfpsOverlayShown() { sawOverlay = true }
            },
        )
        assertEquals(SettingsActionResult.Ok, startRes)
        assertEquals(1, bridge.enrollStartCount)
        assertNotNull(bridge.lastEnrollListener)
        bridge.lastEnrollListener!!.onUdfpsOverlayShown()
        bridge.lastEnrollListener!!.onUdfpsPointerDown(1)
        bridge.lastEnrollListener!!.onEnrollmentProgress(16)
        bridge.lastEnrollListener!!.onEnrollmentProgress(0)
        assertTrue(sawOverlay)
        assertTrue(sawDown)
        assertEquals(0, lastRemaining)

        // Clearing session cancels enroll handle and revokes TEE challenge
        repo.clearSession()
        assertTrue(bridge.lastEnrollCanceled)
        assertEquals(listOf(4242L), bridge.revokedChallenges)
        assertFalse(repo.hasVerifiedSession())
        assertFalse(repo.hasActiveFingerprintToken())
    }

    @Test
    fun manifestDeclaresPriority10AliasesForMigratedSecurityAndFingerprintIntents() {
        val manifestFile = listOf(
            File("vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("../../../../../vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("/src/vendor/vibeos/apps/Settings/AndroidManifest.xml"),
            File("/home/localadmin/Projects/VibeOS/vendor/vibeos/apps/Settings/AndroidManifest.xml"),
        ).firstOrNull { it.isFile }
        assertNotNull("Expected VibeSettings AndroidManifest.xml on host", manifestFile)

        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)
        val androidNs = "http://schemas.android.com/apk/res/android"
        val aliases = doc.getElementsByTagName("activity-alias")

        val actionToAlias = mutableMapOf<String, Pair<String, Int>>()
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i) as org.w3c.dom.Element
            val target = alias.getAttributeNS(androidNs, "targetActivity")
            val exported = alias.getAttributeNS(androidNs, "exported")
            val taskAffinity = alias.getAttributeNS(androidNs, "taskAffinity")
            val docLaunch = alias.getAttributeNS(androidNs, "documentLaunchMode")
            val filters = alias.getElementsByTagName("intent-filter")
            for (fIdx in 0 until filters.length) {
                val filter = filters.item(fIdx) as org.w3c.dom.Element
                val priority = filter.getAttributeNS(androidNs, "priority").toIntOrNull() ?: 0
                val actions = filter.getElementsByTagName("action")
                for (aIdx in 0 until actions.length) {
                    val act = (actions.item(aIdx) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
                    if (act in setOf(
                            SecuritySettingsLogic.ACTION_SECURITY_SETTINGS,
                            SecuritySettingsLogic.ACTION_SET_NEW_PASSWORD,
                            SecuritySettingsLogic.ACTION_SET_NEW_PARENT_PROFILE_PASSWORD,
                            SecuritySettingsLogic.ACTION_FINGERPRINT_SETTINGS,
                            SecuritySettingsLogic.ACTION_BIOMETRIC_ENROLL,
                            SecuritySettingsLogic.ACTION_FINGERPRINT_ENROLL,
                        )
                    ) {
                        assertEquals(".SettingsActivity", target)
                        assertEquals("true", exported)
                        assertEquals("", taskAffinity)
                        assertEquals("", docLaunch)
                        actionToAlias[act] = alias.getAttributeNS(androidNs, "name") to priority
                    }
                }
            }
        }

        val expectedActions = listOf(
            SecuritySettingsLogic.ACTION_SECURITY_SETTINGS,
            SecuritySettingsLogic.ACTION_SET_NEW_PASSWORD,
            SecuritySettingsLogic.ACTION_SET_NEW_PARENT_PROFILE_PASSWORD,
            SecuritySettingsLogic.ACTION_FINGERPRINT_SETTINGS,
            SecuritySettingsLogic.ACTION_BIOMETRIC_ENROLL,
            SecuritySettingsLogic.ACTION_FINGERPRINT_ENROLL,
        )
        for (act in expectedActions) {
            val entry = actionToAlias[act]
            assertNotNull("Missing <activity-alias> for $act", entry)
            assertEquals("Expected priority 10 for $act", 10, entry!!.second)
        }
        assertNull(Intent(SecuritySettingsLogic.ACTION_SET_NEW_PASSWORD).`package`)
    }

    @Test
    fun captureAllNativeSecurityV5Screens() {
        val refSensor = FingerprintSensorInfoUi(
            sensorId = 1,
            isUdfps = true,
            isUltrasonic = true,
            centerXPx = 636,
            centerYPx = 2089,
            radiusPx = 98,
            scaleFactor = 1f,
            naturalWidthPx = 1272,
            naturalHeightPx = 2800,
            maxTemplates = 5,
            supportsScreenOffUdfps = true,
        )

        val screens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "NativeSecurityDeviceUnlock" to {
                SettingsLockScreen(
                    state = LockState(
                        lockAfterChoice = 1,
                        pinSummary = "PIN",
                        hasFingerprintHardware = true,
                        fingerprintEnrolledCount = 2,
                        showFingerprintRow = true,
                        credentialProviderSummary = "Passwords and StavFido2",
                    ),
                )
            },
            "NativeSecurityConfirmPin" to {
                SetConfirmCredentialScreen(
                    state = ConfirmCredentialUiState(
                        currentKind = SecuritySettingsLogic.ScreenLockKind.PIN,
                        title = "Enter your device PIN",
                        subtitle = "Confirm your current screen lock to continue",
                    ),
                )
            },
            "NativeSecurityConfirmPattern" to {
                SetConfirmCredentialScreen(
                    state = ConfirmCredentialUiState(
                        currentKind = SecuritySettingsLogic.ScreenLockKind.PATTERN,
                        title = "Enter your device pattern",
                        subtitle = "Confirm your current screen lock to continue",
                    ),
                )
            },
            "NativeSecurityScreenLock" to {
                SetScreenLockScreen(
                    state = ScreenLockPickerUiState(
                        currentKind = SecuritySettingsLogic.ScreenLockKind.PIN,
                        options = listOf(
                            ScreenLockOptionUi(SecuritySettingsLogic.ScreenLockKind.NONE, "None"),
                            ScreenLockOptionUi(SecuritySettingsLogic.ScreenLockKind.SWIPE, "Swipe"),
                            ScreenLockOptionUi(SecuritySettingsLogic.ScreenLockKind.PATTERN, "Pattern"),
                            ScreenLockOptionUi(
                                SecuritySettingsLogic.ScreenLockKind.PIN,
                                "PIN",
                                subtitle = "Current screen lock",
                                selected = true,
                            ),
                            ScreenLockOptionUi(SecuritySettingsLogic.ScreenLockKind.PASSWORD, "Password"),
                        ),
                        hasEnrolledFingerprints = true,
                        showEnhancedPinPrivacyToggle = true,
                        enhancedPinPrivacyOn = false,
                        showAutoPinConfirmToggle = true,
                        autoPinConfirmOn = true,
                        showPowerButtonLocksToggle = true,
                        powerButtonLocksOn = true,
                        lockAfterChoice = 0,
                    ),
                )
            },
            "NativeSecurityChoosePin" to {
                SetChoosePinPasswordScreen(
                    state = ChoosePinPasswordUiState(
                        isAlphaMode = false,
                        stage = ChooseSecretStage.ENTER,
                        validationMessages = listOf(
                            "PIN must contain at least 4 digits, but a 6-digit PIN is recommended for added security",
                        ),
                        isCurrentInputValid = false,
                    ),
                )
            },
            "NativeSecurityChoosePattern" to {
                SetChoosePatternScreen(
                    state = ChoosePatternUiState(stage = ChoosePatternStage.DRAW),
                    drawnCells = listOf(0, 1, 2, 5, 8),
                )
            },
            "NativeSecurityFingerprintSettings" to {
                SetFingerprintSettingsScreen(
                    state = FingerprintSettingsUiState(
                        hasHardware = true,
                        sensor = refSensor,
                        fingerprints = listOf(
                            FingerprintEntryUi(1, 0, 100L, "Right thumb"),
                            FingerprintEntryUi(2, 0, 100L, "Left thumb"),
                        ),
                        canAddFingerprint = true,
                        hasActiveToken = true,
                        keyguardUnlockOn = true,
                        appVerifyOn = true,
                        showScreenOffUdfpsToggle = true,
                        screenOffUdfpsOn = true,
                    ),
                )
            },
            "NativeSecurityFingerprintEnrollIntro" to {
                SetFingerprintEnrollScreen(
                    state = FingerprintEnrollUiState(
                        step = FingerprintEnrollStep.INTRO,
                        sensor = refSensor,
                    ),
                )
            },
            "NativeSecurityFingerprintEnrollFindSensor" to {
                SetFingerprintEnrollScreen(
                    state = FingerprintEnrollUiState(
                        step = FingerprintEnrollStep.FIND_SENSOR,
                        sensor = refSensor,
                    ),
                )
            },
            "NativeSecurityFingerprintEnrollEnrolling" to {
                SetFingerprintEnrollScreen(
                    state = FingerprintEnrollUiState(
                        step = FingerprintEnrollStep.ENROLLING,
                        sensor = refSensor,
                        totalSteps = 16,
                        remainingSteps = 8,
                        progressFraction = 0.53f,
                        stageTitle = SecuritySettingsLogic.UdfpsEnrollStage.FINGERTIP.title,
                        stageDescription = SecuritySettingsLogic.UdfpsEnrollStage.FINGERTIP.description,
                        overlayShown = true,
                        pointerDown = false,
                    ),
                )
            },
        )

        for ((name, content) in screens) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureScreen(name = name) {
                VibeTheme {
                    content()
                }
            }
            assertEquals(VibeScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(VibeScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            assertEquals(Color.BLACK, bmp.getPixel(12, 1400))
            bmp.recycle()
        }
    }

    /** Taps [pin] on the shared VibeOS PIN pad (`PinPad.kt`), one key per digit. */
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.tapPin(pin: String) {
        pin.forEach { onNodeWithText(it.toString()).performClick() }
    }
}
