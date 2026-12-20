/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Native VibeOS v5 Security/Privacy/Backup, Location, Multiple Users, Accounts/Credentials,
 * Languages/Regional/TTS, Virtual Keyboards, and Date & Time sub-screens (`v36-native-system`).
 *
 * Built strictly from existing VibeOS v5 components (`RamsDesignSystem` / `SettingsV5Parts`),
 * zero Material components, zero fake/embedded keyboards.
 */

// ==================== 1. More Security & Privacy (`MoreSecurityPrivacyFragment`) ====================

@Composable
fun SetMoreSecurityPrivacyScreen(
    state: MoreSecurityPrivacyUiState,
    onBack: () -> Unit = {},
    onOpenDeviceAdmins: () -> Unit = {},
    onOpenAppPinning: () -> Unit = {},
    onOpenTrustAgents: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenTrustedCredentials: () -> Unit = {},
    onOpenInstallCertificates: () -> Unit = {},
    onOpenClearCredentials: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "More security and privacy",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Security", top = 8.dp)
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Shield,
                "Device admin apps",
                if (state.activeDeviceAdminCount == 0) {
                    "No active apps"
                } else if (state.activeDeviceAdminCount == 1) {
                    "1 active app"
                } else {
                    "${state.activeDeviceAdminCount} active apps"
                },
                onClick = onOpenDeviceAdmins,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Lock,
                "App pinning",
                if (state.appPinningOn) "On" else "Off",
                onClick = onOpenAppPinning,
            ),
        )
        if (state.totalTrustAgentCount > 0) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Key,
                    "Trust agents",
                    "${state.enabledTrustAgentCount} of ${state.totalTrustAgentCount} enabled",
                    onClick = onOpenTrustAgents,
                ),
            )
        }

        SectionLabel("Encryption and credentials")
        SettingsValueRow("Encrypt phone", state.encryptionStatusLabel)
        if (state.canOpenTrustedCredentials) {
            ListRow(
                title = "Trusted credentials",
                subtitle = "Display trusted CA certificates",
                leading = { IconBadge(VibeIcons.File) },
                onClick = onOpenTrustedCredentials,
            )
        }
        if (state.canInstallCertificates) {
            ListRow(
                title = "Install a certificate",
                subtitle = "CA, VPN, app, or Wi-Fi certificate from storage",
                leading = { IconBadge(VibeIcons.Download) },
                onClick = onOpenInstallCertificates,
            )
        }
        if (state.canClearCredentials) {
            ListRow(
                title = "Clear credentials",
                subtitle = "Remove all installed certificates",
                leading = { IconBadge(VibeIcons.Trash) },
                onClick = onOpenClearCredentials,
            )
        }

        SectionLabel("Backup")
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Refresh,
                "Backup",
                state.backupSummary,
                onClick = onOpenBackup,
            ),
        )
    }
}

// ==================== 2. Device Admin Apps (`DeviceAdminSettings`) ====================

@Composable
fun SetDeviceAdminsScreen(
    admins: List<DeviceAdminItemUi>,
    onBack: () -> Unit = {},
    onSetActive: (componentName: String, active: Boolean) -> Unit = { _, _ -> },
) {
    var pendingAdmin by remember { mutableStateOf<Pair<DeviceAdminItemUi, Boolean>?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Device admin apps",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            if (admins.isEmpty()) {
                SettingsFootnote("No device admin apps installed.")
            } else {
                admins.forEach { admin ->
                    SettingsSwitchRow(
                        title = admin.label,
                        subtitle = admin.description.ifBlank { admin.packageName },
                        checked = admin.active,
                        enabled = !admin.isProfileOrDeviceOwner,
                        onCheckedChange = { enable ->
                            pendingAdmin = admin to enable
                        },
                        leading = { IconBadge(VibeIcons.Shield) },
                    )
                }
            }
        }

        val pending = pendingAdmin
        if (pending != null) {
            val (admin, activate) = pending
            NetworkBottomSheet(
                title = if (activate) {
                    "Activate ${admin.label}?"
                } else {
                    "Deactivate ${admin.label}?"
                },
                body = if (activate) {
                    "Activating this admin app allows ${admin.label} to enforce device security policies."
                } else {
                    "${admin.label} will no longer be a device admin app."
                },
                onDismiss = { pendingAdmin = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingAdmin = null },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = if (activate) "Activate" else "Deactivate",
                        onClick = {
                            pendingAdmin = null
                            onSetActive(admin.componentName, activate)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 3. App Pinning (`ScreenPinningSettings`) ====================

@Composable
fun SetAppPinningScreen(
    state: AppPinningUiState,
    onBack: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit = {},
    onToggleLockOnExit: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "App pinning",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Use app pinning",
            checked = state.enabled,
            onCheckedChange = onToggleEnabled,
            leading = { IconBadge(VibeIcons.Lock) },
        )
        if (state.enabled) {
            SettingsSwitchRow(
                title = "Ask for PIN before unpinning",
                subtitle = if (!state.deviceSecure) "Set a screen lock first to require unlock" else null,
                checked = state.askForPinBeforeUnpinning,
                enabled = state.deviceSecure,
                onCheckedChange = onToggleLockOnExit,
            )
        }
        SettingsFootnote(
            "When app pinning is on, you can pin an app from Recents so it stays in view until " +
                "you unpin it.",
        )
    }
}

// ==================== 4. Trust Agents (`TrustAgentSettings`) ====================

@Composable
fun SetTrustAgentsScreen(
    agents: List<TrustAgentItemUi>,
    onBack: () -> Unit = {},
    onToggleAgent: (componentName: String, enabled: Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Trust agents",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (agents.isEmpty()) {
            SettingsFootnote("No trust agents installed.")
        } else {
            agents.forEach { agent ->
                SettingsSwitchRow(
                    title = agent.label,
                    subtitle = agent.summary,
                    checked = agent.enabled,
                    onCheckedChange = { on -> onToggleAgent(agent.componentName, on) },
                    leading = { IconBadge(VibeIcons.Key) },
                )
            }
        }
    }
}

// ==================== 5. Privacy Dashboard (`PrivacyDashboardFragment`) ====================

@Composable
fun SetPrivacyDashboardScreen(
    state: PrivacyDashboardUiState,
    onBack: () -> Unit = {},
    onOpenPermissionManager: () -> Unit = {},
    onOpenPermissionUsage: () -> Unit = {},
    onOpenSensorControls: () -> Unit = {},
    onOpenLockScreenNotifications: () -> Unit = {},
    onToggleShowClipboard: (Boolean) -> Unit = {},
    onToggleShowPasswords: (Boolean) -> Unit = {},
    onOpenBackup: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Privacy",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("Permissions", top = 8.dp)
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Eye,
                "Privacy dashboard",
                "See which apps recently used permissions",
                onClick = onOpenPermissionUsage,
            ),
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Key,
                "Permission manager",
                "Control app access to your data",
                onClick = onOpenPermissionManager,
            ),
        )
        if (state.canOpenPrivacyControls) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Shield,
                    "Camera and microphone access",
                    "System sensor privacy controls",
                    onClick = onOpenSensorControls,
                ),
            )
        }

        SectionLabel("Controls")
        SettingsValueRow(
            "Notifications on lock screen",
            state.lockScreenSummary,
            onClick = onOpenLockScreenNotifications,
        )
        SettingsSwitchRow(
            title = "Show clipboard access",
            subtitle = "Show a message when apps access text, images, or other content you’ve copied",
            checked = state.showClipboardAccessOn,
            onCheckedChange = onToggleShowClipboard,
        )
        SettingsSwitchRow(
            title = "Show passwords",
            subtitle = "Display characters briefly as you type",
            checked = state.showPasswordsOn,
            onCheckedChange = onToggleShowPasswords,
        )

        SectionLabel("Backup")
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Refresh,
                "Backup",
                state.backupSummary,
                onClick = onOpenBackup,
            ),
        )
    }
}

// ==================== 6. Backup (`BackupSettingsFragment`) ====================

@Composable
fun SetBackupScreen(
    state: BackupUiState,
    onBack: () -> Unit = {},
    onToggleBackup: (Boolean) -> Unit = {},
    onToggleAutoRestore: (Boolean) -> Unit = {},
    onOpenConfigure: () -> Unit = {},
    onOpenDataManagement: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Backup",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Back up my data",
            subtitle = if (state.serviceActive) state.destinationLabel else "Backup service inactive",
            checked = state.backupEnabled,
            enabled = state.serviceActive,
            onCheckedChange = onToggleBackup,
            leading = { IconBadge(VibeIcons.Refresh) },
        )
        SettingsSwitchRow(
            title = "Automatic restore",
            subtitle = "When reinstalling an app, restore backed-up settings and data",
            checked = state.autoRestoreEnabled,
            enabled = state.serviceActive && state.backupEnabled,
            onCheckedChange = onToggleAutoRestore,
        )
        if (state.hasConfigIntent) {
            ListRow(
                title = "Backup account and settings",
                subtitle = state.destinationLabel,
                leading = { IconBadge(VibeIcons.Gear) },
                onClick = onOpenConfigure,
            )
        }
        if (state.hasDataManagementIntent) {
            ListRow(
                title = state.dataManagementLabel,
                leading = { IconBadge(VibeIcons.Folder) },
                onClick = onOpenDataManagement,
            )
        }
        if (state.transportName.isNotBlank()) {
            SettingsFootnote("Active transport: ${state.transportName}")
        } else {
            SettingsFootnote("No cloud backup transport is installed on this device.")
        }
    }
}

// ==================== 7. Location Recent Access & Services (`LocationSettings`) ====================

@Composable
fun SetLocationRecentAccessScreen(
    state: LocationRecentAccessUiState,
    onBack: () -> Unit = {},
    onToggleShowSystem: (Boolean) -> Unit = {},
    onOpenApp: (packageName: String, userId: Int) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Recent access",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip(
                text = if (state.showSystem) "Showing system" else "Show system",
                selected = state.showSystem,
                onClick = { onToggleShowSystem(!state.showSystem) },
            )
        }
        if (state.entries.isEmpty()) {
            SettingsFootnote("No apps have accessed location in the last 24 hours.")
        } else {
            state.entries.forEach { app ->
                val sub = buildString {
                    append(app.timeSummary)
                    if (app.highBattery) append(" · High battery use")
                }
                ListRow(
                    title = app.label,
                    subtitle = sub,
                    leading = { IconBadge(VibeIcons.MapPin) },
                    onClick = { onOpenApp(app.packageName, app.userId) },
                )
            }
        }
    }
}

@Composable
fun SetLocationServicesScreen(
    state: LocationServicesUiState,
    onBack: () -> Unit = {},
    onToggleWifiScanning: (Boolean) -> Unit = {},
    onToggleBluetoothScanning: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Location services",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.wifiScanningAvailable) {
            SettingsSwitchRow(
                title = "Wi-Fi scanning",
                subtitle = "Allow apps and services to scan for Wi-Fi networks at any time, even when Wi-Fi is off",
                checked = state.wifiScanningOn,
                onCheckedChange = onToggleWifiScanning,
                leading = { IconBadge(VibeIcons.Wifi) },
            )
        }
        if (state.bluetoothScanningAvailable) {
            SettingsSwitchRow(
                title = "Bluetooth scanning",
                subtitle = "Allow apps and services to scan for nearby devices at any time, even when Bluetooth is off",
                checked = state.bluetoothScanningOn,
                onCheckedChange = onToggleBluetoothScanning,
                leading = { IconBadge(VibeIcons.Bluetooth) },
            )
        }
        SettingsFootnote(
            "Scanning improves location accuracy for apps and services.",
        )
    }
}

// ==================== 8. Multiple Users (`UserSettings`) ====================

@Composable
fun SetMultipleUsersScreen(
    state: MultipleUsersUiState,
    onBack: () -> Unit = {},
    onToggleMultiUser: (Boolean) -> Unit = {},
    onToggleAddWhenLocked: (Boolean) -> Unit = {},
    onToggleRemoveGuestOnExit: (Boolean) -> Unit = {},
    onCreateUser: (String) -> Unit = {},
    onCreateGuest: () -> Unit = {},
    onSwitchUser: (Int) -> Unit = {},
    onRemoveUser: (Int) -> Unit = {},
) {
    var showAddUserSheet by remember { mutableStateOf(false) }
    var newUserName by remember { mutableStateOf("") }
    var selectedUser by remember { mutableStateOf<UserEntryUi?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Multiple users",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            SettingsSwitchRow(
                title = "Allow multiple users",
                checked = state.multiUserEnabled,
                enabled = state.supported && state.isAdminUser,
                onCheckedChange = onToggleMultiUser,
                leading = { IconBadge(VibeIcons.Users) },
            )

            if (state.multiUserEnabled) {
                SectionLabel("Users")
                state.users.forEach { user ->
                    val roleLabel = buildString {
                        if (user.isCurrent) append("Signed in")
                        if (user.isAdmin) {
                            if (isNotEmpty()) append(" · ")
                            append("Admin")
                        } else if (user.isGuest) {
                            if (isNotEmpty()) append(" · ")
                            append("Guest")
                        } else if (!user.isInitialized) {
                            if (isNotEmpty()) append(" · ")
                            append("Not set up")
                        }
                    }
                    val initial = user.name.firstOrNull()?.uppercaseChar()?.toString() ?: "U"
                    ListRow(
                        title = user.name,
                        subtitle = roleLabel.ifBlank { null },
                        leading = { InitialBadge(initial = initial, size = 44.dp) },
                        onClick = {
                            if (!user.isCurrent) {
                                selectedUser = user
                            }
                        },
                    )
                }

                if (state.canAddUser) {
                    ListRow(
                        title = "Add user",
                        leading = { IconBadge(VibeIcons.UserPlus) },
                        onClick = {
                            newUserName = ""
                            showAddUserSheet = true
                        },
                    )
                }
                if (state.canAddGuest) {
                    ListRow(
                        title = "Add guest",
                        leading = { IconBadge(VibeIcons.User) },
                        onClick = onCreateGuest,
                    )
                }

                SectionLabel("Settings")
                if (state.isAdminUser) {
                    SettingsSwitchRow(
                        title = "Add users from lock screen",
                        checked = state.addUsersWhenLocked,
                        onCheckedChange = onToggleAddWhenLocked,
                    )
                }
                SettingsSwitchRow(
                    title = "Delete guest activity",
                    subtitle = "Automatically reset guest session when switching away",
                    checked = state.removeGuestOnExit,
                    onCheckedChange = onToggleRemoveGuestOnExit,
                )
            }

            SettingsFootnote(
                "Each user has their own space for apps, accounts, and settings.",
            )
        }

        if (showAddUserSheet) {
            NetworkBottomSheet(
                title = "Add new user",
                body = "Enter a name for the new user.",
                onDismiss = { showAddUserSheet = false },
            ) {
                NetworkUnderlineField(
                    label = "User name",
                    value = newUserName,
                    onValueChange = { newUserName = it },
                    placeholder = "New user",
                    imeAction = ImeAction.Done,
                    onDone = {
                        showAddUserSheet = false
                        onCreateUser(newUserName.trim().ifEmpty { "New user" })
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { showAddUserSheet = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Add",
                        onClick = {
                            showAddUserSheet = false
                            onCreateUser(newUserName.trim().ifEmpty { "New user" })
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        val target = selectedUser
        if (target != null) {
            NetworkBottomSheet(
                title = target.name,
                body = if (target.isGuest) "Guest profile" else "Secondary user",
                onDismiss = { selectedUser = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.canSwitchUsers) {
                        NetworkPillButton(
                            text = "Switch",
                            onClick = {
                                selectedUser = null
                                onSwitchUser(target.id)
                            },
                            filled = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (state.isAdminUser && !target.isAdmin) {
                        NetworkPillButton(
                            text = "Delete",
                            onClick = {
                                selectedUser = null
                                onRemoveUser(target.id)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

// ==================== 9. Credential Providers & Accounts (`AccountDashboardFragment`, `AddAccountSettings`, `AccountSyncSettings`) ====================

@Composable
fun SetCredentialProvidersScreen(
    state: CredentialProvidersUiState,
    onBack: () -> Unit = {},
    onSelectPrimaryAutofill: (String?) -> Unit = {},
    onToggleCredentialProvider: (componentName: String, enabled: Boolean) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Passwords and autofill",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Preferred service", top = 8.dp)
        NetworkRadioRow(
            title = "None",
            selected = state.primaryAutofillComponent.isNullOrBlank(),
            onClick = { onSelectPrimaryAutofill(null) },
        )
        state.autofillServices.forEach { svc ->
            NetworkRadioRow(
                title = svc.label,
                subtitle = svc.packageName,
                selected = svc.isPrimary,
                onClick = { onSelectPrimaryAutofill(svc.componentName) },
            )
        }

        if (state.credentialManagerSupported && state.providers.isNotEmpty()) {
            SectionLabel("Additional passkey and password services")
            state.providers.forEach { prov ->
                SettingsSwitchRow(
                    title = prov.label,
                    subtitle = if (prov.isPrimary) "Primary service" else prov.packageName,
                    checked = prov.isEnabled,
                    onCheckedChange = { on -> onToggleCredentialProvider(prov.componentName, on) },
                    leading = { IconBadge(VibeIcons.Key) },
                )
            }
        }
        SettingsFootnote(
            "Choose which service fills passwords, passkeys, and saved info across apps.",
        )
    }
}

@Composable
fun SetAddAccountScreen(
    authenticators: List<AuthenticatorTypeUi>,
    onBack: () -> Unit = {},
    onSelectType: (String) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Add an account",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (authenticators.isEmpty()) {
            SettingsFootnote("No account providers are installed on this device.")
        } else {
            authenticators.forEach { auth ->
                ListRow(
                    title = auth.label,
                    subtitle = auth.packageName,
                    leading = { IconBadge(VibeIcons.UserPlus) },
                    onClick = { onSelectType(auth.accountType) },
                )
            }
        }
    }
}

@Composable
fun SetAccountDetailScreen(
    state: AccountDetailUiState,
    onBack: () -> Unit = {},
    onToggleSync: (authority: String, enabled: Boolean) -> Unit = { _, _ -> },
    onSyncNow: (authority: String) -> Unit = {},
    onRemoveAccount: () -> Unit = {},
) {
    var confirmRemove by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = state.accountName.ifBlank { "Account" },
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SettingsValueRow("Account type", state.typeLabel)

            if (state.syncAdapters.isNotEmpty()) {
                SectionLabel("Account sync")
                if (!state.masterAutoSyncOn) {
                    SettingsFootnote("Auto-sync data is turned off globally.")
                }
                state.syncAdapters.forEach { adapter ->
                    SettingsSwitchRow(
                        title = adapter.label,
                        subtitle = if (adapter.syncingNow) {
                            "Syncing…"
                        } else if (adapter.syncEnabled) {
                            "Sync on · tap to sync now"
                        } else {
                            "Sync off"
                        },
                        checked = adapter.syncEnabled,
                        onCheckedChange = { on -> onToggleSync(adapter.authority, on) },
                        onClick = { onSyncNow(adapter.authority) },
                    )
                }
            }

            if (state.canRemoveAccount) {
                Spacer(Modifier.height(20.dp))
                NetworkPillButton(
                    text = "Remove account",
                    onClick = { confirmRemove = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (confirmRemove) {
            NetworkBottomSheet(
                title = "Remove account?",
                body = "Removing ${state.accountName} will delete all of its messages, contacts, and other data from the phone.",
                onDismiss = { confirmRemove = false },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { confirmRemove = false },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "Remove",
                        onClick = {
                            confirmRemove = false
                            onRemoveAccount()
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 10. Languages, Regional, Voice Input, TTS ====================

@Composable
fun SetSystemLanguagesScreen(
    languages: List<SystemLanguageItemUi>,
    onBack: () -> Unit = {},
    onAddLanguage: () -> Unit = {},
    onMoveUp: (Int) -> Unit = {},
    onMoveDown: (Int) -> Unit = {},
    onRemove: (Int) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "System languages",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SectionLabel("Language order", top = 8.dp)
        languages.forEachIndexed { idx, lang ->
            ListRow(
                title = lang.displayName,
                subtitle = lang.regionName.ifBlank { lang.languageTag },
                height = 76.dp,
                trailing = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (idx > 0) {
                            CircleIconButton(
                                icon = VibeIcons.ArrowUp,
                                contentDescription = "Move ${lang.displayName} up",
                                onClick = { onMoveUp(idx) },
                                size = 34.dp,
                                iconSize = 16.dp,
                                outlined = false,
                            )
                        }
                        if (idx < languages.lastIndex) {
                            CircleIconButton(
                                icon = VibeIcons.ArrowUp,
                                contentDescription = "Move ${lang.displayName} down",
                                onClick = { onMoveDown(idx) },
                                modifier = Modifier.rotate(180f),
                                size = 34.dp,
                                iconSize = 16.dp,
                                outlined = false,
                            )
                        }
                        if (languages.size > 1) {
                            CircleIconButton(
                                icon = VibeIcons.Trash,
                                contentDescription = "Remove ${lang.displayName}",
                                onClick = { onRemove(idx) },
                                size = 34.dp,
                                iconSize = 16.dp,
                                outlined = false,
                            )
                        }
                    }
                },
            )
        }
        ListRow(
            title = "Add a language",
            leading = { IconBadge(VibeIcons.Plus) },
            onClick = onAddLanguage,
        )
        SettingsFootnote(
            "Apps and websites show content in the first language on this list that they support.",
        )
    }
}

@Composable
fun SetAddLanguageScreen(
    options: List<AddLanguageOptionUi>,
    onBack: () -> Unit = {},
    onSelectLanguage: (String) -> Unit = {},
) {
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString().trim().lowercase()
    val filtered = remember(options, query) {
        if (query.isEmpty()) {
            options
        } else {
            options.filter { opt ->
                query in opt.localizedName.lowercase() ||
                    query in opt.nativeName.lowercase() ||
                    query in opt.languageTag.lowercase()
            }
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = "Add a language",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
                halo = halo,
            )
        },
        pinned = {
            FloatingSearchField(
                state = queryState,
                placeholder = "Search languages",
                contentDescription = "Search languages",
            )
        },
    ) {
        if (filtered.isEmpty()) {
            SettingsFootnote("No matching languages.")
        } else {
            filtered.forEach { opt ->
                ListRow(
                    title = opt.localizedName,
                    subtitle = if (opt.nativeName != opt.localizedName) opt.nativeName else null,
                    onClick = if (!opt.alreadyAdded) ({ onSelectLanguage(opt.languageTag) }) else null,
                    trailing = {
                        if (opt.alreadyAdded) {
                            VibeIcon(VibeIcons.Check, 18.dp, tint = VibeTheme.colors.accent)
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun SetAppLanguagesListScreen(
    apps: List<AppLanguageRowUi>,
    onBack: () -> Unit = {},
    onSelectApp: (packageName: String, userId: Int) -> Unit = { _, _ -> },
) {
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString().trim().lowercase()
    val filtered = remember(apps, query) {
        if (query.isEmpty()) apps else apps.filter { query in it.label.lowercase() || query in it.packageName.lowercase() }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = "App languages",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
                halo = halo,
            )
        },
        pinned = {
            FloatingSearchField(
                state = queryState,
                placeholder = "Search apps",
                contentDescription = "Search apps",
            )
        },
    ) {
        if (filtered.isEmpty()) {
            SettingsFootnote("No apps found.")
        } else {
            filtered.forEach { app ->
                ListRow(
                    title = app.label,
                    subtitle = app.currentLanguageLabel,
                    leading = { IconBadge(VibeIcons.Languages) },
                    onClick = { onSelectApp(app.packageName, app.userId) },
                )
            }
        }
    }
}

@Composable
fun SetRegionalPreferencesScreen(
    state: RegionalPreferencesUiState,
    onBack: () -> Unit = {},
    onSave: (tempCode: String, firstDayCode: String, measurementCode: String) -> Unit = { _, _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Regional preferences",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("Temperature", top = 8.dp)
        SystemSettingsLogic.TEMPERATURE_OPTIONS.forEach { (code, label) ->
            NetworkRadioRow(
                title = label,
                selected = state.temperatureCode.equals(code, ignoreCase = true),
                onClick = { onSave(code, state.firstDayCode, state.measurementCode) },
            )
        }

        SectionLabel("First day of week")
        SystemSettingsLogic.FIRST_DAY_OPTIONS.forEach { (code, label) ->
            NetworkRadioRow(
                title = label,
                selected = state.firstDayCode.equals(code, ignoreCase = true),
                onClick = { onSave(state.temperatureCode, code, state.measurementCode) },
            )
        }

        SectionLabel("Measurement system")
        SystemSettingsLogic.MEASUREMENT_OPTIONS.forEach { (code, label) ->
            NetworkRadioRow(
                title = label,
                selected = state.measurementCode.equals(code, ignoreCase = true),
                onClick = { onSave(state.temperatureCode, state.firstDayCode, code) },
            )
        }
    }
}

@Composable
fun SetVoiceInputScreen(
    services: List<VoiceInputItemUi>,
    onBack: () -> Unit = {},
    onSelectService: (String) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Voice input",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (services.isEmpty()) {
            SettingsFootnote("No voice recognition services installed.")
        } else {
            services.forEach { svc ->
                NetworkRadioRow(
                    title = svc.label,
                    selected = svc.selected,
                    onClick = { onSelectService(svc.componentName) },
                )
            }
        }
    }
}

@Composable
fun SetTtsScreen(
    state: TtsUiState,
    onBack: () -> Unit = {},
    onSelectEngine: (String) -> Unit = {},
    onSelectLocale: (String) -> Unit = {},
    onSpeechRateChange: (Int) -> Unit = {},
    onPitchChange: (Int) -> Unit = {},
    onPlaySample: () -> Unit = {},
    onReset: () -> Unit = {},
    onOpenEngineSettings: (String) -> Unit = {},
) {
    var showEngineSheet by remember { mutableStateOf(false) }
    var showLocaleSheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Text-to-speech output",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            SettingsValueRow(
                title = "Preferred engine",
                value = state.currentEngineLabel,
                onClick = { if (state.engines.isNotEmpty()) showEngineSheet = true },
            )
            val currentEng = state.engines.firstOrNull { it.selected }
            if (currentEng != null && currentEng.hasSettingsIntent) {
                ListRow(
                    title = "Engine settings",
                    subtitle = "Configure ${currentEng.label}",
                    leading = { IconBadge(VibeIcons.Gear) },
                    onClick = { onOpenEngineSettings(currentEng.packageName) },
                )
            }
            SettingsValueRow(
                title = "Language",
                value = state.currentLocaleLabel,
                onClick = { if (state.availableLocales.isNotEmpty()) showLocaleSheet = true },
            )

            SectionLabel("Speech")
            SettingsLevel(
                label = "Speech rate (%.1fx)".format(Locale.US, state.speechRateRaw / 100.0),
                value = state.speechRatePercent,
                onValueChange = { pct -> onSpeechRateChange(SystemSettingsLogic.sliderPercentToTtsRate(pct)) },
            )
            SettingsLevel(
                label = "Pitch (%.1fx)".format(Locale.US, state.pitchRaw / 100.0),
                value = state.pitchPercent,
                onValueChange = { pct -> onPitchChange(SystemSettingsLogic.sliderPercentToTtsPitch(pct)) },
            )

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NetworkPillButton(
                    text = "Play",
                    onClick = onPlaySample,
                    filled = true,
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "Reset",
                    onClick = onReset,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (showEngineSheet) {
            NetworkBottomSheet(
                title = "Preferred engine",
                onDismiss = { showEngineSheet = false },
            ) {
                state.engines.forEach { eng ->
                    NetworkRadioRow(
                        title = eng.label,
                        selected = eng.selected,
                        onClick = {
                            showEngineSheet = false
                            onSelectEngine(eng.packageName)
                        },
                    )
                }
            }
        }

        if (showLocaleSheet) {
            NetworkBottomSheet(
                title = "Language",
                onDismiss = { showLocaleSheet = false },
            ) {
                state.availableLocales.take(8).forEach { loc ->
                    NetworkRadioRow(
                        title = loc.label,
                        selected = loc.languageTag == state.currentLocaleTag,
                        onClick = {
                            showLocaleSheet = false
                            onSelectLocale(loc.languageTag)
                        },
                    )
                }
            }
        }
    }
}

// ==================== 11. Manage Keyboards (`AvailableVirtualKeyboardFragment`) ====================

@Composable
fun SetManageKeyboardsScreen(
    state: ManageKeyboardsUiState,
    onBack: () -> Unit = {},
    onToggleKeyboard: (imeId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onOpenKeyboardSettings: (packageName: String, activityName: String) -> Unit = { _, _ -> },
) {
    var pendingWarningIme by remember { mutableStateOf<VirtualKeyboardItemUi?>(null) }

    Box(Modifier.fillMaxSize()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Manage keyboards",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleMedium,
                )
            },
        ) {
            if (state.keyboards.isEmpty()) {
                SettingsFootnote("No virtual keyboards installed.")
            } else {
                state.keyboards.forEach { kb ->
                    val canToggle = kb.allowedByAdmin && !kb.isAlwaysChecked
                    SettingsSwitchRow(
                        title = kb.label,
                        subtitle = if (!kb.allowedByAdmin) {
                            "Disabled by administrator"
                        } else if (kb.isAlwaysChecked) {
                            "${kb.subtitle} · System default"
                        } else {
                            kb.subtitle
                        },
                        checked = kb.enabled,
                        enabled = canToggle,
                        onCheckedChange = { enable ->
                            if (enable && !kb.isSystem) {
                                pendingWarningIme = kb
                            } else {
                                onToggleKeyboard(kb.id, enable)
                            }
                        },
                        onClick = kb.settingsActivityName?.let { act ->
                            { onOpenKeyboardSettings(kb.packageName, act) }
                        },
                        leading = { IconBadge(VibeIcons.Type) },
                    )
                }
            }
        }

        val warn = pendingWarningIme
        if (warn != null) {
            NetworkBottomSheet(
                title = "Attention",
                body = "This input method may be able to collect all the text you type, including " +
                    "personal data like passwords and credit card numbers. It comes from the app " +
                    "${warn.label}. Use this input method?",
                onDismiss = { pendingWarningIme = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NetworkPillButton(
                        text = "Cancel",
                        onClick = { pendingWarningIme = null },
                        modifier = Modifier.weight(1f),
                    )
                    NetworkPillButton(
                        text = "OK",
                        onClick = {
                            pendingWarningIme = null
                            onToggleKeyboard(warn.id, true)
                        },
                        filled = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ==================== 12. Manual Date & Time & Time Zone Picker (`DateTimeSettings`, `TimeZoneSettings`) ====================

private val ManualDateFmt = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
private val ManualTimeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

@Composable
fun SetManualDateTimeScreen(
    state: DateTimeManualUiState,
    onBack: () -> Unit = {},
    onToggleAutoTime: (Boolean) -> Unit = {},
    onSaveEpochMillis: (Long) -> Unit = {},
    onToggleGeoTz: (Boolean) -> Unit = {},
) {
    var draftMillis by remember(state.epochMillis) {
        mutableLongStateOf(if (state.epochMillis > 0L) state.epochMillis else System.currentTimeMillis())
    }
    val zoned = Instant.ofEpochMilli(draftMillis).atZone(ZoneId.systemDefault())

    ListScreen(
        header = {
            ScreenHeader(
                title = "Date and time",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        SettingsSwitchRow(
            title = "Set time automatically",
            subtitle = "Use network-provided time",
            checked = state.autoTimeOn,
            onCheckedChange = onToggleAutoTime,
        )

        if (!state.autoTimeOn) {
            SectionLabel("Manual date")
            VibeTextLine(ManualDateFmt.format(zoned), VibeTheme.type.body)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NetworkPillButton(
                    text = "−1 day",
                    onClick = { draftMillis -= 86_400_000L },
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "+1 day",
                    onClick = { draftMillis += 86_400_000L },
                    modifier = Modifier.weight(1f),
                )
            }

            SectionLabel("Manual time")
            VibeTextLine(ManualTimeFmt.format(zoned), VibeTheme.type.displayMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NetworkPillButton(
                    text = "−1 hr",
                    onClick = { draftMillis -= 3_600_000L },
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "+1 hr",
                    onClick = { draftMillis += 3_600_000L },
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "−1 min",
                    onClick = { draftMillis -= 60_000L },
                    modifier = Modifier.weight(1f),
                )
                NetworkPillButton(
                    text = "+1 min",
                    onClick = { draftMillis += 60_000L },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(16.dp))
            NetworkPillButton(
                text = "Set date and time",
                onClick = { onSaveEpochMillis(draftMillis) },
                filled = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            SettingsFootnote("Turn off “Set time automatically” to set date and time manually.")
        }

        if (state.geoTzSupported) {
            SectionLabel("Location time zone")
            SettingsSwitchRow(
                title = "Use location to set time zone",
                checked = state.geoTzEnabled,
                enabled = state.autoTimeZoneOn,
                onCheckedChange = onToggleGeoTz,
            )
        }
    }
}

@Composable
fun SetTimeZonePickerScreen(
    zones: List<TimeZoneOptionUi>,
    currentZoneId: String,
    autoTimeZoneOn: Boolean,
    onBack: () -> Unit = {},
    onSelectZone: (String) -> Unit = {},
) {
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    val filtered = remember(zones, query) {
        zones.filter { z ->
            SystemSettingsLogic.matchesTimeZoneQuery(z.id, z.cityName, z.displayName, z.gmtOffsetText, query)
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = "Time zone",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
                halo = halo,
            )
        },
        pinned = {
            FloatingSearchField(
                state = queryState,
                placeholder = "Search city or region",
                contentDescription = "Search time zone",
            )
        },
    ) {
        if (autoTimeZoneOn) {
            SettingsFootnote("Automatic time zone is on. Turn it off to choose a time zone manually.")
        }
        if (filtered.isEmpty()) {
            SettingsFootnote("No matching time zones.")
        } else {
            filtered.forEach { zone ->
                NetworkRadioRow(
                    title = "${zone.cityName} (${zone.gmtOffsetText})",
                    subtitle = zone.displayName,
                    selected = zone.id == currentZoneId,
                    enabled = !autoTimeZoneOn,
                    onClick = { onSelectZone(zone.id) },
                )
            }
        }
    }
}
