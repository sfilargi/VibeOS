/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import java.util.Locale

/** Repository abstraction for People so UI flows and host tests run the same logic cleanly. */
interface PeopleRepository {
    fun loadActivePeople(): List<Person>
    fun loadDeletedPeople(): List<Person>
    fun loadPersonByUri(uri: Uri): Person?
    fun loadActivitySummary(person: Person): PersonActivitySummary
    fun savePerson(draft: PersonDraft): Long
    fun setPreferredPhone(person: Person, phoneIndex: Int)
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
            Data.RAW_CONTACT_ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
            Data.IS_SUPER_PRIMARY,
        )
        val selection = "${Data.MIMETYPE} IN (?, ?, ?, ?, ?)"
        val selectionArgs = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE,
            Phone.CONTENT_ITEM_TYPE,
            Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE,
        )

        val builders = LinkedHashMap<Long, MutablePersonBuilder>()
        resolver.query(
            Data.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${Data.CONTACT_ID} ASC, ${Data._ID} ASC",
        )?.use { cursor ->
            val dataIdCol = cursor.getColumnIndexOrThrow(Data._ID)
            val contactIdCol = cursor.getColumnIndexOrThrow(Data.CONTACT_ID)
            val lookupCol = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.LOOKUP_KEY)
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
                    )
                }
                if (builder.rawContactId == null) {
                    builder.rawContactId = cursor.getLong(rawIdCol)
                }
                val dataId = cursor.getLong(dataIdCol)
                val mime = cursor.getString(mimeCol).orEmpty()
                val value = cursor.getString(data1Col).orEmpty().trim()
                val type = if (cursor.isNull(data2Col)) 0 else cursor.getInt(data2Col)
                val label = cursor.getString(data3Col).orEmpty().trim()
                val isPrimary = cursor.getInt(primaryCol) != 0

                when (mime) {
                    StructuredName.CONTENT_ITEM_TYPE -> {
                        if (value.isNotEmpty()) builder.structuredName = value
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
        val resolvedUri = ContactsContract.Contacts.lookupContact(resolver, uri) ?: uri
        val contactId = try {
            ContentUris.parseId(resolvedUri)
        } catch (_: NumberFormatException) {
            null
        }
        val people = loadActivePeople()
        if (contactId != null && contactId > 0L) {
            people.firstOrNull { it.id == contactId }?.let { return it }
            people.firstOrNull { it.rawContactId == contactId }?.let { return it }
        }
        return null
    }

    override fun loadActivitySummary(person: Person): PersonActivitySummary {
        if (person.phones.isEmpty()) return PersonActivitySummary()
        val numbers = person.phones.map { it.value }

        var lastCallMillis: Long? = null
        var lastCallMissed = false
        if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
            resolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE),
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                val numCol = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val dateCol = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val typeCol = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                while (cursor.moveToNext()) {
                    val callNum = cursor.getString(numCol).orEmpty()
                    if (numbers.any { numbersMatch(it, callNum) }) {
                        lastCallMillis = cursor.getLong(dateCol)
                        lastCallMissed = cursor.getInt(typeCol) == CallLog.Calls.MISSED_TYPE
                        break
                    }
                }
            }
        }

        var lastMessageMillis: Long? = null
        if (hasPermission(Manifest.permission.READ_SMS)) {
            resolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE),
                null,
                null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { cursor ->
                val addrCol = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val dateCol = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (cursor.moveToNext()) {
                    val addr = cursor.getString(addrCol).orEmpty()
                    if (numbers.any { numbersMatch(it, addr) }) {
                        lastMessageMillis = cursor.getLong(dateCol)
                        break
                    }
                }
            }
        }

        return PersonActivitySummary(
            lastCallMillis = lastCallMillis,
            lastCallMissed = lastCallMissed,
            lastMessageMillis = lastMessageMillis,
        )
    }

    override fun savePerson(draft: PersonDraft): Long {
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) return -1L
        val cleanName = draft.name.trim()
        require(cleanName.isNotEmpty()) { "Name is required." }

        val phones = PeopleFormatting.normalizeForSave(draft.phones, defaultKind = "Mobile")
        val emails = PeopleFormatting.normalizeForSave(draft.emails, defaultKind = "Work")
        val addresses = PeopleFormatting.normalizeForSave(draft.addresses, defaultKind = "Home")
        val cleanNote = draft.note.trim()

        val ops = ArrayList<ContentProviderOperation>()
        val existingRawId = draft.rawContactId
        if (existingRawId == null) {
            // Local phone contact (null account name/type — no cloud/Google sync required).
            ops.add(
                ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, null)
                    .withValue(RawContacts.ACCOUNT_NAME, null)
                    .build(),
            )
            addDataInsertOps(ops, rawContactBackRef = 0, rawContactId = null, cleanName, phones, emails, addresses, cleanNote)
            val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawUri = results.firstOrNull()?.uri ?: return -1L
            val newRawId = ContentUris.parseId(rawUri)
            return findContactIdForRawContact(newRawId) ?: newRawId
        } else {
            ops.add(
                ContentProviderOperation.newDelete(Data.CONTENT_URI)
                    .withSelection(
                        "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} IN (?, ?, ?, ?, ?)",
                        arrayOf(
                            existingRawId.toString(),
                            StructuredName.CONTENT_ITEM_TYPE,
                            Phone.CONTENT_ITEM_TYPE,
                            Email.CONTENT_ITEM_TYPE,
                            StructuredPostal.CONTENT_ITEM_TYPE,
                            Note.CONTENT_ITEM_TYPE,
                        ),
                    )
                    .build(),
            )
            addDataInsertOps(ops, rawContactBackRef = null, rawContactId = existingRawId, cleanName, phones, emails, addresses, cleanNote)
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            return draft.personId ?: findContactIdForRawContact(existingRawId) ?: existingRawId
        }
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
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        }
    }

    override fun softDeletePerson(person: Person, nowMillis: Long): Long {
        val rowId = deletedStore.insert(person, nowMillis)
        if (hasPermission(Manifest.permission.WRITE_CONTACTS)) {
            val rawId = person.rawContactId
            if (rawId != null && rawId > 0L) {
                resolver.delete(
                    RawContacts.CONTENT_URI.buildUpon()
                        .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
                        .build(),
                    "${RawContacts._ID} = ?",
                    arrayOf(rawId.toString()),
                )
            } else if (person.id > 0L) {
                resolver.delete(
                    RawContacts.CONTENT_URI.buildUpon()
                        .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
                        .build(),
                    "${RawContacts.CONTACT_ID} = ?",
                    arrayOf(person.id.toString()),
                )
            }
        }
        return rowId
    }

    override fun putBackPerson(deletedPerson: Person): Long {
        val restoredId = savePerson(
            PersonDraft(
                name = deletedPerson.name,
                phones = deletedPerson.phones,
                emails = deletedPerson.emails,
                addresses = deletedPerson.addresses,
                note = deletedPerson.note,
            ),
        )
        deletedStore.remove(deletedPerson.id)
        return restoredId
    }

    override fun eraseAllDeleted(): Int = deletedStore.clearAll()

    private fun addDataInsertOps(
        ops: MutableList<ContentProviderOperation>,
        rawContactBackRef: Int?,
        rawContactId: Long?,
        name: String,
        phones: List<LabeledValue>,
        emails: List<LabeledValue>,
        addresses: List<LabeledValue>,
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

        ops.add(
            builder(StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.DISPLAY_NAME, name)
                .build(),
        )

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

        if (note.isNotEmpty()) {
            ops.add(
                builder(Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, note)
                    .build(),
            )
        }
    }

    private fun findContactIdForRawContact(rawContactId: Long): Long? {
        resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts._ID} = ?",
            arrayOf(rawContactId.toString()),
            null,
        )?.use { cursor ->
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
    ) {
        var structuredName: String = ""
        val phones = mutableListOf<LabeledValue>()
        val emails = mutableListOf<LabeledValue>()
        val addresses = mutableListOf<LabeledValue>()
        var note: String = ""

        fun build(): Person = Person(
            id = contactId,
            lookupKey = lookupKey,
            rawContactId = rawContactId,
            name = displayName.ifBlank { structuredName },
            phones = phones,
            emails = emails,
            addresses = addresses,
            note = note,
        )
    }

    companion object {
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
