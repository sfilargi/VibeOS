/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher.workspace

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.BaseColumns
import org.vibeos.design.StorageMigrations

/**
 * Direct-Boot-safe SQLite database storing the user's free-placement home screen items in a
 * `favorites` table modeled directly on AOSP Launcher3's `LauncherSettings.Favorites` schema
 * (`packages/apps/Launcher3/src/com/android/launcher3/LauncherSettings.java:63-360`).
 */
class WorkspaceDatabase(
    context: Context,
    databaseName: String? = DATABASE_NAME,
) : SQLiteOpenHelper(
    prepareDeContext(context, databaseName),
    databaseName,
    null,
    DATABASE_VERSION,
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_FAVORITES (
                ${BaseColumns._ID} INTEGER PRIMARY KEY,
                $COL_TITLE TEXT,
                $COL_INTENT TEXT,
                $COL_CONTAINER INTEGER NOT NULL,
                $COL_SCREEN INTEGER NOT NULL,
                $COL_CELLX INTEGER NOT NULL,
                $COL_CELLY INTEGER NOT NULL,
                $COL_SPANX INTEGER NOT NULL DEFAULT 1,
                $COL_SPANY INTEGER NOT NULL DEFAULT 1,
                $COL_ITEM_TYPE INTEGER NOT NULL,
                $COL_APPWIDGET_ID INTEGER NOT NULL DEFAULT -1,
                $COL_APPWIDGET_PROVIDER TEXT,
                $COL_PROFILE_ID INTEGER NOT NULL DEFAULT 0,
                $COL_RANK INTEGER NOT NULL DEFAULT 0,
                $COL_MIN_SPANX INTEGER NOT NULL DEFAULT 1,
                $COL_MIN_SPANY INTEGER NOT NULL DEFAULT 1,
                $COL_MAX_SPANX INTEGER NOT NULL DEFAULT ${WorkspaceConstants.DEFAULT_COLUMNS},
                $COL_MAX_SPANY INTEGER NOT NULL DEFAULT ${WorkspaceConstants.DEFAULT_ROWS},
                $COL_INTENT_ACTION TEXT,
                $COL_MODIFIED INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_META (
                $COL_META_KEY TEXT PRIMARY KEY,
                $COL_META_VALUE TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the initial schema.
    }

    /** True once first-run default seeding has been written so user-cleared homes stay empty. */
    fun isSeeded(): Boolean {
        val db = readableDatabase
        db.query(
            TABLE_META,
            arrayOf(COL_META_VALUE),
            "$COL_META_KEY = ?",
            arrayOf(META_SEEDED),
            null,
            null,
            null,
        ).use { cursor ->
            return cursor.moveToFirst() && cursor.getString(0) == "1"
        }
    }

    /** Reads the full [WorkspaceState] (desktop pages, fixed dock, and folders with ordered children). */
    fun loadWorkspace(): WorkspaceState {
        val db = readableDatabase
        val topLevel = mutableListOf<WorkspaceItem>()
        val folders = LinkedHashMap<Long, WorkspaceItem.Folder>()
        val folderChildren = LinkedHashMap<Long, MutableList<WorkspaceItem.App>>()
        var maxId = 0L

        db.query(
            TABLE_FAVORITES,
            arrayOf(
                BaseColumns._ID,
                COL_TITLE,
                COL_INTENT,
                COL_CONTAINER,
                COL_SCREEN,
                COL_CELLX,
                COL_CELLY,
                COL_SPANX,
                COL_SPANY,
                COL_ITEM_TYPE,
                COL_APPWIDGET_ID,
                COL_APPWIDGET_PROVIDER,
                COL_PROFILE_ID,
                COL_RANK,
                COL_MIN_SPANX,
                COL_MIN_SPANY,
                COL_MAX_SPANX,
                COL_MAX_SPANY,
                COL_INTENT_ACTION,
            ),
            null,
            null,
            null,
            null,
            "$COL_CONTAINER ASC, $COL_SCREEN ASC, $COL_RANK ASC, ${BaseColumns._ID} ASC",
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                if (id > maxId) maxId = id
                val title = c.getString(1).orEmpty()
                val intentStr = c.getString(2).orEmpty()
                val container = c.getInt(3)
                val screen = c.getInt(4)
                val cellX = c.getInt(5)
                val cellY = c.getInt(6)
                val spanX = c.getInt(7).coerceAtLeast(1)
                val spanY = c.getInt(8).coerceAtLeast(1)
                val itemType = c.getInt(9)
                val appWidgetId = c.getInt(10)
                val providerStr = c.getString(11).orEmpty()
                val profileId = c.getLong(12)
                val rank = c.getInt(13)
                val minSpanX = c.getInt(14).coerceAtLeast(1)
                val minSpanY = c.getInt(15).coerceAtLeast(1)
                val maxSpanX = c.getInt(16).coerceAtLeast(minSpanX)
                val maxSpanY = c.getInt(17).coerceAtLeast(minSpanY)
                val intentAction = c.getString(18)?.takeIf { it.isNotBlank() }

                when (itemType) {
                    WorkspaceConstants.ITEM_TYPE_APPLICATION -> {
                        val (pkg, cls) = splitComponent(intentStr)
                        val app = WorkspaceItem.App(
                            id = id,
                            container = container,
                            screen = screen,
                            cellX = cellX,
                            cellY = cellY,
                            rank = rank,
                            packageName = pkg,
                            className = cls,
                            userSerialNumber = profileId,
                            title = title,
                            intentAction = intentAction,
                        )
                        if (container > 0) {
                            folderChildren.getOrPut(container.toLong()) { mutableListOf() }.add(app)
                        } else {
                            topLevel.add(app)
                        }
                    }
                    WorkspaceConstants.ITEM_TYPE_FOLDER -> {
                        folders[id] = WorkspaceItem.Folder(
                            id = id,
                            container = container,
                            screen = screen,
                            cellX = cellX,
                            cellY = cellY,
                            rank = rank,
                            title = title.ifBlank { WorkspaceConstants.DEFAULT_FOLDER_TITLE },
                            items = emptyList(),
                        )
                    }
                    WorkspaceConstants.ITEM_TYPE_APPWIDGET -> {
                        val (pkg, cls) = splitComponent(providerStr)
                        topLevel.add(
                            WorkspaceItem.Widget(
                                id = id,
                                container = container,
                                screen = screen,
                                cellX = cellX,
                                cellY = cellY,
                                spanX = spanX,
                                spanY = spanY,
                                appWidgetId = appWidgetId,
                                providerPackage = pkg,
                                providerClass = cls,
                                minSpanX = minSpanX,
                                minSpanY = minSpanY,
                                maxSpanX = maxSpanX,
                                maxSpanY = maxSpanY,
                                label = title,
                            ),
                        )
                    }
                }
            }
        }

        val combined = mutableListOf<WorkspaceItem>()
        combined.addAll(topLevel)
        for ((folderId, folder) in folders) {
            val children = folderChildren[folderId].orEmpty().sortedBy { it.rank }
            if (children.size >= 2) {
                combined.add(folder.copy(items = children))
            } else if (children.size == 1) {
                val sole = children.first()
                combined.add(
                    sole.copy(
                        container = folder.container,
                        screen = folder.screen,
                        cellX = folder.cellX,
                        cellY = folder.cellY,
                        rank = folder.rank,
                    ),
                )
            }
        }

        return WorkspaceState(
            items = combined,
            nextId = (maxId + 1L).coerceAtLeast(1L),
        )
    }

    /** Atomically replaces the `favorites` table with [state] inside a single SQLite transaction. */
    fun saveWorkspace(state: WorkspaceState, markSeeded: Boolean = true) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            db.delete(TABLE_FAVORITES, null, null)
            for (item in state.items) {
                when (item) {
                    is WorkspaceItem.App -> insertAppRow(db, item, now)
                    is WorkspaceItem.Widget -> insertWidgetRow(db, item, now)
                    is WorkspaceItem.Folder -> {
                        insertFolderRow(db, item, now)
                        item.items.forEachIndexed { index, child ->
                            insertAppRow(
                                db,
                                child.copy(container = item.id.toInt(), rank = index),
                                now,
                            )
                        }
                    }
                }
            }
            if (markSeeded) {
                val meta = ContentValues().apply {
                    put(COL_META_KEY, META_SEEDED)
                    put(COL_META_VALUE, "1")
                }
                db.insertWithOnConflict(TABLE_META, null, meta, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertAppRow(db: SQLiteDatabase, app: WorkspaceItem.App, now: Long) {
        val values = ContentValues().apply {
            put(BaseColumns._ID, app.id)
            put(COL_TITLE, app.title)
            put(COL_INTENT, "${app.packageName}/${app.className}")
            put(COL_CONTAINER, app.container)
            put(COL_SCREEN, app.screen)
            put(COL_CELLX, app.cellX)
            put(COL_CELLY, app.cellY)
            put(COL_SPANX, 1)
            put(COL_SPANY, 1)
            put(COL_ITEM_TYPE, WorkspaceConstants.ITEM_TYPE_APPLICATION)
            put(COL_APPWIDGET_ID, -1)
            put(COL_PROFILE_ID, app.userSerialNumber)
            put(COL_RANK, app.rank)
            put(COL_INTENT_ACTION, app.intentAction)
            put(COL_MODIFIED, now)
        }
        db.insertOrThrow(TABLE_FAVORITES, null, values)
    }

    private fun insertFolderRow(db: SQLiteDatabase, folder: WorkspaceItem.Folder, now: Long) {
        val values = ContentValues().apply {
            put(BaseColumns._ID, folder.id)
            put(COL_TITLE, folder.title)
            put(COL_CONTAINER, folder.container)
            put(COL_SCREEN, folder.screen)
            put(COL_CELLX, folder.cellX)
            put(COL_CELLY, folder.cellY)
            put(COL_SPANX, 1)
            put(COL_SPANY, 1)
            put(COL_ITEM_TYPE, WorkspaceConstants.ITEM_TYPE_FOLDER)
            put(COL_APPWIDGET_ID, -1)
            put(COL_RANK, folder.rank)
            put(COL_MODIFIED, now)
        }
        db.insertOrThrow(TABLE_FAVORITES, null, values)
    }

    private fun insertWidgetRow(db: SQLiteDatabase, widget: WorkspaceItem.Widget, now: Long) {
        val values = ContentValues().apply {
            put(BaseColumns._ID, widget.id)
            put(COL_TITLE, widget.label)
            put(COL_CONTAINER, widget.container)
            put(COL_SCREEN, widget.screen)
            put(COL_CELLX, widget.cellX)
            put(COL_CELLY, widget.cellY)
            put(COL_SPANX, widget.spanX)
            put(COL_SPANY, widget.spanY)
            put(COL_ITEM_TYPE, WorkspaceConstants.ITEM_TYPE_APPWIDGET)
            put(COL_APPWIDGET_ID, widget.appWidgetId)
            put(COL_APPWIDGET_PROVIDER, "${widget.providerPackage}/${widget.providerClass}")
            put(COL_MIN_SPANX, widget.minSpanX)
            put(COL_MIN_SPANY, widget.minSpanY)
            put(COL_MAX_SPANX, widget.maxSpanX)
            put(COL_MAX_SPANY, widget.maxSpanY)
            put(COL_MODIFIED, now)
        }
        db.insertOrThrow(TABLE_FAVORITES, null, values)
    }

    private fun splitComponent(flattened: String): Pair<String, String> {
        val idx = flattened.indexOf('/')
        return if (idx > 0) {
            flattened.substring(0, idx) to flattened.substring(idx + 1)
        } else {
            flattened to ""
        }
    }

    companion object {
        const val DATABASE_NAME = "vibe_launcher_workspace.db"
        // Legacy r36 DB name migrated once to DATABASE_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_DATABASE_NAME = "rams_launcher_workspace.db"
        const val DATABASE_VERSION = 1

        private fun prepareDeContext(context: Context, databaseName: String?): Context {
            val deContext = context.createDeviceProtectedStorageContext()
            if (databaseName == DATABASE_NAME) {
                StorageMigrations.migrateSqliteDatabase(deContext, LEGACY_DATABASE_NAME, DATABASE_NAME)
            }
            return deContext
        }
        const val TABLE_FAVORITES = "favorites"
        const val TABLE_META = "workspace_meta"

        const val COL_TITLE = "title"
        const val COL_INTENT = "intent"
        const val COL_CONTAINER = "container"
        const val COL_SCREEN = "screen"
        const val COL_CELLX = "cellX"
        const val COL_CELLY = "cellY"
        const val COL_SPANX = "spanX"
        const val COL_SPANY = "spanY"
        const val COL_ITEM_TYPE = "itemType"
        const val COL_APPWIDGET_ID = "appWidgetId"
        const val COL_APPWIDGET_PROVIDER = "appWidgetProvider"
        const val COL_PROFILE_ID = "profileId"
        const val COL_RANK = "rank"
        const val COL_MIN_SPANX = "minSpanX"
        const val COL_MIN_SPANY = "minSpanY"
        const val COL_MAX_SPANX = "maxSpanX"
        const val COL_MAX_SPANY = "maxSpanY"
        const val COL_INTENT_ACTION = "intentAction"
        const val COL_MODIFIED = "modified"

        private const val COL_META_KEY = "meta_key"
        private const val COL_META_VALUE = "meta_value"
        private const val META_SEEDED = "seeded"
    }
}
