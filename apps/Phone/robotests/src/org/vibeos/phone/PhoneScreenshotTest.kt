/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.phone.incall.ActiveCallPhase
import org.vibeos.phone.incall.ActiveCallUiState
import org.vibeos.phone.incall.AudioOutputRoute
import org.vibeos.phone.incall.InCallFormatting
import org.vibeos.phone.incall.PhoneCallContent
import org.vibeos.phone.incall.PhoneCallKeypadContent
import org.vibeos.phone.incall.PhoneIncomingContent
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.RowLine
import org.vibeos.rams.design.Section
import org.vibeos.rams.design.TimeRow
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Robolectric Native Graphics (1272 x 2800 px @ 480 dpi) golden screenshot tests verifying all
 * 10 production RamsPhone screens (5 P4.6 + 5 P4.7) against the authoritative Kotlin storybook
 * in RamsStorybookCatalog:
 * - P4.6: `phone-recent`, `phone-empty`, `phone-caller`, `phone-dial-empty`, `phone-dial`
 * - P4.7: `phone-incoming`, `phone-incoming-unknown`, `phone-call`, `phone-call-keypad`,
 *   `phone-call-elsewhere`
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class PhoneScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("Europe/London")
    private val now2010 = ZonedDateTime.of(2026, 12, 13, 20, 10, 0, 0, zone).toInstant().toEpochMilli()
    private val now2011 = ZonedDateTime.of(2026, 12, 13, 20, 11, 0, 0, zone).toInstant().toEpochMilli()

    private fun ms(day: Int, hour: Int, min: Int): Long =
        ZonedDateTime.of(2026, 12, day, hour, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun phoneRecentMatchesStorybook() {
        val sampleCalls = listOf(
            CallEntry(
                id = 1,
                number = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                contactLabel = "Mobile",
                kind = CallKind.MISSED,
                timestampMillis = ms(13, 20, 2),
                isRead = false,
            ),
            CallEntry(
                id = 2,
                number = "+44 7700 900 518",
                formattedNumber = "+44 7700 900 518",
                contactName = "Jonas Berg",
                kind = CallKind.OUTGOING,
                timestampMillis = ms(13, 19, 40),
                durationSeconds = 12 * 60,
            ),
            CallEntry(
                id = 3,
                number = "+44 20 7946 0321",
                formattedNumber = "+44 20 7946 0321",
                contactName = null,
                kind = CallKind.INCOMING,
                timestampMillis = ms(13, 17, 15),
                durationSeconds = 60,
            ),
            CallEntry(
                id = 4,
                number = "+44 20 7946 0100",
                formattedNumber = "+44 20 7946 0100",
                contactName = "Studio",
                kind = CallKind.OUTGOING,
                timestampMillis = ms(13, 9, 5),
                durationSeconds = 0,
            ),
            CallEntry(
                id = 5,
                number = "+44 7700 900 200",
                formattedNumber = "+44 7700 900 200",
                contactName = "Mum",
                kind = CallKind.INCOMING,
                timestampMillis = ms(12, 18, 22),
                durationSeconds = 26 * 60,
            ),
            CallEntry(
                id = 6,
                number = "+44 7700 900 300",
                formattedNumber = "+44 7700 900 300",
                contactName = "Marta Ruiz",
                kind = CallKind.MISSED,
                timestampMillis = ms(10, 15, 0),
                isRead = true,
            ),
            CallEntry(
                id = 7,
                number = "+44 20 7946 0400",
                formattedNumber = "+44 20 7946 0400",
                contactName = "Dentist",
                kind = CallKind.OUTGOING,
                timestampMillis = ms(9, 10, 30),
                durationSeconds = 3 * 60,
            ),
        )

        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-recent",
            expectedContent = StorybookScreens.getValue("phone-recent"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhoneRecentContent(
                        calls = sampleCalls,
                        deletedCallCount = 0,
                        nowMillis = now2010,
                        zone = zone,
                        onOpenCaller = {},
                        onOpenDial = {},
                        onOpenDeleted = {},
                        onClose = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun phoneEmptyMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-empty",
            expectedContent = StorybookScreens.getValue("phone-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    PhoneRecentContent(
                        calls = emptyList(),
                        deletedCallCount = 0,
                        nowMillis = now2010,
                        zone = zone,
                        onOpenCaller = {},
                        onOpenDial = {},
                        onOpenDeleted = {},
                        onClose = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun phoneCallerMatchesStorybook() {
        val annaCalls = listOf(
            CallEntry(1, "+44 7700 900 412", "+44 7700 900 412", contactName = "Anna Weber", contactLabel = "Mobile", kind = CallKind.MISSED, timestampMillis = ms(13, 20, 2)),
            CallEntry(2, "+44 7700 900 412", "+44 7700 900 412", contactName = "Anna Weber", contactLabel = "Mobile", kind = CallKind.INCOMING, timestampMillis = ms(13, 9, 10), durationSeconds = 2 * 60),
            CallEntry(3, "+44 7700 900 412", "+44 7700 900 412", contactName = "Anna Weber", contactLabel = "Mobile", kind = CallKind.OUTGOING, timestampMillis = ms(8, 14, 0), durationSeconds = 14 * 60),
            CallEntry(4, "+44 7700 900 412", "+44 7700 900 412", contactName = "Anna Weber", contactLabel = "Mobile", kind = CallKind.OUTGOING, timestampMillis = ms(7, 11, 0), durationSeconds = 0),
        )
        val caller = CallerProfile(
            callerKey = "contact:anna",
            number = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            presentation = NumberPresentation.ALLOWED,
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            contactLookupUri = "content://contacts/lookup/anna",
            inPeopleSubtitle = "Numbers, addresses and a note",
            calls = annaCalls,
        )

        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-caller",
            expectedContent = StorybookScreens.getValue("phone-caller"),
            actualContent = {
                MockScreen(status = "20:11") {
                    PhoneCallerContent(
                        caller = caller,
                        nowMillis = now2011,
                        zone = zone,
                        onBack = {},
                        onClose = {},
                        onOpenInPeople = {},
                        onAddToPeople = {},
                        onDeleteCalls = {},
                        onCall = {},
                        scrollable = false,
                    )
                }
            },
        )
    }

    @Test
    fun phoneDialEmptyMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-dial-empty",
            expectedContent = StorybookScreens.getValue("phone-dial-empty"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PhoneDialContent(
                        displayNumber = "",
                        lookupState = DialLookupState.Empty,
                        onDigit = {},
                        onErase = {},
                        onCall = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun phoneDialMatchesStorybook() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-dial",
            expectedContent = StorybookScreens.getValue("phone-dial"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PhoneDialContent(
                        displayNumber = "07700 900412",
                        lookupState = DialLookupState.Matched(PhoneLookupMatch("Anna Weber", "Mobile")),
                        onDigit = {},
                        onErase = {},
                        onCall = {},
                        onBack = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun unknownCallerAndUnmatchedDialRenderAtMacanResolution() {
        val unknownCaller = CallerProfile(
            callerKey = "num:+442079460321",
            number = "+44 20 7946 0321",
            formattedNumber = "+44 20 7946 0321",
            presentation = NumberPresentation.ALLOWED,
            contactName = null,
            contactLabel = null,
            contactLookupUri = null,
            inPeopleSubtitle = "",
            calls = listOf(
                CallEntry(
                    id = 3,
                    number = "+44 20 7946 0321",
                    formattedNumber = "+44 20 7946 0321",
                    kind = CallKind.INCOMING,
                    timestampMillis = ms(13, 17, 15),
                    durationSeconds = 60,
                ),
            ),
        )
        val unknownShot = screenshotRule.captureScreen("phone-caller-unknown") {
            MockScreen(status = "20:11") {
                PhoneCallerContent(
                    caller = unknownCaller,
                    nowMillis = now2011,
                    zone = zone,
                    onBack = {},
                    onClose = {},
                    onOpenInPeople = {},
                    onAddToPeople = {},
                    onDeleteCalls = {},
                    onCall = {},
                    scrollable = false,
                )
            }
        }
        assertEquals(1272, unknownShot.width)
        assertEquals(2800, unknownShot.height)

        val dialUnknownShot = screenshotRule.captureScreen("phone-dial-unknown") {
            MockScreen(status = "20:12") {
                PhoneDialContent(
                    displayNumber = "02079460321",
                    lookupState = DialLookupState.NotInPeople,
                    onDigit = {},
                    onErase = {},
                    onCall = {},
                    onBack = {},
                    onClose = {},
                )
            }
        }
        assertEquals(1272, dialUnknownShot.width)
        assertEquals(2800, dialUnknownShot.height)
    }

    @Test
    fun phoneIncomingMatchesStorybook() {
        val incoming = ActiveCallUiState(
            callId = "in-1",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-incoming",
            expectedContent = StorybookScreens.getValue("phone-incoming"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PhoneIncomingContent(
                        call = incoming,
                        onSilence = {},
                        onDecline = {},
                        onAnswer = {},
                    )
                }
            },
        )
    }

    @Test
    fun phoneIncomingUnknownMatchesStorybook() {
        val unknown = ActiveCallUiState(
            callId = "in-2",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+44 20 7946 0321",
            formattedNumber = "+44 20 7946 0321",
            contactName = null,
            contactLabel = null,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-incoming-unknown",
            expectedContent = StorybookScreens.getValue("phone-incoming-unknown"),
            actualContent = {
                MockScreen(status = "20:12") {
                    PhoneIncomingContent(
                        call = unknown,
                        onSilence = {},
                        onDecline = {},
                        onAnswer = {},
                    )
                }
            },
        )
    }

    @Test
    fun phoneCallMatchesStorybook() {
        val active = ActiveCallUiState(
            callId = "act-1",
            phase = ActiveCallPhase.ACTIVE,
            rawNumber = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            connectTimeMillis = 1_000L,
            isMuted = true,
            audioRoute = AudioOutputRoute.EARPIECE,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-call",
            expectedContent = StorybookScreens.getValue("phone-call"),
            actualContent = {
                MockScreen(status = "20:16") {
                    PhoneCallContent(
                        call = active,
                        elapsedText = InCallFormatting.formatCallElapsed(4L * 60 + 12),
                        onToggleMute = {},
                        onToggleSpeaker = {},
                        onOpenKeypad = {},
                        onEndCall = {},
                        onClose = {},
                    )
                }
            },
        )
    }

    @Test
    fun phoneCallKeypadMatchesStorybook() {
        val active = ActiveCallUiState(
            callId = "act-1",
            phase = ActiveCallPhase.ACTIVE,
            rawNumber = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
            connectTimeMillis = 1_000L,
            dtmfTones = "14#",
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-call-keypad",
            expectedContent = StorybookScreens.getValue("phone-call-keypad"),
            actualContent = {
                MockScreen(status = "20:17") {
                    PhoneCallKeypadContent(
                        call = active,
                        onDtmfDigit = {},
                        onBack = {},
                        onEndCall = {},
                    )
                }
            },
        )
    }

    @Test
    fun phoneCallElsewhereMatchesStorybook() {
        val callDuration = InCallFormatting.formatCallElapsed(6L * 60 + 2)
        screenshotRule.assertMatchesReferenceComposable(
            name = "phone-call-elsewhere",
            expectedContent = StorybookScreens.getValue("phone-call-elsewhere"),
            actualContent = {
                MockScreen(status = "20:18", call = callDuration) {
                    Header("Notes")
                    Spacer(Modifier.height(20.dp))
                    Section("Today")
                    TimeRow("20:39") {
                        Label("Design review  \u00B7  Bring the printed icon sheet.", size = 17.sp)
                    }
                    RowLine()
                    TimeRow("15:04") {
                        Label("Studio  \u00B7  Brick Lane 91, London E1 6QL", size = 17.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Footer {
                        Label("5 notes", size = 15.sp, color = Rams.QuietInk)
                        Spacer(Modifier.weight(1f))
                        ForwardButton("New note")
                    }
                }
            },
        )
    }
}
