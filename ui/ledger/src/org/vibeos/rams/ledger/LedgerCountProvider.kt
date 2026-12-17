/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Direct-Boot-aware, count-only [ContentProvider] hosted in `RamsLauncher` and protected by
 * `android.permission.STATUS_BAR_SERVICE` so SystemUI (`RamsLockscreen`, P3.4) can read
 * `(peopleCount, machineCount, newCount, lockedMode)` without ever crossing sender names or
 * message bodies across processes or touching CE storage before FBE unlock.
 */
class LedgerCountProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val ctx = context ?: return emptyCursor()
        val counts = LedgerRepository.getInstance(ctx).engine.counts()
        val cursor = MatrixCursor(COLUMNS, 1)
        cursor.addRow(
            arrayOf<Any>(
                counts.peopleCount,
                counts.machineCount,
                counts.newCount,
                if (counts.lockedMode) 1 else 0,
            ),
        )
        cursor.setNotificationUri(ctx.contentResolver, LedgerContract.COUNTS_URI)
        return cursor
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.vibeos.rams.ledger.counts"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun emptyCursor(): Cursor = MatrixCursor(COLUMNS, 0)

    companion object {
        private val COLUMNS = arrayOf(
            LedgerContract.COL_PEOPLE_COUNT,
            LedgerContract.COL_MACHINE_COUNT,
            LedgerContract.COL_NEW_COUNT,
            LedgerContract.COL_LOCKED_MODE,
        )
    }
}

/**
 * Helper client for SystemUI (`RamsLockscreen`, P3.4) to query and observe aggregate Ledger counts
 * via [LedgerContract.COUNTS_URI].
 */
object LedgerCountsClient {
    private const val TAG = "LedgerCountsClient"

    fun queryCounts(context: Context): LedgerCounts {
        return runCatching {
            context.contentResolver.query(
                LedgerContract.COUNTS_URI,
                null,
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use LedgerCounts()
                val peopleIdx = cursor.getColumnIndex(LedgerContract.COL_PEOPLE_COUNT)
                val machineIdx = cursor.getColumnIndex(LedgerContract.COL_MACHINE_COUNT)
                val newIdx = cursor.getColumnIndex(LedgerContract.COL_NEW_COUNT)
                val lockedIdx = cursor.getColumnIndex(LedgerContract.COL_LOCKED_MODE)
                LedgerCounts(
                    peopleCount = if (peopleIdx >= 0) cursor.getInt(peopleIdx) else 0,
                    machineCount = if (machineIdx >= 0) cursor.getInt(machineIdx) else 0,
                    newCount = if (newIdx >= 0) cursor.getInt(newIdx) else 0,
                    lockedMode = lockedIdx >= 0 && cursor.getInt(lockedIdx) != 0,
                )
            } ?: LedgerCounts()
        }.onFailure { err ->
            Log.w(TAG, "Failed to query LedgerCountProvider", err)
        }.getOrDefault(LedgerCounts())
    }

    fun registerObserver(
        context: Context,
        onChanged: (LedgerCounts) -> Unit,
        handler: Handler = Handler(Looper.getMainLooper()),
    ): ContentObserver {
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                onChanged(queryCounts(context))
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                LedgerContract.COUNTS_URI,
                false,
                observer,
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed to register LedgerCountProvider observer", err)
        }
        return observer
    }
}
