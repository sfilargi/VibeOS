/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Context
import android.os.PowerManager

/**
 * Shared CPU WakeLock handed off from [AlarmTriggerReceiver] to [AlarmRingingService] so the
 * device cannot suspend between broadcast return and foreground-service start.
 */
object AlarmWakeLock {

    const val HANDOFF_TIMEOUT_MILLIS: Long = 60_000L
    const val RINGING_TIMEOUT_MILLIS: Long = AlarmRingingService.AUTO_SILENCE_MILLIS + 60_000L

    private const val TAG = "RamsClock:AlarmRinging"

    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context, timeoutMillis: Long = RINGING_TIMEOUT_MILLIS) {
        try {
            val pm = context.getSystemService(PowerManager::class.java) ?: return
            val existing = wakeLock
            if (existing != null) {
                existing.acquire(timeoutMillis)
                return
            }
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).apply {
                setReferenceCounted(false)
                acquire(timeoutMillis)
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun release() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    @Synchronized
    fun isHeld(): Boolean = try {
        wakeLock?.isHeld == true
    } catch (_: Exception) {
        false
    }
}
