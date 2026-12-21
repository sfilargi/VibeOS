/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for [SecuritySettingsLogic] (screen lock types, AOSP complexity/policy
 * rules, validation error wording, pattern dot interpolation, UDFPS enrollment stages & scaling,
 * and intent routing).
 */
class SecuritySettingsLogicTest {

    @Test
    fun currentLockKindMapsDisabledAndStoredQualities() {
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.NONE,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = true,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_UNSPECIFIED,
            ),
        )
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.SWIPE,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = false,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_UNSPECIFIED,
            ),
        )
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.PATTERN,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = false,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_SOMETHING,
            ),
        )
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.PIN,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = false,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_NUMERIC,
            ),
        )
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.PIN,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = false,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_NUMERIC_COMPLEX,
            ),
        )
        assertEquals(
            SecuritySettingsLogic.ScreenLockKind.PASSWORD,
            SecuritySettingsLogic.currentLockKind(
                isLockScreenDisabled = false,
                storedQuality = SecuritySettingsLogic.PASSWORD_QUALITY_ALPHANUMERIC,
            ),
        )
    }

    @Test
    fun screenLockVisibilityAndAdminEnablementMatchAospController() {
        // Managed profile hides None & Swipe
        assertFalse(
            SecuritySettingsLogic.isScreenLockVisible(
                kind = SecuritySettingsLogic.ScreenLockKind.NONE,
                hideInsecure = false,
                isManagedProfile = true,
                hasSecureLockScreen = true,
            ),
        )
        assertFalse(
            SecuritySettingsLogic.isScreenLockVisible(
                kind = SecuritySettingsLogic.ScreenLockKind.SWIPE,
                hideInsecure = false,
                isManagedProfile = true,
                hasSecureLockScreen = true,
            ),
        )
        assertTrue(
            SecuritySettingsLogic.isScreenLockVisible(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                hideInsecure = true,
                isManagedProfile = false,
                hasSecureLockScreen = true,
            ),
        )

        // Medium complexity disables None, Swipe, Pattern; allows PIN and Password
        assertFalse(
            SecuritySettingsLogic.isScreenLockEnabled(
                kind = SecuritySettingsLogic.ScreenLockKind.PATTERN,
                credentialsDisabledForUser = false,
                adminCredType = SecuritySettingsLogic.CREDENTIAL_TYPE_NONE,
                aggregatedComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_MEDIUM,
            ),
        )
        assertTrue(
            SecuritySettingsLogic.isScreenLockEnabled(
                kind = SecuritySettingsLogic.ScreenLockKind.PIN,
                credentialsDisabledForUser = false,
                adminCredType = SecuritySettingsLogic.CREDENTIAL_TYPE_NONE,
                aggregatedComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_MEDIUM,
            ),
        )
        assertTrue(
            SecuritySettingsLogic.isScreenLockEnabled(
                kind = SecuritySettingsLogic.ScreenLockKind.PASSWORD,
                credentialsDisabledForUser = false,
                adminCredType = SecuritySettingsLogic.CREDENTIAL_TYPE_NONE,
                aggregatedComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_HIGH,
            ),
        )
    }

    @Test
    fun pinAndPasswordComplexityValidationMatchesAospRules() {
        // Too-short PIN
        val shortPin = SecuritySettingsLogic.validatePinOrPasswordPure("123", isAlphaMode = false)
        assertEquals(1, shortPin.size)
        assertEquals(SecuritySettingsLogic.ERR_TOO_SHORT, shortPin[0].errorCode)
        assertEquals(4, shortPin[0].requirement)
        assertTrue(
            SecuritySettingsLogic.formatValidationError(
                shortPin[0].errorCode,
                shortPin[0].requirement,
                isAlphaMode = false,
            ).contains("at least 4 digits"),
        )

        // Medium complexity rejects ascending, descending, and repeated PIN sequences
        val medSpec = SecuritySettingsLogic.PasswordRequirementSpec(
            minComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_MEDIUM,
        )
        for (weak in listOf("1234", "4321", "1111", "0246")) {
            val errs = SecuritySettingsLogic.validatePinOrPasswordPure(weak, isAlphaMode = false, spec = medSpec)
            assertTrue("Expected sequence error for $weak", errs.any { it.errorCode == SecuritySettingsLogic.ERR_CONTAINS_SEQUENCE })
        }
        assertTrue(
            SecuritySettingsLogic.validatePinOrPasswordPure("2580", isAlphaMode = false, spec = medSpec).isEmpty(),
        )

        // High complexity requires 8-digit non-sequential PIN
        val highSpec = SecuritySettingsLogic.PasswordRequirementSpec(
            minComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_HIGH,
        )
        val shortHigh = SecuritySettingsLogic.validatePinOrPasswordPure("258014", isAlphaMode = false, spec = highSpec)
        assertTrue(shortHigh.any { it.errorCode == SecuritySettingsLogic.ERR_TOO_SHORT && it.requirement == 8 })
        assertTrue(
            SecuritySettingsLogic.validatePinOrPasswordPure("25801479", isAlphaMode = false, spec = highSpec).isEmpty(),
        )

        // Password admin metrics (uppercase, digit, symbol)
        val strictPw = SecuritySettingsLogic.PasswordRequirementSpec(
            minLength = 8,
            minUpperCase = 1,
            minNumeric = 1,
            minSymbols = 1,
        )
        val missing = SecuritySettingsLogic.validatePinOrPasswordPure("abcdefgh", isAlphaMode = true, spec = strictPw)
        assertTrue(missing.any { it.errorCode == SecuritySettingsLogic.ERR_NOT_ENOUGH_UPPER_CASE })
        assertTrue(missing.any { it.errorCode == SecuritySettingsLogic.ERR_NOT_ENOUGH_DIGITS })
        assertTrue(missing.any { it.errorCode == SecuritySettingsLogic.ERR_NOT_ENOUGH_SYMBOLS })
        assertTrue(
            SecuritySettingsLogic.validatePinOrPasswordPure("Abcdef1!", isAlphaMode = true, spec = strictPw).isEmpty(),
        )

        // Recently used check
        val recent = SecuritySettingsLogic.validatePinOrPasswordPure(
            "2580",
            isAlphaMode = false,
            recentlyUsed = true,
        )
        assertEquals(listOf(SecuritySettingsLogic.ERR_RECENTLY_USED), recent.map { it.errorCode })
    }

    @Test
    fun patternCellInterpolationAndLengthValidationMatchLockPatternView() {
        // 0 -> 2 inserts 1; 2 -> 8 inserts 5
        var cells = SecuritySettingsLogic.appendPatternCell(emptyList(), 0)
        cells = SecuritySettingsLogic.appendPatternCell(cells, 2)
        assertEquals(listOf(0, 1, 2), cells)
        assertFalse(SecuritySettingsLogic.isPatternValid(cells))

        cells = SecuritySettingsLogic.appendPatternCell(cells, 8)
        assertEquals(listOf(0, 1, 2, 5, 8), cells)
        assertTrue(SecuritySettingsLogic.isPatternValid(cells))

        // Diagonal 0 -> 8 inserts center cell 4
        val diag = SecuritySettingsLogic.appendPatternCell(listOf(0), 8)
        assertEquals(listOf(0, 4, 8), diag)

        // Re-adding existing cell is a no-op
        assertEquals(diag, SecuritySettingsLogic.appendPatternCell(diag, 4))
    }

    @Test
    fun udfpsEnrollStagesScalingAndSummariesMatchAosp() {
        // Reference UDFPS thresholds [0.25, 0.5, 0.75, 0.875] over 16 total steps
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.UNKNOWN,
            SecuritySettingsLogic.udfpsEnrollStage(-1, -1),
        )
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.CENTER,
            SecuritySettingsLogic.udfpsEnrollStage(16, 15),
        )
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.GUIDED,
            SecuritySettingsLogic.udfpsEnrollStage(16, 11),
        )
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.FINGERTIP,
            SecuritySettingsLogic.udfpsEnrollStage(16, 7),
        )
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.LEFT_EDGE,
            SecuritySettingsLogic.udfpsEnrollStage(16, 3),
        )
        assertEquals(
            SecuritySettingsLogic.UdfpsEnrollStage.RIGHT_EDGE,
            SecuritySettingsLogic.udfpsEnrollStage(16, 1),
        )

        val scaled = SecuritySettingsLogic.scaleUdfpsSensor(636, 2089, 98, 0.75f)
        assertEquals(477f, scaled.centerX, 0.01f)
        assertEquals(1566.75f, scaled.centerY, 0.01f)
        assertEquals(73.5f, scaled.radiusPx, 0.01f)

        assertEquals(
            "PIN and fingerprint",
            SecuritySettingsLogic.formatDeviceUnlockSummary(
                SecuritySettingsLogic.ScreenLockKind.PIN,
                hasFingerprintHardware = true,
                enrolledFingerprints = 2,
            ),
        )
        assertEquals(
            "Pattern",
            SecuritySettingsLogic.formatDeviceUnlockSummary(
                SecuritySettingsLogic.ScreenLockKind.PATTERN,
                hasFingerprintHardware = true,
                enrolledFingerprints = 0,
            ),
        )
        assertEquals("Try again in 30 seconds", SecuritySettingsLogic.formatLockoutCountdown(29_100L))
        assertEquals("Try again in 1 second", SecuritySettingsLogic.formatLockoutCountdown(400L))
        assertTrue(SecuritySettingsLogic.removeScreenLockWarningMessage(hasFingerprints = true).contains("Fingerprint Unlock"))
        assertFalse(SecuritySettingsLogic.removeScreenLockWarningMessage(hasFingerprints = false).contains("Fingerprint Unlock"))
    }

    @Test
    fun resolveSecurityIntentRoutesPublicAndInternalActions() {
        assertEquals(
            SecuritySettingsLogic.ResolvedSecurityDestination.Security,
            SecuritySettingsLogic.resolveSecurityIntent(SecuritySettingsLogic.ACTION_SECURITY_SETTINGS),
        )
        val setPw = SecuritySettingsLogic.resolveSecurityIntent(
            SecuritySettingsLogic.ACTION_SET_NEW_PASSWORD,
            requestedMinComplexity = SecuritySettingsLogic.PASSWORD_COMPLEXITY_HIGH,
        ) as SecuritySettingsLogic.ResolvedSecurityDestination.ScreenLock
        assertEquals(SecuritySettingsLogic.PASSWORD_COMPLEXITY_HIGH, setPw.requestedMinComplexity)

        val badComplexity = SecuritySettingsLogic.resolveSecurityIntent(
            SecuritySettingsLogic.ACTION_SET_NEW_PASSWORD,
            requestedMinComplexity = 999999,
        ) as SecuritySettingsLogic.ResolvedSecurityDestination.ScreenLock
        assertEquals(SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE, badComplexity.requestedMinComplexity)

        assertEquals(
            SecuritySettingsLogic.ResolvedSecurityDestination.FingerprintSettings,
            SecuritySettingsLogic.resolveSecurityIntent(SecuritySettingsLogic.ACTION_FINGERPRINT_SETTINGS),
        )
        assertEquals(
            SecuritySettingsLogic.ResolvedSecurityDestination.FingerprintEnroll,
            SecuritySettingsLogic.resolveSecurityIntent(SecuritySettingsLogic.ACTION_BIOMETRIC_ENROLL),
        )
        assertEquals(
            SecuritySettingsLogic.ResolvedSecurityDestination.FingerprintEnroll,
            SecuritySettingsLogic.resolveSecurityIntent(SecuritySettingsLogic.ACTION_FINGERPRINT_ENROLL),
        )
        assertNull(SecuritySettingsLogic.resolveSecurityIntent("android.intent.action.MAIN"))
    }
}
