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
    val firstName: String = "",
    val lastName: String = "",
    val company: String = "",
    val birthday: String = "",
    val starred: Boolean = false,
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

/** Kind of entry in a person's combined messages-and-calls timeline (mockup Mom). */
enum class TimelineEntryKind { Day, Call, IncomingMessage, OutgoingMessage }

/** One entry rendered on the combined messages-and-calls timeline for a contact. */
data class PersonTimelineEntry(
    val kind: TimelineEntryKind,
    val text: String,
    val time: String = "",
    val isNew: Boolean = false,
)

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

/** Editable draft state for New contact and Edit contact screens. */
data class PersonDraft(
    val personId: Long? = null,
    val rawContactId: Long? = null,
    val originalName: String? = null,
    val name: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val company: String = "",
    val birthday: String = "",
    val phones: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "Mobile")),
    val emails: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "Home")),
    val addresses: List<LabeledValue> = listOf(LabeledValue(value = "", kind = "Home")),
    val note: String = "",
) {
    /** Effective display name computed from explicit [name] or [firstName] + [lastName]. */
    val resolvedName: String
        get() {
            val combined = listOf(firstName.trim(), lastName.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            return combined.ifEmpty { name.trim() }
        }

    val canSave: Boolean
        get() = resolvedName.isNotEmpty()

    companion object {
        fun splitDisplayName(displayName: String): Pair<String, String> {
            val trimmed = displayName.trim()
            if (trimmed.isEmpty()) return "" to ""
            val space = trimmed.indexOf(' ')
            return if (space < 0) {
                trimmed to ""
            } else {
                trimmed.substring(0, space).trim() to trimmed.substring(space + 1).trim()
            }
        }

        fun empty(
            prefillName: String = "",
            prefillPhone: String = "",
            prefillEmail: String = "",
            prefillAddress: String = "",
            prefillNote: String = "",
            prefillCompany: String = "",
            prefillBirthday: String = "",
        ): PersonDraft {
            val (first, last) = splitDisplayName(prefillName)
            val phones = if (prefillPhone.isNotBlank()) {
                listOf(LabeledValue(value = prefillPhone, kind = "Mobile", isPrimary = true))
            } else {
                listOf(LabeledValue(value = "", kind = "Mobile"))
            }
            val emails = if (prefillEmail.isNotBlank()) {
                listOf(LabeledValue(value = prefillEmail, kind = "Home"))
            } else {
                listOf(LabeledValue(value = "", kind = "Home"))
            }
            val addresses = if (prefillAddress.isNotBlank()) {
                listOf(LabeledValue(value = prefillAddress, kind = "Home"))
            } else {
                listOf(LabeledValue(value = "", kind = "Home"))
            }
            return PersonDraft(
                name = prefillName,
                firstName = first,
                lastName = last,
                company = prefillCompany,
                birthday = prefillBirthday,
                phones = phones,
                emails = emails,
                addresses = addresses,
                note = prefillNote,
            )
        }

        fun fromPerson(person: Person): PersonDraft {
            val (first, last) = if (person.firstName.isNotBlank() || person.lastName.isNotBlank()) {
                person.firstName to person.lastName
            } else {
                splitDisplayName(person.name)
            }
            return PersonDraft(
                personId = person.id,
                rawContactId = person.rawContactId,
                originalName = person.name,
                name = person.name,
                firstName = first,
                lastName = last,
                company = person.company,
                birthday = person.birthday,
                phones = person.phones.ifEmpty { listOf(LabeledValue(value = "", kind = "Mobile")) },
                emails = person.emails.ifEmpty { listOf(LabeledValue(value = "", kind = "Home")) },
                addresses = person.addresses.ifEmpty { listOf(LabeledValue(value = "", kind = "Home")) },
                note = person.note,
            )
        }
    }
}
