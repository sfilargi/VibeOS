/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import org.json.JSONArray
import org.json.JSONObject

/** One thing that was copied. Sensitive clips (passwords, codes) are shown masked and never pinned. */
data class Clip(
    val text: String,
    val time: Long,
    val sensitive: Boolean = false,
    val pinned: Boolean = false,
)

/**
 * Credential-Encrypted (CE) storage abstraction for pinned clips.
 * Implementations MUST only be invoked once the user's CE storage is unlocked.
 */
interface PinnedClipStore {
    fun loadJson(): String?
    fun saveJson(json: String)
}

/**
 * Pure-JVM core for clipboard history retention, expiry, pinning, and Direct Boot CE deferral.
 *
 * - Normal clips expire after [KEEP_MS] (1 hour), capped at [MAX_RECENT] (20).
 * - Sensitive clips (`EXTRA_IS_SENSITIVE`) expire after [SENSITIVE_MS] (1 minute) and cannot be pinned.
 * - Fresh clips are offered on the strip for [FRESH_MS] (3 minutes).
 * - During Direct Boot (`isUserUnlocked() == false`), CE [PinnedClipStore] is never accessed;
 *   pinned clips are loaded once [onUserUnlocked] is called after FBE CE unlock.
 */
class ClipboardHistoryCore(
    private val store: PinnedClipStore,
    private val isUserUnlocked: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onClearSystemPrimary: () -> Unit = {},
    private val onChanged: () -> Unit = {},
) {
    private val clips = mutableListOf<Clip>()

    var now: Long = clock()
        private set

    var pinnedLoaded: Boolean = false
        private set

    /** Newest first. */
    val items: List<Clip> get() = clips.toList()
    val pinned: List<Clip> get() = clips.filter { it.pinned }
    val recent: List<Clip> get() = clips.filter { !it.pinned }

    /** The clip worth offering on the strip: copied in the last three minutes. */
    val fresh: Clip? get() = clips.firstOrNull()?.takeIf { now - it.time < FRESH_MS }

    init {
        if (isUserUnlocked()) {
            loadPinned()
        }
    }

    /**
     * Called once the user unlocks Credential-Encrypted storage (`ACTION_USER_UNLOCKED`).
     * Idempotent: loads persisted pinned clips exactly once.
     */
    fun onUserUnlocked() {
        if (pinnedLoaded || !isUserUnlocked()) return
        loadPinned()
        onChanged()
    }

    fun record(text: String, time: Long, sensitive: Boolean) {
        if (text.isBlank()) return
        val existing = clips.indexOfFirst { it.text == text }
        if (existing >= 0) {
            val old = clips[existing]
            if (old.time >= time) return // The same copy, seen again.
            clips.removeAt(existing)
            clips.add(0, old.copy(time = time, sensitive = sensitive))
        } else {
            clips.add(0, Clip(text = text, time = time, sensitive = sensitive))
        }
        tick()
    }

    fun togglePin(clip: Clip): Boolean {
        if (clip.sensitive) return false
        if (!isUserUnlocked()) return false
        val i = clips.indexOf(clip)
        if (i < 0) return false
        clips[i] = clip.copy(
            pinned = !clip.pinned,
            time = if (clip.pinned) clock() else clip.time,
        )
        savePinned()
        onChanged()
        return true
    }

    /** Forget everything that is not pinned, including the system clipboard itself. */
    fun clearRecent() {
        val primary = clips.firstOrNull()
        clips.removeAll { !it.pinned }
        if (primary != null && !primary.pinned) {
            onClearSystemPrimary()
        }
        onChanged()
    }

    /** Advance the clock and let go of what has expired. */
    fun tick() {
        now = clock()
        clips.removeAll { !it.pinned && now - it.time > if (it.sensitive) SENSITIVE_MS else KEEP_MS }
        var kept = 0
        clips.removeAll { !it.pinned && ++kept > MAX_RECENT }
        onChanged()
    }

    private fun loadPinned() {
        pinnedLoaded = true
        val json = store.loadJson() ?: return
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val text = o.optString("text")
            if (text.isBlank()) continue
            val existingIdx = clips.indexOfFirst { it.text == text }
            if (existingIdx >= 0) {
                clips[existingIdx] = clips[existingIdx].copy(pinned = true)
            } else {
                clips.add(Clip(text = text, time = o.optLong("time"), pinned = true))
            }
        }
    }

    private fun savePinned() {
        if (!isUserUnlocked()) return
        val array = JSONArray()
        clips.filter { it.pinned }.forEach {
            array.put(JSONObject().put("text", it.text).put("time", it.time))
        }
        store.saveJson(array.toString())
    }

    companion object {
        const val KEEP_MS = 60 * 60 * 1000L
        const val SENSITIVE_MS = 60 * 1000L
        const val FRESH_MS = 3 * 60 * 1000L
        const val MAX_RECENT = 20
        const val PREFS_NAME = "clipboard"
        const val KEY_PINNED = "pinned"
    }
}
