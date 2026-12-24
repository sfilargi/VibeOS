/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import android.graphics.Insets as AndroidInsets
import android.view.View
import android.view.WindowInsets as AndroidWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.vibeos.ui.theme.VibeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.design.Grid
import org.vibeos.design.KeyBoundsRect
import org.vibeos.design.KeyHitSpec
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Exhaustive hitbox, multi-touch rollover, slide-off, cancel, Erase auto-repeat, and top-strip
 * touch-target tests for [VibeKeyboardTray] and [NumericKeyboard].
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeKeyboardHitboxTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val utcClockFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC)
    private fun utcClock(millis: Long): String = utcClockFormat.format(Instant.ofEpochMilli(millis))

    private val sampleClip = Clip(
        text = "Brick Lane 91",
        time = ((20 * 60L) + 38) * 60_000L,
        sensitive = false,
        pinned = false,
    )

    @Test
    fun denseGridEnglishLettersMultiLanguageHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.English,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.Greek,
            layer = KeyboardLayer.Letters,
        )
    }

    @Test
    fun denseGridEnglishLettersSingleLanguageHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.English,
            multiLanguage = false,
            nextLanguage = KeyboardLanguage.English,
            layer = KeyboardLayer.Letters,
        )
    }

    @Test
    fun denseGridGreekLettersHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.Greek,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.English,
            layer = KeyboardLayer.Letters,
        )
    }

    @Test
    fun denseGridSymbolsHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.English,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.Greek,
            layer = KeyboardLayer.Symbols,
        )
    }

    @Test
    fun denseGridSymbolsMoreHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.English,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.Greek,
            layer = KeyboardLayer.SymbolsMore,
        )
    }

    @Test
    fun denseGridGreekSymbolsHasNoDeadZones() {
        verifyTrayDenseGrid(
            language = KeyboardLanguage.Greek,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.English,
            layer = KeyboardLayer.Symbols,
        )
    }

    @Test
    fun denseGridNumericPlainPinHasNoDeadZones() {
        verifyNumericDenseGrid(
            inputMode = InputMode.Number,
            allowDecimal = false,
            allowSigned = false,
            clipboardEnabled = false,
        )
    }

    @Test
    fun denseGridNumericDecimalSignedWithStripHasNoDeadZones() {
        verifyNumericDenseGrid(
            inputMode = InputMode.Number,
            allowDecimal = true,
            allowSigned = true,
            clipboardEnabled = true,
        )
    }

    @Test
    fun denseGridPhoneKeypadHasNoDeadZones() {
        verifyNumericDenseGrid(
            inputMode = InputMode.Phone,
            allowDecimal = false,
            allowSigned = false,
            clipboardEnabled = true,
        )
    }

    @Test
    @Config(qualifiers = "w933dp-h424dp-xxhdpi")
    fun denseGridNumericLandscapeHasNoDeadZones() {
        verifyNumericDenseGrid(
            inputMode = InputMode.Number,
            allowDecimal = true,
            allowSigned = true,
            clipboardEnabled = true,
        )
    }

    @Test
    fun multiTouchRolloverSlideOffAndCancelOnLettersKeyboard() {
        val fired = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TestHitboxTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    onEvent = { fired.add(it) },
                )
            }
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        fun localCenter(desc: String): Offset {
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            return Offset(b.center.x - areaBounds.left, b.center.y - areaBounds.top)
        }

        val tPos = localCenter("t")
        val hPos = localCenter("h")
        val aBounds = composeRule.onNodeWithContentDescription("a").fetchSemanticsNode().boundsInRoot
        // Left edge of 'a' reaches x = 0 directly (no dead side margin); touch at 2 dp routes to 'a'.
        val leftOfA = Offset(2f * densityPx, aBounds.center.y - areaBounds.top)
        val sPos = localCenter("s")

        // Rollover: finger 1 down on 't', finger 2 down on 'h' while 1 still down, lift 1 then 2 -> "th".
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = tPos)
            down(pointerId = 2, position = hPos)
            up(pointerId = 1)
            up(pointerId = 2)
        }
        assertEquals(listOf("t", "h"), fired)

        // Reverse release order: lift 2 before 1 -> "ht".
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = tPos)
            down(pointerId = 2, position = hPos)
            up(pointerId = 2)
            up(pointerId = 1)
        }
        assertEquals(listOf("h", "t"), fired)

        // Rollover starting in the left dead-zone beside 'a' + second finger on 's'.
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = leftOfA)
            down(pointerId = 2, position = sPos)
            up(pointerId = 1)
            up(pointerId = 2)
        }
        assertEquals(listOf("a", "s"), fired)

        // Slide-off: finger goes down on 't', slides over 'h' and outside key area, releases -> fires 't'.
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = tPos)
            moveTo(pointerId = 1, position = hPos)
            moveTo(pointerId = 1, position = Offset(tPos.x, -40f * densityPx))
            up(pointerId = 1)
        }
        assertEquals(listOf("t"), fired)

        // Cancel: gesture cancelled before release -> fires nothing.
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = tPos)
            cancel()
        }
        assertEquals(emptyList<String>(), fired)
    }

    @Test
    fun multiTouchRolloverOnNumericKeyboard() {
        val fired = mutableListOf<String>()
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = InputMode.Number,
                    allowDecimal = true,
                    allowSigned = true,
                    onDigit = { fired.add(it) },
                    onErase = { fired.add("Erase") },
                    onEnter = { fired.add("Enter") },
                    clipboardEnabled = true,
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        fun localCenter(desc: String): Offset {
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            return Offset(b.center.x - areaBounds.left, b.center.y - areaBounds.top)
        }

        areaNode.performTouchInput {
            down(pointerId = 1, position = localCenter("4"))
            down(pointerId = 2, position = localCenter("2"))
            up(pointerId = 1)
            up(pointerId = 2)
        }
        assertEquals(listOf("4", "2"), fired)
    }

    @Test
    fun eraseAutoRepeatsAfter400MsEvery60MsAndStopsOnReleaseOrCancel() {
        var deletes = 0
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TestHitboxTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    onEvent = { if (it == "Erase") deletes++ },
                )
            }
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        val eraseBounds = composeRule.onNodeWithContentDescription("Erase").fetchSemanticsNode().boundsInRoot
        val eraseCenter = Offset(eraseBounds.center.x - areaBounds.left, eraseBounds.center.y - areaBounds.top)
        // Right tray-edge padding beside Erase (must also trigger Erase auto-repeat).
        val eraseEdge = Offset(areaBounds.width - 1f, eraseBounds.center.y - areaBounds.top)

        // 1. Short tap (< 400 ms) fires exactly once on release.
        deletes = 0
        composeRule.mainClock.autoAdvance = false
        try {
            areaNode.performTouchInput { down(pointerId = 1, position = eraseCenter) }
            composeRule.mainClock.advanceTimeBy(200)
            assertEquals("Should not fire before 400 ms while still held", 0, deletes)
            areaNode.performTouchInput { up(pointerId = 1) }
            composeRule.mainClock.advanceTimeBy(16)
            assertEquals("Short tap fires once on release", 1, deletes)

            // 2. Long hold starting in the outer edge beside Erase:
            //    fires at 400 ms (1), 460 ms (2), 520 ms (3), 580 ms (4), and release does NOT add a 5th.
            deletes = 0
            areaNode.performTouchInput { down(pointerId = 1, position = eraseEdge) }
            composeRule.mainClock.advanceTimeBy(350)
            assertEquals("Should not repeat before 400 ms", 0, deletes)
            composeRule.mainClock.advanceTimeBy(60) // t ~ 410 ms -> 1st repeat at 400 ms
            assertEquals(1, deletes)
            composeRule.mainClock.advanceTimeBy(180) // t ~ 590 ms -> repeats at 460, 520, 580 ms
            assertEquals(4, deletes)
            areaNode.performTouchInput { up(pointerId = 1) }
            composeRule.mainClock.advanceTimeBy(200)
            assertEquals("Release after repeat must not fire extra delete", 4, deletes)

            // 3. Cancel during hold stops repeating immediately.
            deletes = 0
            areaNode.performTouchInput { down(pointerId = 1, position = eraseCenter) }
            composeRule.mainClock.advanceTimeBy(470) // 400 ms + 460 ms -> 2 repeats
            assertEquals(2, deletes)
            areaNode.performTouchInput { cancel() }
            composeRule.mainClock.advanceTimeBy(300)
            assertEquals("Cancel must halt Erase auto-repeat", 2, deletes)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun eraseAutoRepeatWorksOnNumericKeyboard() {
        var deletes = 0
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = InputMode.Number,
                    onDigit = {},
                    onErase = { deletes++ },
                    onEnter = {},
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        val eraseBounds = composeRule.onNodeWithContentDescription("Erase").fetchSemanticsNode().boundsInRoot
        val erasePos = Offset(eraseBounds.center.x - areaBounds.left, eraseBounds.center.y - areaBounds.top)

        composeRule.mainClock.autoAdvance = false
        try {
            areaNode.performTouchInput { down(pointerId = 1, position = erasePos) }
            composeRule.mainClock.advanceTimeBy(530) // 400, 460, 520 -> 3 repeats
            assertEquals(3, deletes)
            areaNode.performTouchInput { up(pointerId = 1) }
            composeRule.mainClock.advanceTimeBy(200)
            assertEquals(3, deletes)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun topStripIdleKeysFillRowHeightAndInterKeyGaps() {
        val events = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                VibeKeyboardTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    shift = ShiftState.Off,
                    accent = AccentState.Off,
                    enterIsAction = true,
                    hasSelection = true,
                    hasText = true,
                    words = null,
                    clipboardEnabled = true,
                    freshClip = sampleClip,
                    clips = listOf(sampleClip),
                    confirmEraseRecent = false,
                    onType = {},
                    onSpace = {},
                    onDelete = {},
                    onEnter = {},
                    onToggleShift = {},
                    onToggleAccent = {},
                    onToggleSymbols = {},
                    onSwitchLanguage = {},
                    onWord = {},
                    onEdit = { events.add(it.name) },
                    onPasteFresh = { events.add("Paste") },
                    onToggleClipboard = { events.add("Clipboard") },
                    onPasteClip = {},
                    onTogglePin = {},
                    onEraseRecentClick = {},
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val trayNode = composeRule.onNodeWithTag("tray")
        val trayBounds = trayNode.fetchSemanticsNode().boundsInRoot
        val pasteBounds = composeRule.onNodeWithContentDescription("Paste Brick Lane 91").fetchSemanticsNode().boundsInRoot
        val cutBounds = composeRule.onNodeWithContentDescription("Cut").fetchSemanticsNode().boundsInRoot
        val copyBounds = composeRule.onNodeWithContentDescription("Copy").fetchSemanticsNode().boundsInRoot
        val selectAllBounds = composeRule.onNodeWithContentDescription("Select all").fetchSemanticsNode().boundsInRoot
        val clipBounds = composeRule.onNodeWithContentDescription("Clipboard").fetchSemanticsNode().boundsInRoot

        // Touch targets must abut with zero dead gap across the entire strip.
        assertEquals(pasteBounds.right, cutBounds.left, 1f)
        assertEquals(cutBounds.right, copyBounds.left, 1f)
        assertEquals(copyBounds.right, selectAllBounds.left, 1f)
        assertEquals(selectAllBounds.right, clipBounds.left, 1f)

        val expectedHeightPx = VibeKeyboardMetrics.StripButtonHeight.value * densityPx
        for (b in listOf(pasteBounds, cutBounds, copyBounds, selectAllBounds, clipBounds)) {
            assertEquals(expectedHeightPx, b.height, 1.5f)
        }

        // Sweep horizontally across the full visible strip (including every gap seam) at top,
        // middle, and bottom — the v5 keyboard has a flat top edge so every point is live.
        val leftX = pasteBounds.left - trayBounds.left + 1f
        val rightX = clipBounds.right - trayBounds.left - 1f
        val xs = buildRangeCoords(leftX, rightX, 2f * densityPx)
        val ys = listOf(
            pasteBounds.top - trayBounds.top + 1f,
            pasteBounds.center.y - trayBounds.top,
            pasteBounds.bottom - trayBounds.top - 1f,
        )
        composeRule.mainClock.autoAdvance = false
        try {
            for (y in ys) {
                assertTrue("Expected test points on row y=$y", xs.size > 150)
                events.clear()
                trayNode.performTouchInput {
                    for (x in xs) {
                        down(Offset(x, y))
                        advanceEventTime(1L)
                        up()
                        advanceEventTime(1L)
                    }
                }
                assertEquals(
                    "Dead zone in idle strip at row y=$y (expected ${xs.size} hits, got ${events.size})",
                    xs.size,
                    events.size,
                )
            }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun wordsStripFillsRowHeightAndDividerGaps() {
        val picked = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                VibeKeyboardTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    shift = ShiftState.Off,
                    accent = AccentState.Off,
                    enterIsAction = false,
                    hasSelection = false,
                    hasText = true,
                    words = WordStrip("pape", known = false, suggestions = listOf("paper", "papers", "paperback")),
                    clipboardEnabled = true,
                    freshClip = null,
                    clips = emptyList(),
                    confirmEraseRecent = false,
                    onType = {},
                    onSpace = {},
                    onDelete = {},
                    onEnter = {},
                    onToggleShift = {},
                    onToggleAccent = {},
                    onToggleSymbols = {},
                    onSwitchLanguage = {},
                    onWord = { picked.add(it) },
                    onEdit = {},
                    onPasteFresh = {},
                    onToggleClipboard = {},
                    onPasteClip = {},
                    onTogglePin = {},
                    onEraseRecentClick = {},
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val trayNode = composeRule.onNodeWithTag("tray")
        val trayBounds = trayNode.fetchSemanticsNode().boundsInRoot
        val w1 = composeRule.onNodeWithContentDescription("Write papers").fetchSemanticsNode().boundsInRoot
        val w0 = composeRule.onNodeWithContentDescription("Write paper").fetchSemanticsNode().boundsInRoot
        val w2 = composeRule.onNodeWithContentDescription("Write paperback").fetchSemanticsNode().boundsInRoot

        // Touch targets must meet seamlessly across both WordRules.
        assertEquals(w1.right, w0.left, 1f)
        assertEquals(w0.right, w2.left, 1f)

        val leftX = w1.left - trayBounds.left + 1f
        val rightX = w2.right - trayBounds.left - 1f
        val xs = buildRangeCoords(leftX, rightX, 2f * densityPx)
        val y = w0.center.y - trayBounds.top
        composeRule.mainClock.autoAdvance = false
        try {
            picked.clear()
            trayNode.performTouchInput {
                for (x in xs) {
                    down(Offset(x, y))
                    advanceEventTime(1L)
                    up()
                    advanceEventTime(1L)
                }
            }
            assertEquals(
                "Dead zone in WordsStrip (expected ${xs.size} hits, got ${picked.size})",
                xs.size,
                picked.size,
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        assertEquals(setOf("paper", "papers", "paperback"), picked.toSet())
    }

    @Test
    fun captionBarInsetKeepsAllLetterKeysAboveBottom48Dp() {
        var hostView: View? = null
        var densityPx = 3f
        composeRule.setContent {
            hostView = LocalView.current
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                VibeKeyboardTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    shift = ShiftState.Off,
                    accent = AccentState.Off,
                    enterIsAction = true,
                    hasSelection = false,
                    hasText = false,
                    words = null,
                    clipboardEnabled = true,
                    freshClip = sampleClip,
                    clips = listOf(sampleClip),
                    confirmEraseRecent = false,
                    onType = {},
                    onSpace = {},
                    onDelete = {},
                    onEnter = {},
                    onToggleShift = {},
                    onToggleAccent = {},
                    onToggleSymbols = {},
                    onSwitchLanguage = {},
                    onWord = {},
                    onEdit = {},
                    onPasteFresh = {},
                    onToggleClipboard = {},
                    onPasteClip = {},
                    onTogglePin = {},
                    onEraseRecentClick = {},
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = null,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val zeroHeight = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height
        val zeroAreaBottom = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA).fetchSemanticsNode().boundsInRoot.bottom
        val zeroTrayBottom = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.bottom
        assertEquals("Without insets, key area reaches tray bottom", zeroTrayBottom, zeroAreaBottom, 1f)

        val captionPx = (48f * densityPx).toInt()
        composeRule.runOnIdle {
            val insets = AndroidWindowInsets.Builder()
                .setInsets(AndroidWindowInsets.Type.captionBar(), AndroidInsets.of(0, 0, 0, captionPx))
                .setVisible(AndroidWindowInsets.Type.captionBar(), true)
                .setInsets(AndroidWindowInsets.Type.navigationBars(), AndroidInsets.NONE)
                .setVisible(AndroidWindowInsets.Type.navigationBars(), false)
                .build()
            hostView!!.dispatchApplyWindowInsets(insets)
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        val areaBounds = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA).fetchSemanticsNode().boundsInRoot
        val captionTop = trayBounds.bottom - captionPx

        assertEquals(
            "Tray height must grow by (48 - KeyboardLow) dp under 48 dp captionBar",
            zeroHeight + (48f - Grid.KeyboardLow.value) * densityPx,
            trayBounds.height,
            1.5f,
        )
        assertTrue(
            "KeyHitArea bottom (${areaBounds.bottom}) must not enter bottom 48 dp captionBar (top=$captionTop)",
            areaBounds.bottom <= captionTop + 0.5f,
        )

        val expectedKeys = expectedTrayKeys(
            language = KeyboardLanguage.English,
            multiLanguage = true,
            nextLanguage = KeyboardLanguage.Greek,
            layer = KeyboardLayer.Letters,
        )
        for ((desc, _) in expectedKeys) {
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Key '$desc' bottom (${b.bottom}) intersects bottom 48 dp captionBar (top=$captionTop)",
                b.bottom <= captionTop + 0.5f,
            )
        }
    }

    @Test
    fun captionBarInsetKeepsAllNumericKeysAboveBottom48Dp() {
        var hostView: View? = null
        var densityPx = 3f
        composeRule.setContent {
            hostView = LocalView.current
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = InputMode.Number,
                    allowDecimal = true,
                    allowSigned = true,
                    enterIsAction = true,
                    onDigit = {},
                    onErase = {},
                    onEnter = {},
                    clipboardEnabled = true,
                    freshClip = sampleClip,
                    clips = listOf(sampleClip),
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = null,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val zeroHeight = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height
        val captionPx = (48f * densityPx).toInt()
        composeRule.runOnIdle {
            val insets = AndroidWindowInsets.Builder()
                .setInsets(AndroidWindowInsets.Type.captionBar(), AndroidInsets.of(0, 0, 0, captionPx))
                .setVisible(AndroidWindowInsets.Type.captionBar(), true)
                .setInsets(AndroidWindowInsets.Type.navigationBars(), AndroidInsets.NONE)
                .setVisible(AndroidWindowInsets.Type.navigationBars(), false)
                .build()
            hostView!!.dispatchApplyWindowInsets(insets)
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        val areaBounds = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA).fetchSemanticsNode().boundsInRoot
        val captionTop = trayBounds.bottom - captionPx

        assertEquals(
            "Numeric tray height must grow by (48 - KeyboardLow) dp under 48 dp captionBar",
            zeroHeight + (48f - Grid.KeyboardLow.value) * densityPx,
            trayBounds.height,
            1.5f,
        )
        assertTrue(
            "Numeric KeyHitArea bottom (${areaBounds.bottom}) must not enter bottom 48 dp captionBar (top=$captionTop)",
            areaBounds.bottom <= captionTop + 0.5f,
        )

        val expectedDescs = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "Decimal point", "0", "Minus", "Enter", "Erase")
        for (desc in expectedDescs) {
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Numeric key '$desc' bottom (${b.bottom}) intersects bottom 48 dp captionBar (top=$captionTop)",
                b.bottom <= captionTop + 0.5f,
            )
        }
    }

    @Test
    fun clipboardPanelKeepsOwnHandlingWhileBottomRowRoutesNearestKey() {
        var pasted: String? = null
        var pinnedToggled = 0
        var spacePressed = 0
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                VibeKeyboardTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Clipboard,
                    shift = ShiftState.Off,
                    accent = AccentState.Off,
                    enterIsAction = true,
                    hasSelection = false,
                    hasText = true,
                    words = null,
                    clipboardEnabled = true,
                    freshClip = null,
                    clips = listOf(sampleClip),
                    confirmEraseRecent = false,
                    onType = {},
                    onSpace = { spacePressed++ },
                    onDelete = {},
                    onEnter = {},
                    onToggleShift = {},
                    onToggleAccent = {},
                    onToggleSymbols = {},
                    onSwitchLanguage = {},
                    onWord = {},
                    onEdit = {},
                    onPasteFresh = {},
                    onToggleClipboard = {},
                    onPasteClip = { pasted = it.text },
                    onTogglePin = { pinnedToggled++ },
                    onEraseRecentClick = {},
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        // Tapping clip row pastes; tapping pin toggle toggles pin.
        composeRule.onNodeWithContentDescription("Paste Brick Lane 91").performTouchInput {
            down(center)
            up()
        }
        assertEquals("Brick Lane 91", pasted)

        composeRule.onNodeWithContentDescription("Pin clip").performTouchInput {
            down(center)
            up()
        }
        assertEquals(1, pinnedToggled)

        // Tapping the bottom clearance below Space still routes to Space.
        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        val spaceBounds = composeRule.onNodeWithContentDescription("Space, English").fetchSemanticsNode().boundsInRoot
        areaNode.performTouchInput {
            down(Offset(spaceBounds.center.x - areaBounds.left, areaBounds.height - 2f))
            up()
        }
        assertEquals(1, spacePressed)
    }

    @Test
    fun imeHeightIsTenPercentTallerThanBaseline() {
        var hostView: View? = null
        var densityPx = 3f
        composeRule.setContent {
            hostView = LocalView.current
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                VibeKeyboardTray(
                    language = KeyboardLanguage.English,
                    multiLanguage = true,
                    nextLanguage = KeyboardLanguage.Greek,
                    layer = KeyboardLayer.Letters,
                    shift = ShiftState.Off,
                    accent = AccentState.Off,
                    enterIsAction = true,
                    hasSelection = false,
                    hasText = true,
                    words = null,
                    clipboardEnabled = true,
                    freshClip = sampleClip,
                    clips = listOf(sampleClip),
                    confirmEraseRecent = false,
                    onType = {},
                    onSpace = {},
                    onDelete = {},
                    onEnter = {},
                    onToggleShift = {},
                    onToggleAccent = {},
                    onToggleSymbols = {},
                    onSwitchLanguage = {},
                    onWord = {},
                    onEdit = {},
                    onPasteFresh = {},
                    onToggleClipboard = {},
                    onPasteClip = {},
                    onTogglePin = {},
                    onEraseRecentClick = {},
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = null,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        // Previous live IME height at Grid.KeyboardLow (22 dp):
        // 5 (TopPad) + 44 (Strip) + 8 (gap) + (48*3 + 8*2) + 8 (gap) + 48 (row 4) + 22 = 295 dp.
        val baselineImeDp = 295f
        val measuredImeDp = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height / densityPx
        assertEquals(
            "Live IME height (${measuredImeDp}dp) must be +10% of ${baselineImeDp}dp within 1 dp",
            baselineImeDp * 1.10f,
            measuredImeDp,
            1.0f,
        )

        // Every typing key is now 58 dp tall (+10 dp over 48 dp).
        val qHeightDp = composeRule.onNodeWithContentDescription("q").fetchSemanticsNode().boundsInRoot.height / densityPx
        assertEquals("Letter key height must be 58 dp", 58f, qHeightDp, 0.5f)

        // With a 24 dp gesture navigation bar inset: previous height was 297 dp -> +10% = 326.7 dp.
        val navPx = (24f * densityPx).toInt()
        composeRule.runOnIdle {
            val insets = AndroidWindowInsets.Builder()
                .setInsets(AndroidWindowInsets.Type.navigationBars(), AndroidInsets.of(0, 0, 0, navPx))
                .setVisible(AndroidWindowInsets.Type.navigationBars(), true)
                .build()
            hostView!!.dispatchApplyWindowInsets(insets)
        }
        composeRule.waitForIdle()

        val baselineWithGestureBarDp = 297f
        val measuredWithGestureBarDp =
            composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height / densityPx
        assertEquals(
            "Live IME height with 24 dp gesture bar (${measuredWithGestureBarDp}dp) must be +10% within 1 dp",
            baselineWithGestureBarDp * 1.10f,
            measuredWithGestureBarDp,
            1.0f,
        )
    }

    @Test
    fun numericKeyboardPortraitHeightIsTenPercentTallerThanBaseline() {
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = InputMode.Number,
                    allowDecimal = false,
                    allowSigned = false,
                    enterIsAction = true,
                    onDigit = {},
                    onErase = {},
                    onEnter = {},
                    clipboardEnabled = false,
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        // Previous portrait PIN numeric height: 16 + 68*5 + 9*4 + 22 = 414 dp -> +10% = 455.4 dp.
        val baselineNumericDp = 414f
        val measuredNumericDp =
            composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot.height / densityPx
        assertEquals(
            "NumericKeyboard portrait height (${measuredNumericDp}dp) must be +10% of ${baselineNumericDp}dp within 1 dp",
            baselineNumericDp * 1.10f,
            measuredNumericDp,
            1.0f,
        )
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesEnglishLetters() {
        verifyOutermostKeysTouchEdges(
            language = KeyboardLanguage.English,
            layer = KeyboardLayer.Letters,
            rowEdgePairs = listOf(
                "q" to "p",
                "a" to "l",
                "Shift" to "Erase",
                "Numbers and symbols" to "Enter",
            ),
        )
        // Row 2 is set in half a key (AOSP rows_qwerty.xml): its keys are as wide as row 1's, and
        // the touch boxes of 'a' and 'l' take the indent out to the screen edges (AOSP
        // Key.markAsLeftEdge/markAsRightEdge), so they are half a key plus half a gap wider.
        fun width(desc: String) = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot.width
        val qWidth = width("q")
        val sWidth = width("s")
        val gap = composeRule.onNodeWithContentDescription("w").fetchSemanticsNode().boundsInRoot.left -
            composeRule.onNodeWithContentDescription("q").fetchSemanticsNode().boundsInRoot.right
        assertEquals("Row-2 's' must be as wide as row-1 'q'", qWidth, sWidth, 1.5f)
        val edgeBox = sWidth + 0.5f * (sWidth + gap)
        assertEquals("Row-2 'a' touch box must reach the left edge", edgeBox, width("a"), 2f)
        assertEquals("Row-2 'l' touch box must reach the right edge", edgeBox, width("l"), 2f)
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesGreekLetters() {
        verifyOutermostKeysTouchEdges(
            language = KeyboardLanguage.Greek,
            layer = KeyboardLayer.Letters,
            rowEdgePairs = listOf(
                ";" to "π",
                "α" to "Accent",
                "Shift" to "Erase",
                "Numbers and symbols" to "Enter",
            ),
        )
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesSymbolsAndSymbolsMore() {
        verifyOutermostKeysTouchEdges(
            language = KeyboardLanguage.English,
            layer = KeyboardLayer.Symbols,
            rowEdgePairs = listOf(
                "1" to "0",
                "@" to "/",
                "More symbols" to "Erase",
                "Letters" to "Enter",
            ),
        )
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesSymbolsMore() {
        verifyOutermostKeysTouchEdges(
            language = KeyboardLanguage.English,
            layer = KeyboardLayer.SymbolsMore,
            rowEdgePairs = listOf(
                "~" to ">",
                "£" to "\\",
                "Numbers and symbols" to "Erase",
                "Letters" to "Enter",
            ),
        )
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesNumericAndPhone() {
        verifyNumericOutermostKeysTouchEdges(
            inputMode = InputMode.Number,
            allowDecimal = true,
            allowSigned = true,
            rowEdgePairs = listOf(
                "1" to "3",
                "4" to "6",
                "7" to "9",
                "Decimal point" to "Minus",
                "Enter" to "Erase",
            ),
        )
    }

    @Test
    fun everyRowOutermostKeysTouchScreenEdgesPhone() {
        verifyNumericOutermostKeysTouchEdges(
            inputMode = InputMode.Phone,
            allowDecimal = false,
            allowSigned = false,
            rowEdgePairs = listOf(
                "1" to "3",
                "4" to "6",
                "7" to "9",
                "Plus" to "Minus",
                "Enter" to "Erase",
            ),
        )
    }

    private fun verifyOutermostKeysTouchEdges(
        language: KeyboardLanguage,
        layer: KeyboardLayer,
        rowEdgePairs: List<Pair<String, String>>,
    ) {
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TestHitboxTray(
                    language = language,
                    multiLanguage = true,
                    nextLanguage = if (language == KeyboardLanguage.English) KeyboardLanguage.Greek else KeyboardLanguage.English,
                    layer = layer,
                    onEvent = {},
                )
            }
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        assertEquals("Tray must start at x = 0", 0f, trayBounds.left, 0.5f)
        for ((leftDesc, rightDesc) in rowEdgePairs) {
            val leftBounds = composeRule.onNodeWithContentDescription(leftDesc).fetchSemanticsNode().boundsInRoot
            val rightBounds = composeRule.onNodeWithContentDescription(rightDesc).fetchSemanticsNode().boundsInRoot
            assertEquals("Key '$leftDesc' must touch x = 0", 0f, leftBounds.left, 0.5f)
            assertEquals(
                "Key '$rightDesc' must touch x = width (${trayBounds.width})",
                trayBounds.width,
                rightBounds.right,
                0.5f,
            )
        }
    }

    private fun verifyNumericOutermostKeysTouchEdges(
        inputMode: InputMode,
        allowDecimal: Boolean,
        allowSigned: Boolean,
        rowEdgePairs: List<Pair<String, String>>,
    ) {
        composeRule.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = inputMode,
                    allowDecimal = allowDecimal,
                    allowSigned = allowSigned,
                    enterIsAction = true,
                    onDigit = {},
                    onErase = {},
                    onEnter = {},
                    clipboardEnabled = true,
                    freshClip = sampleClip,
                    clips = listOf(sampleClip),
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        assertEquals("Numeric tray must start at x = 0", 0f, trayBounds.left, 0.5f)
        for ((leftDesc, rightDesc) in rowEdgePairs) {
            val leftBounds = composeRule.onNodeWithContentDescription(leftDesc).fetchSemanticsNode().boundsInRoot
            val rightBounds = composeRule.onNodeWithContentDescription(rightDesc).fetchSemanticsNode().boundsInRoot
            assertEquals("Numeric key '$leftDesc' must touch x = 0", 0f, leftBounds.left, 0.5f)
            assertEquals(
                "Numeric key '$rightDesc' must touch x = width (${trayBounds.width})",
                trayBounds.width,
                rightBounds.right,
                0.5f,
            )
        }
    }

    private fun verifyTrayDenseGrid(
        language: KeyboardLanguage,
        multiLanguage: Boolean,
        nextLanguage: KeyboardLanguage,
        layer: KeyboardLayer,
    ) {
        val fired = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TestHitboxTray(
                    language = language,
                    multiLanguage = multiLanguage,
                    nextLanguage = nextLanguage,
                    layer = layer,
                    onEvent = { fired.add(it) },
                )
            }
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot

        // Verify KeyHitArea extends flush to tray side edges, tray bottom edge, and half the gap
        // below the top strip.
        assertEquals("Key area left must reach tray left edge", trayBounds.left, areaBounds.left, 1f)
        assertEquals("Key area right must reach tray right edge", trayBounds.right, areaBounds.right, 1f)
        assertEquals("Key area bottom must reach tray bottom edge", trayBounds.bottom, areaBounds.bottom, 1f)
        val stripBottom = trayBounds.top + (VibeKeyboardMetrics.TopPad.value + VibeKeyboardMetrics.StripHeight.value) * densityPx
        val expectedAreaTop = stripBottom + (VibeKeyboardMetrics.RowGap.value * 0.5f) * densityPx
        assertEquals("Key area top must sit half the gap below top strip", expectedAreaTop, areaBounds.top, 1.5f)

        val expectedKeys = expectedTrayKeys(language, multiLanguage, nextLanguage, layer)
        sweepAndVerifyDenseGrid(
            areaNode = areaNode,
            areaBounds = areaBounds,
            trayBounds = trayBounds,
            expectedKeys = expectedKeys,
            densityPx = densityPx,
            fired = fired,
        )
    }

    private fun verifyNumericDenseGrid(
        inputMode: InputMode,
        allowDecimal: Boolean,
        allowSigned: Boolean,
        clipboardEnabled: Boolean,
    ) {
        val fired = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                NumericKeyboard(
                    inputMode = inputMode,
                    allowDecimal = allowDecimal,
                    allowSigned = allowSigned,
                    enterIsAction = true,
                    onDigit = { fired.add(it) },
                    onErase = { fired.add("Erase") },
                    onEnter = { fired.add("Enter") },
                    clipboardEnabled = clipboardEnabled,
                    freshClip = if (clipboardEnabled) sampleClip else null,
                    clips = if (clipboardEnabled) listOf(sampleClip) else emptyList(),
                    modifier = Modifier.testTag("tray"),
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        composeRule.waitForIdle()

        val trayBounds = composeRule.onNodeWithTag("tray").fetchSemanticsNode().boundsInRoot
        val areaNode = composeRule.onNodeWithTag(VibeKeyboardTags.KEY_AREA)
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot

        assertEquals("Numeric key area left must reach tray left edge", trayBounds.left, areaBounds.left, 1f)
        assertEquals("Numeric key area right must reach tray right edge", trayBounds.right, areaBounds.right, 1f)
        assertEquals("Numeric key area bottom must reach tray bottom edge", trayBounds.bottom, areaBounds.bottom, 1f)

        val expectedKeys = buildList {
            for (d in 1..9) add(d.toString() to d.toString())
            InputPolicy.numericRow4Left(inputMode, allowDecimal)?.let { sym ->
                val desc = when (sym) {
                    "." -> "Decimal point"
                    "+" -> "Plus"
                    else -> sym
                }
                add(desc to sym)
            }
            add("0" to "0")
            InputPolicy.numericRow4Right(inputMode, allowSigned)?.let { sym ->
                val desc = if (sym == "-") "Minus" else sym
                add(desc to sym)
            }
            add("Enter" to "Enter")
            add("Erase" to "Erase")
        }

        sweepAndVerifyDenseGrid(
            areaNode = areaNode,
            areaBounds = areaBounds,
            trayBounds = trayBounds,
            expectedKeys = expectedKeys,
            densityPx = densityPx,
            fired = fired,
        )
    }

    private fun sweepAndVerifyDenseGrid(
        areaNode: androidx.compose.ui.test.SemanticsNodeInteraction,
        areaBounds: androidx.compose.ui.geometry.Rect,
        trayBounds: androidx.compose.ui.geometry.Rect,
        expectedKeys: List<Pair<String, String>>,
        densityPx: Float,
        fired: MutableList<String>,
    ) {
        val descToEvent = LinkedHashMap<String, String>()
        val expectedCounts = HashMap<String, Int>()
        for ((desc, eventId) in expectedKeys) {
            descToEvent[desc] = eventId
            expectedCounts[desc] = (expectedCounts[desc] ?: 0) + 1
        }

        val keyRects = ArrayList<Pair<String, KeyBoundsRect>>()
        for ((desc, eventId) in descToEvent) {
            val nodes = composeRule.onAllNodesWithContentDescription(desc).fetchSemanticsNodes()
            assertEquals(
                "Unexpected semantics node count for key '$desc'",
                expectedCounts[desc],
                nodes.size,
            )
            for (node in nodes) {
                val b = node.boundsInRoot
                keyRects.add(
                    eventId to KeyBoundsRect(
                        left = b.left - areaBounds.left,
                        top = b.top - areaBounds.top,
                        right = b.right - areaBounds.left,
                        bottom = b.bottom - areaBounds.top,
                    ),
                )
            }
        }

        val stepPx = 2f * densityPx
        val xs = buildGridCoords(areaBounds.width, stepPx)
        val ys = buildGridCoords(areaBounds.height, stepPx)
        val hitCounts = HashMap<String, Int>()

        composeRule.mainClock.autoAdvance = false
        try {
            for (y in ys) {
                if (xs.isEmpty()) continue
                fired.clear()
                areaNode.performTouchInput {
                    for (x in xs) {
                        down(Offset(x, y))
                        advanceEventTime(1L)
                        up()
                        advanceEventTime(1L)
                    }
                }
                assertEquals(
                    "Row y=$y: expected ${xs.size} key events, got ${fired.size}",
                    xs.size,
                    fired.size,
                )
                for (i in xs.indices) {
                    val x = xs[i]
                    val actual = fired[i]
                    val allowed = nearestCandidates(keyRects, x, y)
                    assertTrue(
                        "At ($x, $y): got '$actual', expected one of $allowed",
                        actual in allowed,
                    )
                    hitCounts[actual] = (hitCounts[actual] ?: 0) + 1
                }
            }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }

        for ((_, eventId) in expectedKeys) {
            assertTrue("Key '$eventId' was never hit in dense grid sweep", (hitCounts[eventId] ?: 0) > 0)
        }
    }

    private fun expectedTrayKeys(
        language: KeyboardLanguage,
        multiLanguage: Boolean,
        nextLanguage: KeyboardLanguage,
        layer: KeyboardLayer,
    ): List<Pair<String, String>> = buildList {
        when (layer) {
            KeyboardLayer.Symbols -> {
                val rows = KeyboardLayouts.SYMBOLS_ROWS
                rows[0].forEach { add(it.toString() to it.toString()) }
                rows[1].forEach { add(it.toString() to it.toString()) }
                add("More symbols" to "SymbolsMore")
                rows[2].forEach { add(it.toString() to it.toString()) }
                add("Erase" to "Erase")
            }
            KeyboardLayer.SymbolsMore -> {
                val rows = KeyboardLayouts.SYMBOLS_MORE_ROWS
                rows[0].forEach { add(it.toString() to it.toString()) }
                rows[1].forEach { add(it.toString() to it.toString()) }
                add("Numbers and symbols" to "SymbolsMore")
                rows[2].forEach { add(it.toString() to it.toString()) }
                add("Erase" to "Erase")
            }
            KeyboardLayer.Letters -> {
                val rows = language.rows
                rows[0].forEach { add(it.toString() to it.toString()) }
                rows[1].forEach { add(it.toString() to it.toString()) }
                if (language == KeyboardLanguage.Greek) {
                    add("Accent" to "Accent")
                }
                add("Shift" to "Shift")
                rows[2].forEach { add(it.toString() to it.toString()) }
                add("Erase" to "Erase")
            }
            KeyboardLayer.Clipboard -> Unit
        }
        val isSymbols = layer == KeyboardLayer.Symbols || layer == KeyboardLayer.SymbolsMore
        add((if (isSymbols) "Letters" else "Numbers and symbols") to "Symbols")
        if (multiLanguage) {
            add("Switch to ${nextLanguage.nativeName}" to "Lang")
        }
        add("," to ",")
        add((if (multiLanguage) "Space, ${language.nativeName}" else "Space") to "Space")
        add("." to ".")
        add("Enter" to "Enter")
    }

    @androidx.compose.runtime.Composable
    private fun TestHitboxTray(
        language: KeyboardLanguage,
        multiLanguage: Boolean,
        nextLanguage: KeyboardLanguage,
        layer: KeyboardLayer,
        onEvent: (String) -> Unit,
    ) {
        VibeTheme {
            VibeKeyboardTray(
                language = language,
                multiLanguage = multiLanguage,
                nextLanguage = nextLanguage,
                layer = layer,
                shift = ShiftState.Off,
                accent = AccentState.Off,
                enterIsAction = true,
                hasSelection = false,
                hasText = true,
                words = null,
                clipboardEnabled = true,
                freshClip = sampleClip,
                clips = listOf(sampleClip),
                confirmEraseRecent = false,
                onType = { onEvent(it) },
                onSpace = { onEvent("Space") },
                onDelete = { onEvent("Erase") },
                onEnter = { onEvent("Enter") },
                onToggleShift = { onEvent("Shift") },
                onToggleAccent = { onEvent("Accent") },
                onToggleSymbols = { onEvent("Symbols") },
                onToggleSymbolsMore = { onEvent("SymbolsMore") },
                onSwitchLanguage = { onEvent("Lang") },
                onWord = {},
                onEdit = {},
                onPasteFresh = {},
                onToggleClipboard = {},
                onPasteClip = {},
                onTogglePin = {},
                onEraseRecentClick = {},
                modifier = Modifier.testTag("tray"),
                bottomClearance = Grid.KeyboardLow,
                formatClock = ::utcClock,
            )
        }
    }

    private fun buildGridCoords(extentPx: Float, stepPx: Float): List<Float> =
        buildRangeCoords(0f, (extentPx - 1f).coerceAtLeast(0f), stepPx)

    private fun buildRangeCoords(startPx: Float, endPx: Float, stepPx: Float): List<Float> {
        val out = ArrayList<Float>()
        var c = startPx
        while (c < endPx - 0.5f) {
            out.add(c)
            c += stepPx
        }
        if (out.isEmpty() || abs(out.last() - endPx) > 0.5f) {
            out.add(endPx)
        }
        return out
    }

    private fun nearestCandidates(
        keys: List<Pair<String, KeyBoundsRect>>,
        x: Float,
        y: Float,
    ): Set<String> {
        val rects = keys.map { it.second }
        val bestIdx = KeyHitSpec.findNearestIndex(rects, x, y)
        val bestRect = rects[bestIdx]
        val bestRectDistSq = KeyHitSpec.rectDistanceSquared(bestRect, x, y)
        val bestCenterDistSq = KeyHitSpec.centerDistanceSquared(bestRect, x, y)
        val rectEps = 1e-3f * maxOf(1f, bestRectDistSq)
        val centerEps = 1e-3f * maxOf(1f, bestCenterDistSq)
        return keys.filter { (_, r) ->
            val rd = KeyHitSpec.rectDistanceSquared(r, x, y)
            val cd = KeyHitSpec.centerDistanceSquared(r, x, y)
            abs(rd - bestRectDistSq) <= rectEps && abs(cd - bestCenterDistSq) <= centerEps
        }.mapTo(LinkedHashSet()) { it.first }
    }
}
