/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import androidx.compose.runtime.Composable
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (1272 x 2800 px @ 480 dpi) VibeOS v5 screenshot tests capturing all
 * 6 People mockups (`Mom`, `MomDetails`, `PhoneContacts`, `PhoneContactDetails`,
 * `PhoneEditContact`, `PhoneNewContact`) through production `RamsPeopleLib` composables for
 * offline pixelmatch scoring, plus render checks for all 8 native non-mockup v5 screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PeopleScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("Europe/London")
    private val now2015 = ZonedDateTime.of(2026, 12, 13, 20, 15, 0, 0, zone).toInstant().toEpochMilli()

    private val momPerson = Person(
        id = 1L,
        rawContactId = 101L,
        name = "Mom",
        firstName = "Mom",
        birthday = "March 14",
        starred = true,
        phones = listOf(LabeledValue(id = 11L, value = "+1 555 0142", kind = "Mobile", isPrimary = true)),
        emails = listOf(LabeledValue(id = 12L, value = "mom@example.com", kind = "Home")),
        addresses = listOf(LabeledValue(id = 13L, value = "12 Elm Street", kind = "Home")),
    )

    private val momTimeline = listOf(
        PersonTimelineEntry(TimelineEntryKind.Day, "Monday"),
        PersonTimelineEntry(TimelineEntryKind.IncomingMessage, "Happy Monday! Call me when you have a minute.", "8:30 AM"),
        PersonTimelineEntry(TimelineEntryKind.Call, "Call \u00B7 18 min", "12:10 PM"),
        PersonTimelineEntry(TimelineEntryKind.OutgoingMessage, "Great talking. I\u2019ll check the train times for Sunday.", "12:31 PM"),
        PersonTimelineEntry(TimelineEntryKind.Day, "Yesterday"),
        PersonTimelineEntry(TimelineEntryKind.Call, "Missed call", "5:45 PM"),
        PersonTimelineEntry(TimelineEntryKind.Call, "Call \u00B7 12 min", "6:40 PM"),
        PersonTimelineEntry(TimelineEntryKind.IncomingMessage, "Did you get home okay?", "9:15 PM"),
        PersonTimelineEntry(TimelineEntryKind.OutgoingMessage, "Yes, just walked in. Thanks for dinner!", "9:18 PM"),
        PersonTimelineEntry(TimelineEntryKind.Day, "Today"),
        PersonTimelineEntry(TimelineEntryKind.Call, "Call \u00B7 4 min", "8:10 AM"),
        PersonTimelineEntry(TimelineEntryKind.IncomingMessage, "Are you still coming Sunday?", "8:55 AM"),
        PersonTimelineEntry(TimelineEntryKind.IncomingMessage, "Bring the blue dish if you can", "9:02 AM", isNew = true),
    )

    private val mockupContacts: List<LetterGroup> = PeopleFormatting.groupAlphabetically(
        listOf(
            "Alex", "Ben", "Jonas", "Leo", "Maya", "Mom",
            "Nina", "Omar", "Priya", "Rosa", "Sam", "Tom",
        ).mapIndexed { idx, name ->
            Person(
                id = idx + 1L,
                name = name,
                phones = listOf(LabeledValue(value = "+1 555 01${10 + idx}", kind = "Mobile", isPrimary = true)),
            )
        },
    )

    private val v5Screens: List<Pair<String, @Composable () -> Unit>> = listOf(
        "Mom" to {
            VibeTheme {
                MomScreen(
                    personName = "Mom",
                    entries = momTimeline,
                    onBack = {},
                    onOpenDetails = {},
                    onSendMessage = {},
                    onCall = {},
                    appendLocalOnSend = true,
                )
            }
        },
        "MomDetails" to {
            VibeTheme {
                MomDetailsScreen(
                    person = momPerson,
                    onBack = {},
                )
            }
        },
        "PhoneContacts" to {
            VibeTheme {
                PhoneContactsScreen(
                    groups = mockupContacts,
                    totalPeopleCount = 12,
                    deletedCount = 0,
                    searchQuery = "",
                    onSearchChange = {},
                    onOpenPerson = {},
                    onNewPerson = {},
                    onOpenDeleted = {},
                    onClose = {},
                    showPhoneChrome = true,
                )
            }
        },
        "PhoneContactDetails" to {
            VibeTheme {
                PhoneContactDetailsScreen(
                    person = momPerson,
                    onBack = {},
                    onToggleFavorite = {},
                    onEdit = {},
                    onMoreOptions = {},
                    onCall = {},
                    onText = {},
                    onVideo = {},
                    onEmail = {},
                    onDirections = {},
                )
            }
        },
        "PhoneEditContact" to {
            VibeTheme {
                PhoneEditContactScreen(
                    draft = PersonDraft.fromPerson(momPerson),
                    onCancel = {},
                    onSave = {},
                )
            }
        },
        "PhoneNewContact" to {
            VibeTheme {
                PhoneNewContactScreen(
                    draft = PersonDraft.empty(),
                    onCancel = {},
                    onSave = {},
                )
            }
        },
    )

    @Test
    fun captureV5MockupScreens() {
        val filter = RamsScreenshotRule.requestedV5Screens()
        val targets = if (filter != null) {
            v5Screens.filter { it.first in filter }
        } else {
            v5Screens
        }
        val outDir = RamsScreenshotRule.resolveV5CaptureDir()
        var captured = 0
        for ((name, content) in targets) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = outDir, content = content)
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
            captured++
        }
        assertEquals(targets.size, captured)
    }

    @Test
    fun nativeNonMockupV5ScreensRenderCleanly() {
        // Only run when not filtered to specific pixelmatch mockup names.
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val deletedSample = listOf(
            momPerson.copy(
                id = 1L,
                name = "Anna Weber",
                deletedAtMillis = ZonedDateTime.of(2026, 12, 13, 20, 14, 0, 0, zone).toInstant().toEpochMilli(),
            ),
            Person(
                id = 2L,
                name = "Plumber",
                deletedAtMillis = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, zone).toInstant().toEpochMilli(),
            ),
        )

        val nativeScreens: List<Pair<String, @Composable () -> Unit>> = listOf(
            "PeopleDeleted" to {
                VibeTheme {
                    PeopleDeletedScreen(
                        deletedPeople = deletedSample,
                        nowMillis = now2015,
                        zone = zone,
                        onBack = {},
                        onOpenDeletedPerson = {},
                        onOpenErase = {},
                    )
                }
            },
            "PeopleDeletedPerson" to {
                VibeTheme {
                    PeopleDeletedPersonScreen(
                        person = deletedSample.first(),
                        nowMillis = now2015,
                        zone = zone,
                        onBack = {},
                        onPutBack = {},
                    )
                }
            },
            "PeopleErase" to {
                VibeTheme {
                    PeopleEraseScreen(
                        deletedPeople = deletedSample,
                        onBack = {},
                        onConfirmErase = {},
                    )
                }
            },
            "VCardImportConfirm" to {
                VibeTheme {
                    VCardImportConfirmContent(
                        displayName = "contacts.vcf",
                        entryCount = 12,
                        onCancel = {},
                        onConfirm = {},
                    )
                }
            },
            "VCardTransferProgress" to {
                VibeTheme {
                    VCardTransferProgressContent(
                        title = "Importing",
                        displayName = "contacts.vcf",
                        detail = "Importing 4 of 12",
                        onCancel = {},
                        onContinueInBackground = {},
                    )
                }
            },
            "VCardImportResult" to {
                VibeTheme {
                    VCardImportResultContent(
                        message = "Imported 12 contacts.",
                        onClose = {},
                        onOpenPeople = {},
                    )
                }
            },
            "VCardImportLoading" to {
                VibeTheme {
                    VCardImportLoadingContent(onClose = {})
                }
            },
            "VCardImportError" to {
                VibeTheme {
                    VCardImportErrorContent(
                        message = "Could not read this file.",
                        primaryAction = "Allow",
                        onPrimaryAction = {},
                        onClose = {},
                    )
                }
            },
        )

        val nativeOutDir = File(RamsScreenshotRule.resolveV5CaptureDir(), "native")
        for ((name, content) in nativeScreens) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            val bmp = screenshotRule.captureV5Screen(name = name, outputDir = nativeOutDir, content = content)
            assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, bmp.width)
            assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }
}
