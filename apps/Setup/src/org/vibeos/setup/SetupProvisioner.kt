/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.setup

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.provider.Settings
import android.util.Log
import android.view.inputmethod.InputMethodManager
import com.android.internal.app.LocalePicker

/**
 * Core provisioning, locale/IME, and intent-routing logic for RamsSetup.
 *
 * Kept decoupled from Compose so host Robolectric tests exercise the exact production
 * provisioning completion, OTA already-provisioned guard, and keyboard configuration paths.
 */
object SetupProvisioner {

    private const val TAG = "RamsSetup"

    const val RAMS_IME_ID = "org.vibeos.keyboard/.RamsImeService"
    const val OPENEUICC_PACKAGE = "im.angry.openeuicc"

    private const val ACTION_MANAGE_ESIM =
        "android.telephony.euicc.action.MANAGE_EMBEDDED_SUBSCRIPTIONS"

    /**
     * Returns true when the device and current user have already completed setup
     * (for example after an OTA from Release 18).
     */
    fun isAlreadyProvisioned(resolver: ContentResolver): Boolean {
        val deviceProvisioned =
            Settings.Global.getInt(resolver, Settings.Global.DEVICE_PROVISIONED, 0) == 1
        val userSetupComplete =
            Settings.Secure.getInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 0) == 1
        return deviceProvisioned && userSetupComplete
    }

    /** Marks both device provisioning and per-user setup as complete. */
    fun writeProvisioningComplete(resolver: ContentResolver): Boolean {
        val deviceOk = Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
        val userOk = Settings.Secure.putInt(resolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        return deviceOk && userOk && isAlreadyProvisioned(resolver)
    }

    /** Disables [activityClass] with [PackageManager.DONT_KILL_APP] so Setup never runs again. */
    fun disableSetupComponent(
        context: Context,
        activityClass: Class<*> = SetupActivity::class.java,
    ) {
        val component = ComponentName(context, activityClass)
        context.packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    /** Builds the HOME intent that lands directly in RamsLauncher once Setup is disabled. */
    fun buildHomeIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    /**
     * Disables [SetupActivity] and [SetupOtaCleanupReceiver] when the device and user are already
     * provisioned (e.g. after an OTA upgrade where HOME is already held by RamsLauncher so
     * [SetupActivity] never launches at boot).
     */
    fun disableIfAlreadyProvisioned(
        context: Context,
        activityClass: Class<*> = SetupActivity::class.java,
        receiverClass: Class<*> = SetupOtaCleanupReceiver::class.java,
    ): Boolean {
        if (!isAlreadyProvisioned(context.contentResolver)) {
            return false
        }
        disableSetupComponent(context, activityClass)
        disableSetupComponent(context, receiverClass)
        Log.i(TAG, "OTA/boot cleanup: disabled RamsSetup components for already-provisioned user")
        return true
    }

    /**
     * Finalizes first-boot provisioning: writes DEVICE_PROVISIONED=1 and USER_SETUP_COMPLETE=1,
     * disables SetupActivity without killing the process, and launches HOME (RamsLauncher).
     */
    fun completeSetup(
        context: Context,
        activityClass: Class<*> = SetupActivity::class.java,
        launchHome: (Intent) -> Unit = { context.startActivity(it) },
    ): Result<Unit> = runCatching {
        if (!writeProvisioningComplete(context.contentResolver)) {
            throw IllegalStateException("Failed to persist DEVICE_PROVISIONED / USER_SETUP_COMPLETE")
        }
        disableSetupComponent(context, activityClass)
        disableSetupComponent(context, SetupOtaCleanupReceiver::class.java)
        launchHome(buildHomeIntent())
    }.onFailure { err ->
        Log.e(TAG, "Failed to complete setup provisioning", err)
    }

    /**
     * Applies the chosen system locale and ensures RamsKeyboard is enabled as the default IME
     * with its matching en_US / el_GR subtype selected when available.
     */
    fun applyLanguageAndKeyboard(context: Context, language: SetupLanguage): Result<Unit> {
        val localeResult = runCatching {
            LocalePicker.updateLocale(language.locale)
        }.onFailure { err ->
            Log.e(TAG, "Locale update failed for ${language.locale}", err)
        }
        val imeResult = ensureRamsKeyboardDefault(context, language)
        return when {
            localeResult.isFailure -> localeResult
            imeResult.isFailure -> imeResult
            else -> Result.success(Unit)
        }
    }

    /**
     * Ensures [RAMS_IME_ID] is present in `enabled_input_methods` and selected as
     * `default_input_method`, selecting the matching subtype hash when [InputMethodManager]
     * exposes it.
     */
    fun ensureRamsKeyboardDefault(context: Context, language: SetupLanguage): Result<Unit> = runCatching {
        val resolver = context.contentResolver
        val existing = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_INPUT_METHODS)
            .orEmpty()
        val entries = existing.split(':').filter { it.isNotBlank() }.toMutableList()
        if (entries.none { it == RAMS_IME_ID || it.startsWith("$RAMS_IME_ID;") }) {
            entries.add(0, RAMS_IME_ID)
        }
        val enabledOk = Settings.Secure.putString(
            resolver,
            Settings.Secure.ENABLED_INPUT_METHODS,
            entries.joinToString(":"),
        )
        val defaultOk = Settings.Secure.putString(
            resolver,
            Settings.Secure.DEFAULT_INPUT_METHOD,
            RAMS_IME_ID,
        )
        if (!enabledOk || !defaultOk) {
            throw IllegalStateException(
                "Failed to write IME settings (enabledOk=$enabledOk, defaultOk=$defaultOk)",
            )
        }

        val imm = context.getSystemService(InputMethodManager::class.java) ?: return@runCatching
        val ramsInfo = imm.inputMethodList.firstOrNull { it.id == RAMS_IME_ID } ?: return@runCatching
        for (i in 0 until ramsInfo.subtypeCount) {
            val subtype = ramsInfo.getSubtypeAt(i)
            if (subtype.locale.equals(language.imeSubtypeLocale, ignoreCase = true)) {
                val subtypeOk = Settings.Secure.putInt(
                    resolver,
                    Settings.Secure.SELECTED_INPUT_METHOD_SUBTYPE,
                    subtype.hashCode(),
                )
                if (!subtypeOk) {
                    throw IllegalStateException("Failed to write SELECTED_INPUT_METHOD_SUBTYPE")
                }
                break
            }
        }
    }.onFailure { err ->
        Log.e(TAG, "IME settings update failed for ${language.name}", err)
    }

    fun buildEuiccIntent(pm: PackageManager): Intent? {
        pm.getLaunchIntentForPackage(OPENEUICC_PACKAGE)?.let { return it }
        val actionIntent = Intent(ACTION_MANAGE_ESIM)
        if (actionIntent.resolveActivity(pm) != null) return actionIntent
        return null
    }

    fun buildWifiSettingsIntent(): Intent = Intent(Settings.ACTION_WIFI_SETTINGS)

    fun buildSetPinIntent(pm: PackageManager): Intent {
        val primary = Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)
        if (primary.resolveActivity(pm) != null) return primary
        return Intent().setComponent(
            ComponentName("com.android.settings", "com.android.settings.password.ChooseLockGeneric"),
        )
    }

    fun buildFingerprintEnrollIntent(pm: PackageManager): Intent {
        val biometric = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
            putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            )
        }
        if (biometric.resolveActivity(pm) != null) return biometric
        @Suppress("DEPRECATION")
        return Intent(Settings.ACTION_FINGERPRINT_ENROLL)
    }
}

/**
 * Direct-Boot-aware boot receiver that disables [SetupActivity] (and itself) on already-provisioned
 * OTA devices where ROLE_HOME is held by RamsLauncher and SetupActivity never launches.
 */
class SetupOtaCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_PRE_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED
        ) {
            SetupProvisioner.disableIfAlreadyProvisioned(context)
        }
    }
}
