/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import org.vibeos.messages.MessagesExecutors
import org.vibeos.messages.MessagesRepository
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Persisted [JobService] that flushes queued offline SMS/MMS messages and retries transiently
 * failed MMS downloads whenever connectivity returns (including after leaving flight mode or
 * rebooting, where static `ACTION_AIRPLANE_MODE_CHANGED` broadcasts are blocked on API 26+).
 */
class PendingQueueJobService : JobService() {

    private val cancelled = AtomicBoolean(false)

    override fun onStartJob(params: JobParameters): Boolean {
        cancelled.set(false)
        val appContext = applicationContext
        MessagesExecutors.io.execute {
            var wantsReschedule = false
            try {
                if (!cancelled.get()) {
                    val repo = MessagesRepository(appContext)
                    repo.flushPendingMessages()
                    if (!cancelled.get()) {
                        repo.retryPendingMmsDownloads()
                    }
                    wantsReschedule = repo.hasPendingWork()
                }
            } catch (_: Exception) {
                wantsReschedule = true
            } finally {
                if (!cancelled.get()) {
                    jobFinished(params, wantsReschedule)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        cancelled.set(true)
        return true
    }

    companion object {
        const val JOB_ID_FLUSH_QUEUE = 4801
        private const val INITIAL_BACKOFF_MILLIS = 30_000L

        fun schedule(context: Context, minLatencyMillis: Long = 0L) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            val builder = JobInfo.Builder(
                JOB_ID_FLUSH_QUEUE,
                ComponentName(context.applicationContext, PendingQueueJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setBackoffCriteria(INITIAL_BACKOFF_MILLIS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            if (minLatencyMillis > 0L) {
                builder.setMinimumLatency(minLatencyMillis)
            }
            runCatching { js.schedule(builder.build()) }
        }

        fun cancel(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            runCatching { js.cancel(JOB_ID_FLUSH_QUEUE) }
        }
    }
}
