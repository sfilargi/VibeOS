/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.app.admin.PasswordMetrics
import android.content.Context
import android.hardware.fingerprint.Fingerprint
import android.hardware.fingerprint.FingerprintEnrollOptions
import android.hardware.fingerprint.FingerprintManager
import android.hardware.fingerprint.FingerprintSensorProperties
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.DisplayUtils
import android.util.Log
import android.view.DisplayInfo
import com.android.internal.widget.LockPatternUtils
import com.android.internal.widget.LockPatternView
import com.android.internal.widget.LockscreenCredential
import com.android.internal.widget.PasswordValidationError
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Platform bridge for native VibeOS v5 Screen lock and Fingerprint Settings pages
 * (`v36-native-security`).
 *
 * Abstracted so unit & Robolectric tests can inject a deterministic fake bridge testing
 * every safety path (wrong credential, lockout, mismatch on confirm, too-simple PIN under
 * AOSP complexity rules, cancel at each step leaving the old credential untouched,
 * and visible `SettingsActionErrorHost` failures).
 */
interface SecurityPlatformBridge {

    data class CredentialInput(
        val kind: SecuritySettingsLogic.ScreenLockKind,
        val secretChars: CharArray? = null,
        val patternCells: List<Int>? = null,
    ) {
        fun zeroize() {
            secretChars?.fill('\u0000')
        }
    }

    data class VerifyResult(
        val matched: Boolean,
        val timeoutMs: Long = 0L,
        val gatekeeperPasswordHandle: Long? = null,
        val errorMessage: String? = null,
    )

    data class AdminPolicyInfo(
        val credentialsDisabledForUser: Boolean = false,
        val adminCredType: Int = SecuritySettingsLogic.CREDENTIAL_TYPE_NONE,
        val aggregatedComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        val isRestrictedByAdmin: Boolean = false,
        val isManagedProfile: Boolean = false,
        val hasSecureLockScreen: Boolean = true,
    )

    data class FingerprintRecord(
        val biometricId: Int,
        val groupId: Int,
        val deviceId: Long,
        val name: String,
    )

    interface EnrollListener {
        fun onEnrollmentHelp(helpMsgId: Int, helpString: String?)
        fun onEnrollmentError(errMsgId: Int, errString: String?)
        fun onEnrollmentProgress(remaining: Int)
        fun onAcquired(isAcquiredGood: Boolean)
        fun onUdfpsPointerDown(sensorId: Int)
        fun onUdfpsPointerUp(sensorId: Int)
        fun onUdfpsOverlayShown()
    }

    interface EnrollHandle {
        fun cancel()
    }

    fun myUserId(): Int
    fun isSecure(userId: Int): Boolean
    fun isLockScreenDisabled(userId: Int): Boolean
    fun getStoredPasswordQuality(userId: Int): Int
    fun getAdminPolicyInfo(
        userId: Int,
        appRequestedMinComplexity: Int,
        devicePasswordRequirementOnly: Boolean,
    ): AdminPolicyInfo

    fun getLockoutRemainingMs(userId: Int): Long
    fun getCurrentFailedPasswordAttempts(userId: Int): Int

    /**
     * Verifies [credential] via `LockPatternUtils.verifyCredential` (off main thread).
     * Never logs or stores [credential].
     */
    fun verifyCredential(
        credential: CredentialInput,
        userId: Int,
        requestGatekeeperPasswordHandle: Boolean,
    ): VerifyResult

    fun reportSuccessfulAttempt(userId: Int)
    fun reportFailedAttempt(userId: Int)

    /**
     * Validates a candidate PIN or password via `PasswordMetrics.validateCredential`
     * + `LockPatternUtils.checkPasswordHistory` (`ChooseLockPassword.java:961-971`).
     */
    fun validateNewSecret(
        candidate: CredentialInput,
        currentCredential: CredentialInput?,
        userId: Int,
        appRequestedMinComplexity: Int,
        devicePasswordRequirementOnly: Boolean,
    ): List<SecuritySettingsLogic.ValidationIssue>

    /**
     * Atomically replaces the user's screen lock credential via `LockPatternUtils.setLockCredential`
     * (`SaveAndFinishWorker.java:101-147`, `ChooseLockGeneric.java:1098-1110`).
     * Optionally mints a fresh Gatekeeper password handle for subsequent biometric enrollment.
     */
    fun setLockCredential(
        newCredential: CredentialInput,
        currentCredential: CredentialInput?,
        disableLockScreenWhenNone: Boolean,
        autoPinConfirm: Boolean?,
        requestGatekeeperPasswordHandle: Boolean,
        userId: Int,
    ): Pair<SettingsActionResult, Long?>

    fun removeGatekeeperPasswordHandle(handle: Long)

    // Lockscreen preferences (ChooseLockGeneric.java:819-838)
    fun isVisiblePatternEnabled(userId: Int): Boolean
    fun setVisiblePatternEnabled(enabled: Boolean, userId: Int): SettingsActionResult
    fun isPinEnhancedPrivacyEnabled(userId: Int): Boolean
    fun setPinEnhancedPrivacyEnabled(enabled: Boolean, userId: Int): SettingsActionResult
    fun isAutoPinConfirmEnabled(userId: Int): Boolean
    fun setAutoPinConfirmEnabled(enabled: Boolean, userId: Int): SettingsActionResult
    fun getPowerButtonInstantlyLocks(userId: Int): Boolean
    fun setPowerButtonInstantlyLocks(enabled: Boolean, userId: Int): SettingsActionResult
    fun getLockAfterTimeoutMs(userId: Int): Int
    fun setLockAfterTimeoutMs(timeoutMs: Int, userId: Int): SettingsActionResult

    // Fingerprint hardware, templates, challenge/HAT, enrollment, rename, delete
    fun hasFingerprintHardware(): Boolean
    fun getFingerprintSensorInfo(): FingerprintSensorInfoUi
    fun isFingerprintDisabledByAdmin(userId: Int): Boolean
    fun getEnrolledFingerprints(userId: Int): List<FingerprintRecord>

    fun generateChallengeAndRequestHat(
        userId: Int,
        gkPwHandle: Long,
        onResult: (challenge: Long?, hat: ByteArray?, error: String?) -> Unit,
    )

    fun revokeChallenge(userId: Int, challenge: Long)

    fun startFingerprintEnrollment(
        hat: ByteArray,
        userId: Int,
        listener: EnrollListener,
    ): EnrollHandle

    fun renameFingerprint(biometricId: Int, userId: Int, newName: String): SettingsActionResult

    fun removeFingerprint(
        record: FingerprintRecord,
        userId: Int,
        onResult: (SettingsActionResult) -> Unit,
    )

    // Fingerprint usage toggles
    fun isFingerprintKeyguardEnabled(userId: Int): Boolean
    fun setFingerprintKeyguardEnabled(enabled: Boolean, userId: Int): SettingsActionResult
    fun isFingerprintAppEnabled(userId: Int): Boolean
    fun setFingerprintAppEnabled(enabled: Boolean, userId: Int): SettingsActionResult
    fun isScreenOffUdfpsEnabled(userId: Int): Boolean
    fun setScreenOffUdfpsEnabled(enabled: Boolean, userId: Int): SettingsActionResult
}

/**
 * Production AOSP 17 implementation backed by `LockPatternUtils`, `LockscreenCredential`,
 * `PasswordMetrics`, `DevicePolicyManager`, and `FingerprintManager`.
 *
 * AOSP 17 references:
 * - `packages/apps/Settings/src/com/android/settings/password/ConfirmLockPassword.java:752-776`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockGeneric.java:1098-1110`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockPassword.java:961-971,1322-1326`
 * - `packages/apps/Settings/src/com/android/settings/password/SaveAndFinishWorker.java:101-147`
 * - `packages/apps/Settings/src/com/android/settings/biometrics/fingerprint/FingerprintSettings.java:1525-1555`
 * - `packages/apps/Settings/src/com/android/settings/biometrics/fingerprint/FingerprintEnrollSidecar.java:77-110`
 * - `packages/apps/Settings/src/com/android/settings/biometrics/fingerprint/UdfpsEnrollEnrollingView.java:316-336`
 */
@SuppressLint("MissingPermission")
class PlatformSecurityBridge(
    private val context: Context,
) : SecurityPlatformBridge {

    private val lockPatternUtils = LockPatternUtils(context)
    private val dpm: DevicePolicyManager? = context.getSystemService(DevicePolicyManager::class.java)
    private val userManager: UserManager? = context.getSystemService(UserManager::class.java)
    private val fingerprintManager: FingerprintManager? =
        context.getSystemService(FingerprintManager::class.java)
    private val cr = context.contentResolver

    override fun myUserId(): Int = UserHandle.myUserId()

    override fun isSecure(userId: Int): Boolean = try {
        lockPatternUtils.isSecure(userId)
    } catch (e: Throwable) {
        Log.e(TAG, "isSecure failed", e)
        false
    }

    override fun isLockScreenDisabled(userId: Int): Boolean = try {
        lockPatternUtils.isLockScreenDisabled(userId)
    } catch (e: Throwable) {
        Log.e(TAG, "isLockScreenDisabled failed", e)
        false
    }

    override fun getStoredPasswordQuality(userId: Int): Int = try {
        lockPatternUtils.getKeyguardStoredPasswordQuality(userId)
    } catch (e: Throwable) {
        Log.e(TAG, "getKeyguardStoredPasswordQuality failed", e)
        DevicePolicyManager.PASSWORD_QUALITY_UNSPECIFIED
    }

    override fun getAdminPolicyInfo(
        userId: Int,
        appRequestedMinComplexity: Int,
        devicePasswordRequirementOnly: Boolean,
    ): SecurityPlatformBridge.AdminPolicyInfo {
        val metrics = try {
            lockPatternUtils.getRequestedPasswordMetrics(userId, devicePasswordRequirementOnly)
        } catch (e: Throwable) {
            Log.e(TAG, "getRequestedPasswordMetrics failed", e)
            PasswordMetrics(LockPatternUtils.CREDENTIAL_TYPE_NONE)
        }
        val adminComplexity = try {
            lockPatternUtils.getRequestedPasswordComplexity(userId, devicePasswordRequirementOnly)
        } catch (e: Throwable) {
            Log.e(TAG, "getRequestedPasswordComplexity failed", e)
            DevicePolicyManager.PASSWORD_COMPLEXITY_NONE
        }
        val sanitizedApp = PasswordMetrics.sanitizeComplexityLevel(appRequestedMinComplexity)
        val aggregated = maxOf(sanitizedApp, adminComplexity)
        val restrictedByAdmin = metrics.credType != LockPatternUtils.CREDENTIAL_TYPE_NONE ||
            (aggregated > sanitizedApp && aggregated > DevicePolicyManager.PASSWORD_COMPLEXITY_NONE)
        val disabled = try {
            lockPatternUtils.isCredentialsDisabledForUser(userId)
        } catch (_: Throwable) {
            false
        }
        val managed = try {
            userManager?.isManagedProfile(userId) == true
        } catch (_: Throwable) {
            false
        }
        val hasSecure = try {
            lockPatternUtils.hasSecureLockScreen()
        } catch (_: Throwable) {
            true
        }
        return SecurityPlatformBridge.AdminPolicyInfo(
            credentialsDisabledForUser = disabled,
            adminCredType = metrics.credType,
            aggregatedComplexity = aggregated,
            isRestrictedByAdmin = restrictedByAdmin,
            isManagedProfile = managed,
            hasSecureLockScreen = hasSecure,
        )
    }

    override fun getLockoutRemainingMs(userId: Int): Long = try {
        val endMs = lockPatternUtils.getLockoutEndTime(userId).toMillis()
        if (endMs <= 0L) {
            0L
        } else {
            (endMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }
    } catch (e: Throwable) {
        Log.w(TAG, "getLockoutEndTime failed", e)
        0L
    }

    override fun getCurrentFailedPasswordAttempts(userId: Int): Int = try {
        lockPatternUtils.getCurrentFailedPasswordAttempts(userId)
    } catch (_: Throwable) {
        0
    }

    override fun verifyCredential(
        credential: SecurityPlatformBridge.CredentialInput,
        userId: Int,
        requestGatekeeperPasswordHandle: Boolean,
    ): SecurityPlatformBridge.VerifyResult {
        val lsc = toLockscreenCredential(credential)
        return try {
            val flags = if (requestGatekeeperPasswordHandle) {
                LockPatternUtils.VERIFY_FLAG_REQUEST_GK_PW_HANDLE
            } else {
                0
            }
            val response = lockPatternUtils.verifyCredential(lsc, userId, flags)
            if (response.isMatched) {
                val handle = if (requestGatekeeperPasswordHandle &&
                    response.containsGatekeeperPasswordHandle()
                ) {
                    response.gatekeeperPasswordHandle
                } else {
                    null
                }
                SecurityPlatformBridge.VerifyResult(
                    matched = true,
                    timeoutMs = 0L,
                    gatekeeperPasswordHandle = handle,
                )
            } else {
                val timeoutMs = try {
                    response.timeout.toMillis().coerceAtLeast(0L)
                } catch (_: Throwable) {
                    0L
                }
                SecurityPlatformBridge.VerifyResult(
                    matched = false,
                    timeoutMs = timeoutMs,
                )
            }
        } catch (e: Throwable) {
            Log.e(TAG, "verifyCredential failed", e)
            SecurityPlatformBridge.VerifyResult(
                matched = false,
                errorMessage = e.message ?: e.javaClass.simpleName,
            )
        } finally {
            lsc.zeroize()
        }
    }

    override fun reportSuccessfulAttempt(userId: Int) {
        try {
            lockPatternUtils.reportSuccessfulPasswordAttempt(userId)
            dpm?.reportSuccessfulPasswordAttempt(userId)
        } catch (e: Throwable) {
            Log.w(TAG, "reportSuccessfulPasswordAttempt failed", e)
        }
    }

    override fun reportFailedAttempt(userId: Int) {
        try {
            lockPatternUtils.reportFailedPasswordAttempt(userId)
            dpm?.reportFailedPasswordAttempt(userId)
        } catch (e: Throwable) {
            Log.w(TAG, "reportFailedPasswordAttempt failed", e)
        }
    }

    override fun validateNewSecret(
        candidate: SecurityPlatformBridge.CredentialInput,
        currentCredential: SecurityPlatformBridge.CredentialInput?,
        userId: Int,
        appRequestedMinComplexity: Int,
        devicePasswordRequirementOnly: Boolean,
    ): List<SecuritySettingsLogic.ValidationIssue> {
        val candidateLsc = toLockscreenCredential(candidate)
        val currentLsc = currentCredential?.let { toLockscreenCredential(it) }
            ?: LockscreenCredential.createNone()
        return try {
            val minMetrics = try {
                lockPatternUtils.getRequestedPasswordMetrics(userId, devicePasswordRequirementOnly)
            } catch (_: Throwable) {
                PasswordMetrics(LockPatternUtils.CREDENTIAL_TYPE_NONE)
            }
            val adminComplexity = try {
                lockPatternUtils.getRequestedPasswordComplexity(userId, devicePasswordRequirementOnly)
            } catch (_: Throwable) {
                DevicePolicyManager.PASSWORD_COMPLEXITY_NONE
            }
            val minComplexity = maxOf(
                PasswordMetrics.sanitizeComplexityLevel(appRequestedMinComplexity),
                adminComplexity,
            )
            val rawErrors = PasswordMetrics.validateCredential(minMetrics, minComplexity, candidateLsc)
            if (rawErrors.isNotEmpty()) {
                rawErrors.map { err ->
                    SecuritySettingsLogic.ValidationIssue(
                        errorCode = err.errorCode,
                        requirement = err.requirement,
                    )
                }
            } else {
                val hashFactor = try {
                    lockPatternUtils.getPasswordHistoryHashFactor(currentLsc, userId)
                } catch (_: Throwable) {
                    null
                }
                val inHistory = try {
                    hashFactor != null &&
                        lockPatternUtils.checkPasswordHistory(candidateLsc.credential, hashFactor, userId)
                } catch (_: Throwable) {
                    false
                }
                if (inHistory) {
                    listOf(SecuritySettingsLogic.ValidationIssue(PasswordValidationError.RECENTLY_USED, 0))
                } else {
                    emptyList()
                }
            }
        } finally {
            candidateLsc.zeroize()
            currentLsc.zeroize()
        }
    }

    override fun setLockCredential(
        newCredential: SecurityPlatformBridge.CredentialInput,
        currentCredential: SecurityPlatformBridge.CredentialInput?,
        disableLockScreenWhenNone: Boolean,
        autoPinConfirm: Boolean?,
        requestGatekeeperPasswordHandle: Boolean,
        userId: Int,
    ): Pair<SettingsActionResult, Long?> {
        val newLsc = toLockscreenCredential(newCredential)
        val curLsc = currentCredential?.let { toLockscreenCredential(it) }
            ?: LockscreenCredential.createNone()
        return try {
            // Update auto-PIN-confirm before setLockCredential so pinLength is stored (ChooseLockPassword.java:1322-1326).
            if (autoPinConfirm != null && newCredential.kind == SecuritySettingsLogic.ScreenLockKind.PIN) {
                lockPatternUtils.setAutoPinConfirm(autoPinConfirm, userId)
            }
            val saved = if (newCredential.kind.isSecure || !curLsc.isNone) {
                lockPatternUtils.setLockCredential(newLsc, curLsc, userId)
            } else {
                true
            }
            if (!saved) {
                return Pair(
                    SettingsActionResult.failed("Couldn’t save screen lock", detail = "credential was rejected"),
                    null,
                )
            }
            if (!newCredential.kind.isSecure) {
                lockPatternUtils.setLockScreenDisabled(disableLockScreenWhenNone, userId)
                return Pair(SettingsActionResult.Ok, null)
            }
            var handle: Long? = null
            if (requestGatekeeperPasswordHandle) {
                val verify = lockPatternUtils.verifyCredential(
                    newLsc,
                    userId,
                    LockPatternUtils.VERIFY_FLAG_REQUEST_GK_PW_HANDLE,
                )
                if (verify.isMatched && verify.containsGatekeeperPasswordHandle()) {
                    handle = verify.gatekeeperPasswordHandle
                } else {
                    Log.e(TAG, "setLockCredential: missing Gatekeeper password handle after save")
                }
            }
            Pair(SettingsActionResult.Ok, handle)
        } catch (e: Throwable) {
            Log.e(TAG, "setLockCredential failed", e)
            Pair(SettingsActionResult.failed("Couldn’t save screen lock", e), null)
        } finally {
            newLsc.zeroize()
            curLsc.zeroize()
        }
    }

    override fun removeGatekeeperPasswordHandle(handle: Long) {
        try {
            lockPatternUtils.removeGatekeeperPasswordHandle(handle)
        } catch (e: Throwable) {
            Log.w(TAG, "removeGatekeeperPasswordHandle failed", e)
        }
    }

    override fun isVisiblePatternEnabled(userId: Int): Boolean = try {
        lockPatternUtils.isVisiblePatternEnabled(userId)
    } catch (_: Throwable) {
        true
    }

    override fun setVisiblePatternEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update pattern visibility") {
            lockPatternUtils.setVisiblePatternEnabled(enabled, userId)
        }

    override fun isPinEnhancedPrivacyEnabled(userId: Int): Boolean = try {
        lockPatternUtils.isPinEnhancedPrivacyEnabled(userId)
    } catch (_: Throwable) {
        false
    }

    override fun setPinEnhancedPrivacyEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update enhanced PIN privacy") {
            lockPatternUtils.setPinEnhancedPrivacyEnabled(enabled, userId)
        }

    override fun isAutoPinConfirmEnabled(userId: Int): Boolean = try {
        lockPatternUtils.isAutoPinConfirmEnabled(userId)
    } catch (_: Throwable) {
        false
    }

    override fun setAutoPinConfirmEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update auto-confirm unlock") {
            lockPatternUtils.setAutoPinConfirm(enabled, userId)
        }

    override fun getPowerButtonInstantlyLocks(userId: Int): Boolean = try {
        lockPatternUtils.getPowerButtonInstantlyLocks(userId)
    } catch (_: Throwable) {
        true
    }

    override fun setPowerButtonInstantlyLocks(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update power button lock") {
            lockPatternUtils.setPowerButtonInstantlyLocks(enabled, userId)
        }

    override fun getLockAfterTimeoutMs(userId: Int): Int =
        Settings.Secure.getIntForUser(cr, Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT, 0, userId)

    override fun setLockAfterTimeoutMs(timeoutMs: Int, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t change lock timeout") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.LOCK_SCREEN_LOCK_AFTER_TIMEOUT,
                timeoutMs,
                userId,
            )
        }

    override fun hasFingerprintHardware(): Boolean = try {
        fingerprintManager?.isHardwareDetected == true
    } catch (_: Throwable) {
        false
    }

    override fun getFingerprintSensorInfo(): FingerprintSensorInfoUi {
        val fm = fingerprintManager ?: return FingerprintSensorInfoUi()
        val props = try {
            fm.sensorPropertiesInternal?.firstOrNull()
        } catch (e: Throwable) {
            Log.w(TAG, "getSensorPropertiesInternal failed", e)
            null
        }
        val maxTemplates = try {
            context.resources.getInteger(
                com.android.internal.R.integer.config_fingerprintMaxTemplatesPerUser,
            ).coerceAtLeast(1)
        } catch (_: Throwable) {
            props?.maxEnrollmentsPerUser?.coerceAtLeast(1) ?: 5
        }
        val thresholds = try {
            val count = fm.enrollStageCount
            if (count > 0) {
                (0 until count).map { idx -> fm.getEnrollStageThreshold(idx) }
            } else {
                SecuritySettingsLogic.DEFAULT_UDFPS_STAGE_THRESHOLDS
            }
        } catch (_: Throwable) {
            SecuritySettingsLogic.DEFAULT_UDFPS_STAGE_THRESHOLDS
        }
        val supportsScreenOff = try {
            context.resources.getBoolean(
                com.android.internal.R.bool.config_screen_off_udfps_enabled,
            )
        } catch (_: Throwable) {
            false
        }
        val displayInfo = DisplayInfo()
        var scaleFactor = 1f
        var naturalW = 1272
        var naturalH = 2800
        try {
            val display = context.display
            if (display != null && display.getDisplayInfo(displayInfo)) {
                naturalW = displayInfo.naturalWidth.coerceAtLeast(1)
                naturalH = displayInfo.naturalHeight.coerceAtLeast(1)
                val maxMode = DisplayUtils.getMaximumResolutionDisplayMode(displayInfo.supportedModes)
                if (maxMode != null) {
                    val ratio = DisplayUtils.getPhysicalPixelDisplaySizeRatio(
                        maxMode.physicalWidth,
                        maxMode.physicalHeight,
                        naturalW,
                        naturalH,
                    )
                    if (ratio.isFinite() && ratio > 0f) {
                        scaleFactor = ratio
                    }
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Reading DisplayInfo for UDFPS scaleFactor failed", e)
        }

        val loc = props?.location
        val isUdfps = props?.isAnyUdfpsType == true
        return FingerprintSensorInfoUi(
            sensorId = props?.sensorId ?: 0,
            isUdfps = isUdfps,
            isUltrasonic = props?.sensorType == FingerprintSensorProperties.TYPE_UDFPS_ULTRASONIC,
            isOptical = props?.sensorType == FingerprintSensorProperties.TYPE_UDFPS_OPTICAL,
            isSideFps = props?.isAnySidefpsType == true,
            centerXPx = loc?.sensorLocationX ?: 0,
            centerYPx = loc?.sensorLocationY ?: 0,
            radiusPx = loc?.sensorRadius ?: 0,
            scaleFactor = scaleFactor,
            naturalWidthPx = naturalW,
            naturalHeightPx = naturalH,
            maxTemplates = maxTemplates,
            stageThresholds = thresholds,
            supportsScreenOffUdfps = isUdfps && supportsScreenOff,
        )
    }

    override fun isFingerprintDisabledByAdmin(userId: Int): Boolean = try {
        val features = dpm?.getKeyguardDisabledFeatures(null, userId) ?: 0
        (features and DevicePolicyManager.KEYGUARD_DISABLE_FINGERPRINT) != 0
    } catch (_: Throwable) {
        false
    }

    @Suppress("DEPRECATION")
    override fun getEnrolledFingerprints(userId: Int): List<SecurityPlatformBridge.FingerprintRecord> {
        val fm = fingerprintManager ?: return emptyList()
        return try {
            fm.getEnrolledFingerprints(userId).orEmpty().map { fp ->
                SecurityPlatformBridge.FingerprintRecord(
                    biometricId = fp.biometricId,
                    groupId = fp.groupId,
                    deviceId = fp.deviceId,
                    name = fp.name?.toString().orEmpty().ifBlank { "Fingerprint ${fp.biometricId}" },
                )
            }
        } catch (e: Throwable) {
            Log.e(TAG, "getEnrolledFingerprints failed", e)
            emptyList()
        }
    }

    override fun generateChallengeAndRequestHat(
        userId: Int,
        gkPwHandle: Long,
        onResult: (challenge: Long?, hat: ByteArray?, error: String?) -> Unit,
    ) {
        val fm = fingerprintManager
        if (fm == null) {
            onResult(null, null, "Fingerprint service unavailable")
            return
        }
        try {
            fm.generateChallenge(userId) { _, _, challenge ->
                try {
                    val resp = lockPatternUtils.verifyGatekeeperPasswordHandle(gkPwHandle, challenge, userId)
                    lockPatternUtils.removeGatekeeperPasswordHandle(gkPwHandle)
                    if (resp.isMatched && resp.gatekeeperHAT != null) {
                        onResult(challenge, resp.gatekeeperHAT, null)
                    } else {
                        fm.revokeChallenge(userId, challenge)
                        onResult(null, null, "Couldn’t verify Gatekeeper credential for fingerprint")
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "verifyGatekeeperPasswordHandle failed", e)
                    try {
                        fm.revokeChallenge(userId, challenge)
                    } catch (_: Throwable) {
                    }
                    onResult(null, null, e.message ?: e.javaClass.simpleName)
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "generateChallenge failed", e)
            onResult(null, null, e.message ?: e.javaClass.simpleName)
        }
    }

    override fun revokeChallenge(userId: Int, challenge: Long) {
        try {
            fingerprintManager?.revokeChallenge(userId, challenge)
        } catch (e: Throwable) {
            Log.w(TAG, "revokeChallenge failed", e)
        }
    }

    override fun startFingerprintEnrollment(
        hat: ByteArray,
        userId: Int,
        listener: SecurityPlatformBridge.EnrollListener,
    ): SecurityPlatformBridge.EnrollHandle {
        val fm = fingerprintManager
        val cancelSignal = CancellationSignal()
        if (fm == null) {
            listener.onEnrollmentError(
                FingerprintManager.FINGERPRINT_ERROR_HW_UNAVAILABLE,
                "Fingerprint hardware unavailable",
            )
            return object : SecurityPlatformBridge.EnrollHandle {
                override fun cancel() {
                    cancelSignal.cancel()
                }
            }
        }
        val options = FingerprintEnrollOptions.Builder()
            .setEnrollReason(FingerprintEnrollOptions.ENROLL_REASON_SETTINGS)
            .build()
        val callback = object : FingerprintManager.EnrollmentCallback() {
            override fun onEnrollmentHelp(helpMsgId: Int, helpString: CharSequence?) {
                listener.onEnrollmentHelp(helpMsgId, helpString?.toString())
            }

            override fun onEnrollmentError(errMsgId: Int, errString: CharSequence?) {
                listener.onEnrollmentError(errMsgId, errString?.toString())
            }

            override fun onEnrollmentProgress(remaining: Int) {
                listener.onEnrollmentProgress(remaining)
            }

            override fun onAcquired(isAcquiredGood: Boolean) {
                listener.onAcquired(isAcquiredGood)
            }

            override fun onUdfpsPointerDown(sensorId: Int) {
                listener.onUdfpsPointerDown(sensorId)
            }

            override fun onUdfpsPointerUp(sensorId: Int) {
                listener.onUdfpsPointerUp(sensorId)
            }

            override fun onUdfpsOverlayShown() {
                listener.onUdfpsOverlayShown()
            }
        }
        // Drives FingerprintEnrollClient -> SensorOverlays.show(REASON_ENROLL_ENROLLING) ->
        // SystemUI UdfpsControllerOverlay, identical to AOSP FingerprintEnrollSidecar.java:99-109.
        fm.enroll(
            hat,
            cancelSignal,
            userId,
            callback,
            FingerprintManager.ENROLL_ENROLL,
            options,
        )
        return object : SecurityPlatformBridge.EnrollHandle {
            override fun cancel() {
                cancelSignal.cancel()
            }
        }
    }

    override fun renameFingerprint(
        biometricId: Int,
        userId: Int,
        newName: String,
    ): SettingsActionResult {
        val fm = fingerprintManager
            ?: return SettingsActionResult.failed("Couldn’t rename fingerprint", detail = "service unavailable")
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return SettingsActionResult.failed("Couldn’t rename fingerprint", detail = "name cannot be empty")
        }
        return runSecurityWrite("Couldn’t rename fingerprint") {
            fm.rename(biometricId, userId, trimmed)
        }
    }

    override fun removeFingerprint(
        record: SecurityPlatformBridge.FingerprintRecord,
        userId: Int,
        onResult: (SettingsActionResult) -> Unit,
    ) {
        val fm = fingerprintManager
        if (fm == null) {
            onResult(SettingsActionResult.failed("Couldn’t remove fingerprint", detail = "service unavailable"))
            return
        }
        val fp = Fingerprint(record.name, record.groupId, record.biometricId, record.deviceId)
        try {
            fm.remove(
                fp,
                userId,
                object : FingerprintManager.RemovalCallback() {
                    override fun onRemovalError(fp: Fingerprint?, errMsgId: Int, errString: CharSequence?) {
                        onResult(
                            SettingsActionResult.failed(
                                "Couldn’t remove fingerprint",
                                detail = errString?.toString() ?: "error $errMsgId",
                            ),
                        )
                    }

                    override fun onRemovalSucceeded(fp: Fingerprint?, remaining: Int) {
                        onResult(SettingsActionResult.Ok)
                    }
                },
            )
        } catch (e: Throwable) {
            Log.e(TAG, "FingerprintManager.remove failed", e)
            onResult(SettingsActionResult.failed("Couldn’t remove fingerprint", e))
        }
    }

    override fun isFingerprintKeyguardEnabled(userId: Int): Boolean {
        val v = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.FINGERPRINT_KEYGUARD_ENABLED,
            -1,
            userId,
        )
        if (v != -1) return v == 1
        return Settings.Secure.getIntForUser(cr, Settings.Secure.BIOMETRIC_KEYGUARD_ENABLED, 1, userId) == 1
    }

    override fun setFingerprintKeyguardEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update fingerprint unlock") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.FINGERPRINT_KEYGUARD_ENABLED,
                if (enabled) 1 else 0,
                userId,
            )
        }

    override fun isFingerprintAppEnabled(userId: Int): Boolean {
        val v = Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.FINGERPRINT_APP_ENABLED,
            -1,
            userId,
        )
        if (v != -1) return v == 1
        return Settings.Secure.getIntForUser(cr, Settings.Secure.BIOMETRIC_APP_ENABLED, 1, userId) == 1
    }

    override fun setFingerprintAppEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update app verification") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.FINGERPRINT_APP_ENABLED,
                if (enabled) 1 else 0,
                userId,
            )
        }

    override fun isScreenOffUdfpsEnabled(userId: Int): Boolean {
        val defOn = try {
            context.resources.getBoolean(com.android.internal.R.bool.config_screen_off_udfps_default_on)
        } catch (_: Throwable) {
            false
        }
        return Settings.Secure.getIntForUser(
            cr,
            Settings.Secure.SCREEN_OFF_UNLOCK_UDFPS_ENABLED,
            if (defOn) 1 else 0,
            userId,
        ) == 1
    }

    override fun setScreenOffUdfpsEnabled(enabled: Boolean, userId: Int): SettingsActionResult =
        runSecurityWrite("Couldn’t update screen-off fingerprint unlock") {
            Settings.Secure.putIntForUser(
                cr,
                Settings.Secure.SCREEN_OFF_UNLOCK_UDFPS_ENABLED,
                if (enabled) 1 else 0,
                userId,
            )
        }

    private fun toLockscreenCredential(input: SecurityPlatformBridge.CredentialInput): LockscreenCredential =
        when (input.kind) {
            SecuritySettingsLogic.ScreenLockKind.PIN ->
                LockscreenCredential.createPin(CharBufferSequence(input.secretChars ?: CharArray(0)))
            SecuritySettingsLogic.ScreenLockKind.PASSWORD ->
                LockscreenCredential.createPassword(CharBufferSequence(input.secretChars ?: CharArray(0)))
            SecuritySettingsLogic.ScreenLockKind.PATTERN -> {
                val cells = input.patternCells.orEmpty().map { idx ->
                    LockPatternView.Cell.of(idx / 3, idx % 3)
                }
                LockscreenCredential.createPattern(cells)
            }
            SecuritySettingsLogic.ScreenLockKind.NONE,
            SecuritySettingsLogic.ScreenLockKind.SWIPE -> LockscreenCredential.createNone()
        }

    private inline fun runSecurityWrite(actionLabel: String, block: () -> Unit): SettingsActionResult = try {
        block()
        SettingsActionResult.Ok
    } catch (e: Throwable) {
        Log.e(TAG, "$actionLabel failed", e)
        SettingsActionResult.failed(actionLabel, e)
    }

    /** Zero-copy CharSequence view over a zeroizable CharArray (avoids extra String copies). */
    private class CharBufferSequence(private val buf: CharArray) : CharSequence {
        override val length: Int get() = buf.size
        override fun get(index: Int): Char = buf[index]
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            CharBufferSequence(buf.copyOfRange(startIndex, endIndex))
    }

    companion object {
        private const val TAG = "PlatformSecurityBridge"
    }
}

/**
 * Stateful security session coordinator backed by [SecurityPlatformBridge].
 *
 * Safety invariants:
 * - Holds the verified current credential only in memory as a zeroizable
 *   [SecurityPlatformBridge.CredentialInput]; never logs, never persists, and always zeroes it
 *   in [clearSession] (called on cancel, flow exit, `onStop`, and `onDestroy`).
 * - Refuses to change or clear a secure credential unless [hasVerifiedCurrentCredential] is true.
 * - Zeroes candidate credentials immediately after validation or save, and revokes any active
 *   fingerprint challenge when the session ends.
 */
class SecurityBackendRepository(
    val bridge: SecurityPlatformBridge,
    private val workerExecutor: Executor = Executors.newSingleThreadExecutor(),
    private val mainExecutor: Executor = Executor { r ->
        val looper = Looper.getMainLooper()
        if (looper == null || Looper.myLooper() == looper) {
            r.run()
        } else {
            Handler(looper).post(r)
        }
    },
) {
    private var verifiedCredential: SecurityPlatformBridge.CredentialInput? = null
    private var activeGkPwHandle: Long? = null
    private var activeChallenge: Long? = null
    private var activeHat: ByteArray? = null
    private var activeEnrollHandle: SecurityPlatformBridge.EnrollHandle? = null

    fun myUserId(): Int = bridge.myUserId()

    fun isDeviceSecure(userId: Int = myUserId()): Boolean = bridge.isSecure(userId)

    fun currentLockKind(userId: Int = myUserId()): SecuritySettingsLogic.ScreenLockKind =
        SecuritySettingsLogic.currentLockKind(
            isLockScreenDisabled = bridge.isLockScreenDisabled(userId),
            storedQuality = bridge.getStoredPasswordQuality(userId),
        )

    fun hasVerifiedSession(): Boolean = verifiedCredential != null

    fun hasActiveFingerprintToken(): Boolean = activeHat != null

    /**
     * Zeroes all in-memory credential material, cancels any in-progress enrollment,
     * removes any unused Gatekeeper password handle, and revokes any active fingerprint challenge.
     */
    fun clearSession(userId: Int = myUserId()) {
        cancelEnrollment()
        verifiedCredential?.zeroize()
        verifiedCredential = null
        activeGkPwHandle?.let { handle ->
            bridge.removeGatekeeperPasswordHandle(handle)
        }
        activeGkPwHandle = null
        activeChallenge?.let { ch ->
            bridge.revokeChallenge(userId, ch)
        }
        activeChallenge = null
        activeHat?.fill(0)
        activeHat = null
    }

    fun loadConfirmCredentialState(userId: Int = myUserId()): ConfirmCredentialUiState {
        val kind = currentLockKind(userId)
        val title = when (kind) {
            SecuritySettingsLogic.ScreenLockKind.PATTERN -> "Enter your device pattern"
            SecuritySettingsLogic.ScreenLockKind.PASSWORD -> "Enter your device password"
            else -> "Enter your device PIN"
        }
        return ConfirmCredentialUiState(
            currentKind = kind,
            title = title,
            subtitle = "Confirm your current screen lock to continue",
            verifying = false,
            errorMessage = null,
            lockoutRemainingMs = bridge.getLockoutRemainingMs(userId),
            failedAttempts = bridge.getCurrentFailedPasswordAttempts(userId),
        )
    }

    /**
     * Verifies the user's current credential off the main thread.
     * On success, caches a zeroizable copy in the session (and optional Gatekeeper handle) so
     * subsequent Screen lock / Fingerprint operations can proceed safely.
     */
    fun verifyCurrentCredential(
        input: SecurityPlatformBridge.CredentialInput,
        requestGatekeeperPasswordHandle: Boolean,
        userId: Int = myUserId(),
        onComplete: (SecurityPlatformBridge.VerifyResult) -> Unit,
    ) {
        // Take ownership of a fresh zeroizable copy so the caller can clear UI text immediately.
        val copy = SecurityPlatformBridge.CredentialInput(
            kind = input.kind,
            secretChars = input.secretChars?.copyOf(),
            patternCells = input.patternCells?.toList(),
        )
        workerExecutor.execute {
            val result = bridge.verifyCredential(copy, userId, requestGatekeeperPasswordHandle)
            mainExecutor.execute {
                if (result.matched) {
                    bridge.reportSuccessfulAttempt(userId)
                    verifiedCredential?.zeroize()
                    verifiedCredential = copy
                    if (result.gatekeeperPasswordHandle != null) {
                        activeGkPwHandle?.let { bridge.removeGatekeeperPasswordHandle(it) }
                        activeGkPwHandle = result.gatekeeperPasswordHandle
                    }
                } else {
                    copy.zeroize()
                    if (result.errorMessage == null) {
                        bridge.reportFailedAttempt(userId)
                    }
                }
                onComplete(result)
            }
        }
    }

    fun loadScreenLockPickerState(
        userId: Int = myUserId(),
        hideInsecure: Boolean = false,
        forFingerprintSetup: Boolean = false,
        requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        devicePasswordRequirementOnly: Boolean = false,
    ): ScreenLockPickerUiState {
        val current = currentLockKind(userId)
        val policy = bridge.getAdminPolicyInfo(
            userId = userId,
            appRequestedMinComplexity = requestedMinComplexity,
            devicePasswordRequirementOnly = devicePasswordRequirementOnly,
        )
        val effectiveHideInsecure = hideInsecure || forFingerprintSetup
        val options = SecuritySettingsLogic.ScreenLockKind.entries.mapNotNull { kind ->
            val visible = SecuritySettingsLogic.isScreenLockVisible(
                kind = kind,
                hideInsecure = effectiveHideInsecure,
                isManagedProfile = policy.isManagedProfile,
                hasSecureLockScreen = policy.hasSecureLockScreen,
            )
            if (!visible) return@mapNotNull null
            val enabled = SecuritySettingsLogic.isScreenLockEnabled(
                kind = kind,
                credentialsDisabledForUser = policy.credentialsDisabledForUser,
                adminCredType = policy.adminCredType,
                aggregatedComplexity = policy.aggregatedComplexity,
            )
            val subtitle = when {
                !enabled -> "Disabled by admin"
                kind == current -> "Current screen lock"
                else -> null
            }
            ScreenLockOptionUi(
                kind = kind,
                title = kind.title,
                subtitle = subtitle,
                selected = kind == current,
                enabled = enabled,
            )
        }
        val hasFingerprints = bridge.hasFingerprintHardware() &&
            bridge.getEnrolledFingerprints(userId).isNotEmpty()
        val footer = when {
            policy.isRestrictedByAdmin ->
                "Some screen lock options are disabled by your admin’s password policy."
            forFingerprintSetup ->
                "Set a screen lock to use Fingerprint Unlock. You’ll use it if your fingerprint isn’t recognized."
            else -> null
        }
        val lockAfterMs = bridge.getLockAfterTimeoutMs(userId)
        return ScreenLockPickerUiState(
            currentKind = current,
            options = options,
            hasEnrolledFingerprints = hasFingerprints,
            isRestrictedByAdmin = policy.isRestrictedByAdmin,
            footerNotice = footer,
            showVisiblePatternToggle = !forFingerprintSetup && current == SecuritySettingsLogic.ScreenLockKind.PATTERN,
            visiblePatternOn = bridge.isVisiblePatternEnabled(userId),
            showEnhancedPinPrivacyToggle = !forFingerprintSetup && current == SecuritySettingsLogic.ScreenLockKind.PIN,
            enhancedPinPrivacyOn = bridge.isPinEnhancedPrivacyEnabled(userId),
            showAutoPinConfirmToggle = !forFingerprintSetup && current == SecuritySettingsLogic.ScreenLockKind.PIN,
            autoPinConfirmOn = bridge.isAutoPinConfirmEnabled(userId),
            showPowerButtonLocksToggle = !forFingerprintSetup && current.isSecure,
            powerButtonLocksOn = bridge.getPowerButtonInstantlyLocks(userId),
            lockAfterChoice = SettingsLogic.lockAfterChoiceForMs(lockAfterMs),
            forFingerprintSetup = forFingerprintSetup,
            requestedMinComplexity = requestedMinComplexity,
            devicePasswordRequirementOnly = devicePasswordRequirementOnly,
        )
    }

    /**
     * Validates a candidate PIN or Password using AOSP `PasswordMetrics` + password history.
     */
    fun validateNewPinOrPassword(
        chars: CharArray,
        isAlphaMode: Boolean,
        userId: Int = myUserId(),
        requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
        devicePasswordRequirementOnly: Boolean = false,
    ): List<String> {
        val candidate = SecurityPlatformBridge.CredentialInput(
            kind = if (isAlphaMode) {
                SecuritySettingsLogic.ScreenLockKind.PASSWORD
            } else {
                SecuritySettingsLogic.ScreenLockKind.PIN
            },
            secretChars = chars.copyOf(),
        )
        return try {
            val issues = bridge.validateNewSecret(
                candidate = candidate,
                currentCredential = verifiedCredential,
                userId = userId,
                appRequestedMinComplexity = requestedMinComplexity,
                devicePasswordRequirementOnly = devicePasswordRequirementOnly,
            )
            issues.map { issue ->
                SecuritySettingsLogic.formatValidationError(
                    errorCode = issue.errorCode,
                    requirement = issue.requirement,
                    isAlphaMode = isAlphaMode,
                    includeAutoConfirmHint = !isAlphaMode,
                )
            }
        } finally {
            candidate.zeroize()
        }
    }

    /**
     * Clears the screen lock to `NONE` or `SWIPE`.
     * Safety invariant: refuses to clear a secure credential unless the current credential
     * was verified in this session.
     */
    fun clearScreenLock(
        disableLockScreen: Boolean,
        userId: Int = myUserId(),
        onComplete: (SettingsActionResult) -> Unit,
    ) {
        if (bridge.isSecure(userId) && verifiedCredential == null) {
            onComplete(
                SettingsActionResult.failed(
                    "Couldn’t remove screen lock",
                    detail = "current screen lock must be confirmed first",
                ),
            )
            return
        }
        val curCopy = verifiedCredential?.let {
            SecurityPlatformBridge.CredentialInput(
                kind = it.kind,
                secretChars = it.secretChars?.copyOf(),
                patternCells = it.patternCells?.toList(),
            )
        }
        val noneInput = SecurityPlatformBridge.CredentialInput(
            kind = if (disableLockScreen) {
                SecuritySettingsLogic.ScreenLockKind.NONE
            } else {
                SecuritySettingsLogic.ScreenLockKind.SWIPE
            },
        )
        workerExecutor.execute {
            val (res, _) = try {
                bridge.setLockCredential(
                    newCredential = noneInput,
                    currentCredential = curCopy,
                    disableLockScreenWhenNone = disableLockScreen,
                    autoPinConfirm = null,
                    requestGatekeeperPasswordHandle = false,
                    userId = userId,
                )
            } finally {
                curCopy?.zeroize()
            }
            mainExecutor.execute {
                if (res.isOk) {
                    clearSession(userId)
                }
                onComplete(res)
            }
        }
    }

    /**
     * Saves a newly confirmed PIN, Password, or Pattern.
     * Safety invariant: refuses to overwrite an existing secure credential unless the current
     * credential was verified in this session.
     */
    fun saveNewCredential(
        newInput: SecurityPlatformBridge.CredentialInput,
        autoPinConfirm: Boolean? = null,
        requestGatekeeperPasswordHandle: Boolean = false,
        userId: Int = myUserId(),
        onComplete: (SettingsActionResult) -> Unit,
    ) {
        if (bridge.isSecure(userId) && verifiedCredential == null) {
            onComplete(
                SettingsActionResult.failed(
                    "Couldn’t save screen lock",
                    detail = "current screen lock must be confirmed first",
                ),
            )
            return
        }
        val newCopy = SecurityPlatformBridge.CredentialInput(
            kind = newInput.kind,
            secretChars = newInput.secretChars?.copyOf(),
            patternCells = newInput.patternCells?.toList(),
        )
        val curCopy = verifiedCredential?.let {
            SecurityPlatformBridge.CredentialInput(
                kind = it.kind,
                secretChars = it.secretChars?.copyOf(),
                patternCells = it.patternCells?.toList(),
            )
        }
        workerExecutor.execute {
            val (res, gkHandle) = try {
                bridge.setLockCredential(
                    newCredential = newCopy,
                    currentCredential = curCopy,
                    disableLockScreenWhenNone = false,
                    autoPinConfirm = autoPinConfirm,
                    requestGatekeeperPasswordHandle = requestGatekeeperPasswordHandle,
                    userId = userId,
                )
            } finally {
                curCopy?.zeroize()
            }
            mainExecutor.execute {
                if (res.isOk) {
                    verifiedCredential?.zeroize()
                    verifiedCredential = newCopy
                    if (gkHandle != null) {
                        activeGkPwHandle?.let { bridge.removeGatekeeperPasswordHandle(it) }
                        activeGkPwHandle = gkHandle
                    }
                } else {
                    newCopy.zeroize()
                }
                onComplete(res)
            }
        }
    }

    // --- Lock settings toggles ---

    fun setVisiblePattern(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setVisiblePatternEnabled(enabled, userId)

    fun setPinEnhancedPrivacy(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setPinEnhancedPrivacyEnabled(enabled, userId)

    fun setAutoPinConfirm(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setAutoPinConfirmEnabled(enabled, userId)

    fun setPowerButtonInstantlyLocks(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setPowerButtonInstantlyLocks(enabled, userId)

    fun setLockAfterChoice(choiceIndex: Int, userId: Int = myUserId()): SettingsActionResult {
        val ms = SettingsLogic.LOCK_AFTER_MS.getOrElse(choiceIndex) { 0 }
        return bridge.setLockAfterTimeoutMs(ms, userId)
    }

    // --- Fingerprint management & enrollment ---

    /**
     * Exchanges the active Gatekeeper password handle for a TEE fingerprint challenge + HAT.
     * Matches `FingerprintSettings.java:1525-1546`.
     */
    fun ensureFingerprintChallengeAndHat(
        userId: Int = myUserId(),
        onComplete: (SettingsActionResult) -> Unit,
    ) {
        if (activeHat != null) {
            onComplete(SettingsActionResult.Ok)
            return
        }
        val gkHandle = activeGkPwHandle
        if (gkHandle == null) {
            onComplete(
                SettingsActionResult.failed(
                    "Couldn’t authorize fingerprint setup",
                    detail = "confirm your screen lock first",
                ),
            )
            return
        }
        activeGkPwHandle = null
        bridge.generateChallengeAndRequestHat(userId, gkHandle) { challenge, hat, error ->
            mainExecutor.execute {
                if (challenge != null && hat != null) {
                    activeChallenge?.let { bridge.revokeChallenge(userId, it) }
                    activeChallenge = challenge
                    activeHat?.fill(0)
                    activeHat = hat
                    onComplete(SettingsActionResult.Ok)
                } else {
                    onComplete(
                        SettingsActionResult.failed(
                            "Couldn’t authorize fingerprint setup",
                            detail = error ?: "Gatekeeper challenge failed",
                        ),
                    )
                }
            }
        }
    }

    fun loadFingerprintSettingsState(
        userId: Int = myUserId(),
        removingId: Int? = null,
    ): FingerprintSettingsUiState {
        val hasHw = bridge.hasFingerprintHardware()
        val sensor = if (hasHw) bridge.getFingerprintSensorInfo() else FingerprintSensorInfoUi()
        val items = if (hasHw) {
            bridge.getEnrolledFingerprints(userId).map { rec ->
                FingerprintEntryUi(
                    biometricId = rec.biometricId,
                    groupId = rec.groupId,
                    deviceId = rec.deviceId,
                    name = rec.name,
                    removing = rec.biometricId == removingId,
                )
            }
        } else {
            emptyList()
        }
        val adminDisabled = bridge.isFingerprintDisabledByAdmin(userId)
        val tooMany = items.size >= sensor.maxTemplates
        val hasToken = activeHat != null
        val canAdd = hasHw && !adminDisabled && !tooMany && removingId == null && hasToken
        val addSub = when {
            !hasHw -> "Fingerprint sensor unavailable"
            adminDisabled -> "Disabled by admin"
            tooMany -> "You can add up to ${sensor.maxTemplates} fingerprints"
            !hasToken -> "Authorizing…"
            else -> null
        }
        val hasEnrolled = items.isNotEmpty()
        return FingerprintSettingsUiState(
            hasHardware = hasHw,
            sensor = sensor,
            fingerprints = items,
            canAddFingerprint = canAdd,
            addSubtitle = addSub,
            adminDisabled = adminDisabled,
            hasActiveToken = hasToken,
            keyguardUnlockOn = bridge.isFingerprintKeyguardEnabled(userId),
            appVerifyOn = bridge.isFingerprintAppEnabled(userId),
            showScreenOffUdfpsToggle = sensor.supportsScreenOffUdfps && hasEnrolled && !adminDisabled,
            screenOffUdfpsOn = bridge.isScreenOffUdfpsEnabled(userId),
        )
    }

    fun renameFingerprint(
        biometricId: Int,
        newName: String,
        userId: Int = myUserId(),
    ): SettingsActionResult = bridge.renameFingerprint(biometricId, userId, newName)

    fun removeFingerprint(
        entry: FingerprintEntryUi,
        userId: Int = myUserId(),
        onComplete: (SettingsActionResult) -> Unit,
    ) {
        val rec = SecurityPlatformBridge.FingerprintRecord(
            biometricId = entry.biometricId,
            groupId = entry.groupId,
            deviceId = entry.deviceId,
            name = entry.name,
        )
        bridge.removeFingerprint(rec, userId) { res ->
            mainExecutor.execute { onComplete(res) }
        }
    }

    fun setFingerprintKeyguardEnabled(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setFingerprintKeyguardEnabled(enabled, userId)

    fun setFingerprintAppEnabled(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setFingerprintAppEnabled(enabled, userId)

    fun setScreenOffUdfpsEnabled(enabled: Boolean, userId: Int = myUserId()): SettingsActionResult =
        bridge.setScreenOffUdfpsEnabled(enabled, userId)

    /**
     * Starts hardware fingerprint enrollment using the active TEE HardwareAuthToken.
     * Drives `FingerprintManager.enroll(..., ENROLL_ENROLL, ENROLL_REASON_SETTINGS)` ->
     * SystemUI `UdfpsControllerOverlay`.
     */
    fun startEnrollment(
        listener: SecurityPlatformBridge.EnrollListener,
        userId: Int = myUserId(),
    ): SettingsActionResult {
        cancelEnrollment()
        val hat = activeHat
            ?: return SettingsActionResult.failed(
                "Couldn’t start fingerprint enrollment",
                detail = "missing HardwareAuthToken — confirm screen lock first",
            )
        return try {
            activeEnrollHandle = bridge.startFingerprintEnrollment(hat, userId, listener)
            SettingsActionResult.Ok
        } catch (e: Throwable) {
            Log.e(TAG, "startFingerprintEnrollment failed", e)
            SettingsActionResult.failed("Couldn’t start fingerprint enrollment", e)
        }
    }

    fun cancelEnrollment() {
        activeEnrollHandle?.cancel()
        activeEnrollHandle = null
    }

    companion object {
        private const val TAG = "SecurityBackendRepository"
    }
}
