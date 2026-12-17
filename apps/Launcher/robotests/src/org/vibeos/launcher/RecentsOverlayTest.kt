/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vibeos.launcher.recents.RecentTaskEntry
import org.vibeos.launcher.recents.RecentsOverlay
import org.vibeos.launcher.recents.TaskProfileKind
import org.vibeos.rams.design.StatusLineState

@RunWith(RobolectricTestRunner::class)
class RecentsOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyRecentsShowsQuietEmptySentenceAndHidesClearAll() {
        var closed = false
        composeRule.setContent {
            RecentsOverlay(
                tasks = emptyList(),
                thumbnails = emptyMap(),
                status = StatusLineState(time = "20:10", date = "13 Dec"),
                onOpenTask = {},
                onDismissTask = {},
                onClearAll = {},
                onClose = { closed = true },
            )
        }

        composeRule.onNodeWithText("Recent").assertIsDisplayed()
        composeRule.onNodeWithText("No recent apps.").assertIsDisplayed()
        composeRule.onNodeWithText("Clear all").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Close recent apps").performClick()
        assertTrue(closed)
    }

    @Test
    fun recentsCardsShowProfilesOpenAndClearAll() {
        val sampleTasks = listOf(
            RecentTaskEntry(
                taskId = 1,
                packageName = "org.vibeos.notes",
                componentName = "org.vibeos.notes/.NotesActivity",
                label = "Notes",
                userId = 0,
            ),
            RecentTaskEntry(
                taskId = 2,
                packageName = "org.vibeos.mail",
                componentName = "org.vibeos.mail/.MailActivity",
                label = "Mail",
                userId = 10,
                profileKind = TaskProfileKind.WORK,
            ),
            RecentTaskEntry(
                taskId = 3,
                packageName = "com.example.vault",
                componentName = "com.example.vault/.Main",
                label = "Vault",
                userId = 11,
                profileKind = TaskProfileKind.PRIVATE,
            ),
        )
        var openedId = -1
        var cleared = false

        composeRule.setContent {
            RecentsOverlay(
                tasks = sampleTasks,
                thumbnails = emptyMap(),
                status = StatusLineState(time = "20:10", date = "13 Dec"),
                onOpenTask = { openedId = it.taskId },
                onDismissTask = {},
                onClearAll = { cleared = true },
                onClose = {},
            )
        }

        composeRule.onNodeWithText("Recent").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Open Notes. Swipe up to dismiss.")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, openedId)

        composeRule.onNodeWithText("Clear all").assertIsDisplayed().performClick()
        assertTrue(cleared)
    }
}
