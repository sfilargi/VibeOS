/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.DrawerState
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.StorybookScreens

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class LedgerScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private fun utc(day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val nowMain = utc(13, 20, 10)

    private fun samplePeopleEntries(): List<LedgerEntry> = listOf(
        LedgerEntry(
            id = 1L,
            notificationKey = "k-anna",
            bucket = LedgerBucket.PEOPLE,
            from = "Anna Weber",
            keptIn = "Phone",
            targetAppName = "Phone",
            text = "Missed call",
            postedAtMillis = utc(13, 20, 2),
            isNew = true,
            isAutomated = false,
            packageName = "org.vibeos.phone",
            uid = 10010,
        ),
        LedgerEntry(
            id = 2L,
            notificationKey = "k-jonas",
            bucket = LedgerBucket.PEOPLE,
            from = "Jonas Berg",
            keptIn = "Mail",
            targetAppName = "Mail",
            text = "Printer quote for the icon sheet",
            postedAtMillis = utc(13, 12, 5),
            isNew = true,
            isAutomated = false,
            packageName = "org.vibeos.mail",
            uid = 10012,
        ),
        LedgerEntry(
            id = 3L,
            notificationKey = "k-mum",
            bucket = LedgerBucket.PEOPLE,
            from = "Mum",
            keptIn = "Messages",
            targetAppName = "Messages",
            text = "Photos from Sunday are in the shared album.",
            postedAtMillis = utc(13, 7, 30),
            isNew = false,
            isAutomated = false,
            packageName = "org.vibeos.messages",
            uid = 10011,
        ),
    )

    private fun sampleMachineEntries(): List<LedgerEntry> = listOf(
        LedgerEntry(
            id = 4L,
            notificationKey = "k-cal",
            bucket = LedgerBucket.MACHINES,
            from = "Calendar",
            keptIn = null,
            targetAppName = "Calendar",
            text = "Tomorrow at 09:30: Design review, at the studio.",
            postedAtMillis = utc(13, 18, 0),
            isNew = true,
            isAutomated = true,
            packageName = "org.vibeos.calendar",
            uid = 10013,
            machineControlScope = MachineControlScope.PER_PACKAGE,
        ),
        LedgerEntry(
            id = 5L,
            notificationKey = "k-parcel",
            bucket = LedgerBucket.MACHINES,
            from = "Parcel service",
            keptIn = "Messages",
            targetAppName = "Messages",
            text = "Your parcel arrives today between 14:00 and 16:00.",
            postedAtMillis = utc(13, 8, 30),
            isNew = false,
            isAutomated = true,
            packageName = "org.vibeos.messages",
            uid = 10011,
            senderKey = "org.vibeos.messages|parcel service",
            machineControlScope = MachineControlScope.PER_SENDER,
        ),
        LedgerEntry(
            id = 6L,
            notificationKey = "k-lib",
            bucket = LedgerBucket.MACHINES,
            from = "Library",
            keptIn = "Mail",
            targetAppName = "Mail",
            text = "Two books are due back on Friday",
            postedAtMillis = utc(12, 16, 0),
            isNew = false,
            isAutomated = true,
            packageName = "org.vibeos.mail",
            uid = 10012,
            senderKey = "org.vibeos.mail|library",
            machineControlScope = MachineControlScope.PER_SENDER,
        ),
    )

    @Test
    fun ledgerMainMatchesStorybookGolden() {
        val snapshot = LedgerSnapshot(
            people = samplePeopleEntries(),
            machines = sampleMachineEntries(),
        )
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "ledger-main",
            expectedContent = StorybookScreens.getValue("ledger-main"),
            actualContent = {
                MockScreen(status = "20:10") {
                    LedgerListContent(
                        snapshot = snapshot,
                        nowMillis = nowMain,
                        onClose = {},
                        onSelectEntry = {},
                        onAllDone = {},
                        zoneId = ZoneOffset.UTC,
                    )
                }
            },
        )
        assertTrue("ledger-main SSIM=${result.ssim}", result.ssim >= 0.999)
    }

    @Test
    fun ledgerMachinesOnlyMatchesStorybookGolden() {
        val snapshot = LedgerSnapshot(
            people = emptyList(),
            machines = sampleMachineEntries().take(2),
        )
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "ledger-machines-only",
            expectedContent = StorybookScreens.getValue("ledger-machines-only"),
            actualContent = {
                MockScreen(status = "20:10") {
                    LedgerListContent(
                        snapshot = snapshot,
                        nowMillis = nowMain,
                        onClose = {},
                        onSelectEntry = {},
                        onAllDone = {},
                        zoneId = ZoneOffset.UTC,
                    )
                }
            },
        )
        assertTrue("ledger-machines-only SSIM=${result.ssim}", result.ssim >= 0.999)
    }

    @Test
    fun ledgerEmptyMatchesStorybookGolden() {
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "ledger-empty",
            expectedContent = StorybookScreens.getValue("ledger-empty"),
            actualContent = {
                MockScreen(status = "20:10") {
                    LedgerListContent(
                        snapshot = LedgerSnapshot(),
                        nowMillis = nowMain,
                        onClose = {},
                        onSelectEntry = {},
                        onAllDone = {},
                        zoneId = ZoneOffset.UTC,
                    )
                }
            },
        )
        assertTrue("ledger-empty SSIM=${result.ssim}", result.ssim >= 0.999)
    }

    @Test
    fun ledgerEntryPersonMatchesStorybookGolden() {
        val mum = samplePeopleEntries().last()
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "ledger-entry",
            expectedContent = StorybookScreens.getValue("ledger-entry"),
            actualContent = {
                MockScreen(status = "20:11") {
                    LedgerEntryContent(
                        entry = mum,
                        nowMillis = utc(13, 20, 11),
                        onBack = {},
                        onOpenInApp = {},
                        onDone = {},
                        zoneId = ZoneOffset.UTC,
                    )
                }
            },
        )
        assertTrue("ledger-entry SSIM=${result.ssim}", result.ssim >= 0.999)
    }

    @Test
    fun ledgerEntryMachineMatchesStorybookGolden() {
        val parcel = sampleMachineEntries()[1]
        val result = screenshotRule.assertMatchesReferenceComposable(
            name = "ledger-entry-machine",
            expectedContent = StorybookScreens.getValue("ledger-entry-machine"),
            actualContent = {
                MockScreen(status = "20:12") {
                    LedgerEntryContent(
                        entry = parcel,
                        nowMillis = utc(13, 20, 12),
                        onBack = {},
                        onOpenInApp = {},
                        onDone = {},
                        machineEntriesEnabled = true,
                        onToggleMachineEntries = {},
                        zoneId = ZoneOffset.UTC,
                    )
                }
            },
        )
        assertTrue("ledger-entry-machine SSIM=${result.ssim}", result.ssim >= 0.999)
    }

    @Test
    fun interactiveSheetMarksReadKeepsRowTogglesMachineAndFinishesOnDone() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbStore = SqliteLedgerBackingStore(ctx, dbName = "ledger_interactive_test.db")
        val policyCalls = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val policyThreadIds = CopyOnWriteArrayList<Long>()
        val mainThreadId = android.os.Looper.getMainLooper().thread.id
        val fakePolicy = object : LedgerMachinePolicyController {
            private val enabledMap = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
            override fun areEntriesEnabled(entry: LedgerEntry): Boolean {
                policyThreadIds.add(Thread.currentThread().id)
                return enabledMap[entry.senderKey ?: entry.packageName] ?: true
            }

            override fun setEntriesEnabled(entry: LedgerEntry, enabled: Boolean): Boolean {
                policyThreadIds.add(Thread.currentThread().id)
                val key = entry.senderKey ?: entry.packageName
                enabledMap[key] = enabled
                policyCalls.add(key to enabled)
                return enabled
            }
        }
        val repo = LedgerRepository(
            appContext = ctx,
            initiallyUnlocked = true,
            backingStoreFactory = { dbStore },
            policyControllerFactory = { fakePolicy },
            notifyCountsChanged = {},
        )
        repo.onNotificationPosted(
            NotificationSignal(
                key = "k-mum",
                packageName = "org.vibeos.messages",
                uid = 10011,
                appLabel = "Messages",
                postedAtMillis = utc(13, 7, 30),
                title = "Mum",
                text = "Photos from Sunday are in the shared album.",
                category = LedgerClassifier.CATEGORY_MESSAGE,
                extraAutomated = false,
            ),
        )
        repo.onNotificationPosted(
            NotificationSignal(
                key = "k-parcel",
                packageName = "org.vibeos.messages",
                uid = 10011,
                appLabel = "Messages",
                postedAtMillis = utc(13, 8, 30),
                title = "Parcel service",
                text = "Your parcel arrives today between 14:00 and 16:00.",
                category = LedgerClassifier.CATEGORY_MESSAGE,
                extraAutomated = true,
            ),
        )

        screenshotRule.composeRule.setContent {
            val drawer = rememberDrawerState()
            drawer.jumpTo(1f)
            LedgerSheet(
                drawer = drawer,
                onClose = {},
                repository = repo,
                nowMillisProvider = { nowMain },
                zoneId = ZoneOffset.UTC,
                ioDispatcher = Dispatchers.IO,
            )
        }
        screenshotRule.composeRule.waitForIdle()

        // Initially 2 new entries, both exposing TalkBack "New" semantics (B-19).
        screenshotRule.composeRule.onNodeWithText("2 new").assertIsDisplayed()
        screenshotRule.composeRule
            .onAllNodesWithContentDescription("New", useUnmergedTree = true)
            .assertCountEquals(2)

        // Open person entry -> marks read without removing, shows no "Ledger entries" toggle.
        screenshotRule.composeRule.onNodeWithText("Mum").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            !repo.snapshot.value.people.single().isNew
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("In Messages").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertDoesNotExist()

        // Back to Ledger: Mum is STILL present, and only "1 new" remains with 1 "New" lamp.
        screenshotRule.composeRule.onNodeWithContentDescription("Back to Ledger").performClick()
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Mum").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("1 new").assertIsDisplayed()
        screenshotRule.composeRule
            .onAllNodesWithContentDescription("New", useUnmergedTree = true)
            .assertCountEquals(1)
        assertFalse(repo.snapshot.value.people.single().isNew)

        // Open machine entry -> shows "Ledger entries" toggle and invokes policy controller off main thread.
        screenshotRule.composeRule.onNodeWithText("Parcel service").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            policyThreadIds.isNotEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            policyCalls.isNotEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        assertEquals(listOf("org.vibeos.messages|parcel service" to false), policyCalls.toList())
        assertTrue(
            "Machine policy IPC must run off the main thread (B-11)",
            policyThreadIds.all { it != mainThreadId },
        )
        screenshotRule.composeRule
            .onNodeWithText("Its messages do not appear in the Ledger")
            .assertIsDisplayed()

        // Tapping Done removes only Parcel service.
        screenshotRule.composeRule.onNodeWithText("Done").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            repo.snapshot.value.machines.isEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        assertTrue(repo.snapshot.value.machines.isEmpty())
        assertEquals(1, repo.snapshot.value.people.size)

        // Tapping All done empties the Ledger to "Nothing waiting." with no footer button.
        screenshotRule.composeRule.onNodeWithText("All done").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            repo.snapshot.value.isEmpty
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Nothing waiting.").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("All done").assertDoesNotExist()
        dbStore.close()
    }

    @Test
    fun slowSubSlopDragScrollsLedgerListAndTapDoesNotReachHome() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbStore = SqliteLedgerBackingStore(ctx, dbName = "ledger_slow_scroll_test.db")
        val repo = LedgerRepository(
            appContext = ctx,
            initiallyUnlocked = true,
            backingStoreFactory = { dbStore },
            notifyCountsChanged = {},
        )
        for (i in 1..20) {
            repo.onNotificationPosted(
                NotificationSignal(
                    key = "k-person-$i",
                    packageName = "org.vibeos.messages",
                    uid = 10011,
                    appLabel = "Messages",
                    postedAtMillis = utc(13, 8, i),
                    title = "Person ${i.toString().padStart(2, '0')}",
                    text = "Message body number $i waiting in the Ledger.",
                    category = LedgerClassifier.CATEGORY_MESSAGE,
                    extraAutomated = false,
                ),
            )
        }

        var homeClicks = 0
        var homeLongClicks = 0
        lateinit var drawer: DrawerState

        val rule = screenshotRule.composeRule
        rule.setContent {
            drawer = rememberDrawerState()
            androidx.compose.runtime.LaunchedEffect(drawer) {
                drawer.travelPx = 2800f
                drawer.jumpTo(1f)
            }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            onClick = { homeClicks++ },
                            onLongClick = { homeLongClicks++ },
                        ),
                )
                LedgerSheet(
                    drawer = drawer,
                    onClose = {},
                    repository = repo,
                    nowMillisProvider = { nowMain },
                    zoneId = ZoneOffset.UTC,
                    ioDispatcher = Dispatchers.IO,
                )
            }
        }
        rule.waitForIdle()

        val initialY = rule.onNodeWithText("From people").fetchSemanticsNode().positionInRoot.y

        // Slow upward drag made of 2 px sub-slop steps over 300 px must scroll the Ledger list.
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

        val afterScrollY = rule.onNodeWithText("From people").fetchSemanticsNode().positionInRoot.y
        assertTrue(
            "Slow 2 px step drag must scroll LedgerSheet list (initialY=$initialY, afterY=$afterScrollY)",
            initialY - afterScrollY > 100f,
        )
        assertEquals(1f, drawer.progress, 0.001f)

        // Tap and long-press on the sheet must not reach Home underneath.
        rule.onRoot().performTouchInput {
            click(Offset(40f, 2200f))
        }
        rule.waitForIdle()
        rule.onRoot().performTouchInput {
            longClick(Offset(40f, 2200f))
        }
        rule.waitForIdle()
        assertEquals(0, homeClicks)
        assertEquals(0, homeLongClicks)
        dbStore.close()
    }
}
