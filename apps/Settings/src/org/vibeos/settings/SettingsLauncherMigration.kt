/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemProperties
import android.provider.Settings
import android.util.Log

/**
 * Executes the gated one-time per-user migration hiding AOSP `com.android.settings/.Settings`
 * (the `CATEGORY_LAUNCHER` activity-alias only) so `All apps` shows only VibeSettings while
 * preserving `com.android.settings/.homepage.SettingsHomepageActivity`, `.FallbackHome`,
 * Gatekeeper credential enrollment, and all 160+ external `android.settings.*` deep links.
 *
 * Never overrides a user's later manual re-enable (`vibeos_vibe_settings_launcher_v1=1`).
 */
object SettingsLauncherMigration {
    private const val TAG = "VibeSettingsMigration"

    val AOSP_LAUNCHER_COMPONENT = ComponentName(
        SettingsLauncherMigrationPolicy.AOSP_SETTINGS_PACKAGE,
        SettingsLauncherMigrationPolicy.AOSP_SETTINGS_LAUNCHER_ALIAS,
    )

    fun runIfNeeded(
        context: Context,
        vibeUiEnabled: Boolean = SystemProperties.getBoolean(
            SettingsLauncherMigrationPolicy.PROP_VIBE_UI,
            false,
        ),
    ): SettingsLauncherMigrationPolicy.Action {
        val cr = context.contentResolver
        val pm = context.packageManager
        migrateLegacyMarkerIfNeeded(cr)
        val markerSet = Settings.Secure.getInt(
            cr,
            SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY,
            0,
        ) == 1
        val aospInstalled = isAospSettingsInstalled(pm)
        val currentState = if (aospInstalled) {
            try {
                pm.getComponentEnabledSetting(AOSP_LAUNCHER_COMPONENT)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read component state for $AOSP_LAUNCHER_COMPONENT", e)
                return SettingsLauncherMigrationPolicy.Action.SKIP
            }
        } else {
            SettingsLauncherMigrationPolicy.STATE_DEFAULT
        }

        val action = SettingsLauncherMigrationPolicy.decide(
            vibeUiEnabled = vibeUiEnabled,
            markerAlreadySet = markerSet,
            aospSettingsInstalled = aospInstalled,
            currentComponentState = currentState,
        )

        when (action) {
            SettingsLauncherMigrationPolicy.Action.SKIP -> Unit
            SettingsLauncherMigrationPolicy.Action.DISABLE_AND_MARK -> {
                try {
                    pm.setComponentEnabledSetting(
                        AOSP_LAUNCHER_COMPONENT,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                    Settings.Secure.putInt(
                        cr,
                        SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY,
                        1,
                    )
                    Log.i(TAG, "Hid AOSP Settings launcher icon ($AOSP_LAUNCHER_COMPONENT)")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to hide $AOSP_LAUNCHER_COMPONENT; will retry next boot", e)
                    return SettingsLauncherMigrationPolicy.Action.SKIP
                }
            }
            SettingsLauncherMigrationPolicy.Action.MARK_ONLY -> {
                try {
                    Settings.Secure.putInt(
                        cr,
                        SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY,
                        1,
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to persist migration marker", e)
                }
            }
        }
        return action
    }

    /**
     * One-time, idempotent migration of the legacy r36 Settings.Secure marker
     * (`vibeos_rams_settings_launcher_v1`) to `vibeos_vibe_settings_launcher_v1`.
     * Copies the marker when the new key is unset and deletes the legacy key.
     */
    fun migrateLegacyMarkerIfNeeded(cr: android.content.ContentResolver): Boolean {
        val legacy = try {
            Settings.Secure.getString(cr, SettingsLauncherMigrationPolicy.LEGACY_SECURE_MARKER_KEY)
        } catch (_: Exception) {
            null
        } ?: return false
        val current = try {
            Settings.Secure.getString(cr, SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY)
        } catch (_: Exception) {
            null
        }
        var migrated = false
        if (current == null && legacy.isNotBlank()) {
            try {
                Settings.Secure.putString(cr, SettingsLauncherMigrationPolicy.SECURE_MARKER_KEY, legacy)
                migrated = true
            } catch (e: Exception) {
                Log.w(TAG, "Failed to copy legacy launcher migration marker", e)
                return false
            }
        }
        try {
            Settings.Secure.putString(cr, SettingsLauncherMigrationPolicy.LEGACY_SECURE_MARKER_KEY, null)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete legacy launcher migration marker", e)
        }
        return migrated
    }

    private fun isAospSettingsInstalled(pm: PackageManager): Boolean = try {
        pm.getPackageInfo(SettingsLauncherMigrationPolicy.AOSP_SETTINGS_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

class SettingsLauncherMigrationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_PRE_BOOT_COMPLETED ||
            action == Intent.ACTION_USER_INITIALIZE ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED
        ) {
            SettingsLauncherMigration.runIfNeeded(context)
        }
    }
}
