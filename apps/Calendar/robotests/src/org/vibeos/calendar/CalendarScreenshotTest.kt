/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.calendar

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Verifies all 8 RamsCalendar storybook screens against `StorybookScreens` at OnePlus 15R (`macan`)
 * 1272 x 2800 px @ 480 dpi resolution, plus soft-Deleted and 2-step Erase states.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CalendarScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")
    // Sunday 13 December 2026, 20:10 UTC (matches Calendar.kt mockups)
    private val today = LocalDate.of(2026, 12, 13)
    private val nowMillis = millis(2026, 12, 13, 20, 10)
    private val december2026 = YearMonth.of(2026, 12)

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val designReview = CalendarEvent(
        id = 1L,
        title = "Design review",
        location = "Studio, Brick Lane 91, London E1 6QL",
        description = "Bring the printed icon sheet.",
        attendees = listOf("Anna Weber", "Marta Ruiz"),
        startMillis = millis(2026, 12, 14, 9, 30),
        endMillis = millis(2026, 12, 14, 11, 0),
        allDay = false,
        rrule = null,
        alertMinutes = 15,
    )

    @Test
    fun calendarMonthMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-month",
            expectedContent = StorybookScreens.getValue("calendar-month"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarMonthContent(
                        yearMonth = december2026,
                        today = today,
                        eventDays = setOf(2, 9, 13, 14, 17, 22, 31),
                        monthEventCount = 10,
                        nextEvent = designReview,
                        deletedCount = 0,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun calendarDayMatchesStorybookGolden() {
        val (bdayStart, bdayEnd) = CalendarMath.allDayUtcBounds(today)
        val events = listOf(
            CalendarEvent(
                id = 10L,
                title = "Mum's birthday",
                startMillis = bdayStart,
                endMillis = bdayEnd,
                allDay = true,
            ),
            CalendarEvent(
                id = 11L,
                title = "Swim",
                location = "London Fields Lido",
                startMillis = millis(2026, 12, 13, 11, 0),
                endMillis = millis(2026, 12, 13, 12, 0),
            ),
            CalendarEvent(
                id = 12L,
                title = "Dinner at Mum's",
                location = "Mare Street 12",
                startMillis = millis(2026, 12, 13, 19, 0),
                endMillis = millis(2026, 12, 13, 21, 0),
            ),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-day",
            expectedContent = StorybookScreens.getValue("calendar-day"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarDayContent(
                        date = today,
                        events = events,
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun calendarDayEmptyMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-day-empty",
            expectedContent = StorybookScreens.getValue("calendar-day-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarDayContent(
                        date = LocalDate.of(2026, 12, 15),
                        events = emptyList(),
                        nowMillis = nowMillis,
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun calendarEventMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-event",
            expectedContent = StorybookScreens.getValue("calendar-event"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarEventContent(
                        event = designReview,
                        backLabel = "Mon 14 Dec",
                        zone = zone,
                    )
                }
            },
        )
    }

    @Test
    fun calendarNewMatchesStorybookGolden() {
        val draft = EventDraft(
            title = "Haircut",
            place = "",
            day = LocalDate.of(2026, 12, 18),
            allDay = false,
            startHour = 10,
            startMinute = 0,
            endHour = 10,
            endMinute = 45,
            repeat = RepeatRule.Once,
            alert = AlertOption.OneHour,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-new",
            expectedContent = StorybookScreens.getValue("calendar-new"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarEditorContent(
                        draft = draft,
                        backLabel = "Mon 14 Dec",
                    )
                }
            },
        )
    }

    @Test
    fun calendarNewEmptyMatchesStorybookGolden() {
        val draft = EventDraft(
            title = "",
            place = "",
            day = LocalDate.of(2026, 12, 14),
            allDay = false,
            startHour = 9,
            startMinute = 0,
            endHour = 10,
            endMinute = 0,
            repeat = RepeatRule.Once,
            alert = AlertOption.None,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-new-empty",
            expectedContent = StorybookScreens.getValue("calendar-new-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarEditorContent(
                        draft = draft,
                        backLabel = "Mon 14 Dec",
                    )
                }
            },
        )
    }

    @Test
    fun calendarStartsMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-starts",
            expectedContent = StorybookScreens.getValue("calendar-starts"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarTimePickerContent(
                        isEnd = false,
                        title = "Haircut",
                        day = LocalDate.of(2026, 12, 18),
                        buffer = TimeInputBuffer.fromTime(10, 0),
                        backLabel = "New event",
                    )
                }
            },
        )
    }

    @Test
    fun calendarPickDayMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "calendar-pick-day",
            expectedContent = StorybookScreens.getValue("calendar-pick-day"),
            actualContent = {
                MockScreen(status = "20:10") {
                    CalendarPickDayContent(
                        title = "Haircut",
                        yearMonth = december2026,
                        today = today,
                        chosenDate = LocalDate.of(2026, 12, 18),
                        eventDays = setOf(2, 9, 13, 14, 17, 22, 31),
                        backLabel = "New event",
                    )
                }
            },
        )
    }

    @Test
    fun deletedAndEraseStatesRenderAtMacanResolution() {
        val deleted = listOf(designReview.copy(id = 99L, deletedAtMillis = nowMillis))

        val listBmp = screenshotRule.captureScreen("calendar-deleted") {
            MockScreen(status = "20:10") {
                CalendarDeletedListContent(deletedEvents = deleted, zone = zone)
            }
        }
        assertEquals(1272, listBmp.width)
        assertEquals(2800, listBmp.height)

        val detailBmp = screenshotRule.captureScreen("calendar-deleted-event") {
            MockScreen(status = "20:10") {
                CalendarDeletedDetailContent(event = deleted.first(), zone = zone)
            }
        }
        assertEquals(1272, detailBmp.width)
        assertEquals(2800, detailBmp.height)

        val eraseBmp = screenshotRule.captureScreen("calendar-erase") {
            MockScreen(status = "20:10") {
                CalendarEraseContent(deletedCount = 3)
            }
        }
        assertEquals(1272, eraseBmp.width)
        assertEquals(2800, eraseBmp.height)
    }
}
