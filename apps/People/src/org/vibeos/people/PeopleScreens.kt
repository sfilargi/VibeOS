/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.vibeos.rams.design.BackNote
import org.vibeos.rams.design.Choice
import org.vibeos.rams.design.Field
import org.vibeos.rams.design.FieldLabel
import org.vibeos.rams.design.FieldPair
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.FormField
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Hairline
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.PageRow
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section
import java.time.ZoneId

/**
 * Main People list (covers `people-list`, `people-list-end`, and `people-empty`).
 * Alphabetical by display name as written, 62dp tile-free rows, full hairlines,
 * filled search field, and Deleted PageRow at the end of the list.
 */
@Composable
fun ColumnScope.PeopleListContent(
    groups: List<LetterGroup>,
    totalPeopleCount: Int,
    deletedCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenPerson: (Person) -> Unit,
    onNewPerson: () -> Unit,
    onOpenDeleted: () -> Unit,
    onClose: () -> Unit,
    pickMode: Boolean = false,
    showSearch: Boolean = true,
    scrollable: Boolean = true,
    onImportFromFile: (() -> Unit)? = null,
    onExportToFile: (() -> Unit)? = null,
    transferBanner: String? = null,
    canCancelTransfer: Boolean = false,
    onCancelTransfer: () -> Unit = {},
) {
    Header(if (pickMode) "Choose a person" else "People", onClose = onClose)

    if (transferBanner != null) {
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(
                text = transferBanner,
                size = 14.sp,
                color = Rams.QuietInk,
                modifier = Modifier.weight(1f),
            )
            if (canCancelTransfer) {
                HairlineButton("Cancel", onClick = onCancelTransfer, color = Rams.QuietInk)
            }
        }
    }

    if (totalPeopleCount == 0 && searchQuery.isEmpty()) {
        Spacer(Modifier.height(28.dp))
        Label("No people.", size = 17.sp, color = Rams.QuietInk)
        if (deletedCount > 0 && !pickMode) {
            Spacer(Modifier.height(28.dp))
            Hairline()
            PageRow(
                title = "Deleted",
                state = PeopleFormatting.formatDeletedRowSubtitle(deletedCount),
                onClick = onOpenDeleted,
            )
        }
        if (onImportFromFile != null && !pickMode) {
            Section("Files")
            PageRow(
                title = "Import from file",
                state = "Add people from a .vcf file",
                onClick = onImportFromFile,
            )
        }
        Spacer(Modifier.weight(1f))
        Footer {
            Spacer(Modifier.weight(1f))
            if (!pickMode) {
                ForwardButton("New person", onClick = onNewPerson)
            }
        }
        return
    }

    if (showSearch) {
        Spacer(Modifier.height(16.dp))
        Field(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = "Search people",
            modifier = Modifier.fillMaxWidth(),
            search = true,
            contentDescription = "Search people",
        )
    }

    val listModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(listModifier) {
        if (groups.isEmpty() && searchQuery.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Label("No person matching “${searchQuery.trim()}”.", size = 17.sp, color = Rams.QuietInk)
        } else {
            groups.forEach { group ->
                LetterSection(
                    letter = group.letter,
                    people = group.people,
                    onOpenPerson = onOpenPerson,
                )
            }
            if (deletedCount > 0 && searchQuery.isEmpty() && !pickMode) {
                Spacer(Modifier.height(28.dp))
                Hairline()
                PageRow(
                    title = "Deleted",
                    state = PeopleFormatting.formatDeletedRowSubtitle(deletedCount),
                    onClick = onOpenDeleted,
                )
            }
            if ((onImportFromFile != null || onExportToFile != null) && searchQuery.isEmpty() && !pickMode) {
                Section("Files")
                if (onImportFromFile != null) {
                    PageRow(
                        title = "Import from file",
                        state = "Add people from a .vcf file",
                        onClick = onImportFromFile,
                    )
                    if (onExportToFile != null) {
                        Hairline()
                    }
                }
                if (onExportToFile != null) {
                    PageRow(
                        title = "Export to file",
                        state = "Save all people to a .vcf file",
                        onClick = onExportToFile,
                    )
                }
            }
        }
    }

    Footer {
        Label(PeopleFormatting.formatPeopleCount(totalPeopleCount), size = 15.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        if (!pickMode) {
            ForwardButton("New person", onClick = onNewPerson)
        }
    }
}

/**
 * A person's own page (covers `people-person` and `people-person-numbers`).
 * Untitled header with Back to People, 34sp Light Name, detail rows, explicit Choice when
 * there are multiple numbers, In Phone / In Messages / Edit page rows, and Delete / Call footer.
 */
@Composable
fun ColumnScope.PersonDetailContent(
    person: Person,
    activitySummary: PersonActivitySummary,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onChoosePhone: (Int) -> Unit,
    onOpenPhone: () -> Unit,
    onOpenMessages: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCall: (String) -> Unit,
    onShare: (() -> Unit)? = null,
    scrollable: Boolean = true,
) {
    Header(null, back = "People", onBack = onBack, onClose = onClose)
    Name(person.name)
    Spacer(Modifier.height(16.dp))

    val bodyModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(bodyModifier) {
        person.phones.forEach { phone ->
            DetailRow(phone.value, phone.kind, tabular = true)
            Hairline()
        }

        if (person.phones.size > 1) {
            Spacer(Modifier.height(20.dp))
            Choice(
                label = "Number to call and message",
                options = PeopleFormatting.phoneChoiceLabels(person.phones),
                chosen = person.chosenPhoneIndex,
                onChoose = onChoosePhone,
            )
            Spacer(Modifier.height(20.dp))
            Hairline()
        }

        person.emails.forEach { email ->
            DetailRow(email.value, email.kind)
            Hairline()
        }

        person.addresses.forEach { address ->
            DetailRow(address.value, address.kind)
            Hairline()
        }

        if (person.note.isNotBlank()) {
            DetailRow(person.note, "Note")
            Hairline()
        }

        PageRow(
            title = "In Phone",
            state = PeopleFormatting.formatInPhoneSubtitle(activitySummary, nowMillis, zone),
            onClick = onOpenPhone,
        )
        Hairline()
        PageRow(
            title = "In Messages",
            state = PeopleFormatting.formatInMessagesSubtitle(activitySummary, nowMillis, zone),
            onClick = onOpenMessages,
        )
        Hairline()
        PageRow(
            title = "Edit",
            state = "Name, numbers, addresses and the note",
            onClick = onEdit,
        )
        Hairline()
        if (onShare != null) {
            PageRow(
                title = "Share",
                state = "Send as a .vcf contact file",
                onClick = onShare,
            )
            Hairline()
        }
    }

    Footer {
        HairlineButton("Delete", onClick = onDelete, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        val preferred = person.preferredPhone
        if (preferred != null) {
            HairlineButton(
                text = "Call",
                onClick = { onCall(preferred.value) },
                color = Rams.Green,
                main = true,
            )
        }
    }
}

/**
 * New person / Edit person form (covers `people-new` and `people-edit`).
 * Filled fields, 112dp kind fields with trailing blank row to add more, BackNote, and Save.
 */
@Composable
fun ColumnScope.PersonFormContent(
    draft: PersonDraft,
    isEdit: Boolean,
    onDraftChange: (PersonDraft) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    backNoteOverride: String? = null,
    scrollable: Boolean = true,
) {
    val headerTitle = if (isEdit) "Edit" else "New person"
    val backTarget = if (isEdit) (draft.originalName ?: "People") else "People"
    val backNote = backNoteOverride ?: if (isEdit) {
        "Back leaves ${draft.originalName ?: "this person"} unchanged."
    } else {
        "Back leaves People as it was."
    }

    Header(headerTitle, back = backTarget, close = false, onBack = onBack)
    Spacer(Modifier.height(16.dp))

    val bodyModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(bodyModifier) {
        FormField(
            label = "Name",
            text = draft.name,
            onTextChange = { onDraftChange(draft.copy(name = it)) },
            example = if (isEdit) "" else "Anna Weber",
            singleLine = true,
        )

        FieldLabel("Numbers")
        draft.phones.forEachIndexed { index, phone ->
            FieldPair(
                value = phone.value,
                onValueChange = { updated ->
                    val next = draft.phones.toMutableList()
                    next[index] = phone.copy(value = updated)
                    onDraftChange(draft.copy(phones = PeopleFormatting.ensureTrailingBlank(next)))
                },
                kind = phone.kind,
                onKindChange = { updatedKind ->
                    val next = draft.phones.toMutableList()
                    next[index] = phone.copy(kind = updatedKind)
                    onDraftChange(draft.copy(phones = PeopleFormatting.ensureTrailingBlank(next)))
                },
                example = "Add a number",
                kindExample = "Mobile",
                tabular = phone.value.isNotEmpty(),
                valueKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            if (index < draft.phones.lastIndex) {
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(20.dp))

        FieldLabel("Email")
        draft.emails.forEachIndexed { index, email ->
            FieldPair(
                value = email.value,
                onValueChange = { updated ->
                    val next = draft.emails.toMutableList()
                    next[index] = email.copy(value = updated)
                    onDraftChange(draft.copy(emails = PeopleFormatting.ensureTrailingBlank(next)))
                },
                kind = email.kind,
                onKindChange = { updatedKind ->
                    val next = draft.emails.toMutableList()
                    next[index] = email.copy(kind = updatedKind)
                    onDraftChange(draft.copy(emails = PeopleFormatting.ensureTrailingBlank(next)))
                },
                example = "Add an email",
                kindExample = "Work",
                valueKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            if (index < draft.emails.lastIndex) {
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(20.dp))

        FieldLabel("Addresses")
        draft.addresses.forEachIndexed { index, address ->
            FieldPair(
                value = address.value,
                onValueChange = { updated ->
                    val next = draft.addresses.toMutableList()
                    next[index] = address.copy(value = updated)
                    onDraftChange(draft.copy(addresses = PeopleFormatting.ensureTrailingBlank(next)))
                },
                kind = address.kind,
                onKindChange = { updatedKind ->
                    val next = draft.addresses.toMutableList()
                    next[index] = address.copy(kind = updatedKind)
                    onDraftChange(draft.copy(addresses = PeopleFormatting.ensureTrailingBlank(next)))
                },
                example = "Add an address",
                kindExample = "Home",
            )
            if (index < draft.addresses.lastIndex) {
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(20.dp))

        FormField(
            label = "Note",
            text = draft.note,
            onTextChange = { onDraftChange(draft.copy(note = it)) },
        )
        BackNote(backNote)
    }

    Footer {
        Spacer(Modifier.weight(1f))
        if (draft.canSave) {
            ForwardButton("Save", onClick = onSave)
        } else {
            HairlineButton("Save", onClick = {}, color = Rams.QuietInk, enabled = false)
        }
    }
}

/**
 * Deleted people list (covers `people-deleted`).
 * Newest deleted first, each row opens the deleted person; Erase section at the end.
 */
@Composable
fun ColumnScope.PeopleDeletedContent(
    deletedPeople: List<Person>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onOpenDeletedPerson: (Person) -> Unit,
    onOpenErase: () -> Unit,
    scrollable: Boolean = true,
) {
    Header("Deleted", back = "People", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))

    if (deletedPeople.isEmpty()) {
        Spacer(Modifier.height(12.dp))
        Label("No deleted people.", size = 17.sp, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        return
    }

    val bodyModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(bodyModifier) {
        deletedPeople.forEachIndexed { index, person ->
            DetailRow(
                value = person.name,
                kind = PeopleFormatting.formatDeletedAt(
                    deletedAtMillis = person.deletedAtMillis ?: nowMillis,
                    nowMillis = nowMillis,
                    zone = zone,
                ),
                onClick = { onOpenDeletedPerson(person) },
            )
            if (index < deletedPeople.lastIndex) {
                Hairline()
            }
        }
        Section("Erase")
        PageRow(
            title = "Erase deleted people",
            state = PeopleFormatting.formatEraseRowSubtitle(deletedPeople.size),
            onClick = onOpenErase,
        )
    }
}

/**
 * Read-only deleted person page (covers `people-deleted-person`).
 * Put back at footer right restores the person to ContactsProvider.
 */
@Composable
fun ColumnScope.PeopleDeletedPersonContent(
    person: Person,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit,
    onClose: () -> Unit,
    onPutBack: () -> Unit,
    scrollable: Boolean = true,
) {
    Header(null, back = "Deleted", onBack = onBack, onClose = onClose)
    Name(person.name)
    Spacer(Modifier.height(16.dp))
    Label(
        text = PeopleFormatting.formatDeletedBanner(
            deletedAtMillis = person.deletedAtMillis ?: nowMillis,
            nowMillis = nowMillis,
            zone = zone,
        ),
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.height(16.dp))
    Hairline()

    val bodyModifier = if (scrollable) {
        Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())
    } else {
        Modifier.weight(1f).clipToBounds()
    }

    Column(bodyModifier) {
        person.phones.forEach { phone ->
            DetailRow(phone.value, phone.kind, tabular = true)
            Hairline()
        }
        person.emails.forEach { email ->
            DetailRow(email.value, email.kind)
            Hairline()
        }
        person.addresses.forEach { address ->
            DetailRow(address.value, address.kind)
            Hairline()
        }
        if (person.note.isNotBlank()) {
            DetailRow(person.note, "Note")
            Hairline()
        }
    }

    Footer {
        Spacer(Modifier.weight(1f))
        ForwardButton("Put back", onClick = onPutBack)
    }
}

/**
 * Step-2 permanent erase confirmation (covers `people-erase`).
 * Plain-English statement of exact loss, Back keeps them, filled red main button at footer left.
 */
@Composable
fun ColumnScope.PeopleEraseContent(
    deletedPeople: List<Person>,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onConfirmErase: () -> Unit,
) {
    Header("Erase", back = "Deleted", onBack = onBack, onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(
        text = PeopleFormatting.formatEraseMessage(deletedPeople),
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label("Back keeps them in Deleted.", size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton(
            text = PeopleFormatting.formatEraseButton(deletedPeople.size),
            onClick = onConfirmErase,
            color = Rams.Red,
            main = true,
        )
    }
}

@Composable
private fun LetterSection(
    letter: String,
    people: List<Person>,
    onOpenPerson: (Person) -> Unit,
) {
    Section(letter)
    people.forEachIndexed { index, person ->
        Row(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clickable { onOpenPerson(person) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(person.name, size = 17.sp)
        }
        if (index < people.lastIndex) {
            Hairline()
        }
    }
}

@Composable
private fun DetailRow(
    value: String,
    kind: String,
    tabular: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 62.dp)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(vertical = 10.dp)
    Column(
        modifier = base,
        verticalArrangement = Arrangement.Center,
    ) {
        Label(value, size = 17.sp, tabular = tabular)
        Label(kind, size = 13.sp, color = Rams.QuietInk)
    }
}

/** Confirmation screen shown before importing contacts from a .vcf file. */
@Composable
fun ColumnScope.VCardImportConfirmContent(
    displayName: String,
    entryCount: Int,
    backTarget: String = "People",
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Header("Import", back = backTarget, onBack = onCancel, onClose = onCancel)
    Spacer(Modifier.height(16.dp))
    Label(
        text = VCardAppleMapper.formatImportConfirmMessage(entryCount, displayName),
        size = 17.sp,
    )
    Spacer(Modifier.height(12.dp))
    Label(
        text = "Imported people are added to this phone. Existing people are not changed.",
        size = 15.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Cancel", onClick = onCancel, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Import", onClick = onConfirm)
    }
}

/** Live progress screen for Open-with vCard import (cancellable or dismissible to background). */
@Composable
fun ColumnScope.VCardTransferProgressContent(
    title: String,
    displayName: String,
    detail: String,
    onCancel: () -> Unit,
    onContinueInBackground: () -> Unit,
) {
    Header(title, onClose = onContinueInBackground)
    Spacer(Modifier.height(16.dp))
    Label(text = displayName, size = 17.sp)
    Spacer(Modifier.height(8.dp))
    Label(text = detail, size = 15.sp, color = Rams.QuietInk)
    Spacer(Modifier.height(12.dp))
    Label(
        text = "You can close this window; progress stays in your notifications.",
        size = 14.sp,
        color = Rams.QuietInk,
    )
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Cancel", onClick = onCancel, color = Rams.Red)
        Spacer(Modifier.weight(1f))
        HairlineButton("Close", onClick = onContinueInBackground, color = Rams.QuietInk)
    }
}

/** Completion screen for Open-with vCard import. */
@Composable
fun ColumnScope.VCardImportResultContent(
    message: String,
    onClose: () -> Unit,
    onOpenPeople: () -> Unit,
) {
    Header("Import", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(text = message, size = 17.sp)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Close", onClick = onClose, color = Rams.QuietInk)
        Spacer(Modifier.weight(1f))
        ForwardButton("Open People", onClick = onOpenPeople)
    }
}

/** Loading screen while scanning a .vcf file to count its contacts. */
@Composable
fun ColumnScope.VCardImportLoadingContent(
    onClose: () -> Unit,
) {
    Header("Import", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(text = "Reading contact file…", size = 17.sp, color = Rams.QuietInk)
    Spacer(Modifier.weight(1f))
}

/** Error or missing-permission screen for vCard import. */
@Composable
fun ColumnScope.VCardImportErrorContent(
    message: String,
    primaryAction: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    Header("Import", onClose = onClose)
    Spacer(Modifier.height(16.dp))
    Label(text = message, size = 17.sp)
    Spacer(Modifier.weight(1f))
    Footer {
        HairlineButton("Close", onClick = onClose, color = Rams.QuietInk)
        if (primaryAction != null && onPrimaryAction != null) {
            Spacer(Modifier.weight(1f))
            ForwardButton(primaryAction, onClick = onPrimaryAction)
        }
    }
}
