/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.launcher

import android.net.Uri
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.ledger.LedgerBucket
import org.vibeos.rams.ledger.LedgerEntry
import org.vibeos.rams.screenshot.RamsScreenshotRule

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class CommunicationScreenTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    @Test
    fun tabsSwitchAndInvokeCallMessageAndOpenCallbacks() {
        val called = mutableListOf<String>()
        val messaged = mutableListOf<String>()
        val opened = mutableListOf<String>()
        var backed = false

        val tabs = listOf(
            CommunicationTab(
                label = "Recent",
                people = listOf(
                    CommunicationPerson(
                        id = "1",
                        name = "Maya",
                        detail = "Missed call · 2:05 PM",
                        isNew = true,
                        phoneNumber = "+15550001",
                        contactUri = Uri.parse("content://com.android.contacts/contacts/lookup/1"),
                    ),
                ),
            ),
            CommunicationTab(
                label = "Favorites",
                people = listOf(
                    CommunicationPerson(
                        id = "2",
                        name = "Mom",
                        detail = "Mobile",
                        phoneNumber = "+15550002",
                        contactUri = Uri.parse("content://com.android.contacts/contacts/lookup/2"),
                    ),
                ),
            ),
            CommunicationTab(
                label = "Everyone",
                people = emptyList(),
                emptyMessage = "No contacts.",
            ),
        )

        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                CommunicationScreen(
                    tabs = tabs,
                    onBack = { backed = true },
                    onCall = { called.add(it.name) },
                    onMessage = { messaged.add(it.name) },
                    onOpenPerson = { opened.add(it.name) },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Communication").assertIsDisplayed()
        rule.onNodeWithContentDescription("Call Maya").performClick()
        rule.onNodeWithContentDescription("Message Maya").performClick()
        rule.onNodeWithText("Missed call · 2:05 PM").performClick()
        assertEquals(listOf("Maya"), called)
        assertEquals(listOf("Maya"), messaged)
        assertEquals(listOf("Maya"), opened)

        // Switch to Favorites tab -> real starred contact appears.
        rule.onNodeWithText("Favorites").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Call Mom").assertIsDisplayed().performClick()
        assertEquals(listOf("Maya", "Mom"), called)

        // Switch to Everyone tab -> honest empty state shown when no contacts exist.
        rule.onNodeWithText("Everyone").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("No contacts.").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)
    }

    @Test
    fun launcherRootOpensCommunicationFromHomeHeadingAndResetsOnHomePress() {
        val homePresses = mutableIntStateOf(0)
        var latestLayer = LauncherLayerState()
        val tabs = listOf(
            CommunicationTab("Recent", emptyList(), "No recent calls or messages."),
            CommunicationTab("Favorites", listOf(CommunicationPerson("1", "Mom", "Mobile", phoneNumber = "555")), "No favorite contacts yet."),
            CommunicationTab("Everyone", emptyList(), "No contacts."),
        )

        val rule = screenshotRule.composeRule
        rule.setContent {
            LauncherRoot(
                allApps = emptyList(),
                homePresses = homePresses.intValue,
                onLaunchApp = { _, _ -> },
                onOpenHomeTarget = { _, _ -> },
                onExpandNotifications = {},
                timeOverride = "8:23",
                useLiveClock = false,
                communicationTabsOverride = tabs,
                onLayerStateChanged = { latestLayer = it },
            )
        }
        rule.waitForIdle()

        rule.onNodeWithText("Communication").performClick()
        rule.waitForIdle()
        assertEquals("Communication", latestLayer.activePlaceName)
        rule.onNodeWithText("Favorites").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Call Mom").assertIsDisplayed()

        // HOME press closes Communication back to Home.
        rule.runOnUiThread { homePresses.intValue++ }
        rule.waitForIdle()
        assertTrue(latestLayer.isAtHome)
    }

    @Test
    fun slowSubSlopDragScrollsCommunicationListAndTapDoesNotReachHome() {
        val people = (1..25).map { i ->
            CommunicationPerson(
                id = "p$i",
                name = "Contact ${i.toString().padStart(2, '0')}",
                detail = "Mobile",
            )
        }
        var homeClicks = 0
        var homeLongClicks = 0

        val rule = screenshotRule.composeRule
        rule.setContent {
            VibeTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .combinedClickable(
                                onClick = { homeClicks++ },
                                onLongClick = { homeLongClicks++ },
                            ),
                    )
                    CommunicationScreen(
                        tabs = listOf(CommunicationTab("Everyone", people)),
                        onBack = {},
                        onCall = {},
                        onMessage = {},
                        onOpenPerson = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        val initialY = rule.onNodeWithContentDescription("Call Contact 01").fetchSemanticsNode().positionInRoot.y

        rule.onRoot().performTouchInput {
            val x = centerX
            var y = 1800f
            down(Offset(x, y))
            repeat(150) {
                y -= 2f
                advanceEventTime(16L)
                moveTo(Offset(x, y))
            }
            up()
        }
        rule.waitForIdle()

        val afterScrollY = rule.onNodeWithContentDescription("Call Contact 01").fetchSemanticsNode().positionInRoot.y
        assertTrue(
            "Slow 2 px step drag must scroll CommunicationScreen (initialY=$initialY, afterY=$afterScrollY)",
            initialY - afterScrollY > 100f,
        )

        rule.onRoot().performTouchInput { click(Offset(centerX, 2200f)) }
        rule.onRoot().performTouchInput { longClick(Offset(centerX, 2200f)) }
        rule.waitForIdle()
        assertEquals(0, homeClicks)
        assertEquals(0, homeLongClicks)
    }

    @Test
    fun buildCommunicationTabsMergesLedgerUnreadNoticesWithContacts() {
        val mom = CommunicationPerson("1", "Mom", "Mobile", phoneNumber = "+15551234")
        val contacts = ContactsSnapshot(
            favorites = listOf(mom),
            everyone = listOf(mom),
            recentContacts = listOf(mom.copy(detail = "Contacted · Yesterday")),
        )
        val unreadNotice = LedgerEntry(
            notificationKey = "n1",
            bucket = LedgerBucket.PEOPLE,
            from = "Mom",
            keptIn = "Messages",
            targetAppName = "Messages",
            text = "Dinner at 7",
            postedAtMillis = System.currentTimeMillis(),
            isNew = true,
            packageName = "org.vibeos.messages",
        )

        val tabs = buildCommunicationTabs(contacts, listOf(unreadNotice))
        assertEquals(listOf("Recent", "Favorites", "Everyone"), tabs.map { it.label })
        assertEquals(1, tabs[0].people.size)
        assertTrue(tabs[0].people[0].isNew)
        assertEquals("+15551234", tabs[0].people[0].phoneNumber)
        assertTrue(tabs[0].people[0].detail.startsWith("Message · "))
        assertEquals(listOf("Mom"), tabs[1].people.map { it.name })
    }
}
