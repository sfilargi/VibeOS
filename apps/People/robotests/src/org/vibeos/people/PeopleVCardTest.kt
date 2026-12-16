/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.app.Application
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.ArrayList
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/**
 * End-to-end Robolectric tests for RamsPeople vCard import, export, iPhone vCard 3.0
 * compatibility, vCard 2.1 QP/CHARSET, vCard 4.0, batching/cancellation, and Open-with UI flows.
 * Uses only synthetic fixtures (no real personal data).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PeopleVCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    // Valid 1x1 transparent PNG (67 bytes) for synthetic inline PHOTO tests.
    private val samplePngBase64 =
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    private val samplePngBytes = Base64.decode(samplePngBase64, Base64.DEFAULT)

    @Test
    fun iphoneVCard30FixtureImportsAllFieldsAndLabelsAccurately() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recorder = BatchRecordingContactsProvider()
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, recorder)

        val foldedPhoto = samplePngBase64.chunked(32).joinToString("\r\n ")
        val iphoneVcf = buildString {
            append("BEGIN:VCARD\r\n")
            append("VERSION:3.0\r\n")
            append("PRODID:-//Apple Inc.//iPhone OS 18.0//EN\r\n")
            append("N:Weber;Anna;Marie;Dr.;Jr.\r\n")
            append("FN:Dr. Anna Weber\r\n")
            append("X-PHONETIC-FIRST-NAME:Ahna\r\n")
            append("X-PHONETIC-MIDDLE-NAME:Mahree\r\n")
            append("X-PHONETIC-LAST-NAME:Vayber\r\n")
            append("NICKNAME:Annie\r\n")
            append("ORG:Sample Studio;Design\r\n")
            append("TITLE:Principal\r\n")
            append("item1.TEL;type=pref:+44 7700 900 412\r\n")
            append("item1.X-ABLabel:_\$!<Mobile>!\$_\r\n")
            append("item2.TEL:+44 20 7946 0874\r\n")
            append("item2.X-ABLabel:Direct Line\r\n")
            append("item3.EMAIL;type=INTERNET:anna@example.test\r\n")
            append("item3.X-ABLabel:Studio\r\n")
            append("EMAIL;type=INTERNET;type=HOME:home@example.test\r\n")
            append("EMAIL;type=INTERNET:plain@example.test\r\n")
            append("item4.ADR;type=pref:;;14 Sample Street;London;;E1 6QL;United Kingdom\r\n")
            append("item4.X-ABLabel:_\$!<Home>!\$_\r\n")
            append("item5.ADR:;;99 Workshop Lane;Berlin;;10115;Germany\r\n")
            append("item5.X-ABLabel:Workshop\r\n")
            append("item6.URL:https://example.test/anna\r\n")
            append("item6.X-ABLabel:_\$!<HomePage>!\$_\r\n")
            append("item7.URL:https://example.test/work\r\n")
            append("item7.X-ABLabel:Portfolio\r\n")
            append("PHOTO;ENCODING=b;TYPE=PNG:").append(foldedPhoto).append("\r\n")
            append("BDAY;X-APPLE-OMIT-YEAR=1604:1604-05-14\r\n")
            append("item8.X-ABDATE;type=pref:2018-09-22\r\n")
            append("item8.X-ABLabel:_\$!<Anniversary>!\$_\r\n")
            append("item9.X-ABRELATEDNAMES:Jonas Berg\r\n")
            append("item9.X-ABLabel:_\$!<Spouse>!\$_\r\n")
            append("X-SOCIALPROFILE;type=twitter;x-user=annatest:https://twitter.com/annatest\r\n")
            append("X-SOCIALPROFILE;type=instagram;x-user=annatest:x-apple:annatest\r\n")
            append("NOTE:Prefers messages before 10:00.\\nSecond line.\r\n")
            append("X-ABUID:11111111-2222-3333-4444-555555555555:ABPerson\r\n")
            append("X-UNKNOWN-FUTURE-FIELD:should be ignored cleanly\r\n")
            append("END:VCARD\r\n")
        }

        val result = VCardEngine.importStream(
            resolver = app.contentResolver,
            input = ByteArrayInputStream(iphoneVcf.toByteArray(StandardCharsets.UTF_8)),
            totalHint = 1,
        )

        assertEquals(1, result.importedCount)
        assertEquals(0, result.failedCount)
        assertFalse(result.cancelled)

        val allOps = recorder.batches.flatten()
        // 1. RawContact inserted into local device account (null account name/type).
        val rawContactOp = allOps.first { it.uri == RawContacts.CONTENT_URI }
        val rawValues = extractValues(rawContactOp)
        assertNull(rawValues.getAsString(RawContacts.ACCOUNT_NAME))
        assertNull(rawValues.getAsString(RawContacts.ACCOUNT_TYPE))

        val dataRows = allOps.filter { it.uri == Data.CONTENT_URI }.map { extractValues(it) }

        // 2. Structured name + phonetic names.
        val nameRow = dataRows.single { it.getAsString(Data.MIMETYPE) == StructuredName.CONTENT_ITEM_TYPE }
        assertEquals("Dr. Anna Weber", nameRow.getAsString(StructuredName.DISPLAY_NAME))
        assertEquals("Anna", nameRow.getAsString(StructuredName.GIVEN_NAME))
        assertEquals("Weber", nameRow.getAsString(StructuredName.FAMILY_NAME))
        assertEquals("Ahna", nameRow.getAsString(StructuredName.PHONETIC_GIVEN_NAME))
        assertEquals("Mahree", nameRow.getAsString(StructuredName.PHONETIC_MIDDLE_NAME))
        assertEquals("Vayber", nameRow.getAsString(StructuredName.PHONETIC_FAMILY_NAME))

        // 3. Nickname, Org + Title, Note with unescaped newline.
        val nickRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Nickname.CONTENT_ITEM_TYPE }
        assertEquals("Annie", nickRow.getAsString(Nickname.NAME))

        val orgRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Organization.CONTENT_ITEM_TYPE }
        assertEquals("Sample Studio", orgRow.getAsString(Organization.COMPANY))
        assertEquals("Design", orgRow.getAsString(Organization.DEPARTMENT))
        assertEquals("Principal", orgRow.getAsString(Organization.TITLE))

        val noteRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Note.CONTENT_ITEM_TYPE }
        assertEquals("Prefers messages before 10:00.\nSecond line.", noteRow.getAsString(Note.NOTE))

        // 4. Phones with itemN.X-ABLabel (Apple standard + custom label + pref primary).
        val phoneRows = dataRows.filter { it.getAsString(Data.MIMETYPE) == Phone.CONTENT_ITEM_TYPE }
        assertEquals(2, phoneRows.size)
        val mobilePhone = phoneRows.single { it.getAsString(Phone.NUMBER) == "+44 7700 900 412" }
        assertEquals(Phone.TYPE_MOBILE, mobilePhone.getAsInteger(Phone.TYPE))
        assertEquals(1, mobilePhone.getAsInteger(Data.IS_SUPER_PRIMARY))
        val customPhone = phoneRows.single { it.getAsString(Phone.NUMBER) == "+44 20 7946 0874" }
        assertEquals(Phone.TYPE_CUSTOM, customPhone.getAsInteger(Phone.TYPE))
        assertEquals("Direct Line", customPhone.getAsString(Phone.LABEL))

        // 5. Emails: Studio custom label, Home standard, plain INTERNET -> OTHER (never label "INTERNET").
        val emailRows = dataRows.filter { it.getAsString(Data.MIMETYPE) == Email.CONTENT_ITEM_TYPE }
        assertEquals(3, emailRows.size)
        val studioEmail = emailRows.single { it.getAsString(Email.ADDRESS) == "anna@example.test" }
        assertEquals(Email.TYPE_CUSTOM, studioEmail.getAsInteger(Email.TYPE))
        assertEquals("Studio", studioEmail.getAsString(Email.LABEL))
        val homeEmail = emailRows.single { it.getAsString(Email.ADDRESS) == "home@example.test" }
        assertEquals(Email.TYPE_HOME, homeEmail.getAsInteger(Email.TYPE))
        val plainEmail = emailRows.single { it.getAsString(Email.ADDRESS) == "plain@example.test" }
        assertEquals(Email.TYPE_OTHER, plainEmail.getAsInteger(Email.TYPE))
        assertNull(plainEmail.getAsString(Email.LABEL))

        // 6. Postal addresses with Apple standard & custom labels + structured fields.
        val postalRows = dataRows.filter { it.getAsString(Data.MIMETYPE) == StructuredPostal.CONTENT_ITEM_TYPE }
        assertEquals(2, postalRows.size)
        val homeAddr = postalRows.single { it.getAsString(StructuredPostal.CITY) == "London" }
        assertEquals(StructuredPostal.TYPE_HOME, homeAddr.getAsInteger(StructuredPostal.TYPE))
        assertEquals("14 Sample Street", homeAddr.getAsString(StructuredPostal.STREET))
        assertEquals("E1 6QL", homeAddr.getAsString(StructuredPostal.POSTCODE))
        val workshopAddr = postalRows.single { it.getAsString(StructuredPostal.CITY) == "Berlin" }
        assertEquals(StructuredPostal.TYPE_CUSTOM, workshopAddr.getAsInteger(StructuredPostal.TYPE))
        assertEquals("Workshop", workshopAddr.getAsString(StructuredPostal.LABEL))

        // 7. Websites (itemN.URL + X-SOCIALPROFILE URL).
        val webRows = dataRows.filter { it.getAsString(Data.MIMETYPE) == Website.CONTENT_ITEM_TYPE }
        assertEquals(3, webRows.size)
        val homepage = webRows.single { it.getAsString(Website.URL) == "https://example.test/anna" }
        assertEquals(Website.TYPE_HOMEPAGE, homepage.getAsInteger(Website.TYPE))
        val portfolio = webRows.single { it.getAsString(Website.URL) == "https://example.test/work" }
        assertEquals(Website.TYPE_CUSTOM, portfolio.getAsInteger(Website.TYPE))
        assertEquals("Portfolio", portfolio.getAsString(Website.LABEL))
        val twitter = webRows.single { it.getAsString(Website.URL) == "https://twitter.com/annatest" }
        assertEquals(Website.TYPE_CUSTOM, twitter.getAsInteger(Website.TYPE))
        assertEquals("Twitter", twitter.getAsString(Website.LABEL))

        // 8. X-SOCIALPROFILE handle -> IM with custom protocol.
        val imRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Im.CONTENT_ITEM_TYPE }
        assertEquals("annatest", imRow.getAsString(Im.DATA))
        assertEquals(Im.PROTOCOL_CUSTOM, imRow.getAsInteger(Im.PROTOCOL))
        assertEquals("Instagram", imRow.getAsString(Im.CUSTOM_PROTOCOL))

        // 9. Inline base64 folded PHOTO decoded cleanly.
        val photoRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Photo.CONTENT_ITEM_TYPE }
        assertArrayEquals(samplePngBytes, photoRow.getAsByteArray(Photo.PHOTO))

        // 10. BDAY no-year (X-APPLE-OMIT-YEAR=1604 -> --05-14) + X-ABDATE Anniversary.
        val eventRows = dataRows.filter { it.getAsString(Data.MIMETYPE) == Event.CONTENT_ITEM_TYPE }
        assertEquals(2, eventRows.size)
        val birthday = eventRows.single { it.getAsInteger(Event.TYPE) == Event.TYPE_BIRTHDAY }
        assertEquals("--05-14", birthday.getAsString(Event.START_DATE))
        val anniversary = eventRows.single { it.getAsInteger(Event.TYPE) == Event.TYPE_ANNIVERSARY }
        assertEquals("2018-09-22", anniversary.getAsString(Event.START_DATE))

        // 11. X-ABRELATEDNAMES -> Relation TYPE_SPOUSE.
        val relRow = dataRows.single { it.getAsString(Data.MIMETYPE) == Relation.CONTENT_ITEM_TYPE }
        assertEquals("Jonas Berg", relRow.getAsString(Relation.NAME))
        assertEquals(Relation.TYPE_SPOUSE, relRow.getAsInteger(Relation.TYPE))
    }

    @Test
    fun vCard21QuotedPrintableAndVCard40NoYearAndDataPhotoParseCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recorder = BatchRecordingContactsProvider()
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, recorder)

        val mixedVcf = buildString {
            // vCard 2.1 with UTF-8 quoted-printable umlaut
            append("BEGIN:VCARD\r\n")
            append("VERSION:2.1\r\n")
            append("N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:M=C3=BCller;Lukas;;;\r\n")
            append("FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:Lukas M=C3=BCller\r\n")
            append("TEL;CELL:+49 170 5550100\r\n")
            append("END:VCARD\r\n")
            // vCard 4.0 with --MMDD birthday, tel: URI, and data: URI photo
            append("BEGIN:VCARD\r\n")
            append("VERSION:4.0\r\n")
            append("FN:Maya Lin\r\n")
            append("N:Lin;Maya;;;\r\n")
            append("TEL;TYPE=cell:tel:+1-555-0199\r\n")
            append("BDAY:--0704\r\n")
            append("PHOTO:data:image/png;base64,").append(samplePngBase64).append("\r\n")
            append("END:VCARD\r\n")
        }

        val result = VCardEngine.importStream(
            resolver = app.contentResolver,
            input = ByteArrayInputStream(mixedVcf.toByteArray(StandardCharsets.UTF_8)),
            totalHint = 2,
        )

        assertEquals(2, result.importedCount)
        assertEquals(0, result.failedCount)

        val dataRows = recorder.batches.flatten()
            .filter { it.uri == Data.CONTENT_URI }
            .map { extractValues(it) }
        val names = dataRows
            .filter { it.getAsString(Data.MIMETYPE) == StructuredName.CONTENT_ITEM_TYPE }
            .map { it.getAsString(StructuredName.DISPLAY_NAME) }
        assertTrue("Expected decoded UTF-8 QP name, got $names", "Lukas Müller" in names)
        assertTrue("Expected vCard 4.0 name, got $names", "Maya Lin" in names)

        val bday = dataRows.single {
            it.getAsString(Data.MIMETYPE) == Event.CONTENT_ITEM_TYPE &&
                it.getAsInteger(Event.TYPE) == Event.TYPE_BIRTHDAY
        }
        assertEquals("--07-04", bday.getAsString(Event.START_DATE))

        val photo = dataRows.single { it.getAsString(Data.MIMETYPE) == Photo.CONTENT_ITEM_TYPE }
        assertArrayEquals(samplePngBytes, photo.getAsByteArray(Photo.PHOTO))
    }

    @Test
    fun largeImportBatchesSafelyWithoutSilentMergeAndSupportsCancellation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recorder = BatchRecordingContactsProvider()
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, recorder)

        // 150 contacts (with intentional duplicate names: stock adds contacts, no silent merge).
        val sb = StringBuilder()
        repeat(150) { i ->
            val displayName = if (i % 2 == 0) "Duplicate Person" else "Person $i"
            sb.append("BEGIN:VCARD\r\n")
            sb.append("VERSION:3.0\r\n")
            sb.append("FN:").append(displayName).append("\r\n")
            sb.append("TEL;TYPE=CELL:+1555").append(String.format("%07d", i)).append("\r\n")
            sb.append("EMAIL;TYPE=HOME:user").append(i).append("@example.test\r\n")
            sb.append("END:VCARD\r\n")
        }
        val payload = sb.toString().toByteArray(StandardCharsets.UTF_8)

        val fullResult = VCardEngine.importStream(
            resolver = app.contentResolver,
            input = ByteArrayInputStream(payload),
            totalHint = 150,
        )
        assertEquals(150, fullResult.importedCount)
        assertEquals(0, fullResult.failedCount)
        assertTrue("Expected multiple batches for 150 contacts", recorder.batches.size > 1)
        assertTrue(
            "No batch may exceed MAX_BATCH_OPS (${VCardEngine.MAX_BATCH_OPS})",
            recorder.batches.all { it.size <= VCardEngine.MAX_BATCH_OPS },
        )

        // Cancellation stops early.
        recorder.batches.clear()
        var seen = 0
        val cancelResult = VCardEngine.importStream(
            resolver = app.contentResolver,
            input = ByteArrayInputStream(payload),
            totalHint = 150,
            isCancelled = { seen >= 5 },
            onProgress = { processed, _, _ -> seen = processed },
        )
        assertTrue(cancelResult.cancelled)
        assertTrue("Cancelled import must stop well before 150", seen <= 6)
    }

    @Test
    fun shareSingleContactWritesVCard30AndRoundTripsCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recorder = BatchRecordingContactsProvider()
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, recorder)

        val person = Person(
            id = -1L,
            name = "Anna Weber",
            phones = listOf(LabeledValue(value = "+44 7700 900 412", kind = "Mobile", isPrimary = true)),
            emails = listOf(LabeledValue(value = "anna@example.test", kind = "Work")),
            addresses = listOf(LabeledValue(value = "14 Sample Street, E1 6QL", kind = "Home")),
            note = "Studio contact",
        )
        val file = VCardEngine.exportSingleContactToCacheFile(app, person)
        assertTrue(file != null && file.exists())
        assertEquals("Anna_Weber.vcf", file!!.name)
        val text = file.readText(StandardCharsets.UTF_8)
        assertTrue(text.contains("VERSION:3.0"))
        assertTrue(text.contains("FN:Anna Weber"))

        val reimported = VCardEngine.importStream(
            resolver = app.contentResolver,
            input = ByteArrayInputStream(text.toByteArray(StandardCharsets.UTF_8)),
            totalHint = 1,
        )
        assertEquals(1, reimported.importedCount)
        assertEquals(0, reimported.failedCount)
    }

    @Test
    fun openWithUriExtractionAndPeopleAppImportConfirmFlowWork() {
        val sampleUri = Uri.parse("content://org.vibeos.files/contacts.vcf")
        assertEquals(sampleUri, VCardImportActivity.extractVCardUri(Intent(Intent.ACTION_VIEW, sampleUri)))
        assertEquals(
            sampleUri,
            VCardImportActivity.extractVCardUri(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/x-vcard"
                    putExtra(Intent.EXTRA_STREAM, sampleUri)
                },
            ),
        )
        assertEquals(
            sampleUri,
            VCardImportActivity.extractVCardUri(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/vcard"
                    clipData = ClipData.newRawUri("contacts.vcf", sampleUri)
                },
            ),
        )

        var startedImport: VCardInspection? = null
        val inspection = VCardInspection(
            uri = sampleUri,
            displayName = "iPhone_Contacts.vcf",
            mimeType = "text/vcard",
            entryCount = 12,
            firstVersion = VCardVersionHint.V30,
        )
        val emptyRepo = object : PeopleRepository {
            override fun loadActivePeople(): List<Person> = emptyList()
            override fun loadDeletedPeople(): List<Person> = emptyList()
            override fun loadPersonByUri(uri: Uri): Person? = null
            override fun loadActivitySummary(person: Person): PersonActivitySummary = PersonActivitySummary()
            override fun savePerson(draft: PersonDraft): Long = -1L
            override fun setPreferredPhone(person: Person, phoneIndex: Int) = Unit
            override fun softDeletePerson(person: Person, nowMillis: Long): Long = -1L
            override fun putBackPerson(deletedPerson: Person): Long = -1L
            override fun eraseAllDeleted(): Int = 0
        }

        composeRule.setContent {
            PeopleApp(
                repository = emptyRepo,
                pendingImportUri = sampleUri,
                onInspectVCardUri = { inspection },
                onStartVCardImport = { startedImport = it },
                onRequestImportFromFile = {},
                ioDispatcher = Dispatchers.Unconfined,
            )
        }

        composeRule.onNodeWithText("Import 12 people from iPhone_Contacts.vcf?").assertIsDisplayed()
        composeRule.onNode(hasText("Import") and hasClickAction()).performClick()
        assertEquals(inspection, startedImport)
    }

    @Test
    fun pendingImportUriConsumedAfterAsyncInspectionDoesNotCancelEffect() {
        val sampleUri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2Fcontacts.vcf")
        val inspection = VCardInspection(
            uri = sampleUri,
            displayName = "contacts.vcf",
            mimeType = "text/x-vcard",
            entryCount = 3,
            firstVersion = VCardVersionHint.V30,
        )
        val emptyRepo = object : PeopleRepository {
            override fun loadActivePeople(): List<Person> = emptyList()
            override fun loadDeletedPeople(): List<Person> = emptyList()
            override fun loadPersonByUri(uri: Uri): Person? = null
            override fun loadActivitySummary(person: Person): PersonActivitySummary = PersonActivitySummary()
            override fun savePerson(draft: PersonDraft): Long = -1L
            override fun setPreferredPhone(person: Person, phoneIndex: Int) = Unit
            override fun softDeletePerson(person: Person, nowMillis: Long): Long = -1L
            override fun putBackPerson(deletedPerson: Person): Long = -1L
            override fun eraseAllDeleted(): Int = 0
        }

        val pendingUriState = mutableStateOf<Uri?>(sampleUri)
        var consumedCount = 0

        composeRule.setContent {
            PeopleApp(
                repository = emptyRepo,
                pendingImportUri = pendingUriState.value,
                onConsumePendingImport = {
                    pendingUriState.value = null
                    consumedCount++
                },
                onInspectVCardUri = {
                    // Yield on Dispatchers.IO so recomposition happens while inspection runs.
                    Thread.sleep(25)
                    inspection
                },
                ioDispatcher = Dispatchers.IO,
            )
        }

        // Simulate DocumentsUI returning RESULT_OK after tapping the file name.
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeRule.onNodeWithText("Import 3 people from contacts.vcf?").assertIsDisplayed()
                consumedCount == 1
            }.getOrDefault(false)
        }
        assertNull("pendingImportUri should be cleared once consumed", pendingUriState.value)
    }

    private fun extractValues(op: ContentProviderOperation): ContentValues {
        val fakeResults = Array(512) { idx ->
            ContentProviderResult(Uri.parse("content://com.android.contacts/raw_contacts/${idx + 1}"))
        }
        return op.resolveValueBackReferences(fakeResults, fakeResults.size) ?: ContentValues()
    }

    private class BatchRecordingContactsProvider : ContentProvider() {
        val batches = mutableListOf<ArrayList<ContentProviderOperation>>()

        override fun onCreate(): Boolean = true
        override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            batches.add(ArrayList(operations))
            return Array(operations.size) { idx ->
                ContentProviderResult(Uri.parse("content://com.android.contacts/raw_contacts/${idx + 1}"))
            }
        }
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
