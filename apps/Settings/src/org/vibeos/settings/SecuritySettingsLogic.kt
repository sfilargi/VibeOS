/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-JVM screen lock and fingerprint settings logic for native VibeOS v5 Security pages
 * (`v36-native-security`). Zero Android framework or Compose imports so every rule is
 * unit-tested directly by `vendor/vibeos/apps/Settings/tests/run.sh`.
 *
 * AOSP 17 references:
 * - `packages/apps/Settings/src/com/android/settings/password/ScreenLockType.java`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockGenericController.java`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockGeneric.java`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockPassword.java`
 * - `packages/apps/Settings/src/com/android/settings/password/ChooseLockPattern.java`
 * - `frameworks/base/core/java/android/app/admin/PasswordMetrics.java`
 * - `frameworks/base/core/java/com/android/internal/widget/PasswordValidationError.java`
 * - `packages/apps/Settings/src/com/android/settings/biometrics/fingerprint/FingerprintEnrollEnrolling.java`
 * - `packages/apps/Settings/src/com/android/settings/biometrics/fingerprint/UdfpsEnrollEnrollingView.java`
 */
object SecuritySettingsLogic {

    // Mirrors DevicePolicyManager.PASSWORD_QUALITY_* constants.
    const val PASSWORD_QUALITY_UNSPECIFIED = 0
    const val PASSWORD_QUALITY_SOMETHING = 0x10000
    const val PASSWORD_QUALITY_NUMERIC = 0x20000
    const val PASSWORD_QUALITY_NUMERIC_COMPLEX = 0x30000
    const val PASSWORD_QUALITY_ALPHABETIC = 0x40000
    const val PASSWORD_QUALITY_ALPHANUMERIC = 0x50000
    const val PASSWORD_QUALITY_COMPLEX = 0x60000
    const val PASSWORD_QUALITY_MANAGED = 0x80000

    // Mirrors DevicePolicyManager.PASSWORD_COMPLEXITY_* constants.
    const val PASSWORD_COMPLEXITY_NONE = 0
    const val PASSWORD_COMPLEXITY_LOW = 0x10000
    const val PASSWORD_COMPLEXITY_MEDIUM = 0x30000
    const val PASSWORD_COMPLEXITY_HIGH = 0x50000

    // Mirrors LockPatternUtils.CREDENTIAL_TYPE_* constants.
    const val CREDENTIAL_TYPE_NONE = -1
    const val CREDENTIAL_TYPE_PATTERN = 1
    const val CREDENTIAL_TYPE_PIN = 3
    const val CREDENTIAL_TYPE_PASSWORD = 4

    // Mirrors LockPatternUtils.MIN_LOCK_PATTERN_SIZE / MIN_LOCK_PASSWORD_SIZE / MAX_PASSWORD_LENGTH.
    const val MIN_LOCK_PATTERN_SIZE = 4
    const val MIN_LOCK_PASSWORD_SIZE = 4
    const val MAX_PASSWORD_LENGTH = 16
    const val MIN_AUTO_PIN_CONFIRM_LENGTH = 6

    // Mirrors com.android.internal.widget.PasswordValidationError.* constants.
    const val ERR_WEAK_CREDENTIAL_TYPE = 1
    const val ERR_CONTAINS_INVALID_CHARACTERS = 2
    const val ERR_TOO_SHORT = 3
    const val ERR_TOO_SHORT_WHEN_ALL_NUMERIC = 4
    const val ERR_TOO_LONG = 5
    const val ERR_CONTAINS_SEQUENCE = 6
    const val ERR_NOT_ENOUGH_LETTERS = 7
    const val ERR_NOT_ENOUGH_UPPER_CASE = 8
    const val ERR_NOT_ENOUGH_LOWER_CASE = 9
    const val ERR_NOT_ENOUGH_DIGITS = 10
    const val ERR_NOT_ENOUGH_SYMBOLS = 11
    const val ERR_NOT_ENOUGH_NON_LETTER = 12
    const val ERR_NOT_ENOUGH_NON_DIGITS = 13
    const val ERR_RECENTLY_USED = 14

    // Mirrors public security / biometric intent actions.
    const val ACTION_SECURITY_SETTINGS = "android.settings.SECURITY_SETTINGS"
    const val ACTION_SET_NEW_PASSWORD = "android.app.action.SET_NEW_PASSWORD"
    const val ACTION_SET_NEW_PARENT_PROFILE_PASSWORD = "android.app.action.SET_NEW_PARENT_PROFILE_PASSWORD"
    const val ACTION_FINGERPRINT_SETTINGS = "android.settings.FINGERPRINT_SETTINGS"
    const val ACTION_BIOMETRIC_ENROLL = "android.settings.BIOMETRIC_ENROLL"
    const val ACTION_FINGERPRINT_ENROLL = "android.settings.FINGERPRINT_ENROLL"

    /**
     * Screen lock types matching `packages/apps/Settings/src/com/android/settings/password/ScreenLockType.java`.
     */
    enum class ScreenLockKind(
        val title: String,
        val defaultQuality: Int,
        val maxQuality: Int,
        val isSecure: Boolean,
    ) {
        NONE("None", PASSWORD_QUALITY_UNSPECIFIED, PASSWORD_QUALITY_UNSPECIFIED, false),
        SWIPE("Swipe", PASSWORD_QUALITY_UNSPECIFIED, PASSWORD_QUALITY_UNSPECIFIED, false),
        PATTERN("Pattern", PASSWORD_QUALITY_SOMETHING, PASSWORD_QUALITY_SOMETHING, true),
        PIN("PIN", PASSWORD_QUALITY_NUMERIC, PASSWORD_QUALITY_NUMERIC_COMPLEX, true),
        PASSWORD("Password", PASSWORD_QUALITY_ALPHABETIC, PASSWORD_QUALITY_COMPLEX, true),
    }

    /**
     * Resolves the current [ScreenLockKind] from `isLockScreenDisabled` and
     * `getKeyguardStoredPasswordQuality`, matching `ChooseLockGeneric.java:955-963`
     * and `ScreenLockType.fromQuality`.
     */
    fun currentLockKind(isLockScreenDisabled: Boolean, storedQuality: Int): ScreenLockKind {
        if (isLockScreenDisabled) return ScreenLockKind.NONE
        return when (storedQuality) {
            PASSWORD_QUALITY_SOMETHING -> ScreenLockKind.PATTERN
            PASSWORD_QUALITY_NUMERIC,
            PASSWORD_QUALITY_NUMERIC_COMPLEX -> ScreenLockKind.PIN
            PASSWORD_QUALITY_ALPHABETIC,
            PASSWORD_QUALITY_ALPHANUMERIC,
            PASSWORD_QUALITY_COMPLEX -> ScreenLockKind.PASSWORD
            else -> ScreenLockKind.SWIPE
        }
    }

    /**
     * Maps `CREDENTIAL_TYPE_*` to minimum password quality, matching
     * `LockPatternUtils.credentialTypeToPasswordQuality`.
     */
    fun credentialTypeToPasswordQuality(credType: Int): Int = when (credType) {
        CREDENTIAL_TYPE_PATTERN -> PASSWORD_QUALITY_SOMETHING
        CREDENTIAL_TYPE_PIN -> PASSWORD_QUALITY_NUMERIC
        CREDENTIAL_TYPE_PASSWORD -> PASSWORD_QUALITY_ALPHABETIC
        else -> PASSWORD_QUALITY_UNSPECIFIED
    }

    /**
     * Maps `PASSWORD_COMPLEXITY_*` to minimum password quality, matching
     * `PasswordMetrics.complexityLevelToMinQuality`.
     */
    fun complexityLevelToMinQuality(complexity: Int): Int = when (complexity) {
        PASSWORD_COMPLEXITY_LOW -> PASSWORD_QUALITY_SOMETHING
        PASSWORD_COMPLEXITY_MEDIUM,
        PASSWORD_COMPLEXITY_HIGH -> PASSWORD_QUALITY_NUMERIC_COMPLEX
        else -> PASSWORD_QUALITY_UNSPECIFIED
    }

    /**
     * Sanitizes an untrusted complexity extra into one of the four valid AOSP levels,
     * matching `PasswordMetrics.sanitizeComplexityLevel`.
     */
    fun sanitizeComplexityLevel(level: Int): Int = when (level) {
        PASSWORD_COMPLEXITY_HIGH,
        PASSWORD_COMPLEXITY_MEDIUM,
        PASSWORD_COMPLEXITY_LOW,
        PASSWORD_COMPLEXITY_NONE -> level
        else -> PASSWORD_COMPLEXITY_NONE
    }

    /**
     * Upgrades desired quality to satisfy both admin metrics and complexity level,
     * matching `ChooseLockGenericController.upgradeQuality` (`ChooseLockGenericController.java:186-195`).
     */
    fun upgradeQuality(
        desiredQuality: Int,
        adminCredType: Int,
        aggregatedComplexity: Int,
    ): Int = max(
        desiredQuality,
        max(
            credentialTypeToPasswordQuality(adminCredType),
            complexityLevelToMinQuality(aggregatedComplexity),
        ),
    )

    /**
     * Matches `ChooseLockGenericController.isScreenLockVisible` (`ChooseLockGenericController.java:149-170`).
     */
    fun isScreenLockVisible(
        kind: ScreenLockKind,
        hideInsecure: Boolean,
        isManagedProfile: Boolean,
        hasSecureLockScreen: Boolean,
    ): Boolean = when (kind) {
        ScreenLockKind.NONE, ScreenLockKind.SWIPE -> !hideInsecure && !isManagedProfile
        ScreenLockKind.PATTERN, ScreenLockKind.PIN, ScreenLockKind.PASSWORD -> hasSecureLockScreen
    }

    /**
     * Matches `ChooseLockGenericController.isScreenLockEnabled` (`ChooseLockGenericController.java:176-179`).
     */
    fun isScreenLockEnabled(
        kind: ScreenLockKind,
        credentialsDisabledForUser: Boolean,
        adminCredType: Int,
        aggregatedComplexity: Int,
    ): Boolean {
        if (credentialsDisabledForUser) return false
        return kind.maxQuality >= upgradeQuality(
            PASSWORD_QUALITY_UNSPECIFIED,
            adminCredType,
            aggregatedComplexity,
        )
    }

    data class PasswordRequirementSpec(
        val minLength: Int = MIN_LOCK_PASSWORD_SIZE,
        val minLetters: Int = 0,
        val minUpperCase: Int = 0,
        val minLowerCase: Int = 0,
        val minNumeric: Int = 0,
        val minSymbols: Int = 0,
        val minNonLetter: Int = 0,
        val minNonNumeric: Int = 0,
        val maxSequenceLength: Int = Int.MAX_VALUE,
        val adminCredType: Int = CREDENTIAL_TYPE_NONE,
        val minComplexity: Int = PASSWORD_COMPLEXITY_NONE,
    )

    data class ValidationIssue(
        val errorCode: Int,
        val requirement: Int = 0,
    )

    /**
     * Pure-JVM port of AOSP `PasswordMetrics.validateCredential` / `validatePasswordMetrics`
     * (`frameworks/base/core/java/android/app/admin/PasswordMetrics.java:537-690`).
     * Used in pure-JVM tests and as fallback reference; production Android code also invokes
     * `PasswordMetrics.validateCredential` directly via `SecurityPlatformBridge`.
     */
    fun validatePinOrPasswordPure(
        input: CharSequence,
        isAlphaMode: Boolean,
        spec: PasswordRequirementSpec = PasswordRequirementSpec(),
        recentlyUsed: Boolean = false,
    ): List<ValidationIssue> {
        val issues = ArrayList<ValidationIssue>()

        // Control chars / non-ASCII check matching LockscreenCredential.hasInvalidChars
        for (i in 0 until input.length) {
            val c = input[i].code
            if (c < 32 || c > 126) {
                return listOf(ValidationIssue(ERR_CONTAINS_INVALID_CHARACTERS, 0))
            }
        }

        val credType = if (isAlphaMode) CREDENTIAL_TYPE_PASSWORD else CREDENTIAL_TYPE_PIN
        val complexity = sanitizeComplexityLevel(spec.minComplexity)

        // Credential type floor
        if (credType < spec.adminCredType) {
            return listOf(ValidationIssue(ERR_WEAK_CREDENTIAL_TYPE, 0))
        }

        var letters = 0
        var upper = 0
        var lower = 0
        var numeric = 0
        var symbols = 0
        var nonLetter = 0
        var nonNumeric = 0
        for (i in 0 until input.length) {
            val ch = input[i]
            when {
                ch in 'A'..'Z' -> {
                    letters++
                    upper++
                    nonNumeric++
                }
                ch in 'a'..'z' -> {
                    letters++
                    lower++
                    nonNumeric++
                }
                ch in '0'..'9' -> {
                    numeric++
                    nonLetter++
                }
                else -> {
                    symbols++
                    nonLetter++
                    nonNumeric++
                }
            }
        }

        if (!isAlphaMode && nonNumeric > 0) {
            return listOf(ValidationIssue(ERR_CONTAINS_INVALID_CHARACTERS, 0))
        }

        if (input.length > MAX_PASSWORD_LENGTH) {
            issues += ValidationIssue(ERR_TOO_LONG, MAX_PASSWORD_LENGTH)
        }

        // Complexity buckets matching PasswordMetrics.ComplexityBucket:
        // LOW: min length 4 (pin or password)
        // MEDIUM: PIN ordered-no-seq len >= 4; password (letters/alphanum) len >= 4, all-numeric >= 4 no-seq
        // HIGH: PIN ordered-no-seq len >= 8; password with non-numeric len >= 6, all-numeric >= 8 no-seq
        val bucketMinLen = when (complexity) {
            PASSWORD_COMPLEXITY_HIGH -> if (!isAlphaMode) 8 else 6
            PASSWORD_COMPLEXITY_MEDIUM -> 4
            PASSWORD_COMPLEXITY_LOW -> 4
            else -> MIN_LOCK_PASSWORD_SIZE
        }
        val bucketMaxSeq = when (complexity) {
            PASSWORD_COMPLEXITY_HIGH, PASSWORD_COMPLEXITY_MEDIUM -> 3
            else -> Int.MAX_VALUE
        }
        val effectiveMinLen = max(MIN_LOCK_PASSWORD_SIZE, max(spec.minLength, bucketMinLen))
            .coerceAtMost(MAX_PASSWORD_LENGTH)
        val effectiveMaxSeq = minOf(spec.maxSequenceLength, bucketMaxSeq)

        if (input.length < effectiveMinLen) {
            issues += ValidationIssue(ERR_TOO_SHORT, effectiveMinLen)
        }
        if (isAlphaMode && nonNumeric == 0 &&
            spec.minNonNumeric == 0 &&
            spec.minLetters == 0 &&
            spec.minLowerCase == 0 &&
            spec.minUpperCase == 0 &&
            spec.minSymbols == 0
        ) {
            val allNumericMinLen = if (complexity == PASSWORD_COMPLEXITY_HIGH) 8 else 4
            if (input.length < allNumericMinLen && effectiveMinLen < allNumericMinLen) {
                issues += ValidationIssue(ERR_TOO_SHORT_WHEN_ALL_NUMERIC, allNumericMinLen)
            }
        }
        if (effectiveMaxSeq != Int.MAX_VALUE && maxLengthSequence(input) > effectiveMaxSeq) {
            issues += ValidationIssue(ERR_CONTAINS_SEQUENCE, 0)
        }
        if (letters < spec.minLetters) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_LETTERS, spec.minLetters)
        }
        if (upper < spec.minUpperCase) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_UPPER_CASE, spec.minUpperCase)
        }
        if (lower < spec.minLowerCase) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_LOWER_CASE, spec.minLowerCase)
        }
        if (numeric < spec.minNumeric) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_DIGITS, spec.minNumeric)
        }
        if (symbols < spec.minSymbols) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_SYMBOLS, spec.minSymbols)
        }
        if (nonLetter < spec.minNonLetter) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_NON_LETTER, spec.minNonLetter)
        }
        if (nonNumeric < spec.minNonNumeric) {
            issues += ValidationIssue(ERR_NOT_ENOUGH_NON_DIGITS, spec.minNonNumeric)
        }

        if (issues.isEmpty() && recentlyUsed) {
            issues += ValidationIssue(ERR_RECENTLY_USED, 0)
        }
        return issues
    }

    /**
     * Exact port of `PasswordMetrics.maxLengthSequence(byte[])`
     * (`frameworks/base/core/java/android/app/admin/PasswordMetrics.java:301-355`):
     * finds the longest run of ascending, descending, or repeated characters of the same category.
     */
    fun maxLengthSequence(input: CharSequence): Int {
        if (input.isEmpty()) return 0
        var prevChar = input[0]
        var prevCategory = categoryChar(prevChar)
        var diff = 0
        var hasDiff = false
        var maxLength = 0
        var startSequence = 0
        for (cur in 1 until input.length) {
            val currentChar = input[cur]
            val category = categoryChar(currentChar)
            val currentDiff = currentChar.code - prevChar.code
            if (category != prevCategory || abs(currentDiff) > maxDiffCategory(category)) {
                maxLength = max(maxLength, cur - startSequence)
                startSequence = cur
                hasDiff = false
                prevCategory = category
            } else {
                if (hasDiff && currentDiff != diff) {
                    maxLength = max(maxLength, cur - startSequence)
                    startSequence = cur - 1
                }
                diff = currentDiff
                hasDiff = true
            }
            prevChar = currentChar
        }
        return max(maxLength, input.length - startSequence)
    }

    private fun categoryChar(c: Char): Int = when {
        c in 'a'..'z' -> 0
        c in 'A'..'Z' -> 1
        c in '0'..'9' -> 2
        else -> 3
    }

    private fun maxDiffCategory(category: Int): Int = when (category) {
        0, 1 -> 1
        2 -> 10
        else -> 0
    }

    /**
     * Formats an AOSP `PasswordValidationError` into the exact AOSP Settings string
     * (`ChooseLockPassword.java:1049-1135`, `packages/apps/Settings/res/values/strings.xml`).
     */
    fun formatValidationError(
        errorCode: Int,
        requirement: Int,
        isAlphaMode: Boolean,
        includeAutoConfirmHint: Boolean = true,
    ): String = when (errorCode) {
        ERR_CONTAINS_INVALID_CHARACTERS -> "This can’t include an invalid character"
        ERR_NOT_ENOUGH_UPPER_CASE ->
            if (requirement == 1) "Must contain at least 1 uppercase letter"
            else "Must contain at least $requirement uppercase letters"
        ERR_NOT_ENOUGH_LOWER_CASE ->
            if (requirement == 1) "Must contain at least 1 lowercase letter"
            else "Must contain at least $requirement lowercase letters"
        ERR_NOT_ENOUGH_LETTERS ->
            if (requirement == 1) "Must contain at least 1 letter"
            else "Must contain at least $requirement letters"
        ERR_NOT_ENOUGH_DIGITS ->
            if (requirement == 1) "Must contain at least 1 numerical digit"
            else "Must contain at least $requirement numerical digits"
        ERR_NOT_ENOUGH_SYMBOLS ->
            if (requirement == 1) "Must contain at least 1 special symbol"
            else "Must contain at least $requirement special symbols"
        ERR_NOT_ENOUGH_NON_LETTER ->
            if (requirement == 1) "Must contain at least 1 non-letter character"
            else "Must contain at least $requirement non-letter characters"
        ERR_NOT_ENOUGH_NON_DIGITS ->
            if (requirement == 1) "Must contain at least 1 non-numerical character"
            else "Must contain at least $requirement non-numerical characters"
        ERR_TOO_SHORT -> {
            if (isAlphaMode) {
                if (requirement == 1) "Must contain at least 1 character"
                else "Must be at least $requirement characters"
            } else if (includeAutoConfirmHint && requirement < MIN_AUTO_PIN_CONFIRM_LENGTH) {
                if (requirement == 1) {
                    "PIN must contain at least 1 digit, but a $MIN_AUTO_PIN_CONFIRM_LENGTH-digit PIN is recommended for added security"
                } else {
                    "PIN must contain at least $requirement digits, but a $MIN_AUTO_PIN_CONFIRM_LENGTH-digit PIN is recommended for added security"
                }
            } else {
                if (requirement == 1) "PIN must contain at least 1 digit"
                else "PIN must be at least $requirement digits"
            }
        }
        ERR_TOO_SHORT_WHEN_ALL_NUMERIC ->
            if (requirement == 1) "If using only numbers, must be at least 1 digit"
            else "If using only numbers, must be at least $requirement digits"
        ERR_TOO_LONG -> {
            val limitPlusOne = requirement + 1
            if (isAlphaMode) "Must be fewer than $limitPlusOne characters"
            else "Must be fewer than $limitPlusOne digits"
        }
        ERR_CONTAINS_SEQUENCE ->
            if (isAlphaMode) "Ascending, descending, or repeated sequence of characters isn’t allowed"
            else "Ascending, descending, or repeated sequence of digits isn’t allowed"
        ERR_RECENTLY_USED ->
            if (isAlphaMode) "Device admin doesn’t allow using a recent password"
            else "Device admin doesn’t allow using a recent PIN"
        ERR_WEAK_CREDENTIAL_TYPE ->
            "This lock type doesn’t meet your admin’s security requirements"
        else -> "Invalid credential"
    }

    /**
     * Adds a cell (0..8 on a 3x3 grid) to an in-progress pattern, automatically inserting any
     * skipped intermediate cell (e.g., 0 -> 2 inserts 1; 0 -> 8 inserts 4) matching AOSP
     * `LockPatternView.detectAndAddHit` (`frameworks/base/core/java/com/android/internal/widget/LockPatternView.java`).
     */
    fun appendPatternCell(existing: List<Int>, nextCell: Int): List<Int> {
        if (nextCell !in 0..8 || nextCell in existing) return existing
        if (existing.isEmpty()) return listOf(nextCell)
        val last = existing.last()
        val lastRow = last / 3
        val lastCol = last % 3
        val nextRow = nextCell / 3
        val nextCol = nextCell % 3
        val dRow = nextRow - lastRow
        val dCol = nextCol - lastCol
        val out = ArrayList<Int>(existing.size + 2)
        out.addAll(existing)
        if ((abs(dRow) == 2 && dCol == 0) ||
            (dRow == 0 && abs(dCol) == 2) ||
            (abs(dRow) == 2 && abs(dCol) == 2)
        ) {
            val midRow = (lastRow + nextRow) / 2
            val midCol = (lastCol + nextCol) / 2
            val midCell = midRow * 3 + midCol
            if (midCell !in out) {
                out.add(midCell)
            }
        }
        out.add(nextCell)
        return out
    }

    /**
     * Validates a 3x3 lock pattern against AOSP's minimum length (`MIN_LOCK_PATTERN_SIZE = 4`)
     * and distinct-cell invariant.
     */
    fun isPatternValid(cells: List<Int>): Boolean =
        cells.size >= MIN_LOCK_PATTERN_SIZE &&
            cells.all { it in 0..8 } &&
            cells.distinct().size == cells.size

    fun patternTooShortMessage(): String =
        "Connect at least $MIN_LOCK_PATTERN_SIZE dots. Try again."

    /**
     * Warning message when removing a secure screen lock (switching to None or Swipe),
     * matching `ChooseLockGeneric.java:1182-1199`.
     */
    fun removeScreenLockWarningMessage(hasFingerprints: Boolean): String = if (hasFingerprints) {
        "If you remove your screen lock, Fingerprint Unlock will be turned off. Your data may be easier for others to access.\n\n" +
            "Features and apps that require authentication, like theft protection, your wallet, or tap to pay, may not work properly."
    } else {
        "If you remove your screen lock, your data may be easier for others to access.\n\n" +
            "Features and apps that require authentication may not work properly. These may include theft protection, your wallet, or tap to pay."
    }

    /**
     * Formats Device unlock summary on `SetSecurity` and `SetMain` accurately from the real
     * lock type and enrolled fingerprint count.
     */
    fun formatDeviceUnlockSummary(
        lockKind: ScreenLockKind,
        hasFingerprintHardware: Boolean,
        enrolledFingerprints: Int,
    ): String = when {
        lockKind.isSecure && hasFingerprintHardware && enrolledFingerprints > 0 ->
            "${lockKind.title} and fingerprint"
        lockKind.isSecure -> lockKind.title
        lockKind == ScreenLockKind.SWIPE -> "Swipe"
        else -> "None"
    }

    /**
     * Formats the Screen lock row subtitle on `SettingsLockScreen`.
     */
    fun formatScreenLockSubtitle(lockKind: ScreenLockKind): String = lockKind.title

    /**
     * Formats lockout countdown text matching AOSP `ConfirmLockPassword` / `ConfirmLockPattern`.
     */
    fun formatLockoutCountdown(remainingMs: Long): String {
        val secs = ceil(remainingMs.coerceAtLeast(0L) / 1000.0).toInt().coerceAtLeast(1)
        return if (secs == 1) "Try again in 1 second" else "Try again in $secs seconds"
    }

    /**
     * Enrollment stage matching `FingerprintEnrollEnrolling.java:552-667,773-786`.
     */
    enum class UdfpsEnrollStage(
        val title: String,
        val description: String,
    ) {
        UNKNOWN(
            "Touch & hold the fingerprint sensor",
            "Keep your fingerprint flat on the sensor until you feel a vibration",
        ),
        CENTER(
            "Lift, then touch again",
            "Keep your fingerprint flat on the sensor until you feel a vibration",
        ),
        GUIDED(
            "Lift, then touch again",
            "Keep lifting your finger to add the different parts of your fingerprint",
        ),
        FINGERTIP(
            "Place the tip of your finger on the sensor",
            "Keep lifting your finger to add the different parts of your fingerprint",
        ),
        LEFT_EDGE(
            "Place the left edge of your finger",
            "Place the side of your fingerprint on the sensor and hold, then switch to the other side",
        ),
        RIGHT_EDGE(
            "Place the right edge of your finger",
            "Place the side of your fingerprint on the sensor and hold, then switch to the other side",
        ),
    }

    val DEFAULT_UDFPS_STAGE_THRESHOLDS: List<Float> = listOf(0.25f, 0.5f, 0.75f, 0.875f)

    /**
     * Resolves the current UDFPS enrollment stage from total/remaining steps and device thresholds
     * (`config_udfps_enroll_stage_thresholds`, `[0.25, 0.5, 0.75, 0.875]` on macan), matching
     * `FingerprintEnrollEnrolling.getCurrentStage` (`FingerprintEnrollEnrolling.java:773-787,813-825`).
     */
    fun udfpsEnrollStage(
        totalSteps: Int,
        remainingSteps: Int,
        thresholds: List<Float> = DEFAULT_UDFPS_STAGE_THRESHOLDS,
    ): UdfpsEnrollStage {
        if (totalSteps <= 0 || remainingSteps < 0) return UdfpsEnrollStage.UNKNOWN
        val progressSteps = (totalSteps - remainingSteps).coerceIn(0, totalSteps)
        val t0 = ((thresholds.getOrNull(0) ?: 0.25f) * totalSteps).roundToInt()
        val t1 = ((thresholds.getOrNull(1) ?: 0.5f) * totalSteps).roundToInt()
        val t2 = ((thresholds.getOrNull(2) ?: 0.75f) * totalSteps).roundToInt()
        val t3 = ((thresholds.getOrNull(3) ?: 0.875f) * totalSteps).roundToInt()
        return when {
            progressSteps < t0 -> UdfpsEnrollStage.CENTER
            progressSteps < t1 -> UdfpsEnrollStage.GUIDED
            progressSteps < t2 -> UdfpsEnrollStage.FINGERTIP
            progressSteps < t3 -> UdfpsEnrollStage.LEFT_EDGE
            else -> UdfpsEnrollStage.RIGHT_EDGE
        }
    }

    /**
     * Computes enrollment progress fraction in `0f..1f` matching
     * `FingerprintEnrollEnrolling.getProgress`.
     */
    fun enrollmentProgressFraction(totalSteps: Int, remainingSteps: Int): Float {
        if (totalSteps <= 0 || remainingSteps < 0) return 0f
        return ((totalSteps + 1 - remainingSteps).toFloat() / (totalSteps + 1).toFloat())
            .coerceIn(0f, 1f)
    }

    data class ScaledSensorRect(
        val centerX: Float,
        val centerY: Float,
        val radiusPx: Float,
    )

    /**
     * Scales physical sensor location into current display pixel coordinates, matching
     * `UdfpsEnrollEnrollingView.initUdfpsEnrollView` (`UdfpsEnrollEnrollingView.java:316-322`).
     */
    fun scaleUdfpsSensor(
        centerXPx: Int,
        centerYPx: Int,
        radiusPx: Int,
        scaleFactor: Float,
    ): ScaledSensorRect {
        val factor = if (scaleFactor.isFinite() && scaleFactor > 0f) scaleFactor else 1f
        return ScaledSensorRect(
            centerX = centerXPx * factor,
            centerY = centerYPx * factor,
            radiusPx = radiusPx * factor,
        )
    }

    /**
     * Delete confirmation text matching AOSP `FingerprintSettings.java` (`fingerprint_last_delete_message`
     * vs `fingerprint_v2_delete_message`).
     */
    fun deleteFingerprintWarning(name: String, isLastFingerprint: Boolean): String = if (isLastFingerprint) {
        "You won’t be able to use your fingerprint to unlock your phone or verify it’s you in apps."
    } else {
        "Remove “$name”? You won’t be able to unlock your phone with this fingerprint."
    }

    /**
     * Resolves public and internal security/lock/fingerprint intents into a destination route.
     */
    sealed interface ResolvedSecurityDestination {
        data object Security : ResolvedSecurityDestination
        data class ScreenLock(
            val requestedMinComplexity: Int = PASSWORD_COMPLEXITY_NONE,
            val devicePasswordRequirementOnly: Boolean = false,
            val hideInsecure: Boolean = false,
        ) : ResolvedSecurityDestination
        data object FingerprintSettings : ResolvedSecurityDestination
        data object FingerprintEnroll : ResolvedSecurityDestination
    }

    fun resolveSecurityIntent(
        action: String?,
        requestedMinComplexity: Int = PASSWORD_COMPLEXITY_NONE,
        devicePasswordRequirementOnly: Boolean = false,
    ): ResolvedSecurityDestination? = when (action) {
        SettingsActions.ACTION_SECURITY,
        ACTION_SECURITY_SETTINGS -> ResolvedSecurityDestination.Security
        SettingsActions.ACTION_SCREEN_LOCK -> ResolvedSecurityDestination.ScreenLock()
        ACTION_SET_NEW_PASSWORD -> ResolvedSecurityDestination.ScreenLock(
            requestedMinComplexity = sanitizeComplexityLevel(requestedMinComplexity),
            devicePasswordRequirementOnly = false,
        )
        ACTION_SET_NEW_PARENT_PROFILE_PASSWORD -> ResolvedSecurityDestination.ScreenLock(
            requestedMinComplexity = PASSWORD_COMPLEXITY_NONE,
            devicePasswordRequirementOnly = devicePasswordRequirementOnly,
        )
        SettingsActions.ACTION_FINGERPRINT,
        ACTION_FINGERPRINT_SETTINGS -> ResolvedSecurityDestination.FingerprintSettings
        ACTION_BIOMETRIC_ENROLL,
        ACTION_FINGERPRINT_ENROLL -> ResolvedSecurityDestination.FingerprintEnroll
        else -> null
    }
}
