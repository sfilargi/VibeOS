/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.macan.refreshrate

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.vibeos.ui.theme.VibeTheme
import java.text.Collator
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Stock OxygenOS "Supported apps" per-app refresh-rate sub-page (accessible when High mode is
 * selected), rendered in the VibeOS v5 design system (`RamsDesignSystem`).
 *
 * Reproduces `ScreenRefreshHighAppNewFragment`, `ScreenRefreshAppPreference`,
 * `ScreenRefreshRateAppPreLoad`, and `ScreenRefreshUtils` for macan: lists launchable apps
 * excluding `com.oplus.camera`, games, `<notSupportOverride>`, and `<enableAwlaysOriginal>` CTS
 * packages, with a binary switch per app toggling stock's `getAppSwitchTargets` pair
 * (`120 Hz / 60 Hz` for 60 Hz apps; `120 Hz / 90 Hz` for 90 Hz, 120 Hz, and unlisted apps)
 * and a "Restore to defaults" action with a v5 confirmation dialog overlay.
 */
class AppRefreshRateActivity : ComponentActivity() {

    private companion object {
        const val TAG = "VibeOSRefreshRate"
        const val ICON_SIZE_DP = 44f
        val IO = Executors.newSingleThreadExecutor()
    }

    private data class LoadedAppEntry(
        val pkg: String,
        val label: String,
        val icon: ImageBitmap?,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var catalog: RefreshRatePolicyHelper.AppConfigCatalog? = null
    private var loadGeneration: Int = 0
    private var uiState: AppRefreshRateUiState by mutableStateOf(AppRefreshRateUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.Secure.getInt(
                contentResolver,
                RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE,
                0,
            ) == 0
        ) {
            Settings.Secure.putInt(
                contentResolver,
                RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE,
                1,
            )
        }

        uiState = AppRefreshRateUiState(
            title = getString(R.string.high_refresh_rate_supported_apps_title),
            resetActionLabel = getString(R.string.custom_app_refresh_rate_reset),
            resetDialogTitle = getString(R.string.custom_app_refresh_rate_reset_dialog_title),
            confirmLabel = getString(R.string.confirm),
            cancelLabel = getString(R.string.edit_list_cancel),
            loading = true,
        )

        setContent {
            BackHandler(enabled = uiState.showResetDialog) {
                uiState = uiState.copy(showResetDialog = false)
            }
            VibeTheme {
                AppRefreshRateScreen(
                    state = uiState,
                    onBack = { finish() },
                    onToggleApp = ::toggleApp,
                    onRequestReset = {
                        uiState = uiState.copy(showResetDialog = true)
                    },
                    onConfirmReset = ::confirmReset,
                    onDismissReset = {
                        uiState = uiState.copy(showResetDialog = false)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadAppsAsync()
    }

    override fun onDestroy() {
        loadGeneration++
        super.onDestroy()
    }

    private fun toggleApp(pkg: String, checked: Boolean) {
        val currentCatalog = catalog ?: return
        val cur = Settings.Secure.getString(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
        )
        val updated = currentCatalog.toggleOverride(cur, pkg, checked)
        Settings.Secure.putString(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
            updated,
        )
        Settings.Secure.putInt(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_OVERRIDE_ENABLE,
            1,
        )
        uiState = uiState.copy(
            apps = uiState.apps.map { item ->
                if (item.packageName == pkg) item.copy(checked = checked) else item
            },
        )
    }

    private fun confirmReset() {
        Settings.Secure.putString(
            contentResolver,
            RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
            "",
        )
        uiState = uiState.copy(showResetDialog = false)
        loadAppsAsync()
    }

    private fun loadAppsAsync() {
        val appCtx = applicationContext
        val iconSizePx = (ICON_SIZE_DP * resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
        val gen = ++loadGeneration
        IO.execute {
            val loadedCatalog = try {
                RefreshRatePolicyHelper.loadCatalogFromFile(RefreshRatePolicyHelper.CONFIG_XML_PATH)
            } catch (e: Exception) {
                Log.e(
                    TAG,
                    "Failed to load refresh rate catalog from ${RefreshRatePolicyHelper.CONFIG_XML_PATH}",
                    e,
                )
                mainHandler.post {
                    if (isFinishing || isDestroyed || gen != loadGeneration) return@post
                    catalog = null
                    val detail = e.message?.takeIf { it.isNotEmpty() } ?: e.javaClass.simpleName
                    uiState = uiState.copy(
                        loading = false,
                        apps = emptyList(),
                        showResetDialog = false,
                        catalogError = AppRefreshRateErrorState(
                            title = getString(R.string.refresh_rate_catalog_error_title),
                            summary = getString(
                                R.string.refresh_rate_catalog_error_summary,
                                RefreshRatePolicyHelper.CONFIG_XML_PATH,
                                detail,
                            ),
                        ),
                    )
                }
                return@execute
            }

            val pm = appCtx.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = pm.queryIntentActivities(mainIntent, 0)

            val seen = HashSet<String>()
            val gamePackages = HashSet<String>()
            val entries = ArrayList<LoadedAppEntry>()
            for (ri in resolved) {
                val activityInfo = ri.activityInfo ?: continue
                val pkg = activityInfo.packageName ?: continue
                if (!seen.add(pkg)) continue

                val ai = activityInfo.applicationInfo
                @Suppress("DEPRECATION")
                val isGame = ai != null && (
                    ai.category == ApplicationInfo.CATEGORY_GAME ||
                        (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                    )
                if (isGame) {
                    gamePackages.add(pkg)
                }
                if (loadedCatalog.isUnsupportedForOverride(pkg, isGame)) {
                    continue
                }
                val label = (ai?.loadLabel(pm) ?: ri.loadLabel(pm))?.toString().orEmpty()
                if (label.isEmpty()) continue

                val drawable = ai?.loadIcon(pm) ?: ri.loadIcon(pm)
                val iconBitmap = drawable?.let { drawableToImageBitmap(it, iconSizePx) }
                entries.add(LoadedAppEntry(pkg = pkg, label = label, icon = iconBitmap))
            }

            val collator = Collator.getInstance()
            entries.sortWith { a, b -> collator.compare(a.label, b.label) }

            mainHandler.post {
                if (isFinishing || isDestroyed || gen != loadGeneration) return@post
                catalog = loadedCatalog
                val rawOverrides = Settings.Secure.getString(
                    contentResolver,
                    RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
                )
                val migratedOverrides = loadedCatalog.migrateOverrideMap(rawOverrides, gamePackages)
                if (rawOverrides != null && rawOverrides != migratedOverrides) {
                    Settings.Secure.putString(
                        contentResolver,
                        RefreshRatePolicyHelper.SETTING_APP_OVERRIDE_MAP,
                        migratedOverrides,
                    )
                }
                val overrides = RefreshRatePolicyHelper.parseOverrideMap(migratedOverrides)
                val items = entries.map { entry ->
                    AppRefreshRateItem(
                        packageName = entry.pkg,
                        label = entry.label,
                        checked = loadedCatalog.isSwitchChecked(entry.pkg, overrides),
                        icon = entry.icon,
                    )
                }
                uiState = uiState.copy(
                    loading = false,
                    apps = items,
                    catalogError = null,
                )
            }
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }
}
