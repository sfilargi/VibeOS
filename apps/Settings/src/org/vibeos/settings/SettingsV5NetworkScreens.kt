/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PinnedListScreen
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Native VibeOS v5 VPN, Private DNS, Data Saver, Mobile/SIM/APN, Cast, Printing, and NFC
 * Settings screens (`v36-native-network`).
 *
 * Built strictly from existing VibeOS v5 components (`VibeDesignSystem` / `SettingsV5Parts`),
 * zero Material components, zero fake/embedded keyboards.
 */

// ==================== 7. VPN List (`VpnSettings`) ====================

/** Settings › Network and internet › VPN (AOSP `VpnSettings`). */
@Composable
fun SetVpnListScreen(
    state: VpnListUi,
    onBack: () -> Unit = {},
    onAddProfile: () -> Unit = {},
    onConnectProfile: (VpnProfileItemUi) -> Unit = {},
    onDisconnectProfile: () -> Unit = {},
    onEditProfile: (VpnProfileItemUi) -> Unit = {},
    onOpenAppVpn: (VpnAppItemUi) -> Unit = {},
    onManageAppVpn: (VpnAppItemUi) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "VPN",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                if (!state.disallowedByAdmin && state.ipsecTunnelsSupported) {
                    CircleIconButton(
                        icon = VibeIcons.Plus,
                        contentDescription = "Add VPN profile",
                        onClick = onAddProfile,
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                }
            }
        },
    ) {
        if (state.disallowedByAdmin) {
            SettingsFootnote("VPN settings are disabled by your administrator.")
        } else if (state.profiles.isEmpty() && state.apps.isEmpty()) {
            SettingsFootnote("No VPN profiles or VPN apps configured. Tap + to add an IKEv2 VPN profile.")
        } else {
            if (state.profiles.isNotEmpty()) {
                SectionLabel("VPN profiles", top = 12.dp)
                state.profiles.forEach { profile ->
                    val connected = profile.state == NetworkSettingsLogic.VPN_STATE_CONNECTED
                    val subtitle = NetworkSettingsLogic.formatVpnItemSubtitle(
                        state = profile.state,
                        isAlwaysOn = profile.isAlwaysOn,
                        isLockdown = profile.isAlwaysOn,
                        isInsecure = profile.isInsecureLegacy,
                    )
                    ListRow(
                        height = 76.dp,
                        onClick = {
                            if (profile.isInsecureLegacy) {
                                onEditProfile(profile)
                            } else if (connected) {
                                onDisconnectProfile()
                            } else {
                                onConnectProfile(profile)
                            }
                        },
                        leading = { IconBadge(VibeIcons.Lock) },
                        trailing = {
                            CircleIconButton(
                                icon = VibeIcons.Gear,
                                contentDescription = "Edit ${profile.name}",
                                onClick = { onEditProfile(profile) },
                                size = 40.dp,
                                iconSize = 18.dp,
                                outlined = false,
                            )
                        },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VibeTextLine(profile.name, vibeTextStyle(19.sp))
                            if (connected) AccentDot()
                        }
                        VibeTextLine(
                            subtitle,
                            vibeTextStyle(14.sp),
                            color = if (profile.isInsecureLegacy) VibeTheme.colors.accent else VibeTheme.colors.content,
                            alpha = if (profile.isInsecureLegacy) 1f else VibeAlpha.Muted,
                        )
                    }
                }
            }
            if (state.apps.isNotEmpty()) {
                SectionLabel("VPN apps", top = if (state.profiles.isEmpty()) 12.dp else 20.dp)
                state.apps.forEach { app ->
                    val subtitle = NetworkSettingsLogic.formatVpnItemSubtitle(
                        state = if (app.connected) {
                            NetworkSettingsLogic.VPN_STATE_CONNECTED
                        } else {
                            NetworkSettingsLogic.VPN_STATE_DISCONNECTED
                        },
                        isAlwaysOn = app.isAlwaysOn,
                        isLockdown = app.isLockdown,
                    )
                    ListRow(
                        height = 76.dp,
                        onClick = { onOpenAppVpn(app) },
                        leading = { IconBadge(VibeIcons.Shield) },
                        trailing = {
                            CircleIconButton(
                                icon = VibeIcons.Gear,
                                contentDescription = "Manage ${app.label}",
                                onClick = { onManageAppVpn(app) },
                                size = 40.dp,
                                iconSize = 18.dp,
                                outlined = false,
                            )
                        },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VibeTextLine(app.label, vibeTextStyle(19.sp))
                            if (app.connected) AccentDot()
                        }
                        VibeTextLine(subtitle, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
                    }
                }
            }
        }
    }
}

// ==================== 8. VPN Profile Add/Edit (`ConfigDialog`) ====================

/** Settings › VPN › Add / Edit VPN profile (AOSP `ConfigDialog`). */
@Composable
fun SetVpnProfileEditScreen(
    existing: VpnProfileItemUi?,
    canManageProfileLockdown: Boolean,
    userCertAliases: List<String>,
    caCertAliases: List<String>,
    onBack: () -> Unit = {},
    onSave: (VpnProfileItemUi, Boolean) -> Unit = { _, _ -> },
    onDelete: (String) -> Unit = {},
) {
    val isEdit = existing != null
    val isLegacyDeprecated = existing?.isInsecureLegacy == true
    val initialType = existing?.let { NetworkSettingsLogic.vpnTypeFromConstant(it.type) }
        ?: NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_USER_PASS

    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var type by remember(existing) { mutableStateOf(initialType) }
    var server by remember(existing) { mutableStateOf(existing?.server.orEmpty()) }
    var ipsecId by remember(existing) { mutableStateOf(existing?.ipsecIdentifier.orEmpty()) }
    var ipsecSecret by remember(existing) { mutableStateOf(existing?.ipsecSecret.orEmpty()) }
    var username by remember(existing) { mutableStateOf(existing?.username.orEmpty()) }
    var password by remember(existing) { mutableStateOf(existing?.password.orEmpty()) }
    var showSecret by remember { mutableStateOf(false) }
    var userCert by remember(existing) { mutableStateOf(existing?.ipsecUserCert.orEmpty()) }
    var caCert by remember(existing) { mutableStateOf(existing?.ipsecCaCert.orEmpty()) }
    var serverCert by remember(existing) { mutableStateOf(existing?.ipsecServerCert.orEmpty()) }
    var showAdvanced by remember(existing) { mutableStateOf(existing?.proxyManual == true) }
    var proxyManual by remember(existing) { mutableStateOf(existing?.proxyManual == true) }
    var proxyHost by remember(existing) { mutableStateOf(existing?.proxyHost.orEmpty()) }
    var proxyPort by remember(existing) { mutableStateOf(existing?.proxyPort.orEmpty()) }
    var alwaysOn by remember(existing) { mutableStateOf(existing?.isAlwaysOn == true) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun buildProfile(): VpnProfileItemUi = VpnProfileItemUi(
        key = existing?.key.orEmpty(),
        name = name.trim(),
        type = type.typeConstant,
        server = server.trim(),
        ipsecIdentifier = ipsecId.trim(),
        ipsecSecret = ipsecSecret,
        username = username,
        password = password,
        saveLogin = username.isNotEmpty() || password.isNotEmpty(),
        ipsecUserCert = userCert,
        ipsecCaCert = caCert,
        ipsecServerCert = serverCert,
        proxyManual = proxyManual,
        proxyHost = proxyHost.trim(),
        proxyPort = proxyPort.trim(),
        state = existing?.state ?: NetworkSettingsLogic.VPN_STATE_DISCONNECTED,
        isAlwaysOn = alwaysOn && canManageProfileLockdown,
        isInsecureLegacy = false,
    )

    fun submit(connectNow: Boolean) {
        val err = NetworkSettingsLogic.validateVpnProfile(
            name = name,
            type = type,
            server = server,
            ipsecIdentifier = ipsecId,
            ipsecSecret = ipsecSecret,
            userCert = userCert,
            proxyManual = proxyManual,
            proxyHost = proxyHost,
            proxyPort = proxyPort,
        )
        if (err != null) {
            localError = err
            return
        }
        localError = null
        onSave(buildProfile(), connectNow)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            modifier = Modifier.imePadding(),
            header = {
                ScreenHeader(
                    title = if (isEdit) "Edit VPN profile" else "Add VPN profile",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                ) {
                    if (isEdit && existing != null) {
                        CircleIconButton(
                            icon = VibeIcons.Trash,
                            contentDescription = "Forget VPN profile",
                            onClick = { showDeleteConfirm = true },
                            size = 44.dp,
                            iconSize = 20.dp,
                        )
                    }
                }
            },
            bottomPadding = 120.dp,
        ) {
            if (isLegacyDeprecated && existing != null) {
                SettingsFootnote(
                    "This profile uses a deprecated legacy VPN protocol (PPTP/L2TP/IPSec Xauth) " +
                        "that Android 17 no longer supports. Delete it and create an IKEv2/IPSec profile instead.",
                )
                Spacer(Modifier.height(16.dp))
                NetworkPillButton(
                    text = "Delete legacy profile",
                    filled = true,
                    onClick = { showDeleteConfirm = true },
                )
            } else {
                NetworkUnderlineField(
                    label = "Name*",
                    value = name,
                    onValueChange = { name = it; localError = null },
                    placeholder = "Work VPN",
                )

                SectionLabel("Type", top = 16.dp)
                val types = NetworkSettingsLogic.VpnTypeOption.entries
                NetworkChipRow(
                    items = types.map { it.label to (it == type) },
                    onSelect = { idx -> type = types[idx]; localError = null },
                )

                NetworkUnderlineField(
                    label = "Server address*",
                    value = server,
                    onValueChange = { server = it; localError = null },
                    placeholder = "vpn.example.com",
                )
                NetworkUnderlineField(
                    label = "IPSec identifier*",
                    value = ipsecId,
                    onValueChange = { ipsecId = it; localError = null },
                    placeholder = "client-id",
                )

                when (type) {
                    NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_USER_PASS -> {
                        NetworkUnderlineField(
                            label = "Username",
                            value = username,
                            onValueChange = { username = it; localError = null },
                            placeholder = "Optional",
                        )
                        NetworkUnderlineField(
                            label = "Password",
                            value = password,
                            onValueChange = { password = it; localError = null },
                            placeholder = "Optional",
                            isPassword = true,
                            showPassword = showSecret,
                            onToggleShowPassword = { showSecret = !showSecret },
                        )
                    }
                    NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_PSK -> {
                        NetworkUnderlineField(
                            label = "IPSec pre-shared key*",
                            value = ipsecSecret,
                            onValueChange = { ipsecSecret = it; localError = null },
                            placeholder = "Enter pre-shared key",
                            isPassword = true,
                            showPassword = showSecret,
                            onToggleShowPassword = { showSecret = !showSecret },
                        )
                    }
                    NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_RSA -> {
                        SectionLabel("IPSec user certificate*", top = 12.dp)
                        if (userCertAliases.isEmpty()) {
                            SettingsFootnote("No user certificates installed in this profile’s keystore.")
                        } else {
                            NetworkChipRow(
                                items = userCertAliases.map { it to (it == userCert) },
                                onSelect = { idx -> userCert = userCertAliases[idx]; localError = null },
                            )
                        }
                    }
                }

                if (type != NetworkSettingsLogic.VpnTypeOption.IKEV2_IPSEC_PSK && caCertAliases.isNotEmpty()) {
                    SectionLabel("IPSec CA certificate", top = 12.dp)
                    val caChoices = listOf("" to "(don’t verify server)") + caCertAliases.map { it to it }
                    NetworkChipRow(
                        items = caChoices.map { it.second to (it.first == caCert) },
                        onSelect = { idx -> caCert = caChoices[idx].first },
                    )
                    SectionLabel("IPSec server certificate", top = 12.dp)
                    val srvChoices = listOf("" to "(received from server)") + caCertAliases.map { it to it }
                    NetworkChipRow(
                        items = srvChoices.map { it.second to (it.first == serverCert) },
                        onSelect = { idx -> serverCert = srvChoices[idx].first },
                    )
                }

                ListRow(
                    title = "Show advanced options",
                    subtitle = if (proxyManual) "Manual proxy" else "Proxy: None",
                    onClick = { showAdvanced = !showAdvanced },
                    trailing = {
                        VibeText(
                            text = if (showAdvanced) "Hide" else "Show",
                            style = VibeTheme.type.supporting,
                            alpha = VibeAlpha.Muted,
                        )
                    },
                )
                if (showAdvanced) {
                    SectionLabel("Proxy", top = 12.dp)
                    NetworkChipRow(
                        items = listOf("None" to !proxyManual, "Manual" to proxyManual),
                        onSelect = { idx -> proxyManual = idx == 1; localError = null },
                    )
                    if (proxyManual) {
                        NetworkUnderlineField(
                            label = "Proxy hostname",
                            value = proxyHost,
                            onValueChange = { proxyHost = it; localError = null },
                            placeholder = "proxy.example.com",
                        )
                        NetworkUnderlineField(
                            label = "Proxy port",
                            value = proxyPort,
                            onValueChange = { proxyPort = it; localError = null },
                            placeholder = "8080",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                }

                if (canManageProfileLockdown) {
                    val validLockdown = NetworkSettingsLogic.isValidVpnLockdownProfile(
                        type = type,
                        server = server,
                        ipsecIdentifier = ipsecId,
                        username = username,
                        password = password,
                        ipsecSecret = ipsecSecret,
                        userCert = userCert,
                    )
                    SettingsSwitchRow(
                        title = "Always-on VPN",
                        subtitle = if (validLockdown) {
                            "Stay connected to this VPN and block connections without VPN (lockdown)"
                        } else {
                            "Enter server, identifier, and credentials to enable Always-on VPN"
                        },
                        checked = alwaysOn && validLockdown,
                        enabled = validLockdown,
                        onCheckedChange = { alwaysOn = it },
                    )
                    if (alwaysOn && validLockdown) {
                        SettingsFootnote(
                            "Block connections without VPN is active for built-in Always-on VPN " +
                                "(AOSP LockdownVpnTracker). Traffic will only pass through this VPN.",
                        )
                    }
                } else {
                    SettingsFootnote(
                        "Always-on VPN for built-in profiles is only available for the main user.",
                    )
                }

                if (!localError.isNullOrBlank()) {
                    VibeText(
                        text = localError!!,
                        style = VibeTheme.type.supporting,
                        color = VibeTheme.colors.accent,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Save",
                        onClick = { submit(connectNow = false) },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Connect",
                        filled = true,
                        onClick = { submit(connectNow = true) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (showDeleteConfirm && existing != null) {
            NetworkBottomSheet(
                title = "Forget VPN?",
                body = "Remove ${existing.name} from this phone?",
                onDismiss = { showDeleteConfirm = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showDeleteConfirm = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Forget",
                        filled = true,
                        onClick = {
                            showDeleteConfirm = false
                            onDelete(existing.key)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 9. VPN App Detail (`AppManagementFragment`) ====================

/** Settings › VPN › VPN app management (AOSP `AppManagementFragment`). */
@Composable
fun SetVpnAppDetailScreen(
    app: VpnAppItemUi,
    onBack: () -> Unit = {},
    onToggleAlwaysOn: (Boolean) -> Unit = {},
    onToggleLockdown: (Boolean) -> Unit = {},
    onDisconnect: () -> Unit = {},
    onForget: () -> Unit = {},
) {
    var showForgetConfirm by remember { mutableStateOf(false) }
    var showLockdownConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = app.label,
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SettingsValueRow(
                title = "Version",
                value = app.versionName.ifBlank { "Unknown" },
            )
            SettingsSwitchRow(
                title = "Always-on VPN",
                subtitle = if (app.alwaysOnSupported) {
                    "Stay connected to VPN at all times"
                } else {
                    "Always-on VPN isn’t supported by this app"
                },
                checked = app.isAlwaysOn,
                enabled = app.alwaysOnSupported && !app.managedByAdmin,
                onCheckedChange = onToggleAlwaysOn,
            )
            SettingsSwitchRow(
                title = "Block connections without VPN",
                subtitle = "Drop all traffic that doesn’t go through this VPN",
                checked = app.isLockdown,
                enabled = app.isAlwaysOn && !app.managedByAdmin,
                onCheckedChange = { want ->
                    if (want) showLockdownConfirm = true else onToggleLockdown(false)
                },
            )
            if (app.connected) {
                ListRow(
                    title = "Disconnect",
                    subtitle = "End the active VPN session",
                    onClick = onDisconnect,
                )
            }
            if (!app.managedByAdmin) {
                ListRow(
                    title = "Forget VPN",
                    subtitle = "Revoke VPN authorization for this app",
                    onClick = { showForgetConfirm = true },
                )
            }
        }

        if (showLockdownConfirm) {
            NetworkBottomSheet(
                title = "Block connections without VPN?",
                body = "When on, this phone can only connect to the internet through ${app.label}.",
                onDismiss = { showLockdownConfirm = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showLockdownConfirm = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Turn on",
                        filled = true,
                        onClick = {
                            showLockdownConfirm = false
                            onToggleLockdown(true)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (showForgetConfirm) {
            NetworkBottomSheet(
                title = "Forget VPN?",
                body = "Disconnect and remove VPN permission for ${app.label}?",
                onDismiss = { showForgetConfirm = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showForgetConfirm = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Forget",
                        filled = true,
                        onClick = {
                            showForgetConfirm = false
                            onForget()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 10. Private DNS (`PrivateDnsModeDialogPreference`) ====================

/** Settings › Network and internet › Private DNS (AOSP `PrivateDnsModeDialogPreference`). */
@Composable
fun SetPrivateDnsScreen(
    state: PrivateDnsUi,
    onBack: () -> Unit = {},
    onSave: (NetworkSettingsLogic.PrivateDnsMode, String) -> Unit = { _, _ -> },
) {
    var selectedMode by remember(state) { mutableStateOf(state.mode) }
    var hostname by remember(state) { mutableStateOf(state.hostname) }
    var localError by remember { mutableStateOf<String?>(null) }

    val editable = state.isAdminUser && !state.disallowedByAdmin
    val hasChanges = selectedMode != state.mode ||
        (selectedMode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME &&
            hostname.trim() != state.hostname.trim())

    fun submitSave() {
        if (selectedMode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME) {
            val err = NetworkSettingsLogic.validatePrivateDnsHostname(hostname)
            if (err != null) {
                localError = err
                return
            }
        }
        localError = null
        onSave(selectedMode, hostname.trim())
    }

    ListScreen(
        modifier = Modifier.imePadding(),
        header = {
            ScreenHeader(
                title = "Private DNS",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 120.dp,
    ) {
        SettingsValueRow(
            title = "Status",
            value = state.statusSummary,
        )
        if (!editable) {
            SettingsFootnote(
                if (state.disallowedByAdmin) {
                    "Private DNS settings are disabled by your administrator."
                } else {
                    "Private DNS can only be changed by the device owner."
                },
            )
        }

        SectionLabel("Select Private DNS Mode", top = 16.dp)
        NetworkSettingsLogic.PrivateDnsMode.entries.forEach { mode ->
            NetworkRadioRow(
                title = mode.label,
                selected = selectedMode == mode,
                enabled = editable,
                onClick = {
                    selectedMode = mode
                    localError = null
                },
            )
        }

        if (selectedMode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME) {
            NetworkUnderlineField(
                label = "Hostname",
                value = hostname,
                onValueChange = { hostname = it; localError = null },
                placeholder = "Enter hostname of DNS provider",
                enabled = editable,
                imeAction = ImeAction.Done,
                onDone = { if (editable) submitSave() },
            )
        }

        if (!localError.isNullOrBlank()) {
            VibeText(
                text = localError!!,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        if (editable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NetworkPillButton(
                    text = "Cancel",
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "Save",
                    filled = true,
                    enabled = hasChanges || selectedMode == NetworkSettingsLogic.PrivateDnsMode.PROVIDER_HOSTNAME,
                    onClick = { submitSave() },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// ==================== 11 & 12. Data Saver (`DataSaverSummary` & `UnrestrictedDataAccess`) ====================

/** Settings › Network and internet › Data Saver (AOSP `DataSaverSummary`). */
@Composable
fun SetDataSaverScreen(
    state: DataSaverUi,
    onBack: () -> Unit = {},
    onToggleDataSaver: (Boolean) -> Unit = {},
    onOpenUnrestrictedData: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Data Saver",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use Data Saver",
            checked = state.enabled,
            onCheckedChange = onToggleDataSaver,
            leading = { IconBadge(VibeIcons.Download) },
        )
        ListRow(
            title = if (state.hasMobileData) {
                "Unrestricted mobile data"
            } else {
                "Unrestricted metered Wi-Fi data"
            },
            subtitle = NetworkSettingsLogic.formatUnrestrictedDataSummary(state.unrestrictedUserAppCount),
            onClick = onOpenUnrestrictedData,
        )
        SettingsFootnote(
            "To help reduce data usage, Data Saver prevents some apps from sending or receiving data " +
                "in the background. An app you’re currently using can access data, but may do so less " +
                "frequently. This may mean, for example, that images don’t display until you tap them.",
        )
    }
}

/** Settings › Data Saver › Unrestricted mobile data (AOSP `UnrestrictedDataAccess`). */
@Composable
fun SetUnrestrictedDataScreen(
    apps: List<DataSaverAppEntryUi>,
    hasMobileData: Boolean = true,
    onBack: () -> Unit = {},
    onToggleApp: (DataSaverAppEntryUi, Boolean) -> Unit = { _, _ -> },
    onOpenAppDataUsage: (DataSaverAppEntryUi) -> Unit = {},
) {
    val searchState = rememberTextFieldState()
    var showSystem by remember { mutableStateOf(false) }
    val query = searchState.text.toString().trim().lowercase()
    val filtered = remember(apps, showSystem, query) {
        apps.filter { app ->
            (showSystem || !app.isSystem) &&
                (query.isEmpty() ||
                    app.label.lowercase().contains(query) ||
                    app.packageName.lowercase().contains(query))
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = if (hasMobileData) "Unrestricted mobile data" else "Unrestricted data",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
                halo = halo,
            )
        },
        pinned = {
            FloatingSearchField(
                state = searchState,
                placeholder = "Search apps",
            )
        },
        pinnedBottomGap = 12.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip(
                text = "Show system",
                selected = showSystem,
                onClick = { showSystem = !showSystem },
            )
        }
        if (filtered.isEmpty()) {
            SettingsFootnote("No matching apps.")
        } else {
            filtered.forEach { app ->
                if (app.backgroundRestricted) {
                    // AOSP UnrestrictedDataAccessPreference.java:99-111 hides switch & opens AppDataUsage
                    ListRow(
                        title = app.label,
                        subtitle = "Background data is turned off",
                        onClick = { onOpenAppDataUsage(app) },
                    )
                } else {
                    SettingsSwitchRow(
                        title = app.label,
                        subtitle = if (app.immutable) "Required by system" else null,
                        checked = app.unrestrictedAllowed,
                        enabled = !app.immutable,
                        onCheckedChange = { allow -> onToggleApp(app, allow) },
                    )
                }
            }
        }
    }
}

// ==================== 13-15. Mobile Network, SIMs & APNs ====================

/** Settings › Network and internet › SIMs (AOSP `NetworkCellularGroupProvider` / `MobileNetworkListFragment`). */
@Composable
fun SetMobileSimsScreen(
    state: MobileSimsUi,
    onBack: () -> Unit = {},
    onSelectSim: (SimSubscriptionUi) -> Unit = {},
    onSetDefaultVoice: (Int) -> Unit = {},
    onSetDefaultSms: (Int) -> Unit = {},
    onSetDefaultData: (Int) -> Unit = {},
    onOpenEsimManager: () -> Unit = {},
    onLaunchDeviceEntry: (DeviceSettingsEntry) -> Unit = {},
) {
    val activeSims = remember(state.subscriptions) {
        state.subscriptions.filter { it.isActive }
    }
    ListScreen(
        header = {
            ScreenHeader(
                title = "SIMs",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.subscriptions.isEmpty()) {
            SettingsFootnote("No SIM cards detected.")
        } else {
            state.subscriptions.forEach { sim ->
                val subParts = buildList {
                    if (sim.carrierName.isNotBlank() && sim.carrierName != sim.displayName) {
                        add(sim.carrierName)
                    }
                    if (sim.number.isNotBlank()) add(sim.number)
                    if (sim.isEmbedded) add("eSIM") else add("SIM ${sim.slotIndex + 1}")
                    if (!sim.isActive) add("Inactive")
                }
                ListRow(
                    height = 76.dp,
                    onClick = { onSelectSim(sim) },
                    leading = {
                        IconBadge(VibeIcons.SimCard)
                    },
                    trailing = {
                        val displayTint = NetworkSettingsLogic.SIM_COLOR_PRESETS.firstOrNull {
                            it.storageArgb == sim.iconTint
                        }?.displayDarkArgb ?: sim.iconTint
                        if (displayTint != 0) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(displayTint)),
                            )
                        }
                    },
                ) {
                    VibeTextLine(sim.displayName, vibeTextStyle(19.sp))
                    VibeTextLine(
                        subParts.joinToString(" · "),
                        vibeTextStyle(14.sp),
                        alpha = VibeAlpha.Muted,
                    )
                }
            }
        }

        if (activeSims.size >= 2) {
            SectionLabel("Your primary SIMs", top = 20.dp)
            SectionLabel("Calls", top = 12.dp)
            val voiceChoices = activeSims.map { it.subId to it.displayName } + (-1 to "Ask every time")
            NetworkChipRow(
                items = voiceChoices.map { it.second to (it.first == state.defaultVoiceSubId) },
                onSelect = { idx -> onSetDefaultVoice(voiceChoices[idx].first) },
            )

            SectionLabel("Texts", top = 12.dp)
            val smsChoices = activeSims.map { it.subId to it.displayName } +
                if (state.smsAskEveryTimeSupported) listOf(-1 to "Ask every time") else emptyList()
            NetworkChipRow(
                items = smsChoices.map { it.second to (it.first == state.defaultSmsSubId) },
                onSelect = { idx -> onSetDefaultSms(smsChoices[idx].first) },
            )

            SectionLabel("Mobile data", top = 12.dp)
            NetworkChipRow(
                items = activeSims.map { it.displayName to (it.subId == state.defaultDataSubId) },
                onSelect = { idx -> onSetDefaultData(activeSims[idx].subId) },
            )
        }

        if (state.hasEsimManager || state.deviceEntries.isNotEmpty()) {
            SectionLabel("eSIM", top = 20.dp)
            if (state.hasEsimManager) {
                SettingsEntryRow(
                    SettingsEntry(
                        VibeIcons.Plus,
                        "Add or manage eSIMs",
                        "Open eSIM profiles (OpenEUICC)",
                        onClick = onOpenEsimManager,
                    ),
                )
            }
            state.deviceEntries.forEach { entry ->
                SettingsEntryRow(
                    SettingsEntry(
                        VibeIcons.SimCard,
                        entry.title,
                        entry.summary.orEmpty(),
                        onClick = { onLaunchDeviceEntry(entry) },
                    ),
                )
            }
        }
    }
}

/** Settings › SIMs › Mobile network detail (AOSP `MobileNetworkSettings`). */
@Composable
fun SetMobileNetworkDetailScreen(
    sim: SimSubscriptionUi,
    onBack: () -> Unit = {},
    onToggleSimEnabled: (Boolean) -> Unit = {},
    onRenameAndColor: (String, Int) -> Unit = { _, _ -> },
    onToggleMobileData: (Boolean) -> Unit = {},
    onToggleRoaming: (Boolean) -> Unit = {},
    onSelectPreferredNetwork: (NetworkSettingsLogic.PreferredNetworkOption) -> Unit = {},
    onToggle2gProtection: (Boolean) -> Unit = {},
    onToggleVolte: (Boolean) -> Unit = {},
    onUpdateWifiCalling: (Boolean, Int) -> Unit = { _, _ -> },
    onOpenApns: () -> Unit = {},
    onOpenEsimManager: () -> Unit = {},
) {
    var showEditSheet by remember { mutableStateOf(false) }
    var showRoamingConfirm by remember { mutableStateOf(false) }
    var editName by remember(sim) { mutableStateOf(sim.displayName) }
    var editColor by remember(sim) { mutableIntStateOf(sim.iconTint) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = sim.displayName,
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                ) {
                    CircleIconButton(
                        icon = VibeIcons.Pen,
                        contentDescription = "Edit SIM name and color",
                        onClick = {
                            editName = sim.displayName
                            editColor = sim.iconTint
                            showEditSheet = true
                        },
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                }
            },
        ) {
            if (sim.canDisablePhysical) {
                SettingsSwitchRow(
                    title = "Use SIM",
                    subtitle = if (sim.inCallOrAirplane) {
                        "Unavailable during calls or airplane mode"
                    } else {
                        "Enable or disable this SIM card"
                    },
                    checked = sim.isEnabled,
                    enabled = !sim.inCallOrAirplane,
                    onCheckedChange = onToggleSimEnabled,
                )
            } else if (sim.isEmbedded) {
                ListRow(
                    title = "Manage eSIM profile",
                    subtitle = "Enable, switch, or remove in OpenEUICC",
                    onClick = onOpenEsimManager,
                )
            }

            SettingsSwitchRow(
                title = "Mobile data",
                subtitle = "Access data using mobile network",
                checked = sim.mobileDataEnabled,
                enabled = sim.isActive,
                onCheckedChange = onToggleMobileData,
            )
            SettingsSwitchRow(
                title = "Roaming",
                subtitle = "Connect to data services when roaming",
                checked = sim.roamingEnabled,
                enabled = sim.isActive,
                onCheckedChange = { enable ->
                    if (enable) showRoamingConfirm = true else onToggleRoaming(false)
                },
            )

            SectionLabel("Preferred network type", top = 20.dp)
            NetworkChipRow(
                items = sim.supportedNetworkOptions.map { it.label to (it == sim.preferredNetworkOption) },
                onSelect = { idx -> onSelectPreferredNetwork(sim.supportedNetworkOptions[idx]) },
            )

            if (sim.supports2gProtection) {
                SettingsSwitchRow(
                    title = "2G network protection",
                    subtitle = "Prevent your phone from connecting to less secure 2G networks",
                    checked = sim.protect2gEnabled,
                    enabled = sim.isActive,
                    onCheckedChange = onToggle2gProtection,
                )
            }

            if (sim.supportsVolte || sim.supportsWifiCalling) {
                SectionLabel("Calling", top = 20.dp)
                if (sim.supportsVolte) {
                    SettingsSwitchRow(
                        title = "4G Calling (VoLTE)",
                        subtitle = "Use 4G services to improve voice and other communications",
                        checked = sim.volteEnabled,
                        onCheckedChange = onToggleVolte,
                    )
                }
                if (sim.supportsWifiCalling) {
                    SettingsSwitchRow(
                        title = "Wi-Fi calling",
                        subtitle = if (sim.wifiCallingEnabled) {
                            NetworkSettingsLogic.wifiCallingModeLabel(sim.wifiCallingMode)
                        } else {
                            "Off"
                        },
                        checked = sim.wifiCallingEnabled,
                        onCheckedChange = { on -> onUpdateWifiCalling(on, sim.wifiCallingMode) },
                    )
                    if (sim.wifiCallingEnabled) {
                        val modes = listOf(
                            NetworkSettingsLogic.WFC_MODE_WIFI_PREFERRED,
                            NetworkSettingsLogic.WFC_MODE_CELLULAR_PREFERRED,
                            NetworkSettingsLogic.WFC_MODE_WIFI_ONLY,
                        )
                        NetworkChipRow(
                            items = modes.map {
                                NetworkSettingsLogic.wifiCallingModeLabel(it) to (it == sim.wifiCallingMode)
                            },
                            onSelect = { idx -> onUpdateWifiCalling(true, modes[idx]) },
                        )
                    }
                }
            }

            SectionLabel("Advanced", top = 20.dp)
            ListRow(
                title = "Access Point Names",
                subtitle = "Configure carrier APNs",
                onClick = onOpenApns,
            )
            if (sim.number.isNotBlank()) {
                SettingsValueRow(title = "Phone number", value = sim.number)
            }
            SettingsValueRow(
                title = "Color",
                value = NetworkSettingsLogic.simColorName(sim.iconTint),
                onClick = {
                    editName = sim.displayName
                    editColor = sim.iconTint
                    showEditSheet = true
                },
            )
        }

        if (showEditSheet) {
            NetworkBottomSheet(
                title = "Edit SIM",
                onDismiss = { showEditSheet = false },
            ) {
                NetworkUnderlineField(
                    label = "SIM name",
                    value = editName,
                    onValueChange = { editName = it },
                    placeholder = "SIM ${sim.slotIndex + 1}",
                )
                SectionLabel("Color", top = 8.dp)
                NetworkChipRow(
                    items = NetworkSettingsLogic.SIM_COLOR_PRESETS.map { preset ->
                        preset.name to (preset.storageArgb == editColor)
                    },
                    onSelect = { idx ->
                        editColor = NetworkSettingsLogic.SIM_COLOR_PRESETS[idx].storageArgb
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showEditSheet = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Save",
                        filled = true,
                        enabled = editName.trim().isNotEmpty(),
                        onClick = {
                            showEditSheet = false
                            onRenameAndColor(editName.trim(), editColor)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (showRoamingConfirm) {
            NetworkBottomSheet(
                title = "Allow data roaming?",
                body = "You may incur significant roaming charges.",
                onDismiss = { showRoamingConfirm = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showRoamingConfirm = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "OK",
                        filled = true,
                        onClick = {
                            showRoamingConfirm = false
                            onToggleRoaming(true)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Settings › SIMs › Mobile network › Access Point Names (AOSP `ApnSettings`). */
@Composable
fun SetApnListScreen(
    apns: List<ApnEntryUi>,
    onBack: () -> Unit = {},
    onSelectPreferred: (ApnEntryUi) -> Unit = {},
    onEditApn: (ApnEntryUi) -> Unit = {},
    onAddApn: () -> Unit = {},
    onResetDefault: () -> Unit = {},
) {
    var showResetConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "APNs",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                ) {
                    CircleIconButton(
                        icon = VibeIcons.Plus,
                        contentDescription = "New APN",
                        onClick = onAddApn,
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                    CircleIconButton(
                        icon = VibeIcons.RotateCcw,
                        contentDescription = "Reset to default",
                        onClick = { showResetConfirm = true },
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                }
            },
        ) {
            if (apns.isEmpty()) {
                SettingsFootnote("Access Point Name settings aren’t available for this SIM.")
            } else {
                apns.forEach { apn ->
                    ListRow(
                        height = 76.dp,
                        onClick = { onSelectPreferred(apn) },
                        trailing = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (apn.selected) {
                                    VibeIcon(
                                        icon = VibeIcons.Check,
                                        size = 20.dp,
                                        tint = VibeTheme.colors.accent,
                                    )
                                }
                                CircleIconButton(
                                    icon = VibeIcons.Pen,
                                    contentDescription = "Edit ${apn.name}",
                                    onClick = { onEditApn(apn) },
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    outlined = false,
                                )
                            }
                        },
                    ) {
                        VibeTextLine(apn.name.ifBlank { apn.apn }, vibeTextStyle(19.sp))
                        VibeTextLine(
                            listOfNotNull(
                                apn.apn.takeIf { it.isNotBlank() },
                                apn.type.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            vibeTextStyle(14.sp),
                            alpha = VibeAlpha.Muted,
                        )
                    }
                }
            }
        }

        if (showResetConfirm) {
            NetworkBottomSheet(
                title = "Reset to default?",
                body = "Restore default carrier Access Point Names?",
                onDismiss = { showResetConfirm = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showResetConfirm = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Reset",
                        filled = true,
                        onClick = {
                            showResetConfirm = false
                            onResetDefault()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Settings › APNs › Edit access point (AOSP `ApnEditPageProvider`). */
@Composable
fun SetApnEditScreen(
    existing: ApnEntryUi?,
    onBack: () -> Unit = {},
    onSave: (ApnEntryUi) -> Unit = {},
    onDelete: (Long) -> Unit = {},
) {
    val isEdit = existing != null && existing.id >= 0L
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var apn by remember(existing) { mutableStateOf(existing?.apn.orEmpty()) }
    var proxy by remember(existing) { mutableStateOf(existing?.proxy.orEmpty()) }
    var port by remember(existing) { mutableStateOf(existing?.port.orEmpty()) }
    var user by remember(existing) { mutableStateOf(existing?.user.orEmpty()) }
    var password by remember(existing) { mutableStateOf(existing?.password.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var server by remember(existing) { mutableStateOf(existing?.server.orEmpty()) }
    var mmsc by remember(existing) { mutableStateOf(existing?.mmsc.orEmpty()) }
    var mmsProxy by remember(existing) { mutableStateOf(existing?.mmsProxy.orEmpty()) }
    var mmsPort by remember(existing) { mutableStateOf(existing?.mmsPort.orEmpty()) }
    var type by remember(existing) { mutableStateOf(existing?.type?.ifBlank { "default,supl" } ?: "default,supl") }
    var authType by remember(existing) { mutableIntStateOf(existing?.authType ?: 0) }
    var protocol by remember(existing) { mutableStateOf(existing?.protocol ?: "IPV4V6") }
    var roamingProtocol by remember(existing) { mutableStateOf(existing?.roamingProtocol ?: "IPV4V6") }
    var carrierEnabled by remember(existing) { mutableStateOf(existing?.carrierEnabled ?: true) }
    var localError by remember { mutableStateOf<String?>(null) }

    fun submitSave() {
        val err = NetworkSettingsLogic.validateApnDraft(name, apn)
        if (err != null) {
            localError = err
            return
        }
        localError = null
        onSave(
            ApnEntryUi(
                id = existing?.id ?: -1L,
                name = name.trim(),
                apn = apn.trim(),
                type = type.trim(),
                selected = existing?.selected == true,
                proxy = proxy.trim(),
                port = port.trim(),
                user = user.trim(),
                password = password,
                server = server.trim(),
                mmsc = mmsc.trim(),
                mmsProxy = mmsProxy.trim(),
                mmsPort = mmsPort.trim(),
                authType = authType,
                protocol = protocol,
                roamingProtocol = roamingProtocol,
                carrierEnabled = carrierEnabled,
            ),
        )
    }

    ListScreen(
        modifier = Modifier.imePadding(),
        header = {
            ScreenHeader(
                title = if (isEdit) "Edit access point" else "New access point",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                if (isEdit && existing != null) {
                    CircleIconButton(
                        icon = VibeIcons.Trash,
                        contentDescription = "Delete APN",
                        onClick = { onDelete(existing.id) },
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                }
            }
        },
        bottomPadding = 120.dp,
    ) {
        NetworkUnderlineField(
            label = "Name*",
            value = name,
            onValueChange = { name = it; localError = null },
            placeholder = "Carrier Internet",
        )
        NetworkUnderlineField(
            label = "APN*",
            value = apn,
            onValueChange = { apn = it; localError = null },
            placeholder = "internet",
        )
        NetworkUnderlineField(
            label = "APN type",
            value = type,
            onValueChange = { type = it },
            placeholder = "default,supl",
        )
        NetworkUnderlineField(
            label = "Proxy",
            value = proxy,
            onValueChange = { proxy = it },
            placeholder = "Not set",
        )
        NetworkUnderlineField(
            label = "Port",
            value = port,
            onValueChange = { port = it },
            placeholder = "Not set",
            keyboardType = KeyboardType.Number,
        )
        NetworkUnderlineField(
            label = "Username",
            value = user,
            onValueChange = { user = it },
            placeholder = "Not set",
        )
        NetworkUnderlineField(
            label = "Password",
            value = password,
            onValueChange = { password = it },
            placeholder = "Not set",
            isPassword = true,
            showPassword = showPassword,
            onToggleShowPassword = { showPassword = !showPassword },
        )
        NetworkUnderlineField(
            label = "Server",
            value = server,
            onValueChange = { server = it },
            placeholder = "Not set",
        )
        NetworkUnderlineField(
            label = "MMSC",
            value = mmsc,
            onValueChange = { mmsc = it },
            placeholder = "Not set",
        )
        NetworkUnderlineField(
            label = "MMS proxy",
            value = mmsProxy,
            onValueChange = { mmsProxy = it },
            placeholder = "Not set",
        )
        NetworkUnderlineField(
            label = "MMS port",
            value = mmsPort,
            onValueChange = { mmsPort = it },
            placeholder = "Not set",
            keyboardType = KeyboardType.Number,
        )

        SectionLabel("Authentication type", top = 16.dp)
        val authChoices = listOf(0, 1, 2, 3)
        NetworkChipRow(
            items = authChoices.map { NetworkSettingsLogic.apnAuthTypeLabel(it) to (it == authType) },
            onSelect = { idx -> authType = authChoices[idx] },
        )

        val protoChoices = listOf("IP", "IPV6", "IPV4V6")
        SectionLabel("APN protocol", top = 12.dp)
        NetworkChipRow(
            items = protoChoices.map { NetworkSettingsLogic.apnProtocolLabel(it) to (it == protocol) },
            onSelect = { idx -> protocol = protoChoices[idx] },
        )

        SectionLabel("APN roaming protocol", top = 12.dp)
        NetworkChipRow(
            items = protoChoices.map { NetworkSettingsLogic.apnProtocolLabel(it) to (it == roamingProtocol) },
            onSelect = { idx -> roamingProtocol = protoChoices[idx] },
        )

        SettingsSwitchRow(
            title = "Enable/disable APN",
            checked = carrierEnabled,
            onCheckedChange = { carrierEnabled = it },
        )

        if (!localError.isNullOrBlank()) {
            VibeText(
                text = localError!!,
                style = VibeTheme.type.supporting,
                color = VibeTheme.colors.accent,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NetworkPillButton(
                text = "Cancel",
                onClick = onBack,
                modifier = Modifier.weight(1f),
            )
            NetworkPillButton(
                text = "Save",
                filled = true,
                onClick = { submitSave() },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ==================== 16. Cast (`WifiDisplaySettings`) ====================

/** Settings › Connected devices › Cast (AOSP `WifiDisplaySettings`). */
@Composable
fun SetCastScreen(
    state: CastUi,
    onBack: () -> Unit = {},
    onToggleWirelessDisplay: (Boolean) -> Unit = {},
    onScan: () -> Unit = {},
    onConnect: (CastDeviceUi) -> Unit = {},
    onDisconnect: () -> Unit = {},
    onRename: (CastDeviceUi, String) -> Unit = { _, _ -> },
    onForget: (CastDeviceUi) -> Unit = {},
) {
    var optionsDevice by remember { mutableStateOf<CastDeviceUi?>(null) }
    var renameText by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Cast",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                ) {
                    if (state.supported && state.wirelessDisplayEnabled) {
                        CircleIconButton(
                            icon = VibeIcons.Refresh,
                            contentDescription = "Scan for displays",
                            onClick = onScan,
                            size = 44.dp,
                            iconSize = 20.dp,
                        )
                    }
                }
            },
        ) {
            if (!state.supported) {
                SettingsFootnote("Wireless display is not supported on this device.")
            } else {
                SettingsSwitchRow(
                    title = "Enable wireless display",
                    subtitle = if (state.scanning) "Looking for nearby displays…" else "Discover and cast to Miracast displays",
                    checked = state.wirelessDisplayEnabled,
                    onCheckedChange = onToggleWirelessDisplay,
                    leading = { IconBadge(VibeIcons.Cast) },
                )

                SectionLabel("Devices", top = 20.dp)
                if (state.devices.isEmpty()) {
                    SettingsFootnote("No nearby devices were found.")
                } else {
                    state.devices.forEach { dev ->
                        ListRow(
                            height = 76.dp,
                            onClick = {
                                if (dev.connected || dev.remembered) {
                                    optionsDevice = dev
                                    renameText = dev.name
                                } else {
                                    onConnect(dev)
                                }
                            },
                            leading = { IconBadge(VibeIcons.Tv) },
                            trailing = {
                                if (dev.remembered || dev.connected) {
                                    CircleIconButton(
                                        icon = VibeIcons.Gear,
                                        contentDescription = "Options for ${dev.name}",
                                        onClick = {
                                            optionsDevice = dev
                                            renameText = dev.name
                                        },
                                        size = 40.dp,
                                        iconSize = 18.dp,
                                        outlined = false,
                                    )
                                }
                            },
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VibeTextLine(dev.name, vibeTextStyle(19.sp))
                                if (dev.connected) AccentDot()
                            }
                            VibeTextLine(dev.status, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
                        }
                    }
                }
            }
        }

        val target = optionsDevice
        if (target != null) {
            NetworkBottomSheet(
                title = "Wireless display options",
                body = target.name,
                onDismiss = { optionsDevice = null },
            ) {
                if (!target.isMediaRouterRoute) {
                    NetworkUnderlineField(
                        label = "Display name",
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = target.name,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (target.connected) {
                        NetworkPillButton(
                            text = "Disconnect",
                            onClick = {
                                optionsDevice = null
                                onDisconnect()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else if (target.available) {
                        NetworkPillButton(
                            text = "Connect",
                            onClick = {
                                optionsDevice = null
                                onConnect(target)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (target.remembered && !target.isMediaRouterRoute) {
                        NetworkPillButton(
                            text = "Forget",
                            onClick = {
                                optionsDevice = null
                                onForget(target)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (!target.isMediaRouterRoute) {
                    NetworkPillButton(
                        text = "Done",
                        filled = true,
                        onClick = {
                            val trimmed = renameText.trim()
                            optionsDevice = null
                            if (trimmed.isNotEmpty() && trimmed != target.name) {
                                onRename(target, trimmed)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ==================== 17. Printing (`PrintSettingsFragment` & `PrintServiceSettingsFragment`) ====================

/** Settings › Connected devices › Printing (AOSP `PrintSettingsFragment`). */
@Composable
fun SetPrintingScreen(
    state: PrintingUi,
    onBack: () -> Unit = {},
    onOpenService: (PrintServiceItemUi) -> Unit = {},
    onCancelJob: (PrintJobItemUi) -> Unit = {},
    onRestartJob: (PrintJobItemUi) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Printing",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (!state.supported || state.disallowedByAdmin) {
            SettingsFootnote(
                if (state.disallowedByAdmin) {
                    "Printing is disabled by your administrator."
                } else {
                    "Printing is not supported on this device."
                },
            )
        } else {
            if (state.jobs.isNotEmpty()) {
                SectionLabel("Active print jobs", top = 12.dp)
                state.jobs.forEach { job ->
                    ListRow(
                        title = job.label,
                        subtitle = listOfNotNull(
                            job.stateLabel,
                            job.printerName.takeIf { it.isNotBlank() },
                        ).joinToString(" · "),
                        leading = { IconBadge(VibeIcons.Printer) },
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (job.canRestart) {
                                    CircleIconButton(
                                        icon = VibeIcons.Refresh,
                                        contentDescription = "Restart ${job.label}",
                                        onClick = { onRestartJob(job) },
                                        size = 38.dp,
                                        iconSize = 18.dp,
                                    )
                                }
                                if (job.canCancel) {
                                    CircleIconButton(
                                        icon = VibeIcons.Close,
                                        contentDescription = "Cancel ${job.label}",
                                        onClick = { onCancelJob(job) },
                                        size = 38.dp,
                                        iconSize = 18.dp,
                                    )
                                }
                            }
                        },
                    )
                }
            }

            SectionLabel("Print services", top = if (state.jobs.isEmpty()) 12.dp else 20.dp)
            if (state.services.isEmpty()) {
                SettingsFootnote("No services installed")
            } else {
                state.services.forEach { svc ->
                    ListRow(
                        title = svc.label,
                        subtitle = if (svc.enabled) "On" else "Off",
                        leading = { IconBadge(VibeIcons.Printer) },
                        onClick = { onOpenService(svc) },
                    )
                }
            }
        }
    }
}

/** Settings › Printing › Print service detail (AOSP `PrintServiceSettingsFragment`). */
@Composable
fun SetPrintServiceScreen(
    service: PrintServiceItemUi,
    printers: List<DiscoveredPrinterUi>,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onRefreshPrinters: () -> Unit = {},
    onOpenAddPrinters: () -> Unit = {},
    onOpenServiceSettings: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = service.label,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            ) {
                if (service.enabled) {
                    CircleIconButton(
                        icon = VibeIcons.Refresh,
                        contentDescription = "Refresh printers",
                        onClick = onRefreshPrinters,
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                }
            }
        },
    ) {
        SettingsSwitchRow(
            title = "Use print service",
            checked = service.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.Printer) },
        )

        if (!service.addPrintersActivityName.isNullOrBlank() && service.enabled) {
            ListRow(
                title = "Add printer",
                subtitle = "Configure a printer manually",
                leading = { IconBadge(VibeIcons.Plus) },
                onClick = onOpenAddPrinters,
            )
        }
        if (!service.settingsActivityName.isNullOrBlank()) {
            ListRow(
                title = "Service settings",
                subtitle = "Additional options in ${service.label}",
                leading = { IconBadge(VibeIcons.Gear) },
                onClick = onOpenServiceSettings,
            )
        }

        SectionLabel("Printers", top = 20.dp)
        if (!service.enabled) {
            SettingsFootnote("Service disabled")
        } else if (printers.isEmpty()) {
            SettingsFootnote("No printers found")
        } else {
            printers.forEach { printer ->
                ListRow(
                    title = printer.name,
                    subtitle = printer.description.ifBlank { "Available" },
                    leading = { IconBadge(VibeIcons.Printer) },
                )
            }
        }
    }
}

// ==================== 18. NFC & Contactless Payments (`NfcAndPaymentFragment`) ====================

/** Settings › Connected devices › NFC (AOSP `NfcAndPaymentFragment`). */
@Composable
fun SetNfcScreen(
    state: NfcUi,
    onBack: () -> Unit = {},
    onToggleNfc: (Boolean) -> Unit = {},
    onToggleSecureNfc: (Boolean) -> Unit = {},
    onOpenContactlessPayments: () -> Unit = {},
    onSelectLegacyPayment: (PaymentServiceItemUi) -> Unit = {},
    onLaunchDeviceEntry: (DeviceSettingsEntry) -> Unit = {},
) {
    var showLegacyPicker by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "NFC",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            if (!state.supported) {
                SettingsFootnote("NFC is not available on this device.")
            } else {
                val canToggleNfc = !state.disallowedByAdmin && !state.satelliteDisabled
                SettingsSwitchRow(
                    title = "Use NFC",
                    subtitle = when {
                        state.disallowedByAdmin -> "Disabled by your administrator"
                        state.satelliteDisabled -> "Unavailable in satellite mode"
                        else -> "Allow data exchange when the phone touches another device"
                    },
                    checked = state.enabled,
                    enabled = canToggleNfc,
                    onCheckedChange = onToggleNfc,
                    leading = { IconBadge(VibeIcons.Nfc) },
                )

                if (state.secureNfcSupported) {
                    SettingsSwitchRow(
                        title = "Require device unlock for NFC",
                        subtitle = "Unlock your screen to use NFC",
                        checked = state.secureNfcEnabled,
                        enabled = state.enabled && canToggleNfc,
                        onCheckedChange = onToggleSecureNfc,
                    )
                }

                val paymentSummary = NetworkSettingsLogic.formatContactlessPaymentSummary(
                    nfcEnabled = state.enabled,
                    hasPaymentApps = state.hasPaymentApps,
                    defaultPaymentLabel = state.defaultPaymentLabel,
                )
                ListRow(
                    title = "Contactless payments",
                    subtitle = paymentSummary,
                    onClick = if (state.enabled) {
                        {
                            if (state.usesWalletRole) {
                                onOpenContactlessPayments()
                            } else if (state.legacyPaymentServices.isNotEmpty()) {
                                showLegacyPicker = true
                            }
                        }
                    } else {
                        null
                    },
                )

                state.deviceEntries.forEach { entry ->
                    ListRow(
                        title = entry.title,
                        subtitle = entry.summary,
                        leading = { IconBadge(VibeIcons.Nfc) },
                        onClick = { onLaunchDeviceEntry(entry) },
                    )
                }
            }
        }

        if (showLegacyPicker) {
            NetworkBottomSheet(
                title = "Default payment app",
                onDismiss = { showLegacyPicker = false },
            ) {
                state.legacyPaymentServices.forEach { svc ->
                    NetworkRadioRow(
                        title = svc.label,
                        subtitle = svc.description.takeIf { it.isNotBlank() },
                        selected = svc.selected,
                        onClick = {
                            showLegacyPicker = false
                            onSelectLegacyPayment(svc)
                        },
                    )
                }
            }
        }
    }
}
