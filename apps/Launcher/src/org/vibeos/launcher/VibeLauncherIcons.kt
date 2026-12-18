/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings as AndroidSettings
import androidx.compose.ui.graphics.vector.ImageVector
import com.vibeos.ui.icons.VibeIcons

import org.vibeos.launcher.workspace.WorkspaceConstants
import org.vibeos.launcher.workspace.WorkspaceItem

/**
 * Resolves the VibeOS v5 [ImageVector] for a placed [WorkspaceItem.App] (including direct
 * Settings shortcuts such as Battery and Network), or `null` when third-party monogram badge
 * rendering should be used.
 */
fun WorkspaceItem.App.resolveVibeIcon(): ImageVector? = when (intentAction) {
    WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BATTERY -> VibeIcons.Battery
    WorkspaceConstants.ACTION_VIBEOS_SETTINGS_INTERNET -> VibeIcons.Wifi
    WorkspaceConstants.ACTION_VIBEOS_SETTINGS_BLUETOOTH -> VibeIcons.Bluetooth
    WorkspaceConstants.ACTION_VIBEOS_SETTINGS_HARDWARE -> VibeIcons.Sliders
    else -> tool.toVibeIcon()
}

/**
 * Maps canonical [KnownTool] identities to VibeOS v5 [VibeIcons].
 * Returns `null` for [KnownTool.Monogram] (third-party apps render with `InitialBadge`).
 */
fun KnownTool.toVibeIcon(): ImageVector? = when (this) {
    KnownTool.Phone -> VibeIcons.Phone
    KnownTool.Messages -> VibeIcons.Message
    KnownTool.People -> VibeIcons.User
    KnownTool.Mail -> VibeIcons.Mail
    KnownTool.Camera -> VibeIcons.Camera
    KnownTool.Photos -> VibeIcons.Image
    KnownTool.Listen -> VibeIcons.Music
    KnownTool.Calendar -> VibeIcons.Calendar
    KnownTool.Notes -> VibeIcons.Pen
    KnownTool.Clock -> VibeIcons.AlarmClock
    KnownTool.Calculator -> VibeIcons.Calculator
    KnownTool.Maps -> VibeIcons.MapPin
    KnownTool.Browser -> VibeIcons.Globe
    KnownTool.Files -> VibeIcons.Folder
    KnownTool.Settings -> VibeIcons.Sliders
    KnownTool.AppStore -> VibeIcons.Download
    KnownTool.Monogram -> null
}

/**
 * The 17 categorised Home targets from `Home.dc.html` (v5.1, source of truth).
 * Each target resolves to a real installed app or system Settings sub-screen intent.
 */
enum class HomeAppTarget(
    val label: String,
    val icon: ImageVector,
    val tool: KnownTool?,
) {
    // Communication (top = 244 dp)
    Phone("Phone", VibeIcons.Phone, KnownTool.Phone),
    Messages("Messages", VibeIcons.Message, KnownTool.Messages),
    Mail("Mail", VibeIcons.Mail, KnownTool.Mail),
    Contacts("Contacts", VibeIcons.User, KnownTool.People),

    // Entertainment (top = 372 dp)
    Camera("Camera", VibeIcons.Camera, KnownTool.Camera),
    Photos("Photos", VibeIcons.Image, KnownTool.Photos),
    Videos("Videos", VibeIcons.Tv, KnownTool.Photos),
    Music("Music", VibeIcons.Music, KnownTool.Listen),
    Podcasts("Podcasts", VibeIcons.Headphones, KnownTool.Listen),

    // Tools (top = 500 dp)
    Calendar("Calendar", VibeIcons.Calendar, KnownTool.Calendar),
    Calculator("Calculator", VibeIcons.Calculator, KnownTool.Calculator),
    Notes("Notes", VibeIcons.Pen, KnownTool.Notes),
    Clock("Clock", VibeIcons.AlarmClock, KnownTool.Clock),

    // Machine (top = 771 dp)
    Settings("Settings", VibeIcons.Sliders, KnownTool.Settings),
    Files("Files", VibeIcons.Folder, KnownTool.Files),
    Battery("Battery", VibeIcons.Battery, null),
    Network("Network", VibeIcons.Wifi, null),
    ;

    /**
     * Resolves a direct Android [Intent] for targets that open a Settings sub-screen
     * or fallback when the canonical app is absent from the [InstalledAppsRepository] catalog.
     */
    fun fallbackIntents(): List<Intent> = when (this) {
        Camera -> listOf(
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        )
        Battery -> listOf(
            Intent(ACTION_VIBEOS_SETTINGS_BATTERY),
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            Intent(AndroidSettings.ACTION_SETTINGS),
        )
        Network -> listOf(
            Intent(ACTION_VIBEOS_SETTINGS_INTERNET),
            Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS),
            Intent(AndroidSettings.ACTION_SETTINGS),
        )
        Settings -> listOf(
            Intent(AndroidSettings.ACTION_SETTINGS),
        )
        Phone -> listOf(
            Intent(Intent.ACTION_DIAL),
        )
        else -> emptyList()
    }

    companion object {
        const val ACTION_VIBEOS_SETTINGS_INTERNET = "org.vibeos.settings.ACTION_INTERNET"
        const val ACTION_VIBEOS_SETTINGS_BATTERY = "org.vibeos.settings.ACTION_BATTERY"

        /**
         * Resolves the canonical personal-profile [InstalledApp] for [target], preferring
         * `org.vibeos.*` implementations over AOSP fallbacks.
         */
        fun resolveInstalledApp(
            target: HomeAppTarget,
            allApps: List<InstalledApp>,
        ): InstalledApp? {
            val wantedTool = target.tool ?: return null
            return allApps
                .asSequence()
                .filter { !it.isWorkProfile && !it.isPrivateProfile && it.tool == wantedTool }
                .sortedWith(
                    compareBy<InstalledApp>(
                        { !it.packageName.startsWith("org.vibeos.") },
                        { it.packageName },
                        { it.className },
                    ),
                )
                .firstOrNull()
        }
    }
}
