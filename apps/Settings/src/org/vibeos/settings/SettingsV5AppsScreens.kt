/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.CircleIconButton
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.HaloSize
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.IconBadge
import com.vibeos.ui.components.InitialBadge
import com.vibeos.ui.components.ListRow
import com.vibeos.ui.components.ListScreen
import com.vibeos.ui.components.LocalFloatingOverlay
import com.vibeos.ui.components.PillButton
import com.vibeos.ui.components.PinnedListScreen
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
import kotlin.math.roundToInt

/**
 * Native VibeOS v5 Apps Settings screens (`v36-native-apps`), mirroring AOSP 17
 * `packages/apps/Settings/src/com/android/settings/spa/app/` and classic app subpages:
 * - `SetAllAppsScreen` (`AllAppList.kt`)
 * - `SetAppInfoScreen` (`AppInfoSettings.kt`)
 * - `SetAppStorageScreen` (`AppStorageSettings.java`)
 * - `SetAppDataUsageScreen` (`AppDataUsage.java`)
 * - `SetAppBatteryScreen` (`AdvancedPowerUsageDetail.java` / `BatteryOptimizeUtils.java`)
 * - `SetAppOpenByDefaultScreen` (`AppLaunchSettings.java`)
 * - `SetAppLanguageScreen` (`AppLocalePickerActivity.java` / `AppLocaleDetails.java`)
 * - `SetUnusedAppsScreen` (`HibernatedAppsPreferenceController.java` / `AppHibernationManager`)
 * - `SetSpecialAccessScreen`, `SetSpecialAccessListScreen`, `SetSpecialAccessDetailScreen`
 *   (`SpecialAppAccess.kt` & `TogglePermissionAppListPage.kt`)
 *
 * Built strictly from existing VibeOS v5 components with zero Material components.
 */

@Composable
private fun AppIconOrInitial(
    label: String,
    icon: Drawable?,
    size: Dp = 44.dp,
) {
    val px = with(LocalDensity.current) { size.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(icon, px) {
        icon?.let { runCatching { it.toBitmap(width = px, height = px).asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .vibeOutline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape),
            )
        }
    } else {
        val initial = label.trim().firstOrNull()?.uppercase() ?: "A"
        InitialBadge(initial = initial, size = size)
    }
}

@Composable
private fun AppChoiceRow(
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

/**
 * Floating v5 confirmation sheet (black surface, cream outline, black halo, PillButtons)
 * matching `SettingsActionErrorHost` and `SettingsEraseScreen`. Zero Material dialogs.
 */
@Composable
private fun BoxScope.AppsConfirmOverlay(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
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
            VibeText(title, VibeTheme.type.titleMedium)
            VibeText(message, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    filled = false,
                    floating = false,
                )
                PillButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    filled = true,
                    floating = false,
                )
            }
        }
    }
}

private fun specialAccessIcon(type: AppsSettingsLogic.SpecialAccessType): ImageVector = when (type) {
    AppsSettingsLogic.SpecialAccessType.ALL_FILES_ACCESS -> VibeIcons.Folder
    AppsSettingsLogic.SpecialAccessType.DISPLAY_OVER_OTHER_APPS -> VibeIcons.Grid
    AppsSettingsLogic.SpecialAccessType.MEDIA_MANAGEMENT -> VibeIcons.Image
    AppsSettingsLogic.SpecialAccessType.MEDIA_ROUTING_CONTROL -> VibeIcons.Music
    AppsSettingsLogic.SpecialAccessType.MODIFY_SYSTEM_SETTINGS -> VibeIcons.Gear
    AppsSettingsLogic.SpecialAccessType.USE_FULL_SCREEN_INTENT -> VibeIcons.Bell
    AppsSettingsLogic.SpecialAccessType.PICTURE_IN_PICTURE -> VibeIcons.Tv
    AppsSettingsLogic.SpecialAccessType.INSTALL_UNKNOWN_APPS -> VibeIcons.Download
    AppsSettingsLogic.SpecialAccessType.ALARMS_AND_REMINDERS -> VibeIcons.AlarmClock
    AppsSettingsLogic.SpecialAccessType.USAGE_ACCESS -> VibeIcons.Hourglass
    AppsSettingsLogic.SpecialAccessType.WIFI_CONTROL -> VibeIcons.Wifi
    AppsSettingsLogic.SpecialAccessType.TURN_SCREEN_ON -> VibeIcons.Sun
    AppsSettingsLogic.SpecialAccessType.LONG_BACKGROUND_TASKS -> VibeIcons.Clock
    AppsSettingsLogic.SpecialAccessType.WRITE_SYSTEM_PREFERENCES -> VibeIcons.Sliders
    AppsSettingsLogic.SpecialAccessType.UNRESTRICTED_DATA -> VibeIcons.Zap
}

/** Settings › Apps › All apps (AOSP `AllAppListPageProvider`). */
@Composable
fun SetAllAppsScreen(
    state: AllAppsState,
    onBack: () -> Unit = {},
    onSelectProfile: (Int) -> Unit = {},
    onSelectFilter: (AppsSettingsLogic.AllAppsFilter) -> Unit = {},
    onSelectSort: (AppsSettingsLogic.AllAppsSort) -> Unit = {},
    onToggleShowSystem: (Boolean) -> Unit = {},
    onOpenApp: (String, Int) -> Unit = { _, _ -> },
    onResetAppPreferences: () -> Unit = {},
) {
    val queryState = rememberTextFieldState()
    var showMenu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    val query = queryState.text.toString().trim().lowercase()
    val visibleApps = if (query.isEmpty()) {
        state.apps
    } else {
        state.apps.filter {
            it.label.lowercase().contains(query) || it.packageName.lowercase().contains(query)
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = "All apps",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
                halo = halo,
            ) {
                CircleIconButton(
                    icon = VibeIcons.MoreVertical,
                    contentDescription = "More options",
                    onClick = { showMenu = !showMenu },
                    floating = false,
                )
            }
        },
        pinned = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FloatingSearchField(
                    state = queryState,
                    placeholder = "Search apps",
                    floating = LocalFloatingOverlay.current,
                    contentDescription = "Search apps",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.profiles.size > 1) {
                        state.profiles.forEach { profile ->
                            Chip(
                                text = profile.label,
                                selected = profile.userId == state.selectedUserId,
                                onClick = { onSelectProfile(profile.userId) },
                            )
                        }
                    }
                    state.availableFilters.forEach { filter ->
                        Chip(
                            text = filter.label,
                            selected = filter == state.selectedFilter,
                            onClick = { onSelectFilter(filter) },
                        )
                    }
                    Chip(
                        text = "Sort: ${state.selectedSort.label}",
                        selected = state.selectedSort != AppsSettingsLogic.AllAppsSort.NAME,
                        onClick = {
                            val next = if (state.selectedSort == AppsSettingsLogic.AllAppsSort.NAME) {
                                AppsSettingsLogic.AllAppsSort.SIZE
                            } else {
                                AppsSettingsLogic.AllAppsSort.NAME
                            }
                            onSelectSort(next)
                        },
                    )
                    Chip(
                        text = if (state.showSystem) "System shown" else "Show system",
                        selected = state.showSystem,
                        onClick = { onToggleShowSystem(!state.showSystem) },
                    )
                }
            }
        },
        overlay = {
            if (confirmReset) {
                AppsConfirmOverlay(
                    title = "Reset app preferences?",
                    message = "This will reset all preferences for disabled apps, disabled app notifications, default applications for actions, background data restrictions, and permission restrictions. You will not lose any app data.",
                    confirmLabel = "Reset apps",
                    onConfirm = {
                        confirmReset = false
                        onResetAppPreferences()
                    },
                    onDismiss = { confirmReset = false },
                )
            }
        },
    ) {
        if (showMenu) {
            SectionLabel("Options", top = 4.dp)
            SettingsSwitchRow(
                title = "Show system apps",
                checked = state.showSystem,
                onCheckedChange = {
                    showMenu = false
                    onToggleShowSystem(it)
                },
            )
            if (state.canResetPreferences) {
                ListRow(
                    title = "Reset app preferences",
                    subtitle = "Restore default preferences for all apps",
                    leading = { IconBadge(VibeIcons.Refresh) },
                    onClick = {
                        showMenu = false
                        confirmReset = true
                    },
                )
            }
        }

        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        SectionLabel("${visibleApps.size} apps", top = if (showMenu) 16.dp else 4.dp)
        if (visibleApps.isEmpty()) {
            SettingsFootnote("No matching apps.")
        } else {
            visibleApps.forEach { app ->
                ListRow(
                    title = app.label,
                    subtitle = app.summary.ifBlank { null },
                    leading = { AppIconOrInitial(label = app.label, icon = app.icon) },
                    onClick = { onOpenApp(app.packageName, app.userId) },
                )
            }
        }
    }
}

/** Settings › Apps › App info (AOSP `AppInfoSettingsProvider`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetAppInfoScreen(
    state: AppInfoState,
    onBack: () -> Unit = {},
    onOpenApp: () -> Unit = {},
    onUninstall: () -> Unit = {},
    onDisable: () -> Unit = {},
    onEnable: () -> Unit = {},
    onForceStop: () -> Unit = {},
    onUninstallUpdates: () -> Unit = {},
    onUninstallForAllUsers: () -> Unit = {},
    onAllowRestrictedSettings: () -> Unit = {},
    onOpenInAppSettings: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenDataUsage: () -> Unit = {},
    onOpenScreenTime: () -> Unit = {},
    onOpenBattery: () -> Unit = {},
    onOpenAppLanguage: () -> Unit = {},
    onOpenOpenByDefault: () -> Unit = {},
    onToggleHibernation: (Boolean) -> Unit = {},
    onOpenSpecialAccessDetail: (AppsSettingsLogic.SpecialAccessType) -> Unit = {},
) {
    var confirmAction by remember { mutableStateOf<String?>(null) }
    var showMoreOptions by remember { mutableStateOf(false) }
    val hasMoreOptions = state.showUninstallUpdates ||
        state.showUninstallForAllUsers ||
        state.showAllowRestrictedSettings

    Box(modifier = Modifier.fillMaxWidth()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "App info",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                ) {
                    if (hasMoreOptions) {
                        CircleIconButton(
                            icon = VibeIcons.MoreVertical,
                            contentDescription = "More options",
                            onClick = { showMoreOptions = !showMoreOptions },
                            floating = false,
                        )
                    }
                }
            },
        ) {
            if (state.errorMessage != null) {
                SettingsFootnote(state.errorMessage)
            }

            if (!state.exists) return@ListScreen

            // App header: icon, name, version, optional status badge (AppInfoProvider.AppInfo)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconOrInitial(label = state.label, icon = state.icon, size = 56.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VibeTextLine(state.label, VibeTheme.type.titleMedium)
                    val meta = listOfNotNull(
                        state.versionText.takeIf { it.isNotBlank() },
                        state.statusBadge,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        VibeTextLine(meta, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
                    }
                }
            }

            // Action buttons (AppButtons.kt): Open, Uninstall / Disable / Enable, Force stop
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomDivider()
                    .padding(bottom = 20.dp + VibeTheme.dimens.divider),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.canOpen) {
                    PillButton(
                        text = "Open",
                        icon = VibeIcons.Play,
                        onClick = onOpenApp,
                        filled = true,
                        height = 44.dp,
                    )
                }
                if (state.showUninstall) {
                    PillButton(
                        text = state.uninstallLabel,
                        icon = VibeIcons.Trash,
                        onClick = if (state.uninstallEnabled) onUninstall else null,
                        filled = false,
                        height = 44.dp,
                        contentAlpha = if (state.uninstallEnabled) 1f else VibeAlpha.Line,
                    )
                }
                if (state.showDisableOrEnable) {
                    if (state.showEnableInsteadOfDisable) {
                        PillButton(
                            text = "Enable",
                            icon = VibeIcons.Check,
                            onClick = onEnable,
                            filled = true,
                            height = 44.dp,
                        )
                    } else {
                        PillButton(
                            text = "Disable",
                            icon = VibeIcons.Ban,
                            onClick = if (state.disableEnabled) {
                                { confirmAction = "disable" }
                            } else {
                                null
                            },
                            filled = false,
                            height = 44.dp,
                            contentAlpha = if (state.disableEnabled) 1f else VibeAlpha.Line,
                        )
                    }
                }
                PillButton(
                    text = "Force stop",
                    icon = VibeIcons.Power,
                    onClick = if (state.canForceStop) {
                        { confirmAction = "force_stop" }
                    } else {
                        null
                    },
                    filled = false,
                    height = 44.dp,
                    contentAlpha = if (state.canForceStop) 1f else VibeAlpha.Line,
                )
            }

            // More options (AppInfoSettingsMoreOptions.kt)
            if (showMoreOptions && hasMoreOptions) {
                SectionLabel("More options", top = 16.dp)
                if (state.showUninstallUpdates) {
                    ListRow(
                        title = "Uninstall updates",
                        leading = { IconBadge(VibeIcons.RotateCcw) },
                        onClick = {
                            showMoreOptions = false
                            onUninstallUpdates()
                        },
                    )
                }
                if (state.showUninstallForAllUsers) {
                    ListRow(
                        title = "Uninstall for all users",
                        leading = { IconBadge(VibeIcons.Trash) },
                        onClick = {
                            showMoreOptions = false
                            onUninstallForAllUsers()
                        },
                    )
                }
                if (state.showAllowRestrictedSettings) {
                    ListRow(
                        title = "Allow restricted settings",
                        subtitle = "Allow access to restricted permissions for this app",
                        leading = { IconBadge(VibeIcons.LockOpen) },
                        onClick = {
                            showMoreOptions = false
                            onAllowRestrictedSettings()
                        },
                    )
                }
            }

            // Main App info rows (AppInfoSettings.kt:150-163)
            if (state.hasInAppSettings) {
                SettingsEntryRow(
                    SettingsEntry(VibeIcons.Gear, "App settings", onClick = onOpenInAppSettings),
                )
            }
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Bell, "Notifications", state.notificationsSummary, onClick = onOpenNotifications),
            )
            ListRow(
                title = "Permissions",
                subtitle = state.permissionsSummary,
                leading = { IconBadge(VibeIcons.Lock) },
                onClick = if (state.permissionsEnabled) onOpenPermissions else null,
            )
            if (state.showStorageRow) {
                SettingsEntryRow(
                    SettingsEntry(VibeIcons.HardDrive, "Storage & cache", state.storageSummary, onClick = onOpenStorage),
                )
            }
            if (state.showDataUsageRow) {
                ListRow(
                    title = state.dataUsageTitle,
                    subtitle = state.dataUsageSummary,
                    leading = { IconBadge(VibeIcons.Wifi) },
                    onClick = if (state.dataUsageEnabled) onOpenDataUsage else null,
                )
            }
            if (state.showScreenTimeRow) {
                SettingsEntryRow(
                    SettingsEntry(VibeIcons.Hourglass, "Screen time", state.screenTimeSummary, onClick = onOpenScreenTime),
                )
            }
            if (state.showBatteryRow) {
                SettingsEntryRow(
                    SettingsEntry(VibeIcons.BatteryHalf, "App battery usage", state.batterySummary, onClick = onOpenBattery),
                )
            }
            if (state.showAppLanguageRow) {
                SettingsEntryRow(
                    SettingsEntry(VibeIcons.Languages, "Language", state.appLanguageSummary, onClick = onOpenAppLanguage),
                )
            }
            if (state.showOpenByDefaultRow) {
                ListRow(
                    title = "Open by default",
                    subtitle = state.openByDefaultSummary,
                    leading = { IconBadge(VibeIcons.Link) },
                    onClick = if (state.openByDefaultEnabled) onOpenOpenByDefault else null,
                )
            }

            // Unused apps (AppInfoSettings.kt:181-183)
            if (state.showHibernationSection) {
                SectionLabel("Unused apps")
                SettingsSwitchRow(
                    title = "Manage app if unused",
                    subtitle = "Pause app activity, remove permissions, and delete temporary files if unused",
                    checked = state.hibernationSwitchChecked,
                    enabled = state.hibernationSwitchEnabled,
                    onCheckedChange = onToggleHibernation,
                )
            }

            // Advanced (AppInfoSettings.kt:195-217)
            if (state.advancedEntries.isNotEmpty()) {
                SectionLabel("Advanced")
                state.advancedEntries.forEach { entry ->
                    SettingsEntryRow(
                        SettingsEntry(
                            icon = specialAccessIcon(entry.type),
                            title = entry.title,
                            subtitle = entry.summary,
                            onClick = { onOpenSpecialAccessDetail(entry.type) },
                        ),
                    )
                }
            }

            // Store / App details + Footer app version (AppInfoSettings.kt:219-221)
            if (!state.installerSummary.isNullOrBlank()) {
                SectionLabel("Store")
                ListRow(
                    title = "App details",
                    subtitle = state.installerSummary,
                    leading = { IconBadge(VibeIcons.Info) },
                )
            }
            if (state.versionText.isNotBlank()) {
                SettingsFootnote("${state.versionText} · ${state.packageName}")
            }
        }

        when (confirmAction) {
            "force_stop" -> AppsConfirmOverlay(
                title = "Force stop?",
                message = "If you force stop an app, it may misbehave.",
                confirmLabel = "Force stop",
                onConfirm = {
                    confirmAction = null
                    onForceStop()
                },
                onDismiss = { confirmAction = null },
            )
            "disable" -> AppsConfirmOverlay(
                title = "Disable app?",
                message = "If you disable this app, Android and other apps may no longer function as intended.",
                confirmLabel = "Disable app",
                onConfirm = {
                    confirmAction = null
                    onDisable()
                },
                onDismiss = { confirmAction = null },
            )
        }
    }
}

/** Settings › Apps › App info › Storage & cache (AOSP `AppStorageSettings.java`). */
@Composable
fun SetAppStorageScreen(
    state: AppStorageState,
    onBack: () -> Unit = {},
    onClearStorage: () -> Unit = {},
    onManageSpace: () -> Unit = {},
    onClearCache: () -> Unit = {},
) {
    var confirmClearData by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        ListScreen(
            header = {
                ScreenHeader(
                    title = "Storage & cache",
                    nav = HeaderNav.back(onBack),
                    titleStyle = VibeTheme.type.titleLarge,
                )
            },
        ) {
            if (state.errorMessage != null) {
                SettingsFootnote(state.errorMessage)
            }

            SettingsSummary(
                value = state.totalSizeText,
                caption = "${state.appLabel} · ${state.storageVolumeLabel}",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val dataLabel = if (state.hasManageSpaceActivity) "Manage space" else "Clear storage"
                    PillButton(
                        text = dataLabel,
                        icon = VibeIcons.Trash,
                        onClick = if (state.canClearData) {
                            {
                                if (state.hasManageSpaceActivity) {
                                    onManageSpace()
                                } else {
                                    confirmClearData = true
                                }
                            }
                        } else {
                            null
                        },
                        filled = false,
                        height = 44.dp,
                        contentAlpha = if (state.canClearData) 1f else VibeAlpha.Line,
                    )
                    PillButton(
                        text = "Clear cache",
                        icon = VibeIcons.Refresh,
                        onClick = if (state.canClearCache) onClearCache else null,
                        filled = false,
                        height = 44.dp,
                        contentAlpha = if (state.canClearCache) 1f else VibeAlpha.Line,
                    )
                }
            }

            SectionLabel("Space used", top = 20.dp)
            SettingsValueRow("App size", state.appSizeText)
            SettingsValueRow("User data", state.userDataSizeText)
            SettingsValueRow("Cache", state.cacheSizeText)
            SettingsValueRow("Total", state.totalSizeText)

            if (state.restrictedByAdmin) {
                SettingsFootnote("Storage controls are restricted by your administrator.")
            }
        }

        if (confirmClearData) {
            AppsConfirmOverlay(
                title = "Delete app data?",
                message = "All of this app’s data will be deleted permanently. This includes all files, settings, accounts, databases, etc.",
                confirmLabel = "Delete",
                onConfirm = {
                    confirmClearData = false
                    onClearStorage()
                },
                onDismiss = { confirmClearData = false },
            )
        }
    }
}

/** Settings › Apps › App info › Mobile data & Wi-Fi (AOSP `AppDataUsage.java`). */
@Composable
fun SetAppDataUsageScreen(
    state: AppDataUsageState,
    onBack: () -> Unit = {},
    onToggleBackgroundData: (Boolean) -> Unit = {},
    onToggleUnrestrictedData: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        SettingsSummary(
            value = state.totalText,
            caption = "${state.appLabel} · Last 30 days",
        )
        SectionLabel("Data usage", top = 20.dp)
        SettingsValueRow("Total", state.totalText)
        SettingsValueRow("Foreground", state.foregroundText)
        SettingsValueRow("Background", state.backgroundText)

        if (state.showBackgroundControls) {
            SectionLabel("Background data")
            val editable = !state.controlsImmutable && !state.restrictedByAdmin
            SettingsSwitchRow(
                title = "Background data",
                subtitle = "Enable usage of mobile data in the background",
                checked = state.backgroundDataAllowed,
                enabled = editable,
                onCheckedChange = onToggleBackgroundData,
            )
            // Mirrors AppDataUsage.java:320: Unrestricted data is hidden when background data is off.
            if (state.backgroundDataAllowed) {
                SettingsSwitchRow(
                    title = "Unrestricted mobile data usage",
                    subtitle = "Allow unrestricted data access when Data Saver is on",
                    checked = state.unrestrictedDataAllowed,
                    enabled = editable,
                    onCheckedChange = onToggleUnrestrictedData,
                )
            }
            if (state.controlsImmutable) {
                SettingsFootnote("Background data settings cannot be changed for this essential app.")
            }
        }
    }
}

/** Settings › Apps › App info › App battery usage (AOSP `AdvancedPowerUsageDetail.java`). */
@Composable
fun SetAppBatteryScreen(
    state: AppBatteryState,
    onBack: () -> Unit = {},
    onToggleAllowBackground: (Boolean) -> Unit = {},
    onSelectMode: (AppsSettingsLogic.BatteryOptimizationMode) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "App battery usage",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SettingsSummary(
            value = state.mode.label,
            caption = "${state.appLabel} · ${state.usageSummary}",
        )

        SectionLabel("Usage", top = 20.dp)
        SettingsValueRow("Screen time", state.foregroundTimeText)
        SettingsValueRow("Background time", state.backgroundTimeText)

        SectionLabel("Background usage")
        SettingsSwitchRow(
            title = "Allow background usage",
            subtitle = "Let this app run in the background",
            checked = state.allowBackgroundUsage,
            enabled = state.mutable,
            onCheckedChange = onToggleAllowBackground,
        )

        if (state.allowBackgroundUsage) {
            AppChoiceRow(
                title = AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED.label,
                subtitle = AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED.summary,
                selected = state.mode == AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED,
                enabled = state.mutable,
                onClick = { onSelectMode(AppsSettingsLogic.BatteryOptimizationMode.OPTIMIZED) },
            )
            AppChoiceRow(
                title = AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED.label,
                subtitle = AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED.summary,
                selected = state.mode == AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED,
                enabled = state.mutable,
                onClick = { onSelectMode(AppsSettingsLogic.BatteryOptimizationMode.UNRESTRICTED) },
            )
        }

        if (!state.immutableReason.isNullOrBlank()) {
            SettingsFootnote(state.immutableReason)
        }
    }
}

/** Settings › Apps › App info › Open by default (AOSP `AppLaunchSettings.java`). */
@Composable
fun SetAppOpenByDefaultScreen(
    state: AppOpenByDefaultState,
    onBack: () -> Unit = {},
    onToggleOpenSupportedLinks: (Boolean) -> Unit = {},
    onToggleDomain: (String, Boolean) -> Unit = { _, _ -> },
    onClearDefaults: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Open by default",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        SettingsFootnote("Allow ${state.appLabel} to open web links in this app instead of your browser.")

        SettingsSwitchRow(
            title = "Open supported links",
            checked = state.linkHandlingAllowed,
            enabled = state.canConfigureLinks,
            onCheckedChange = onToggleOpenSupportedLinks,
        )

        if (state.linkHandlingAllowed && state.canConfigureLinks) {
            SectionLabel(AppsSettingsLogic.formatVerifiedLinksTitle(state.verifiedLinks.size))
            if (state.verifiedLinks.isEmpty()) {
                SettingsFootnote("No verified web addresses for this app.")
            } else {
                state.verifiedLinks.forEach { host ->
                    ListRow(
                        title = host,
                        leading = { IconBadge(VibeIcons.Link) },
                    )
                }
            }

            if (state.selectedLinks.isNotEmpty() || state.availableLinksToAdd.isNotEmpty()) {
                SectionLabel("Links to open in this app")
                state.selectedLinks.forEach { host ->
                    SettingsSwitchRow(
                        title = host,
                        checked = true,
                        onCheckedChange = { checked -> onToggleDomain(host, checked) },
                    )
                }
                state.availableLinksToAdd.forEach { host ->
                    SettingsSwitchRow(
                        title = host,
                        checked = false,
                        onCheckedChange = { checked -> onToggleDomain(host, checked) },
                    )
                }
            }
        }

        SectionLabel("Other defaults")
        ListRow(
            title = "Clear default preferences",
            subtitle = if (state.hasOtherDefaults) {
                "Defaults set for some actions"
            } else {
                "No defaults set"
            },
            onClick = if (state.hasOtherDefaults) onClearDefaults else null,
            trailing = if (state.hasOtherDefaults) {
                {
                    PillButton(
                        text = "Clear",
                        onClick = onClearDefaults,
                        height = 36.dp,
                    )
                }
            } else {
                null
            },
        )
    }
}

/** Settings › Apps › App info › Language (AOSP `AppLocalePickerActivity.java`). */
@Composable
fun SetAppLanguageScreen(
    state: AppLanguageState,
    onBack: () -> Unit = {},
    onSelectLocale: (String?) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Language",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        SettingsFootnote("Choose the language for ${state.appLabel}.")
        SectionLabel("Suggested & supported languages", top = 16.dp)
        state.options.forEach { opt ->
            AppChoiceRow(
                title = opt.displayName,
                subtitle = opt.subtitle,
                selected = opt.selected,
                onClick = { onSelectLocale(opt.languageTag) },
            )
        }
    }
}

/** Settings › Apps › Unused apps (AOSP `HibernatedAppsPreferenceController` / `AppHibernationManager`). */
@Composable
fun SetUnusedAppsScreen(
    state: UnusedAppsState,
    onBack: () -> Unit = {},
    onOpenApp: (String, Int) -> Unit = { _, _ -> },
    onUninstallApp: (String, Int) -> Unit = { _, _ -> },
    onRemoveFromUnused: (String, Int) -> Unit = { _, _ -> },
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Unused apps",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleLarge,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        SettingsFootnote(
            "Apps that haven’t been used for a few months have their permissions removed, notifications stopped, and temporary files deleted to protect your data and free up space.",
        )

        if (!state.available) {
            SettingsFootnote("App hibernation is turned off on this device.")
        } else if (state.apps.isEmpty()) {
            SectionLabel("0 unused apps", top = 20.dp)
            SettingsFootnote("No unused apps right now.")
        } else {
            SectionLabel(AppsSettingsLogic.formatUnusedAppsSummary(state.apps.size), top = 20.dp)
            state.apps.forEach { app ->
                ListRow(
                    title = app.label,
                    subtitle = app.summary,
                    leading = { AppIconOrInitial(label = app.label, icon = app.icon) },
                    onClick = { onOpenApp(app.packageName, app.userId) },
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (app.canUninstall) {
                                CircleIconButton(
                                    icon = VibeIcons.Trash,
                                    contentDescription = "Uninstall ${app.label}",
                                    onClick = { onUninstallApp(app.packageName, app.userId) },
                                    size = 40.dp,
                                    iconSize = 18.dp,
                                    floating = false,
                                )
                            } else {
                                CircleIconButton(
                                    icon = VibeIcons.Refresh,
                                    contentDescription = "Restore ${app.label}",
                                    onClick = { onRemoveFromUnused(app.packageName, app.userId) },
                                    size = 40.dp,
                                    iconSize = 18.dp,
                                    floating = false,
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

/** Settings › Apps › Special app access (AOSP `SpecialAppAccessPageProvider`). */
@Composable
fun SetSpecialAccessScreen(
    state: SpecialAccessOverviewState,
    onBack: () -> Unit = {},
    onOpenCategory: (AppsSettingsLogic.SpecialAccessType) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Special app access",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        state.categories.forEach { cat ->
            SettingsEntryRow(
                SettingsEntry(
                    icon = specialAccessIcon(cat.type),
                    title = cat.title,
                    subtitle = cat.summary,
                    onClick = { onOpenCategory(cat.type) },
                ),
            )
        }
    }
}

/** Settings › Apps › Special app access › <Category> (AOSP `TogglePermissionAppListPage`). */
@Composable
fun SetSpecialAccessListScreen(
    state: SpecialAccessListState,
    onBack: () -> Unit = {},
    onSelectProfile: (Int) -> Unit = {},
    onToggleShowSystem: (Boolean) -> Unit = {},
    onOpenApp: (String, Int) -> Unit = { _, _ -> },
) {
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString().trim().lowercase()
    val visibleApps = if (query.isEmpty()) {
        state.apps
    } else {
        state.apps.filter {
            it.label.lowercase().contains(query) || it.packageName.lowercase().contains(query)
        }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
                halo = halo,
            )
        },
        pinned = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FloatingSearchField(
                    state = queryState,
                    placeholder = "Search apps",
                    floating = LocalFloatingOverlay.current,
                    contentDescription = "Search apps",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.profiles.size > 1) {
                        state.profiles.forEach { profile ->
                            Chip(
                                text = profile.label,
                                selected = profile.userId == state.selectedUserId,
                                onClick = { onSelectProfile(profile.userId) },
                            )
                        }
                    }
                    Chip(
                        text = if (state.showSystem) "System shown" else "Show system",
                        selected = state.showSystem,
                        onClick = { onToggleShowSystem(!state.showSystem) },
                    )
                }
            }
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }
        if (visibleApps.isEmpty()) {
            SettingsFootnote("No apps request this access.")
        } else {
            visibleApps.forEach { app ->
                ListRow(
                    title = app.label,
                    subtitle = app.summary,
                    leading = { AppIconOrInitial(label = app.label, icon = app.icon) },
                    onClick = { onOpenApp(app.packageName, app.userId) },
                )
            }
        }
    }
}

/** Settings › Apps › Special app access › <Category> › <App> (AOSP `TogglePermissionAppInfoPage`). */
@Composable
fun SetSpecialAccessDetailScreen(
    state: SpecialAccessDetailState,
    onBack: () -> Unit = {},
    onToggleAllowed: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = state.title,
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        if (state.errorMessage != null) {
            SettingsFootnote(state.errorMessage)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bottomDivider()
                .padding(top = 8.dp, bottom = 20.dp + VibeTheme.dimens.divider),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconOrInitial(label = state.appLabel, icon = state.icon, size = 56.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VibeTextLine(state.appLabel, VibeTheme.type.titleMedium)
                if (state.versionText.isNotBlank()) {
                    VibeTextLine(state.versionText, VibeTheme.type.supporting, alpha = VibeAlpha.Muted)
                }
            }
        }

        SettingsSwitchRow(
            title = state.switchTitle,
            checked = state.allowed,
            enabled = state.changeable,
            onCheckedChange = onToggleAllowed,
        )

        if (!state.restrictedReason.isNullOrBlank()) {
            SettingsFootnote(state.restrictedReason)
        }
        SettingsFootnote(state.footerText)
    }
}
