/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.UserManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue

/**
 * Android clipboard history manager shared within the IME process.
 *
 * Safe under Direct Boot: CE [SharedPreferences] is never opened while `!UserManager.isUserUnlocked`.
 * When started before FBE unlock, it registers for [Intent.ACTION_USER_UNLOCKED] and loads pinned
 * clips as soon as CE storage becomes available.
 */
@Stable
class ClipboardHistory private constructor(private val context: Context) {

    private val manager: ClipboardManager? = context.getSystemService(ClipboardManager::class.java)
    private val userManager: UserManager? = context.getSystemService(UserManager::class.java)

    // Lazily opened ONLY after UserManager.isUserUnlocked == true so Direct Boot never crashes.
    private var cePrefs: SharedPreferences? = null

    private val clips = mutableStateListOf<Clip>()

    /** The clock the history is judged by; advanced by [tick] so expiry shows on screen. */
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set

    private val core: ClipboardHistoryCore

    private var unlockReceiver: BroadcastReceiver? = null
    private var enabled: Boolean = false
    private var listening: Boolean = false
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { capture() }

    /** Newest first. */
    val items: List<Clip> get() = clips
    val pinned: List<Clip> get() = clips.filter { it.pinned }
    val recent: List<Clip> get() = clips.filter { !it.pinned }

    /**
     * The clip worth offering on the strip: copied within [SENSITIVE_MS] (1 min) for sensitive
     * clips or [FRESH_MS] (3 min) for normal clips, checked against live wall-clock time so
     * expired sensitive clips are never surfaced even before the next [tick].
     */
    val fresh: Clip?
        get() {
            val current = maxOf(now, System.currentTimeMillis())
            return clips.firstOrNull()?.takeIf { clip ->
                val limit = if (clip.sensitive) SENSITIVE_MS else FRESH_MS
                current - clip.time < limit
            }
        }

    init {
        core = ClipboardHistoryCore(
            store = object : PinnedClipStore {
                override fun loadJson(): String? = ceSharedPrefs()?.getString(ClipboardHistoryCore.KEY_PINNED, null)
                override fun saveJson(json: String) {
                    ceSharedPrefs()?.edit()?.putString(ClipboardHistoryCore.KEY_PINNED, json)?.apply()
                }
            },
            isUserUnlocked = { isCeUnlocked() },
            onClearSystemPrimary = {
                try {
                    manager?.clearPrimaryClip()
                } catch (_: SecurityException) {
                }
            },
            onChanged = { syncState() },
        )
        syncState()

        if (!isCeUnlocked()) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_USER_UNLOCKED) {
                        onUserUnlocked()
                    }
                }
            }
            unlockReceiver = receiver
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                Context.RECEIVER_NOT_EXPORTED,
            )
            // Re-check in case unlock raced with registerReceiver.
            if (isCeUnlocked()) {
                onUserUnlocked()
            }
        }

        setEnabled(KeyboardSettings.get(context).clipboardHistoryEnabled)
    }

    /**
     * Enables or disables clipboard history capture. When disabled, unregisters the system
     * primary-clip listener and drops unpinned clips from RAM.
     */
    fun setEnabled(enable: Boolean) {
        if (enabled == enable) return
        enabled = enable
        if (enable) {
            if (!listening) {
                manager?.addPrimaryClipChangedListener(clipListener)
                listening = true
            }
            capture()
        } else {
            if (listening) {
                manager?.removePrimaryClipChangedListener(clipListener)
                listening = false
            }
            core.clearRamRecent()
        }
    }

    private fun isCeUnlocked(): Boolean = userManager?.isUserUnlocked ?: true

    private fun ceSharedPrefs(): SharedPreferences? {
        if (!isCeUnlocked()) return null
        return cePrefs ?: context.getSharedPreferences(
            ClipboardHistoryCore.PREFS_NAME,
            Context.MODE_PRIVATE,
        ).also { cePrefs = it }
    }

    fun onUserUnlocked() {
        unlockReceiver?.let { receiver ->
            unlockReceiver = null
            runCatching { context.unregisterReceiver(receiver) }
        }
        core.onUserUnlocked()
    }

    /**
     * Read explicit text from the system clipboard without URI/ContentProvider I/O, and remember
     * it when clipboard history is enabled and within [MAX_CLIP_CHARS].
     */
    fun capture() {
        if (!enabled) return
        val clip = try {
            manager?.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).text?.toString()
        if (text.isNullOrBlank() || text.length > MAX_CLIP_CHARS) return
        val sensitive =
            clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        val time = clip.description.timestamp.takeIf { it > 0 } ?: System.currentTimeMillis()
        core.record(text = text, time = time, sensitive = sensitive)
    }

    fun togglePin(clip: Clip) {
        core.togglePin(clip)
    }

    fun clearRecent() {
        core.clearRecent()
    }

    fun tick() {
        core.tick()
    }

    /** Earliest epoch-ms timestamp when an unpinned clip expires from strip or list, or null. */
    fun nextExpiryAtMs(): Long? = core.nextExpiryAtMs()

    private fun syncState() {
        now = core.now
        val updated = core.items
        if (clips.size != updated.size || clips != updated) {
            clips.clear()
            clips.addAll(updated)
        }
    }

    companion object {
        const val KEEP_MS = ClipboardHistoryCore.KEEP_MS
        const val SENSITIVE_MS = ClipboardHistoryCore.SENSITIVE_MS
        const val FRESH_MS = ClipboardHistoryCore.FRESH_MS
        const val MAX_CLIP_CHARS = ClipboardHistoryCore.MAX_CLIP_CHARS

        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: ClipboardHistory? = null

        /** Call on the main thread. */
        fun get(context: Context): ClipboardHistory =
            instance ?: ClipboardHistory(context.applicationContext).also { instance = it }
    }
}
