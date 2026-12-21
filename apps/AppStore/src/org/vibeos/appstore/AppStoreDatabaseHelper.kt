/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.appstore

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Device-Protected SQLite store for VibeAppStore:
 *  - `reach_policies`: per-package persisted reach choices (including Internet eBPF firewall
 *    deny rules that must be re-applied on `LOCKED_BOOT_COMPLETED`).
 *  - `deleted_apps`: soft-deleted user apps kept disabled with their APK + user data until
 *    the user taps `Put back` or completes 2-step `Erase`.
 *  - `store_meta`: key-value metadata (`automatic_updates`, `last_checked_ms`).
 *  - `repo_meta` (DB v2): per-repository verified index timestamps (`repo_id`, `index_timestamp`,
 *    `last_checked_ms`), preserving the v1 `index_timestamp` for `fdroid` on upgrade.
 */
class AppStoreDatabaseHelper(
    context: Context,
    dbName: String = DB_NAME,
) : SQLiteOpenHelper(
    prepareDeContext(context, dbName),
    dbName,
    null,
    DB_VERSION,
) {
    init {
        setWriteAheadLoggingEnabled(true)
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE reach_policies (
                package_name TEXT NOT NULL,
                reach_kind TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                PRIMARY KEY (package_name, reach_kind)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE deleted_apps (
                package_name TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                version_name TEXT NOT NULL,
                version_code INTEGER NOT NULL,
                apk_size_bytes INTEGER NOT NULL,
                data_size_bytes INTEGER NOT NULL,
                kept_summary TEXT NOT NULL,
                reach_encoded TEXT NOT NULL,
                deleted_at_ms INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE store_meta (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE repo_meta (
                repo_id TEXT PRIMARY KEY,
                index_timestamp INTEGER NOT NULL DEFAULT 0,
                last_checked_ms INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS repo_meta (
                    repo_id TEXT PRIMARY KEY,
                    index_timestamp INTEGER NOT NULL DEFAULT 0,
                    last_checked_ms INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            var legacyTimestamp = 0L
            db.query(
                "store_meta",
                arrayOf("value"),
                "key = ?",
                arrayOf(KEY_LEGACY_INDEX_TIMESTAMP),
                null,
                null,
                null,
            ).use { c ->
                if (c.moveToFirst()) {
                    legacyTimestamp = c.getString(0)?.toLongOrNull() ?: 0L
                }
            }
            var legacyLastChecked = 0L
            db.query(
                "store_meta",
                arrayOf("value"),
                "key = ?",
                arrayOf(KEY_LAST_CHECKED_MS),
                null,
                null,
                null,
            ).use { c ->
                if (c.moveToFirst()) {
                    legacyLastChecked = c.getString(0)?.toLongOrNull() ?: 0L
                }
            }
            if (legacyTimestamp > 0L || legacyLastChecked > 0L) {
                val cv = ContentValues().apply {
                    put("repo_id", FDroidRepoConfig.REPO_ID_FDROID)
                    put("index_timestamp", legacyTimestamp)
                    put("last_checked_ms", legacyLastChecked)
                }
                db.insertWithOnConflict("repo_meta", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.delete("store_meta", "key = ?", arrayOf(KEY_LEGACY_INDEX_TIMESTAMP))
        }
    }

    fun getAutomaticUpdatesEnabled(): Boolean =
        getMeta(KEY_AUTOMATIC_UPDATES) == "1"

    fun setAutomaticUpdatesEnabled(enabled: Boolean) {
        putMeta(KEY_AUTOMATIC_UPDATES, if (enabled) "1" else "0")
    }

    fun getLastCheckedMillis(): Long? =
        getMeta(KEY_LAST_CHECKED_MS)?.toLongOrNull()

    fun setLastCheckedMillis(millis: Long) {
        putMeta(KEY_LAST_CHECKED_MS, millis.toString())
    }

    fun getRepoIndexTimestamp(repoId: String): Long {
        readableDatabase.query(
            "repo_meta",
            arrayOf("index_timestamp"),
            "repo_id = ?",
            arrayOf(repoId),
            null,
            null,
            null,
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    fun getRepoLastCheckedMillis(repoId: String): Long? {
        readableDatabase.query(
            "repo_meta",
            arrayOf("last_checked_ms"),
            "repo_id = ?",
            arrayOf(repoId),
            null,
            null,
            null,
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0).takeIf { it > 0L } else null
        }
    }

    fun setRepoIndexTimestamp(repoId: String, timestamp: Long, checkedAtMillis: Long = 0L) {
        val lastChecked = if (checkedAtMillis > 0L) {
            checkedAtMillis
        } else {
            getRepoLastCheckedMillis(repoId) ?: 0L
        }
        val cv = ContentValues().apply {
            put("repo_id", repoId)
            put("index_timestamp", timestamp)
            put("last_checked_ms", lastChecked)
        }
        writableDatabase.insertWithOnConflict(
            "repo_meta",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun setReachPolicy(packageName: String, kind: ReachKind, enabled: Boolean) {
        val cv = ContentValues().apply {
            put("package_name", packageName)
            put("reach_kind", kind.name)
            put("enabled", if (enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict(
            "reach_policies",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getReachPolicies(packageName: String): Map<ReachKind, Boolean> {
        val out = LinkedHashMap<ReachKind, Boolean>()
        readableDatabase.query(
            "reach_policies",
            arrayOf("reach_kind", "enabled"),
            "package_name = ?",
            arrayOf(packageName),
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val kind = ReachKind.fromStoredName(c.getString(0)) ?: continue
                out[kind] = c.getInt(1) != 0
            }
        }
        return out
    }

    fun clearReachPolicies(packageName: String) {
        writableDatabase.delete("reach_policies", "package_name = ?", arrayOf(packageName))
    }

    fun removeReachPolicy(packageName: String, kind: ReachKind) {
        writableDatabase.delete(
            "reach_policies",
            "package_name = ? AND reach_kind = ?",
            arrayOf(packageName, kind.name),
        )
    }

    /** Atomically replaces all persisted reach policies for [packageName]. */
    fun replaceReachPolicies(packageName: String, policies: Map<ReachKind, Boolean>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("reach_policies", "package_name = ?", arrayOf(packageName))
            for ((kind, enabled) in policies) {
                val cv = ContentValues().apply {
                    put("package_name", packageName)
                    put("reach_kind", kind.name)
                    put("enabled", if (enabled) 1 else 0)
                }
                db.insertWithOnConflict(
                    "reach_policies",
                    null,
                    cv,
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Returns all packages that currently have Internet reach explicitly disabled. */
    fun getInternetDeniedPackages(): Set<String> {
        val out = LinkedHashSet<String>()
        readableDatabase.query(
            "reach_policies",
            arrayOf("package_name"),
            "reach_kind = ? AND enabled = 0",
            arrayOf(ReachKind.Internet.name),
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(c.getString(0))
            }
        }
        readableDatabase.query(
            "deleted_apps",
            arrayOf("package_name"),
            null,
            null,
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(c.getString(0))
            }
        }
        return out
    }

    fun saveDeletedApp(record: DeletedAppRecord) {
        val cv = ContentValues().apply {
            put("package_name", record.packageName)
            put("name", record.name)
            put("version_name", record.versionName)
            put("version_code", record.versionCode)
            put("apk_size_bytes", record.apkSizeBytes)
            put("data_size_bytes", record.dataSizeBytes)
            put("kept_summary", record.keptSummary)
            put("reach_encoded", encodeReachMap(record.reachStates))
            put("deleted_at_ms", record.deletedAtMillis)
        }
        writableDatabase.insertWithOnConflict(
            "deleted_apps",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun listDeletedApps(): List<DeletedAppRecord> {
        val out = ArrayList<DeletedAppRecord>()
        readableDatabase.query(
            "deleted_apps",
            arrayOf(
                "package_name",
                "name",
                "version_name",
                "version_code",
                "apk_size_bytes",
                "data_size_bytes",
                "kept_summary",
                "reach_encoded",
                "deleted_at_ms",
            ),
            null,
            null,
            null,
            null,
            "deleted_at_ms DESC",
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    DeletedAppRecord(
                        packageName = c.getString(0),
                        name = c.getString(1),
                        versionName = c.getString(2),
                        versionCode = c.getLong(3),
                        apkSizeBytes = c.getLong(4),
                        dataSizeBytes = c.getLong(5),
                        keptSummary = c.getString(6),
                        reachStates = decodeReachMap(c.getString(7)),
                        deletedAtMillis = c.getLong(8),
                    ),
                )
            }
        }
        return out
    }

    fun getDeletedApp(packageName: String): DeletedAppRecord? =
        listDeletedApps().firstOrNull { it.packageName == packageName }

    fun removeDeletedApp(packageName: String) {
        writableDatabase.delete("deleted_apps", "package_name = ?", arrayOf(packageName))
    }

    private fun getMeta(key: String): String? {
        readableDatabase.query(
            "store_meta",
            arrayOf("value"),
            "key = ?",
            arrayOf(key),
            null,
            null,
            null,
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun putMeta(key: String, value: String) {
        val cv = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        writableDatabase.insertWithOnConflict(
            "store_meta",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    companion object {
        const val DB_NAME = "vibe_appstore.db"
        // Legacy r36 DB name migrated once to DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DB_NAME = "rams_appstore.db"
        internal const val DB_VERSION = 2

        private fun prepareDeContext(context: Context, dbName: String): Context {
            val deContext = context.createDeviceProtectedStorageContext()
            if (dbName == DB_NAME) {
                StorageMigrations.migrateSqliteDatabase(deContext, LEGACY_DB_NAME, DB_NAME)
            }
            return deContext
        }
        private const val KEY_AUTOMATIC_UPDATES = "automatic_updates"
        private const val KEY_LAST_CHECKED_MS = "last_checked_ms"
        internal const val KEY_LEGACY_INDEX_TIMESTAMP = "index_timestamp"

        @Volatile
        private var instance: AppStoreDatabaseHelper? = null

        /** Returns the process-wide shared Device-Protected SQLite helper. */
        fun getInstance(context: Context): AppStoreDatabaseHelper =
            instance ?: synchronized(this) {
                instance ?: AppStoreDatabaseHelper(context.applicationContext).also { instance = it }
            }

        internal fun encodeReachMap(map: Map<ReachKind, Boolean>): String =
            ReachKind.entries
                .filter { it in map }
                .joinToString(",") { "${it.name}=${if (map[it] == true) 1 else 0}" }

        internal fun decodeReachMap(encoded: String): Map<ReachKind, Boolean> {
            val out = LinkedHashMap<ReachKind, Boolean>()
            if (encoded.isBlank()) return out
            for (part in encoded.split(",")) {
                val kv = part.split("=", limit = 2)
                if (kv.size != 2) continue
                val kind = ReachKind.fromStoredName(kv[0]) ?: continue
                out[kind] = kv[1] == "1"
            }
            return out
        }
    }
}
