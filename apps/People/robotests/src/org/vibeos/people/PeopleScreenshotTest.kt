/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (1272 x 2800 px @ 480 dpi) golden screenshot tests verifying all
 * 10 production RamsPeople screens against the authoritative Kotlin storybook in RamsStorybookCatalog.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PeopleScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("Europe/London")
    private val now2011 = ZonedDateTime.of(2026, 12, 13, 20, 11, 0, 0, zone).toInstant().toEpochMilli()
    private val now2015 = ZonedDateTime.of(2026, 12, 13, 20, 15, 0, 0, zone).toInstant().toEpochMilli()

    private val anna = Person(
        id = 1,
        rawContactId = 101,
        name = "Anna Weber",
        phones = listOf(LabeledValue(id = 11, value = "+44 7700 900 412", kind = "Mobile", isPrimary = true)),
        emails = listOf(LabeledValue(id = 12, value = "anna@weberstudio.co.uk", kind = "Work")),
        addresses = listOf(LabeledValue(id = 13, value = "14 Fournier Street, E1 6QL", kind = "Home")),
        note = "Prefers messages before 10:00.",
    )

    private val jonas = Person(
        id = 2,
        rawContactId = 102,
        name = "Jonas Berg",
        phones = listOf(
            LabeledValue(id = 21, value = "+44 7700 900 518", kind = "Mobile", isPrimary = true),
            LabeledValue(id = 22, value = "+44 20 7946 0874", kind = "Work", isPrimary = false),
        ),
        emails = listOf(LabeledValue(id = 23, value = "jonas.berg@mail.com", kind = "Home")),
    )

    private val deletedSample = listOf(
        anna.copy(
            id = 1,
            deletedAtMillis = ZonedDateTime.of(2026, 12, 13, 20, 14, 0, 0, zone).toInstant().toEpochMilli(),
        ),
        Person(
            id = 2,
            name = "Plumber",
            deletedAtMillis = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, zone).toInstant().toEpochMilli(),
        ),
        Person(
            id = 3,
            name = "Hotel Adler",
            deletedAtMillis = ZonedDateTime.of(2026, 12, 2, 10, 0, 0, 0, zone).toInstant().toEpochMilli(),
        ),
    )

    @Test
    fun peopleListMatchesStorybook() {
        val groups = listOf(
            LetterGroup("A", listOf(Person(1, name = "Ahmed Khan"), Person(2, name = "Anna Weber"))),
            LetterGroup("B", listOf(Person(3, name = "Ben Okafor"))),
            LetterGroup("D", listOf(Person(4, name = "Dentist"))),
            LetterGroup("J", listOf(Person(5, name = "Jonas Berg"), Person(6, name = "Julia Novak"))),
            LetterGroup("M", listOf(Person(7, name = "Marta Ruiz"), Person(8, name = "Mum"))),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-list",
            expectedContent = StorybookScreens.getValue("people-list"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PeopleListContent(
                        groups = groups,
                        totalPeopleCount = 84,
                        deletedCount = 0,
                        searchQuery = "",
                        onSearchChange = {},
                        onOpenPerson = {},
                        onNewPerson = {},
                        onOpenDeleted = {},
                        onClose = {},
                        scrollable = false,
                        onImportFromFile = {},
                    )
                }
            },
        )
    }

    @Test
    fun peopleListEndMatchesStorybook() {
        val groups = listOf(
            LetterGroup("S", listOf(Person(1, name = "Sofia Lind"), Person(2, name = "Studio"))),
            LetterGroup("T", listOf(Person(3, name = "Tomás Ortega"))),
            LetterGroup("W", listOf(Person(4, name = "Wei Chen"))),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-list-end",
            expectedContent = StorybookScreens.getValue("people-list-end"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PeopleListContent(
                        groups = groups,
                        totalPeopleCount = 84,
                        deletedCount = 3,
                        searchQuery = "",
                        onSearchChange = {},
                        onOpenPerson = {},
                        onNewPerson = {},
                        onOpenDeleted = {},
                        onClose = {},
                        showSearch = false,
                        scrollable = false,
                        onImportFromFile = {},
                        onExportToFile = {},
                    )
                }
            },
        )
    }

    @Test
    fun peopleEmptyMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-empty",
            expectedContent = StorybookScreens.getValue("people-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PeopleListContent(
                        groups = emptyList(),
                        totalPeopleCount = 0,
                        deletedCount = 0,
                        searchQuery = "",
                        onSearchChange = {},
                        onOpenPerson = {},
                        onNewPerson = {},
                        onOpenDeleted = {},
                        onClose = {},
                        scrollable = false,
                        onImportFromFile = {},
                    )
                }
            },
        )
    }

    @Test
    fun peoplePersonMatchesStorybook() {
        val summary = PersonActivitySummary(
            lastCallMillis = ZonedDateTime.of(2026, 12, 13, 20, 2, 0, 0, zone).toInstant().toEpochMilli(),
            lastCallMissed = true,
            lastMessageMillis = ZonedDateTime.of(2026, 12, 13, 9, 12, 0, 0, zone).toInstant().toEpochMilli(),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-person",
            expectedContent = StorybookScreens.getValue("people-person"),
            actualContent = {
                MockScreen(status = "20:11") {
                    PersonDetailContent(
                        person = anna,
                        activitySummary = summary,
                        nowMillis = now2011,
                        zone = zone,
                        onBack = {},
                        onClose = {},
                        onChoosePhone = {},
                        onOpenPhone = {},
                        onOpenMessages = {},
                        onEdit = {},
                        onDelete = {},
                        onCall = {},
                        onShare = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peoplePersonNumbersMatchesStorybook() {
        val summary = PersonActivitySummary(
            lastCallMillis = ZonedDateTime.of(2026, 12, 13, 19, 40, 0, 0, zone).toInstant().toEpochMilli(),
            lastCallMissed = false,
            lastMessageMillis = ZonedDateTime.of(2026, 12, 12, 18, 40, 0, 0, zone).toInstant().toEpochMilli(),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-person-numbers",
            expectedContent = StorybookScreens.getValue("people-person-numbers"),
            actualContent = {
                MockScreen(status = "20:11") {
                    PersonDetailContent(
                        person = jonas,
                        activitySummary = summary,
                        nowMillis = now2011,
                        zone = zone,
                        onBack = {},
                        onClose = {},
                        onChoosePhone = {},
                        onOpenPhone = {},
                        onOpenMessages = {},
                        onEdit = {},
                        onDelete = {},
                        onCall = {},
                        onShare = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peopleEditMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-edit",
            expectedContent = StorybookScreens.getValue("people-edit"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PersonFormContent(
                        draft = PersonDraft.fromPerson(anna),
                        isEdit = true,
                        onDraftChange = {},
                        onBack = {},
                        onSave = {},
                        backNoteOverride = "Back leaves Anna Weber as she was.",
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peopleNewMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-new",
            expectedContent = StorybookScreens.getValue("people-new"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PersonFormContent(
                        draft = PersonDraft.empty(),
                        isEdit = false,
                        onDraftChange = {},
                        onBack = {},
                        onSave = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peopleDeletedMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-deleted",
            expectedContent = StorybookScreens.getValue("people-deleted"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PeopleDeletedContent(
                        deletedPeople = deletedSample,
                        nowMillis = now2015,
                        zone = zone,
                        onBack = {},
                        onClose = {},
                        onOpenDeletedPerson = {},
                        onOpenErase = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peopleDeletedPersonMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-deleted-person",
            expectedContent = StorybookScreens.getValue("people-deleted-person"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PeopleDeletedPersonContent(
                        person = deletedSample.first(),
                        nowMillis = now2015,
                        zone = zone,
                        onBack = {},
                        onClose = {},
                        onPutBack = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun peopleEraseMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "people-erase",
            expectedContent = StorybookScreens.getValue("people-erase"),
            actualContent = {
                MockScreen(status = "20:15") {
                    PeopleEraseContent(
                        deletedPeople = deletedSample,
                        onBack = {},
                        onClose = {},
                        onConfirmErase = {},
                    )
                }
            },
        )
    }
}
