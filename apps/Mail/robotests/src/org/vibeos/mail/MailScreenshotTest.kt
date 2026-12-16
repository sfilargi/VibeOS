/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import org.junit.Assert.assertEquals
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
 * Robolectric Native Graphics (RNG) screenshot tests verifying all 9 `mail-*` storybook screens
 * against `RamsStorybookCatalog` (`StorybookScreens`) plus the first-run IMAP/SMTP account
 * setup form at OnePlus 15R (`macan`) resolution (`424 x 933 dp`, `1272 x 2800 px @ 480 dpi`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MailScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val zone = ZoneId.of("UTC")

    private fun millis(month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private val now2010 = millis(12, 13, 20, 10)
    private val now2011 = millis(12, 13, 20, 11)
    private val now2012 = millis(12, 13, 20, 12)
    private val now2018 = millis(12, 13, 20, 18)
    private val now2019 = millis(12, 13, 20, 19)

    private val selfEmail = "office@studio.example"

    private fun sampleInboxMessages(): List<MailMessage> = listOf(
        MailMessage(
            id = 1L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Anna Weber", "anna@studio.example"),
            to = listOf(
                MailAddress("Office", selfEmail),
                MailAddress("Jonas Berg", "jonas@studio.example"),
            ),
            subject = "Agenda for Monday",
            sentAtMillis = millis(12, 13, 19, 48),
            isNew = true,
        ),
        MailMessage(
            id = 2L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Rail tickets", "tickets@rail.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Your ticket: King's Cross to Cambridge, Monday 14 December",
            sentAtMillis = millis(12, 13, 17, 20),
            isNew = false,
            isAutomated = true,
        ),
        MailMessage(
            id = 3L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Jonas Berg", "jonas@studio.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Printer quote for the icon sheet",
            sentAtMillis = millis(12, 13, 12, 5),
            isNew = true,
        ),
        MailMessage(
            id = 4L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Marta Ruiz", "marta@studio.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Re: Studio keys",
            sentAtMillis = millis(12, 12, 16, 32),
            isNew = false,
        ),
        MailMessage(
            id = 5L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Library", "notices@library.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Two books are due back on Friday",
            sentAtMillis = millis(12, 12, 9, 14),
            isNew = false,
            isAutomated = true,
        ),
        MailMessage(
            id = 6L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Mum", "mum@family.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Christmas lunch at ours, 13:00",
            sentAtMillis = millis(12, 10, 13, 0),
            isNew = false,
        ),
    )

    private fun sampleDeletedMessages(): List<MailMessage> = listOf(
        MailMessage(
            id = 11L,
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Printworks", "proofs@printworks.example"),
            subject = "Your proof is ready to approve",
            sentAtMillis = millis(12, 13, 8, 2),
            isAutomated = true,
        ),
        MailMessage(
            id = 12L,
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Jonas Berg", "jonas@studio.example"),
            subject = "Re: Printer quote",
            sentAtMillis = millis(12, 11, 14, 0),
        ),
        MailMessage(
            id = 13L,
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Bookshop", "orders@bookshop.example"),
            subject = "Your order has been sent",
            sentAtMillis = millis(12, 9, 10, 0),
            isAutomated = true,
        ),
        MailMessage(
            id = 14L,
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Marta Ruiz", "marta@studio.example"),
            subject = "Studio keys",
            sentAtMillis = millis(11, 28, 11, 5),
            bodyText = "The spare keys are with the porter until Friday. Ask for the envelope with your name on it.\n\nMarta",
        ),
        MailMessage(
            id = 15L,
            mailbox = Mailbox.Deleted,
            originMailbox = Mailbox.Inbox,
            from = MailAddress("Anna Weber", "anna@studio.example"),
            subject = "Old agenda, please ignore",
            sentAtMillis = millis(11, 20, 9, 0),
        ),
    )

    @Test
    fun mailInboxMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-inbox",
            expectedContent = StorybookScreens.getValue("mail-inbox"),
            actualContent = {
                MockScreen(status = "20:10") {
                    MailMailboxContent(
                        mailbox = Mailbox.Inbox,
                        messages = sampleInboxMessages(),
                        nowMillis = now2010,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailInboxEmptyMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-inbox-empty",
            expectedContent = StorybookScreens.getValue("mail-inbox-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    MailMailboxContent(
                        mailbox = Mailbox.Inbox,
                        messages = emptyList(),
                        nowMillis = now2010,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailMessageMatchesStorybookGolden() {
        val message = MailMessage(
            id = 1L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Anna Weber", "anna@studio.example"),
            to = listOf(
                MailAddress("Office", selfEmail),
                MailAddress("Jonas Berg", "jonas@studio.example"),
            ),
            subject = "Agenda for Monday",
            sentAtMillis = millis(12, 13, 19, 48),
            bodyText = "Hello both,\n\n" +
                "We start at 09:30 at the studio.\n\n" +
                "1. The printed icon sheet\n" +
                "2. Does the Ledger need a second page?\n" +
                "3. Dates for the next round\n\n" +
                "The sheet is attached. Please print it in A3.\n\n" +
                "Anna",
            attachments = listOf(
                MailAttachment(
                    fileName = "Icon sheet v4.pdf",
                    mimeType = "application/pdf",
                    sizeBytes = 2_400_000L,
                ),
            ),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-message",
            expectedContent = StorybookScreens.getValue("mail-message"),
            actualContent = {
                MockScreen(status = "20:11") {
                    MailMessageContent(
                        message = message,
                        selfEmail = selfEmail,
                        nowMillis = now2011,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailMessageAutomatedMatchesStorybookGolden() {
        val message = MailMessage(
            id = 2L,
            mailbox = Mailbox.Inbox,
            from = MailAddress("Rail tickets", "tickets@rail.example"),
            to = listOf(MailAddress("Office", selfEmail)),
            subject = "Your ticket: King's Cross to Cambridge",
            sentAtMillis = millis(12, 13, 17, 20),
            isAutomated = true,
            hasRemoteImages = true,
            remoteImageUrls = listOf("https://rail.example/pixel.gif"),
            picturesLoaded = false,
            bodyText = "Monday 14 December\n" +
                "King's Cross 07:42 to Cambridge 08:31\n" +
                "Coach C, seat 42\n\n" +
                "Show the code on your ticket at the gate.",
            attachments = listOf(
                MailAttachment(
                    fileName = "Ticket.pdf",
                    mimeType = "application/pdf",
                    sizeBytes = 86_000L,
                ),
            ),
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-message-automated",
            expectedContent = StorybookScreens.getValue("mail-message-automated"),
            actualContent = {
                MockScreen(status = "20:12") {
                    MailMessageContent(
                        message = message,
                        selfEmail = selfEmail,
                        nowMillis = now2012,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailNewMatchesStorybookGolden() {
        val draft = ComposeDraft(
            mode = ComposeMode.New,
            backLabel = "Mail",
            fromAddress = selfEmail,
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-new",
            expectedContent = StorybookScreens.getValue("mail-new"),
            actualContent = {
                MockScreen(status = "20:14") {
                    MailComposeContent(draft = draft)
                }
            },
        )
    }

    @Test
    fun mailReplyMatchesStorybookGolden() {
        val draft = ComposeDraft(
            mode = ComposeMode.Reply,
            backLabel = "Anna Weber",
            fromAddress = selfEmail,
            to = "Anna Weber",
            subject = "Re: Agenda for Monday",
            body = "Thank you. I'll bring the printed sheet and two dates for the next round.\n\nSee you at 09:30.",
        )
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-reply",
            expectedContent = StorybookScreens.getValue("mail-reply"),
            actualContent = {
                MockScreen(status = "20:16") {
                    MailComposeContent(draft = draft)
                }
            },
        )
    }

    @Test
    fun mailDeletedMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-deleted",
            expectedContent = StorybookScreens.getValue("mail-deleted"),
            actualContent = {
                MockScreen(status = "20:18") {
                    MailMailboxContent(
                        mailbox = Mailbox.Deleted,
                        messages = sampleDeletedMessages(),
                        nowMillis = now2018,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailDeletedMessageMatchesStorybookGolden() {
        val deletedMsg = sampleDeletedMessages()[3]
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-deleted-message",
            expectedContent = StorybookScreens.getValue("mail-deleted-message"),
            actualContent = {
                MockScreen(status = "20:19") {
                    MailMessageContent(
                        message = deletedMsg,
                        selfEmail = selfEmail,
                        nowMillis = now2019,
                        zoneId = zone,
                    )
                }
            },
        )
    }

    @Test
    fun mailEraseMatchesStorybookGolden() {
        screenshotRule.assertMatchesReferenceComposable(
            name = "mail-erase",
            expectedContent = StorybookScreens.getValue("mail-erase"),
            actualContent = {
                MockScreen(status = "20:18") {
                    MailEraseContent(count = 5, single = false)
                }
            },
        )
    }

    @Test
    fun mailAccountSetupRendersAtMacanGeometry() {
        val bmp = screenshotRule.captureScreen("mail-account-setup") {
            MockScreen(status = "20:10") {
                MailAccountSetupContent(
                    form = AccountSetupFormState(),
                    isFirstRun = true,
                )
            }
        }
        assertEquals(1272, bmp.width)
        assertEquals(2800, bmp.height)
    }
}
