/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import com.vibeos.ui.theme.VibeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Verifies TalkBack semantics for unread (`isNew = true`) mail rows (B-19).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class MailAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 12, 17, 14, 10, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun unreadMailRowExposesNewSemanticsForTalkBack() {
        val messages = listOf(
            MailMessage(
                id = 1L,
                mailbox = Mailbox.Inbox,
                from = MailAddress("Priya", "priya@example.com"),
                subject = "Lunch photos",
                bodyText = "Here are the ones from the café.",
                sentAtMillis = now - 60_000L,
                isNew = true,
            ),
            MailMessage(
                id = 2L,
                mailbox = Mailbox.Inbox,
                from = MailAddress("Ben", "ben@example.com"),
                subject = "Files for Monday",
                bodyText = "I've put the exports in the shared folder.",
                sentAtMillis = now - 120_000L,
                isNew = false,
            ),
        )

        composeRule.setContent {
            VibeTheme {
                MailInboxContent(
                    selectedTab = MailFolderTab.Inbox,
                    messages = messages,
                    nowMillis = now,
                    zoneId = zone,
                )
            }
        }

        // Exactly one row is unread and exposes the "New" indicator semantics.
        composeRule
            .onAllNodesWithContentDescription("New", useUnmergedTree = true)
            .assertCountEquals(1)
    }
}
