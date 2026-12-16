/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import org.vibeos.people.lib.R
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Type of vCard background transfer job. */
enum class VCardTransferKind {
    IMPORT,
    EXPORT,
}

/** Live UI-observable status for the active or most recent vCard import/export job. */
sealed interface VCardTransferState {
    data object Idle : VCardTransferState

    data class Running(
        val jobId: Int,
        val kind: VCardTransferKind,
        val displayName: String,
        val processed: Int,
        val total: Int,
    ) : VCardTransferState

    data class Finished(
        val jobId: Int,
        val kind: VCardTransferKind,
        val count: Int,
        val failedCount: Int,
        val cancelled: Boolean,
        val errorMessage: String? = null,
    ) : VCardTransferState
}

/** In-process state hub connecting [VCardTransferService] to [PeopleActivity] and [VCardImportActivity]. */
object VCardTransferHub {
    private val _state = MutableStateFlow<VCardTransferState>(VCardTransferState.Idle)
    val state: StateFlow<VCardTransferState> = _state.asStateFlow()

    internal fun update(newState: VCardTransferState) {
        _state.value = newState
    }

    fun clearFinished() {
        if (_state.value is VCardTransferState.Finished) {
            _state.value = VCardTransferState.Idle
        }
    }
}

/**
 * Foreground-capable background worker service for streaming `.vcf` imports and exports.
 *
 * Runs jobs sequentially on a single background thread so large files (thousands of contacts with
 * embedded photos) never block the main thread or exhaust RAM, posts a cancellable progress
 * notification, and posts a completion notification (`"Imported N contacts"` / `"Exported N contacts"`).
 */
class VCardTransferService : Service() {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RamsPeopleVCardWorker")
    }
    private val activeJobs = ConcurrentHashMap<Int, AtomicBoolean>()
    private val runningCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            maybeStop(startId)
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_CANCEL -> {
                val jobId = intent.getIntExtra(EXTRA_JOB_ID, -1)
                if (jobId >= 0) {
                    activeJobs[jobId]?.set(true)
                } else {
                    activeJobs.values.forEach { it.set(true) }
                }
                if (runningCount.get() == 0) {
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }

            ACTION_IMPORT -> {
                val uri = intent.data ?: intent.clipData?.getItemAt(0)?.uri
                val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty().ifBlank { "contacts.vcf" }
                val totalHint = intent.getIntExtra(EXTRA_TOTAL_COUNT, 0).coerceAtLeast(0)
                val jobId = intent.getIntExtra(EXTRA_JOB_ID, nextJobId.incrementAndGet())
                if (uri == null) {
                    maybeStop(startId)
                    return START_NOT_STICKY
                }
                val cancelFlag = AtomicBoolean(false)
                activeJobs[jobId] = cancelFlag
                runningCount.incrementAndGet()

                val progressNote = buildProgressNotification(
                    jobId = jobId,
                    kind = VCardTransferKind.IMPORT,
                    title = "Importing $displayName",
                    detail = VCardAppleMapper.formatProgressDetail(0, totalHint, "Importing"),
                    current = 0,
                    total = totalHint,
                )
                promoteForegroundSafely(PROGRESS_NOTIFICATION_ID, progressNote)
                VCardTransferHub.update(
                    VCardTransferState.Running(
                        jobId = jobId,
                        kind = VCardTransferKind.IMPORT,
                        displayName = displayName,
                        processed = 0,
                        total = totalHint,
                    ),
                )

                executor.execute {
                    try {
                        runImportJob(jobId, uri, displayName, totalHint, cancelFlag)
                    } finally {
                        activeJobs.remove(jobId)
                        if (runningCount.decrementAndGet() == 0) {
                            stopForegroundSafely()
                            stopSelf(startId)
                        }
                    }
                }
            }

            ACTION_EXPORT -> {
                val uri = intent.data ?: intent.clipData?.getItemAt(0)?.uri
                val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty().ifBlank { "contacts.vcf" }
                val jobId = intent.getIntExtra(EXTRA_JOB_ID, nextJobId.incrementAndGet())
                if (uri == null) {
                    maybeStop(startId)
                    return START_NOT_STICKY
                }
                val cancelFlag = AtomicBoolean(false)
                activeJobs[jobId] = cancelFlag
                runningCount.incrementAndGet()

                val progressNote = buildProgressNotification(
                    jobId = jobId,
                    kind = VCardTransferKind.EXPORT,
                    title = "Exporting $displayName",
                    detail = "Preparing contacts",
                    current = 0,
                    total = 0,
                )
                promoteForegroundSafely(PROGRESS_NOTIFICATION_ID, progressNote)
                VCardTransferHub.update(
                    VCardTransferState.Running(
                        jobId = jobId,
                        kind = VCardTransferKind.EXPORT,
                        displayName = displayName,
                        processed = 0,
                        total = 0,
                    ),
                )

                executor.execute {
                    try {
                        runExportJob(jobId, uri, displayName, cancelFlag)
                    } finally {
                        activeJobs.remove(jobId)
                        if (runningCount.decrementAndGet() == 0) {
                            stopForegroundSafely()
                            stopSelf(startId)
                        }
                    }
                }
            }

            else -> maybeStop(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeJobs.values.forEach { it.set(true) }
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun runImportJob(
        jobId: Int,
        uri: Uri,
        displayName: String,
        totalHint: Int,
        cancelFlag: AtomicBoolean,
    ) {
        val nm = getSystemService(NotificationManager::class.java)
        var lastNotifyMs = 0L

        val result = try {
            contentResolver.openInputStream(uri)?.use { stream ->
                VCardEngine.importStream(
                    resolver = contentResolver,
                    input = stream,
                    totalHint = totalHint,
                    isCancelled = { cancelFlag.get() },
                    onProgress = { processed, _, total ->
                        val now = System.currentTimeMillis()
                        if (processed == 1 || processed == total || now - lastNotifyMs >= 350L) {
                            lastNotifyMs = now
                            val detail = VCardAppleMapper.formatProgressDetail(processed, total, "Importing")
                            VCardTransferHub.update(
                                VCardTransferState.Running(
                                    jobId = jobId,
                                    kind = VCardTransferKind.IMPORT,
                                    displayName = displayName,
                                    processed = processed,
                                    total = total,
                                ),
                            )
                            val note = buildProgressNotification(
                                jobId = jobId,
                                kind = VCardTransferKind.IMPORT,
                                title = "Importing $displayName",
                                detail = detail,
                                current = processed,
                                total = total,
                            )
                            notifySafely(nm, PROGRESS_NOTIFICATION_ID, note)
                        }
                    },
                )
            } ?: VCardImportResult(
                importedCount = 0,
                failedCount = 0,
                cancelled = false,
                errorMessage = "Could not open $displayName.",
            )
        } catch (e: Exception) {
            Log.e(TAG, "Import failed for $uri", e)
            VCardImportResult(
                importedCount = 0,
                failedCount = 0,
                cancelled = cancelFlag.get(),
                errorMessage = e.message ?: "Could not read $displayName.",
            )
        }

        VCardTransferHub.update(
            VCardTransferState.Finished(
                jobId = jobId,
                kind = VCardTransferKind.IMPORT,
                count = result.importedCount,
                failedCount = result.failedCount,
                cancelled = result.cancelled,
                errorMessage = result.errorMessage,
            ),
        )

        val (title, detail) = when {
            result.cancelled -> {
                val importedText = if (result.importedCount > 0) {
                    "${VCardAppleMapper.formatImportedNotification(result.importedCount)} before cancelling."
                } else {
                    "No contacts were imported."
                }
                "Import cancelled" to importedText
            }

            result.errorMessage != null && result.importedCount == 0 -> {
                "Import failed" to result.errorMessage
            }

            else -> {
                val baseTitle = VCardAppleMapper.formatImportedNotification(result.importedCount)
                val baseDetail = if (result.failedCount > 0) {
                    "$displayName (${result.failedCount} skipped)"
                } else {
                    displayName
                }
                baseTitle to baseDetail
            }
        }
        notifySafely(nm, RESULT_NOTIFICATION_BASE + (jobId % 1000), buildResultNotification(title, detail))
    }

    private fun runExportJob(
        jobId: Int,
        uri: Uri,
        displayName: String,
        cancelFlag: AtomicBoolean,
    ) {
        val nm = getSystemService(NotificationManager::class.java)
        var lastNotifyMs = 0L

        val result = try {
            val outStream = try {
                contentResolver.openOutputStream(uri, "wt")
            } catch (_: IllegalArgumentException) {
                contentResolver.openOutputStream(uri, "w")
            }
            outStream?.use { stream ->
                VCardEngine.exportAllToStream(
                    context = this,
                    output = stream,
                    isCancelled = { cancelFlag.get() },
                    onProgress = { exported, total ->
                        val now = System.currentTimeMillis()
                        if (exported == 1 || exported == total || now - lastNotifyMs >= 350L) {
                            lastNotifyMs = now
                            val detail = VCardAppleMapper.formatProgressDetail(exported, total, "Exporting")
                            VCardTransferHub.update(
                                VCardTransferState.Running(
                                    jobId = jobId,
                                    kind = VCardTransferKind.EXPORT,
                                    displayName = displayName,
                                    processed = exported,
                                    total = total,
                                ),
                            )
                            val note = buildProgressNotification(
                                jobId = jobId,
                                kind = VCardTransferKind.EXPORT,
                                title = "Exporting $displayName",
                                detail = detail,
                                current = exported,
                                total = total,
                            )
                            notifySafely(nm, PROGRESS_NOTIFICATION_ID, note)
                        }
                    },
                )
            } ?: VCardExportResult(
                exportedCount = 0,
                totalCount = 0,
                cancelled = false,
                errorMessage = "Could not open $displayName for writing.",
            )
        } catch (e: Exception) {
            Log.e(TAG, "Export failed for $uri", e)
            VCardExportResult(
                exportedCount = 0,
                totalCount = 0,
                cancelled = cancelFlag.get(),
                errorMessage = e.message ?: "Could not write $displayName.",
            )
        }

        VCardTransferHub.update(
            VCardTransferState.Finished(
                jobId = jobId,
                kind = VCardTransferKind.EXPORT,
                count = result.exportedCount,
                failedCount = 0,
                cancelled = result.cancelled,
                errorMessage = result.errorMessage,
            ),
        )

        val (title, detail) = when {
            result.cancelled -> "Export cancelled" to displayName
            result.errorMessage != null && result.exportedCount == 0 -> "Export failed" to result.errorMessage
            else -> VCardAppleMapper.formatExportedNotification(result.exportedCount) to displayName
        }
        notifySafely(nm, RESULT_NOTIFICATION_BASE + (jobId % 1000), buildResultNotification(title, detail))
    }

    private fun buildProgressNotification(
        jobId: Int,
        kind: VCardTransferKind,
        title: String,
        detail: String,
        current: Int,
        total: Int,
    ): Notification {
        val cancelIntent = Intent(this, VCardTransferService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_JOB_ID, jobId)
        }
        val cancelPending = PendingIntent.getService(
            this,
            jobId,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPeopleIntent = Intent(this, PeopleActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openPeopleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val indeterminate = total <= 0
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_people_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(if (indeterminate) 0 else total, if (indeterminate) 0 else current, indeterminate)
            .setContentIntent(openPending)
            .addAction(0, "Cancel", cancelPending)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setSubText(if (kind == VCardTransferKind.IMPORT) "People" else "People")
            .build()
    }

    private fun buildResultNotification(title: String, detail: String): Notification {
        val openPeopleIntent = Intent(this, PeopleActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openPeopleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_people_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
    }

    private fun promoteForegroundSafely(id: Int, notification: Notification) {
        try {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: Exception) {
            Log.w(TAG, "startForeground unavailable, posting standard notification", e)
            val nm = getSystemService(NotificationManager::class.java)
            notifySafely(nm, id, notification)
        }
    }

    private fun stopForegroundSafely() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        val nm = getSystemService(NotificationManager::class.java)
        runCatching { nm?.cancel(PROGRESS_NOTIFICATION_ID) }
    }

    private fun notifySafely(nm: NotificationManager?, id: Int, notification: Notification) {
        if (nm == null) return
        runCatching { nm.notify(id, notification) }
            .onFailure { Log.w(TAG, "Failed posting notification $id", it) }
    }

    private fun maybeStop(startId: Int) {
        if (runningCount.get() == 0) {
            stopSelf(startId)
        }
    }

    companion object {
        private const val TAG = "RamsPeopleVCardService"
        private const val ACTION_IMPORT = "org.vibeos.people.action.IMPORT_VCARD"
        private const val ACTION_EXPORT = "org.vibeos.people.action.EXPORT_VCARD"
        private const val ACTION_CANCEL = "org.vibeos.people.action.CANCEL_VCARD"

        private const val EXTRA_DISPLAY_NAME = "display_name"
        private const val EXTRA_TOTAL_COUNT = "total_count"
        private const val EXTRA_JOB_ID = "job_id"

        internal const val CHANNEL_PROGRESS = "vcard_transfer_progress"
        internal const val CHANNEL_RESULT = "vcard_transfer_result"
        private const val PROGRESS_NOTIFICATION_ID = 4101
        private const val RESULT_NOTIFICATION_BASE = 4200

        private val nextJobId = AtomicInteger(1)

        fun ensureNotificationChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    "Import and export progress",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RESULT,
                    "Import and export results",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        fun startImport(
            context: Context,
            uri: Uri,
            displayName: String,
            totalCount: Int,
        ): Int {
            val jobId = nextJobId.incrementAndGet()
            val intent = Intent(context, VCardTransferService::class.java).apply {
                action = ACTION_IMPORT
                data = uri
                clipData = ClipData.newRawUri(displayName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(EXTRA_DISPLAY_NAME, displayName)
                putExtra(EXTRA_TOTAL_COUNT, totalCount)
                putExtra(EXTRA_JOB_ID, jobId)
            }
            startServiceSafely(context, intent)
            return jobId
        }

        fun startExport(
            context: Context,
            uri: Uri,
            displayName: String,
        ): Int {
            val jobId = nextJobId.incrementAndGet()
            val intent = Intent(context, VCardTransferService::class.java).apply {
                action = ACTION_EXPORT
                data = uri
                clipData = ClipData.newRawUri(displayName, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(EXTRA_DISPLAY_NAME, displayName)
                putExtra(EXTRA_JOB_ID, jobId)
            }
            startServiceSafely(context, intent)
            return jobId
        }

        fun cancelJob(context: Context, jobId: Int) {
            val intent = Intent(context, VCardTransferService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            runCatching { context.startService(intent) }
        }

        private fun startServiceSafely(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                runCatching { context.startService(intent) }
            }
        }
    }
}
