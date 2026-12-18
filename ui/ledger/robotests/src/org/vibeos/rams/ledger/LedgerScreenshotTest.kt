/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.ledger

import android.graphics.Color as AndroidColor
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
import org.vibeos.rams.design.rememberDrawerState
import org.vibeos.rams.screenshot.RamsScreenshotRule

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
    )

    @Test
    fun v5LedgerScreensRenderBlackCanvasAndCreamCards() {
        val mainSnap = LedgerSnapshot(
            people = samplePeopleEntries(),
            machines = sampleMachineEntries(),
        )
        val mainBmp = screenshotRule.captureScreen("ledger-v5-main") {
            LedgerListContent(
                snapshot = mainSnap,
                nowMillis = nowMain,
                onClose = {},
                onSelectEntry = {},
                onAllDone = {},
                zoneId = ZoneOffset.UTC,
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, mainBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, mainBmp.height)
        assertEquals(AndroidColor.BLACK, mainBmp.getPixel(10, 10))
        screenshotRule.composeRule.onNodeWithText("Ledger").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("From people").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("All done").assertIsDisplayed()

        val emptyBmp = screenshotRule.captureScreen("ledger-v5-empty") {
            LedgerListContent(
                snapshot = LedgerSnapshot(),
                nowMillis = nowMain,
                onClose = {},
                onSelectEntry = {},
                onAllDone = {},
                zoneId = ZoneOffset.UTC,
            )
        }
        assertEquals(AndroidColor.BLACK, emptyBmp.getPixel(10, 10))
        screenshotRule.composeRule.onNodeWithText("Nothing waiting.").assertIsDisplayed()

        val personBmp = screenshotRule.captureScreen("ledger-v5-entry-person") {
            LedgerEntryContent(
                entry = samplePeopleEntries().last(),
                nowMillis = utc(13, 20, 11),
                onBack = {},
                onOpenInApp = {},
                onDone = {},
                zoneId = ZoneOffset.UTC,
            )
        }
        assertEquals(AndroidColor.BLACK, personBmp.getPixel(10, 10))
        screenshotRule.composeRule.onNodeWithText("In Messages").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertDoesNotExist()

        val machineBmp = screenshotRule.captureScreen("ledger-v5-entry-machine") {
            LedgerEntryContent(
                entry = sampleMachineEntries()[1],
                nowMillis = utc(13, 20, 12),
                onBack = {},
                onOpenInApp = {},
                onDone = {},
                machineEntriesEnabled = true,
                onToggleMachineEntries = {},
                zoneId = ZoneOffset.UTC,
            )
        }
        assertEquals(AndroidColor.BLACK, machineBmp.getPixel(10, 10))
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertIsDisplayed()

        val longPeople = (1..10).map { i ->
            LedgerEntry(
                id = 100L + i,
                notificationKey = "k-scroll-$i",
                bucket = LedgerBucket.PEOPLE,
                from = "Contact ${i.toString().padStart(2, '0')}",
                keptIn = "Messages",
                targetAppName = "Messages",
                text = "Message $i scrolling behind the header and bottom floating bar.",
                postedAtMillis = utc(13, 20 - (i % 10), i),
                isNew = i <= 4,
                isAutomated = false,
                packageName = "org.vibeos.messages",
                uid = 10011,
            )
        }
        val scrolledSnap = LedgerSnapshot(
            people = longPeople,
            machines = sampleMachineEntries(),
        )
        val scrolledBmp = screenshotRule.captureScreen("ledger-v5-main-scrolled") {
            LedgerListContent(
                snapshot = scrolledSnap,
                nowMillis = nowMain,
                onClose = {},
                onSelectEntry = {},
                onAllDone = {},
                zoneId = ZoneOffset.UTC,
            )
        }
        assertEquals(RamsScreenshotRule.MACAN_WIDTH_PX, scrolledBmp.width)
        assertEquals(RamsScreenshotRule.MACAN_HEIGHT_PX, scrolledBmp.height)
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

        screenshotRule.composeRule.onNodeWithText("2 new").assertIsDisplayed()
        screenshotRule.composeRule
            .onAllNodesWithContentDescription("New", useUnmergedTree = true)
            .assertCountEquals(2)

        screenshotRule.composeRule.onNodeWithText("Mum").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            !repo.snapshot.value.people.single().isNew
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("In Messages").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertDoesNotExist()

        screenshotRule.composeRule.onNodeWithContentDescription("Back").performClick()
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Mum").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithText("1 new").assertIsDisplayed()
        assertFalse(repo.snapshot.value.people.single().isNew)

        screenshotRule.composeRule.onNodeWithText("Parcel service").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            policyThreadIds.isNotEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        screenshotRule.composeRule.onNodeWithText("Ledger entries").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("Ledger entries").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            policyCalls.isNotEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        assertEquals(listOf("org.vibeos.messages|parcel service" to false), policyCalls.toList())
        assertTrue(
            "Machine policy IPC must run off the main thread",
            policyThreadIds.all { it != mainThreadId },
        )
        screenshotRule.composeRule
            .onNodeWithText("Its messages do not appear in the Ledger")
            .assertIsDisplayed()

        screenshotRule.composeRule.onNodeWithText("Done").performClick()
        screenshotRule.composeRule.waitUntil(timeoutMillis = 5_000L) {
            repo.snapshot.value.machines.isEmpty()
        }
        screenshotRule.composeRule.waitForIdle()
        assertTrue(repo.snapshot.value.machines.isEmpty())
        assertEquals(1, repo.snapshot.value.people.size)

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

        rule.onRoot().performTouchInput { click(Offset(40f, 2200f)) }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { longClick(Offset(40f, 2200f)) }
        rule.waitForIdle()
        assertEquals(0, homeClicks)
        assertEquals(0, homeLongClicks)
        dbStore.close()
    }
}
