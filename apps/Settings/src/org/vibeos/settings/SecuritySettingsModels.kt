/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

/**
 * UI state models for native VibeOS v5 Screen lock and Fingerprint Settings pages
 * (`v36-native-security`).
 *
 * Security invariant: no UI model in this file ever holds a raw credential string,
 * `LockscreenCredential`, or Gatekeeper HAT. Credentials live strictly inside
 * `SecurityBackendRepository`'s zeroizable session.
 */

/** Why the user is being asked to confirm their existing screen lock credential. */
enum class SecurityConfirmPurpose {
    OPEN_SCREEN_LOCK,
    OPEN_FINGERPRINT_SETTINGS,
    START_FINGERPRINT_ENROLL,
}

/** One option in the Choose screen lock list (`ChooseLockGeneric`). */
data class ScreenLockOptionUi(
    val kind: SecuritySettingsLogic.ScreenLockKind,
    val title: String,
    val subtitle: String? = null,
    val selected: Boolean = false,
    val enabled: Boolean = true,
)

/** State for `SetConfirmCredentialScreen` (`ConfirmLockPassword` / `ConfirmLockPattern`). */
data class ConfirmCredentialUiState(
    val currentKind: SecuritySettingsLogic.ScreenLockKind = SecuritySettingsLogic.ScreenLockKind.PIN,
    val title: String = "Enter your device PIN",
    val subtitle: String = "Confirm your current screen lock to continue",
    val verifying: Boolean = false,
    val errorMessage: String? = null,
    val lockoutRemainingMs: Long = 0L,
    val failedAttempts: Int = 0,
)

/** State for `SetScreenLockScreen` (`ChooseLockGeneric`). */
data class ScreenLockPickerUiState(
    val currentKind: SecuritySettingsLogic.ScreenLockKind = SecuritySettingsLogic.ScreenLockKind.SWIPE,
    val options: List<ScreenLockOptionUi> = emptyList(),
    val hasEnrolledFingerprints: Boolean = false,
    val isRestrictedByAdmin: Boolean = false,
    val footerNotice: String? = null,
    val showVisiblePatternToggle: Boolean = false,
    val visiblePatternOn: Boolean = true,
    val showEnhancedPinPrivacyToggle: Boolean = false,
    val enhancedPinPrivacyOn: Boolean = false,
    val showAutoPinConfirmToggle: Boolean = false,
    val autoPinConfirmOn: Boolean = false,
    val showPowerButtonLocksToggle: Boolean = false,
    val powerButtonLocksOn: Boolean = true,
    val lockAfterChoice: Int = 0,
    val forFingerprintSetup: Boolean = false,
    val requestedMinComplexity: Int = SecuritySettingsLogic.PASSWORD_COMPLEXITY_NONE,
    val devicePasswordRequirementOnly: Boolean = false,
)

/** Two-step stage for setting a new PIN or Password (`ChooseLockPassword`). */
enum class ChooseSecretStage {
    ENTER,
    CONFIRM,
    CONFIRM_MISMATCH,
}

/** State for `SetChoosePinPasswordScreen` (`ChooseLockPassword`). */
data class ChoosePinPasswordUiState(
    val isAlphaMode: Boolean = false,
    val stage: ChooseSecretStage = ChooseSecretStage.ENTER,
    val validationMessages: List<String> = emptyList(),
    val isCurrentInputValid: Boolean = false,
    val showAutoPinConfirmOption: Boolean = false,
    val autoPinConfirmChecked: Boolean = false,
    val saving: Boolean = false,
    val forFingerprintSetup: Boolean = false,
    val errorMessage: String? = null,
)

/** Two-step stage for drawing and confirming a new Pattern (`ChooseLockPattern`). */
enum class ChoosePatternStage {
    DRAW,
    TOO_SHORT,
    FIRST_VALID,
    CONFIRM,
    CONFIRM_MISMATCH,
    CONFIRMED,
}

/** State for `SetChoosePatternScreen` (`ChooseLockPattern`). */
data class ChoosePatternUiState(
    val stage: ChoosePatternStage = ChoosePatternStage.DRAW,
    val saving: Boolean = false,
    val forFingerprintSetup: Boolean = false,
    val errorMessage: String? = null,
)

/** One enrolled fingerprint record (`FingerprintSettings`). */
data class FingerprintEntryUi(
    val biometricId: Int,
    val groupId: Int,
    val deviceId: Long,
    val name: String,
    val removing: Boolean = false,
)

/** Physical sensor geometry and capabilities (`FingerprintSensorPropertiesInternal`). */
data class FingerprintSensorInfoUi(
    val sensorId: Int = 0,
    val isUdfps: Boolean = false,
    val isUltrasonic: Boolean = false,
    val isOptical: Boolean = false,
    val isSideFps: Boolean = false,
    val centerXPx: Int = 0,
    val centerYPx: Int = 0,
    val radiusPx: Int = 0,
    val scaleFactor: Float = 1f,
    val naturalWidthPx: Int = 1272,
    val naturalHeightPx: Int = 2800,
    val maxTemplates: Int = 5,
    val stageThresholds: List<Float> = SecuritySettingsLogic.DEFAULT_UDFPS_STAGE_THRESHOLDS,
    val supportsScreenOffUdfps: Boolean = false,
)

/** State for `SetFingerprintSettingsScreen` (`FingerprintSettings`). */
data class FingerprintSettingsUiState(
    val hasHardware: Boolean = false,
    val sensor: FingerprintSensorInfoUi = FingerprintSensorInfoUi(),
    val fingerprints: List<FingerprintEntryUi> = emptyList(),
    val canAddFingerprint: Boolean = false,
    val addSubtitle: String? = null,
    val adminDisabled: Boolean = false,
    val hasActiveToken: Boolean = false,
    val keyguardUnlockOn: Boolean = true,
    val appVerifyOn: Boolean = true,
    val showScreenOffUdfpsToggle: Boolean = false,
    val screenOffUdfpsOn: Boolean = false,
    val errorMessage: String? = null,
)

/** Steps of the native v5 fingerprint enrollment flow. */
enum class FingerprintEnrollStep {
    INTRO,
    FIND_SENSOR,
    ENROLLING,
    FINISH,
    ERROR,
}

/** State for `SetFingerprintEnrollScreen` (`FingerprintEnroll*`). */
data class FingerprintEnrollUiState(
    val step: FingerprintEnrollStep = FingerprintEnrollStep.INTRO,
    val sensor: FingerprintSensorInfoUi = FingerprintSensorInfoUi(),
    val totalSteps: Int = -1,
    val remainingSteps: Int = -1,
    val progressFraction: Float = 0f,
    val stageTitle: String = SecuritySettingsLogic.UdfpsEnrollStage.UNKNOWN.title,
    val stageDescription: String = SecuritySettingsLogic.UdfpsEnrollStage.UNKNOWN.description,
    val helpMessage: String? = null,
    val errorMessage: String? = null,
    val overlayShown: Boolean = false,
    val pointerDown: Boolean = false,
    val canAddAnother: Boolean = false,
    val enrolledCount: Int = 0,
)
