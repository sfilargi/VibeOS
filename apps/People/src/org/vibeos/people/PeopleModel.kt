/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

/**
 * A single value with its human-written kind (e.g. "+44 7700 900 412" / "Mobile").
 * [isPrimary] reflects ContactsContract.Data.IS_SUPER_PRIMARY for phone numbers.
 */
data class LabeledValue(
    val id: Long = 0L,
    val value: String,
    val kind: String,
    val isPrimary: Boolean = false,
)

/**
 * One person in the address book, either active (from ContactsProvider) or soft-deleted
 * (held in [PeopleDeletedStore] until put back or permanently erased).
 */
data class Person(
    val id: Long,
    val lookupKey: String? = null,
    val rawContactId: Long? = null,
    val name: String,
    val phones: List<LabeledValue> = emptyList(),
    val emails: List<LabeledValue> = emptyList(),
    val addresses: List<LabeledValue> = emptyList(),
    val note: String = "",
    val deletedAtMillis: Long? = null,
) {
    /** Index of the chosen number for Call and Message (explicit user choice, defaults to 0). */
    val chosenPhoneIndex: Int
        get() {
            if (phones.isEmpty()) return -1
            val primary = phones.indexOfFirst { it.isPrimary }
            return if (primary >= 0) primary else 0
        }

    /** The chosen phone number to call or message, or null if the person has no numbers. */
    val preferredPhone: LabeledValue?
        get() = phones.getOrNull(chosenPhoneIndex)
}

/** Alphabetical group of people under one leading letter section. */
data class LetterGroup(
    val letter: String,
    val people: List<Person>,
)

/** Live last-call and last-message timestamps shown on a person's page. */
data class PersonActivitySummary(
    val lastCallMillis: Long? = null,
    val lastCallMissed: Boolean = false,
    val lastMessageMillis: Long? = null,
)

/** Editable draft state for New person and Edit screens. */
data class PersonDraft(
    val personId: Long? = null,
    val rawContactId: Long? = null,
    val originalName: String? = null,
    val name: String = "",
    val phones: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "")),
    val emails: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "")),
    val addresses: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "")),
    val note: String = "",
) {
    val canSave: Boolean
        get() = name.trim().isNotEmpty()

    companion object {
        fun empty(
            prefillName: String = "",
            prefillPhone: String = "",
            prefillEmail: String = "",
            prefillAddress: String = "",
            prefillNote: String = "",
        ): PersonDraft {
            val phones = if (prefillPhone.isNotBlank()) {
                listOf(LabeledValue(value = prefillPhone, kind = "Mobile", isPrimary = true), LabeledValue(value = "", kind = ""))
            } else {
                listOf(LabeledValue(value = "", kind = ""))
            }
            val emails = if (prefillEmail.isNotBlank()) {
                listOf(LabeledValue(value = prefillEmail, kind = "Work"), LabeledValue(value = "", kind = ""))
            } else {
                listOf(LabeledValue(value = "", kind = ""))
            }
            val addresses = if (prefillAddress.isNotBlank()) {
                listOf(LabeledValue(value = prefillAddress, kind = "Home"), LabeledValue(value = "", kind = ""))
            } else {
                listOf(LabeledValue(value = "", kind = ""))
            }
            return PersonDraft(
                name = prefillName,
                phones = phones,
                emails = emails,
                addresses = addresses,
                note = prefillNote,
            )
        }

        fun fromPerson(person: Person): PersonDraft = PersonDraft(
            personId = person.id,
            rawContactId = person.rawContactId,
            originalName = person.name,
            name = person.name,
            phones = person.phones + LabeledValue(value = "", kind = ""),
            emails = person.emails + LabeledValue(value = "", kind = ""),
            addresses = person.addresses + LabeledValue(value = "", kind = ""),
            note = person.note,
        )
    }
}
