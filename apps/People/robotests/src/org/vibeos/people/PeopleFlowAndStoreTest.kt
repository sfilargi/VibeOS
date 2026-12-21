/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.BaseColumns
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.Telephony
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.ArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end Robolectric UI flow and SQLite [PeopleDeletedStore] tests for VibePeople:
 * create, edit, multi-number Choice, 1-step Delete -> Deleted -> Put back, 2-step Erase,
 * search, and ACTION_INSERT / ACTION_PICK intents.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PeopleFlowAndStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("Europe/London")
    private val nowMillis = ZonedDateTime.of(2026, 12, 13, 20, 15, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun deletedStorePersistsRoundTripAndErasesCleanly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_deleted.db")
        try {
            val anna = Person(
                id = 42,
                rawContactId = 142,
                name = "Anna Weber",
                phones = listOf(
                    LabeledValue(value = "+44 7700 900 412", kind = "Mobile", isPrimary = false),
                    LabeledValue(value = "+44 20 7946 0874", kind = "Work", isPrimary = true),
                ),
                emails = listOf(LabeledValue(value = "anna@weberstudio.co.uk", kind = "Work")),
                addresses = listOf(LabeledValue(value = "14 Fournier Street, E1 6QL", kind = "Home")),
                note = "Prefers messages before 10:00.",
            )
            val rowId = store.insert(anna, nowMillis)
            val loaded = store.loadAll()
            assertEquals(1, loaded.size)
            assertEquals(rowId, loaded[0].id)
            assertEquals("Anna Weber", loaded[0].name)
            assertEquals(1, loaded[0].chosenPhoneIndex)
            assertEquals("+44 20 7946 0874", loaded[0].preferredPhone?.value)
            assertEquals("anna@weberstudio.co.uk", loaded[0].emails.single().value)
            assertEquals("14 Fournier Street, E1 6QL", loaded[0].addresses.single().value)
            assertEquals("Prefers messages before 10:00.", loaded[0].note)

            assertTrue(store.remove(rowId))
            assertTrue(store.loadAll().isEmpty())

            store.insert(anna, nowMillis)
            assertEquals(1, store.clearAll())
            assertTrue(store.loadAll().isEmpty())
        } finally {
            store.close()
        }
    }

    @Test
    fun createChooseNumberDeletePutBackAndEraseFlowWorks() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_flow.db")
        val repo = InMemoryPeopleRepository(
            deletedStore = store,
            initial = listOf(
                Person(
                    id = 1,
                    rawContactId = 1,
                    name = "Jonas Berg",
                    phones = listOf(
                        LabeledValue(id = 10, value = "+44 7700 900 518", kind = "Mobile", isPrimary = true),
                        LabeledValue(id = 11, value = "+44 20 7946 0874", kind = "Work", isPrimary = false),
                    ),
                ),
            ),
        )
        var lastCalledNumber: String? = null

        try {
            composeRule.setContent {
                PeopleApp(
                    repository = repo,
                    nowProvider = { nowMillis },
                    ioDispatcher = Dispatchers.Unconfined,
                    onCallNumber = { lastCalledNumber = it },
                )
            }

            // Open Jonas Berg, switch chosen number from Mobile to Work via the chip, and tap Call.
            composeRule.onNodeWithText("Jonas Berg").performClick()
            composeRule.onNodeWithText("Number to call and message").assertIsDisplayed()
            composeRule.onAllNodes(hasText("Work") and hasClickAction())[0].performClick()
            composeRule.onNodeWithText("Call").performClick()
            assertEquals("+44 20 7946 0874", lastCalledNumber)

            // Toggle Favorite star and verify repository updated.
            composeRule.onNodeWithContentDescription("Favorite").performClick()
            assertTrue(repo.loadActivePeople().single().starred)

            // Open Call history (Mom timeline) and Quick details (MomDetails), then return.
            composeRule.onNodeWithText("Call history").performScrollTo().performClick()
            composeRule.onNodeWithText("No calls or messages yet.").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Edit contact details").performClick()
            composeRule.onNodeWithText("Shown in Favorites").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Back").performClick()

            // 1-step Delete moves Jonas to Deleted and leaves active list empty.
            composeRule.onNodeWithText("Delete contact").performScrollTo().performClick()
            composeRule.onNodeWithText("No people.").assertIsDisplayed()
            composeRule.onNode(hasText("Deleted") and hasClickAction()).performClick()
            composeRule.onNodeWithText("Jonas Berg").performClick()

            // Put back restores Jonas to active list.
            composeRule.onNodeWithText("Put back").performClick()
            composeRule.onNodeWithText("Jonas Berg").assertIsDisplayed()
            assertEquals(1, repo.loadActivePeople().size)
            assertTrue(repo.loadDeletedPeople().isEmpty())

            // Delete again, then complete 2-step Erase.
            composeRule.onNodeWithText("Delete contact").performScrollTo().performClick()
            composeRule.onNode(hasText("Deleted") and hasClickAction()).performClick()
            composeRule.onNodeWithText("Erase deleted people").performScrollTo().performClick()
            composeRule.onNodeWithText("Erase 1 person").performClick()
            composeRule.onNodeWithText("No people.").assertIsDisplayed()
            assertTrue(repo.loadDeletedPeople().isEmpty())

            // Create a new contact via PhoneNewContactScreen and save.
            composeRule.onNodeWithText("Create new contact").performClick()
            composeRule.onNodeWithContentDescription("First name").performTextInput("Elena")
            composeRule.onNodeWithContentDescription("Phone").performTextInput("+44 7700 900 123")
            composeRule.onNodeWithText("Save").performClick()
            composeRule.onNodeWithText("Elena").assertIsDisplayed()
            assertEquals(1, repo.loadActivePeople().size)
            assertEquals("Elena", repo.loadActivePeople().single().name)
            assertEquals("+44 7700 900 123", repo.loadActivePeople().single().preferredPhone?.value)
        } finally {
            store.close()
        }
    }

    @Test
    fun insertAndPickIntentsWork() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_intents.db")
        val repo = InMemoryPeopleRepository(
            deletedStore = store,
            initial = listOf(
                Person(
                    id = 7,
                    rawContactId = 7,
                    name = "Anna Weber",
                    phones = listOf(LabeledValue(id = 70, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true)),
                ),
            ),
        )
        var pickedPerson: Person? = null

        try {
            val pickIntent = Intent(Intent.ACTION_PICK).apply {
                type = ContactsContract.Contacts.CONTENT_TYPE
            }
            composeRule.setContent {
                PeopleApp(
                    repository = repo,
                    incomingIntent = pickIntent,
                    nowProvider = { nowMillis },
                    ioDispatcher = Dispatchers.Unconfined,
                    onPickResult = { person, _ -> pickedPerson = person },
                )
            }

            composeRule.onNodeWithText("Choose a person").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Search people").performTextInput("Anna")
            composeRule.onNodeWithText("Anna Weber").performClick()
            assertEquals("Anna Weber", pickedPerson?.name)
        } finally {
            store.close()
        }
    }

    @Test
    fun coldStartActionViewDeepLinkSurvivesSlowListReload() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_deeplink_race.db")
        val anna = Person(
            id = 42L,
            rawContactId = 142L,
            name = "Anna Weber",
            phones = listOf(LabeledValue(id = 420L, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true)),
        )
        val allowListReload = CountDownLatch(1)
        val slowRepo = object : PeopleRepository {
            override fun loadActivePeople(): List<Person> {
                allowListReload.await(5, TimeUnit.SECONDS)
                return listOf(anna)
            }
            override fun loadDeletedPeople(): List<Person> = emptyList()
            override fun loadPersonByUri(uri: Uri): Person = anna
            override fun loadActivitySummary(person: Person): PersonActivitySummary = PersonActivitySummary()
            override fun savePerson(draft: PersonDraft): Long = -1L
            override fun setPreferredPhone(person: Person, phoneIndex: Int) = Unit
            override fun softDeletePerson(person: Person, nowMillis: Long): Long = -1L
            override fun putBackPerson(deletedPerson: Person): Long = -1L
            override fun eraseAllDeleted(): Int = 0
        }

        try {
            val viewIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("content://com.android.contacts/contacts/42"),
            )
            composeRule.setContent {
                PeopleApp(
                    repository = slowRepo,
                    incomingIntent = viewIntent,
                    nowProvider = { nowMillis },
                    ioDispatcher = Dispatchers.IO,
                )
            }
            // loadPersonByUri finishes BEFORE loadActivePeople: Anna's detail page MUST stay open (B-12).
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
                    composeRule.onNodeWithText("Call").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            allowListReload.countDown()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
            composeRule.onNodeWithText("Call").assertIsDisplayed()
        } finally {
            allowListReload.countDown()
            store.close()
        }
    }

    @Test
    fun androidRepositoryEditsInPlaceSoftDeletesWithoutSyncAdapterAndHandlesMalformedUris() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

        val fakeContacts = RecordingContactsProvider()
        Robolectric.buildContentProvider(RecordingContactsProvider::class.java)
            .create(ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        // Register our specific instance for deterministic assertions.
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
            ContactsContract.AUTHORITY,
            fakeContacts,
        )

        val store = PeopleDeletedStore(app, dbName = "test_people_android_repo.db")
        try {
            val repo = AndroidPeopleRepository(app, store)

            // 1. Malformed external URIs never crash and return null (B-12).
            assertNull(repo.loadPersonByUri(Uri.parse("mailto:attacker@example.com")))
            assertNull(repo.loadPersonByUri(Uri.parse("content://com.evil.provider/50")))
            assertNull(repo.loadPersonByUri(Uri.parse("https://example.com/50")))

            // 2. Editing an aggregated contact updates changed Data rows in place, preserves untouched
            // StructuredName and StructuredPostal rows, and does not duplicate secondary RawContact phones.
            val aggregatedDraft = PersonDraft(
                personId = 50L,
                rawContactId = 100L,
                originalName = "Anna Weber",
                name = "Anna Weber",
                phones = listOf(
                    LabeledValue(id = 1002L, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true),
                    LabeledValue(id = 2002L, value = "+44 20 7946 9999", kind = "Work", isPrimary = false),
                    LabeledValue(id = 0L, value = "+44 7700 900 777", kind = "Home", isPrimary = false),
                ),
                emails = emptyList(),
                addresses = listOf(
                    LabeledValue(id = 1003L, value = "14 Fournier Street, E1 6QL", kind = "Home"),
                ),
                note = "Existing note",
            )
            assertEquals(50L, repo.savePerson(aggregatedDraft))

            val ops = fakeContacts.appliedBatches.single()
            assertFalse("Must not wipe existing Data rows on edit", ops.any { it.isDelete })
            val updates = ops.filter { it.isUpdate }
            val inserts = ops.filter { it.isInsert }
            assertEquals("Only the edited secondary RawContact phone should be updated", 1, updates.size)
            assertEquals("Only the newly added phone should be inserted", 1, inserts.size)

            // 3. Soft delete without WRITE_CONTACTS does not insert into deleted store.
            shadowApp.denyPermissions(Manifest.permission.WRITE_CONTACTS)
            val anna = Person(id = 50L, rawContactId = 100L, name = "Anna Weber")
            assertEquals(-1L, repo.softDeletePerson(anna, nowMillis))
            assertTrue(store.loadAll().isEmpty())

            // 4. Soft delete with WRITE_CONTACTS deletes by CONTACT_ID without CALLER_IS_SYNCADAPTER.
            shadowApp.grantPermissions(Manifest.permission.WRITE_CONTACTS)
            val deletedRowId = repo.softDeletePerson(anna, nowMillis)
            assertTrue(deletedRowId > 0L)
            assertEquals(1, fakeContacts.deletes.size)
            val (delUri, delSel, delArgs) = fakeContacts.deletes.single()
            assertNull(
                "User delete must NOT pass CALLER_IS_SYNCADAPTER=true",
                delUri.getQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER),
            )
            assertEquals("${RawContacts.CONTACT_ID} = ?", delSel)
            assertEquals(listOf("50"), delArgs?.toList())
            assertEquals(1, store.loadAll().size)

            // 5. Put back when WRITE_CONTACTS is denied preserves the soft-deleted backup!
            shadowApp.denyPermissions(Manifest.permission.WRITE_CONTACTS)
            val storedDeleted = store.loadAll().single()
            assertEquals(-1L, repo.putBackPerson(storedDeleted))
            assertEquals("Deleted backup must be preserved when restore fails", 1, store.loadAll().size)
        } finally {
            store.close()
        }
    }

    @Test
    fun loadActivitySummaryUsesFilteredProviderQueriesInsteadOfFullTableScans() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_SMS)

        val fakeCallLog = RecordingCallLogProvider()
        val fakeMmsSms = RecordingMmsSmsProvider()
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, fakeCallLog)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("mms-sms", fakeMmsSms)

        val store = PeopleDeletedStore(app, dbName = "test_people_activity_filter.db")
        try {
            val repo = AndroidPeopleRepository(app, store)
            val anna = Person(
                id = 1L,
                name = "Anna Weber",
                phones = listOf(
                    LabeledValue(id = 10L, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true),
                ),
            )
            val summary = repo.loadActivitySummary(anna)
            assertEquals(1_700_000_123_000L, summary.lastCallMillis)
            assertTrue(summary.lastCallMissed)
            assertEquals(1_700_000_456_000L, summary.lastMessageMillis)

            // Assert CallLog was queried via CONTENT_FILTER_URI with limit=1 (never unfiltered CONTENT_URI).
            assertEquals(1, fakeCallLog.queriedUris.size)
            val callUri = fakeCallLog.queriedUris.single()
            assertTrue(
                "Expected CallLog CONTENT_FILTER_URI, got $callUri",
                callUri.toString().startsWith(CallLog.Calls.CONTENT_FILTER_URI.toString()),
            )
            assertEquals("1", callUri.getQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY))

            // Assert SMS/MMS used canonical-addresses + threads?simple=true (never unfiltered Telephony.Sms).
            assertEquals(2, fakeMmsSms.queriedUris.size)
            assertEquals("content://mms-sms/canonical-addresses", fakeMmsSms.queriedUris[0].toString())
            assertTrue(fakeMmsSms.queriedUris[1].getQueryParameter("simple") == "true")
        } finally {
            store.close()
        }
    }

    private class RecordingContactsProvider : ContentProvider() {
        val appliedBatches = mutableListOf<ArrayList<ContentProviderOperation>>()
        val deletes = mutableListOf<Triple<Uri, String?, Array<out String>?>>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cursor = MatrixCursor(
                arrayOf(
                    Data._ID,
                    Data.RAW_CONTACT_ID,
                    Data.MIMETYPE,
                    Data.DATA1,
                    Data.DATA2,
                    Data.DATA3,
                    Data.IS_PRIMARY,
                    Data.IS_SUPER_PRIMARY,
                ),
            )
            // Aggregated contact 50 with RawContact 100 and RawContact 200.
            cursor.addRow(arrayOf<Any?>(1001L, 100L, StructuredName.CONTENT_ITEM_TYPE, "Anna Weber", null, null, 0, 0))
            cursor.addRow(arrayOf<Any?>(1002L, 100L, Phone.CONTENT_ITEM_TYPE, "+44 7700 900 412", Phone.TYPE_MOBILE, null, 1, 1))
            cursor.addRow(arrayOf<Any?>(1003L, 100L, StructuredPostal.CONTENT_ITEM_TYPE, "14 Fournier Street, E1 6QL", StructuredPostal.TYPE_HOME, null, 0, 0))
            cursor.addRow(arrayOf<Any?>(1004L, 100L, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE, "Existing note", null, null, 0, 0))
            cursor.addRow(arrayOf<Any?>(2002L, 200L, Phone.CONTENT_ITEM_TYPE, "+44 20 7946 0874", Phone.TYPE_WORK, null, 0, 0))
            return cursor
        }

        override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            appliedBatches.add(ArrayList(operations))
            return Array(operations.size) { ContentProviderResult(1) }
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            deletes.add(Triple(uri, selection, selectionArgs))
            return 2
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private class RecordingCallLogProvider : ContentProvider() {
        val queriedUris = mutableListOf<Uri>()
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            queriedUris.add(uri)
            val c = MatrixCursor(arrayOf(CallLog.Calls.DATE, CallLog.Calls.TYPE))
            c.addRow(arrayOf<Any>(1_700_000_123_000L, CallLog.Calls.MISSED_TYPE))
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private class RecordingMmsSmsProvider : ContentProvider() {
        val queriedUris = mutableListOf<Uri>()
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            queriedUris.add(uri)
            return if (uri.path == "/canonical-addresses") {
                MatrixCursor(arrayOf(BaseColumns._ID, "address")).apply {
                    addRow(arrayOf<Any>(7L, "+44 7700 900 412"))
                }
            } else {
                MatrixCursor(arrayOf(Telephony.Threads.DATE)).apply {
                    addRow(arrayOf<Any>(1_700_000_456_000L))
                }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private class InMemoryPeopleRepository(
        private val deletedStore: PeopleDeletedStore,
        initial: List<Person>,
    ) : PeopleRepository {
        private val active = initial.toMutableList()
        private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

        override fun loadActivePeople(): List<Person> = active.toList()
        override fun loadDeletedPeople(): List<Person> = deletedStore.loadAll()
        override fun loadPersonByUri(uri: Uri): Person? = active.firstOrNull()
        override fun loadActivitySummary(person: Person): PersonActivitySummary = PersonActivitySummary()

        override fun savePerson(draft: PersonDraft): Long {
            val cleanName = draft.resolvedName
            val phones = PeopleFormatting.normalizeForSave(draft.phones, "Mobile")
            val emails = PeopleFormatting.normalizeForSave(draft.emails, "Home")
            val addresses = PeopleFormatting.normalizeForSave(draft.addresses, "Home")
            val existingIdx = draft.personId?.let { id -> active.indexOfFirst { it.id == id } } ?: -1
            return if (existingIdx >= 0) {
                val updated = active[existingIdx].copy(
                    name = cleanName,
                    firstName = draft.firstName.trim(),
                    lastName = draft.lastName.trim(),
                    company = draft.company.trim(),
                    birthday = draft.birthday.trim(),
                    phones = phones,
                    emails = emails,
                    addresses = addresses,
                    note = draft.note.trim(),
                )
                active[existingIdx] = updated
                updated.id
            } else {
                val id = nextId++
                active.add(
                    Person(
                        id = id,
                        rawContactId = id,
                        name = cleanName,
                        firstName = draft.firstName.trim(),
                        lastName = draft.lastName.trim(),
                        company = draft.company.trim(),
                        birthday = draft.birthday.trim(),
                        phones = phones,
                        emails = emails,
                        addresses = addresses,
                        note = draft.note.trim(),
                    ),
                )
                id
            }
        }

        override fun setPreferredPhone(person: Person, phoneIndex: Int) {
            val idx = active.indexOfFirst { it.id == person.id }
            if (idx < 0) return
            val updatedPhones = active[idx].phones.mapIndexed { i, p -> p.copy(isPrimary = i == phoneIndex) }
            active[idx] = active[idx].copy(phones = updatedPhones)
        }

        override fun setStarred(person: Person, starred: Boolean) {
            val idx = active.indexOfFirst { it.id == person.id }
            if (idx < 0) return
            active[idx] = active[idx].copy(starred = starred)
        }

        override fun softDeletePerson(person: Person, nowMillis: Long): Long {
            active.removeAll { it.id == person.id }
            return deletedStore.insert(person, nowMillis)
        }

        override fun putBackPerson(deletedPerson: Person): Long {
            val id = savePerson(
                PersonDraft(
                    name = deletedPerson.name,
                    phones = deletedPerson.phones,
                    emails = deletedPerson.emails,
                    addresses = deletedPerson.addresses,
                    note = deletedPerson.note,
                ),
            )
            deletedStore.remove(deletedPerson.id)
            return id
        }

        override fun eraseAllDeleted(): Int = deletedStore.clearAll()
    }

    @Test
    fun legacyPeopleDeletedDb_migratesOnceAndIsIdempotent() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.deleteDatabase(PeopleDeletedStore.DB_NAME)
        val legacyFile = ctx.getDatabasePath(PeopleDeletedStore.LEGACY_DB_NAME)
        legacyFile.parentFile?.mkdirs()
        PeopleDeletedStore(ctx, PeopleDeletedStore.LEGACY_DB_NAME).use { it.writableDatabase }
        assertTrue(legacyFile.exists())
        PeopleDeletedStore(ctx).use { it.readableDatabase }
        assertFalse(legacyFile.exists())
        assertTrue(ctx.getDatabasePath(PeopleDeletedStore.DB_NAME).exists())
    }
}
