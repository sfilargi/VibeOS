/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.UserManager
import android.provider.BlockedNumberContract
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
import android.provider.VoicemailContract
import android.util.Log
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Data contract for contacts, blocked numbers, and voicemails in VibePhone. */
interface PhoneAuxRepository {
    suspend fun loadContacts(): List<PhoneContactSummary>
    suspend fun loadContactDetail(contactId: Long?, lookupUri: String?): PhoneContactDetail?
    suspend fun setContactStarred(contactId: Long, starred: Boolean): PhoneActionResult
    /** Stars the contact of a number picked with ACTION_PICK on Phone.CONTENT_URI. */
    suspend fun starPickedContact(pickedUri: Uri): PhoneActionResult
    suspend fun saveContact(draft: ContactFormDraft): Pair<Long, PhoneActionResult>
    suspend fun deleteContact(contactId: Long): PhoneActionResult
    suspend fun loadBlockedNumbers(): List<BlockedNumberEntry>
    suspend fun blockNumber(number: String): PhoneActionResult
    suspend fun unblockNumber(entry: BlockedNumberEntry): PhoneActionResult
    suspend fun loadVoicemails(nowMillis: Long, zone: ZoneId): List<VoicemailEntry>
    suspend fun deleteVoicemail(voicemailId: Long): PhoneActionResult
}

/**
 * Production Android implementation backed by [ContactsContract], [BlockedNumberContract],
 * and [VoicemailContract]. Direct-Boot safe and logs/surfaces errors honestly without fakes.
 *
 * References:
 * - ContactsContract local raw contact insert/update pattern:
 *   `vendor/vibeos/apps/People/src/org/vibeos/people/PeopleRepository.kt:326-427`
 * - BlockedNumberContract system dialer API:
 *   `frameworks/base/core/java/android/provider/BlockedNumberContract.java`
 * - VoicemailContract visual voicemail API:
 *   `frameworks/base/core/java/android/provider/VoicemailContract.java`
 */
class AndroidPhoneAuxRepository(context: Context) : PhoneAuxRepository {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    private fun isUserUnlocked(): Boolean {
        val um = appContext.getSystemService(UserManager::class.java)
        return um?.isUserUnlocked ?: true
    }

    private fun hasPermission(permission: String): Boolean =
        appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override suspend fun loadContacts(): List<PhoneContactSummary> {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return emptyList()
        }
        val projection = arrayOf(
            Data.CONTACT_ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.STARRED,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
            Data.IS_SUPER_PRIMARY,
        )
        val selection = "${Data.MIMETYPE} IN (?, ?)"
        val selectionArgs = arrayOf(
            StructuredName.CONTENT_ITEM_TYPE,
            Phone.CONTENT_ITEM_TYPE,
        )

        class Builder(
            val id: Long,
            val lookupKey: String?,
            val displayName: String,
            val starred: Boolean,
        ) {
            var firstName: String = ""
            var lastName: String = ""
            var phone: String = ""
            var phoneLabel: String = "Mobile"
            var phonePrimary: Boolean = false
        }

        val map = LinkedHashMap<Long, Builder>()
        try {
            resolver.query(
                Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Data.CONTACT_ID} ASC, ${Data._ID} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val contactId = c.getLong(0)
                    val lookupKey = c.getString(1)
                    val displayName = c.getString(2).orEmpty().trim()
                    val starred = c.getInt(3) != 0
                    val mime = c.getString(4).orEmpty()
                    val data1 = c.getString(5).orEmpty().trim()
                    val data2 = if (c.isNull(6)) null else c.getString(6)
                    val data3 = c.getString(7).orEmpty().trim()
                    val isPrimary = c.getInt(8) != 0

                    val b = map.getOrPut(contactId) {
                        Builder(contactId, lookupKey, displayName, starred)
                    }
                    when (mime) {
                        StructuredName.CONTENT_ITEM_TYPE -> {
                            val given = data2?.trim().orEmpty()
                            val family = data3
                            if (given.isNotEmpty() && b.firstName.isEmpty()) b.firstName = given
                            if (family.isNotEmpty() && b.lastName.isEmpty()) b.lastName = family
                        }
                        Phone.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty() && (b.phone.isEmpty() || (isPrimary && !b.phonePrimary))) {
                                b.phone = data1
                                val typeInt = data2?.toIntOrNull() ?: Phone.TYPE_MOBILE
                                b.phoneLabel = formatPhoneLabel(typeInt, data3)
                                b.phonePrimary = isPrimary
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to query contacts", e)
            return emptyList()
        }

        return map.values
            .filter { it.displayName.isNotBlank() || it.phone.isNotBlank() }
            .map { b ->
                val lookupUri = if (!b.lookupKey.isNullOrBlank()) {
                    ContactsContract.Contacts.getLookupUri(b.id, b.lookupKey)?.toString()
                } else {
                    null
                }
                val resolvedDisplay = b.displayName.ifBlank { b.phone }
                PhoneContactSummary(
                    id = b.id,
                    lookupUri = lookupUri,
                    firstName = b.firstName.ifBlank { resolvedDisplay },
                    lastName = b.lastName,
                    displayName = resolvedDisplay,
                    primaryPhone = b.phone,
                    primaryPhoneLabel = b.phoneLabel,
                    starred = b.starred,
                )
            }
    }

    override suspend fun loadContactDetail(contactId: Long?, lookupUri: String?): PhoneContactDetail? {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return null
        }
        val resolvedId = resolveContactId(contactId, lookupUri) ?: return null

        var rawContactId: Long? = null
        var lookupKey: String? = null
        var displayName = ""
        var firstName = ""
        var lastName = ""
        var company = ""
        var birthday = ""
        var notes = ""
        var starred = false
        val phones = mutableListOf<ContactLabeledValue>()
        val emails = mutableListOf<ContactLabeledValue>()
        val addresses = mutableListOf<ContactLabeledValue>()

        val projection = arrayOf(
            Data.RAW_CONTACT_ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.STARRED,
            Data.MIMETYPE,
            Data.DATA1,
            Data.DATA2,
            Data.DATA3,
        )
        try {
            resolver.query(
                Data.CONTENT_URI,
                projection,
                "${Data.CONTACT_ID} = ?",
                arrayOf(resolvedId.toString()),
                "${Data._ID} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (rawContactId == null) rawContactId = c.getLong(0)
                    if (lookupKey == null) lookupKey = c.getString(1)
                    if (displayName.isEmpty()) displayName = c.getString(2).orEmpty().trim()
                    starred = starred || (c.getInt(3) != 0)
                    val mime = c.getString(4).orEmpty()
                    val data1 = c.getString(5).orEmpty().trim()
                    val data2Str = if (c.isNull(6)) null else c.getString(6)
                    val data3 = c.getString(7).orEmpty().trim()

                    when (mime) {
                        StructuredName.CONTENT_ITEM_TYPE -> {
                            if (firstName.isEmpty()) firstName = data2Str?.trim().orEmpty()
                            if (lastName.isEmpty()) lastName = data3
                            if (displayName.isEmpty() && data1.isNotEmpty()) displayName = data1
                        }
                        Organization.CONTENT_ITEM_TYPE -> {
                            if (company.isEmpty() && data1.isNotEmpty()) company = data1
                        }
                        Phone.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty()) {
                                val label = formatPhoneLabel(data2Str?.toIntOrNull() ?: Phone.TYPE_MOBILE, data3)
                                phones.add(ContactLabeledValue(data1, label))
                            }
                        }
                        Email.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty()) {
                                val label = formatEmailLabel(data2Str?.toIntOrNull() ?: Email.TYPE_HOME, data3)
                                emails.add(ContactLabeledValue(data1, label))
                            }
                        }
                        StructuredPostal.CONTENT_ITEM_TYPE -> {
                            if (data1.isNotEmpty()) {
                                val label = formatAddressLabel(data2Str?.toIntOrNull() ?: StructuredPostal.TYPE_HOME, data3)
                                addresses.add(ContactLabeledValue(data1, label))
                            }
                        }
                        Event.CONTENT_ITEM_TYPE -> {
                            val typeInt = data2Str?.toIntOrNull() ?: 0
                            if (typeInt == Event.TYPE_BIRTHDAY && birthday.isEmpty() && data1.isNotEmpty()) {
                                birthday = data1
                            }
                        }
                        Note.CONTENT_ITEM_TYPE -> {
                            if (notes.isEmpty() && data1.isNotEmpty()) notes = data1
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to load contact detail for id=$resolvedId", e)
            return null
        }

        if (displayName.isEmpty() && firstName.isEmpty() && phones.isEmpty()) return null

        val resolvedLookup = if (!lookupKey.isNullOrBlank()) {
            ContactsContract.Contacts.getLookupUri(resolvedId, lookupKey)?.toString()
        } else {
            lookupUri
        }
        return PhoneContactDetail(
            id = resolvedId,
            rawContactId = rawContactId,
            lookupUri = resolvedLookup,
            firstName = firstName.ifBlank { displayName },
            lastName = lastName,
            displayName = displayName.ifBlank { listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ") },
            company = company,
            phones = phones,
            emails = emails,
            addresses = addresses,
            birthday = birthday,
            notes = notes,
            starred = starred,
        )
    }

    override suspend fun setContactStarred(contactId: Long, starred: Boolean): PhoneActionResult {
        if (!isUserUnlocked()) return PhoneActionResult.Error("Unlock device to update favorites.")
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) {
            Log.w(TAG, "Missing WRITE_CONTACTS for setContactStarred")
            return PhoneActionResult.Error("Contacts permission required.")
        }
        return try {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val updated = resolver.update(uri, values, null, null)
            if (updated > 0) PhoneActionResult.Ok else PhoneActionResult.Error("Could not update favorite.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to set STARRED=$starred for contactId=$contactId", e)
            PhoneActionResult.Error("Could not update favorite.")
        }
    }

    /**
     * As AOSP Dialer's SpeedDialUiItemMutator.insertNewContactEntry
     * (packages/apps/Dialer/java/com/android/dialer/speeddial/loader/SpeedDialUiItemMutator.java:193-231):
     * read the contact of the picked phone row, then set its STARRED.
     */
    override suspend fun starPickedContact(pickedUri: Uri): PhoneActionResult {
        val contactId = try {
            resolver.query(pickedUri, arrayOf(Data.CONTACT_ID), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to read CONTACT_ID of picked $pickedUri", e)
            return PhoneActionResult.Error("Could not read the picked contact.")
        }
        if (contactId == null || contactId <= 0L) {
            Log.e(TAG, "Picked $pickedUri has no contact")
            return PhoneActionResult.Error("Could not read the picked contact.")
        }
        return setContactStarred(contactId, true)
    }

    override suspend fun saveContact(draft: ContactFormDraft): Pair<Long, PhoneActionResult> {
        if (!isUserUnlocked()) return -1L to PhoneActionResult.Error("Unlock device to save contacts.")
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) {
            Log.w(TAG, "Missing WRITE_CONTACTS for saveContact")
            return -1L to PhoneActionResult.Error("Contacts permission required.")
        }
        val first = draft.firstName.trim()
        val last = draft.lastName.trim()
        val fullName = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
        val phone = draft.phone.trim()
        val email = draft.email.trim()
        val address = draft.address.trim()
        val company = draft.company.trim()
        val birthday = draft.birthday.trim()
        val notes = draft.notes.trim()

        if (fullName.isEmpty() && phone.isEmpty() && email.isEmpty() && company.isEmpty()) {
            return -1L to PhoneActionResult.Error("Enter a name or phone number.")
        }

        val ops = ArrayList<ContentProviderOperation>()
        return try {
            val existingRawId = draft.rawContactId
                ?: draft.contactId?.let { findRawContactId(it) }

            if (existingRawId == null) {
                ops.add(
                    ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                        .withValue(RawContacts.ACCOUNT_TYPE, null)
                        .withValue(RawContacts.ACCOUNT_NAME, null)
                        .build(),
                )
                appendContactDataOps(
                    ops = ops,
                    rawBackRef = 0,
                    rawContactId = null,
                    first = first,
                    last = last,
                    fullName = fullName,
                    company = company,
                    phone = phone,
                    email = email,
                    address = address,
                    birthday = birthday,
                    notes = notes,
                )
                val results = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                val rawUri = results.firstOrNull()?.uri
                val newRawId = rawUri?.let { ContentUris.parseId(it) } ?: -1L
                val newContactId = findContactIdForRaw(newRawId) ?: newRawId
                newContactId to PhoneActionResult.Ok
            } else {
                // Replace the 8 managed mime types on the target raw contact cleanly in one batch.
                val managedMimes = arrayOf(
                    StructuredName.CONTENT_ITEM_TYPE,
                    Organization.CONTENT_ITEM_TYPE,
                    Phone.CONTENT_ITEM_TYPE,
                    Email.CONTENT_ITEM_TYPE,
                    StructuredPostal.CONTENT_ITEM_TYPE,
                    Event.CONTENT_ITEM_TYPE,
                    Note.CONTENT_ITEM_TYPE,
                )
                val placeholders = managedMimes.joinToString(",") { "?" }
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(
                            "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} IN ($placeholders)",
                            arrayOf(existingRawId.toString(), *managedMimes),
                        )
                        .build(),
                )
                appendContactDataOps(
                    ops = ops,
                    rawBackRef = null,
                    rawContactId = existingRawId,
                    first = first,
                    last = last,
                    fullName = fullName,
                    company = company,
                    phone = phone,
                    email = email,
                    address = address,
                    birthday = birthday,
                    notes = notes,
                )
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                val contactId = draft.contactId ?: findContactIdForRaw(existingRawId) ?: existingRawId
                contactId to PhoneActionResult.Ok
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save contact", e)
            -1L to PhoneActionResult.Error("Could not save contact.")
        }
    }

    override suspend fun deleteContact(contactId: Long): PhoneActionResult {
        if (!isUserUnlocked()) return PhoneActionResult.Error("Unlock device to delete contacts.")
        if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) {
            Log.w(TAG, "Missing WRITE_CONTACTS for deleteContact")
            return PhoneActionResult.Error("Contacts permission required.")
        }
        return try {
            val deleted = resolver.delete(
                RawContacts.CONTENT_URI,
                "${RawContacts.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
            )
            if (deleted > 0) PhoneActionResult.Ok else PhoneActionResult.Error("Could not delete contact.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to delete contactId=$contactId", e)
            PhoneActionResult.Error("Could not delete contact.")
        }
    }

    override suspend fun loadBlockedNumbers(): List<BlockedNumberEntry> {
        if (!isUserUnlocked()) return emptyList()
        val canBlock = try {
            BlockedNumberContract.canCurrentUserBlockNumbers(appContext)
        } catch (e: Throwable) {
            Log.w(TAG, "BlockedNumberContract.canCurrentUserBlockNumbers failed", e)
            false
        }
        if (!canBlock) return emptyList()

        val result = mutableListOf<BlockedNumberEntry>()
        try {
            resolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(
                    BlockedNumberContract.BlockedNumbers.COLUMN_ID,
                    BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                ),
                null,
                null,
                "${BlockedNumberContract.BlockedNumbers.COLUMN_ID} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val num = c.getString(1)?.trim().orEmpty()
                    if (num.isNotEmpty()) {
                        result.add(BlockedNumberEntry(id = id, number = num))
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to query BlockedNumberContract", e)
        }
        return result
    }

    override suspend fun blockNumber(number: String): PhoneActionResult {
        val clean = number.trim()
        if (clean.isEmpty()) return PhoneActionResult.Error("Enter a number to block.")
        if (!isUserUnlocked()) return PhoneActionResult.Error("Unlock device to block numbers.")
        return try {
            if (!BlockedNumberContract.canCurrentUserBlockNumbers(appContext)) {
                return PhoneActionResult.Error("Set Phone as default dialer to block numbers.")
            }
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, clean)
            }
            val uri = resolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
            if (uri != null) PhoneActionResult.Ok else PhoneActionResult.Error("Could not block number.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to block number", e)
            PhoneActionResult.Error("Could not block number.")
        }
    }

    override suspend fun unblockNumber(entry: BlockedNumberEntry): PhoneActionResult {
        if (!isUserUnlocked()) return PhoneActionResult.Error("Unlock device to unblock numbers.")
        return try {
            val removed = if (entry.id > 0L) {
                resolver.delete(
                    ContentUris.withAppendedId(BlockedNumberContract.BlockedNumbers.CONTENT_URI, entry.id),
                    null,
                    null,
                )
            } else {
                BlockedNumberContract.unblock(appContext, entry.number)
            }
            if (removed > 0) PhoneActionResult.Ok else PhoneActionResult.Error("Could not unblock number.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to unblock number id=${entry.id}", e)
            PhoneActionResult.Error("Could not unblock number.")
        }
    }

    override suspend fun loadVoicemails(nowMillis: Long, zone: ZoneId): List<VoicemailEntry> {
        if (!isUserUnlocked()) return emptyList()
        val projection = arrayOf(
            VoicemailContract.Voicemails._ID,
            VoicemailContract.Voicemails.NUMBER,
            VoicemailContract.Voicemails.DATE,
            VoicemailContract.Voicemails.DURATION,
            VoicemailContract.Voicemails.IS_READ,
            VoicemailContract.Voicemails.TRANSCRIPTION,
        )
        val result = mutableListOf<VoicemailEntry>()
        try {
            resolver.query(
                VoicemailContract.Voicemails.CONTENT_URI,
                projection,
                null,
                null,
                "${VoicemailContract.Voicemails.DATE} DESC",
            )?.use { c ->
                val contactRepo = AndroidCallLogRepository(appContext)
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val number = c.getString(1)?.trim().orEmpty()
                    val dateMs = c.getLong(2)
                    val durationSec = c.getLong(3).coerceAtLeast(0L).toInt()
                    val isRead = if (c.isNull(4)) true else c.getInt(4) != 0
                    val transcription = c.getString(5)?.takeIf { it.isNotBlank() }
                    val matchedName = if (number.isNotEmpty()) {
                        kotlinx.coroutines.runBlocking { contactRepo.lookupNumber(number)?.name }
                    } else {
                        null
                    }
                    val displayName = matchedName ?: number.ifBlank { "Unknown caller" }
                    val dateLabel = formatVoicemailWhen(dateMs, nowMillis, zone)
                    val durLabel = "%d:%02d".format(durationSec / 60, durationSec % 60)
                    result.add(
                        VoicemailEntry(
                            id = id,
                            number = number,
                            displayName = displayName,
                            detailLine = "$dateLabel \u00B7 $durLabel",
                            durationSeconds = durationSec,
                            transcription = transcription,
                            isNew = !isRead,
                            contentUri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, id).toString(),
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.i(TAG, "Visual voicemail provider not accessible (requires carrier/default-dialer voicemail permission): ${e.message}")
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to query VoicemailContract", e)
        }
        return result
    }

    override suspend fun deleteVoicemail(voicemailId: Long): PhoneActionResult {
        if (!isUserUnlocked()) return PhoneActionResult.Error("Unlock device to delete voicemail.")
        return try {
            val uri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, voicemailId)
            val removed = resolver.delete(uri, null, null)
            if (removed > 0) PhoneActionResult.Ok else PhoneActionResult.Error("Could not delete voicemail.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to delete voicemail id=$voicemailId", e)
            PhoneActionResult.Error("Could not delete voicemail.")
        }
    }

    private fun resolveContactId(contactId: Long?, lookupUri: String?): Long? {
        if (contactId != null && contactId > 0L) return contactId
        if (!lookupUri.isNullOrBlank()) {
            return try {
                val resolved = ContactsContract.Contacts.lookupContact(resolver, Uri.parse(lookupUri))
                resolved?.lastPathSegment?.toLongOrNull()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to resolve contact lookupUri=$lookupUri", e)
                null
            }
        }
        return null
    }

    private fun findRawContactId(contactId: Long): Long? = try {
        resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID),
            "${RawContacts.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            "${RawContacts._ID} ASC",
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    } catch (e: Throwable) {
        Log.w(TAG, "Failed to find rawContactId for contactId=$contactId", e)
        null
    }

    private fun findContactIdForRaw(rawContactId: Long): Long? = try {
        resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.CONTACT_ID),
            "${RawContacts._ID} = ?",
            arrayOf(rawContactId.toString()),
            null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    } catch (e: Throwable) {
        Log.w(TAG, "Failed to find contactId for rawContactId=$rawContactId", e)
        null
    }

    private fun appendContactDataOps(
        ops: MutableList<ContentProviderOperation>,
        rawBackRef: Int?,
        rawContactId: Long?,
        first: String,
        last: String,
        fullName: String,
        company: String,
        phone: String,
        email: String,
        address: String,
        birthday: String,
        notes: String,
    ) {
        fun newDataBuilder(mimeType: String): ContentProviderOperation.Builder {
            val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.MIMETYPE, mimeType)
            if (rawBackRef != null) {
                b.withValueBackReference(Data.RAW_CONTACT_ID, rawBackRef)
            } else if (rawContactId != null) {
                b.withValue(Data.RAW_CONTACT_ID, rawContactId)
            }
            return b
        }

        if (fullName.isNotEmpty()) {
            ops.add(
                newDataBuilder(StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(StructuredName.DISPLAY_NAME, fullName)
                    .withValue(StructuredName.GIVEN_NAME, first)
                    .withValue(StructuredName.FAMILY_NAME, last)
                    .build(),
            )
        }
        if (company.isNotEmpty()) {
            ops.add(
                newDataBuilder(Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.COMPANY, company)
                    .withValue(Organization.TYPE, Organization.TYPE_WORK)
                    .build(),
            )
        }
        if (phone.isNotEmpty()) {
            ops.add(
                newDataBuilder(Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, phone)
                    .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
                    .build(),
            )
        }
        if (email.isNotEmpty()) {
            ops.add(
                newDataBuilder(Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, email)
                    .withValue(Email.TYPE, Email.TYPE_HOME)
                    .build(),
            )
        }
        if (address.isNotEmpty()) {
            ops.add(
                newDataBuilder(StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, address)
                    .withValue(StructuredPostal.TYPE, StructuredPostal.TYPE_HOME)
                    .build(),
            )
        }
        if (birthday.isNotEmpty()) {
            ops.add(
                newDataBuilder(Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.START_DATE, birthday)
                    .withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                    .build(),
            )
        }
        if (notes.isNotEmpty()) {
            ops.add(
                newDataBuilder(Note.CONTENT_ITEM_TYPE)
                    .withValue(Note.NOTE, notes)
                    .build(),
            )
        }
    }

    private fun formatPhoneLabel(type: Int, custom: String?): String {
        val label = Phone.getTypeLabel(appContext.resources, type, custom)?.toString()?.trim()
        return label?.takeIf { it.isNotEmpty() } ?: "Mobile"
    }

    private fun formatEmailLabel(type: Int, custom: String?): String {
        val label = Email.getTypeLabel(appContext.resources, type, custom)?.toString()?.trim()
        return label?.takeIf { it.isNotEmpty() } ?: "Home"
    }

    private fun formatAddressLabel(type: Int, custom: String?): String {
        val label = StructuredPostal.getTypeLabel(appContext.resources, type, custom)?.toString()?.trim()
        return label?.takeIf { it.isNotEmpty() } ?: "Home"
    }

    companion object {
        private const val TAG = "VibePhoneAuxRepo"
        private val time12hFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        private val dayOfWeekFormatter = DateTimeFormatter.ofPattern("EEEE", Locale.US)
        private val monthDayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

        fun formatVoicemailWhen(timestampMillis: Long, nowMillis: Long, zone: ZoneId): String {
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val zdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)
            val daysAgo = ChronoUnit.DAYS.between(zdt.toLocalDate(), today)
            val time = time12hFormatter.format(zdt)
            return when {
                daysAgo <= 0L -> "Today \u00B7 $time"
                daysAgo == 1L -> "Yesterday \u00B7 $time"
                daysAgo in 2L..6L -> "${dayOfWeekFormatter.format(zdt)} \u00B7 $time"
                else -> monthDayFormatter.format(zdt)
            }
        }
    }
}
