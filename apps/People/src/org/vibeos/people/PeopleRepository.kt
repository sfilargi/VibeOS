/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.BaseColumns
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Repository abstraction for People so UI flows and host tests run the same logic cleanly. */
interface PeopleRepository {
    fun loadActivePeople(): List<Person>
    fun loadDeletedPeople(): List<Person>
    fun loadPersonByUri(uri: Uri): Person?
    fun loadActivitySummary(person: Person): PersonActivitySummary
    fun savePerson(draft: PersonDraft): Long
    fun setPreferredPhone(person: Person, phoneIndex: Int)
    fun setStarred(person: Person, starred: Boolean) {}
    fun loadTimeline(
        person: Person,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<PersonTimelineEntry> = emptyList()
    fun softDeletePerson(person: Person, nowMillis: Long = System.currentTimeMillis()): Long
    fun putBackPerson(deletedPerson: Person): Long
    fun eraseAllDeleted(): Int
}

/**
 * Production [PeopleRepository] backed by AOSP [ContactsContract], [CallLog.Calls],
 * [Telephony.Sms], and [PeopleDeletedStore].
 */
class AndroidPeopleRepository(
    private val context: Context,
    private val deletedStore: PeopleDeletedStore = PeopleDeletedStore(context),
) : PeopleRepository {

    private val resolver = context.contentResolver

    override fun loadActivePeople(): List<Person> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()

        val projection = arrayOf(
            Data._ID,
            Data.CONTACT_ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.STARRED,
            Data.RAW_CONTACT_ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
            Data.IS_SUPER_PRIMARY,
        )
        val selection = "${Data.MIMETYPE} IN (?, ?, ?, ?, ?, ?, ?)"
        val selectionArgs = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE,
            Phone.CONTENT_ITEM_TYPE,
            Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE,
            Event.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE,
        )

        val builders = LinkedHashMap<Long, MutablePersonBuilder>()
        runCatching {
            resolver.query(
                Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Data.CONTACT_ID} ASC, ${Data._ID} ASC",
            )
        }.getOrNull()?.use { cursor ->
            val dataIdCol = cursor.getColumnIndexOrThrow(Data._ID)
            val contactIdCol = cursor.getColumnIndexOrThrow(Data.CONTACT_ID)
            val lookupCol = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
            val starredCol = cursor.getColumnIndex(ContactsContract.Contacts.STARRED)
            val rawIdCol = cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID)
            val displayCol = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            val mimeCol = cursor.getColumnIndexOrThrow(Data.MIMETYPE)
            val data1Col = cursor.getColumnIndexOrThrow(Data.DATA1)
            val data2Col = cursor.getColumnIndexOrThrow(Data.DATA2)
            val data3Col = cursor.getColumnIndexOrThrow(Data.DATA3)
            val primaryCol = cursor.getColumnIndexOrThrow(Data.IS_SUPER_PRIMARY)

            while (cursor.moveToNext()) {
                val contactId = cursor.getLong(contactIdCol)
                val builder = builders.getOrPut(contactId) {
                    MutablePersonBuilder(
                        contactId = contactId,
                        lookupKey = cursor.getString(lookupCol),
                        rawContactId = cursor.getLong(rawIdCol),
                        displayName = cursor.getString(displayCol).orEmpty(),
                        starred = starredCol >= 0 && cursor.getInt(starredCol) != 0,
                    )
                }
                if (builder.rawContactId == null) {
                    builder.rawContactId = cursor.getLong(rawIdCol)
                }
                val dataId = cursor.getLong(dataIdCol)
                val mime = cursor.getString(mimeCol).orEmpty()
                val value = cursor.getString(data1Col).orEmpty().trim()
                val data2Str = cursor.getString(data2Col).orEmpty().trim()
                val type = data2Str.toIntOrNull() ?: 0
                val label = cursor.getString(data3Col).orEmpty().trim()
                val isPrimary = cursor.getInt(primaryCol) != 0

                when (mime) {
                    StructuredName.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty()) builder.structuredName = value
                        if (data2Str.isNotEmpty() && builder.firstName.isEmpty()) builder.firstName = data2Str
                        if (label.isNotEmpty() && builder.lastName.isEmpty()) builder.lastName = label
                    }
                    Phone.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty()) {
                            builder.phones.add(
                                LabeledValue(
                                    id = dataId,
                                    value = value,
                                    kind = resolvePhoneKind(type, label),
                                    isPrimary = isPrimary,
                                ),
                            )
                        }
                    }
                    Email.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty()) {
                            builder.emails.add(
                                LabeledValue(
                                    id = dataId,
                                    value = value,
                                    kind = resolveEmailKind(type, label),
                                ),
                            )
                        }
                    }
                    StructuredPostal.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty()) {
                            builder.addresses.add(
                                LabeledValue(
                                    id = dataId,
                                    value = value,
                                    kind = resolveAddressKind(type, label),
                                ),
                            )
                        }
                    }
                    Organization.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty() && builder.company.isEmpty()) {
                            builder.company = value
                        }
                    }
                    Event.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty() && type == Event.TYPE_BIRTHDAY && builder.birthday.isEmpty()) {
                            builder.birthday = value
                        }
                    }
                    Note.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty() && builder.note.isEmpty()) {
                            builder.note = value
                        }
                    }
                }
            }
        }

        return builders.values
            .map { it.build() }
            .filter { it.name.isNotBlank() }
    }

    override fun loadDeletedPeople(): List<Person> = deletedStore.loadAll()

    override fun loadPersonByUri(uri: Uri): Person? {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
        val lookedUp = runCatching {
            ContactsContract.Contacts.lookupContact(resolver, uri)
        }.getOrNull()
        val resolvedUri = lookedUp ?: if (
            uri.scheme == ContentResolver.SCHEME_CONTENT &&
            uri.authority == ContactsContract.AUTHORITY
        ) {
            uri
        } else {
            return null
        }
        val contactId = runCatching { ContentUris.parseId(resolvedUri) }.getOrNull()
        val people = loadActivePeople()
        if (contactId != null && contactId > 0L) {
            people.firstOrNull { it.id == contactId }?.let { return it }
            people.firstOrNull { it.rawContactId == contactId }?.let { return it }
        }
        return null
    }

    override fun loadActivitySummary(person: Person): PersonActivitySummary {
        val numbers = person.phones.map { it.value.trim() }.filter { it.isNotEmpty() }.distinct()
        if (numbers.isEmpty()) return PersonActivitySummary()

        var lastCallMillis: Long? = null
        var lastCallMissed = false
        if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
            for (number in numbers) {
                val filterUri = Uri.withAppendedPath(CallLog.Calls.CONTENT_FILTER_URI, Uri.encode(number))
                    .buildUpon()
                    .appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "1")
                    .build()
                runCatching {
                    resolver.query(
                        filterUri,
                        arrayOf(CallLog.Calls.DATE, CallLog.Calls.TYPE),
                        null,
                        null,
                        "${CallLog.Calls.DATE} DESC",
                    )
                }.getOrNull()?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val dateCol = cursor.getColumnIndex(CallLog.Calls.DATE)
                        val typeCol = cursor.getColumnIndex(CallLog.Calls.TYPE)
                        if (dateCol >= 0) {
                            val date = cursor.getLong(dateCol)
                            if (lastCallMillis == null || date > lastCallMillis!!) {
                                lastCallMillis = date
                                lastCallMissed = typeCol >= 0 && cursor.getInt(typeCol) == CallLog.Calls.MISSED_TYPE
                            }
                        }
                    }
                }
            }
        }

        val lastMessageMillis = if (hasPermission(Manifest.permission.READ_SMS)) {
            queryLastMessageMillis(numbers)
        } else {
            null
        }

        return PersonActivitySummary(
            lastCallMillis = lastCallMillis,
            lastCallMissed = lastCallMissed,
            lastMessageMillis = lastMessageMillis,
        )
    }

    private fun queryLastMessageMillis(numbers: List<String>): Long? {
        // Fast path: match phone numbers in canonical_addresses via SQLite PHONE_NUMBERS_EQUAL,
        // then fetch only the matching 1-to-1 thread row(s) from threads?simple=true (ordered DESC).
        val canonicalSelection = numbers.joinToString(" OR ") {
            "address = ? OR PHONE_NUMBERS_EQUAL(address, ?)"
        }
        val canonicalArgs = numbers.flatMap { listOf(it, it) }.toTypedArray()
        val canonicalResult = runCatching {
            resolver.query(
                CANONICAL_ADDRESSES_URI,
                arrayOf(BaseColumns._ID),
                canonicalSelection,
                canonicalArgs,
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(BaseColumns._ID).let { if (it >= 0) it else 0 }
                val ids = LinkedHashSet<String>()
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    if (id > 0L) ids.add(id.toString())
                }
                ids.toList()
            }
        }.getOrNull()

        if (canonicalResult != null) {
            if (canonicalResult.isEmpty()) return null
            val placeholders = canonicalResult.joinToString(",") { "?" }
            var best: Long? = null
            runCatching {
                resolver.query(
                    SIMPLE_THREADS_URI,
                    arrayOf(Telephony.Threads.DATE),
                    "${Telephony.Threads.RECIPIENT_IDS} IN ($placeholders)",
                    canonicalResult.toTypedArray(),
                    null,
                )
            }.getOrNull()?.use { cursor ->
                val dateCol = cursor.getColumnIndex(Telephony.Threads.DATE).let { if (it >= 0) it else 0 }
                while (cursor.moveToNext()) {
                    val date = cursor.getLong(dateCol)
                    if (date > 0L && (best == null || date > best!!)) {
                        best = date
                    }
                }
            }
            return best
        }

        // Fallback when canonical-addresses is unavailable: use MmsSms provider's per-phone filter URI
        // so SQLite still filters by phone number instead of full-scanning Telephony.Sms.
        var best: Long? = null
        for (number in numbers) {
            val byPhoneUri = Uri.withAppendedPath(
                Telephony.MmsSms.CONTENT_FILTER_BYPHONE_URI,
                Uri.encode(number),
            )
            runCatching {
                resolver.query(
                    byPhoneUri,
                    arrayOf(Telephony.MmsSms.TYPE_DISCRIMINATOR_COLUMN, Telephony.Sms.DATE),
                    null,
                    null,
                    null,
                )
            }.getOrNull()?.use { cursor ->
                val typeCol = cursor.getColumnIndex(Telephony.MmsSms.TYPE_DISCRIMINATOR_COLUMN)
                val dateCol = cursor.getColumnIndex(Telephony.Sms.DATE)
                if (dateCol >= 0) {
                    while (cursor.moveToNext()) {
                        val rawDate = cursor.getLong(dateCol)
                        if (rawDate <= 0L) continue
                        val isMms = typeCol >= 0 && cursor.getString(typeCol) == "mms"
                        val millis = if (isMms && rawDate < MMS_SECONDS_THRESHOLD) rawDate * 1000L else rawDate
                        if (best == null || millis > best!!) {
                            best = millis
                        }
                    }
                }
            }
        }
        return best
    }

    override fun savePerson(draft: PersonDraft): Long {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return -1L
        val cleanName = draft.resolvedName
        if (cleanName.isEmpty()) return -1L

        val phones = PeopleFormatting.normalizeForSave(draft.phones, defaultKind = "Mobile")
        val emails = PeopleFormatting.normalizeForSave(draft.emails, defaultKind = "Home")
        val addresses = PeopleFormatting.normalizeForSave(draft.addresses, defaultKind = "Home")
        val cleanCompany = draft.company.trim()
        val cleanBirthday = draft.birthday.trim()
        val cleanNote = draft.note.trim()

        val ops = ArrayList<ContentProviderOperation>()
        val existingRawId = draft.rawContactId
        val existingPersonId = draft.personId
        if (existingRawId == null && (existingPersonId == null || existingPersonId <= 0L)) {
            // Local phone contact (null account name/type — no cloud/Google sync required).
            ops.add(
                ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, null)
                    .withValue(RawContacts.ACCOUNT_NAME, null)
                    .build(),
            )
            addDataInsertOps(
                ops = ops,
                rawContactBackRef = 0,
                rawContactId = null,
                name = cleanName,
                firstName = draft.firstName.trim(),
                lastName = draft.lastName.trim(),
                phones = phones,
                emails = emails,
                addresses = addresses,
                company = cleanCompany,
                birthday = cleanBirthday,
                note = cleanNote,
            )
            val results = runCatching {
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            }.getOrNull() ?: return -1L
            val rawUri = results.firstOrNull()?.uri ?: return -1L
            val newRawId = runCatching { ContentUris.parseId(rawUri) }.getOrNull() ?: return -1L
            return findContactIdForRawContact(newRawId) ?: newRawId
        } else {
            val targetRawId = existingRawId
                ?: existingPersonId?.let { findFirstRawContactIdForContact(it) }
                ?: return -1L
            val existingRows = queryExistingDataRows(
                contactId = existingPersonId?.takeIf { it > 0L },
                rawContactId = targetRawId,
            )
            buildInPlaceUpdateOps(
                ops = ops,
                targetRawId = targetRawId,
                existingRows = existingRows,
                originalName = draft.originalName,
                cleanName = cleanName,
                phones = phones,
                emails = emails,
                addresses = addresses,
                cleanCompany = cleanCompany,
                cleanBirthday = cleanBirthday,
                cleanNote = cleanNote,
            )
            if (ops.isNotEmpty()) {
                val applied = runCatching {
                    resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                    true
                }.getOrDefault(false)
                if (!applied) return -1L
            }
            return existingPersonId ?: findContactIdForRawContact(targetRawId) ?: targetRawId
        }
    }

    override fun setStarred(person: Person, starred: Boolean) {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS) || person.id <= 0L) return
        val values = ContentValues().apply {
            put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
        }
        runCatching {
            resolver.update(
                ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person.id),
                values,
                null,
                null,
            )
        }
    }

    override fun loadTimeline(
        person: Person,
        nowMillis: Long,
        zone: ZoneId,
    ): List<PersonTimelineEntry> {
        val numbers = person.phones.map { it.value.trim() }.filter { it.isNotEmpty() }.distinct()
        if (numbers.isEmpty()) return emptyList()

        data class RawEvent(val millis: Long, val kind: TimelineEntryKind, val text: String)
        val raw = mutableListOf<RawEvent>()

        if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
            for (number in numbers) {
                val filterUri = Uri.withAppendedPath(CallLog.Calls.CONTENT_FILTER_URI, Uri.encode(number))
                    .buildUpon()
                    .appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "20")
                    .build()
                runCatching {
                    resolver.query(
                        filterUri,
                        arrayOf(CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.DURATION),
                        null,
                        null,
                        "${CallLog.Calls.DATE} DESC",
                    )
                }.getOrNull()?.use { cursor ->
                    val dateCol = cursor.getColumnIndex(CallLog.Calls.DATE)
                    val typeCol = cursor.getColumnIndex(CallLog.Calls.TYPE)
                    val durCol = cursor.getColumnIndex(CallLog.Calls.DURATION)
                    if (dateCol >= 0) {
                        while (cursor.moveToNext()) {
                            val date = cursor.getLong(dateCol)
                            val type = if (typeCol >= 0) cursor.getInt(typeCol) else CallLog.Calls.INCOMING_TYPE
                            val durSec = if (durCol >= 0) cursor.getLong(durCol) else 0L
                            val label = when {
                                type == CallLog.Calls.MISSED_TYPE -> "Missed call"
                                durSec >= 60L -> "Call \u00B7 ${(durSec + 30L) / 60L} min"
                                durSec > 0L -> "Call \u00B7 ${durSec} s"
                                else -> "Call"
                            }
                            raw.add(RawEvent(date, TimelineEntryKind.Call, label))
                        }
                    }
                }
            }
        }

        if (hasPermission(Manifest.permission.READ_SMS)) {
            val threadIds = queryThreadIdsForNumbers(numbers)
            if (threadIds.isNotEmpty()) {
                val placeholders = threadIds.joinToString(",") { "?" }
                runCatching {
                    resolver.query(
                        Telephony.Sms.CONTENT_URI,
                        arrayOf(Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.BODY),
                        "${Telephony.Sms.THREAD_ID} IN ($placeholders)",
                        threadIds.toTypedArray(),
                        "${Telephony.Sms.DATE} DESC",
                    )
                }.getOrNull()?.use { cursor ->
                    val dateCol = cursor.getColumnIndex(Telephony.Sms.DATE)
                    val typeCol = cursor.getColumnIndex(Telephony.Sms.TYPE)
                    val bodyCol = cursor.getColumnIndex(Telephony.Sms.BODY)
                    var count = 0
                    if (dateCol >= 0 && bodyCol >= 0) {
                        while (cursor.moveToNext() && count < 30) {
                            val body = cursor.getString(bodyCol).orEmpty().trim()
                            if (body.isEmpty()) continue
                            val date = cursor.getLong(dateCol)
                            val type = if (typeCol >= 0) cursor.getInt(typeCol) else Telephony.Sms.MESSAGE_TYPE_INBOX
                            val kind = if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                                TimelineEntryKind.IncomingMessage
                            } else {
                                TimelineEntryKind.OutgoingMessage
                            }
                            raw.add(RawEvent(date, kind, body))
                            count++
                        }
                    }
                }
            }
        }

        if (raw.isEmpty()) return emptyList()
        raw.sortBy { it.millis }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val weekdayFmt = DateTimeFormatter.ofPattern("EEEE", Locale.US)
        val dateFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
        val out = mutableListOf<PersonTimelineEntry>()
        var lastDay: String? = null
        for (ev in raw) {
            val dt = Instant.ofEpochMilli(ev.millis).atZone(zone)
            val d = dt.toLocalDate()
            val dayLabel = when {
                d.isEqual(today) -> "Today"
                d.isEqual(today.minusDays(1)) -> "Yesterday"
                d.isAfter(today.minusDays(7)) -> weekdayFmt.format(dt)
                else -> dateFmt.format(dt)
            }
            if (dayLabel != lastDay) {
                out.add(PersonTimelineEntry(TimelineEntryKind.Day, dayLabel))
                lastDay = dayLabel
            }
            out.add(PersonTimelineEntry(ev.kind, ev.text, timeFmt.format(dt)))
        }
        return out
    }

    private fun queryThreadIdsForNumbers(numbers: List<String>): List<String> {
        val canonicalSelection = numbers.joinToString(" OR ") {
            "address = ? OR PHONE_NUMBERS_EQUAL(address, ?)"
        }
        val canonicalArgs = numbers.flatMap { listOf(it, it) }.toTypedArray()
        val canonicalIds = runCatching {
            resolver.query(
                CANONICAL_ADDRESSES_URI,
                arrayOf(BaseColumns._ID),
                canonicalSelection,
                canonicalArgs,
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(BaseColumns._ID).let { if (it >= 0) it else 0 }
                val ids = LinkedHashSet<String>()
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    if (id > 0L) ids.add(id.toString())
                }
                ids.toList()
            }
        }.getOrNull().orEmpty()
        if (canonicalIds.isEmpty()) return emptyList()
        val placeholders = canonicalIds.joinToString(",") { "?" }
        return runCatching {
            resolver.query(
                SIMPLE_THREADS_URI,
                arrayOf(BaseColumns._ID),
                "${Telephony.Threads.RECIPIENT_IDS} IN ($placeholders)",
                canonicalIds.toTypedArray(),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(BaseColumns._ID).let { if (it >= 0) it else 0 }
                val ids = LinkedHashSet<String>()
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    if (id > 0L) ids.add(id.toString())
                }
                ids.toList()
            }
        }.getOrNull().orEmpty()
    }

    override fun setPreferredPhone(person: Person, phoneIndex: Int) {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return
        val chosen = person.phones.getOrNull(phoneIndex) ?: return
        val ops = ArrayList<ContentProviderOperation>()
        for (phone in person.phones) {
            if (phone.id <= 0L) continue
            val selected = phone.id == chosen.id
            ops.add(
                ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                    .withSelection("${Data._ID} = ?", arrayOf(phone.id.toString()))
                    .withValue(Data.IS_PRIMARY, if (selected) 1 else 0)
                    .withValue(Data.IS_SUPER_PRIMARY, if (selected) 1 else 0)
                    .build(),
            )
        }
        if (ops.isNotEmpty()) {
            runCatching { resolver.applyBatch(ContactsContract.AUTHORITY, ops) }
        }
    }

    override fun softDeletePerson(person: Person, nowMillis: Long): Long {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return -1L
        val rowId = deletedStore.insert(person, nowMillis)
        val deletedRows = runCatching {
            when {
                person.id > 0L -> resolver.delete(
                    RawContacts.CONTENT_URI,
                    "${RawContacts.CONTACT_ID} = ?",
                    arrayOf(person.id.toString()),
                )
                person.rawContactId != null && person.rawContactId > 0L -> resolver.delete(
                    RawContacts.CONTENT_URI,
                    "${RawContacts._ID} = ?",
                    arrayOf(person.rawContactId.toString()),
                )
                else -> 0
            }
        }.getOrDefault(-1)
        if (deletedRows <= 0) {
            deletedStore.remove(rowId)
            return -1L
        }
        return rowId
    }

    override fun putBackPerson(deletedPerson: Person): Long {
        val (first, last) = PersonDraft.splitDisplayName(deletedPerson.name)
        val restoredId = savePerson(
            PersonDraft(
                name = deletedPerson.name,
                firstName = first,
                lastName = last,
                company = deletedPerson.company,
                birthday = deletedPerson.birthday,
                phones = deletedPerson.phones,
                emails = deletedPerson.emails,
                addresses = deletedPerson.addresses,
                note = deletedPerson.note,
            ),
        )
        if (restoredId > 0L) {
            if (deletedPerson.starred) {
                setStarred(deletedPerson.copy(id = restoredId), true)
            }
            deletedStore.remove(deletedPerson.id)
        }
        return restoredId
    }

    override fun eraseAllDeleted(): Int = deletedStore.clearAll()

    private fun addDataInsertOps(
        ops: MutableList<ContentProviderOperation>,
        rawContactBackRef: Int?,
        rawContactId: Long?,
        name: String,
        firstName: String,
        lastName: String,
        phones: List<LabeledValue>,
        emails: List<LabeledValue>,
        addresses: List<LabeledValue>,
        company: String,
        birthday: String,
        note: String,
    ) {
        fun builder(mimeType: String): ContentProviderOperation.Builder {
            val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.MIMETYPE, mimeType)
            if (rawContactBackRef != null) {
                b.withValueBackReference(Data.RAW_CONTACT_ID, rawContactBackRef)
            } else if (rawContactId != null) {
                b.withValue(Data.RAW_CONTACT_ID, rawContactId)
            }
            return b
        }

        val nameBuilder = builder(StructuredName.CONTENT_ITEM_TYPE)
            .withValue(StructuredName.DISPLAY_NAME, name)
        if (firstName.isNotEmpty()) nameBuilder.withValue(StructuredName.GIVEN_NAME, firstName)
        if (lastName.isNotEmpty()) nameBuilder.withValue(StructuredName.FAMILY_NAME, lastName)
        ops.add(nameBuilder.build())

        val primaryIdx = phones.indexOfFirst { it.isPrimary }.let { if (it >= 0) it else 0 }
        phones.forEachIndexed { idx, phone ->
            val (type, label) = encodePhoneKind(phone.kind)
            val b = builder(Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.NUMBER, phone.value)
                .withValue(Phone.TYPE, type)
                .withValue(Data.IS_PRIMARY, if (idx == primaryIdx) 1 else 0)
                .withValue(Data.IS_SUPER_PRIMARY, if (idx == primaryIdx) 1 else 0)
            if (label != null) b.withValue(Phone.LABEL, label)
            ops.add(b.build())
        }

        for (email in emails) {
            val (type, label) = encodeEmailKind(email.kind)
            val b = builder(Email.CONTENT_ITEM_TYPE)
                .withValue(Email.ADDRESS, email.value)
                .withValue(Email.TYPE, type)
            if (label != null) b.withValue(Email.LABEL, label)
            ops.add(b.build())
        }

        for (address in addresses) {
            val (type, label) = encodeAddressKind(address.kind)
            val b = builder(StructuredPostal.CONTENT_ITEM_TYPE)
                .withValue(StructuredPostal.FORMATTED_ADDRESS, address.value)
                .withValue(StructuredPostal.TYPE, type)
            if (label != null) b.withValue(StructuredPostal.LABEL, label)
            ops.add(b.build())
        }

        if (company.isNotEmpty()) {
            ops.add(
                builder(Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.COMPANY, company)
                    .withValue(Organization.TYPE, Organization.TYPE_WORK)
                    .build(),
            )
        }

        if (birthday.isNotEmpty()) {
            ops.add(
                builder(Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.START_DATE, birthday)
                    .withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                    .build(),
            )
        }

        if (note.isNotEmpty()) {
            ops.add(
                builder(Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, note)
                    .build(),
            )
        }
    }

    private data class ExistingDataRow(
        val id: Long,
        val rawContactId: Long,
        val mimeType: String,
        val data1: String,
        val data2: Int?,
        val data3: String?,
        val isPrimary: Boolean,
        val isSuperPrimary: Boolean,
    )

    private fun queryExistingDataRows(
        contactId: Long?,
        rawContactId: Long,
    ): List<ExistingDataRow> {
        val projection = arrayOf(
            Data._ID,
            Data.RAW_CONTACT_ID,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
            Data.IS_PRIMARY,
            Data.IS_SUPER_PRIMARY,
        )
        val (ownerColumn, ownerArg) = if (contactId != null && contactId > 0L) {
            Data.CONTACT_ID to contactId.toString()
        } else {
            Data.RAW_CONTACT_ID to rawContactId.toString()
        }
        val selection = "$ownerColumn = ? AND ${Data.MIMETYPE} IN (?, ?, ?, ?, ?, ?, ?)"
        val selectionArgs = arrayOf(
            ownerArg,
            StructuredName.CONTENT_ITEM_TYPE,
            Phone.CONTENT_ITEM_TYPE,
            Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE,
            Event.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE,
        )
        val rows = ArrayList<ExistingDataRow>()
        runCatching {
            resolver.query(
                Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Data._ID} ASC",
            )
        }.getOrNull()?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(Data._ID)
            val rawCol = cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID)
            val mimeCol = cursor.getColumnIndexOrThrow(Data.MIMETYPE)
            val d1Col = cursor.getColumnIndexOrThrow(Data.DATA1)
            val d2Col = cursor.getColumnIndexOrThrow(Data.DATA2)
            val d3Col = cursor.getColumnIndexOrThrow(Data.DATA3)
            val primCol = cursor.getColumnIndexOrThrow(Data.IS_PRIMARY)
            val superCol = cursor.getColumnIndexOrThrow(Data.IS_SUPER_PRIMARY)
            while (cursor.moveToNext()) {
                rows.add(
                    ExistingDataRow(
                        id = cursor.getLong(idCol),
                        rawContactId = cursor.getLong(rawCol),
                        mimeType = cursor.getString(mimeCol).orEmpty(),
                        data1 = cursor.getString(d1Col).orEmpty(),
                        data2 = if (cursor.isNull(d2Col)) null else cursor.getInt(d2Col),
                        data3 = cursor.getString(d3Col),
                        isPrimary = cursor.getInt(primCol) != 0,
                        isSuperPrimary = cursor.getInt(superCol) != 0,
                    ),
                )
            }
        }
        return rows
    }

    private fun buildInPlaceUpdateOps(
        ops: MutableList<ContentProviderOperation>,
        targetRawId: Long,
        existingRows: List<ExistingDataRow>,
        originalName: String?,
        cleanName: String,
        phones: List<LabeledValue>,
        emails: List<LabeledValue>,
        addresses: List<LabeledValue>,
        cleanCompany: String,
        cleanBirthday: String,
        cleanNote: String,
    ) {
        // 1. StructuredName: never wipe structured components when name is unchanged; update in place if edited.
        val existingNames = existingRows.filter { it.mimeType == StructuredName.CONTENT_ITEM_TYPE }
        val nameUnchanged = existingNames.any { it.data1.trim() == cleanName } ||
            (originalName != null && originalName.trim() == cleanName && existingNames.isNotEmpty())
        if (!nameUnchanged) {
            val targetName = existingNames.firstOrNull { it.rawContactId == targetRawId }
                ?: existingNames.firstOrNull()
            if (targetName != null) {
                ops.add(
                    ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(targetName.id.toString()))
                        .withValue(StructuredName.DISPLAY_NAME, cleanName)
                        .build(),
                )
            } else {
                ops.add(
                    ContentProviderOperation.newInsert(Data.CONTENT_URI)
                        .withValue(Data.RAW_CONTACT_ID, targetRawId)
                        .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(StructuredName.DISPLAY_NAME, cleanName)
                        .build(),
                )
            }
        }

        // 2. Phones: diff in place by Data._ID across all RawContacts of this contact.
        val existingPhones = existingRows.filter { it.mimeType == Phone.CONTENT_ITEM_TYPE }
        val existingPhonesById = existingPhones.associateBy { it.id }
        val keptPhoneIds = HashSet<Long>()
        val primaryIdx = phones.indexOfFirst { it.isPrimary }.let { if (it >= 0) it else 0 }
        phones.forEachIndexed { idx, phone ->
            val (type, label) = encodePhoneKind(phone.kind)
            val wantPrimary = (idx == primaryIdx)
            val existing = existingPhonesById[phone.id]
            if (existing != null) {
                keptPhoneIds.add(existing.id)
                val changed = existing.data1.trim() != phone.value ||
                    existing.data2 != type ||
                    existing.data3.orEmpty() != label.orEmpty() ||
                    existing.isPrimary != wantPrimary ||
                    existing.isSuperPrimary != wantPrimary
                if (changed) {
                    ops.add(
                        ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                            .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                            .withValue(Phone.NUMBER, phone.value)
                            .withValue(Phone.TYPE, type)
                            .withValue(Phone.LABEL, label)
                            .withValue(Data.IS_PRIMARY, if (wantPrimary) 1 else 0)
                            .withValue(Data.IS_SUPER_PRIMARY, if (wantPrimary) 1 else 0)
                            .build(),
                    )
                }
            } else {
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, phone.value)
                    .withValue(Phone.TYPE, type)
                    .withValue(Data.IS_PRIMARY, if (wantPrimary) 1 else 0)
                    .withValue(Data.IS_SUPER_PRIMARY, if (wantPrimary) 1 else 0)
                if (label != null) b.withValue(Phone.LABEL, label)
                ops.add(b.build())
            }
        }
        for (existing in existingPhones) {
            if (existing.id !in keptPhoneIds) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        }

        // 3. Emails: diff in place by Data._ID.
        val existingEmails = existingRows.filter { it.mimeType == Email.CONTENT_ITEM_TYPE }
        val existingEmailsById = existingEmails.associateBy { it.id }
        val keptEmailIds = HashSet<Long>()
        for (email in emails) {
            val (type, label) = encodeEmailKind(email.kind)
            val existing = existingEmailsById[email.id]
            if (existing != null) {
                keptEmailIds.add(existing.id)
                val changed = existing.data1.trim() != email.value ||
                    existing.data2 != type ||
                    existing.data3.orEmpty() != label.orEmpty()
                if (changed) {
                    ops.add(
                        ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                            .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                            .withValue(Email.ADDRESS, email.value)
                            .withValue(Email.TYPE, type)
                            .withValue(Email.LABEL, label)
                            .build(),
                    )
                }
            } else {
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, email.value)
                    .withValue(Email.TYPE, type)
                if (label != null) b.withValue(Email.LABEL, label)
                ops.add(b.build())
            }
        }
        for (existing in existingEmails) {
            if (existing.id !in keptEmailIds) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        }

        // 4. StructuredPostal: diff in place by Data._ID, preserving STREET/CITY/POSTCODE when address text is unchanged.
        val existingAddresses = existingRows.filter { it.mimeType == StructuredPostal.CONTENT_ITEM_TYPE }
        val existingAddressesById = existingAddresses.associateBy { it.id }
        val keptAddressIds = HashSet<Long>()
        for (address in addresses) {
            val (type, label) = encodeAddressKind(address.kind)
            val existing = existingAddressesById[address.id]
            if (existing != null) {
                keptAddressIds.add(existing.id)
                val addressChanged = existing.data1.trim() != address.value
                val kindChanged = existing.data2 != type || existing.data3.orEmpty() != label.orEmpty()
                if (addressChanged || kindChanged) {
                    val b = ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .withValue(StructuredPostal.TYPE, type)
                        .withValue(StructuredPostal.LABEL, label)
                    if (addressChanged) {
                        b.withValue(StructuredPostal.FORMATTED_ADDRESS, address.value)
                    }
                    ops.add(b.build())
                }
            } else {
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, address.value)
                    .withValue(StructuredPostal.TYPE, type)
                if (label != null) b.withValue(StructuredPostal.LABEL, label)
                ops.add(b.build())
            }
        }
        for (existing in existingAddresses) {
            if (existing.id !in keptAddressIds) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        }

        // 5. Company (Organization): update in place, delete if cleared, or insert if newly added.
        val existingOrgs = existingRows.filter { it.mimeType == Organization.CONTENT_ITEM_TYPE }
        if (cleanCompany.isEmpty()) {
            for (existing in existingOrgs) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        } else if (existingOrgs.isNotEmpty()) {
            val primaryOrg = existingOrgs.first()
            if (primaryOrg.data1.trim() != cleanCompany) {
                ops.add(
                    ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(primaryOrg.id.toString()))
                        .withValue(Organization.COMPANY, cleanCompany)
                        .build(),
                )
            }
        } else {
            ops.add(
                ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.COMPANY, cleanCompany)
                    .withValue(Organization.TYPE, Organization.TYPE_WORK)
                    .build(),
            )
        }

        // 6. Birthday (Event.TYPE_BIRTHDAY): update in place, delete if cleared, or insert if newly added.
        val existingBirthdays = existingRows.filter {
            it.mimeType == Event.CONTENT_ITEM_TYPE && it.data2 == Event.TYPE_BIRTHDAY
        }
        if (cleanBirthday.isEmpty()) {
            for (existing in existingBirthdays) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        } else if (existingBirthdays.isNotEmpty()) {
            val primaryBirthday = existingBirthdays.first()
            if (primaryBirthday.data1.trim() != cleanBirthday) {
                ops.add(
                    ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(primaryBirthday.id.toString()))
                        .withValue(Event.START_DATE, cleanBirthday)
                        .build(),
                )
            }
        } else {
            ops.add(
                ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.START_DATE, cleanBirthday)
                    .withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                    .build(),
            )
        }

        // 7. Note: update existing row in place, delete if cleared, or insert if newly added.
        val existingNotes = existingRows.filter { it.mimeType == Note.CONTENT_ITEM_TYPE }
        if (cleanNote.isEmpty()) {
            for (existing in existingNotes) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(existing.id.toString()))
                        .build(),
                )
            }
        } else if (existingNotes.isNotEmpty()) {
            val primaryNote = existingNotes.firstOrNull { it.data1.trim().isNotEmpty() }
                ?: existingNotes.first()
            if (primaryNote.data1.trim() != cleanNote) {
                ops.add(
                    ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                        .withSelection("${Data._ID} = ?", arrayOf(primaryNote.id.toString()))
                        .withValue(Note.NOTE, cleanNote)
                        .build(),
                )
            }
        } else {
            ops.add(
                ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, targetRawId)
                    .withValue(Data.MIMETYPE, Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, cleanNote)
                    .build(),
            )
        }
    }

    private fun findContactIdForRawContact(rawContactId: Long): Long? {
        runCatching {
            resolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts.CONTACT_ID),
                "${RawContacts._ID} = ?",
                arrayOf(rawContactId.toString()),
                null,
            )
        }.getOrNull()?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getLong(0)
            }
        }
        return null
    }

    private fun findFirstRawContactIdForContact(contactId: Long): Long? {
        runCatching {
            resolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts._ID),
                "${RawContacts.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
                "${RawContacts._ID} ASC",
            )
        }.getOrNull()?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getLong(0)
            }
        }
        return null
    }

    private fun hasPermission(permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private class MutablePersonBuilder(
        val contactId: Long,
        val lookupKey: String?,
        var rawContactId: Long?,
        val displayName: String,
        val starred: Boolean = false,
    ) {
        var structuredName: String = ""
        var firstName: String = ""
        var lastName: String = ""
        var company: String = ""
        var birthday: String = ""
        val phones = mutableListOf<LabeledValue>()
        val emails = mutableListOf<LabeledValue>()
        val addresses = mutableListOf<LabeledValue>()
        var note: String = ""

        fun build(): Person = Person(
            id = contactId,
            lookupKey = lookupKey,
            rawContactId = rawContactId,
            name = displayName.ifBlank { structuredName },
            firstName = firstName,
            lastName = lastName,
            company = company,
            birthday = birthday,
            starred = starred,
            phones = phones,
            emails = emails,
            addresses = addresses,
            note = note,
        )
    }

    companion object {
        private val CANONICAL_ADDRESSES_URI: Uri = Uri.parse("content://mms-sms/canonical-addresses")
        private val SIMPLE_THREADS_URI: Uri = Telephony.Threads.CONTENT_URI.buildUpon()
            .appendQueryParameter("simple", "true")
            .build()
        private const val MMS_SECONDS_THRESHOLD = 10_000_000_000L

        internal fun numbersMatch(a: String, b: String): Boolean {
            if (a.isBlank() || b.isBlank()) return false
            if (PhoneNumberUtils.compare(a, b)) return true
            val da = a.filter { it.isDigit() }
            val db = b.filter { it.isDigit() }
            return da.length >= 7 && db.length >= 7 && da.takeLast(7) == db.takeLast(7)
        }

        internal fun resolvePhoneKind(type: Int, label: String): String = when (type) {
            Phone.TYPE_CUSTOM -> label.ifBlank { "Mobile" }
            Phone.TYPE_MOBILE -> "Mobile"
            Phone.TYPE_HOME -> "Home"
            Phone.TYPE_WORK -> "Work"
            Phone.TYPE_MAIN -> "Main"
            Phone.TYPE_OTHER -> "Other"
            Phone.TYPE_FAX_HOME -> "Home Fax"
            Phone.TYPE_FAX_WORK -> "Work Fax"
            Phone.TYPE_OTHER_FAX -> "Other Fax"
            Phone.TYPE_PAGER -> "Pager"
            Phone.TYPE_WORK_MOBILE -> "Work Mobile"
            Phone.TYPE_COMPANY_MAIN -> "Company"
            Phone.TYPE_ASSISTANT -> "Assistant"
            else -> label.ifBlank { "Mobile" }
        }

        internal fun encodePhoneKind(kind: String): Pair<Int, String?> =
            when (kind.trim().lowercase(Locale.UK)) {
                "mobile" -> Phone.TYPE_MOBILE to null
                "home" -> Phone.TYPE_HOME to null
                "work" -> Phone.TYPE_WORK to null
                "main" -> Phone.TYPE_MAIN to null
                "other" -> Phone.TYPE_OTHER to null
                else -> Phone.TYPE_CUSTOM to kind.trim()
            }

        internal fun resolveEmailKind(type: Int, label: String): String = when (type) {
            Email.TYPE_CUSTOM -> label.ifBlank { "Work" }
            Email.TYPE_HOME -> "Home"
            Email.TYPE_WORK -> "Work"
            Email.TYPE_MOBILE -> "Mobile"
            Email.TYPE_OTHER -> "Other"
            else -> label.ifBlank { "Work" }
        }

        internal fun encodeEmailKind(kind: String): Pair<Int, String?> =
            when (kind.trim().lowercase(Locale.UK)) {
                "home" -> Email.TYPE_HOME to null
                "work" -> Email.TYPE_WORK to null
                "mobile" -> Email.TYPE_MOBILE to null
                "other" -> Email.TYPE_OTHER to null
                else -> Email.TYPE_CUSTOM to kind.trim()
            }

        internal fun resolveAddressKind(type: Int, label: String): String = when (type) {
            StructuredPostal.TYPE_CUSTOM -> label.ifBlank { "Home" }
            StructuredPostal.TYPE_HOME -> "Home"
            StructuredPostal.TYPE_WORK -> "Work"
            StructuredPostal.TYPE_OTHER -> "Other"
            else -> label.ifBlank { "Home" }
        }

        internal fun encodeAddressKind(kind: String): Pair<Int, String?> =
            when (kind.trim().lowercase(Locale.UK)) {
                "home" -> StructuredPostal.TYPE_HOME to null
                "work" -> StructuredPostal.TYPE_WORK to null
                "other" -> StructuredPostal.TYPE_OTHER to null
                else -> StructuredPostal.TYPE_CUSTOM to kind.trim()
            }
    }
}
