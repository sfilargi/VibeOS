/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.listen

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.vibeos.design.StorageMigrations

/**
 * Local SQLite database for VibeListen:
 * - `podcast_feeds`: user-subscribed RSS/Atom addresses (zero directory, zero background polling).
 * - `podcast_episodes`: fetched episodes, saved playback position, unseen (`is_new`) flag, and soft-delete state.
 * - `album_prefs`: per-album `play_on` rule and soft-delete state.
 */
class ListenDatabaseHelper(
    context: Context,
    name: String? = DATABASE_NAME,
) : SQLiteOpenHelper(prepareContext(context, name), name, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_FEEDS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL UNIQUE,
                title TEXT NOT NULL,
                image_url TEXT,
                last_fetched_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_EPISODES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                feed_id INTEGER NOT NULL,
                guid TEXT NOT NULL,
                podcast_title TEXT NOT NULL,
                title TEXT NOT NULL,
                audio_url TEXT NOT NULL,
                local_path TEXT,
                published_at INTEGER NOT NULL,
                duration_sec INTEGER NOT NULL DEFAULT 0,
                position_sec INTEGER NOT NULL DEFAULT 0,
                is_new INTEGER NOT NULL DEFAULT 1,
                deleted_at INTEGER,
                UNIQUE(feed_id, guid)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_ALBUM_PREFS (
                album_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                year INTEGER,
                folder_path TEXT NOT NULL DEFAULT '',
                track_paths TEXT NOT NULL DEFAULT '',
                play_on INTEGER NOT NULL DEFAULT 1,
                deleted_at INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_episodes_published ON $TABLE_EPISODES(deleted_at, published_at DESC)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "ALTER TABLE $TABLE_ALBUM_PREFS ADD COLUMN track_paths TEXT NOT NULL DEFAULT ''",
            )
        }
    }

    companion object {
        const val DATABASE_NAME = "vibe_listen.db"
        // Legacy r36 DB name migrated once to DATABASE_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DATABASE_NAME = "rams_listen.db"
        const val DATABASE_VERSION = 2

        private fun prepareContext(context: Context, name: String?): Context {
            if (name == DATABASE_NAME) {
                StorageMigrations.migrateSqliteDatabase(context, LEGACY_DATABASE_NAME, DATABASE_NAME)
            }
            return context
        }
        const val TABLE_FEEDS = "podcast_feeds"
        const val TABLE_EPISODES = "podcast_episodes"
        const val TABLE_ALBUM_PREFS = "album_prefs"

        @Volatile
        private var sharedInstance: ListenDatabaseHelper? = null

        fun getShared(context: Context): ListenDatabaseHelper =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: ListenDatabaseHelper(context.applicationContext).also {
                    sharedInstance = it
                }
            }
    }
}
