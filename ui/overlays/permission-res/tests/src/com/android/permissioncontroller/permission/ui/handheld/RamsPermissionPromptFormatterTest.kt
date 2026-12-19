/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.permissioncontroller.permission.ui.handheld

import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ALLOW_ALL_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ALLOW_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ALLOW_FOREGROUND_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ALLOW_ONE_TIME_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ALLOW_SELECTED_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.ButtonRole
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.DENY_AND_DONT_ASK_AGAIN_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.DENY_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.DIALOG_WITH_FINE_LOCATION_ONLY
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.DONT_ALLOW_MORE_SELECTED_BUTTON
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.LOCATION_ACCURACY_LAYOUT
import com.android.permissioncontroller.permission.ui.handheld.RamsPermissionPromptFormatter.NO_UPGRADE_BUTTON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RamsPermissionPromptFormatterTest {

    @Test
    fun formatsStandardPermissionGroupsAsPlainSentence() {
        assertEquals(
            "Atlas Offline Maps asks to reach Location.",
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "Atlas Offline Maps",
                groupName = "android.permission-group.LOCATION",
                promptName = "LOCATION_TWO_BUTTON_FINE_HIGHLIGHT",
                isDeviceAware = false,
                fallbackMessage = "Allow Atlas Offline Maps to access this device's location?",
            ),
        )
        assertEquals(
            "Signal asks to reach Camera.",
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "Signal",
                groupName = "android.permission-group.CAMERA",
                promptName = "ONE_TIME_FG",
                isDeviceAware = false,
                fallbackMessage = "Allow Signal to take pictures and record video?",
            ),
        )
        assertEquals(
            "Notifications",
            RamsPermissionPromptFormatter.permissionLabelForGroup(
                "android.permission-group.NOTIFICATIONS",
            ),
        )
        assertEquals(
            "Allow Transit to send you notifications?",
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "Transit",
                groupName = "android.permission-group.NOTIFICATIONS",
                promptName = "BASIC",
                isDeviceAware = false,
                fallbackMessage = "Allow Transit to send you notifications?",
            ),
        )
        assertEquals(
            "Allow Transit to send you notifications?",
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "Transit",
                groupName = "android.permission-group.NOTIFICATIONS",
                promptName = "BASIC",
                isDeviceAware = false,
                fallbackMessage = "",
            ),
        )
        assertEquals(
            "K-9 Mail asks to reach People.",
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "K-9 Mail",
                groupName = "android.permission-group.CONTACTS",
                promptName = "BASIC",
                isDeviceAware = false,
                fallbackMessage = "Allow K-9 Mail to access your contacts?",
            ),
        )
    }

    @Test
    fun preservesFallbackForSpecialScopeAndRemoteDevicePrompts() {
        val fineUpgrade = "Change Maps's location access from approximate to precise?"
        assertEquals(
            fineUpgrade,
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "Maps",
                groupName = "android.permission-group.LOCATION",
                promptName = "LOCATION_FINE_UPGRADE",
                isDeviceAware = false,
                fallbackMessage = fineUpgrade,
            ),
        )

        val remotePrompt = "Allow App to access My Laptop's camera?"
        assertEquals(
            remotePrompt,
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "App",
                groupName = "android.permission-group.CAMERA",
                promptName = "ONE_TIME_FG",
                isDeviceAware = true,
                fallbackMessage = remotePrompt,
            ),
        )

        val customPrompt = "Allow App to use custom vendor sensor?"
        assertNull(RamsPermissionPromptFormatter.permissionLabelForGroup("com.example.CUSTOM"))
        assertEquals(
            customPrompt,
            RamsPermissionPromptFormatter.formatRequestSentence(
                appLabel = "App",
                groupName = "com.example.CUSTOM",
                promptName = "BASIC",
                isDeviceAware = false,
                fallbackMessage = customPrompt,
            ),
        )
    }

    @Test
    fun resolvesTwoButtonBasicPromptToRefuseLeftAndAllowRight() {
        val buttons = BooleanArray(15)
        buttons[ALLOW_BUTTON] = true
        buttons[DENY_BUTTON] = true
        val plan = RamsPermissionPromptFormatter.resolveButtonPlan(buttons, BooleanArray(6))

        assertEquals(DENY_BUTTON, plan.leftDenyButtonIndex)
        assertEquals(ButtonRole.REFUSE, plan.leftDenyRole)
        assertEquals(ALLOW_BUTTON, plan.rightAllowButtonIndex)
        assertEquals(ButtonRole.ALLOW, plan.rightAllowRole)
        assertEquals(-1, plan.secondaryAllowButtonIndex)
        assertEquals(ButtonRole.NONE, plan.secondaryAllowRole)
    }

    @Test
    fun resolvesOneTimeForegroundPromptWithWhileUsingAndSecondaryOneTime() {
        val buttons = BooleanArray(15)
        buttons[ALLOW_FOREGROUND_BUTTON] = true
        buttons[ALLOW_ONE_TIME_BUTTON] = true
        buttons[DENY_AND_DONT_ASK_AGAIN_BUTTON] = true
        val plan = RamsPermissionPromptFormatter.resolveButtonPlan(buttons, BooleanArray(6))

        assertEquals(DENY_AND_DONT_ASK_AGAIN_BUTTON, plan.leftDenyButtonIndex)
        assertEquals(ButtonRole.REFUSE, plan.leftDenyRole)
        assertEquals(ALLOW_FOREGROUND_BUTTON, plan.rightAllowButtonIndex)
        assertEquals(ButtonRole.WHILE_USING, plan.rightAllowRole)
        assertEquals(ALLOW_ONE_TIME_BUTTON, plan.secondaryAllowButtonIndex)
        assertEquals(ButtonRole.ONE_TIME, plan.secondaryAllowRole)
    }

    @Test
    fun resolvesFineLocationUpgradePromptLabelsAccurately() {
        val buttons = BooleanArray(15)
        buttons[ALLOW_FOREGROUND_BUTTON] = true
        buttons[ALLOW_ONE_TIME_BUTTON] = true
        buttons[DENY_BUTTON] = true
        val loc = BooleanArray(6)
        loc[LOCATION_ACCURACY_LAYOUT] = true
        loc[DIALOG_WITH_FINE_LOCATION_ONLY] = true
        val plan = RamsPermissionPromptFormatter.resolveButtonPlan(buttons, loc)

        assertEquals(ButtonRole.KEEP_APPROXIMATE, plan.leftDenyRole)
        assertEquals(ButtonRole.PRECISE_LOCATION, plan.rightAllowRole)
        assertEquals(ButtonRole.ONE_TIME, plan.secondaryAllowRole)
    }

    @Test
    fun resolvesSelectPhotosAndBackgroundUpgradeSettingsLinkPrompts() {
        val photoButtons = BooleanArray(15)
        photoButtons[ALLOW_ALL_BUTTON] = true
        photoButtons[ALLOW_SELECTED_BUTTON] = true
        photoButtons[DONT_ALLOW_MORE_SELECTED_BUTTON] = true
        val photoPlan = RamsPermissionPromptFormatter.resolveButtonPlan(photoButtons, BooleanArray(6))
        assertEquals(ButtonRole.DONT_SELECT_MORE, photoPlan.leftDenyRole)
        assertEquals(ButtonRole.ALLOW_ALL, photoPlan.rightAllowRole)
        assertEquals(ButtonRole.SELECT_PHOTOS, photoPlan.secondaryAllowRole)

        val bgUpgradeButtons = BooleanArray(15)
        bgUpgradeButtons[NO_UPGRADE_BUTTON] = true
        val bgPlan = RamsPermissionPromptFormatter.resolveButtonPlan(bgUpgradeButtons, BooleanArray(6))
        assertEquals(NO_UPGRADE_BUTTON, bgPlan.leftDenyButtonIndex)
        assertEquals(ButtonRole.KEEP_CURRENT, bgPlan.leftDenyRole)
        assertEquals(-1, bgPlan.rightAllowButtonIndex)
        assertEquals(ButtonRole.NONE, bgPlan.rightAllowRole)
    }
}
