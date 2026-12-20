/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.AccentDot
import com.vibeos.ui.components.BottomFloating
import com.vibeos.ui.components.Chip
import com.vibeos.ui.components.FloatingSearchField
import com.vibeos.ui.components.FloatingSearchPill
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
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.VibeTextLine
import com.vibeos.ui.components.bottomDivider
import com.vibeos.ui.components.vibeClickable
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibePalette
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.vibeTextStyle

/**
 * Primary VibeOS v5 Settings screens and native macan / utility screens, built strictly
 * on `RamsDesignSystem` (`com.vibeos.ui.*`, zero Material, zero legacy RamsOS look).
 *
 * Ported from handover `SetMainScreen`, `SetDisplayScreen`, `SetDisplayTextScreen`,
 * `SetWallpaperScreen`, plus native VibeOS v5 screens (`Hardware`, `Lock`, `Licences`,
 * `Erase`, `WifiConnect`, `Search`).
 */

/** Settings root list (mockup SetMain). */
@Composable
fun SetMainScreen(
    state: SettingsUiState,
    onClose: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onOpenRoute: (SettingsRoute) -> Unit = {},
    onOpenMoreSettings: () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    fun sub(key: String, live: String): String = state.mainSubtitlesOverride[key] ?: live

    val sections = listOf(
        SettingsEntry(
            VibeIcons.Wifi,
            "Network and internet",
            sub("network", state.internetSummary),
            onClick = { onOpenRoute(SettingsRoute.Network) },
        ),
        SettingsEntry(
            VibeIcons.Bluetooth,
            "Connected devices",
            sub("connected", state.bluetoothSummary),
            onClick = { onOpenRoute(SettingsRoute.Bluetooth) },
        ),
        SettingsEntry(
            VibeIcons.Grid,
            "Apps",
            sub(
                "apps",
                if (state.apps.totalInstalledCount > 0) {
                    "${state.apps.totalInstalledCount} installed apps"
                } else {
                    "Recent apps, default apps"
                },
            ),
            onClick = { onOpenRoute(SettingsRoute.Apps) },
        ),
        SettingsEntry(
            VibeIcons.Bell,
            "Notifications",
            sub("notifications", "Notification history, conversations"),
            onClick = { onOpenRoute(SettingsRoute.Notifications) },
        ),
        SettingsEntry(
            VibeIcons.BatteryHalf,
            "Battery",
            sub("battery", state.about.batterySummary),
            onClick = { onOpenRoute(SettingsRoute.Battery) },
        ),
        SettingsEntry(
            VibeIcons.HardDrive,
            "Storage",
            sub("storage", "${state.storage.usedPercent}% used · ${state.storage.freeGb} GB free"),
            onClick = { onOpenRoute(SettingsRoute.Storage) },
        ),
        SettingsEntry(
            VibeIcons.Volume,
            "Sound and vibration",
            sub("sound", state.soundSummary),
            onClick = { onOpenRoute(SettingsRoute.Sound) },
        ),
        SettingsEntry(
            VibeIcons.Sun,
            "Display",
            sub("display", state.displaySummary),
            onClick = { onOpenRoute(SettingsRoute.Display) },
        ),
        SettingsEntry(
            VibeIcons.Palette,
            "Wallpaper and style",
            sub("wallpaper", "Colors, themed icons, app grid"),
            onClick = { onOpenRoute(SettingsRoute.Wallpaper) },
        ),
        SettingsEntry(
            VibeIcons.Accessibility,
            "Accessibility",
            sub("accessibility", "Display, interaction, audio"),
            onClick = { onOpenRoute(SettingsRoute.Accessibility) },
        ),
        SettingsEntry(
            VibeIcons.Shield,
            "Security and privacy",
            sub("security", state.security.deviceUnlockSummary),
            onClick = { onOpenRoute(SettingsRoute.Security) },
        ),
        SettingsEntry(
            VibeIcons.MapPin,
            "Location",
            sub("location", state.location.recentSummary),
            onClick = { onOpenRoute(SettingsRoute.Location) },
        ),
        SettingsEntry(
            VibeIcons.Siren,
            "Safety and emergency",
            sub("safety", "Emergency SOS, medical info, alerts"),
            onClick = { onOpenRoute(SettingsRoute.Safety) },
        ),
        SettingsEntry(
            VibeIcons.Key,
            "Passwords and accounts",
            sub("passwords", state.passwords.passwordManagerSummary),
            onClick = { onOpenRoute(SettingsRoute.Passwords) },
        ),
        SettingsEntry(
            VibeIcons.Hourglass,
            "Digital wellbeing",
            sub("wellbeing", "Screen time, app timers, bedtime"),
            onClick = { onOpenRoute(SettingsRoute.Wellbeing) },
        ),
        SettingsEntry(
            VibeIcons.Gear,
            "System",
            sub("system", "Languages, keyboard, gestures, time, backup"),
            onClick = { onOpenRoute(SettingsRoute.System) },
        ),
        SettingsEntry(
            VibeIcons.Info,
            "About phone",
            sub("about", state.about.deviceName),
            onClick = { onOpenRoute(SettingsRoute.About) },
        ),
    )

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(title = "Settings", nav = HeaderNav.home(onClose), halo = halo)
        },
        pinned = {
            SearchPillButton(onClick = onOpenSearch)
        },
        pinnedBottomGap = 12.dp,
        scrollState = scrollState,
    ) {
        ListRow(
            title = state.account.title,
            subtitle = state.account.subtitle,
            height = 80.dp,
            onClick = onOpenAccount,
            leading = {
                InitialBadge(
                    initial = state.account.initial,
                    size = 52.dp,
                    style = vibeTextStyle(22.sp, FontWeight.ExtraLight, 1.em),
                )
            },
        )
        sections.forEach { SettingsEntryRow(it) }
        if (state.showHardwareRow) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Sliders,
                    "Hardware",
                    "Charging, buttons, touch, haptics and SIM",
                    onClick = { onOpenRoute(SettingsRoute.Hardware) },
                ),
            )
        }
        if (state.showMoreSettingsRow) {
            SettingsEntryRow(
                SettingsEntry(
                    VibeIcons.Gear,
                    "More settings",
                    "All Android system settings",
                    onClick = onOpenMoreSettings,
                ),
            )
        }
    }
}

/** "Search settings": 52 dp tall opaque haloed pill pinned beneath the Settings header. */
@Composable
private fun SearchPillButton(onClick: () -> Unit) {
    FloatingSearchPill(
        height = 52.dp,
        floating = LocalFloatingOverlay.current,
        horizontalPadding = 20.dp,
        onClick = onClick,
    ) {
        VibeIcon(VibeIcons.Search, 18.dp)
        VibeText(
            "Search settings",
            VibeTheme.type.label.copy(lineHeight = interNormalLineHeight(16f)),
            alpha = VibeAlpha.Muted,
        )
    }
}

/** Settings › Display (mockup SetDisplay). */
@Composable
fun SetDisplayScreen(
    state: DisplayState,
    onBack: () -> Unit = {},
    onBrightnessChange: (Int) -> Unit = {},
    onAutoBrightnessToggle: (Boolean) -> Unit = {},
    onDarkThemeToggle: (Boolean) -> Unit = {},
    onNightLightToggle: (Boolean) -> Unit = {},
    onOpenNightLight: () -> Unit = {},
    onOpenDisplayText: () -> Unit = {},
    onAdaptiveToneToggle: (Boolean) -> Unit = {},
    onOpenColorTemperature: () -> Unit = {},
    onOpenLockScreen: () -> Unit = {},
    onCycleScreenTimeout: () -> Unit = {},
    onTapToCheckToggle: (Boolean) -> Unit = {},
    onLiftToCheckToggle: (Boolean) -> Unit = {},
    onAutoRotateToggle: (Boolean) -> Unit = {},
    onSmoothDisplayToggle: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Display", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsLevel("Brightness", state.brightnessPercent, onBrightnessChange)
        SettingsSwitchRow(
            title = "Adaptive brightness",
            subtitle = "Adjust to your surroundings",
            checked = state.autoBrightness,
            onCheckedChange = onAutoBrightnessToggle,
        )

        SectionLabel("Appearance", top = 20.dp)
        SettingsSwitchRow(
            title = "Dark theme",
            subtitle = state.darkThemeSubtitle,
            checked = state.darkThemeOn,
            enabled = state.darkThemeEnabled,
            onCheckedChange = onDarkThemeToggle,
            leading = { IconBadge(VibeIcons.Moon) },
        )
        SettingsSwitchRow(
            title = "Night Light",
            subtitle = "Tint the screen amber at night",
            checked = state.nightLightOn,
            onCheckedChange = onNightLightToggle,
            onClick = onOpenNightLight,
            leading = { IconBadge(VibeIcons.Sun) },
        )
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Type,
                "Display size and text",
                "Font size, display size, bold text",
                onClick = onOpenDisplayText,
            ),
        )
        if (state.showOplusColorControls) {
            SettingsSwitchRow(
                title = "Adaptive tone",
                subtitle = OplusDisplayCctContract.adaptiveToneStateText(state.adaptiveToneOn),
                checked = state.adaptiveToneOn,
                onCheckedChange = onAdaptiveToneToggle,
                leading = { IconBadge(VibeIcons.Sun) },
            )
            ListRow(
                title = "Screen color temperature",
                subtitle = state.colorTemperatureSummary,
                leading = { IconBadge(VibeIcons.Palette) },
                onClick = onOpenColorTemperature,
            )
        }

        SectionLabel("Lock display")
        SettingsValueRow("Lock screen", state.lockScreenSummary, onClick = onOpenLockScreen)
        SettingsValueRow(
            "Screen timeout",
            SettingsLogic.screenTimeoutShortLabel(state.screenOffChoice),
            onClick = onCycleScreenTimeout,
        )
        SettingsSwitchRow(
            title = "Tap to check phone",
            checked = state.tapToCheckOn,
            onCheckedChange = onTapToCheckToggle,
        )
        SettingsSwitchRow(
            title = "Lift to check phone",
            checked = state.liftToCheckOn,
            onCheckedChange = onLiftToCheckToggle,
        )

        SectionLabel("Other")
        SettingsSwitchRow(
            title = "Auto-rotate screen",
            checked = state.autoRotateOn,
            onCheckedChange = onAutoRotateToggle,
            leading = { IconBadge(VibeIcons.RotateCw) },
        )
        SettingsSwitchRow(
            title = "Smooth display",
            subtitle = "Up to 120 Hz",
            checked = state.smoothDisplayOn,
            onCheckedChange = onSmoothDisplayToggle,
        )
    }
}

/** Settings › Display › Display size and text (mockup SetDisplayText). */
@Composable
fun SetDisplayTextScreen(
    state: DisplayState,
    onBack: () -> Unit = {},
    onFontSizeChange: (Int) -> Unit = {},
    onDisplaySizeChange: (Int) -> Unit = {},
    onBoldTextToggle: (Boolean) -> Unit = {},
    onHighContrastToggle: (Boolean) -> Unit = {},
    onOutlineButtonsToggle: (Boolean) -> Unit = {},
    onResetSettings: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Display size and text",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        DisplayTextPreviewCard()
        SettingsLevel(label = "Font size", value = state.fontSizePercent, onValueChange = onFontSizeChange)
        SettingsLevel(label = "Display size", value = state.displaySizePercent, onValueChange = onDisplaySizeChange)
        SettingsSwitchRow(
            title = "Bold text",
            checked = state.boldTextOn,
            onCheckedChange = onBoldTextToggle,
        )
        SettingsSwitchRow(
            title = "High contrast text",
            subtitle = "Outline text for more contrast",
            checked = state.highContrastTextOn,
            onCheckedChange = onHighContrastToggle,
        )
        if (state.showOutlineButtonsRow) {
            SettingsSwitchRow(
                title = "Outline buttons",
                subtitle = "Buttons are already outlined in this OS",
                checked = state.outlineButtonsOn,
                onCheckedChange = onOutlineButtonsToggle,
            )
        }
        ListRow(
            title = "Reset settings",
            leading = { IconBadge(VibeIcons.Refresh) },
            onClick = onResetSettings,
        )
    }
}

/** Sample text in an outlined box with 20 dp padding inside the snapped CSS border and 8 dp below. */
@Composable
private fun DisplayTextPreviewCard() {
    val shape = RoundedCornerShape(24.dp)
    val borderInset = cssBorderInset()
    Column(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .vibeOutline(shape)
            .padding(20.dp + borderInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeText(
            "Preview",
            VibeTheme.type.metaInLabelLineBox,
            alpha = VibeAlpha.Muted,
        )
        VibeText("Bring the blue dish if you can", vibeTextStyle(19.sp, lineHeight = 1.45.em))
    }
}

/** Content swatches from SetWallpaper.dc.html (data choices on offer, not theme inks). */
private data class WallpaperSwatch(val name: String, val color: Color)

private val WallpaperSwatches = listOf(
    WallpaperSwatch("Cream", VibePalette.Cream),
    WallpaperSwatch("Sand", Color(0xFFE2CFAE)),
    WallpaperSwatch("Clay", Color(0xFFC9A27E)),
    WallpaperSwatch("Stone", Color(0xFFB8B4AA)),
    WallpaperSwatch("Paper", Color(0xFFFFFFFF)),
)

/** Settings › Wallpaper and style (mockup SetWallpaper). */
@Composable
fun SetWallpaperScreen(
    state: WallpaperState,
    onBack: () -> Unit = {},
    onChangeWallpaper: () -> Unit = {},
    onPickSwatch: (Int) -> Unit = {},
    onThemedIconsToggle: (Boolean) -> Unit = {},
    onSwipeUnlockToggle: (Boolean) -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Wallpaper and style", nav = HeaderNav.back(onBack))
        },
    ) {
        SettingsEntryRow(
            SettingsEntry(
                VibeIcons.Image,
                "Change wallpaper",
                state.wallpaperSummary,
                onClick = onChangeWallpaper,
            ),
        )

        if (state.showConfigurableStyleRows) {
            SectionLabel("Color", top = 24.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 16.dp)
                    .semantics { contentDescription = "Accent colors" }
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WallpaperSwatches.forEachIndexed { i, swatch ->
                    SwatchButton(
                        swatch = swatch,
                        selected = i == state.selectedSwatchIndex,
                        onPick = { onPickSwatch(i) },
                    )
                }
            }

            SettingsSwitchRow(
                title = "Themed icons",
                subtitle = "Draw app icons as outlines",
                checked = state.themedIconsOn,
                onCheckedChange = onThemedIconsToggle,
            )
        }
        if (state.appGridSummary != null) {
            SettingsValueRow("App grid", state.appGridSummary)
        }
        if (state.lockClockSummary != null) {
            SettingsValueRow("Lock screen clock", state.lockClockSummary)
        }
        if (state.lockShortcutsSummary != null) {
            SettingsEntryRow(
                SettingsEntry(VibeIcons.Flashlight, "Lock screen shortcuts", state.lockShortcutsSummary),
            )
        }
        if (state.showConfigurableStyleRows) {
            SettingsSwitchRow(
                title = "Swipe to unlock",
                subtitle = "Use the unlock slider when there’s no PIN",
                checked = state.swipeUnlockOn,
                onCheckedChange = onSwipeUnlockToggle,
            )
        }
    }
}

@Composable
private fun SwatchButton(swatch: WallpaperSwatch, selected: Boolean, onPick: () -> Unit) {
    val borderInset = cssBorderInset()
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .vibeOutline(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
            .semantics { contentDescription = swatch.name }
            .padding(borderInset + 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(swatch.color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(VibeTheme.colors.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AccentDot(size = 10.dp)
                }
            }
        }
    }
}

// --- Native VibeOS v5 sub-screens without dedicated mockups ---

/** Settings › Security › Device unlock (native v5 sub-screen). */
@Composable
fun SettingsLockScreen(
    state: LockState,
    onBack: () -> Unit = {},
    onLockAfterChoose: (Int) -> Unit = {},
    onChangePin: () -> Unit = {},
    onFingerprint: () -> Unit = {},
    onPasswordsAndPasskeys: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Device unlock", nav = HeaderNav.back(onBack))
        },
    ) {
        SectionLabel("PIN after the screen goes off", top = 8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsLogic.LOCK_AFTER_LABELS.forEachIndexed { idx, label ->
                Chip(
                    text = label,
                    selected = idx == state.lockAfterChoice,
                    onClick = { onLockAfterChoose(idx) },
                )
            }
        }
        ListRow(
            title = "Screen lock",
            subtitle = state.pinSummary,
            leading = { IconBadge(VibeIcons.Lock) },
            onClick = onChangePin,
        )
        if (state.showFingerprintRow) {
            ListRow(
                title = "Fingerprint",
                subtitle = SettingsLogic.fingerprintSummary(
                    hasHardware = state.hasFingerprintHardware,
                    enrolledCount = state.fingerprintEnrolledCount,
                ),
                leading = { IconBadge(VibeIcons.Shield) },
                onClick = onFingerprint,
            )
        }
        if (state.showPasswordsAndPasskeysRow) {
            ListRow(
                title = "Passwords and passkeys",
                subtitle = state.credentialProviderSummary,
                leading = { IconBadge(VibeIcons.Key) },
                onClick = onPasswordsAndPasskeys,
            )
        }
    }
}

/** Settings › System › Reset options › Erase phone (native v5 2-step reset screen). */
@Composable
fun SettingsEraseScreen(
    onBack: () -> Unit = {},
    onConfirmErase: () -> Unit = {},
) {
    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VibeTheme.dimens.pageMargin)
                .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VibeText(
                "Everything on this phone is erased: people, messages, mail, notes, photos and the apps you installed. " +
                    "It cannot be undone.",
                VibeTheme.type.bodyMedium,
            )
            VibeText(
                "Back keeps everything as it is.",
                VibeTheme.type.bodySmall,
                alpha = VibeAlpha.Muted,
            )
        }
        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(title = "Erase phone", nav = HeaderNav.back(onBack))
        }
        BottomFloating {
            PillButton(
                text = "Erase phone",
                onClick = onConfirmErase,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Settings › About phone › Legal information / Open-source licences (native v5 screen). */
@Composable
fun SettingsLicencesScreen(
    onBack: () -> Unit = {},
    onOpenSystemNotices: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(
                title = "Open-source licences",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
            )
        },
    ) {
        SectionLabel("VibeOS Browser", top = 8.dp)
        ListRow(
            title = "VibeOS Browser",
            subtitle = "Chromium (BSD-3-Clause), FFmpeg (LGPL-2.1), Hunspell (MPL-1.1), Symphonia (MPL-2.0)",
            onClick = {},
        )
        SettingsFootnote(
            "Full third-party browser credits are available in VibeOS Browser at chrome://credits " +
                "(Settings → About → Legal information).",
        )

        SectionLabel("Offline maps")
        ListRow(
            title = "OpenStreetMap",
            subtitle = "Map data © OpenStreetMap contributors (ODbL-1.0)",
            onClick = {},
        )
        SettingsFootnote(
            "https://www.openstreetmap.org/copyright · https://opendatacommons.org/licenses/odbl/1-0/",
        )

        SectionLabel("Keyboard dictionaries")
        SettingsFootnote(
            "English and Greek word lists (en.txt, el.txt) are adapted from FrequencyWords " +
                "(Hermit Dave and contributors), derived from the OpenSubtitles / OPUS corpus, " +
                "and distributed under Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0).",
        )

        SectionLabel("Typography")
        ListRow(
            title = "Inter 4.1",
            subtitle = "SIL Open Font License 1.1 (OFL-1.1)",
            onClick = {},
        )

        SectionLabel("Operating system")
        ListRow(title = "VibeOS", subtitle = "Apache License 2.0", onClick = {})
        ListRow(
            title = "Android Open Source Project",
            subtitle = "Apache License 2.0 and component licences",
            onClick = {},
        )
        ListRow(
            title = "StavFido2 and OpenEUICC",
            subtitle = "GNU GPL-3.0 and LGPL-2.1 (see System notices)",
            onClick = {},
        )
        ListRow(
            title = "System notices",
            subtitle = "All third-party licences on this phone",
            leading = { IconBadge(VibeIcons.File) },
            onClick = onOpenSystemNotices,
        )
    }
}

/** Settings › Internet › Connect to Wi-Fi network (native v5 screen preserving Password IME contract). */
@Composable
fun SettingsWifiConnectScreen(
    ssid: String,
    secured: Boolean,
    securityTypes: List<Int> = emptyList(),
    onBack: () -> Unit = {},
    onConnect: (String) -> Unit = {},
) {
    var password by remember(ssid) { mutableStateOf("") }
    val authKind = if (securityTypes.isNotEmpty()) {
        WifiSecuritySupport.classify(securityTypes)
    } else if (secured) {
        WifiSecuritySupport.AuthKind.PSK
    } else {
        WifiSecuritySupport.AuthKind.OPEN
    }
    val ready = !secured || WifiSecuritySupport.isPasswordValid(authKind, password)

    VibeScreen {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VibeTheme.dimens.pageMargin)
                .padding(top = VibeTheme.dimens.listTop, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (secured) {
                SectionLabel("Password", top = 8.dp)
                val placeholder = if (authKind == WifiSecuritySupport.AuthKind.WEP) {
                    "5 or 13 characters, or hex key"
                } else {
                    "At least 8 characters"
                }
                val outline = VibeTheme.dimens.outline
                val colors = VibeTheme.colors
                BasicTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    textStyle = VibeTheme.type.body.merge(color = colors.content),
                    cursorBrush = SolidColor(colors.content),
                    visualTransformation = PasswordVisualTransformation(),
                    // Matches AOSP wifi_network_config.xml:350 (android:inputType="textPassword") and
                    // Compose KeyboardOptions.SecureTextField (KeyboardOptions.kt:90-91).
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp + outline)
                        .bottomDivider(color = colors.content, width = outline)
                        .padding(bottom = outline)
                        .semantics { contentDescription = "Password" },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                            if (password.isEmpty()) {
                                VibeTextLine(placeholder, VibeTheme.type.body, alpha = VibeAlpha.Placeholder)
                            }
                            inner()
                        }
                    },
                )
                SettingsFootnote("Back leaves the network disconnected.")
            } else {
                VibeText("This network has no password.", VibeTheme.type.bodyMedium)
                VibeText(
                    "What you send over an open network can be read nearby.",
                    VibeTheme.type.supporting,
                    alpha = VibeAlpha.Muted,
                )
            }
        }
        Box(Modifier.align(Alignment.TopStart)) {
            ScreenHeader(title = ssid, nav = HeaderNav.back(onBack), titleStyle = VibeTheme.type.titleMedium)
        }
        BottomFloating {
            PillButton(
                text = "Connect",
                onClick = if (ready) {
                    { onConnect(password) }
                } else {
                    null
                },
                filled = ready,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Settings › Hardware (OnePlus 15R macan-only native v5 screen). */
@Composable
fun SettingsHardwareScreen(
    state: MacanHardwareState,
    onBack: () -> Unit = {},
    onToggleChargeLimit: (Boolean) -> Unit = {},
    onToggleBypassCharging: (Boolean) -> Unit = {},
    onToggleOtg: (Boolean) -> Unit = {},
    onOpenChargeSettings: () -> Unit = {},
    onOpenPlusKey: () -> Unit = {},
    onToggleDoubleTapWake: (Boolean) -> Unit = {},
    onToggleGloveMode: (Boolean) -> Unit = {},
    onToggleRainTouch: (Boolean) -> Unit = {},
    onToggleRaiseToWake: (Boolean) -> Unit = {},
    onToggleVolumeKeyCamera: (Boolean) -> Unit = {},
    onToggleTouchHaptics: (Boolean) -> Unit = {},
    onTouchStrengthChange: (Int) -> Unit = {},
    onToggleMultiSounds: (Boolean) -> Unit = {},
    onToggleRingBtOnly: (Boolean) -> Unit = {},
    onToggleMuteOnCall: (Boolean) -> Unit = {},
    onOpenAudioSettings: () -> Unit = {},
    onChooseNfcSe: (String) -> Unit = {},
    onOpenNfcSeSettings: () -> Unit = {},
    onOpenEsimSwitch: () -> Unit = {},
) {
    ListScreen(
        header = {
            ScreenHeader(title = "Hardware", nav = HeaderNav.back(onBack))
        },
    ) {
        if (state.hasCharging) {
            SectionLabel("Charging and battery", top = 8.dp)
            SettingsSwitchRow(
                title = "Charge limit (${state.chargeLimitLevel}%)",
                subtitle = if (state.chargeLimitOn) "Stops charging at ${state.chargeLimitLevel}%" else "Charges to 100%",
                checked = state.chargeLimitOn,
                onCheckedChange = onToggleChargeLimit,
            )
            SettingsSwitchRow(
                title = "Bypass charging",
                subtitle = if (state.bypassChargingOn) "Power goes around the battery when plugged in" else "Off",
                checked = state.bypassChargingOn,
                onCheckedChange = onToggleBypassCharging,
            )
            SettingsSwitchRow(
                title = "OTG connection",
                subtitle = if (state.otgOn) "Powers USB devices plugged into the port" else "Off",
                checked = state.otgOn,
                onCheckedChange = onToggleOtg,
            )
            ListRow(
                title = "More charging settings",
                subtitle = "Smart schedule and battery health",
                leading = { IconBadge(VibeIcons.BatteryHalf) },
                onClick = onOpenChargeSettings,
            )
        }
        if (state.hasPlusKey) {
            SectionLabel("Buttons")
            ListRow(
                title = "Plus key",
                subtitle = state.plusKeySummary,
                leading = { IconBadge(VibeIcons.Sliders) },
                onClick = onOpenPlusKey,
            )
        }
        if (state.hasTouch || state.hasFingerprintPower) {
            SectionLabel("Touch and wake")
            if (state.hasTouch) {
                SettingsSwitchRow(
                    title = "Double-tap to wake",
                    subtitle = if (state.doubleTapWakeOn) "Wakes the screen when tapped twice" else "Off",
                    checked = state.doubleTapWakeOn,
                    onCheckedChange = onToggleDoubleTapWake,
                )
                SettingsSwitchRow(
                    title = "Gloves mode",
                    subtitle = if (state.gloveModeOn) "Higher touch sensitivity for gloves" else "Off",
                    checked = state.gloveModeOn,
                    onCheckedChange = onToggleGloveMode,
                )
                SettingsSwitchRow(
                    title = "Rain touch mode",
                    subtitle = if (state.rainTouchOn) "Keeps touch working with water on the glass" else "Off",
                    checked = state.rainTouchOn,
                    onCheckedChange = onToggleRainTouch,
                )
                SettingsSwitchRow(
                    title = "Raise to wake",
                    subtitle = if (state.raiseToWakeOn) "Wakes the screen when picked up" else "Off",
                    checked = state.raiseToWakeOn,
                    onCheckedChange = onToggleRaiseToWake,
                )
            }
            if (state.hasFingerprintPower) {
                SettingsSwitchRow(
                    title = "Volume keys launch camera",
                    subtitle = if (state.volumeKeyCameraOn) "Double-press volume down while screen is off" else "Off",
                    checked = state.volumeKeyCameraOn,
                    onCheckedChange = onToggleVolumeKeyCamera,
                )
            }
        }
        if (state.hasHaptics) {
            SectionLabel("Haptics")
            SettingsSwitchRow(
                title = "Touch haptics",
                subtitle = if (state.touchHapticsOn) "On" else "Off",
                checked = state.touchHapticsOn,
                onCheckedChange = onToggleTouchHaptics,
            )
            SettingsLevel(
                label = "Touch strength",
                value = state.touchStrengthPercent,
                onValueChange = onTouchStrengthChange,
            )
        }
        if (state.hasAudio) {
            SectionLabel("Audio")
            SettingsSwitchRow(
                title = "Simultaneous media",
                subtitle = if (state.multiSoundsOn) "Apps may play sound at the same time" else "One app plays at a time",
                checked = state.multiSoundsOn,
                onCheckedChange = onToggleMultiSounds,
            )
            SettingsSwitchRow(
                title = "Ring on Bluetooth only",
                subtitle = if (state.ringBtOnlyOn) "Ringtone plays only on connected headset" else "Ringtone plays on speaker and headset",
                checked = state.ringBtOnlyOn,
                onCheckedChange = onToggleRingBtOnly,
            )
            SettingsSwitchRow(
                title = "Mute media on calls",
                subtitle = if (state.muteOnCallOn) "Silences other audio during voice calls" else "Off",
                checked = state.muteOnCallOn,
                onCheckedChange = onToggleMuteOnCall,
            )
            ListRow(
                title = "More audio features",
                subtitle = "Default volume button and thermal safety",
                leading = { IconBadge(VibeIcons.Volume) },
                onClick = onOpenAudioSettings,
            )
        }
        if (state.hasNfcSe || state.hasEsimSwitch) {
            SectionLabel("NFC and SIM")
            if (state.hasNfcSe) {
                if (state.nfcSeOptions.size > 1) {
                    SectionLabel("NFC payment route", top = 12.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.nfcSeOptions.forEach { se ->
                            Chip(
                                text = se,
                                selected = se == state.nfcActiveSe,
                                onClick = { onChooseNfcSe(se) },
                            )
                        }
                    }
                }
                ListRow(
                    title = "Secure element and NFC",
                    subtitle = "Active route: ${state.nfcActiveSe}",
                    leading = { IconBadge(VibeIcons.Nfc) },
                    onClick = onOpenNfcSeSettings,
                )
            }
            if (state.hasEsimSwitch) {
                ListRow(
                    title = "SIM 2 and eSIM switch",
                    subtitle = state.esimSlotSummary,
                    leading = { IconBadge(VibeIcons.SimCard) },
                    onClick = onOpenEsimSwitch,
                )
            }
        }
    }
}

/** Settings › Search (native v5 search filter over all Settings routes). */
@Composable
fun SettingsSearchScreen(
    showHardware: Boolean,
    onBack: () -> Unit = {},
    onOpenRoute: (SettingsRoute) -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
) {
    val queryState = rememberTextFieldState()
    val allTargets = remember(showHardware) {
        buildList {
            add(Triple("Network and internet", "Wi-Fi, mobile, airplane mode, DNS", SettingsRoute.Network))
            add(Triple("Internet", "Wi-Fi networks, mobile data", SettingsRoute.Internet))
            add(Triple("Saved networks", "Saved Wi-Fi networks and details", SettingsRoute.WifiSavedNetworks))
            add(Triple("Network preferences", "Wi-Fi auto turn-on, public networks, WEP", SettingsRoute.WifiPreferences))
            add(Triple("Hotspot and tethering", "Wi-Fi hotspot, USB, Bluetooth, Ethernet", SettingsRoute.HotspotTethering))
            add(Triple("VPN", "IKEv2 profiles and VPN apps", SettingsRoute.VpnList))
            add(Triple("Private DNS", "Off, Automatic, DNS provider hostname", SettingsRoute.PrivateDns))
            add(Triple("Data Saver", "Restrict background data and unrestricted apps", SettingsRoute.DataSaver))
            add(Triple("SIMs", "Mobile network, roaming, preferred network, APNs", SettingsRoute.MobileSims))
            add(Triple("Connected devices", "Bluetooth, NFC, pairing", SettingsRoute.Bluetooth))
            add(Triple("NFC", "NFC, contactless payments, require unlock", SettingsRoute.Nfc))
            add(Triple("Cast", "Wireless display and Miracast devices", SettingsRoute.Cast))
            add(Triple("Printing", "Print services and print jobs", SettingsRoute.Printing))
            add(Triple("Apps", "Installed apps, default apps", SettingsRoute.Apps))
            add(Triple("All apps", "View, filter, and manage installed apps", SettingsRoute.AllApps))
            add(Triple("Unused apps", "Hibernated apps with permissions removed", SettingsRoute.UnusedApps))
            add(Triple("Special app access", "Overlay, unknown apps, usage, all files", SettingsRoute.SpecialAccess))
            add(Triple("Notifications", "App notifications, Do Not Disturb", SettingsRoute.Notifications))
            add(Triple("App notifications", "Per-app notification switches", SettingsRoute.AppNotifications))
            add(Triple("Notification history", "Recent and snoozed notifications", SettingsRoute.NotificationHistory))
            add(Triple("Conversations", "Priority and modified conversations", SettingsRoute.Conversations))
            add(Triple("Bubbles", "Floating conversation bubbles", SettingsRoute.Bubbles))
            add(Triple("Notifications on lock screen", "Sensitive and silent lock screen alerts", SettingsRoute.LockScreenNotifications))
            add(Triple("Battery", "Battery level, saver, usage", SettingsRoute.Battery))
            add(Triple("Battery usage", "App battery consumption", SettingsRoute.BatteryUsage))
            add(Triple("Storage", "Used and free space", SettingsRoute.Storage))
            add(Triple("Sound and vibration", "Volume sliders, haptics, DND", SettingsRoute.Sound))
            add(Triple("Do Not Disturb", "Silence calls and notifications", SettingsRoute.DND))
            add(Triple("Display", "Brightness, night light, timeout", SettingsRoute.Display))
            add(Triple("Display size and text", "Font size, bold text, contrast", SettingsRoute.DisplayText))
            add(Triple("Wallpaper and style", "Wallpaper, accent color", SettingsRoute.Wallpaper))
            add(Triple("Accessibility", "Animations, audio, interaction", SettingsRoute.Accessibility))
            add(Triple("Security and privacy", "Device unlock, fingerprint, permissions", SettingsRoute.Security))
            add(Triple("Device unlock", "PIN timeout, fingerprint, passkeys", SettingsRoute.Lock))
            add(Triple("Location", "GPS, Wi-Fi and Bluetooth scanning", SettingsRoute.Location))
            add(Triple("Safety and emergency", "Emergency SOS, alerts", SettingsRoute.Safety))
            add(Triple("Passwords and accounts", "Credential providers, autofill, sync", SettingsRoute.Passwords))
            add(Triple("Digital wellbeing", "Screen time, bedtime, notifications", SettingsRoute.Wellbeing))
            add(Triple("System", "Languages, keyboard, gestures, date, reset", SettingsRoute.System))
            add(Triple("Languages", "System languages, regional preferences", SettingsRoute.Languages))
            add(Triple("Keyboard", "English, Greek, suggestions, clipboard", SettingsRoute.Keyboard))
            add(Triple("Gestures", "Tap to wake, lift, navigation", SettingsRoute.Gestures))
            add(Triple("Date and time", "Automatic time, time zone, 24-hour", SettingsRoute.DateTime))
            add(Triple("About phone", "Device name, phone number, version, legal", SettingsRoute.About))
            add(Triple("Open-source licences", "VibeOS, AOSP, Browser, maps, fonts", SettingsRoute.Licences))
            if (showHardware) {
                add(Triple("Hardware", "Charging limit, Plus key, touch, haptics", SettingsRoute.Hardware))
            }
        }
    }
    val q = queryState.text.toString().trim().lowercase()
    val filtered = if (q.isEmpty()) {
        allTargets
    } else {
        allTargets.filter { (t, s, _) -> t.lowercase().contains(q) || s.lowercase().contains(q) }
    }

    PinnedListScreen(
        header = { halo ->
            ScreenHeader(
                title = "Search settings",
                nav = HeaderNav.back(onBack),
                titleStyle = VibeTheme.type.titleMedium,
                halo = halo,
            )
        },
        pinned = {
            FloatingSearchField(
                state = queryState,
                placeholder = "Search settings",
                floating = LocalFloatingOverlay.current,
                contentDescription = "Search settings",
            )
        },
        pinnedBottomGap = 12.dp,
        scrollState = scrollState,
    ) {
        if (filtered.isEmpty()) {
            SettingsFootnote("No matching settings.")
        } else {
            filtered.forEach { (title, subtitle, route) ->
                ListRow(
                    title = title,
                    subtitle = subtitle,
                    onClick = { onOpenRoute(route) },
                )
            }
        }
    }
}
