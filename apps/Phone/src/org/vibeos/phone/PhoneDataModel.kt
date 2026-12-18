/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

/** Contact list sort preference (PhoneDisplayOptions). */
enum class ContactSortOrder(val id: String) {
    FIRST_NAME("first"),
    LAST_NAME("last");

    companion object {
        fun fromId(id: String?): ContactSortOrder =
            entries.firstOrNull { it.id == id } ?: FIRST_NAME
    }
}

/** Contact list name formatting preference (PhoneDisplayOptions). */
enum class ContactNameFormat(val id: String) {
    FIRST_FIRST("first"),
    LAST_FIRST("last");

    companion object {
        fun fromId(id: String?): ContactNameFormat =
            entries.firstOrNull { it.id == id } ?: FIRST_FIRST
    }
}

/** Theme choice stored in Display options (VibeOS v5 ships dark-only). */
enum class PhoneThemeOption(val id: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromId(id: String?): PhoneThemeOption =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/** Persisted Phone display options. */
data class PhoneDisplayOptions(
    val sortBy: ContactSortOrder = ContactSortOrder.FIRST_NAME,
    val nameFormat: ContactNameFormat = ContactNameFormat.FIRST_FIRST,
    val theme: PhoneThemeOption = PhoneThemeOption.SYSTEM,
)

/** Summary row of a contact in PhoneContacts, PhoneFavorites, and PhoneSearch. */
data class PhoneContactSummary(
    val id: Long,
    val lookupUri: String?,
    val firstName: String,
    val lastName: String,
    val displayName: String,
    val primaryPhone: String,
    val primaryPhoneLabel: String = "Mobile",
    val starred: Boolean = false,
) {
    fun formattedName(format: ContactNameFormat): String {
        val first = firstName.trim()
        val last = lastName.trim()
        return when (format) {
            ContactNameFormat.FIRST_FIRST -> {
                if (first.isNotEmpty() && last.isNotEmpty()) "$first $last"
                else displayName.ifBlank { first.ifBlank { last } }
            }
            ContactNameFormat.LAST_FIRST -> {
                if (first.isNotEmpty() && last.isNotEmpty()) "$last, $first"
                else displayName.ifBlank { last.ifBlank { first } }
            }
        }
    }

    fun sortKey(sortBy: ContactSortOrder): String = when (sortBy) {
        ContactSortOrder.FIRST_NAME -> firstName.ifBlank { displayName }.trim()
        ContactSortOrder.LAST_NAME -> lastName.ifBlank { firstName.ifBlank { displayName } }.trim()
    }
}

/** Typed contact info field (phone, email, postal address). */
data class ContactLabeledValue(
    val value: String,
    val label: String,
)

/** Full contact record rendered in PhoneContactDetails and edited in PhoneEditContact. */
data class PhoneContactDetail(
    val id: Long,
    val rawContactId: Long? = null,
    val lookupUri: String? = null,
    val firstName: String = "",
    val lastName: String = "",
    val displayName: String = "",
    val company: String = "",
    val phones: List<ContactLabeledValue> = emptyList(),
    val emails: List<ContactLabeledValue> = emptyList(),
    val addresses: List<ContactLabeledValue> = emptyList(),
    val birthday: String = "",
    val notes: String = "",
    val starred: Boolean = false,
) {
    val resolvedName: String
        get() = displayName.ifBlank {
            listOf(firstName.trim(), lastName.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        }.ifBlank { phones.firstOrNull()?.value.orEmpty() }
}

/** Editable form draft for creating or updating a contact via ContactsContract. */
data class ContactFormDraft(
    val contactId: Long? = null,
    val rawContactId: Long? = null,
    val firstName: String = "",
    val lastName: String = "",
    val company: String = "",
    val phone: String = "",
    val phoneLabel: String = "Mobile",
    val email: String = "",
    val emailLabel: String = "Home",
    val address: String = "",
    val addressLabel: String = "Home",
    val birthday: String = "",
    val notes: String = "",
)

/** Visual voicemail item loaded from VoicemailContract.Voicemails. */
data class VoicemailEntry(
    val id: Long,
    val number: String,
    val displayName: String,
    val detailLine: String,
    val durationSeconds: Int,
    val transcription: String? = null,
    val isNew: Boolean = false,
    val contentUri: String? = null,
)

/** Blocked phone number entry backed by Android's BlockedNumberContract. */
data class BlockedNumberEntry(
    val id: Long,
    val number: String,
)

/** Display item for one recent call row in PhoneRecents (supports grouped repeat counts). */
data class RecentCallDisplayItem(
    val primaryEntry: CallEntry,
    val nameWithCount: String,
    val detailLine: String,
    val callTargetName: String,
    val isNew: Boolean,
)

/** Day section of recent calls for PhoneRecents. */
data class RecentDayGroup(
    val dayTitle: String,
    val items: List<RecentCallDisplayItem>,
)

/** Result of an operation that can fail with a real user-visible reason. */
sealed interface PhoneActionResult {
    data object Ok : PhoneActionResult
    data class Error(val message: String) : PhoneActionResult
}
