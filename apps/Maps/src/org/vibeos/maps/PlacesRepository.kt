/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.maps

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

/**
 * Offline place search (SQLite FTS4 from installed `.vmap` regional packs) and
 * user-toggled Saved places storage.
 *
 * Strictly honours DESIGN-RULES.md & Maps.kt:
 *  - Exact token-prefix matching only (no fuzzy/typo guessing, no "popular nearby").
 *  - Results are sorted strictly nearest the middle of the map first.
 *  - Stores ZERO search history and ZERO location history.
 */
class PlacesRepository(context: Context) {

    private class SavedDbHelper(context: Context) :
        SQLiteOpenHelper(prepareSavedDbContext(context), SAVED_DB_NAME, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE saved_places (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    subtitle TEXT NOT NULL,
                    category TEXT NOT NULL,
                    lat_e7 INTEGER NOT NULL,
                    lon_e7 INTEGER NOT NULL,
                    UNIQUE(name, lat_e7, lon_e7)
                )""",
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private val savedDbHelper = SavedDbHelper(context.applicationContext)

    /** Return all user-saved places ordered alphabetically by name (as written). */
    fun listSavedPlaces(): List<MapPlace> {
        val db = savedDbHelper.readableDatabase
        val out = ArrayList<MapPlace>()
        db.rawQuery(
            "SELECT id, name, subtitle, category, lat_e7, lon_e7 FROM saved_places ORDER BY name COLLATE NOCASE ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    MapPlace(
                        id = c.getLong(0),
                        name = c.getString(1),
                        subtitle = c.getString(2),
                        category = c.getString(3),
                        point = GeoPoint(c.getInt(4) * 1e-7, c.getInt(5) * 1e-7),
                        saved = true,
                    ),
                )
            }
        }
        return out
    }

    fun isSaved(place: MapPlace): Boolean {
        val latE7 = Math.round(place.point.lat * 1e7).toInt()
        val lonE7 = Math.round(place.point.lon * 1e7).toInt()
        val db = savedDbHelper.readableDatabase
        db.rawQuery(
            "SELECT 1 FROM saved_places WHERE name = ? AND ABS(lat_e7 - ?) <= 50 AND ABS(lon_e7 - ?) <= 50 LIMIT 1",
            arrayOf(place.name, latE7.toString(), lonE7.toString()),
        ).use { c ->
            return c.moveToFirst()
        }
    }

    fun setSaved(place: MapPlace, saved: Boolean) {
        val latE7 = Math.round(place.point.lat * 1e7).toInt()
        val lonE7 = Math.round(place.point.lon * 1e7).toInt()
        val db = savedDbHelper.writableDatabase
        if (saved) {
            val cv = ContentValues().apply {
                put("name", place.name)
                put("subtitle", place.subtitle)
                put("category", place.category)
                put("lat_e7", latE7)
                put("lon_e7", lonE7)
            }
            db.insertWithOnConflict("saved_places", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        } else {
            db.delete(
                "saved_places",
                "name = ? AND ABS(lat_e7 - ?) <= 50 AND ABS(lon_e7 - ?) <= 50",
                arrayOf(place.name, latE7.toString(), lonE7.toString()),
            )
        }
    }

    /**
     * Offline search across [packPlacesDbPaths] + user's saved places.
     * Sorted strictly by Haversine distance from [mapCenter] ascending.
     */
    fun searchOffline(
        rawQuery: String,
        mapCenter: GeoPoint,
        packPlacesDbPaths: List<String>,
        limit: Int = 60,
    ): List<SearchResultItem> {
        val ftsQuery = buildFtsPrefixQuery(rawQuery) ?: return emptyList()
        val savedList = listSavedPlaces()
        val savedKeys = savedList.map { placeKey(it) }.toHashSet()
        val candidates = ArrayList<MapPlace>()
        val seenKeys = HashSet<String>()

        // Match saved places first (exact token prefix match)
        val tokens = tokenizeQuery(rawQuery)
        for (sp in savedList) {
            val hay = "${sp.name} ${sp.subtitle}".lowercase()
            if (tokens.all { tok -> hay.contains(tok) }) {
                if (seenKeys.add(placeKey(sp))) {
                    candidates.add(sp)
                }
            }
        }

        // Query each installed pack's read-only FTS4 places.sqlite, ordering by approximate
        // distance to mapCenter inside SQLite BEFORE applying LIMIT so high-frequency queries
        // (e.g. "Main", "Park") never drop nearby matches due to arbitrary docid truncation.
        val cLatE7 = Math.round(mapCenter.lat * 1e7)
        val cLonE7 = Math.round(mapCenter.lon * 1e7)
        val cosLat = Math.cos(Math.toRadians(mapCenter.lat))
        val cosLatSq = cosLat * cosLat
        val sqlLimit = maxOf(limit * 4, 240)
        for (dbPath in packPlacesDbPaths) {
            val file = File(dbPath)
            if (!file.isFile) continue
            val db = try {
                SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY)
            } catch (_: Exception) {
                continue
            }
            try {
                db.rawQuery(
                    """SELECT p.id, p.name, p.subtitle, p.category, p.lat_e7, p.lon_e7
                       FROM places_fts f
                       JOIN places p ON p.id = f.docid
                       WHERE places_fts MATCH ?
                       ORDER BY (
                           CAST(p.lat_e7 - ? AS REAL) * CAST(p.lat_e7 - ? AS REAL) +
                           ? * MIN(CAST(ABS(p.lon_e7 - ?) AS REAL), 3600000000.0 - CAST(ABS(p.lon_e7 - ?) AS REAL)) *
                               MIN(CAST(ABS(p.lon_e7 - ?) AS REAL), 3600000000.0 - CAST(ABS(p.lon_e7 - ?) AS REAL))
                       ) ASC
                       LIMIT ?""",
                    arrayOf(
                        ftsQuery,
                        cLatE7.toString(),
                        cLatE7.toString(),
                        cosLatSq.toString(),
                        cLonE7.toString(),
                        cLonE7.toString(),
                        cLonE7.toString(),
                        cLonE7.toString(),
                        sqlLimit.toString(),
                    ),
                ).use { c ->
                    while (c.moveToNext()) {
                        val place = MapPlace(
                            id = c.getLong(0),
                            name = c.getString(1),
                            subtitle = c.getString(2),
                            category = c.getString(3),
                            point = GeoPoint(c.getInt(4) * 1e-7, c.getInt(5) * 1e-7),
                            saved = false,
                        )
                        val k = placeKey(place)
                        if (seenKeys.add(k)) {
                            candidates.add(place.copy(saved = k in savedKeys))
                        }
                    }
                }
            } catch (_: Exception) {
                // Malformed or empty query returns no matches (never guess)
            } finally {
                db.close()
            }
        }

        // Sort strictly nearest the middle of the map first (Maps.kt Rule)
        return candidates
            .map { p -> SearchResultItem(p, GeoMath.haversineMeters(mapCenter, p.point)) }
            .sortedWith(compareBy<SearchResultItem> { it.distanceFromMapCenterMeters }.thenBy { it.place.name })
            .take(limit)
    }

    private fun placeKey(p: MapPlace): String {
        val latBucket = Math.round(p.point.lat * 1000.0)
        val lonBucket = Math.round(p.point.lon * 1000.0)
        return "${p.name.lowercase()}|$latBucket|$lonBucket"
    }

    companion object {
        const val SAVED_DB_NAME = "vibe_maps_saved.db"
        // Legacy r36 DB name migrated once to SAVED_DB_NAME before SQLiteOpenHelper opens it.
        const val LEGACY_SAVED_DB_NAME = "rams_maps_saved.db"

        private fun prepareSavedDbContext(context: Context): Context {
            org.vibeos.design.StorageMigrations.migrateSqliteDatabase(
                context,
                LEGACY_SAVED_DB_NAME,
                SAVED_DB_NAME,
            )
            return context
        }

        fun tokenizeQuery(rawQuery: String): List<String> =
            rawQuery
                .trim()
                .lowercase()
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.isNotEmpty() }

        /** Build safe FTS4 implicit-AND prefix query `tok1* tok2*`, or null if empty. */
        fun buildFtsPrefixQuery(rawQuery: String): String? {
            val tokens = tokenizeQuery(rawQuery)
            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "$it*" }
        }
    }
}
