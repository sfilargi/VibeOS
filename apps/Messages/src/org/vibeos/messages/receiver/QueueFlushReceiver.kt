/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.vibeos.messages.MessagesExecutors
import org.vibeos.messages.MessagesRepository
import org.vibeos.messages.service.PendingQueueJobService

/**
 * Recovers interrupted delete/restore operations, flushes queued offline SMS/MMS messages,
 * and re-arms [PendingQueueJobService] after reboot (or when invoked dynamically on flight-mode
 * transitions). Runs entirely off the main thread via `goAsync()`.
 */
class QueueFlushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_AIRPLANE_MODE_CHANGED) {
            val appContext = context.applicationContext
            MessagesExecutors.runReceiverAsync(this) {
                val repo = MessagesRepository(appContext)
                repo.recoverPendingOperations()
                repo.flushPendingMessages()
                repo.retryPendingMmsDownloads()
                if (repo.hasPendingWork()) {
                    PendingQueueJobService.schedule(appContext)
                }
            }
        }
    }
}
