/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Schedules and executes optional nightly Wi-Fi updates ONLY when the user has switched
 * `Automatic updates` ON. Updates asking for any new reach category always wait in `Updates`.
 */
class NightlyUpdateJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val db = AppStoreDatabaseHelper(applicationContext)
        if (!db.getAutomaticUpdatesEnabled()) {
            jobFinished(params, false)
            return false
        }
        runningJob = scope.launch {
            try {
                val repo = AppStoreRepository.createDefault(applicationContext)
                repo.runAutomaticUpdates()
            } catch (t: Throwable) {
                Log.w(TAG, "Nightly update check failed", t)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        runningJob?.cancel()
        runningJob = null
        return true
    }

    companion object {
        private const val TAG = "RamsAppStoreNightly"
        const val JOB_ID = 6201

        fun syncSchedule(context: Context, enabled: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!enabled) {
                scheduler.cancel(JOB_ID)
                return
            }
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, NightlyUpdateJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setPeriodic(TimeUnit.HOURS.toMillis(24))
                .setPersisted(true)
                .build()
            scheduler.schedule(info)
        }
    }
}

/**
 * Direct-Boot-aware boot and package-change receiver that re-applies persisted eBPF
 * `FIREWALL_CHAIN_OEM_DENY_1` rules after reboot and keeps nightly schedule aligned with
 * the user's `Automatic updates` toggle.
 */
class AppStoreBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val db = AppStoreDatabaseHelper(context)
        val reach = SystemReachController(context, db)
        when (action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED -> {
                reach.reapplyNetworkFirewall()
                if (action == Intent.ACTION_BOOT_COMPLETED) {
                    NightlyUpdateJobService.syncSchedule(context, db.getAutomaticUpdatesEnabled())
                }
            }
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REPLACED -> {
                val pkg = intent.data?.schemeSpecificPart ?: return
                val policies = db.getReachPolicies(pkg)
                if (policies.isNotEmpty()) {
                    reach.applyAllReach(pkg, policies)
                }
            }
        }
    }
}
