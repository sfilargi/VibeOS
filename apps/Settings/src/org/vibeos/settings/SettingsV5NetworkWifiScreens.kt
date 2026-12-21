/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.net.TetheringManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.SectionLabel
import com.vibeos.ui.components.VibeIcon
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.blackHalo
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Native VibeOS v5 Wi-Fi and Hotspot & Tethering screens (`v36-native-network`):
 * - `SetWifiAddEditScreen` (AOSP `AddNetworkFragment` / `WifiConfigController2`)
 * - `SetWifiSavedNetworksScreen` (AOSP `SavedAccessPointsWifiSettings2`)
 * - `SetWifiDetailsScreen` (AOSP `WifiNetworkDetailsFragment` / `WifiDetailPreferenceController2`)
 * - `SetWifiPreferencesScreen` (AOSP `ConfigureWifiSettings`)
 * - `SetHotspotTetheringScreen` (AOSP `TetherSettings`)
 * - `SetWifiHotspotScreen` (AOSP `WifiTetherSettings`)
 *
 * Built strictly from existing VibeOS v5 components (`VibeDesignSystem` / `SettingsV5Parts`),
 * zero Material dependencies, real system-IME `BasicTextField` with `imePadding()`.
 */

// ==================== Shared v5 Form & Sheet Building Blocks ====================

@Composable
internal fun NetworkPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
) {
    PillButton(
        text = text,
        onClick = if (enabled) onClick else null,
        modifier = modifier.then(
            if (!enabled) Modifier.semantics(mergeDescendants = true) { disabled() } else Modifier,
        ),
        filled = filled,
        contentAlpha = if (enabled) 1f else VibeAlpha.Line,
    )
}

@Composable
internal fun NetworkUnderlineField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onToggleShowPassword: (() -> Unit)? = null,
    keyboardType: KeyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    enabled: Boolean = true,
    onDone: (() -> Unit)? = null,
) {
    val colors = VibeTheme.colors
    val outline = VibeTheme.dimens.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        VibeText(
            text = label,
            style = VibeTheme.type.supporting,
            alpha = if (enabled) VibeAlpha.Muted else VibeAlpha.Line,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider(
                    color = if (enabled) colors.content else colors.content.copy(alpha = VibeAlpha.Line),
                    width = outline,
                )
                .padding(bottom = 8.dp + outline),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    VibeTextLine(
                        text = placeholder,
                        style = VibeTheme.type.label,
                        alpha = VibeAlpha.Placeholder,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = VibeTheme.type.label.copy(
                        color = colors.content.copy(alpha = if (enabled) 1f else VibeAlpha.Muted),
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    visualTransformation = if (isPassword && !showPassword) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        autoCorrectEnabled = false,
                        imeAction = imeAction,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onDone?.invoke() },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = label },
                )
            }
            if (isPassword && onToggleShowPassword != null) {
                CircleIconButton(
                    icon = VibeIcons.Eye,
                    contentDescription = if (showPassword) "Hide password" else "Show password",
                    onClick = onToggleShowPassword,
                    size = 34.dp,
                    iconSize = 18.dp,
                    outlined = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NetworkChipRow(
    items: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { idx, (label, selected) ->
            Chip(
                text = label,
                selected = selected,
                onClick = { onSelect(idx) },
            )
        }
    }
}

@Composable
internal fun NetworkRadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        height = if (subtitle != null) 72.dp else 64.dp,
        onClick = if (enabled) onClick else null,
        trailing = {
            if (selected) {
                VibeIcon(
                    icon = VibeIcons.Check,
                    size = 20.dp,
                    tint = VibeTheme.colors.accent,
                )
            }
        },
    )
}

@Composable
internal fun NetworkBottomSheet(
    title: String,
    body: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeTheme.colors.background.copy(alpha = 0.85f))
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        BottomFloating {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .blackHalo(shape, blur = HaloSize.Default.blur, spread = HaloSize.Default.spread)
                    .clip(shape)
                    .background(VibeTheme.colors.background)
                    .vibeOutline(shape)
                    .padding(20.dp + borderInset),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VibeText(
                        text = title,
                        style = VibeTheme.type.body,
                        modifier = Modifier.weight(1f),
                    )
                    CircleIconButton(
                        icon = VibeIcons.Close,
                        contentDescription = "Close",
                        onClick = onDismiss,
                        size = 36.dp,
                        iconSize = 18.dp,
                        outlined = false,
                    )
                }
                if (!body.isNullOrBlank()) {
                    VibeText(
                        text = body,
                        style = VibeTheme.type.supporting,
                        alpha = VibeAlpha.Muted,
                    )
                }
                content()
            }
        }
    }
}

@Composable
internal fun NetworkQrCodeSheet(
    title: String,
    ssid: String,
    passphrase: String?,
    qrPayload: String,
    onDismiss: () -> Unit,
) {
    val bitmap = remember(qrPayload) { VibeQrCodeEncoder.encode(qrPayload, 480) }
    NetworkBottomSheet(
        title = title,
        body = "Scan this QR code with another device to connect to $ssid.",
        onDismiss = onDismiss,
    ) {
        if (bitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Wi-Fi QR code for $ssid",
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .vibeOutline(RoundedCornerShape(12.dp)),
                )
            }
        }
        if (!passphrase.isNullOrEmpty()) {
            VibeText(
                text = "Wi-Fi password: $passphrase",
                style = VibeTheme.type.supporting,
                alpha = VibeAlpha.Muted,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            NetworkPillButton(text = "Done", filled = true, onClick = onDismiss)
        }
    }
}

// ==================== 1. Wi-Fi Add / Connect / Edit (`WifiConfigController2`) ====================

/** Settings › Internet › Add network / Modify network (AOSP `AddNetworkFragment` / `WifiConfigController2`). */
@Composable
fun SetWifiAddEditScreen(
    initialDraft: WifiAddEditDraft,
    capabilities: WifiCapabilitiesUi,
    isConnectingExisting: Boolean = false,
    onBack: () -> Unit = {},
    onSubmit: (WifiAddEditDraft, Boolean) -> Unit = { _, _ -> },
    onInstallCertificates: () -> Unit = {},
) {
    var ssid by remember(initialDraft) { mutableStateOf(initialDraft.ssid) }
    var security by remember(initialDraft) { mutableStateOf(initialDraft.security) }
    var password by remember(initialDraft) { mutableStateOf(initialDraft.password) }
    var showPassword by remember { mutableStateOf(false) }
    // Enterprise (EAP) state matching AOSP WifiConfigController2.java:780-900
    var eapMethod by remember(initialDraft) { mutableIntStateOf(initialDraft.eapMethod) }
    var eapPhase2 by remember(initialDraft) { mutableIntStateOf(initialDraft.eapPhase2Method) }
    var eapCaCert by remember(initialDraft) { mutableStateOf(initialDraft.eapCaCertMode) }
    var eapOcsp by remember(initialDraft) { mutableIntStateOf(initialDraft.eapOcsp) }
    var eapMinTls by remember(initialDraft) { mutableIntStateOf(initialDraft.eapMinTlsVersion) }
    var eapDomain by remember(initialDraft) { mutableStateOf(initialDraft.eapDomain) }
    var eapUserCert by remember(initialDraft) { mutableStateOf(initialDraft.eapUserCert) }
    var eapIdentity by remember(initialDraft) { mutableStateOf(initialDraft.eapIdentity) }
    var eapAnonymousId by remember(initialDraft) { mutableStateOf(initialDraft.eapAnonymousIdentity) }
    var eapCarrierId by remember(initialDraft) {
        mutableIntStateOf(
            if (initialDraft.eapCarrierId >= 0) {
                initialDraft.eapCarrierId
            } else {
                capabilities.activeSims.firstOrNull()?.first ?: -1
            },
        )
    }
    var showAdvanced by remember(initialDraft) {
        mutableStateOf(
            initialDraft.staticIp ||
                initialDraft.proxyMode != NetworkSettingsLogic.PROXY_NONE ||
                initialDraft.meteredOverride != NetworkSettingsLogic.METERED_AUTO ||
                !initialDraft.privacyRandomized ||
                initialDraft.hiddenSsid,
        )
    }
    var metered by remember(initialDraft) { mutableIntStateOf(initialDraft.meteredOverride) }
    var proxyMode by remember(initialDraft) { mutableIntStateOf(initialDraft.proxyMode) }
    var proxyHost by remember(initialDraft) { mutableStateOf(initialDraft.proxyHost) }
    var proxyPort by remember(initialDraft) { mutableStateOf(initialDraft.proxyPort) }
    var proxyExclusions by remember(initialDraft) { mutableStateOf(initialDraft.proxyExclusions) }
    var proxyPacUrl by remember(initialDraft) { mutableStateOf(initialDraft.proxyPacUrl) }
    var staticIp by remember(initialDraft) { mutableStateOf(initialDraft.staticIp) }
    var ipAddress by remember(initialDraft) { mutableStateOf(initialDraft.ipAddress) }
    var gateway by remember(initialDraft) { mutableStateOf(initialDraft.gateway) }
    var prefixLength by remember(initialDraft) { mutableStateOf(initialDraft.prefixLength) }
    var dns1 by remember(initialDraft) { mutableStateOf(initialDraft.dns1) }
    var dns2 by remember(initialDraft) { mutableStateOf(initialDraft.dns2) }
    var privacyRandomized by remember(initialDraft) { mutableStateOf(initialDraft.privacyRandomized) }
    var hiddenSsid by remember(initialDraft) { mutableStateOf(initialDraft.hiddenSsid) }
    var localError by remember { mutableStateOf<String?>(null) }

    val securityOptions = remember(capabilities) {
        NetworkSettingsLogic.availableWifiSecurityOptions(
            wpa3SaeSupported = capabilities.wpa3SaeSupported,
            enhancedOpenSupported = capabilities.enhancedOpenSupported,
        )
    }
    val isEdit = initialDraft.editNetworkId != null
    val title = when {
        isEdit -> initialDraft.ssid.ifBlank { "Modify network" }
        isConnectingExisting -> initialDraft.ssid.ifBlank { "Connect to Wi-Fi" }
        else -> "Add network"
    }
    val submitLabel = if (isEdit) "Save" else "Connect"

    fun buildDraft(): WifiAddEditDraft = WifiAddEditDraft(
        editNetworkId = initialDraft.editNetworkId,
        ssid = ssid.trim(),
        ssidReadOnly = initialDraft.ssidReadOnly,
        security = security,
        password = password,
        hiddenSsid = hiddenSsid,
        meteredOverride = metered,
        privacyRandomized = privacyRandomized,
        proxyMode = proxyMode,
        proxyHost = proxyHost.trim(),
        proxyPort = proxyPort.trim(),
        proxyExclusions = proxyExclusions.trim(),
        proxyPacUrl = proxyPacUrl.trim(),
        staticIp = staticIp,
        ipAddress = ipAddress.trim(),
        gateway = gateway.trim(),
        prefixLength = prefixLength.trim(),
        dns1 = dns1.trim(),
        dns2 = dns2.trim(),
        eapMethod = eapMethod,
        eapPhase2Method = eapPhase2,
        eapCaCertMode = eapCaCert,
        eapOcsp = eapOcsp,
        eapMinTlsVersion = eapMinTls,
        eapDomain = eapDomain.trim(),
        eapUserCert = eapUserCert,
        eapIdentity = eapIdentity.trim(),
        eapAnonymousIdentity = eapAnonymousId.trim(),
        eapCarrierId = eapCarrierId,
    )

    fun submitForm() {
        val draft = buildDraft()
        val err = NetworkSettingsLogic.validateWifiAddEdit(
            ssid = draft.ssid,
            security = draft.security,
            password = draft.password,
            passwordOptionalOnEdit = isEdit,
            staticIp = draft.staticIp,
            ipAddress = draft.ipAddress,
            gateway = draft.gateway,
            prefixLength = draft.prefixLength,
            dns1 = draft.dns1,
            dns2 = draft.dns2,
            proxyMode = draft.proxyMode,
            proxyHost = draft.proxyHost,
            proxyPort = draft.proxyPort,
            proxyPacUrl = draft.proxyPacUrl,
            eapMethod = draft.eapMethod,
            eapCaCertMode = draft.eapCaCertMode,
            eapDomain = draft.eapDomain,
            eapUserCert = draft.eapUserCert,
        )
        if (err != null) {
            localError = err
            return
        }
        localError = null
        onSubmit(draft, !isEdit)
    }

    ListScreen(
        modifier = Modifier.imePadding(),
        header = {
            ScreenHeader(
                title = title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
        bottomPadding = 120.dp,
    ) {
        if (!initialDraft.ssidReadOnly) {
            NetworkUnderlineField(
                label = "Network name",
                value = ssid,
                onValueChange = { ssid = it; localError = null },
                placeholder = "Enter the SSID",
            )
        }

        if (!isEdit && !isConnectingExisting) {
            SectionLabel("Security", top = 16.dp)
            NetworkChipRow(
                items = securityOptions.map { it.label to (it == security) },
                onSelect = { idx ->
                    security = securityOptions[idx]
                    localError = null
                },
            )
        } else {
            SettingsValueRow(
                title = "Security",
                value = security.label,
            )
        }

        val isEnterprise = security == NetworkSettingsLogic.WifiSecurityOption.ENTERPRISE_EAP
        if (isEnterprise) {
            // Native Enterprise (EAP) form ported from AOSP WifiConfigController2.java:780-900,1470-1610.
            SectionLabel("EAP method", top = 16.dp)
            NetworkChipRow(
                items = NetworkSettingsLogic.EAP_METHOD_OPTIONS.map { it.second to (it.first == eapMethod) },
                onSelect = { idx ->
                    val nextMethod = NetworkSettingsLogic.EAP_METHOD_OPTIONS[idx].first
                    eapMethod = nextMethod
                    val p2Opts = NetworkSettingsLogic.eapPhase2OptionsFor(nextMethod)
                    if (p2Opts.none { it.first == eapPhase2 }) {
                        eapPhase2 = p2Opts.firstOrNull()?.first ?: NetworkSettingsLogic.EAP_PHASE2_NONE
                    }
                    if (NetworkSettingsLogic.eapRequiresUserCert(nextMethod) &&
                        eapUserCert == NetworkSettingsLogic.EAP_USER_CERT_NONE
                    ) {
                        eapUserCert = NetworkSettingsLogic.EAP_USER_CERT_UNSPECIFIED
                    }
                    localError = null
                },
            )

            if (NetworkSettingsLogic.eapShowsPhase2(eapMethod)) {
                val phase2Options = NetworkSettingsLogic.eapPhase2OptionsFor(eapMethod)
                SectionLabel("Phase 2 authentication", top = 12.dp)
                NetworkChipRow(
                    items = phase2Options.map { it.second to (it.first == eapPhase2) },
                    onSelect = { idx ->
                        eapPhase2 = phase2Options[idx].first
                        localError = null
                    },
                )
            }

            if (NetworkSettingsLogic.eapShowsSim(eapMethod, eapPhase2) && capabilities.activeSims.isNotEmpty()) {
                SectionLabel("SIM", top = 12.dp)
                NetworkChipRow(
                    items = capabilities.activeSims.map { it.second to (it.first == eapCarrierId) },
                    onSelect = { idx -> eapCarrierId = capabilities.activeSims[idx].first },
                )
            }

            if (NetworkSettingsLogic.eapShowsCaCert(eapMethod)) {
                SectionLabel("CA certificate", top = 12.dp)
                val caChoices = buildList {
                    add(NetworkSettingsLogic.EAP_CA_UNSPECIFIED to "Please select")
                    add(NetworkSettingsLogic.EAP_CA_USE_SYSTEM to "Use system certificates")
                    if (capabilities.trustOnFirstUseSupported) {
                        add(NetworkSettingsLogic.EAP_CA_TRUST_ON_FIRST_USE to "Trust on First Use")
                    }
                    capabilities.wifiCaCertAliases.forEach { alias -> add(alias to alias) }
                }
                NetworkChipRow(
                    items = caChoices.map { it.second to (it.first == eapCaCert) },
                    onSelect = { idx ->
                        eapCaCert = caChoices[idx].first
                        localError = null
                    },
                )
                if (capabilities.wifiCaCertAliases.isEmpty() && capabilities.wifiUserCertAliases.isEmpty()) {
                    ListRow(
                        title = "Install Wi-Fi certificates",
                        subtitle = "Import CA or user certificates into Android KeyStore",
                        onClick = onInstallCertificates,
                    )
                }
            }

            if (NetworkSettingsLogic.eapShowsDomainAndOcsp(eapMethod, eapCaCert)) {
                SectionLabel("Minimum TLS version", top = 12.dp)
                NetworkChipRow(
                    items = NetworkSettingsLogic.EAP_MIN_TLS_OPTIONS.map { it.second to (it.first == eapMinTls) },
                    onSelect = { idx -> eapMinTls = NetworkSettingsLogic.EAP_MIN_TLS_OPTIONS[idx].first },
                )
                SectionLabel("Online certificate status", top = 12.dp)
                NetworkChipRow(
                    items = NetworkSettingsLogic.EAP_OCSP_OPTIONS.map { it.second to (it.first == eapOcsp) },
                    onSelect = { idx -> eapOcsp = NetworkSettingsLogic.EAP_OCSP_OPTIONS[idx].first },
                )
                NetworkUnderlineField(
                    label = "Domain*",
                    value = eapDomain,
                    onValueChange = { eapDomain = it; localError = null },
                    placeholder = "example.com",
                )
            }

            if (NetworkSettingsLogic.eapShowsUserCert(eapMethod)) {
                SectionLabel(
                    if (NetworkSettingsLogic.eapRequiresUserCert(eapMethod)) {
                        "User certificate*"
                    } else {
                        "User certificate"
                    },
                    top = 12.dp,
                )
                val userChoices = buildList {
                    if (NetworkSettingsLogic.eapRequiresUserCert(eapMethod)) {
                        add(NetworkSettingsLogic.EAP_USER_CERT_UNSPECIFIED to "Please select")
                    } else {
                        add(NetworkSettingsLogic.EAP_USER_CERT_NONE to "Do not provide")
                    }
                    capabilities.wifiUserCertAliases.forEach { alias -> add(alias to alias) }
                }
                NetworkChipRow(
                    items = userChoices.map { it.second to (it.first == eapUserCert) },
                    onSelect = { idx ->
                        eapUserCert = userChoices[idx].first
                        localError = null
                    },
                )
            }

            if (NetworkSettingsLogic.eapShowsIdentity(eapMethod)) {
                NetworkUnderlineField(
                    label = "Identity",
                    value = eapIdentity,
                    onValueChange = { eapIdentity = it; localError = null },
                    placeholder = "user@example.com",
                )
            }
            if (NetworkSettingsLogic.eapShowsAnonymousIdentity(eapMethod)) {
                NetworkUnderlineField(
                    label = "Anonymous identity",
                    value = eapAnonymousId,
                    onValueChange = { eapAnonymousId = it },
                    placeholder = "Optional",
                )
            }
            if (NetworkSettingsLogic.eapShowsPassword(eapMethod)) {
                NetworkUnderlineField(
                    label = if (isEdit) "Password (leave blank to keep unchanged)" else "Password",
                    value = password,
                    onValueChange = { password = it; localError = null },
                    placeholder = "Enter password",
                    isPassword = true,
                    showPassword = showPassword,
                    onToggleShowPassword = { showPassword = !showPassword },
                    imeAction = ImeAction.Done,
                    onDone = { submitForm() },
                )
            }
        } else if (WifiSecuritySupport.requiresPassword(security.authKind)) {
            NetworkUnderlineField(
                label = if (isEdit) "Password (leave blank to keep unchanged)" else "Password",
                value = password,
                onValueChange = { password = it; localError = null },
                placeholder = "Enter password",
                isPassword = true,
                showPassword = showPassword,
                onToggleShowPassword = { showPassword = !showPassword },
                imeAction = ImeAction.Done,
                onDone = { submitForm() },
            )
        }

        ListRow(
            title = "Advanced options",
            subtitle = if (showAdvanced) "Hide metered, proxy, IP, and privacy" else "Metered, proxy, IP settings, privacy",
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
                SectionLabel("Metered", top = 16.dp)
                val meteredOptions = listOf(
                    NetworkSettingsLogic.METERED_AUTO to "Detect automatically",
                    NetworkSettingsLogic.METERED_YES to "Treat as metered",
                    NetworkSettingsLogic.METERED_NO to "Treat as unmetered",
                )
                NetworkChipRow(
                    items = meteredOptions.map { it.second to (it.first == metered) },
                    onSelect = { idx -> metered = meteredOptions[idx].first },
                )

                SectionLabel("Proxy", top = 12.dp)
                val proxyOptions = listOf(
                    NetworkSettingsLogic.PROXY_NONE to "None",
                    NetworkSettingsLogic.PROXY_MANUAL to "Manual",
                    NetworkSettingsLogic.PROXY_PAC to "Proxy Auto-Config",
                )
                NetworkChipRow(
                    items = proxyOptions.map { it.second to (it.first == proxyMode) },
                    onSelect = { idx -> proxyMode = proxyOptions[idx].first; localError = null },
                )
                if (proxyMode == NetworkSettingsLogic.PROXY_MANUAL) {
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
                    NetworkUnderlineField(
                        label = "Bypass proxy for",
                        value = proxyExclusions,
                        onValueChange = { proxyExclusions = it },
                        placeholder = "example.com, mycomp.test.com",
                    )
                } else if (proxyMode == NetworkSettingsLogic.PROXY_PAC) {
                    NetworkUnderlineField(
                        label = "PAC URL",
                        value = proxyPacUrl,
                        onValueChange = { proxyPacUrl = it; localError = null },
                        placeholder = "https://example.com/proxy.pac",
                        keyboardType = KeyboardType.Uri,
                    )
                }

                SectionLabel("IP settings", top = 12.dp)
                NetworkChipRow(
                    items = listOf("DHCP" to !staticIp, "Static" to staticIp),
                    onSelect = { idx -> staticIp = idx == 1; localError = null },
                )
                if (staticIp) {
                    NetworkUnderlineField(
                        label = "IP address",
                        value = ipAddress,
                        onValueChange = { ipAddress = it; localError = null },
                        placeholder = "192.168.1.128",
                    )
                    NetworkUnderlineField(
                        label = "Gateway",
                        value = gateway,
                        onValueChange = { gateway = it; localError = null },
                        placeholder = "192.168.1.1",
                    )
                    NetworkUnderlineField(
                        label = "Network prefix length",
                        value = prefixLength,
                        onValueChange = { prefixLength = it; localError = null },
                        placeholder = "24",
                        keyboardType = KeyboardType.Number,
                    )
                    NetworkUnderlineField(
                        label = "DNS 1",
                        value = dns1,
                        onValueChange = { dns1 = it; localError = null },
                        placeholder = "1.1.1.1",
                    )
                    NetworkUnderlineField(
                        label = "DNS 2",
                        value = dns2,
                        onValueChange = { dns2 = it; localError = null },
                        placeholder = "9.9.9.9",
                    )
                }

                if (capabilities.macRandomizationSupported) {
                    SectionLabel("Privacy", top = 12.dp)
                    NetworkChipRow(
                        items = listOf(
                            "Use randomized MAC" to privacyRandomized,
                            "Use device MAC" to !privacyRandomized,
                        ),
                        onSelect = { idx -> privacyRandomized = idx == 0 },
                    )
                }

                if (!isEdit && !isConnectingExisting) {
                    SectionLabel("Hidden network", top = 12.dp)
                    NetworkChipRow(
                        items = listOf("No" to !hiddenSsid, "Yes" to hiddenSsid),
                        onSelect = { idx -> hiddenSsid = idx == 1 },
                    )
                }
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
                    text = "Cancel",
                    onClick = onBack,
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = submitLabel,
                    filled = true,
                    onClick = { submitForm() },
                    modifier = Modifier.weight(1f),
                )
            }
    }
}

// ==================== 2. Wi-Fi Saved Networks (`SavedAccessPointsWifiSettings2`) ====================

/** Settings › Internet › Saved networks (AOSP `SavedAccessPointsWifiSettings2`). */
@Composable
fun SetWifiSavedNetworksScreen(
    networks: List<WifiSavedNetworkUi>,
    onBack: () -> Unit = {},
    onSelectNetwork: (WifiSavedNetworkUi) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Saved networks",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (networks.isEmpty()) {
            SettingsFootnote("No saved Wi-Fi networks.")
        } else {
            networks.forEach { net ->
                val sub = buildList {
                    if (net.connected) add("Connected")
                    add(net.securityLabel)
                    if (!net.autoJoinEnabled) add("Auto-connect off")
                }.joinToString(" · ")
                ListRow(
                    height = 76.dp,
                    onClick = { onSelectNetwork(net) },
                    leading = { IconBadge(VibeIcons.Wifi) },
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VibeTextLine(net.ssid, vibeTextStyle(19.sp))
                        if (net.connected) AccentDot()
                    }
                    VibeTextLine(sub, vibeTextStyle(14.sp), alpha = VibeAlpha.Muted)
                }
            }
        }
    }
}

// ==================== 3. Wi-Fi Network Details (`WifiNetworkDetailsFragment`) ====================

/** Settings › Internet › Network details (AOSP `WifiNetworkDetailsFragment` / `WifiDetailPreferenceController2`). */
@Composable
fun SetWifiDetailsScreen(
    detail: WifiNetworkDetailUi,
    onBack: () -> Unit = {},
    onModify: () -> Unit = {},
    onForget: () -> Unit = {},
    onDisconnect: () -> Unit = {},
    onConnect: () -> Unit = {},
    onToggleAutoJoin: (Boolean) -> Unit = {},
    onSetMetered: (Int) -> Unit = {},
    onSetPrivacy: (Int) -> Unit = {},
    onToggleSendDhcpHostname: (Boolean) -> Unit = {},
) {
    var showForgetConfirm by remember { mutableStateOf(false) }
    var showQrSheet by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = detail.ssid,
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                ) {
                    if (detail.saved && !detail.isEnterprise) {
                        CircleIconButton(
                            icon = VibeIcons.Pen,
                            contentDescription = "Modify network",
                            onClick = onModify,
                            size = 44.dp,
                            iconSize = 20.dp,
                        )
                    }
                }
            },
        ) {
            SettingsSummary(
                value = if (detail.connected) "Connected" else "Saved",
                caption = "${detail.signalLabel} · ${detail.securityLabel}",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (detail.saved) {
                        NetworkPillButton(
                            text = "Forget",
                            onClick = { showForgetConfirm = true },
                        )
                    }
                    if (detail.connected) {
                        NetworkPillButton(
                            text = "Disconnect",
                            onClick = onDisconnect,
                        )
                    } else if (detail.saved) {
                        NetworkPillButton(
                            text = "Connect",
                            filled = true,
                            onClick = onConnect,
                        )
                    }
                    if (detail.canShareQr && !detail.qrPayload.isNullOrBlank()) {
                        NetworkPillButton(
                            text = "Share",
                            onClick = { showQrSheet = true },
                        )
                    }
                }
            }

            if (detail.saved && detail.networkId != null) {
                SettingsSwitchRow(
                    title = "Auto-connect",
                    subtitle = "Allow connection to this network when in range",
                    checked = detail.autoJoinEnabled,
                    onCheckedChange = onToggleAutoJoin,
                )

                SectionLabel("Network usage", top = 20.dp)
                val meteredOpts = listOf(
                    NetworkSettingsLogic.METERED_AUTO to "Detect automatically",
                    NetworkSettingsLogic.METERED_YES to "Treat as metered",
                    NetworkSettingsLogic.METERED_NO to "Treat as unmetered",
                )
                NetworkChipRow(
                    items = meteredOpts.map { it.second to (it.first == detail.meteredOverride) },
                    onSelect = { idx -> onSetMetered(meteredOpts[idx].first) },
                )

                if (detail.macRandomizationSupported) {
                    SectionLabel("Privacy", top = 12.dp)
                    val isRandomized =
                        detail.macRandomizationSetting != NetworkSettingsLogic.RANDOMIZATION_NONE
                    NetworkChipRow(
                        items = listOf(
                            "Use randomized MAC" to isRandomized,
                            "Use device MAC" to !isRandomized,
                        ),
                        onSelect = { idx ->
                            onSetPrivacy(
                                if (idx == 0) {
                                    NetworkSettingsLogic.RANDOMIZATION_AUTO
                                } else {
                                    NetworkSettingsLogic.RANDOMIZATION_NONE
                                },
                            )
                        },
                    )
                    SettingsSwitchRow(
                        title = "Send device name to network",
                        subtitle = "Include device name in DHCP requests",
                        checked = detail.sendDhcpHostname,
                        onCheckedChange = onToggleSendDhcpHostname,
                    )
                }
            }

            SectionLabel("Network details", top = 20.dp)
            SettingsValueRow(title = "Signal strength", value = detail.signalLabel)
            if (detail.frequencyLabel != null) {
                val freqValue = if (detail.frequencyMhz != null) {
                    "${detail.frequencyLabel} (${detail.frequencyMhz} MHz)"
                } else {
                    detail.frequencyLabel
                }
                SettingsValueRow(title = "Frequency", value = freqValue)
            }
            SettingsValueRow(title = "Security", value = detail.securityLabel)
            if (!detail.wifiStandardLabel.isNullOrBlank()) {
                SettingsValueRow(title = "Type", value = detail.wifiStandardLabel)
            }
            if (!detail.macAddress.isNullOrBlank()) {
                val macLabel = if (detail.macRandomizationSetting == NetworkSettingsLogic.RANDOMIZATION_NONE) {
                    "Device MAC address"
                } else {
                    "Randomized MAC address"
                }
                SettingsValueRow(title = macLabel, value = detail.macAddress)
            }
            if (!detail.ipAddress.isNullOrBlank()) {
                SettingsValueRow(title = "IP address", value = detail.ipAddress)
            }
            if (!detail.subnetMask.isNullOrBlank()) {
                SettingsValueRow(title = "Subnet mask", value = detail.subnetMask)
            }
            if (!detail.gateway.isNullOrBlank()) {
                SettingsValueRow(title = "Gateway", value = detail.gateway)
            }
            if (detail.dnsServers.isNotEmpty()) {
                SettingsValueRow(title = "DNS", value = detail.dnsServers.joinToString(", "))
            }
            if (detail.ipv6Addresses.isNotEmpty()) {
                ListRow(
                    title = "IPv6 addresses",
                    subtitle = detail.ipv6Addresses.joinToString("\n"),
                    height = 84.dp,
                )
            }
            if (detail.txLinkSpeedMbps != null) {
                SettingsValueRow(title = "Transmit link speed", value = "${detail.txLinkSpeedMbps} Mbps")
            }
            if (detail.rxLinkSpeedMbps != null) {
                SettingsValueRow(title = "Receive link speed", value = "${detail.rxLinkSpeedMbps} Mbps")
            }
        }

        if (showForgetConfirm) {
            NetworkBottomSheet(
                title = "Forget network?",
                body = "This phone will no longer connect automatically to ${detail.ssid}.",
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

        if (showQrSheet && !detail.qrPayload.isNullOrBlank()) {
            NetworkQrCodeSheet(
                title = "Share Wi-Fi",
                ssid = detail.ssid,
                passphrase = detail.qrPassphrase,
                qrPayload = detail.qrPayload,
                onDismiss = { showQrSheet = false },
            )
        }
    }
}

// ==================== 4. Wi-Fi Preferences (`ConfigureWifiSettings`) ====================

/** Settings › Internet › Network preferences (AOSP `ConfigureWifiSettings`). */
@Composable
fun SetWifiPreferencesScreen(
    state: WifiPreferencesUi,
    onBack: () -> Unit = {},
    onToggleAutoWakeup: (Boolean) -> Unit = {},
    onToggleNotifyOpen: (Boolean) -> Unit = {},
    onToggleWepAllowed: (Boolean) -> Unit = {},
    onToggleCellularFallback: (Boolean) -> Unit = {},
    onInstallCertificates: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Network preferences",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Turn on Wi-Fi automatically",
            subtitle = state.autoWakeupReason
                ?: "Wi-Fi will turn back on near high-quality saved networks",
            checked = state.autoWakeupEnabled,
            enabled = state.autoWakeupAvailable,
            onCheckedChange = onToggleAutoWakeup,
        )
        SettingsSwitchRow(
            title = "Notify for public networks",
            subtitle = "Notify when a high-quality public network is available",
            checked = state.notifyOpenNetworks,
            onCheckedChange = onToggleNotifyOpen,
        )
        if (state.wepSupported) {
            SettingsSwitchRow(
                title = "Allow WEP networks",
                subtitle = "WEP is an older security protocol that’s less secure",
                checked = state.wepAllowed,
                onCheckedChange = onToggleWepAllowed,
            )
        }
        if (state.cellularFallbackAvailable) {
            SettingsSwitchRow(
                title = "Switch to mobile data automatically",
                subtitle = "Use mobile data when Wi-Fi has no internet access",
                checked = state.cellularFallbackEnabled,
                onCheckedChange = onToggleCellularFallback,
            )
        }
        if (state.canInstallCertificates) {
            ListRow(
                title = "Install certificates",
                subtitle = "Add Wi-Fi certificates from storage",
                onClick = onInstallCertificates,
            )
        }
    }
}

// ==================== 5. Hotspot & Tethering (`TetherSettings`) ====================

/** Settings › Network and internet › Hotspot and tethering (AOSP `TetherSettings`). */
@Composable
fun SetHotspotTetheringScreen(
    state: HotspotTetheringUi,
    onBack: () -> Unit = {},
    onOpenWifiHotspot: () -> Unit = {},
    onToggleWifiHotspot: (Boolean) -> Unit = {},
    onToggleUsbTethering: (Boolean) -> Unit = {},
    onToggleBluetoothTethering: (Boolean) -> Unit = {},
    onToggleEthernetTethering: (Boolean) -> Unit = {},
) {
    val canTether = !state.dataSaverOn && !state.disallowedByAdmin
    ListScreen(
        header = {
            ScreenHeader(
                title = "Hotspot and tethering",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.disallowedByAdmin) {
            SettingsFootnote("Hotspot and tethering is disabled by your administrator.")
        } else if (state.dataSaverOn) {
            SettingsFootnote("Hotspot and tethering is unavailable while Data Saver is on.")
        }

        if (state.wifiHotspotAvailable) {
            SettingsSwitchRow(
                title = "Wi-Fi hotspot",
                subtitle = NetworkSettingsLogic.formatHotspotSubtitle(
                    enabled = state.wifiHotspotEnabled,
                    ssid = state.wifiHotspotSsid,
                    clientsCount = state.wifiHotspotClientsCount,
                ),
                checked = state.wifiHotspotEnabled,
                enabled = canTether,
                onCheckedChange = onToggleWifiHotspot,
                onClick = onOpenWifiHotspot,
                leading = { IconBadge(VibeIcons.Hotspot) },
            )
        }
        if (state.usbAvailable) {
            SettingsSwitchRow(
                title = "USB tethering",
                subtitle = if (state.usbConnected) {
                    "Share phone’s internet connection via USB"
                } else {
                    "USB not connected"
                },
                checked = state.usbTethered,
                enabled = canTether && state.usbConnected,
                onCheckedChange = onToggleUsbTethering,
            )
        }
        if (state.bluetoothAvailable) {
            SettingsSwitchRow(
                title = "Bluetooth tethering",
                subtitle = "Share phone’s internet connection via Bluetooth",
                checked = state.bluetoothTethered,
                enabled = canTether,
                onCheckedChange = onToggleBluetoothTethering,
            )
        }
        if (state.ethernetAvailable) {
            SettingsSwitchRow(
                title = "Ethernet tethering",
                subtitle = if (state.ethernetLinkUp) {
                    "Share phone’s internet connection via Ethernet"
                } else {
                    "Ethernet not connected"
                },
                checked = state.ethernetTethered,
                enabled = canTether && state.ethernetLinkUp,
                onCheckedChange = onToggleEthernetTethering,
            )
        }
        SettingsFootnote(
            "Use hotspot and tethering to provide internet to other devices through your mobile data connection.",
        )
    }
}

// ==================== 6. Wi-Fi Hotspot Configuration (`WifiTetherSettings`) ====================

/** Settings › Hotspot and tethering › Wi-Fi hotspot (AOSP `WifiTetherSettings`). */
@Composable
fun SetWifiHotspotScreen(
    state: WifiHotspotConfigUi,
    onBack: () -> Unit = {},
    onToggleHotspot: (Boolean) -> Unit = {},
    onSaveConfig: (
        ssid: String,
        securityType: Int,
        passphrase: String,
        band: NetworkSettingsLogic.HotspotBandOption,
        autoShutdown: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
) {
    var ssid by remember(state) { mutableStateOf(state.ssid) }
    var security by remember(state) { mutableIntStateOf(state.securityType) }
    var passphrase by remember(state) { mutableStateOf(state.passphrase) }
    var showPassword by remember { mutableStateOf(false) }
    var band by remember(state) { mutableStateOf(state.bandOption) }
    var autoShutdown by remember(state) { mutableStateOf(state.autoShutdownEnabled) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showQrSheet by remember { mutableStateOf(false) }

    val securities = remember(state.wpa3SaeSupported) {
        NetworkSettingsLogic.availableHotspotSecurities(state.wpa3SaeSupported)
    }
    val hasChanges = ssid != state.ssid ||
        security != state.securityType ||
        passphrase != state.passphrase ||
        band != state.bandOption ||
        autoShutdown != state.autoShutdownEnabled

    fun submitSave() {
        val ssidErr = NetworkSettingsLogic.validateHotspotSsid(ssid)
        if (ssidErr != null) {
            localError = ssidErr
            return
        }
        val passErr = NetworkSettingsLogic.validateHotspotPassword(passphrase, security)
        if (passErr != null) {
            localError = passErr
            return
        }
        localError = null
        onSaveConfig(ssid, security, passphrase, band, autoShutdown)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ListScreen(
            modifier = Modifier.imePadding(),
            header = {
                ScreenHeader(
                    title = "Wi-Fi hotspot",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
            bottomPadding = 120.dp,
        ) {
            SettingsSwitchRow(
                title = "Use Wi-Fi hotspot",
                checked = state.enabled,
                onCheckedChange = onToggleHotspot,
                leading = { IconBadge(VibeIcons.Hotspot) },
            )

            if (state.enabled && !state.qrPayload.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                ) {
                    NetworkPillButton(
                        text = "Share hotspot QR",
                        onClick = { showQrSheet = true },
                    )
                }
            }

            NetworkUnderlineField(
                label = "Hotspot name",
                value = ssid,
                onValueChange = { ssid = it; localError = null },
                placeholder = "AndroidAP",
            )

            SectionLabel("Security", top = 16.dp)
            NetworkChipRow(
                items = securities.map { sec ->
                    NetworkSettingsLogic.hotspotSecurityLabel(sec) to (sec == security)
                },
                onSelect = { idx ->
                    security = securities[idx]
                    localError = null
                },
            )

            if (security != NetworkSettingsLogic.HOTSPOT_SECURITY_OPEN) {
                NetworkUnderlineField(
                    label = "Hotspot password",
                    value = passphrase,
                    onValueChange = { passphrase = it; localError = null },
                    placeholder = "At least 8 characters",
                    isPassword = true,
                    showPassword = showPassword,
                    onToggleShowPassword = { showPassword = !showPassword },
                    imeAction = ImeAction.Done,
                    onDone = { submitSave() },
                )
            }

            if (state.supportedBands.size > 1) {
                SectionLabel("AP Band", top = 16.dp)
                NetworkChipRow(
                    items = state.supportedBands.map { it.label to (it == band) },
                    onSelect = { idx ->
                        val picked = state.supportedBands[idx]
                        band = picked
                        // AOSP WifiHotspotRepository: 6 GHz requires WPA3-Personal
                        if (picked == NetworkSettingsLogic.HotspotBandOption.BAND_6GHZ &&
                            security != NetworkSettingsLogic.HOTSPOT_SECURITY_WPA3_SAE &&
                            state.wpa3SaeSupported
                        ) {
                            security = NetworkSettingsLogic.HOTSPOT_SECURITY_WPA3_SAE
                        }
                        localError = null
                    },
                )
            }

            SettingsSwitchRow(
                title = "Turn off hotspot automatically",
                subtitle = "When no devices are connected",
                checked = autoShutdown,
                onCheckedChange = { autoShutdown = it },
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
                    text = "Save",
                    filled = true,
                    enabled = hasChanges,
                    onClick = { submitSave() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (showQrSheet && !state.qrPayload.isNullOrBlank()) {
            NetworkQrCodeSheet(
                title = "Share hotspot",
                ssid = state.ssid,
                passphrase = if (state.securityType == NetworkSettingsLogic.HOTSPOT_SECURITY_OPEN) {
                    null
                } else {
                    state.passphrase
                },
                qrPayload = state.qrPayload,
                onDismiss = { showQrSheet = false },
            )
        }
    }
}
