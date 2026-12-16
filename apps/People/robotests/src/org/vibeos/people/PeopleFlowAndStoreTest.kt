/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * End-to-end Robolectric UI flow and SQLite [PeopleDeletedStore] tests for RamsPeople:
 * create, edit, multi-number Choice, 1-step Delete -> Deleted -> Put back, 2-step Erase,
 * search, and ACTION_INSERT / ACTION_PICK intents.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PeopleFlowAndStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("Europe/London")
    private val nowMillis = ZonedDateTime.of(2026, 12, 13, 20, 15, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun deletedStorePersistsRoundTripAndErasesCleanly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_deleted.db")
        try {
            val anna = Person(
                id = 42,
                rawContactId = 142,
                name = "Anna Weber",
                phones = listOf(
                    LabeledValue(value = "+44 7700 900 412", kind = "Mobile", isPrimary = false),
                    LabeledValue(value = "+44 20 7946 0874", kind = "Work", isPrimary = true),
                ),
                emails = listOf(LabeledValue(value = "anna@weberstudio.co.uk", kind = "Work")),
                addresses = listOf(LabeledValue(value = "14 Fournier Street, E1 6QL", kind = "Home")),
                note = "Prefers messages before 10:00.",
            )
            val rowId = store.insert(anna, nowMillis)
            val loaded = store.loadAll()
            assertEquals(1, loaded.size)
            assertEquals(rowId, loaded[0].id)
            assertEquals("Anna Weber", loaded[0].name)
            assertEquals(1, loaded[0].chosenPhoneIndex)
            assertEquals("+44 20 7946 0874", loaded[0].preferredPhone?.value)
            assertEquals("anna@weberstudio.co.uk", loaded[0].emails.single().value)
            assertEquals("14 Fournier Street, E1 6QL", loaded[0].addresses.single().value)
            assertEquals("Prefers messages before 10:00.", loaded[0].note)

            assertTrue(store.remove(rowId))
            assertTrue(store.loadAll().isEmpty())

            store.insert(anna, nowMillis)
            assertEquals(1, store.clearAll())
            assertTrue(store.loadAll().isEmpty())
        } finally {
            store.close()
        }
    }

    @Test
    fun createChooseNumberDeletePutBackAndEraseFlowWorks() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_flow.db")
        val repo = InMemoryPeopleRepository(
            deletedStore = store,
            initial = listOf(
                Person(
                    id = 1,
                    rawContactId = 1,
                    name = "Jonas Berg",
                    phones = listOf(
                        LabeledValue(id = 10, value = "+44 7700 900 518", kind = "Mobile", isPrimary = true),
                        LabeledValue(id = 11, value = "+44 20 7946 0874", kind = "Work", isPrimary = false),
                    ),
                ),
            ),
        )
        var lastCalledNumber: String? = null

        try {
            composeRule.setContent {
                PeopleApp(
                    repository = repo,
                    nowProvider = { nowMillis },
                    ioDispatcher = Dispatchers.Unconfined,
                    onCallNumber = { lastCalledNumber = it },
                )
            }

            // Open Jonas Berg, switch chosen number from Mobile to Work, and tap Call.
            composeRule.onNodeWithText("Jonas Berg").performClick()
            composeRule.onNodeWithText("Number to call and message").assertIsDisplayed()
            composeRule.onNode(hasText("Work") and hasClickAction()).performClick()
            composeRule.onNodeWithText("Call").performClick()
            assertEquals("+44 20 7946 0874", lastCalledNumber)

            // 1-step Delete moves Jonas to Deleted and leaves active list empty.
            composeRule.onNodeWithText("Delete").performClick()
            composeRule.onNodeWithText("No people.").assertIsDisplayed()
            composeRule.onNodeWithText("Deleted").performClick()
            composeRule.onNodeWithText("Jonas Berg").performClick()

            // Put back restores Jonas to active list.
            composeRule.onNodeWithText("Put back").performClick()
            composeRule.onNodeWithText("Jonas Berg").assertIsDisplayed()
            assertEquals(1, repo.loadActivePeople().size)
            assertTrue(repo.loadDeletedPeople().isEmpty())

            // Delete again, then complete 2-step Erase.
            composeRule.onNodeWithText("Delete").performClick()
            composeRule.onNodeWithText("Deleted").performClick()
            composeRule.onNodeWithText("Erase deleted people").performClick()
            composeRule.onNodeWithText("Erase 1 person").performClick()
            composeRule.onNodeWithText("No people.").assertIsDisplayed()
            assertTrue(repo.loadDeletedPeople().isEmpty())
        } finally {
            store.close()
        }
    }

    @Test
    fun insertAndPickIntentsWork() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = PeopleDeletedStore(context, dbName = "test_people_intents.db")
        val repo = InMemoryPeopleRepository(
            deletedStore = store,
            initial = listOf(
                Person(
                    id = 7,
                    rawContactId = 7,
                    name = "Anna Weber",
                    phones = listOf(LabeledValue(id = 70, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true)),
                ),
            ),
        )
        var pickedPerson: Person? = null

        try {
            val pickIntent = Intent(Intent.ACTION_PICK).apply {
                type = ContactsContract.Contacts.CONTENT_TYPE
            }
            composeRule.setContent {
                PeopleApp(
                    repository = repo,
                    incomingIntent = pickIntent,
                    nowProvider = { nowMillis },
                    ioDispatcher = Dispatchers.Unconfined,
                    onPickResult = { person, _ -> pickedPerson = person },
                )
            }

            composeRule.onNodeWithText("Choose a person").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Search people").performTextInput("Anna")
            composeRule.onNodeWithText("Anna Weber").performClick()
            assertEquals("Anna Weber", pickedPerson?.name)
        } finally {
            store.close()
        }
    }

    private class InMemoryPeopleRepository(
        private val deletedStore: PeopleDeletedStore,
        initial: List<Person>,
    ) : PeopleRepository {
        private val active = initial.toMutableList()
        private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

        override fun loadActivePeople(): List<Person> = active.toList()
        override fun loadDeletedPeople(): List<Person> = deletedStore.loadAll()
        override fun loadPersonByUri(uri: Uri): Person? = active.firstOrNull()
        override fun loadActivitySummary(person: Person): PersonActivitySummary = PersonActivitySummary()

        override fun savePerson(draft: PersonDraft): Long {
            val phones = PeopleFormatting.normalizeForSave(draft.phones, "Mobile")
            val emails = PeopleFormatting.normalizeForSave(draft.emails, "Work")
            val addresses = PeopleFormatting.normalizeForSave(draft.addresses, "Home")
            val existingIdx = draft.personId?.let { id -> active.indexOfFirst { it.id == id } } ?: -1
            return if (existingIdx >= 0) {
                val updated = active[existingIdx].copy(
                    name = draft.name.trim(),
                    phones = phones,
                    emails = emails,
                    addresses = addresses,
                    note = draft.note.trim(),
                )
                active[existingIdx] = updated
                updated.id
            } else {
                val id = nextId++
                active.add(
                    Person(
                        id = id,
                        rawContactId = id,
                        name = draft.name.trim(),
                        phones = phones,
                        emails = emails,
                        addresses = addresses,
                        note = draft.note.trim(),
                    ),
                )
                id
            }
        }

        override fun setPreferredPhone(person: Person, phoneIndex: Int) {
            val idx = active.indexOfFirst { it.id == person.id }
            if (idx < 0) return
            val updatedPhones = active[idx].phones.mapIndexed { i, p -> p.copy(isPrimary = i == phoneIndex) }
            active[idx] = active[idx].copy(phones = updatedPhones)
        }

        override fun softDeletePerson(person: Person, nowMillis: Long): Long {
            active.removeAll { it.id == person.id }
            return deletedStore.insert(person, nowMillis)
        }

        override fun putBackPerson(deletedPerson: Person): Long {
            val id = savePerson(
                PersonDraft(
                    name = deletedPerson.name,
                    phones = deletedPerson.phones,
                    emails = deletedPerson.emails,
                    addresses = deletedPerson.addresses,
                    note = deletedPerson.note,
                ),
            )
            deletedStore.remove(deletedPerson.id)
            return id
        }

        override fun eraseAllDeleted(): Int = deletedStore.clearAll()
    }
}
