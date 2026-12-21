/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme

/**
 * Native VibeOS v5 Settings screens closing remaining AOSP homepage destinations
 * (`v37-settings-all`):
 * - `SetDeveloperOptionsScreen` (`DevelopmentSettingsDashboardFragment`)
 * - `SetWirelessDebuggingScreen` (`AdbWirelessDebuggingFragment`)
 * - `SetEmergencySosScreen` (`EmergencyGestureSettings`)
 * - `SetResetOptionsScreen` (`ResetDashboardFragment`)
 * - `SetUsbPreferencesScreen` (`UsbDetailsFragment`)
 * - `SetSandboxedGooglePlayScreen` (`GmsCompatAppController` + GrapheneOS `GmsCompat`)
 *
 * Built strictly from existing `VibeDesignSystem` components (`com.vibeos.ui.*`),
 * zero Material components, real system-IME inputs with `imePadding()`.
 */

@Composable
private fun MoreChoiceRow(
    title: String,
    selected: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        onClick = if (enabled) onClick else null,
        trailing = if (selected) {
            {
                VibeIcon(
                    VibeIcons.Check,
                    18.dp,
                    tint = VibeTheme.colors.content.copy(alpha = if (enabled) 1f else VibeAlpha.Line),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun MoreInlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    contentDescriptionText: String,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val outline = VibeTheme.dimens.outline
    val colors = VibeTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = VibeTheme.type.body.merge(color = colors.content),
        cursorBrush = SolidColor(colors.content),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp + outline)
            .bottomDivider(color = colors.content, width = outline)
            .padding(bottom = outline)
            .semantics { contentDescription = contentDescriptionText },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    VibeTextLine(placeholder, VibeTheme.type.body, alpha = VibeAlpha.Placeholder)
                }
                inner()
            }
        },
    )
}

// ==================== 1. Developer Options (`DevelopmentSettingsDashboardFragment`) ====================

private enum class DevSheet {
    NONE,
    CONFIRM_ADB,
    CONFIRM_REVOKE_ADB,
    CONFIRM_OEM_UNLOCK,
    PICK_WINDOW_ANIM,
    PICK_TRANSITION_ANIM,
    PICK_ANIMATOR_ANIM,
    PICK_PROCESS_LIMIT,
    PICK_FREEZER,
    PICK_DEFAULT_USB,
    PICK_LOGD_SIZE,
    PICK_PROFILE_HWUI,
    PICK_BT_SNOOP,
    PICK_BT_AVRCP,
    PICK_BT_MAP,
    PICK_BT_MAX_AUDIO,
    EDIT_SMALLEST_WIDTH,
}

@Composable
fun SetDeveloperOptionsScreen(
    state: DeveloperOptionsUiState,
    onBack: () -> Unit = {},
    onToggleMaster: (Boolean) -> Unit = {},
    onToggleStayAwake: (Boolean) -> Unit = {},
    onToggleOemUnlock: (Boolean) -> Unit = {},
    onToggleAutoSystemUpdates: (Boolean) -> Unit = {},
    onToggleAdb: (Boolean) -> Unit = {},
    onToggleWirelessAdb: (Boolean) -> Unit = {},
    onOpenWirelessAdb: () -> Unit = {},
    onRevokeAdbKeys: () -> Unit = {},
    onToggleAdbAuthTimeout: (Boolean) -> Unit = {},
    onToggleBugreportInPower: (Boolean) -> Unit = {},
    onToggleVerifyAppsOverUsb: (Boolean) -> Unit = {},
    onToggleVerifyBytecodeDebuggable: (Boolean) -> Unit = {},
    onToggleViewAttributes: (Boolean) -> Unit = {},
    onToggleShowRefreshRate: (Boolean) -> Unit = {},
    onToggleForcePeakRefreshRate: (Boolean) -> Unit = {},
    onSelectLoggerBufferSize: (String) -> Unit = {},
    onSelectBtSnoopLogMode: (String) -> Unit = {},
    onToggleWifiVerboseLogging: (Boolean) -> Unit = {},
    onToggleWifiScanThrottling: (Boolean) -> Unit = {},
    onToggleMobileDataAlwaysOn: (Boolean) -> Unit = {},
    onToggleTetheringHardwareOffload: (Boolean) -> Unit = {},
    onSelectDefaultUsbFunction: (UsbFunctionOption) -> Unit = {},
    onSelectBtAvrcpVersion: (String) -> Unit = {},
    onSelectBtMapVersion: (String) -> Unit = {},
    onToggleBtShowDevicesWithoutNames: (Boolean) -> Unit = {},
    onToggleBtA2dpOffloadDisabled: (Boolean) -> Unit = {},
    onSelectBtMaxConnectedAudioDevices: (String) -> Unit = {},
    onToggleShowTouches: (Boolean) -> Unit = {},
    onTogglePointerLocation: (Boolean) -> Unit = {},
    onToggleShowLayoutBounds: (Boolean) -> Unit = {},
    onToggleForceRtl: (Boolean) -> Unit = {},
    onSelectAnimationScale: (which: Int, scale: Float) -> Unit = { _, _ -> },
    onSetSmallestWidthDp: (Int) -> Unit = {},
    onToggleForce4xMsaa: (Boolean) -> Unit = {},
    onToggleDisableHwOverlays: (Boolean) -> Unit = {},
    onToggleStrictMode: (Boolean) -> Unit = {},
    onSelectProfileHwuiRendering: (String) -> Unit = {},
    onToggleDisableUsbAudioRouting: (Boolean) -> Unit = {},
    onToggleDontKeepActivities: (Boolean) -> Unit = {},
    onSelectBackgroundProcessLimit: (Int) -> Unit = {},
    onToggleShowBackgroundAnrs: (Boolean) -> Unit = {},
    onToggleForceResizableActivities: (Boolean) -> Unit = {},
    onToggleEnableFreeformWindows: (Boolean) -> Unit = {},
    onSelectCachedAppsFreezer: (String) -> Unit = {},
    onToggleFullGnssMeasurements: (Boolean) -> Unit = {},
) {
    val searchState = rememberTextFieldState()
    val query = searchState.text.toString().trim().lowercase()
    fun matches(vararg tokens: String): Boolean =
        query.isEmpty() || tokens.any { it.lowercase().contains(query) }

    var activeSheet by remember { mutableStateOf(DevSheet.NONE) }
    var smallestWidthDraft by remember(state.smallestWidthDp) {
        mutableStateOf(state.smallestWidthDp.toString())
    }
    var smallestWidthError by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        PinnedListScreen(
            header = { halo ->
                ScreenHeader(
                    title = "Developer options",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                    halo = halo,
                )
            },
            pinned = {
                FloatingSearchField(
                    state = searchState,
                    placeholder = "Filter developer options",
                    floating = LocalFloatingOverlay.current,
                    contentDescription = "Filter developer options",
                )
            },
            pinnedBottomGap = 12.dp,
        ) {
            SettingsSwitchRow(
                title = "Use developer options",
                checked = state.enabled,
                enabled = state.isAdminUser,
                onCheckedChange = onToggleMaster,
            )

            if (state.enabled) {
                val generalVisible = matches("stay awake", "oem", "unlock", "automatic system updates")
                if (generalVisible) {
                    SectionLabel("General")
                    if (matches("stay awake", "screen", "charging")) {
                        SettingsSwitchRow(
                            title = "Stay awake",
                            subtitle = "Screen will never sleep while charging",
                            checked = state.stayAwakeOn,
                            onCheckedChange = onToggleStayAwake,
                        )
                    }
                    if (state.oemUnlockSupported && matches("oem", "bootloader", "unlock")) {
                        val oemSummary = when {
                            state.bootloaderAlreadyUnlocked -> "Bootloader is already unlocked"
                            !state.oemUnlockAllowedByCarrier -> "Unavailable on carrier-locked device"
                            else -> "Allow the bootloader to be unlocked"
                        }
                        SettingsSwitchRow(
                            title = "OEM unlocking",
                            subtitle = oemSummary,
                            checked = state.oemUnlockAllowedByUser || state.bootloaderAlreadyUnlocked,
                            enabled = !state.bootloaderAlreadyUnlocked && state.oemUnlockAllowedByCarrier,
                            onCheckedChange = { want ->
                                if (want) activeSheet = DevSheet.CONFIRM_OEM_UNLOCK
                                else onToggleOemUnlock(false)
                            },
                        )
                    }
                    if (matches("automatic system updates", "ota")) {
                        SettingsSwitchRow(
                            title = "Automatic system updates",
                            subtitle = "Apply updates when device restarts",
                            checked = state.automaticSystemUpdatesOn,
                            onCheckedChange = onToggleAutoSystemUpdates,
                        )
                    }
                }

                val debugVisible = matches(
                    "usb", "adb", "wireless", "debugging", "revoke", "timeout",
                    "bug report", "verify", "bytecode", "view attribute", "refresh rate",
                    "logger", "logd", "buffer", "hci", "snoop", "bluetooth",
                )
                if (debugVisible) {
                    SectionLabel("Debugging")
                    if (matches("usb debugging", "adb")) {
                        SettingsSwitchRow(
                            title = "USB debugging",
                            subtitle = "Debug mode when USB is connected",
                            checked = state.adbEnabled,
                            onCheckedChange = { want ->
                                if (want) activeSheet = DevSheet.CONFIRM_ADB
                                else onToggleAdb(false)
                            },
                        )
                    }
                    if (matches("wireless debugging", "adb", "wifi")) {
                        SettingsSwitchRow(
                            title = "Wireless debugging",
                            subtitle = state.wirelessAdbSummary,
                            checked = state.wirelessAdbEnabled,
                            onCheckedChange = onToggleWirelessAdb,
                            onClick = onOpenWirelessAdb,
                        )
                    }
                    if (matches("revoke", "adb", "usb debugging")) {
                        ListRow(
                            title = "Revoke USB debugging authorizations",
                            onClick = { activeSheet = DevSheet.CONFIRM_REVOKE_ADB },
                        )
                    }
                    if (matches("timeout", "adb", "authorization")) {
                        SettingsSwitchRow(
                            title = "Disable adb authorization timeout",
                            subtitle = "Disable automatic revocation of adb authorizations",
                            checked = state.adbAuthTimeoutDisabled,
                            onCheckedChange = onToggleAdbAuthTimeout,
                        )
                    }
                    if (matches("bug report", "power")) {
                        SettingsSwitchRow(
                            title = "Bug report shortcut",
                            subtitle = "Show a button in the power menu for taking a bug report",
                            checked = state.bugreportInPowerOn,
                            onCheckedChange = onToggleBugreportInPower,
                        )
                    }
                    if (matches("verify apps", "usb", "adb")) {
                        SettingsSwitchRow(
                            title = "Verify apps over USB",
                            subtitle = "Check apps installed via ADB/ADT for harmful behavior",
                            checked = state.verifyAppsOverUsbOn,
                            onCheckedChange = onToggleVerifyAppsOverUsb,
                        )
                    }
                    if (matches("verify bytecode", "debuggable", "art")) {
                        SettingsSwitchRow(
                            title = "Verify bytecode of debuggable apps",
                            subtitle = "Allow ART to verify bytecode for debuggable apps",
                            checked = state.verifyBytecodeDebuggableOn,
                            onCheckedChange = onToggleVerifyBytecodeDebuggable,
                        )
                    }
                    if (matches("view attribute", "inspection")) {
                        SettingsSwitchRow(
                            title = "Enable view attribute inspection",
                            checked = state.viewAttributesOn,
                            onCheckedChange = onToggleViewAttributes,
                        )
                    }
                    if (matches("show refresh rate", "hz", "fps")) {
                        SettingsSwitchRow(
                            title = "Show refresh rate",
                            subtitle = "Show the current display refresh rate",
                            checked = state.showRefreshRateOn,
                            onCheckedChange = onToggleShowRefreshRate,
                        )
                    }
                    if (state.showForcePeakRefreshRate && matches("force peak refresh rate", "hz")) {
                        SettingsSwitchRow(
                            title = "Force peak refresh rate",
                            subtitle = "Raises the refresh rate from 60 to the highest supported rate",
                            checked = state.forcePeakRefreshRateOn,
                            onCheckedChange = onToggleForcePeakRefreshRate,
                        )
                    }
                    if (matches("logger buffer sizes", "logd", "log")) {
                        SettingsValueRow(
                            title = "Logger buffer sizes",
                            value = DeveloperSettingsLogic.loggerBufferSizeLabel(state.loggerBufferSize),
                            onClick = { activeSheet = DevSheet.PICK_LOGD_SIZE },
                        )
                    }
                    if (matches("bluetooth hci snoop log", "hci", "snoop", "bluetooth")) {
                        SettingsValueRow(
                            title = "Enable Bluetooth HCI snoop log",
                            value = DeveloperSettingsLogic.btSnoopLogLabel(state.btSnoopLogMode),
                            onClick = { activeSheet = DevSheet.PICK_BT_SNOOP },
                        )
                    }
                }

                val netVisible = matches(
                    "wi-fi", "wifi", "verbose", "throttling", "mobile data", "tethering",
                    "usb configuration", "bluetooth", "avrcp", "map", "a2dp", "offload", "audio",
                )
                if (netVisible) {
                    SectionLabel("Networking")
                    if (matches("wi-fi", "wifi", "verbose")) {
                        SettingsSwitchRow(
                            title = "Enable Wi-Fi verbose logging",
                            subtitle = "Increase Wi-Fi logging level, show per SSID RSSI in Wi-Fi Picker",
                            checked = state.wifiVerboseLoggingOn,
                            onCheckedChange = onToggleWifiVerboseLogging,
                        )
                    }
                    if (matches("wi-fi", "wifi", "scan", "throttling")) {
                        SettingsSwitchRow(
                            title = "Wi-Fi scan throttling",
                            subtitle = "Reduces battery drain and improves network performance",
                            checked = state.wifiScanThrottlingOn,
                            onCheckedChange = onToggleWifiScanThrottling,
                        )
                    }
                    if (matches("mobile data always active")) {
                        SettingsSwitchRow(
                            title = "Mobile data always active",
                            subtitle = "Always keep mobile data active, even when Wi-Fi is active",
                            checked = state.mobileDataAlwaysOn,
                            onCheckedChange = onToggleMobileDataAlwaysOn,
                        )
                    }
                    if (matches("tethering hardware acceleration")) {
                        SettingsSwitchRow(
                            title = "Tethering hardware acceleration",
                            subtitle = "Use tethering hardware acceleration if available",
                            checked = state.tetheringHardwareOffloadOn,
                            onCheckedChange = onToggleTetheringHardwareOffload,
                        )
                    }
                    if (matches("default usb configuration", "usb", "mtp", "ptp")) {
                        SettingsValueRow(
                            title = "Default USB configuration",
                            value = state.defaultUsbFunction.label,
                            onClick = { activeSheet = DevSheet.PICK_DEFAULT_USB },
                        )
                    }
                    if (matches("bluetooth avrcp version", "avrcp", "bluetooth")) {
                        SettingsValueRow(
                            title = "Bluetooth AVRCP Version",
                            value = DeveloperSettingsLogic.btAvrcpVersionLabel(state.btAvrcpVersion),
                            onClick = { activeSheet = DevSheet.PICK_BT_AVRCP },
                        )
                    }
                    if (matches("bluetooth map version", "map", "bluetooth")) {
                        SettingsValueRow(
                            title = "Bluetooth MAP Version",
                            value = DeveloperSettingsLogic.btMapVersionLabel(state.btMapVersion),
                            onClick = { activeSheet = DevSheet.PICK_BT_MAP },
                        )
                    }
                    if (matches("show bluetooth devices without names", "bluetooth", "mac")) {
                        SettingsSwitchRow(
                            title = "Show Bluetooth devices without names",
                            subtitle = "Bluetooth devices without names (MAC addresses only) will be displayed",
                            checked = state.btShowDevicesWithoutNamesOn,
                            onCheckedChange = onToggleBtShowDevicesWithoutNames,
                        )
                    }
                    if (matches("disable bluetooth a2dp hardware offload", "a2dp", "offload", "bluetooth")) {
                        SettingsSwitchRow(
                            title = "Disable Bluetooth A2DP hardware offload",
                            subtitle = if (state.btA2dpOffloadSupported) {
                                "Requires reboot to take effect"
                            } else {
                                "Hardware offload not supported on this device"
                            },
                            checked = state.btA2dpOffloadDisabled,
                            enabled = state.btA2dpOffloadSupported,
                            onCheckedChange = onToggleBtA2dpOffloadDisabled,
                        )
                    }
                    if (matches("maximum connected bluetooth audio devices", "bluetooth", "audio")) {
                        SettingsValueRow(
                            title = "Maximum connected Bluetooth audio devices",
                            value = DeveloperSettingsLogic.btMaxConnectedAudioLabel(
                                state.btMaxConnectedAudioDevices,
                                state.btDefaultMaxConnectedAudioDevices,
                            ),
                            onClick = { activeSheet = DevSheet.PICK_BT_MAX_AUDIO },
                        )
                    }
                }

                val inputVisible = matches("show taps", "touches", "pointer location")
                if (inputVisible) {
                    SectionLabel("Input")
                    if (matches("show taps", "touches")) {
                        SettingsSwitchRow(
                            title = "Show taps",
                            subtitle = "Show visual feedback for taps",
                            checked = state.showTouchesOn,
                            onCheckedChange = onToggleShowTouches,
                        )
                    }
                    if (matches("pointer location")) {
                        SettingsSwitchRow(
                            title = "Pointer location",
                            subtitle = "Screen overlay showing current touch data",
                            checked = state.pointerLocationOn,
                            onCheckedChange = onTogglePointerLocation,
                        )
                    }
                }

                val drawVisible = matches(
                    "layout bounds", "rtl", "animation", "window", "transition", "animator",
                    "smallest width", "dpi", "dp",
                )
                if (drawVisible) {
                    SectionLabel("Drawing")
                    if (matches("show layout bounds", "layout", "margins")) {
                        SettingsSwitchRow(
                            title = "Show layout bounds",
                            subtitle = "Show clip bounds, margins, etc.",
                            checked = state.showLayoutBoundsOn,
                            onCheckedChange = onToggleShowLayoutBounds,
                        )
                    }
                    if (matches("rtl", "layout")) {
                        SettingsSwitchRow(
                            title = "Force RTL layout direction",
                            subtitle = "Force screen layout direction to RTL for all locales",
                            checked = state.forceRtlOn,
                            onCheckedChange = onToggleForceRtl,
                        )
                    }
                    if (matches("window animation scale", "animation")) {
                        SettingsValueRow(
                            title = "Window animation scale",
                            value = DeveloperSettingsLogic.animationScaleLabel(state.windowAnimationScale),
                            onClick = { activeSheet = DevSheet.PICK_WINDOW_ANIM },
                        )
                    }
                    if (matches("transition animation scale", "animation")) {
                        SettingsValueRow(
                            title = "Transition animation scale",
                            value = DeveloperSettingsLogic.animationScaleLabel(state.transitionAnimationScale),
                            onClick = { activeSheet = DevSheet.PICK_TRANSITION_ANIM },
                        )
                    }
                    if (matches("animator duration scale", "animation")) {
                        SettingsValueRow(
                            title = "Animator duration scale",
                            value = DeveloperSettingsLogic.animationScaleLabel(state.animatorDurationScale),
                            onClick = { activeSheet = DevSheet.PICK_ANIMATOR_ANIM },
                        )
                    }
                    if (matches("smallest width", "dpi", "dp", "density")) {
                        SettingsValueRow(
                            title = "Smallest width",
                            value = "${state.smallestWidthDp} dp",
                            onClick = {
                                smallestWidthDraft = state.smallestWidthDp.toString()
                                smallestWidthError = null
                                activeSheet = DevSheet.EDIT_SMALLEST_WIDTH
                            },
                        )
                    }
                }

                val hwVisible = matches("msaa", "4x", "hw overlays", "gpu", "strict mode", "hwui", "profile")
                if (hwVisible) {
                    SectionLabel("Hardware accelerated rendering")
                    if (matches("force 4x msaa", "msaa", "opengl", "gpu")) {
                        SettingsSwitchRow(
                            title = "Force 4x MSAA",
                            subtitle = "Enable 4x MSAA in OpenGL ES 2.0 apps",
                            checked = state.force4xMsaaOn,
                            onCheckedChange = onToggleForce4xMsaa,
                        )
                    }
                    if (matches("disable hw overlays", "gpu")) {
                        SettingsSwitchRow(
                            title = "Disable HW overlays",
                            subtitle = "Always use GPU for screen compositing",
                            checked = state.disableHwOverlaysOn,
                            onCheckedChange = onToggleDisableHwOverlays,
                        )
                    }
                    if (matches("strict mode")) {
                        SettingsSwitchRow(
                            title = "Strict mode enabled",
                            subtitle = "Flash screen when apps do long operations on main thread",
                            checked = state.strictModeOn,
                            onCheckedChange = onToggleStrictMode,
                        )
                    }
                    if (matches("profile hwui rendering", "hwui", "gpu", "bars", "gfxinfo")) {
                        SettingsValueRow(
                            title = "Profile HWUI rendering",
                            value = DeveloperSettingsLogic.profileHwuiLabel(state.profileHwuiRenderingMode),
                            onClick = { activeSheet = DevSheet.PICK_PROFILE_HWUI },
                        )
                    }
                }

                if (matches("usb audio", "routing", "media")) {
                    SectionLabel("Media")
                    SettingsSwitchRow(
                        title = "Disable USB audio routing",
                        subtitle = "Disable automatic routing to USB audio peripherals",
                        checked = state.disableUsbAudioRoutingOn,
                        onCheckedChange = onToggleDisableUsbAudioRouting,
                    )
                }

                val appsVisible = matches(
                    "don't keep activities", "background process", "anr", "resizable", "freeform", "freezer", "cached",
                )
                if (appsVisible) {
                    SectionLabel("Apps")
                    if (matches("don't keep activities", "destroy")) {
                        SettingsSwitchRow(
                            title = "Don’t keep activities",
                            subtitle = "Destroy every activity as soon as the user leaves it",
                            checked = state.dontKeepActivitiesOn,
                            onCheckedChange = onToggleDontKeepActivities,
                        )
                    }
                    if (matches("background process limit")) {
                        SettingsValueRow(
                            title = "Background process limit",
                            value = DeveloperSettingsLogic.backgroundProcessLimitLabel(state.backgroundProcessLimit),
                            onClick = { activeSheet = DevSheet.PICK_PROCESS_LIMIT },
                        )
                    }
                    if (matches("background anr", "not responding")) {
                        SettingsSwitchRow(
                            title = "Show background ANRs",
                            subtitle = "Show App Not Responding dialog for background apps",
                            checked = state.showBackgroundAnrsOn,
                            onCheckedChange = onToggleShowBackgroundAnrs,
                        )
                    }
                    if (matches("resizable", "multi-window")) {
                        SettingsSwitchRow(
                            title = "Force activities to be resizable",
                            subtitle = "Make all activities resizable for multi-window, regardless of manifest values",
                            checked = state.forceResizableActivitiesOn,
                            onCheckedChange = onToggleForceResizableActivities,
                        )
                    }
                    if (matches("freeform")) {
                        SettingsSwitchRow(
                            title = "Enable freeform windows",
                            subtitle = "Enable experimental freeform window support",
                            checked = state.enableFreeformWindowsOn,
                            onCheckedChange = onToggleEnableFreeformWindows,
                        )
                    }
                    if (matches("cached apps", "freezer", "suspend")) {
                        SettingsValueRow(
                            title = "Suspend execution for cached apps",
                            value = DeveloperSettingsLogic.cachedAppsFreezerLabel(state.cachedAppsFreezerMode),
                            onClick = { activeSheet = DevSheet.PICK_FREEZER },
                        )
                    }
                }

                if (matches("gnss", "location", "gps")) {
                    SectionLabel("Location")
                    SettingsSwitchRow(
                        title = "Force full GNSS measurements",
                        subtitle = "Track all GNSS constellations and frequencies with no duty cycling",
                        checked = state.fullGnssMeasurementsOn,
                        onCheckedChange = onToggleFullGnssMeasurements,
                    )
                }
            } else {
                SettingsFootnote(
                    "These settings are intended for development use only. They can cause your device and the apps on it to break or misbehave.",
                )
            }
        }

        when (activeSheet) {
            DevSheet.NONE -> Unit
            DevSheet.CONFIRM_ADB -> NetworkBottomSheet(
                title = "Allow USB debugging?",
                body = "USB debugging is intended for development purposes only. Use it to copy data between your computer and your device, install apps on your device without notification, and read log data.",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { activeSheet = DevSheet.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "OK",
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onToggleAdb(true)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            DevSheet.CONFIRM_REVOKE_ADB -> NetworkBottomSheet(
                title = "Revoke USB debugging authorizations?",
                body = "Revoke access to USB debugging from all computers you’ve previously authorized?",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { activeSheet = DevSheet.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "OK",
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onRevokeAdbKeys()
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            DevSheet.CONFIRM_OEM_UNLOCK -> NetworkBottomSheet(
                title = "Allow OEM unlocking?",
                body = "WARNING: Device protection features will not work on this device while this setting is turned on.",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { activeSheet = DevSheet.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Enable",
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onToggleOemUnlock(true)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            DevSheet.PICK_WINDOW_ANIM,
            DevSheet.PICK_TRANSITION_ANIM,
            DevSheet.PICK_ANIMATOR_ANIM,
            -> {
                val (which, title, current) = when (activeSheet) {
                    DevSheet.PICK_WINDOW_ANIM -> Triple(0, "Window animation scale", state.windowAnimationScale)
                    DevSheet.PICK_TRANSITION_ANIM -> Triple(1, "Transition animation scale", state.transitionAnimationScale)
                    else -> Triple(2, "Animator duration scale", state.animatorDurationScale)
                }
                NetworkBottomSheet(title = title, onDismiss = { activeSheet = DevSheet.NONE }) {
                    DeveloperSettingsLogic.ANIMATION_SCALE_OPTIONS.forEach { (scale, label) ->
                        MoreChoiceRow(
                            title = label,
                            selected = kotlin.math.abs(current - scale) < 0.01f,
                            onClick = {
                                activeSheet = DevSheet.NONE
                                onSelectAnimationScale(which, scale)
                            },
                        )
                    }
                }
            }

            DevSheet.PICK_PROCESS_LIMIT -> NetworkBottomSheet(
                title = "Background process limit",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.BACKGROUND_PROCESS_LIMIT_OPTIONS.forEach { (limit, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.backgroundProcessLimit == limit,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectBackgroundProcessLimit(limit)
                        },
                    )
                }
            }

            DevSheet.PICK_FREEZER -> NetworkBottomSheet(
                title = "Suspend execution for cached apps",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.CACHED_APPS_FREEZER_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.cachedAppsFreezerMode == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectCachedAppsFreezer(value)
                        },
                    )
                }
            }

            DevSheet.PICK_DEFAULT_USB -> NetworkBottomSheet(
                title = "Default USB configuration",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                UsbFunctionOption.entries.forEach { opt ->
                    MoreChoiceRow(
                        title = opt.label,
                        selected = state.defaultUsbFunction == opt,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectDefaultUsbFunction(opt)
                        },
                    )
                }
            }

            DevSheet.PICK_LOGD_SIZE -> NetworkBottomSheet(
                title = "Logger buffer sizes",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.LOGGER_BUFFER_SIZE_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.loggerBufferSize == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectLoggerBufferSize(value)
                        },
                    )
                }
            }

            DevSheet.PICK_PROFILE_HWUI -> NetworkBottomSheet(
                title = "Profile HWUI rendering",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.PROFILE_HWUI_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.profileHwuiRenderingMode == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectProfileHwuiRendering(value)
                        },
                    )
                }
            }

            DevSheet.PICK_BT_SNOOP -> NetworkBottomSheet(
                title = "Enable Bluetooth HCI snoop log",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.BT_SNOOP_LOG_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.btSnoopLogMode == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectBtSnoopLogMode(value)
                        },
                    )
                }
            }

            DevSheet.PICK_BT_AVRCP -> NetworkBottomSheet(
                title = "Bluetooth AVRCP Version",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.BT_AVRCP_VERSION_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.btAvrcpVersion == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectBtAvrcpVersion(value)
                        },
                    )
                }
            }

            DevSheet.PICK_BT_MAP -> NetworkBottomSheet(
                title = "Bluetooth MAP Version",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.BT_MAP_VERSION_OPTIONS.forEach { (value, label) ->
                    MoreChoiceRow(
                        title = label,
                        selected = state.btMapVersion == value,
                        onClick = {
                            activeSheet = DevSheet.NONE
                            onSelectBtMapVersion(value)
                        },
                    )
                }
            }

            DevSheet.PICK_BT_MAX_AUDIO -> NetworkBottomSheet(
                title = "Maximum connected Bluetooth audio devices",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                DeveloperSettingsLogic.btMaxConnectedAudioOptions(state.btDefaultMaxConnectedAudioDevices)
                    .forEach { (value, label) ->
                        MoreChoiceRow(
                            title = label,
                            selected = state.btMaxConnectedAudioDevices == value,
                            onClick = {
                                activeSheet = DevSheet.NONE
                                onSelectBtMaxConnectedAudioDevices(value)
                            },
                        )
                    }
            }

            DevSheet.EDIT_SMALLEST_WIDTH -> NetworkBottomSheet(
                title = "Smallest width",
                body = "Enter smallest width in dp (${DeveloperSettingsLogic.MIN_SMALLEST_WIDTH_DP}–${DeveloperSettingsLogic.MAX_SMALLEST_WIDTH_DP}).",
                onDismiss = { activeSheet = DevSheet.NONE },
            ) {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MoreInlineField(
                        value = smallestWidthDraft,
                        onValueChange = {
                            smallestWidthDraft = it.filter { ch -> ch in '0'..'9' }
                            smallestWidthError = null
                        },
                        placeholder = "411",
                        contentDescriptionText = "Smallest width dp",
                        keyboardType = KeyboardType.Number,
                    )
                    smallestWidthError?.let { err ->
                        VibeText(err, VibeTheme.type.supporting, color = VibeTheme.colors.accent)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NetworkPillButton(
                            text = "Cancel",
                            onClick = { activeSheet = DevSheet.NONE },
                            modifier = Modifier.weight(1f),
                        )
                        NetworkPillButton(
                            text = "OK",
                            onClick = {
                                val (parsed, err) = DeveloperSettingsLogic.validateSmallestWidthDp(smallestWidthDraft)
                                if (err != null || parsed == null) {
                                    smallestWidthError = err
                                } else {
                                    activeSheet = DevSheet.NONE
                                    onSetSmallestWidthDp(parsed)
                                }
                            },
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

// ==================== 2. Wireless Debugging (`AdbWirelessDebuggingFragment`) ====================

@Composable
fun SetWirelessDebuggingScreen(
    state: WirelessDebuggingUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onStartPairingByCode: () -> Unit = {},
    onCancelPairing: () -> Unit = {},
    onForgetPairedDevice: (String) -> Unit = {},
) {
    var pendingForget by remember { mutableStateOf<PairedAdbDeviceUi?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Wireless debugging",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SettingsSwitchRow(
                title = "Use wireless debugging",
                subtitle = if (!state.wifiConnected) "Connect to Wi-Fi to use wireless debugging" else null,
                checked = state.enabled,
                enabled = state.wifiConnected || state.enabled,
                onCheckedChange = onToggleEnabled,
            )

            if (state.enabled) {
                SectionLabel("Device info")
                SettingsValueRow("Device name", state.deviceName.ifBlank { "This phone" })
                SettingsValueRow("IP address & port", state.ipAndPort.ifBlank { "Not connected" })

                SectionLabel("Pairing")
                ListRow(
                    title = "Pair device with pairing code",
                    subtitle = "Generate a 6-digit pairing code",
                    leading = { IconBadge(VibeIcons.Key) },
                    onClick = onStartPairingByCode,
                )

                SectionLabel("Paired devices")
                if (state.pairedDevices.isEmpty()) {
                    SettingsFootnote("No paired devices.")
                } else {
                    state.pairedDevices.forEach { dev ->
                        ListRow(
                            title = dev.name,
                            subtitle = if (dev.connected) "Currently connected · Tap to forget" else "Tap to forget",
                            leading = { IconBadge(VibeIcons.Wifi) },
                            onClick = { pendingForget = dev },
                        )
                    }
                }
            } else {
                SettingsFootnote(
                    "To see available devices, turn on wireless debugging. Connect to a trusted Wi-Fi network first.",
                )
            }
        }

        if (state.pairingCode != null) {
            NetworkBottomSheet(
                title = "Pair with device",
                body = buildString {
                    append("Wi-Fi pairing code: ${state.pairingCode}")
                    if (!state.pairingIpAndPort.isNullOrBlank()) {
                        append("\nIP address & port: ${state.pairingIpAndPort}")
                    }
                },
                onDismiss = onCancelPairing,
            ) {
                NetworkPillButton(
                    text = "Cancel",
                    onClick = onCancelPairing,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        val target = pendingForget
        if (target != null) {
            NetworkBottomSheet(
                title = "Forget ${target.name}?",
                body = "This device will no longer be authorized for wireless debugging.",
                onDismiss = { pendingForget = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingForget = null },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Forget",
                        onClick = {
                            pendingForget = null
                            onForgetPairedDevice(target.guid)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 3. Emergency SOS (`EmergencyGestureSettings`) ====================

@Composable
fun SetEmergencySosScreen(
    state: EmergencySosUiState,
    onBack: () -> Unit = {},
    onToggleGesture: (Boolean) -> Unit = {},
    onToggleCountdownSound: (Boolean) -> Unit = {},
    onSaveNumberOverride: (String) -> Unit = {},
) {
    var editingNumber by remember { mutableStateOf(false) }
    var numberDraft by remember(state.overrideNumber) { mutableStateOf(state.overrideNumber) }
    var numberError by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Emergency SOS",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            SettingsSwitchRow(
                title = "Use Emergency SOS",
                subtitle = "Press the power button quickly 5 times or more to start Emergency SOS",
                checked = state.gestureEnabled,
                onCheckedChange = onToggleGesture,
                leading = { IconBadge(VibeIcons.Siren) },
            )
            SettingsSwitchRow(
                title = "Play countdown alarm",
                subtitle = "Play a loud sound when Emergency SOS is starting",
                checked = state.countdownSoundEnabled,
                enabled = state.gestureEnabled,
                onCheckedChange = onToggleCountdownSound,
            )

            SectionLabel("Call for help")
            ListRow(
                title = "Call emergency services",
                subtitle = "Call ${state.activeEmergencyNumber}",
                leading = { IconBadge(VibeIcons.Phone) },
                onClick = if (state.gestureEnabled) {
                    {
                        numberDraft = state.overrideNumber
                        numberError = null
                        editingNumber = true
                    }
                } else {
                    null
                },
            )
            SettingsFootnote(
                "When Emergency SOS starts, your phone counts down and dials ${state.activeEmergencyNumber}. " +
                    "Leave the custom number blank to use the local default (${state.defaultEmergencyNumber}).",
            )
        }

        if (editingNumber) {
            NetworkBottomSheet(
                title = "Emergency number to call",
                body = "Enter a custom emergency number, or leave blank to use ${state.defaultEmergencyNumber}.",
                onDismiss = { editingNumber = false },
            ) {
                Column(
                    modifier = Modifier.imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MoreInlineField(
                        value = numberDraft,
                        onValueChange = {
                            numberDraft = it
                            numberError = null
                        },
                        placeholder = state.defaultEmergencyNumber,
                        contentDescriptionText = "Emergency number",
                        keyboardType = KeyboardType.Phone,
                    )
                    numberError?.let { err ->
                        VibeText(err, VibeTheme.type.supporting, color = VibeTheme.colors.accent)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NetworkPillButton(
                            text = "Cancel",
                            onClick = { editingNumber = false },
                            modifier = Modifier.weight(1f),
                        )
                        NetworkPillButton(
                            text = "Save",
                            onClick = {
                                val err = DeveloperSettingsLogic.validateEmergencyNumberOverride(numberDraft)
                                if (err != null) {
                                    numberError = err
                                } else {
                                    editingNumber = false
                                    onSaveNumberOverride(numberDraft.trim())
                                }
                            },
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

// ==================== 4. Reset Options (`ResetDashboardFragment`) ====================

private enum class ResetConfirmKind {
    NONE,
    MOBILE_NETWORK,
    BLUETOOTH_WIFI,
    APP_PREFERENCES,
}

@Composable
fun SetResetOptionsScreen(
    state: ResetOptionsUiState,
    onBack: () -> Unit = {},
    onResetMobileNetwork: (Int) -> Unit = {},
    onResetBluetoothWifi: () -> Unit = {},
    onResetAppPreferences: () -> Unit = {},
    onOpenErasePhone: () -> Unit = {},
) {
    var pendingConfirm by remember { mutableStateOf(ResetConfirmKind.NONE) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Reset options",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            if (state.canResetNetwork && state.hasActiveSim) {
                ListRow(
                    title = "Reset mobile network settings",
                    subtitle = state.activeSubLabel.ifBlank { "Reset mobile data, roaming, and APN settings" },
                    leading = { IconBadge(VibeIcons.SimCard) },
                    onClick = { pendingConfirm = ResetConfirmKind.MOBILE_NETWORK },
                )
            }
            if (state.canResetNetwork) {
                ListRow(
                    title = "Reset Bluetooth & Wi-Fi",
                    subtitle = "Reset all Wi-Fi networks and Bluetooth devices",
                    leading = { IconBadge(VibeIcons.Wifi) },
                    onClick = { pendingConfirm = ResetConfirmKind.BLUETOOTH_WIFI },
                )
            }
            if (state.canResetApps) {
                ListRow(
                    title = "Reset app preferences",
                    subtitle = "Disabled apps, notifications, default apps, and restrictions",
                    leading = { IconBadge(VibeIcons.Grid) },
                    onClick = { pendingConfirm = ResetConfirmKind.APP_PREFERENCES },
                )
            }
            if (state.canFactoryReset) {
                ListRow(
                    title = "Erase all data (factory reset)",
                    subtitle = "Erase all data from your phone’s internal storage",
                    leading = { IconBadge(VibeIcons.Trash) },
                    onClick = onOpenErasePhone,
                )
            }
        }

        when (pendingConfirm) {
            ResetConfirmKind.NONE -> Unit
            ResetConfirmKind.MOBILE_NETWORK -> NetworkBottomSheet(
                title = "Reset mobile network settings?",
                body = "This will reset mobile data, preferred network type, roaming, and APNs to defaults. You can’t undo this action.",
                onDismiss = { pendingConfirm = ResetConfirmKind.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingConfirm = ResetConfirmKind.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Reset",
                        onClick = {
                            pendingConfirm = ResetConfirmKind.NONE
                            onResetMobileNetwork(state.activeSubId)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ResetConfirmKind.BLUETOOTH_WIFI -> NetworkBottomSheet(
                title = "Reset Bluetooth & Wi-Fi?",
                body = "This will reset all Wi-Fi networks and Bluetooth pairings. You can’t undo this action.",
                onDismiss = { pendingConfirm = ResetConfirmKind.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingConfirm = ResetConfirmKind.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Reset",
                        onClick = {
                            pendingConfirm = ResetConfirmKind.NONE
                            onResetBluetoothWifi()
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ResetConfirmKind.APP_PREFERENCES -> NetworkBottomSheet(
                title = "Reset app preferences?",
                body = "This will reset all preferences for disabled apps, disabled app notifications, default applications, background data restrictions, and permission restrictions. You will not lose any app data.",
                onDismiss = { pendingConfirm = ResetConfirmKind.NONE },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingConfirm = ResetConfirmKind.NONE },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Reset apps",
                        onClick = {
                            pendingConfirm = ResetConfirmKind.NONE
                            onResetAppPreferences()
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 5. USB Preferences (`UsbDetailsFragment`) ====================

@Composable
fun SetUsbPreferencesScreen(
    state: UsbPreferencesUiState,
    onBack: () -> Unit = {},
    onSelectControlledByThisDevice: (Boolean) -> Unit = {},
    onSelectUsbFunction: (UsbFunctionOption) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "USB preferences",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.canSwitchDataRole) {
            SectionLabel("USB controlled by", top = 8.dp)
            MoreChoiceRow(
                title = "Connected device",
                selected = !state.controlledByThisDevice,
                enabled = state.connected,
                onClick = { onSelectControlledByThisDevice(false) },
            )
            MoreChoiceRow(
                title = "This device",
                selected = state.controlledByThisDevice,
                enabled = state.connected,
                onClick = { onSelectControlledByThisDevice(true) },
            )
        }

        SectionLabel("Use USB for", top = if (state.canSwitchDataRole) 24.dp else 8.dp)
        UsbFunctionOption.entries.forEach { opt ->
            val supported = when (opt) {
                UsbFunctionOption.MIDI -> state.midiSupported
                UsbFunctionOption.RNDIS -> state.tetheringSupported
                UsbFunctionOption.MTP, UsbFunctionOption.PTP -> !state.fileTransferDisallowed
                UsbFunctionOption.NONE -> true
            }
            if (supported) {
                MoreChoiceRow(
                    title = opt.label,
                    selected = state.currentFunction == opt,
                    enabled = state.connected && !state.controlledByThisDevice,
                    onClick = { onSelectUsbFunction(opt) },
                )
            }
        }

        if (!state.connected) {
            SettingsFootnote("Connect a USB cable to change USB preferences.")
        }
    }
}

// ==================== 6. Sandboxed Google Play (`GmsCompatAppController` + `GmsCompat`) ====================

@Composable
fun SetSandboxedGooglePlayScreen(
    state: SandboxedGooglePlayUiState,
    onBack: () -> Unit = {},
    onOpenPlayServicesAppInfo: () -> Unit = {},
    onOpenPlayStoreAppInfo: () -> Unit = {},
    onOpenGoogleSettings: () -> Unit = {},
    onOpenGoogleLocationAccuracy: () -> Unit = {},
    onOpenGmsCompatSettings: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onOpenPlayServicesBattery: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Sandboxed Google Play",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Components", top = 8.dp)
        if (state.gmsCoreInstalled) {
            ListRow(
                title = "Google Play services",
                subtitle = buildString {
                    append(if (state.gmsCoreEnabled) "Enabled" else "Disabled")
                    if (state.gmsCoreVersion.isNotBlank()) append(" · ${state.gmsCoreVersion}")
                },
                leading = { IconBadge(VibeIcons.Grid) },
                onClick = onOpenPlayServicesAppInfo,
            )
        }
        if (state.playStoreInstalled) {
            ListRow(
                title = "Google Play Store",
                subtitle = buildString {
                    append(if (state.playStoreEnabled) "Enabled" else "Disabled")
                    if (state.playStoreVersion.isNotBlank()) append(" · ${state.playStoreVersion}")
                },
                leading = { IconBadge(VibeIcons.Download) },
                onClick = onOpenPlayStoreAppInfo,
            )
        }

        SectionLabel("Configuration")
        if (state.hasGmsCompatUi) {
            ListRow(
                title = "GmsCompat settings",
                subtitle = "Location rerouting, special permissions, and Android Auto",
                leading = { IconBadge(VibeIcons.Sliders) },
                onClick = onOpenGmsCompatSettings,
            )
        }
        if (state.gmsCoreInstalled && state.gmsCoreEnabled) {
            ListRow(
                title = "Google Settings",
                subtitle = "Google account and Play services preferences",
                leading = { IconBadge(VibeIcons.Gear) },
                onClick = onOpenGoogleSettings,
            )
            ListRow(
                title = "Google Location Accuracy",
                subtitle = "Google network location opt-in",
                leading = { IconBadge(VibeIcons.MapPin) },
                onClick = onOpenGoogleLocationAccuracy,
            )
        }

        val hasIssues = !state.locationGloballyEnabled ||
            (state.gmsCoreInstalled && !state.gmsCoreBatteryUnrestricted)
        if (hasIssues) {
            SectionLabel("Potential issues")
            if (!state.locationGloballyEnabled) {
                ListRow(
                    title = "Location access is off",
                    subtitle = "Tap to open Location settings",
                    leading = { IconBadge(VibeIcons.MapPin) },
                    onClick = onOpenLocationSettings,
                )
            }
            if (state.gmsCoreInstalled && !state.gmsCoreBatteryUnrestricted) {
                ListRow(
                    title = "Push notifications may be delayed",
                    subtitle = "Set Play services battery usage to Unrestricted",
                    leading = { IconBadge(VibeIcons.BatteryHalf) },
                    onClick = onOpenPlayServicesBattery,
                )
            }
        }

        SettingsFootnote(
            "Google Play services and Play Store run as standard unprivileged apps inside the app sandbox with no special OS privileges.",
        )
    }
}
