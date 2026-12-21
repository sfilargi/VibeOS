/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.vibeos.ui.theme.VibeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * End-to-end Compose UI flow and SQLite persistence tests for VibePhone (VibeOS v5):
 * 1. Single-tap on a call log row opens PhoneCallDetails and NEVER places a call.
 * 2. Opening a caller's page marks unseen missed calls read.
 * 3. Dialpad live PhoneLookup displays matched contact or "Create new contact" when unmatched.
 * 4. ACTION_DIAL / ACTION_VIEW tel: prefill Dialpad without calling; explicit ACTION_CALL places call.
 * 5. 1-step Delete call history -> Deleted -> Put back and 2-step permanent Erase + SQLite store round-trip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PhoneFlowAndStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("Europe/London")
    private val now = ZonedDateTime.of(2026, 12, 13, 20, 10, 0, 0, zone).toInstant().toEpochMilli()

    private fun ms(day: Int, hour: Int, min: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun singleTapRowOpensCallDetailsNeverDialsAndClearsUnseenMissed() {
        val repo = FakeCallLogRepository(
            initialCalls = listOf(
                CallEntry(
                    id = 1,
                    number = "+44 7700 900 412",
                    formattedNumber = "+44 7700 900 412",
                    contactName = "Anna Weber",
                    contactLabel = "Mobile",
                    contactLookupUri = "content://contacts/lookup/anna",
                    kind = CallKind.MISSED,
                    timestampMillis = ms(13, 20, 2),
                    isRead = false,
                ),
                CallEntry(
                    id = 2,
                    number = "+44 20 7946 0321",
                    formattedNumber = "+44 20 7946 0321",
                    contactName = null,
                    kind = CallKind.INCOMING,
                    timestampMillis = ms(13, 17, 15),
                    durationSeconds = 60,
                ),
            ),
        )
        val placedCalls = mutableListOf<String>()
        val openedPeopleUris = mutableListOf<String?>()

        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onOpenInPeople = { openedPeopleUris.add(it) },
                    onPlaceCall = {
                        placedCalls.add(it)
                        true
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anna Weber").performClick()
        composeRule.waitForIdle()

        // Single tap MUST open Call details and NEVER place a call.
        assertTrue("Tapping a call row must never dial immediately", placedCalls.isEmpty())
        composeRule.onNodeWithText("Call details").assertIsDisplayed()
        composeRule.onNodeWithText("Delete call history").assertIsDisplayed()
        assertEquals(listOf(1L), repo.markedReadIds)

        // Tapping Contact dispatches lookup URI when auxRepository is absent.
        composeRule.onNodeWithText("Contact").performClick()
        assertEquals(listOf("content://contacts/lookup/anna"), openedPeopleUris)

        // Explicitly pressing Call places the call.
        composeRule.onNodeWithText("Call").performClick()
        assertEquals(listOf("+44 7700 900 412"), placedCalls)

        // Returning to Recents succeeds cleanly.
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Phone").assertIsDisplayed()
    }

    @Test
    fun dialpadLiveLookupShowsCreateContactWhenUnmatchedAndContactWhenMatched() {
        val repo = FakeCallLogRepository(
            lookupTable = mapOf(
                "07700900412" to PhoneLookupMatch("Anna Weber", "Mobile", "content://contacts/lookup/anna"),
            ),
        )
        val placedCalls = mutableListOf<String>()

        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onPlaceCall = {
                        placedCalls.add(it)
                        true
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("No calls").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Open dialpad").performClick()
        composeRule.waitForIdle()

        // Typing an unmatched 4-digit number displays "Create new contact".
        for (desc in listOf("9 WXYZ", "9 WXYZ", "9 WXYZ", "1")) {
            composeRule.onNodeWithContentDescription(desc).performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9991").assertIsDisplayed()
        composeRule.onNodeWithText("Create new contact").assertIsDisplayed()

        // Single tap deletes one digit; second rapid tap clears the full number.
        composeRule.onNodeWithContentDescription("Delete digit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("999").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Delete digit").performClick()
        composeRule.waitForIdle()

        // Typing a matched People number displays Anna Weber and places call on Call tap.
        val keyDescs = mapOf(
            '0' to "0 +", '1' to "1", '2' to "2 ABC", '3' to "3 DEF",
            '4' to "4 GHI", '5' to "5 JKL", '6' to "6 MNO",
            '7' to "7 PQRS", '8' to "8 TUV", '9' to "9 WXYZ",
        )
        for (ch in "07700900412") {
            composeRule.onNodeWithContentDescription(keyDescs.getValue(ch)).performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Call").performClick()
        assertEquals(listOf("07700900412"), placedCalls)
    }

    @Test
    fun dialAndViewTelIntentsPrefillWithoutCallingWhileActionCallPlacesCall() {
        val repo = FakeCallLogRepository(
            lookupTable = mapOf(
                "+442079460321" to PhoneLookupMatch("Studio", "Work"),
            ),
        )
        val placedCalls = mutableListOf<String>()

        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    incomingIntent = Intent(Intent.ACTION_VIEW, Uri.parse("tel:+44%2020%207946%200321")),
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onPlaceCall = {
                        placedCalls.add(it)
                        true
                    },
                )
            }
        }

        composeRule.waitForIdle()
        assertTrue("ACTION_VIEW tel: must prefill Dialpad without placing a call", placedCalls.isEmpty())
        composeRule.onNodeWithText("+442079460321").assertIsDisplayed()
        composeRule.onNodeWithText("Studio").assertIsDisplayed()
    }

    @Test
    fun explicitActionCallIntentPlacesCallDirectly() {
        val repo = FakeCallLogRepository()
        val placedCalls = mutableListOf<String>()

        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    incomingIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:+447700900412")),
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onPlaceCall = {
                        placedCalls.add(it)
                        true
                    },
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(listOf("+447700900412"), placedCalls)
    }

    @Test
    fun failedCallPlacementSurfacesErrorInDialpadAndCountryIsoUsesTelephony() {
        val repo = FakeCallLogRepository()
        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onPlaceCall = { false },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Open dialpad").performClick()
        composeRule.waitForIdle()
        for (desc in listOf("9 WXYZ", "1", "1")) {
            composeRule.onNodeWithContentDescription(desc).performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Call").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Could not place call.").assertIsDisplayed()

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
        Shadows.shadowOf(tm).setNetworkCountryIso("us")
        assertEquals("US", AndroidCallLogRepository.resolveCountryIso(ctx))
    }

    @Test
    fun deleteCallHistoryPutBackAndTwoStepEraseWorkEndToEnd() {
        val repo = FakeCallLogRepository(
            initialCalls = listOf(
                CallEntry(
                    id = 1,
                    number = "+44 20 7946 0321",
                    formattedNumber = "+44 20 7946 0321",
                    contactName = null,
                    kind = CallKind.INCOMING,
                    timestampMillis = ms(13, 17, 15),
                    durationSeconds = 60,
                ),
            ),
        )
        val addedNumbers = mutableListOf<String>()

        composeRule.setContent {
            VibeTheme {
                PhoneApp(
                    repository = repo,
                    nowProvider = { now },
                    zone = zone,
                    ioDispatcher = Dispatchers.Unconfined,
                    onAddToPeople = { addedNumbers.add(it) },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("+44 20 7946 0321").performClick()
        composeRule.waitForIdle()

        // Unknown caller page shows "Not in People" and Contact button adds to People.
        composeRule.onNodeWithText("Not in People").assertIsDisplayed()
        composeRule.onNodeWithText("Contact").performClick()
        assertEquals(listOf("+44 20 7946 0321"), addedNumbers)

        // 1-step Delete call history moves call to Deleted.
        composeRule.onNodeWithText("Delete call history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No calls").assertIsDisplayed()
        composeRule.onNodeWithText("Deleted calls").performClick()
        composeRule.waitForIdle()

        // Put back restores the call.
        composeRule.onNodeWithText("+44 20 7946 0321").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Put back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+44 20 7946 0321").assertIsDisplayed()

        // Delete again and permanently Erase in 2 steps.
        composeRule.onNodeWithText("+44 20 7946 0321").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete call history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Deleted calls").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Erase deleted calls").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Erase 1 call").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No calls").assertIsDisplayed()
        assertTrue(repo.deletedBatches.isEmpty())
    }

    @Test
    fun phoneDeletedStorePersistsRestoresAndErasesInSqlite() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PhoneDeletedStore(context)
        store.eraseAll()

        val caller = CallerProfile(
            callerKey = "contact:anna",
            number = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            presentation = NumberPresentation.ALLOWED,
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            contactLookupUri = "content://contacts/lookup/anna",
            inPeopleSubtitle = "Numbers, addresses and a note",
            calls = listOf(
                CallEntry(
                    id = 10,
                    number = "+44 7700 900 412",
                    formattedNumber = "+44 7700 900 412",
                    contactName = "Anna Weber",
                    contactLabel = "Mobile",
                    contactLookupUri = "content://contacts/lookup/anna",
                    kind = CallKind.MISSED,
                    timestampMillis = ms(13, 20, 2),
                    durationSeconds = 0,
                    isRead = true,
                ),
            ),
        )

        val batchId = store.saveDeletedBatch(caller, now)
        val fetched = store.getBatch(batchId)
        assertEquals(batchId, fetched?.batchId)
        assertEquals(1, fetched?.calls?.size)
        val loaded = store.loadBatches()
        assertEquals(1, loaded.size)
        assertEquals(batchId, loaded[0].batchId)
        assertEquals("Anna Weber", loaded[0].callerName)
        assertEquals(1, loaded[0].calls.size)
        assertEquals(CallKind.MISSED, loaded[0].calls[0].kind)

        val removed = store.removeBatch(batchId)
        assertEquals(1, removed?.calls?.size)
        assertTrue(store.loadBatches().isEmpty())

        store.saveDeletedBatch(caller, now)
        store.eraseAll()
        assertTrue(store.loadBatches().isEmpty())
        store.close()
    }

    @Test
    fun androidCallLogRepositoryGuardsPermissionsAndPreservesBackupOnInsertFailure() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val provider = RecordingCallLogProvider()
        ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, provider)

        val repo = AndroidCallLogRepository(app)
        repo.eraseAllDeleted()

        val caller = CallerProfile(
            callerKey = "contact:anna",
            number = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            presentation = NumberPresentation.ALLOWED,
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            contactLookupUri = "content://contacts/lookup/anna",
            inPeopleSubtitle = "Numbers",
            calls = listOf(
                CallEntry(
                    id = 42L,
                    number = "+44 7700 900 412",
                    formattedNumber = "+44 7700 900 412",
                    contactName = "Anna Weber",
                    contactLabel = "Mobile",
                    contactLookupUri = "content://contacts/lookup/anna",
                    kind = CallKind.MISSED,
                    timestampMillis = ms(13, 20, 2),
                    durationSeconds = 0,
                    isRead = true,
                ),
            ),
        )

        shadowApp.denyPermissions(Manifest.permission.WRITE_CALL_LOG)
        assertEquals(-1L, repo.softDeleteCallerCalls(caller, now))
        assertTrue(repo.loadDeletedBatches().isEmpty())
        assertTrue(provider.deleteArgSizes.isEmpty())

        shadowApp.grantPermissions(Manifest.permission.WRITE_CALL_LOG)
        val batchId = repo.softDeleteCallerCalls(caller, now)
        assertTrue(batchId > 0L)
        assertEquals(listOf(1), provider.deleteArgSizes)
        assertEquals(1, repo.loadDeletedBatches().size)

        shadowApp.denyPermissions(Manifest.permission.WRITE_CALL_LOG)
        repo.restoreDeletedBatch(batchId)
        assertEquals(1, repo.loadDeletedBatches().size)
        assertTrue(provider.insertedValues.isEmpty())

        shadowApp.grantPermissions(Manifest.permission.WRITE_CALL_LOG)
        provider.failInserts = true
        repo.restoreDeletedBatch(batchId)
        assertEquals(1, repo.loadDeletedBatches().size)

        provider.failInserts = false
        repo.restoreDeletedBatch(batchId)
        assertEquals(1, provider.insertedValues.size)
        assertTrue(repo.loadDeletedBatches().isEmpty())
    }

    @Test
    fun androidCallLogRepositoryChunksLargeInQueriesToAvoidSqliteLimit() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.WRITE_CALL_LOG)
        val provider = RecordingCallLogProvider()
        ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, provider)

        val repo = AndroidCallLogRepository(app)
        repo.eraseAllDeleted()

        val manyIds = (1L..1250L).toList()
        repo.markCallsRead(manyIds)
        assertEquals(listOf(500, 500, 250), provider.updateArgSizes)

        val manyCalls = manyIds.map { id ->
            CallEntry(
                id = id,
                number = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                kind = CallKind.INCOMING,
                timestampMillis = ms(13, 20, 2) - id * 1000L,
                durationSeconds = 10,
            )
        }
        val caller = CallerProfile(
            callerKey = "contact:anna",
            number = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            presentation = NumberPresentation.ALLOWED,
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            contactLookupUri = null,
            inPeopleSubtitle = "",
            calls = manyCalls,
        )

        val batchId = repo.softDeleteCallerCalls(caller, now)
        assertTrue(batchId > 0L)
        assertEquals(listOf(500, 500, 250), provider.deleteArgSizes)
        repo.eraseAllDeleted()
    }

    private class RecordingCallLogProvider : ContentProvider() {
        val updateArgSizes = mutableListOf<Int>()
        val deleteArgSizes = mutableListOf<Int>()
        val insertedValues = mutableListOf<ContentValues>()
        var failInserts = false
        private var nextRowId = 1L

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String? = CallLog.Calls.CONTENT_TYPE

        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (failInserts) return null
            if (values != null) {
                insertedValues.add(ContentValues(values))
            }
            return Uri.withAppendedPath(uri, (nextRowId++).toString())
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            deleteArgSizes.add(selectionArgs?.size ?: 0)
            return selectionArgs?.size ?: 0
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            updateArgSizes.add(selectionArgs?.size ?: 0)
            return selectionArgs?.size ?: 0
        }
    }

    internal class FakeCallLogRepository(
        initialCalls: List<CallEntry> = emptyList(),
        private val lookupTable: Map<String, PhoneLookupMatch> = emptyMap(),
    ) : CallLogRepository {
        private val calls = initialCalls.toMutableList()
        val deletedBatches = mutableListOf<DeletedCallBatch>()
        val markedReadIds = mutableListOf<Long>()
        private var nextBatchId = 1L

        override suspend fun loadRecentCalls(): List<CallEntry> = calls.toList()

        override suspend fun loadInPeopleSubtitle(contactLookupUri: String?): String =
            "Numbers, addresses and a note"

        override suspend fun lookupNumber(number: String): PhoneLookupMatch? =
            lookupTable[PhoneFormatting.extractDialableNumber(number)]

        override suspend fun markCallsRead(callIds: List<Long>) {
            markedReadIds.addAll(callIds)
            for (i in calls.indices) {
                if (calls[i].id in callIds) {
                    calls[i] = calls[i].copy(isRead = true)
                }
            }
        }

        override suspend fun softDeleteCallerCalls(caller: CallerProfile, deletedAtMillis: Long): Long {
            val id = nextBatchId++
            deletedBatches.add(
                0,
                DeletedCallBatch(
                    batchId = id,
                    callerName = caller.displayTitle,
                    formattedNumber = caller.formattedNumber,
                    isNumber = caller.isTitleTabular,
                    deletedAtMillis = deletedAtMillis,
                    calls = caller.calls,
                ),
            )
            val ids = caller.calls.map { it.id }.toSet()
            calls.removeAll { it.id in ids }
            return id
        }

        override suspend fun loadDeletedBatches(): List<DeletedCallBatch> = deletedBatches.toList()

        override suspend fun restoreDeletedBatch(batchId: Long) {
            val idx = deletedBatches.indexOfFirst { it.batchId == batchId }
            if (idx >= 0) {
                val batch = deletedBatches.removeAt(idx)
                calls.addAll(0, batch.calls)
            }
        }

        override suspend fun eraseAllDeleted() {
            deletedBatches.clear()
        }

        override suspend fun resolveNumberFromContactUri(uri: Uri): String? = null
    }

    @Test
    fun legacyPhoneDeletedDbAndChannels_migrateOnceAndIdempotently() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. PhoneDeletedStore SQLite DB migration.
        ctx.deleteDatabase(PhoneDeletedStore.DB_NAME)
        val legacyFile = ctx.getDatabasePath(PhoneDeletedStore.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacyFile, null).use { db ->
            db.execSQL("CREATE TABLE legacy_probe (x INTEGER)")
        }
        assertTrue(legacyFile.exists())
        PhoneDeletedStore(ctx).use { it.readableDatabase }
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(PhoneDeletedStore.DB_NAME).exists())

        // 2. CallNotificationHelper channel migrations.
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)!!
        nm.deleteNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.CHANNEL_INCOMING_CALL)
        nm.deleteNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.CHANNEL_ONGOING_CALL)
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                org.vibeos.phone.incall.CallNotificationHelper.LEGACY_CHANNEL_INCOMING_CALL,
                "Incoming calls",
                android.app.NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        nm.createNotificationChannel(
            android.app.NotificationChannel(
                org.vibeos.phone.incall.CallNotificationHelper.LEGACY_CHANNEL_ONGOING_CALL,
                "Ongoing calls",
                android.app.NotificationManager.IMPORTANCE_MIN,
            ),
        )
        org.vibeos.phone.incall.CallNotificationHelper.ensureChannels(ctx)
        assertNull(nm.getNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.LEGACY_CHANNEL_INCOMING_CALL))
        assertNull(nm.getNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.LEGACY_CHANNEL_ONGOING_CALL))
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_DEFAULT,
            nm.getNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.CHANNEL_INCOMING_CALL)!!.importance,
        )
        assertEquals(
            android.app.NotificationManager.IMPORTANCE_MIN,
            nm.getNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.CHANNEL_ONGOING_CALL)!!.importance,
        )
        org.vibeos.phone.incall.CallNotificationHelper.ensureChannels(ctx)
        assertNull(nm.getNotificationChannel(org.vibeos.phone.incall.CallNotificationHelper.LEGACY_CHANNEL_INCOMING_CALL))
    }
}
