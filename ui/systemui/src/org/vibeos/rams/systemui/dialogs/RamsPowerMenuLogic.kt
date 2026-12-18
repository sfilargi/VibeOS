/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.systemui.dialogs

import org.vibeos.rams.design.RamsSpec

/** Actions exposed by the RamsOS Power menu (`GlobalActions`). */
enum class PowerAction(val label: String) {
    RESTART("Restart"),
    LOCK_NOW("Lock now"),
    EMERGENCY_CALL("Emergency call"),
    POWER_OFF("Power off"),
}

/** Resolved button slot specification for [RamsPowerMenu]. */
data class PowerSlotSpec(
    val action: PowerAction,
    val colorArgb: Long,
    val isMain: Boolean,
)

/**
 * Immutable input state for the RamsOS Power menu (`GlobalActions`).
 *
 * Security-relevant flags mirror AOSP `GlobalActionsDialogLite`:
 *  - [showLockNow]: only true when the device is provisioned, unlocked, and has a secure lock
 *    credential (PIN, password, or pattern).
 *  - [showEmergencyCall]: true when the device supports emergency calling.
 *  - [actionInProgress]: non-null during `GlobalActionsComponent.handleShowShutdownUi`
 *    (`PowerAction.POWER_OFF` or `PowerAction.RESTART`), replacing buttons with an honest
 *    plain-sentence status line and zero spinner.
 */
data class RamsPowerMenuState(
    val showLockNow: Boolean = true,
    val showEmergencyCall: Boolean = true,
    val actionInProgress: PowerAction? = null,
    val showFindMyDevice: Boolean = false,
    val findMyDeviceStatus: String = "On",
)

/**
 * Resolved slot-map layout for [RamsPowerMenu].
 *
 * Enforces every binding rule in `DESIGN-RULES.md`:
 *  - At most one filled `main = true` button per screen (`Power off`, filled red at Footer left).
 *  - Footer right never holds a red act or a second filled `main = true` button.
 *  - PairRow above the footer holds two equal 183.5 dp buttons, or one at the left.
 */
data class PowerMenuLayout(
    val title: String,
    val showClose: Boolean,
    val pairLeft: PowerSlotSpec?,
    val pairRight: PowerSlotSpec?,
    val footerLeft: PowerSlotSpec?,
    val footerRight: PowerSlotSpec?,
    val statusMessage: String?,
) {
    val allSlots: List<PowerSlotSpec>
        get() = listOfNotNull(pairLeft, pairRight, footerLeft, footerRight)

    val filledMainCount: Int
        get() = allSlots.count { it.isMain }
}

/** Pure-JVM slot-map and policy logic for the RamsOS Power menu. */
object RamsPowerMenuLogic {
    const val TITLE: String = "Power"
    const val SHUTTING_DOWN_MESSAGE: String = "Turning off\u2026"
    const val RESTARTING_MESSAGE: String = "Restarting\u2026"

    /** Mirrors AOSP `GlobalActionsDialogLite.shouldDisplayLockdown()`. */
    fun shouldShowLockNow(
        deviceProvisioned: Boolean,
        keyguardShowing: Boolean,
        userHasSecureLock: Boolean,
    ): Boolean = deviceProvisioned && !keyguardShowing && userHasSecureLock

    /** Mirrors AOSP `GlobalActionsDialogLite.shouldDisplayEmergency()`. */
    fun shouldShowEmergencyCall(
        hasTelephony: Boolean,
        emergencyAffordanceNeeded: Boolean = false,
    ): Boolean = hasTelephony || emergencyAffordanceNeeded

    fun resolveLayout(state: RamsPowerMenuState): PowerMenuLayout {
        when (state.actionInProgress) {
            PowerAction.POWER_OFF -> return PowerMenuLayout(
                title = TITLE,
                showClose = false,
                pairLeft = null,
                pairRight = null,
                footerLeft = null,
                footerRight = null,
                statusMessage = SHUTTING_DOWN_MESSAGE,
            )
            PowerAction.RESTART -> return PowerMenuLayout(
                title = TITLE,
                showClose = false,
                pairLeft = null,
                pairRight = null,
                footerLeft = null,
                footerRight = null,
                statusMessage = RESTARTING_MESSAGE,
            )
            else -> Unit
        }

        val restart = PowerSlotSpec(
            action = PowerAction.RESTART,
            colorArgb = RamsSpec.INK,
            isMain = false,
        )
        val powerOff = PowerSlotSpec(
            action = PowerAction.POWER_OFF,
            colorArgb = RamsSpec.RED,
            isMain = true,
        )
        val lockNow = PowerSlotSpec(
            action = PowerAction.LOCK_NOW,
            colorArgb = RamsSpec.INK,
            isMain = false,
        )
        val emergencyCall = PowerSlotSpec(
            action = PowerAction.EMERGENCY_CALL,
            colorArgb = RamsSpec.INK,
            isMain = false,
        )

        val pairRight: PowerSlotSpec?
        val footerRight: PowerSlotSpec?
        when {
            state.showLockNow && state.showEmergencyCall -> {
                pairRight = lockNow
                footerRight = emergencyCall
            }
            state.showLockNow -> {
                pairRight = lockNow
                footerRight = null
            }
            state.showEmergencyCall -> {
                pairRight = emergencyCall
                footerRight = null
            }
            else -> {
                pairRight = null
                footerRight = null
            }
        }

        return PowerMenuLayout(
            title = TITLE,
            showClose = true,
            pairLeft = restart,
            pairRight = pairRight,
            footerLeft = powerOff,
            footerRight = footerRight,
            statusMessage = null,
        )
    }
}
