/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

/** Direction or outcome of a logged call. */
enum class CallKind {
    INCOMING,
    OUTGOING,
    MISSED,
    DECLINED,
    VOICEMAIL,
    ANSWERED_EXTERNALLY,
}

/** Caller ID presentation stored in CallLog.Calls.NUMBER_PRESENTATION. */
enum class NumberPresentation {
    ALLOWED,
    RESTRICTED,
    UNKNOWN,
    PAYPHONE,
}

/** A single call log entry, enriched with People contact metadata when matched. */
data class CallEntry(
    val id: Long,
    val number: String,
    val formattedNumber: String = number,
    val presentation: NumberPresentation = NumberPresentation.ALLOWED,
    val contactName: String? = null,
    val contactLabel: String? = null,
    val contactLookupUri: String? = null,
    val kind: CallKind,
    val timestampMillis: Long,
    val durationSeconds: Long = 0L,
    val isRead: Boolean = true,
) {
    val isKnownContact: Boolean
        get() = !contactName.isNullOrBlank()

    val isUnseenMissed: Boolean
        get() = kind == CallKind.MISSED && !isRead

    val isDialable: Boolean
        get() = presentation == NumberPresentation.ALLOWED &&
            PhoneFormatting.extractDialableNumber(number).isNotEmpty()

    val displayWho: String
        get() = when {
            isKnownContact -> contactName!!
            presentation == NumberPresentation.RESTRICTED -> "Withheld number"
            presentation == NumberPresentation.UNKNOWN -> "Unknown number"
            presentation == NumberPresentation.PAYPHONE -> "Payphone"
            else -> formattedNumber.ifBlank { number }.ifBlank { "Unknown number" }
        }

    val isWhoNumber: Boolean
        get() = !isKnownContact &&
            presentation == NumberPresentation.ALLOWED &&
            (formattedNumber.isNotBlank() || number.isNotBlank())

    val callerKey: String
        get() = when {
            !contactLookupUri.isNullOrBlank() -> "contact:$contactLookupUri"
            presentation != NumberPresentation.ALLOWED -> "pres:${presentation.name}"
            else -> "num:${PhoneFormatting.canonicalNumberKey(number)}"
        }
}

/** A day-grouped section in Recent calls or a caller's history. */
data class DayCallSection(
    val title: String,
    val calls: List<CallEntry>,
)

/** Live ContactsContract.PhoneLookup match for a dialed number. */
data class PhoneLookupMatch(
    val name: String,
    val label: String? = null,
    val contactLookupUri: String? = null,
)

/** State of live PhoneLookup on the Dial screen. */
sealed interface DialLookupState {
    data object Empty : DialLookupState
    data class Matched(val match: PhoneLookupMatch) : DialLookupState
    data object NotInPeople : DialLookupState
}

/** Aggregated view of one caller and their call history for CallerScreen. */
data class CallerProfile(
    val callerKey: String,
    val number: String,
    val formattedNumber: String,
    val presentation: NumberPresentation,
    val contactName: String?,
    val contactLabel: String?,
    val contactLookupUri: String?,
    val inPeopleSubtitle: String,
    val calls: List<CallEntry>,
) {
    val isKnownContact: Boolean
        get() = !contactName.isNullOrBlank()

    val isDialable: Boolean
        get() = presentation == NumberPresentation.ALLOWED &&
            PhoneFormatting.extractDialableNumber(number).isNotEmpty()

    val displayTitle: String
        get() = when {
            isKnownContact -> contactName!!
            presentation == NumberPresentation.RESTRICTED -> "Withheld number"
            presentation == NumberPresentation.UNKNOWN -> "Unknown number"
            presentation == NumberPresentation.PAYPHONE -> "Payphone"
            else -> formattedNumber.ifBlank { number }.ifBlank { "Unknown number" }
        }

    val isTitleTabular: Boolean
        get() = !isKnownContact &&
            presentation == NumberPresentation.ALLOWED &&
            (formattedNumber.isNotBlank() || number.isNotBlank())
}

/** One soft-deleted caller call-history batch stored until Put back or permanent Erase. */
data class DeletedCallBatch(
    val batchId: Long,
    val callerName: String,
    val formattedNumber: String,
    val isNumber: Boolean,
    val deletedAtMillis: Long,
    val calls: List<CallEntry>,
)
