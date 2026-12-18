/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.touch

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.ContactsContract
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vibeos.ui.theme.VibeTheme
import java.text.Collator
import java.util.concurrent.Executors

/**
 * Injected Settings > System > Gestures > "Screen-off gestures" page
 * (stock OplusGestureUI `AllScreenOffGestureActivity` / `aa.a` / `aa.b`),
 * rendered on the VibeOS v5 Compose design system (`RamsDesignSystem`).
 */
class ScreenOffGesturesActivity : ComponentActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var uiState by mutableStateOf(ScreenOffGesturesUiState())
    private var appPickerGestureType by mutableStateOf<Int?>(null)
    private var appPickerLoading by mutableStateOf(false)
    private var appPickerEntries by mutableStateOf<List<TouchAppEntry>>(emptyList())
    private var pendingContactGestureType = -1

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    private val pickPhoneLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        val gestureType = pendingContactGestureType
        pendingContactGestureType = -1
        if (result.resultCode != Activity.RESULT_OK || data?.data == null || gestureType < 0) {
            return@registerForActivityResult
        }
        val uri = data.data!!
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    val number = c.getString(1)
                    val spec = TouchNative.ActionSpec.call(name, number)
                    if (spec.isBound()) {
                        bindCustomAction(gestureType, spec)
                        return@registerForActivityResult
                    }
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "pickContactPhone query failed: $e")
        }
        showNotice(R.string.action_number_not_found)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        if (savedInstanceState != null) {
            pendingContactGestureType =
                savedInstanceState.getInt(STATE_PENDING_CUSTOM_TYPE, -1)
        }

        // Stock aa/a.java:1095-1101 on OnePlus EXP: ensure master keys are enabled when
        // opening the Screen-off gestures page (no top-level master switch row is shown).
        ensureMasterGestureKeysEnabled(contentResolver)

        setContent {
            val pickerGesture = appPickerGestureType
            BackHandler(enabled = pickerGesture != null || uiState.activeSheetGestureType != null) {
                if (appPickerGestureType != null) {
                    appPickerGestureType = null
                } else {
                    uiState = uiState.copy(activeSheetGestureType = null)
                }
            }
            VibeTheme {
                if (pickerGesture != null) {
                    TouchAppPickerScreen(
                        apps = appPickerEntries,
                        loading = appPickerLoading,
                        onBack = { appPickerGestureType = null },
                        onSelectApp = { chosen ->
                            appPickerGestureType = null
                            bindCustomAction(
                                pickerGesture,
                                TouchNative.ActionSpec.openApp(
                                    chosen.packageName,
                                    chosen.className,
                                ),
                            )
                        },
                    )
                } else {
                    ScreenOffGesturesScreen(
                        state = uiState,
                        onBack = { finish() },
                        onToggleO = { checked -> setDefaultSwitch(TouchKeys.SECURE_GESTURE_O, checked) },
                        onToggleV = { checked -> setDefaultSwitch(TouchKeys.SECURE_GESTURE_V, checked) },
                        onToggleMusic = { checked -> setDefaultSwitch(TouchKeys.SECURE_GESTURE_MUSIC, checked) },
                        onOpenCustomSlot = { type ->
                            uiState = uiState.copy(
                                activeSheetGestureType = type,
                                noticeMessage = null,
                            )
                        },
                        onDismissSheet = {
                            uiState = uiState.copy(activeSheetGestureType = null)
                        },
                        onTurnOffCustom = { type -> setCustomEnabled(type, false) },
                        onTurnOnCustom = { type -> setCustomEnabled(type, true) },
                        onBindUnlock = { type -> bindCustomAction(type, TouchNative.ActionSpec.UNLOCK) },
                        onUnlockAlreadyUsed = {
                            uiState = uiState.copy(activeSheetGestureType = null)
                            showNotice(R.string.system_unlock_and_used_tag)
                        },
                        onPickContact = { type ->
                            uiState = uiState.copy(activeSheetGestureType = null)
                            pickContactPhone(type)
                        },
                        onOpenAppPicker = { type ->
                            uiState = uiState.copy(activeSheetGestureType = null)
                            openAppPicker(type)
                        },
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PENDING_CUSTOM_TYPE, pendingContactGestureType)
    }

    override fun onResume() {
        super.onResume()
        val cr = contentResolver
        for (key in OBSERVED_SECURE_KEYS) {
            cr.registerContentObserver(
                Settings.Secure.getUriFor(key),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        refresh()
    }

    override fun onPause() {
        contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun readConfig(): TouchNative.GestureConfig {
        val ttw = TapToWake.get()
        val drawn = ttw?.drawnGestures
        if (drawn != null) {
            return drawn.readConfig()
        }
        val cr = contentResolver
        return TouchNative.GestureConfig(
            true,
            getSecureBool(cr, TouchKeys.SECURE_GESTURE_O),
            getSecureBool(cr, TouchKeys.SECURE_GESTURE_V),
            getSecureBool(cr, TouchKeys.SECURE_GESTURE_MUSIC),
            getSecureBool(cr, TouchKeys.SECURE_UP_V_GESTURE),
            TouchNative.decodeCustomAction(
                Settings.Secure.getStringForUser(
                    cr,
                    TouchKeys.SECURE_UP_V_ACTION,
                    UserHandle.USER_CURRENT,
                ),
            ),
            getSecureBool(cr, TouchKeys.SECURE_M_GESTURE),
            TouchNative.decodeCustomAction(
                Settings.Secure.getStringForUser(
                    cr,
                    TouchKeys.SECURE_M_ACTION,
                    UserHandle.USER_CURRENT,
                ),
            ),
            getSecureBool(cr, TouchKeys.SECURE_W_GESTURE),
            TouchNative.decodeCustomAction(
                Settings.Secure.getStringForUser(
                    cr,
                    TouchKeys.SECURE_W_ACTION,
                    UserHandle.USER_CURRENT,
                ),
            ),
        )
    }

    private fun refresh() {
        val cfg = readConfig()
        val slots = listOf(
            buildCustomSlot(
                cfg = cfg,
                gestureType = TouchNative.TYPE_UP_V,
                symbol = "\u2227",
                titleRes = R.string.gesture_draw_up_v_title,
                enabled = cfg.upVEnabled,
                spec = cfg.upVAction,
            ),
            buildCustomSlot(
                cfg = cfg,
                gestureType = TouchNative.TYPE_M,
                symbol = "M",
                titleRes = R.string.gesture_draw_m_title,
                enabled = cfg.mEnabled,
                spec = cfg.mAction,
            ),
            buildCustomSlot(
                cfg = cfg,
                gestureType = TouchNative.TYPE_W,
                symbol = "W",
                titleRes = R.string.gesture_draw_w_title,
                enabled = cfg.wEnabled,
                spec = cfg.wAction,
            ),
        )
        uiState = uiState.copy(
            oEnabled = cfg.oEnabled,
            vEnabled = cfg.vEnabled,
            musicEnabled = cfg.musicEnabled,
            customSlots = slots,
        )
    }

    private fun buildCustomSlot(
        cfg: TouchNative.GestureConfig,
        gestureType: Int,
        symbol: String,
        titleRes: Int,
        enabled: Boolean,
        spec: TouchNative.ActionSpec,
    ): CustomGestureSlotState {
        val bound = spec.isBound()
        val description = if (bound) describeAction(this, spec) else ""
        val summary = formatCustomSummary(this, enabled, bound, description)
        return CustomGestureSlotState(
            gestureType = gestureType,
            symbol = symbol,
            title = getString(titleRes),
            summary = summary,
            enabled = enabled,
            bound = bound,
            boundDescription = description,
            boundIsUnlock = spec.kind == TouchNative.ActionKind.UNLOCK,
            unlockUsedByOther = cfg.isUnlockUsedByOther(gestureType),
        )
    }

    private fun setDefaultSwitch(secureKey: String, checked: Boolean) {
        Settings.Secure.putIntForUser(
            contentResolver,
            secureKey,
            if (checked) 1 else 0,
            UserHandle.USER_CURRENT,
        )
        uiState = uiState.copy(noticeMessage = null)
        refresh()
    }

    private fun bindCustomAction(gestureType: Int, spec: TouchNative.ActionSpec) {
        val cr = contentResolver
        Settings.Secure.putStringForUser(
            cr,
            actionKeyFor(gestureType),
            TouchNative.encodeCustomAction(spec),
            UserHandle.USER_CURRENT,
        )
        Settings.Secure.putIntForUser(
            cr,
            switchKeyFor(gestureType),
            if (spec.isBound()) 1 else 0,
            UserHandle.USER_CURRENT,
        )
        uiState = uiState.copy(activeSheetGestureType = null, noticeMessage = null)
        refresh()
    }

    private fun setCustomEnabled(gestureType: Int, enabled: Boolean) {
        Settings.Secure.putIntForUser(
            contentResolver,
            switchKeyFor(gestureType),
            if (enabled) 1 else 0,
            UserHandle.USER_CURRENT,
        )
        uiState = uiState.copy(activeSheetGestureType = null, noticeMessage = null)
        refresh()
    }

    private fun pickContactPhone(gestureType: Int) {
        pendingContactGestureType = gestureType
        val pick = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        try {
            pickPhoneLauncher.launch(pick)
        } catch (e: ActivityNotFoundException) {
            pendingContactGestureType = -1
            Log.w(TAG, "pickContactPhone failed: $e")
            showNotice(R.string.action_app_not_found)
        }
    }

    private fun openAppPicker(gestureType: Int) {
        appPickerGestureType = gestureType
        appPickerLoading = true
        appPickerEntries = emptyList()
        executor.execute {
            val pm = packageManager
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(main, 0)
            val entries = ArrayList<TouchAppEntry>(resolved.size)
            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                if (!ai.exported) continue
                val label = ri.loadLabel(pm)
                val name = if (TextUtils.isEmpty(label)) ai.packageName else label.toString()
                entries.add(TouchAppEntry(name, ai.packageName, ai.name))
            }
            val collator = Collator.getInstance()
            entries.sortWith { a, b -> collator.compare(a.label, b.label) }

            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                appPickerEntries = entries
                appPickerLoading = false
            }
        }
    }

    private fun showNotice(stringRes: Int) {
        val message = getString(stringRes)
        uiState = uiState.copy(noticeMessage = message)
        Toast.makeText(this, stringRes, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = TouchHal.TAG
        private const val STATE_PENDING_CUSTOM_TYPE = "pending_custom_type"

        internal val OBSERVED_SECURE_KEYS: Array<String> = arrayOf(
            TouchKeys.SECURE_GESTURE_O,
            TouchKeys.SECURE_GESTURE_V,
            TouchKeys.SECURE_GESTURE_MUSIC,
            TouchKeys.SECURE_UP_V_GESTURE,
            TouchKeys.SECURE_M_GESTURE,
            TouchKeys.SECURE_W_GESTURE,
            TouchKeys.SECURE_UP_V_ACTION,
            TouchKeys.SECURE_M_ACTION,
            TouchKeys.SECURE_W_ACTION,
        )

        fun ensureMasterGestureKeysEnabled(cr: ContentResolver) {
            if (Settings.Secure.getIntForUser(
                    cr,
                    TouchKeys.SECURE_GESTURE_OPEN_TYPE,
                    0,
                    UserHandle.USER_CURRENT,
                ) != 1
            ) {
                Settings.Secure.putIntForUser(
                    cr,
                    TouchKeys.SECURE_GESTURE_OPEN_TYPE,
                    1,
                    UserHandle.USER_CURRENT,
                )
            }
            if (Settings.Secure.getIntForUser(
                    cr,
                    TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX,
                    0,
                    UserHandle.USER_CURRENT,
                ) != 1
            ) {
                Settings.Secure.putIntForUser(
                    cr,
                    TouchKeys.SECURE_GESTURE_OPEN_TYPE_UX,
                    1,
                    UserHandle.USER_CURRENT,
                )
            }
        }

        fun formatCustomSummary(
            ctx: Context,
            enabled: Boolean,
            bound: Boolean,
            description: String,
        ): String {
            if (!bound) {
                return ctx.getString(R.string.gesture_unbound_notice)
            }
            if (!enabled) {
                return ctx.getString(R.string.gesture_custom_off_with_action, description)
            }
            return description
        }

        fun switchKeyFor(type: Int): String = when (type) {
            TouchNative.TYPE_UP_V -> TouchKeys.SECURE_UP_V_GESTURE
            TouchNative.TYPE_M -> TouchKeys.SECURE_M_GESTURE
            else -> TouchKeys.SECURE_W_GESTURE
        }

        fun actionKeyFor(type: Int): String = when (type) {
            TouchNative.TYPE_UP_V -> TouchKeys.SECURE_UP_V_ACTION
            TouchNative.TYPE_M -> TouchKeys.SECURE_M_ACTION
            else -> TouchKeys.SECURE_W_ACTION
        }

        private fun getSecureBool(cr: ContentResolver, key: String): Boolean =
            Settings.Secure.getIntForUser(cr, key, 0, UserHandle.USER_CURRENT) != 0

        private fun describeAction(ctx: Context, spec: TouchNative.ActionSpec): String =
            when (spec.kind) {
                TouchNative.ActionKind.UNLOCK -> ctx.getString(R.string.system_unlock_tag)
                TouchNative.ActionKind.CALL -> {
                    val target = when {
                        !TextUtils.isEmpty(spec.arg1) -> spec.arg1
                        !TextUtils.isEmpty(spec.arg2) -> spec.arg2
                        else -> ctx.getString(R.string.action_contact_not_found)
                    }
                    ctx.getString(R.string.action_tag_call) + " " + target
                }
                TouchNative.ActionKind.OPEN_APP -> {
                    val label = loadActivityLabel(ctx, spec.arg1, spec.arg2)
                    ctx.getString(R.string.action_tag_open_app) + " " + label
                }
                else -> ctx.getString(R.string.gesture_unbound_notice)
            }

        private fun loadActivityLabel(ctx: Context, pkg: String, cls: String): String {
            val pm = ctx.packageManager
            return try {
                val label = pm.getActivityInfo(ComponentName(pkg, cls), 0).loadLabel(pm)
                if (!TextUtils.isEmpty(label)) {
                    label.toString()
                } else {
                    ctx.getString(R.string.select_uninstall)
                }
            } catch (_: PackageManager.NameNotFoundException) {
                ctx.getString(R.string.select_uninstall)
            }
        }
    }
}
