/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.TransactionTooLargeException
import android.util.Log
import android.util.SizeF
import android.view.View
import androidx.compose.runtime.Immutable
import kotlin.math.ceil
import org.vibeos.launcher.workspace.WorkspaceConstants

/**
 * Metadata for one installable Android AppWidget provider shown in [WidgetPickerScreen]
 * and bound via [WidgetManagerFacade].
 */
@Immutable
data class WidgetProviderItem(
    val provider: ComponentName,
    val appLabel: String,
    val widgetLabel: String,
    val description: String? = null,
    val spanX: Int = 2,
    val spanY: Int = 2,
    val minSpanX: Int = 1,
    val minSpanY: Int = 1,
    val maxSpanX: Int = WorkspaceConstants.DEFAULT_COLUMNS,
    val maxSpanY: Int = WorkspaceConstants.DEFAULT_ROWS,
    val configure: ComponentName? = null,
    val widgetFeatures: Int = 0,
    val providerInfo: AppWidgetProviderInfo? = null,
) {
    /**
     * True if the widget requires its configuration activity before placement, matching AOSP
     * Launcher3's `WidgetAddFlowHandler.needsConfigure()` (`WidgetAddFlowHandler.java:109-116`).
     */
    fun needsConfigure(): Boolean {
        val optional = (widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0 &&
            (widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0
        return configure != null && !optional
    }

    val spanLabel: String get() = "$spanX × $spanY"
}

/** Tracks an in-flight widget bind or configure activity result flow in [org.vibeos.launcher.MainActivity]. */
data class PendingWidgetAdd(
    val appWidgetId: Int,
    val provider: WidgetProviderItem,
    val targetScreen: Int,
    val targetX: Int? = null,
    val targetY: Int? = null,
)

/**
 * Abstraction over [AppWidgetManager] and [AppWidgetHost] so production uses real system
 * AppWidgets while Robolectric tests can inject fake widget providers cleanly.
 */
interface WidgetManagerFacade {
    fun startListening()
    fun stopListening()
    fun getInstalledProviders(): List<WidgetProviderItem>
    fun allocateAppWidgetId(): Int
    fun bindAppWidgetIdIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean
    fun createBindIntent(appWidgetId: Int, provider: ComponentName): Intent
    fun startConfigureActivity(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean
    fun deleteAppWidgetId(appWidgetId: Int)
    fun createHostView(context: Context, appWidgetId: Int, provider: ComponentName, widthDp: Int, heightDp: Int): View?
    fun updateHostViewSize(view: View, widthDp: Int, heightDp: Int)
}

/**
 * Production [WidgetManagerFacade] backed by Android's [AppWidgetHost] (`APPWIDGET_HOST_ID = 1024`,
 * matching AOSP Launcher3's `LauncherWidgetHolder.kt:443`) and [AppWidgetManager].
 */
class SystemWidgetManagerFacade(
    private val context: Context,
) : WidgetManagerFacade {

    private val appWidgetManager: AppWidgetManager? = AppWidgetManager.getInstance(context)
    private val host: AppWidgetHost = AppWidgetHost(context.applicationContext, APPWIDGET_HOST_ID)
    private var listening = false

    override fun startListening() {
        if (listening) return
        try {
            host.startListening()
            listening = true
        } catch (e: RuntimeException) {
            if (e.cause is TransactionTooLargeException) {
                // Matches LauncherWidgetHolder.kt:112-120: startListening registered despite large RemoteViews.
                Log.w(TAG, "AppWidgetHost.startListening hit TransactionTooLargeException; continuing", e)
                listening = true
            } else {
                Log.e(TAG, "AppWidgetHost.startListening failed", e)
            }
        }
    }

    override fun stopListening() {
        if (!listening) return
        listening = false
        try {
            host.stopListening()
        } catch (e: RuntimeException) {
            Log.w(TAG, "AppWidgetHost.stopListening failed", e)
        }
    }

    override fun getInstalledProviders(): List<WidgetProviderItem> {
        val mgr = appWidgetManager ?: return emptyList()
        val pm = context.packageManager
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val raw = runCatching { mgr.installedProviders }.getOrElse {
            Log.w(TAG, "Failed to query installed AppWidget providers", it)
            emptyList()
        }
        return raw.mapNotNull { info ->
            val provider = info.provider ?: return@mapNotNull null
            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(provider.packageName, 0)
                pm.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull()?.takeIf { it.isNotEmpty() } ?: provider.packageName

            val widgetLabel = runCatching { info.loadLabel(pm) }.getOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: appLabel

            val description = runCatching { info.loadDescription(context)?.toString()?.trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }

            val spans = calculateSpans(info, density)
            WidgetProviderItem(
                provider = provider,
                appLabel = appLabel,
                widgetLabel = widgetLabel,
                description = description,
                spanX = spans.spanX,
                spanY = spans.spanY,
                minSpanX = spans.minSpanX,
                minSpanY = spans.minSpanY,
                maxSpanX = spans.maxSpanX,
                maxSpanY = spans.maxSpanY,
                configure = info.configure,
                widgetFeatures = info.widgetFeatures,
                providerInfo = info,
            )
        }.sortedWith(compareBy({ it.appLabel.lowercase() }, { it.widgetLabel.lowercase() }))
    }

    override fun allocateAppWidgetId(): Int = host.allocateAppWidgetId()

    override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean {
        val mgr = appWidgetManager ?: return false
        return try {
            mgr.bindAppWidgetIdIfAllowed(appWidgetId, provider)
        } catch (e: SecurityException) {
            Log.w(TAG, "bindAppWidgetIdIfAllowed denied for $provider", e)
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "bindAppWidgetIdIfAllowed failed for $provider", e)
            false
        }
    }

    override fun createBindIntent(appWidgetId: Int, provider: ComponentName): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }

    override fun startConfigureActivity(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean {
        return try {
            host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, null)
            true
        } catch (e: IntentSender.SendIntentException) {
            Log.w(TAG, "Failed to start widget configure activity for id=$appWidgetId", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException starting widget configure activity for id=$appWidgetId", e)
            false
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to start widget configure activity for id=$appWidgetId", e)
            false
        }
    }

    override fun deleteAppWidgetId(appWidgetId: Int) {
        if (appWidgetId < 0) return
        try {
            host.deleteAppWidgetId(appWidgetId)
        } catch (e: RuntimeException) {
            Log.w(TAG, "deleteAppWidgetId($appWidgetId) failed", e)
        }
    }

    override fun createHostView(
        context: Context,
        appWidgetId: Int,
        provider: ComponentName,
        widthDp: Int,
        heightDp: Int,
    ): View? {
        val mgr = appWidgetManager ?: return null
        val info = runCatching { mgr.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
        return try {
            val view = host.createView(context, appWidgetId, info)
            view.setAppWidget(appWidgetId, info)
            updateHostViewSize(view, widthDp, heightDp)
            view
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to create AppWidgetHostView for id=$appWidgetId ($provider)", e)
            null
        }
    }

    override fun updateHostViewSize(view: View, widthDp: Int, heightDp: Int) {
        if (view is AppWidgetHostView && widthDp > 0 && heightDp > 0) {
            runCatching {
                view.updateAppWidgetSize(
                    Bundle(),
                    listOf(SizeF(widthDp.toFloat(), heightDp.toFloat())),
                )
            }
        }
    }

    private data class ComputedSpans(
        val spanX: Int,
        val spanY: Int,
        val minSpanX: Int,
        val minSpanY: Int,
        val maxSpanX: Int,
        val maxSpanY: Int,
    )

    private fun calculateSpans(info: AppWidgetProviderInfo, density: Float): ComputedSpans {
        val cols = WorkspaceConstants.DEFAULT_COLUMNS
        val rows = WorkspaceConstants.DEFAULT_ROWS
        val cellWidthDp = 94f
        val cellHeightDp = 116f

        fun pxToCols(px: Int): Int =
            if (px <= 0) 1 else ceil((px / density) / cellWidthDp).toInt().coerceIn(1, cols)

        fun pxToRows(px: Int): Int =
            if (px <= 0) 1 else ceil((px / density) / cellHeightDp).toInt().coerceIn(1, rows)

        val defaultX = if (info.targetCellWidth > 0) info.targetCellWidth.coerceIn(1, cols) else pxToCols(info.minWidth)
        val defaultY = if (info.targetCellHeight > 0) info.targetCellHeight.coerceIn(1, rows) else pxToRows(info.minHeight)

        val canResizeH = (info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0
        val canResizeV = (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0

        val minX = if (canResizeH && info.minResizeWidth > 0) {
            pxToCols(info.minResizeWidth).coerceAtMost(defaultX)
        } else if (canResizeH) {
            1
        } else {
            defaultX
        }
        val minY = if (canResizeV && info.minResizeHeight > 0) {
            pxToRows(info.minResizeHeight).coerceAtMost(defaultY)
        } else if (canResizeV) {
            1
        } else {
            defaultY
        }

        val maxX = if (canResizeH) {
            if (info.maxResizeWidth > 0) pxToCols(info.maxResizeWidth).coerceAtLeast(defaultX) else cols
        } else {
            defaultX
        }
        val maxY = if (canResizeV) {
            if (info.maxResizeHeight > 0) pxToRows(info.maxResizeHeight).coerceAtLeast(defaultY) else rows
        } else {
            defaultY
        }

        return ComputedSpans(
            spanX = defaultX.coerceIn(minX, maxX),
            spanY = defaultY.coerceIn(minY, maxY),
            minSpanX = minX,
            minSpanY = minY,
            maxSpanX = maxX,
            maxSpanY = maxY,
        )
    }

    companion object {
        private const val TAG = "RamsWidgetHost"

        /** Matches AOSP Launcher3 `LauncherWidgetHolder.APPWIDGET_HOST_ID = 1024`. */
        const val APPWIDGET_HOST_ID = 1024
        const val REQUEST_CONFIGURE_APPWIDGET = 12
    }
}
