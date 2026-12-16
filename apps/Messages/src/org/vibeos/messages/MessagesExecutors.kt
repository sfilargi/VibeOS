/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.BroadcastReceiver
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Serialized background executor for RamsMessages receivers, [RespondViaMessageService],
 * and [PendingQueueJobService] so no ContentProvider, SQLite, or disk I/O runs on the main thread.
 */
object MessagesExecutors {

    private val defaultExecutor: Executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RamsMessages-IO").apply { isDaemon = true }
    }

    /** Optional override for deterministic host/Robolectric tests. */
    @Volatile
    var executorOverride: Executor? = null

    val io: Executor
        get() = executorOverride ?: defaultExecutor

    /**
     * Executes [block] off the main thread for a [BroadcastReceiver], holding [BroadcastReceiver.goAsync]
     * until [block] completes.
     */
    fun runReceiverAsync(receiver: BroadcastReceiver, block: () -> Unit) {
        val pending = receiver.goAsync()
        io.execute {
            try {
                block()
            } finally {
                pending?.finish()
            }
        }
    }
}
