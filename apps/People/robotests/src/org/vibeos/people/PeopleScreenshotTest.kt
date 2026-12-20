/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.screenshot.RamsScreenshotRule
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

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

    @Test
    fun peopleSearchBarStaysPinnedAndUndimmedOnScroll() {
        if (RamsScreenshotRule.requestedV5Screens() != null) return

        val manyPeople = (1..16).map { i ->
            Person(
                id = 200L + i,
                rawContactId = 300L + i,
                name = "Anna Person $i",
                phones = listOf(LabeledValue(id = 400L + i, value = "+1 555 01${i.toString().padStart(2, '0')}", kind = "Mobile", isPrimary = true)),
            )
        }
        val groups = PeopleFormatting.groupAlphabetically(manyPeople)
        screenshotRule.composeRule.mainClock.autoAdvance = false

        val bmpTop = screenshotRule.captureScreen(name = null) {
            VibeTheme {
                PhoneContactsScreen(
                    groups = groups,
                    totalPeopleCount = manyPeople.size,
                    deletedCount = 0,
                    searchQuery = "Anna",
                    onSearchChange = {},
                    onOpenPerson = {},
                    onNewPerson = {},
                    onOpenDeleted = {},
                    onClose = {},
                    scrollState = ScrollState(initial = 0),
                )
            }
        }
        val fieldBefore = screenshotRule.composeRule
            .onNodeWithContentDescription("Search people")
            .fetchSemanticsNode().boundsInRoot
        val firstPersonBefore = screenshotRule.composeRule
            .onNodeWithText("Anna Person 1")
            .fetchSemanticsNode().boundsInRoot
        try {
            // Outer 48 dp pill sits at headerHeight = 104 dp = 312 px .. 456 px (at 3x DPR).
            val topSum = brightestRgbSum(bmpTop, 636, 312, 320)
            val botSum = brightestRgbSum(bmpTop, 636, 448, 456)
            assertTrue("People search pill top outline dimmed ($topSum)", topSum >= 690)
            assertTrue("People search pill top ($topSum) vs bottom ($botSum) mismatch", abs(topSum - botSum) <= 12)
        } finally {
            bmpTop.recycle()
        }

        val bmpScrolled = screenshotRule.captureScreen(name = "PeopleSearchScrolled") {
            VibeTheme {
                PhoneContactsScreen(
                    groups = groups,
                    totalPeopleCount = manyPeople.size,
                    deletedCount = 0,
                    searchQuery = "Anna",
                    onSearchChange = {},
                    onOpenPerson = {},
                    onNewPerson = {},
                    onOpenDeleted = {},
                    onClose = {},
                    scrollState = ScrollState(initial = 480),
                )
            }
        }
        try {
            val fieldAfter = screenshotRule.composeRule
                .onNodeWithContentDescription("Search people")
                .fetchSemanticsNode().boundsInRoot
            val firstPersonAfter = screenshotRule.composeRule
                .onNodeWithText("Anna Person 1")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(fieldBefore.top, fieldAfter.top, 0.5f)
            assertEquals(fieldBefore.bottom, fieldAfter.bottom, 0.5f)
            assertTrue("People list must scroll upward under search pill", firstPersonAfter.top < firstPersonBefore.top - 400f)
            assertEquals(
                "Pinned People search pill interior must be opaque black",
                Color.BLACK,
                bmpScrolled.getPixel(920, 384),
            )
        } finally {
            bmpScrolled.recycle()
        }
    }

    private fun brightestRgbSum(bmp: Bitmap, x: Int, y0: Int, y1: Int): Int =
        (y0 until y1).maxOf { y ->
            val px = bmp.getPixel(x, y)
            Color.red(px) + Color.green(px) + Color.blue(px)
        }
}
