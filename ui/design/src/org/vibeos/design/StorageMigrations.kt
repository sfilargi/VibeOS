/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * One-time, idempotent OTA storage migration helpers used when persisted names change across
 * VibeOS releases (so user data, layouts, alarms, accounts, and channel preferences survive
 * upgrade with zero reset).
 *
 * AOSP precedents:
 * - SharedPreferences move/delete: `frameworks/base/core/java/android/app/ContextImpl.java:835`
 *   (`moveSharedPreferencesFrom` / `deleteSharedPreferences`) and
 *   `packages/apps/Launcher3/src/com/android/launcher3/LauncherPrefs.kt:423`.
 * - SQLite database + sidecar (`-journal`, `-wal`, `-shm`) move/delete:
 *   `frameworks/base/core/java/android/app/ContextImpl.java:1258` (`moveDatabaseFrom`) and
 *   `frameworks/base/core/java/android/database/sqlite/SQLiteDatabase.java:1124-1145`.
 * - NotificationChannel replacement + old ID removal:
 *   `frameworks/base/core/java/com/android/internal/notification/SystemNotificationChannels.java:257-271`
 *   and `frameworks/base/packages/SystemUI/src/com/android/systemui/util/NotificationChannels.java:155`.
 */
object StorageMigrations {

    private val SQLITE_SIDECAR_SUFFIXES = arrayOf("-journal", "-wal", "-shm")

    /**
     * One-time, idempotent migration of SharedPreferences entries from [oldName] to [newName].
     *
     * - Copies every key from [oldName] that is not already present in [newName], commits
     *   synchronously, then clears and deletes [oldName].
     * - No-op (creating neither file) when [oldName] has no stored entries.
     *
     * @return `true` if entries were copied from [oldName] into [newName].
     */
    @Suppress("UNCHECKED_CAST")
    fun migrateSharedPreferences(
        context: Context,
        oldName: String,
        newName: String,
    ): Boolean {
        if (oldName == newName) return false
        val oldPrefs = context.getSharedPreferences(oldName, Context.MODE_PRIVATE)
        val oldEntries = oldPrefs.all
        if (oldEntries.isEmpty()) {
            deletePrefsFileIfExists(context, oldName)
            return false
        }

        val newPrefs = context.getSharedPreferences(newName, Context.MODE_PRIVATE)
        val editor = newPrefs.edit()
        var copiedAny = false
        for ((key, value) in oldEntries) {
            if (newPrefs.contains(key)) continue
            when (value) {
                is String -> {
                    editor.putString(key, value)
                    copiedAny = true
                }
                is Boolean -> {
                    editor.putBoolean(key, value)
                    copiedAny = true
                }
                is Int -> {
                    editor.putInt(key, value)
                    copiedAny = true
                }
                is Long -> {
                    editor.putLong(key, value)
                    copiedAny = true
                }
                is Float -> {
                    editor.putFloat(key, value)
                    copiedAny = true
                }
                is Set<*> -> {
                    val stringSet = value.filterIsInstance<String>().toSet()
                    editor.putStringSet(key, stringSet)
                    copiedAny = true
                }
            }
        }

        if (copiedAny && !editor.commit()) {
            // Leave old preferences intact so migration retries cleanly on next start.
            return false
        }
        oldPrefs.edit().clear().commit()
        context.deleteSharedPreferences(oldName)
        return copiedAny
    }

    /**
     * One-time, idempotent migration of a SQLite database file (and its `-journal`/`-wal`/`-shm`
     * sidecars) from [oldName] to [newName]. Must be called before opening [newName].
     *
     * - If [oldName] exists and [newName] does not, moves [oldName] and sidecars to [newName].
     * - If both exist, keeps [newName] and removes [oldName] via [SQLiteDatabase.deleteDatabase].
     * - If [oldName] does not exist, performs no disk writes.
     *
     * @return `true` if [oldName] was moved to [newName].
     */
    fun migrateSqliteDatabase(
        context: Context,
        oldName: String,
        newName: String,
    ): Boolean {
        if (oldName == newName) return false
        val oldFile = context.getDatabasePath(oldName)
        if (!oldFile.exists()) return false

        val newFile = context.getDatabasePath(newName)
        if (newFile.exists()) {
            SQLiteDatabase.deleteDatabase(oldFile)
            return false
        }

        newFile.parentFile?.mkdirs()
        if (!moveFileAtomicOrCopy(oldFile, newFile)) {
            return false
        }
        for (suffix in SQLITE_SIDECAR_SUFFIXES) {
            val oldSidecar = File(oldFile.path + suffix)
            if (oldSidecar.exists()) {
                val newSidecar = File(newFile.path + suffix)
                moveFileAtomicOrCopy(oldSidecar, newSidecar)
            }
        }
        return true
    }

    /**
     * One-time, idempotent migration of a [NotificationChannel] from [oldId] to [newId].
     *
     * - When [newId] does not exist yet and [oldId] exists, copies the user's channel choices
     *   (importance, sound/audioAttributes, vibration, lights, lockscreen visibility, DND bypass,
     *   badge) into [newId].
     * - When neither exists, creates [newId] with [defaultImportance] and [configureDefault].
     * - Always deletes [oldId] afterwards when present so Settings shows only the new channel ID.
     */
    fun migrateNotificationChannel(
        nm: NotificationManager,
        oldId: String,
        newId: String,
        name: CharSequence,
        defaultImportance: Int,
        configureDefault: NotificationChannel.() -> Unit = {},
    ): NotificationChannel {
        val existingNew = nm.getNotificationChannel(newId)
        val existingOld = if (oldId != newId) nm.getNotificationChannel(oldId) else null

        if (existingNew == null) {
            val created = if (existingOld != null) {
                NotificationChannel(newId, name, existingOld.importance).apply {
                    configureDefault()
                    if (!existingOld.description.isNullOrEmpty()) {
                        description = existingOld.description
                    }
                    setSound(existingOld.sound, existingOld.audioAttributes)
                    enableVibration(existingOld.shouldVibrate())
                    existingOld.vibrationPattern?.let { vibrationPattern = it }
                    enableLights(existingOld.shouldShowLights())
                    lightColor = existingOld.lightColor
                    lockscreenVisibility = existingOld.lockscreenVisibility
                    setBypassDnd(existingOld.canBypassDnd())
                    setShowBadge(existingOld.canShowBadge())
                }
            } else {
                NotificationChannel(newId, name, defaultImportance).apply(configureDefault)
            }
            nm.createNotificationChannel(created)
        }

        if (existingOld != null) {
            nm.deleteNotificationChannel(oldId)
        }
        return nm.getNotificationChannel(newId)
            ?: NotificationChannel(newId, name, defaultImportance).apply(configureDefault)
    }

    /**
     * One-time, idempotent directory migration from [oldDir] to [newDir].
     *
     * - No-op if [oldDir] does not exist.
     * - Atomically renames [oldDir] to [newDir] when [newDir] does not exist.
     * - Merges missing children from [oldDir] into [newDir] and removes [oldDir] if [newDir]
     *   already exists.
     */
    fun migrateDirectory(oldDir: File, newDir: File): Boolean {
        if (oldDir == newDir || !oldDir.exists()) return false
        if (!newDir.exists()) {
            newDir.parentFile?.mkdirs()
            if (oldDir.renameTo(newDir)) return true
        }
        if (!newDir.exists() && !newDir.mkdirs()) return false
        mergeDirectoryContents(oldDir, newDir)
        oldDir.deleteRecursively()
        return true
    }

    private fun mergeDirectoryContents(src: File, dst: File) {
        val children = src.listFiles() ?: return
        for (child in children) {
            val target = File(dst, child.name)
            if (child.isDirectory) {
                if (!target.exists()) {
                    if (!child.renameTo(target)) {
                        target.mkdirs()
                        mergeDirectoryContents(child, target)
                    }
                } else if (target.isDirectory) {
                    mergeDirectoryContents(child, target)
                }
            } else if (!target.exists()) {
                moveFileAtomicOrCopy(child, target)
            }
        }
    }

    private fun moveFileAtomicOrCopy(src: File, dst: File): Boolean {
        if (src.renameTo(dst)) return true
        return try {
            src.copyTo(dst, overwrite = false)
            src.delete()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun deletePrefsFileIfExists(context: Context, name: String) {
        val prefsDir = File(context.dataDir, "shared_prefs")
        val prefsFile = File(prefsDir, "$name.xml")
        if (prefsFile.exists()) {
            context.deleteSharedPreferences(name)
        }
    }
}
