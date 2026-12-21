/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.clock

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Shared CPU WakeLock handed off from [AlarmTriggerReceiver] to [AlarmRingingService] so the
 * device cannot suspend between broadcast return and foreground-service start.
 */
object AlarmWakeLock {

    const val HANDOFF_TIMEOUT_MILLIS: Long = 60_000L
    const val RINGING_TIMEOUT_MILLIS: Long = AlarmRingingService.AUTO_SILENCE_MILLIS + 60_000L

    private const val TAG = "VibeClock:AlarmRinging"

    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context, timeoutMillis: Long = RINGING_TIMEOUT_MILLIS) {
        try {
            val pm = context.getSystemService(PowerManager::class.java)
            if (pm == null) {
                Log.e(TAG, "PowerManager unavailable; cannot acquire alarm WakeLock")
                return
            }
            val existing = wakeLock
            if (existing != null) {
                existing.acquire(timeoutMillis)
                return
            }
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).apply {
                setReferenceCounted(false)
                acquire(timeoutMillis)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire alarm WakeLock", e)
        }
    }

    @Synchronized
    fun release() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release alarm WakeLock", e)
        }
        wakeLock = null
    }

    @Synchronized
    fun isHeld(): Boolean = try {
        wakeLock?.isHeld == true
    } catch (e: Exception) {
        Log.w(TAG, "Failed to query alarm WakeLock held state", e)
        false
    }
}
