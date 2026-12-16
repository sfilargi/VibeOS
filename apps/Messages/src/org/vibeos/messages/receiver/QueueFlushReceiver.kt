/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.vibeos.messages.MessagesRepository

/**
 * Flushes messages held as "Waiting for connection" when flight mode turns off or after boot.
 */
class QueueFlushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_AIRPLANE_MODE_CHANGED || action == Intent.ACTION_BOOT_COMPLETED) {
            MessagesRepository(context.applicationContext).flushPendingMessages()
        }
    }
}
