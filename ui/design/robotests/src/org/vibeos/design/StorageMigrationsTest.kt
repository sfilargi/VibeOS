/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StorageMigrationsTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun migrateSharedPreferences_movesValuesDeletesOldAndIsIdempotent() {
        val oldName = "legacy_store_prefs"
        val newName = "vibe_store_prefs"
        context.getSharedPreferences(oldName, Context.MODE_PRIVATE).edit()
            .putString("layout", "free")
            .putInt("count", 7)
            .putBoolean("flag", true)
            .putLong("ts", 123456L)
            .putFloat("ratio", 1.5f)
            .putStringSet("items", setOf("a", "b"))
            .commit()

        assertTrue(StorageMigrations.migrateSharedPreferences(context, oldName, newName))
        val newPrefs = context.getSharedPreferences(newName, Context.MODE_PRIVATE)
        assertEquals("free", newPrefs.getString("layout", null))
        assertEquals(7, newPrefs.getInt("count", 0))
        assertTrue(newPrefs.getBoolean("flag", false))
        assertEquals(123456L, newPrefs.getLong("ts", 0L))
        assertEquals(1.5f, newPrefs.getFloat("ratio", 0f), 0.0001f)
        assertEquals(setOf("a", "b"), newPrefs.getStringSet("items", emptySet()))
        assertTrue(context.getSharedPreferences(oldName, Context.MODE_PRIVATE).all.isEmpty())

        // Second run is a pure no-op and preserves new values.
        assertFalse(StorageMigrations.migrateSharedPreferences(context, oldName, newName))
        assertEquals("free", newPrefs.getString("layout", null))
    }

    @Test
    fun migrateSharedPreferences_nothingPresentCreatesNothing() {
        val oldName = "missing_old_prefs"
        val newName = "missing_new_prefs"
        assertFalse(StorageMigrations.migrateSharedPreferences(context, oldName, newName))
        val prefsDir = File(context.dataDir, "shared_prefs")
        assertFalse(File(prefsDir, "$newName.xml").exists())
        assertTrue(context.getSharedPreferences(newName, Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test
    fun migrateSharedPreferences_preservesExistingNewKeyAndCleansOld() {
        val oldName = "legacy_conflict_prefs"
        val newName = "vibe_conflict_prefs"
        context.getSharedPreferences(oldName, Context.MODE_PRIVATE).edit()
            .putString("k1", "old1")
            .putString("k2", "old2")
            .commit()
        context.getSharedPreferences(newName, Context.MODE_PRIVATE).edit()
            .putString("k1", "new1")
            .commit()

        assertTrue(StorageMigrations.migrateSharedPreferences(context, oldName, newName))
        val newPrefs = context.getSharedPreferences(newName, Context.MODE_PRIVATE)
        assertEquals("new1", newPrefs.getString("k1", null))
        assertEquals("old2", newPrefs.getString("k2", null))
        assertTrue(context.getSharedPreferences(oldName, Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test
    fun migrateSqliteDatabase_movesDbAndSidecarsAndIsIdempotent() {
        val oldName = "legacy_items.db"
        val newName = "vibe_items.db"
        val oldFile = context.getDatabasePath(oldName)
        oldFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(oldFile, null).use { db ->
            db.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT)")
            db.execSQL("INSERT INTO items (id, name) VALUES (1, 'preserved')")
        }
        val oldWal = File(oldFile.path + "-wal").apply { writeText("wal") }

        assertTrue(StorageMigrations.migrateSqliteDatabase(context, oldName, newName))
        val newFile = context.getDatabasePath(newName)
        assertTrue(newFile.exists())
        assertFalse(oldFile.exists())
        assertFalse(oldWal.exists())
        assertTrue(File(newFile.path + "-wal").exists())
        File(newFile.path + "-wal").delete()

        SQLiteDatabase.openDatabase(newFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT name FROM items WHERE id = 1", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("preserved", c.getString(0))
            }
        }

        // Second run is a no-op.
        assertFalse(StorageMigrations.migrateSqliteDatabase(context, oldName, newName))
    }

    @Test
    fun migrateSqliteDatabase_nothingPresentCreatesNothing() {
        val oldName = "absent_old.db"
        val newName = "absent_new.db"
        assertFalse(StorageMigrations.migrateSqliteDatabase(context, oldName, newName))
        assertFalse(context.getDatabasePath(newName).exists())
    }

    @Test
    fun migrateNotificationChannel_preservesUserChoicesDeletesOldAndIsIdempotent() {
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val oldId = "legacy_alerts"
        val newId = "vibe_alerts"
        val oldChannel = NotificationChannel(
            oldId,
            "Alerts",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            enableVibration(false)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setBypassDnd(true)
            setShowBadge(false)
        }
        nm.createNotificationChannel(oldChannel)

        val migrated = StorageMigrations.migrateNotificationChannel(
            nm = nm,
            oldId = oldId,
            newId = newId,
            name = "Alerts",
            defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        ) {
            description = "Default alerts"
            enableVibration(true)
        }
        assertEquals(newId, migrated.id)
        assertEquals(NotificationManager.IMPORTANCE_LOW, migrated.importance)
        assertFalse(migrated.shouldVibrate())
        assertTrue(migrated.shouldShowLights())
        assertEquals(Notification.VISIBILITY_PRIVATE, migrated.lockscreenVisibility)
        assertTrue(migrated.canBypassDnd())
        assertFalse(migrated.canShowBadge())
        assertNull(nm.getNotificationChannel(oldId))
        assertNotNull(nm.getNotificationChannel(newId))

        // Second run is a no-op and keeps the migrated channel intact.
        val second = StorageMigrations.migrateNotificationChannel(
            nm = nm,
            oldId = oldId,
            newId = newId,
            name = "Alerts",
            defaultImportance = NotificationManager.IMPORTANCE_HIGH,
        )
        assertEquals(NotificationManager.IMPORTANCE_LOW, second.importance)
        assertNull(nm.getNotificationChannel(oldId))
    }

    @Test
    fun migrateNotificationChannel_nothingPresentCreatesDefaultOnly() {
        val nm = context.getSystemService(NotificationManager::class.java)!!
        val oldId = "never_created_old"
        val newId = "fresh_vibe_channel"

        val created = StorageMigrations.migrateNotificationChannel(
            nm = nm,
            oldId = oldId,
            newId = newId,
            name = "Fresh",
            defaultImportance = NotificationManager.IMPORTANCE_DEFAULT,
        ) {
            description = "Fresh channel"
        }
        assertEquals(newId, created.id)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, created.importance)
        assertEquals("Fresh channel", created.description)
        assertNull(nm.getNotificationChannel(oldId))
    }

    @Test
    fun migrateDirectory_movesDirectoryAndIsIdempotent() {
        val base = File(context.cacheDir, "mig_dir_test_${System.nanoTime()}").apply { mkdirs() }
        val oldDir = File(base, "old_meta").apply { mkdirs() }
        File(oldDir, "index.json").writeText("{\"ok\":true}")
        val newDir = File(base, "new_meta")

        assertTrue(StorageMigrations.migrateDirectory(oldDir, newDir))
        assertFalse(oldDir.exists())
        assertTrue(File(newDir, "index.json").exists())
        assertEquals("{\"ok\":true}", File(newDir, "index.json").readText())

        assertFalse(StorageMigrations.migrateDirectory(oldDir, newDir))
        assertFalse(StorageMigrations.migrateDirectory(File(base, "absent_old"), File(base, "absent_new")))
        assertFalse(File(base, "absent_new").exists())
        base.deleteRecursively()
    }
}
