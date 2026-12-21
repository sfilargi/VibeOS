/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.messages

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.provider.BlockedNumberContract
import android.util.Log

/**
 * Snapshot of persisted Messages preferences, per-thread states (archive, pin, mute),
 * and system blocked numbers.
 */
data class MessagesPreferencesState(
    val archivedTimestamps: Map<Long, Long> = emptyMap(),
    val pinnedThreadIds: Set<Long> = emptySet(),
    val mutedThreadIds: Set<Long> = emptySet(),
    val showNotifications: Boolean = true,
    val showOnLockScreen: Boolean = true,
    val popOnScreen: Boolean = true,
    val bubblesEnabled: Boolean = false,
    val vibrateEnabled: Boolean = true,
    val outgoingSounds: Boolean = true,
    val spamProtection: Boolean = true,
    val blockedNumbers: List<String> = emptyList(),
    val canBlockNumbers: Boolean = false,
)

/**
 * Persists real local preferences (archived/pinned/muted threads, notification and sound toggles)
 * in private `SharedPreferences` and delegates blocked numbers to AOSP `BlockedNumberContract`
 * (available to the active `ROLE_SMS` default SMS app).
 */
class MessagesPrefs(private val context: Context) {

    private val prefs: SharedPreferences = run {
        val appCtx = context.applicationContext
        org.vibeos.design.StorageMigrations.migrateSharedPreferences(
            appCtx,
            LEGACY_PREFS_NAME,
            PREFS_NAME,
        )
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadState(): MessagesPreferencesState {
        val archived = loadArchivedMap()
        val pinned = loadLongSet(KEY_PINNED)
        val muted = loadLongSet(KEY_MUTED)
        val canBlock = canUseBlockedNumberProvider()
        val blocked = if (canBlock) loadBlockedNumbersFromProvider() else emptyList()
        return MessagesPreferencesState(
            archivedTimestamps = archived,
            pinnedThreadIds = pinned,
            mutedThreadIds = muted,
            showNotifications = prefs.getBoolean(KEY_SHOW_NOTIFICATIONS, true),
            showOnLockScreen = prefs.getBoolean(KEY_LOCK_SCREEN, true),
            popOnScreen = prefs.getBoolean(KEY_POP_ON_SCREEN, true),
            bubblesEnabled = prefs.getBoolean(KEY_BUBBLES, false),
            vibrateEnabled = prefs.getBoolean(KEY_VIBRATE, true),
            outgoingSounds = prefs.getBoolean(KEY_OUTGOING_SOUNDS, true),
            spamProtection = prefs.getBoolean(KEY_SPAM_PROTECTION, true),
            blockedNumbers = blocked,
            canBlockNumbers = canBlock,
        )
    }

    fun isThreadArchived(threadId: Long, lastMessageMillis: Long): Boolean {
        val archivedAt = loadArchivedMap()[threadId] ?: return false
        if (lastMessageMillis > archivedAt) {
            unarchiveThread(threadId)
            return false
        }
        return true
    }

    fun archiveThread(threadId: Long, archivedAtMillis: Long) {
        val map = loadArchivedMap().toMutableMap()
        map[threadId] = archivedAtMillis
        saveArchivedMap(map)
    }

    fun unarchiveThread(threadId: Long) {
        val map = loadArchivedMap().toMutableMap()
        if (map.remove(threadId) != null) {
            saveArchivedMap(map)
        }
    }

    fun setPinned(threadId: Long, pinned: Boolean) {
        val set = loadLongSet(KEY_PINNED).toMutableSet()
        if (pinned) set.add(threadId) else set.remove(threadId)
        saveLongSet(KEY_PINNED, set)
    }

    fun setMuted(threadId: Long, muted: Boolean) {
        val set = loadLongSet(KEY_MUTED).toMutableSet()
        if (muted) set.add(threadId) else set.remove(threadId)
        saveLongSet(KEY_MUTED, set)
    }

    fun shouldNotifyThread(threadId: Long): Boolean {
        if (!prefs.getBoolean(KEY_SHOW_NOTIFICATIONS, true)) return false
        return threadId !in loadLongSet(KEY_MUTED)
    }

    fun setShowNotifications(enabled: Boolean) = prefs.edit().putBoolean(KEY_SHOW_NOTIFICATIONS, enabled).apply()
    fun setShowOnLockScreen(enabled: Boolean) = prefs.edit().putBoolean(KEY_LOCK_SCREEN, enabled).apply()
    fun setPopOnScreen(enabled: Boolean) = prefs.edit().putBoolean(KEY_POP_ON_SCREEN, enabled).apply()
    fun setBubblesEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_BUBBLES, enabled).apply()
    fun setVibrateEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_VIBRATE, enabled).apply()
    fun setOutgoingSounds(enabled: Boolean) = prefs.edit().putBoolean(KEY_OUTGOING_SOUNDS, enabled).apply()
    fun setSpamProtection(enabled: Boolean) = prefs.edit().putBoolean(KEY_SPAM_PROTECTION, enabled).apply()

    fun canUseBlockedNumberProvider(): Boolean = try {
        BlockedNumberContract.canCurrentUserBlockNumbers(context)
    } catch (e: Throwable) {
        Log.w(TAG, "BlockedNumberContract unavailable", e)
        false
    }

    fun loadBlockedNumbersFromProvider(): List<String> {
        val out = mutableListOf<String>()
        try {
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null,
                null,
                "${BlockedNumberContract.BlockedNumbers.COLUMN_ID} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val number = cursor.getString(0)?.trim().orEmpty()
                    if (number.isNotEmpty()) out += number
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to query BlockedNumberContract", e)
        }
        return out
    }

    fun blockNumber(number: String): Boolean {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, trimmed)
            }
            context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to block number $trimmed", e)
            false
        }
    }

    fun unblockNumber(number: String): Boolean {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return false
        return try {
            BlockedNumberContract.unblock(context, trimmed) > 0
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to unblock number $trimmed", e)
            false
        }
    }

    private fun loadArchivedMap(): Map<Long, Long> {
        val raw = prefs.getStringSet(KEY_ARCHIVED, emptySet()).orEmpty()
        val out = LinkedHashMap<Long, Long>(raw.size)
        for (entry in raw) {
            val parts = entry.split(':')
            if (parts.size == 2) {
                val id = parts[0].toLongOrNull()
                val ts = parts[1].toLongOrNull()
                if (id != null && ts != null) out[id] = ts
            }
        }
        return out
    }

    private fun saveArchivedMap(map: Map<Long, Long>) {
        val encoded = map.entries.map { "${it.key}:${it.value}" }.toSet()
        prefs.edit().putStringSet(KEY_ARCHIVED, encoded).apply()
    }

    private fun loadLongSet(key: String): Set<Long> =
        prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    private fun saveLongSet(key: String, values: Set<Long>) {
        prefs.edit().putStringSet(key, values.map { it.toString() }.toSet()).apply()
    }

    companion object {
        private const val TAG = "VibeMessagesPrefs"
        const val PREFS_NAME = "vibe_messages_prefs"
        // Legacy r36 SharedPreferences name migrated once to PREFS_NAME on first read.
        const val LEGACY_PREFS_NAME = "rams_messages_prefs"
        private const val KEY_ARCHIVED = "archived_threads"
        private const val KEY_PINNED = "pinned_threads"
        private const val KEY_MUTED = "muted_threads"
        private const val KEY_SHOW_NOTIFICATIONS = "show_notifications"
        private const val KEY_LOCK_SCREEN = "show_on_lock_screen"
        private const val KEY_POP_ON_SCREEN = "pop_on_screen"
        private const val KEY_BUBBLES = "bubbles_enabled"
        private const val KEY_VIBRATE = "vibrate_enabled"
        private const val KEY_OUTGOING_SOUNDS = "outgoing_sounds"
        private const val KEY_SPAM_PROTECTION = "spam_protection"
    }
}
