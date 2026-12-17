/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import java.util.Locale

/** Data contract for RamsPhone call log, People lookup, and reversible soft-delete. */
interface CallLogRepository {
    suspend fun loadRecentCalls(): List<CallEntry>
    suspend fun loadInPeopleSubtitle(contactLookupUri: String?): String
    suspend fun lookupNumber(number: String): PhoneLookupMatch?
    suspend fun markCallsRead(callIds: List<Long>)
    suspend fun softDeleteCallerCalls(caller: CallerProfile, deletedAtMillis: Long): Long
    suspend fun loadDeletedBatches(): List<DeletedCallBatch>
    suspend fun restoreDeletedBatch(batchId: Long)
    suspend fun eraseAllDeleted()
    suspend fun resolveNumberFromContactUri(uri: Uri): String?
}

/**
 * Production Android implementation backed by CallLog.Calls, ContactsContract.PhoneLookup,
 * and PhoneDeletedStore. Guards Direct Boot (BFU) and missing runtime permissions gracefully.
 */
class AndroidCallLogRepository(private val context: Context) : CallLogRepository {
    private val appContext: Context = context.applicationContext
    private val deletedStore: PhoneDeletedStore by lazy { PhoneDeletedStore(appContext) }

    private fun isUserUnlocked(): Boolean {
        val um = appContext.getSystemService(UserManager::class.java)
        return um?.isUserUnlocked ?: true
    }

    private fun hasPermission(permission: String): Boolean =
        appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override suspend fun loadRecentCalls(): List<CallEntry> {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.READ_CALL_LOG)) {
            return emptyList()
        }
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.NUMBER_PRESENTATION,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.IS_READ,
            CallLog.Calls.NEW,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.CACHED_NUMBER_TYPE,
            CallLog.Calls.CACHED_NUMBER_LABEL,
            CallLog.Calls.CACHED_FORMATTED_NUMBER,
            CallLog.Calls.CACHED_LOOKUP_URI,
        )
        val canReadContacts = hasPermission(Manifest.permission.READ_CONTACTS)
        val lookupCache = HashMap<String, PhoneLookupMatch?>()
        val countryIso = resolveCountryIso(appContext)
        val entries = mutableListOf<CallEntry>()

        runCatching {
            appContext.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val rawNumber = c.getString(1).orEmpty()
                    val presentation = mapPresentation(c.getInt(2))
                    val kind = mapCallKind(c.getInt(3))
                    val dateMs = c.getLong(4)
                    val durationSec = c.getLong(5).coerceAtLeast(0L)
                    val isReadCol = if (c.isNull(6)) 1 else c.getInt(6)
                    val isNewCol = if (c.isNull(7)) 0 else c.getInt(7)
                    val isRead = if (kind == CallKind.MISSED) {
                        isReadCol != 0 && isNewCol == 0
                    } else {
                        true
                    }
                    val cachedName = c.getString(8)?.takeIf { it.isNotBlank() }
                    val cachedType = c.getInt(9)
                    val cachedLabel = c.getString(10)
                    val cachedFormatted = c.getString(11)?.takeIf { it.isNotBlank() }
                    val cachedLookupUri = c.getString(12)?.takeIf { it.isNotBlank() }

                    val liveMatch = if (
                        canReadContacts &&
                        presentation == NumberPresentation.ALLOWED &&
                        rawNumber.isNotBlank()
                    ) {
                        val key = PhoneFormatting.canonicalNumberKey(rawNumber)
                        lookupCache.getOrPut(key) { queryPhoneLookup(rawNumber) }
                    } else {
                        null
                    }

                    val contactName = liveMatch?.name ?: if (!canReadContacts) cachedName else null
                    val contactLabel = liveMatch?.label ?: if (contactName != null) {
                        formatPhoneTypeLabel(cachedType, cachedLabel)
                    } else {
                        null
                    }
                    val contactLookupUri = liveMatch?.contactLookupUri
                        ?: if (contactName != null) cachedLookupUri else null

                    val formatted = cachedFormatted
                        ?: formatNumberForDisplay(rawNumber, countryIso)

                    entries.add(
                        CallEntry(
                            id = id,
                            number = rawNumber,
                            formattedNumber = formatted,
                            presentation = presentation,
                            contactName = contactName,
                            contactLabel = contactLabel,
                            contactLookupUri = contactLookupUri,
                            kind = kind,
                            timestampMillis = dateMs,
                            durationSeconds = durationSec,
                            isRead = isRead,
                        ),
                    )
                }
            }
        }
        return entries
    }

    override suspend fun loadInPeopleSubtitle(contactLookupUri: String?): String {
        if (contactLookupUri.isNullOrBlank() ||
            !isUserUnlocked() ||
            !hasPermission(Manifest.permission.READ_CONTACTS)
        ) {
            return "Open in People"
        }
        return runCatching {
            val lookupUri = Uri.parse(contactLookupUri)
            val contactUri = ContactsContract.Contacts.lookupContact(appContext.contentResolver, lookupUri)
                ?: return@runCatching "Open in People"
            val contactId = contactUri.lastPathSegment?.toLongOrNull()
                ?: return@runCatching "Open in People"

            var phones = 0
            var emails = 0
            var addresses = 0
            var hasNote = false

            appContext.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1),
                "${ContactsContract.Data.CONTACT_ID} = ?",
                arrayOf(contactId.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(0) ?: continue
                    val value = c.getString(1)?.trim().orEmpty()
                    if (value.isEmpty()) continue
                    when (mime) {
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> phones++
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> emails++
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> addresses++
                        ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> hasNote = true
                    }
                }
            }
            PhoneFormatting.formatInPeopleSubtitle(phones, emails, addresses, hasNote)
        }.getOrDefault("Open in People")
    }

    override suspend fun lookupNumber(number: String): PhoneLookupMatch? {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return null
        }
        val dialable = PhoneFormatting.extractDialableNumber(number)
        if (dialable.isEmpty()) return null
        return queryPhoneLookup(dialable)
    }

    override suspend fun markCallsRead(callIds: List<Long>) {
        if (callIds.isEmpty() || !isUserUnlocked() || !hasPermission(Manifest.permission.WRITE_CALL_LOG)) {
            return
        }
        val values = ContentValues().apply {
            put(CallLog.Calls.IS_READ, 1)
            put(CallLog.Calls.NEW, 0)
        }
        for (chunk in callIds.chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.toString() }.toTypedArray()
            runCatching {
                appContext.contentResolver.update(
                    CallLog.Calls.CONTENT_URI,
                    values,
                    "${CallLog.Calls._ID} IN ($placeholders)",
                    args,
                )
            }
        }
    }

    override suspend fun softDeleteCallerCalls(caller: CallerProfile, deletedAtMillis: Long): Long {
        if (!isUserUnlocked() ||
            caller.calls.isEmpty() ||
            !hasPermission(Manifest.permission.WRITE_CALL_LOG)
        ) {
            return -1L
        }
        val batchId = deletedStore.saveDeletedBatch(caller, deletedAtMillis)
        val ids = caller.calls.map { it.id }.filter { it > 0L }
        var deletedAnyChunk = false
        for (chunk in ids.chunked(SQLITE_IN_CHUNK_SIZE)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.toString() }.toTypedArray()
            val result = runCatching {
                appContext.contentResolver.delete(
                    CallLog.Calls.CONTENT_URI,
                    "${CallLog.Calls._ID} IN ($placeholders)",
                    args,
                )
            }
            if (result.isSuccess) {
                deletedAnyChunk = true
            } else if (!deletedAnyChunk) {
                runCatching { deletedStore.removeBatch(batchId) }
                return -1L
            }
        }
        return batchId
    }

    override suspend fun loadDeletedBatches(): List<DeletedCallBatch> {
        if (!isUserUnlocked()) return emptyList()
        return runCatching { deletedStore.loadBatches() }.getOrDefault(emptyList())
    }

    override suspend fun restoreDeletedBatch(batchId: Long) {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.WRITE_CALL_LOG)) return
        val batch = runCatching { deletedStore.getBatch(batchId) }.getOrNull() ?: return
        var allInserted = true
        for (call in batch.calls) {
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, call.number)
                put(CallLog.Calls.NUMBER_PRESENTATION, toPlatformPresentation(call.presentation))
                put(CallLog.Calls.TYPE, toPlatformCallType(call.kind))
                put(CallLog.Calls.DATE, call.timestampMillis)
                put(CallLog.Calls.DURATION, call.durationSeconds)
                put(CallLog.Calls.IS_READ, if (call.isRead) 1 else 0)
                put(CallLog.Calls.NEW, if (call.isUnseenMissed) 1 else 0)
                if (!call.contactName.isNullOrBlank()) {
                    put(CallLog.Calls.CACHED_NAME, call.contactName)
                }
                if (call.formattedNumber.isNotBlank()) {
                    put(CallLog.Calls.CACHED_FORMATTED_NUMBER, call.formattedNumber)
                }
                if (!call.contactLookupUri.isNullOrBlank()) {
                    put(CallLog.Calls.CACHED_LOOKUP_URI, call.contactLookupUri)
                }
            }
            val inserted = runCatching {
                appContext.contentResolver.insert(CallLog.Calls.CONTENT_URI, values)
            }.getOrNull()
            if (inserted == null) {
                allInserted = false
            }
        }
        if (allInserted) {
            runCatching { deletedStore.removeBatch(batchId) }
        }
    }

    override suspend fun eraseAllDeleted() {
        if (!isUserUnlocked()) return
        runCatching { deletedStore.eraseAll() }
    }

    override suspend fun resolveNumberFromContactUri(uri: Uri): String? {
        if (!isUserUnlocked() || !hasPermission(Manifest.permission.READ_CONTACTS)) {
            return null
        }
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun queryPhoneLookup(number: String): PhoneLookupMatch? {
        val lookupUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(number),
        )
        val projection = arrayOf(
            ContactsContract.PhoneLookup._ID,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.TYPE,
            ContactsContract.PhoneLookup.LABEL,
        )
        return runCatching {
            appContext.contentResolver.query(lookupUri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val id = c.getLong(0)
                val lookupKey = c.getString(1)
                val name = c.getString(2)?.takeIf { it.isNotBlank() } ?: return@use null
                val type = c.getInt(3)
                val customLabel = c.getString(4)
                val label = formatPhoneTypeLabel(type, customLabel)
                val contactUri = if (!lookupKey.isNullOrBlank()) {
                    ContactsContract.Contacts.getLookupUri(id, lookupKey)?.toString()
                } else {
                    null
                }
                PhoneLookupMatch(
                    name = name,
                    label = label,
                    contactLookupUri = contactUri,
                )
            }
        }.getOrNull()
    }

    private fun formatPhoneTypeLabel(type: Int, customLabel: String?): String? {
        if (type == 0 && customLabel.isNullOrBlank()) return null
        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
            appContext.resources,
            type,
            customLabel,
        )?.toString()?.trim()
        return label?.takeIf { it.isNotEmpty() }
    }

    private fun formatNumberForDisplay(raw: String, countryIso: String?): String {
        if (raw.isBlank()) return ""
        if (countryIso.isNullOrBlank()) return raw
        return try {
            PhoneNumberUtils.formatNumber(raw, countryIso)?.takeIf { it.isNotBlank() } ?: raw
        } catch (e: Throwable) {
            Log.w(TAG, "PhoneNumberUtils.formatNumber failed for countryIso=$countryIso", e)
            raw
        }
    }

    companion object {
        private const val TAG = "RamsPhoneCallLog"
        internal const val SQLITE_IN_CHUNK_SIZE = 500

        /**
         * Resolves ISO 3166-1 alpha-2 country code via TelephonyManager
         * (`networkCountryIso` -> `simCountryIso` -> `Locale.getDefault().country`),
         * returning `null` if none is available.
         */
        fun resolveCountryIso(context: Context): String? {
            val tm = context.getSystemService(TelephonyManager::class.java)
            val networkIso = try {
                tm?.networkCountryIso
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read TelephonyManager.networkCountryIso", e)
                null
            }
            val simIso = try {
                tm?.simCountryIso
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to read TelephonyManager.simCountryIso", e)
                null
            }
            return PhoneFormatting.resolveCountryIso(
                networkCountryIso = networkIso,
                simCountryIso = simIso,
                localeCountry = Locale.getDefault().country,
            )
        }

        fun mapCallKind(type: Int): CallKind = when (type) {
            CallLog.Calls.INCOMING_TYPE -> CallKind.INCOMING
            CallLog.Calls.OUTGOING_TYPE -> CallKind.OUTGOING
            CallLog.Calls.MISSED_TYPE -> CallKind.MISSED
            CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> CallKind.DECLINED
            CallLog.Calls.VOICEMAIL_TYPE -> CallKind.VOICEMAIL
            CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> CallKind.ANSWERED_EXTERNALLY
            else -> CallKind.INCOMING
        }

        fun toPlatformCallType(kind: CallKind): Int = when (kind) {
            CallKind.INCOMING -> CallLog.Calls.INCOMING_TYPE
            CallKind.OUTGOING -> CallLog.Calls.OUTGOING_TYPE
            CallKind.MISSED -> CallLog.Calls.MISSED_TYPE
            CallKind.DECLINED -> CallLog.Calls.REJECTED_TYPE
            CallKind.VOICEMAIL -> CallLog.Calls.VOICEMAIL_TYPE
            CallKind.ANSWERED_EXTERNALLY -> CallLog.Calls.ANSWERED_EXTERNALLY_TYPE
        }

        fun mapPresentation(presentation: Int): NumberPresentation = when (presentation) {
            CallLog.Calls.PRESENTATION_RESTRICTED -> NumberPresentation.RESTRICTED
            CallLog.Calls.PRESENTATION_UNKNOWN -> NumberPresentation.UNKNOWN
            CallLog.Calls.PRESENTATION_PAYPHONE -> NumberPresentation.PAYPHONE
            else -> NumberPresentation.ALLOWED
        }

        fun toPlatformPresentation(presentation: NumberPresentation): Int = when (presentation) {
            NumberPresentation.ALLOWED -> CallLog.Calls.PRESENTATION_ALLOWED
            NumberPresentation.RESTRICTED -> CallLog.Calls.PRESENTATION_RESTRICTED
            NumberPresentation.UNKNOWN -> CallLog.Calls.PRESENTATION_UNKNOWN
            NumberPresentation.PAYPHONE -> CallLog.Calls.PRESENTATION_PAYPHONE
        }

        /**
         * Places a call via TelecomManager.placeCall, routing emergency numbers through
         * TeleService's EmergencyDialer and falling back gracefully if CALL_PHONE is absent.
         */
        fun placeCall(context: Context, rawNumber: String): Boolean {
            val dialable = PhoneFormatting.extractDialableNumber(rawNumber)
            if (dialable.isEmpty()) return false
            val telUri = Uri.fromParts("tel", dialable, null)
            val telecom = context.getSystemService(TelecomManager::class.java)
            val telephony = context.getSystemService(TelephonyManager::class.java)

            val isEmergency = try {
                telephony?.isEmergencyNumber(dialable) == true
            } catch (e: Throwable) {
                Log.w(TAG, "TelephonyManager.isEmergencyNumber failed", e)
                false
            }
            if (isEmergency) {
                // Emergency calls always route through the stock EmergencyDialer path.
                val emergencyIntent = (
                    try {
                        telecom?.createLaunchEmergencyDialerIntent(dialable)
                    } catch (e: Throwable) {
                        Log.e(TAG, "TelecomManager.createLaunchEmergencyDialerIntent failed", e)
                        null
                    } ?: Intent(Intent.ACTION_DIAL_EMERGENCY, telUri)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(emergencyIntent)
                    true
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to launch EmergencyDialer", e)
                    false
                }
            }

            val hasCallPerm =
                context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            if (hasCallPerm && telecom != null) {
                val placed = try {
                    telecom.placeCall(telUri, Bundle())
                    true
                } catch (e: Throwable) {
                    Log.e(TAG, "TelecomManager.placeCall failed", e)
                    false
                }
                if (placed) return true
            }
            return try {
                val intent = Intent(if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL, telUri)
                context.startActivity(intent)
                true
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to launch dial/call intent", e)
                false
            }
        }
    }
}
