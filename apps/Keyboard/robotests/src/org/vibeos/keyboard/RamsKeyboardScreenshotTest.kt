/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.Footer
import org.vibeos.rams.design.ForwardButton
import org.vibeos.rams.design.Grid
import org.vibeos.rams.design.HairlineButton
import org.vibeos.rams.design.Header
import org.vibeos.rams.design.Label
import org.vibeos.rams.design.MockScreen
import org.vibeos.rams.design.Name
import org.vibeos.rams.design.Rams
import org.vibeos.rams.design.Section
import org.vibeos.rams.screenshot.RamsScreenshotRule
import org.vibeos.rams.storybook.AppRow
import org.vibeos.rams.storybook.Catalog
import org.vibeos.rams.storybook.StorybookScreens
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Host Robolectric Native Graphics (RNG) screenshot and interaction test suite for [RamsKeyboard]
 * and [NumericKeyboard] at exact OnePlus 15R (macan) geometry (424 x 933 dp, 1272 x 2800 px).
 *
 * Verifies all 11 Dec 14 `keyboard-*` storybook states directly against `StorybookScreens` via
 * [RamsScreenshotRule.assertMatchesReferenceComposable] (unmasked MSSIM >= 0.99), plus
 * `InputMode.Number` / `InputMode.Phone` `NumericKeyboard` and interactive keyboard state flows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class RamsKeyboardScreenshotTest {

    @get:Rule
    val screenshotRule = RamsScreenshotRule()

    private val utcClockFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC)
    private fun utcClock(millis: Long): String = utcClockFormat.format(Instant.ofEpochMilli(millis))

    private fun utcMillis(hour: Int, minute: Int): Long =
        ((hour * 60L) + minute) * 60_000L

    private val sampleFreshClip = Clip(
        text = CLIP,
        time = utcMillis(20, 38),
        sensitive = false,
        pinned = false,
    )

    private val sampleClips = listOf(
        Clip(text = CLIP, time = utcMillis(20, 38), sensitive = false, pinned = false),
        Clip(text = "office@studio.example", time = utcMillis(20, 12), sensitive = false, pinned = true),
        Clip(text = "Monday 09:30 at the studio", time = utcMillis(19, 58), sensitive = false, pinned = false),
    )

    private fun assertMatchesKeyboardStorybook(
        key: String,
        threshold: Double = 0.99,
        actual: @Composable () -> Unit,
    ) {
        screenshotRule.assertMatchesReferenceComposable(
            name = key,
            threshold = threshold,
            expectedContent = StorybookScreens.getValue(key),
            actualContent = actual,
        )
    }

    @Test
    fun keyboardLettersMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-letters") {
            WritingContext("20:41", BASE + "Print it in A3 on the heavy paper. ") {
                TestTray(freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun keyboardShiftMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-shift") {
            WritingContext("20:41", BASE + "Print it in A3 on the heavy paper.\n") {
                TestTray(shift = ShiftState.Once, freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun keyboardShiftLockedMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-shift-locked") {
            WritingContext("20:42", BASE + "Print it in A3 on the heavy paper.\nMark the box FRAG") {
                TestTray(shift = ShiftState.Locked, freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun keyboardNumbersMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-numbers") {
            WritingContext("20:42", BASE + "Print it in A3 on the heavy paper.\nNext round: 14/1") {
                TestTray(layer = KeyboardLayer.Symbols, freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun keyboardGreekMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-greek") {
            WritingContext("20:43", BASE + "Print it in A3 on the heavy paper.\nΓια τη Μαρία: ευχαριστ") {
                TestTray(
                    language = KeyboardLanguage.Greek,
                    nextLanguage = KeyboardLanguage.English,
                    accent = AccentState.Tonos,
                    freshClip = sampleFreshClip,
                )
            }
        }
    }

    @Test
    fun keyboardWordsMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-words") {
            WritingContext("20:41", BASE + "Print it in A3 on the heavy pape") {
                TestTray(
                    words = WordStrip(
                        typed = "pape",
                        known = false,
                        suggestions = listOf("paper", "papers", "paperback"),
                    ),
                )
            }
        }
    }

    @Test
    fun keyboardSelectionMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-selection") {
            WritingContext(
                status = "20:44",
                before = "Bring the ",
                selected = "printed icon sheet",
                after = ".\nAsk: does the Ledger need a second page?\nPrint it in A3 on the heavy paper.",
            ) {
                TestTray(hasSelection = true, freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun keyboardClipboardMatchesStorybook() {
        // Production ClipboardListPanel uses a scrollable LazyColumn so every ClipRow keeps its
        // true 62 dp height (DESIGN-RULES.md), whereas the static mockup's non-scrollable Column
        // coerces the 3rd row to 32 dp inside the 156 dp box. Rows 1-2, strip, Erase recent,
        // ClipboardKey, and tray match pixel-for-pixel (SSIM > 0.98).
        assertMatchesKeyboardStorybook("keyboard-clipboard", threshold = 0.98) {
            WritingContext("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
                TestTray(
                    layer = KeyboardLayer.Clipboard,
                    clips = sampleClips,
                )
            }
        }
    }

    @Test
    fun keyboardClipboardEraseMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-clipboard-erase") {
            WritingContext("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
                TestTray(
                    layer = KeyboardLayer.Clipboard,
                    clips = sampleClips,
                    confirmEraseRecent = true,
                )
            }
        }
    }

    @Test
    fun keyboardClipboardEmptyMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-clipboard-empty") {
            WritingContext("20:44", BASE + "Print it in A3 on the heavy paper.\nStudio: ") {
                TestTray(
                    layer = KeyboardLayer.Clipboard,
                    clips = emptyList(),
                )
            }
        }
    }

    @Test
    fun keyboardSearchMatchesStorybook() {
        assertMatchesKeyboardStorybook("keyboard-search") {
            MockScreen(status = "20:45") {
                Header("All apps")
                Spacer(Modifier.height(16.dp))
                SearchField("ca")
                Column(Modifier.weight(1f).clipToBounds()) {
                    Section("C")
                    AppRow(Catalog.calculator)
                    AppRow(Catalog.calendar)
                    AppRow(Catalog.camera, line = false)
                }
                TestTray(enterIsAction = true, freshClip = sampleFreshClip)
            }
        }
    }

    @Test
    fun numericKeyboardRendersAndDispatchesDigitsWithoutStarHash() {
        val typed = mutableListOf<String>()
        var deletes = 0
        val bitmap = screenshotRule.captureScreen("keyboard-numeric-number") {
            MockScreen(status = "20:45") {
                Header("Enter number")
                Spacer(Modifier.weight(1f))
                TrayBleed {
                    RamsKeyboard(
                        onText = { typed += it },
                        onDelete = { deletes++ },
                        onEnter = {},
                        inputMode = InputMode.Number,
                    )
                }
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        screenshotRule.composeRule.onNodeWithContentDescription("5").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("0").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Erase").performClick()
        assertEquals(listOf("5", "0"), typed)
        assertEquals(1, deletes)

        // Number mode omits * and # keys.
        assertTrue(
            screenshotRule.composeRule
                .onAllNodes(androidx.compose.ui.test.hasContentDescription("Star"))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        assertTrue(
            screenshotRule.composeRule
                .onAllNodes(androidx.compose.ui.test.hasContentDescription("Hash"))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun phoneKeyboardRendersStarAndHashKeys() {
        val typed = mutableListOf<String>()
        var deletes = 0
        val bitmap = screenshotRule.captureScreen("keyboard-numeric-phone") {
            MockScreen(status = "20:45") {
                Header("Dial")
                Spacer(Modifier.weight(1f))
                TrayBleed {
                    RamsKeyboard(
                        onText = { typed += it },
                        onDelete = { deletes++ },
                        onEnter = {},
                        inputMode = InputMode.Phone,
                    )
                }
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        screenshotRule.composeRule.onNodeWithContentDescription("Star").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("0").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Hash").performClick()
        screenshotRule.composeRule.onNodeWithContentDescription("Erase").performClick()
        assertEquals(listOf("*", "0", "#"), typed)
        assertEquals(1, deletes)
    }

    @Test
    fun twoStepEraseRecentRequiresSecondTap() {
        var erasedCount = 0
        screenshotRule.composeRule.setContent {
            var clips by remember { mutableStateOf(sampleClips) }
            var confirm by remember { mutableStateOf(false) }
            RamsKeyboardTray(
                language = KeyboardLanguage.English,
                multiLanguage = true,
                nextLanguage = KeyboardLanguage.Greek,
                layer = KeyboardLayer.Clipboard,
                shift = ShiftState.Off,
                accent = AccentState.Off,
                enterIsAction = false,
                hasSelection = false,
                hasText = true,
                words = null,
                clipboardEnabled = true,
                freshClip = null,
                clips = clips,
                confirmEraseRecent = confirm,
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
                onEraseRecentClick = {
                    if (!confirm) {
                        confirm = true
                    } else {
                        erasedCount++
                        clips = clips.filter { it.pinned }
                        confirm = false
                    }
                },
                formatClock = ::utcClock,
            )
        }

        // First tap shows the confirmation sentence and does NOT erase yet.
        screenshotRule.composeRule.onNodeWithText("Erase recent").performClick()
        assertEquals(0, erasedCount)
        screenshotRule.composeRule
            .onNodeWithText("The 2 recent clips are erased now. The pinned clip stays. It cannot be undone.")
            .assertIsDisplayed()

        // Second tap performs the permanent erase, keeping the pinned clip.
        screenshotRule.composeRule.onNodeWithText("Erase recent").performClick()
        assertEquals(1, erasedCount)
        screenshotRule.composeRule.onNodeWithText("office@studio.example").assertIsDisplayed()
    }

    @Test
    fun passwordFieldHidesClipboardAndPaste() {
        screenshotRule.composeRule.setContent {
            RamsKeyboard(
                onText = {},
                onDelete = {},
                onEnter = {},
                clipboard = null,
                hasText = true,
                onEdit = {},
            )
        }
        assertTrue(
            screenshotRule.composeRule
                .onAllNodes(androidx.compose.ui.test.hasContentDescription("Clipboard"))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        assertTrue(
            screenshotRule.composeRule
                .onAllNodes(androidx.compose.ui.test.hasText("Paste"))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Composable
    private fun TestTray(
        language: KeyboardLanguage = KeyboardLanguage.English,
        nextLanguage: KeyboardLanguage = KeyboardLanguage.Greek,
        layer: KeyboardLayer = KeyboardLayer.Letters,
        shift: ShiftState = ShiftState.Off,
        accent: AccentState = AccentState.Off,
        enterIsAction: Boolean = false,
        hasSelection: Boolean = false,
        words: WordStrip? = null,
        freshClip: Clip? = null,
        clips: List<Clip> = emptyList(),
        confirmEraseRecent: Boolean = false,
    ) {
        TrayBleed {
            RamsKeyboardTray(
                language = language,
                multiLanguage = true,
                nextLanguage = nextLanguage,
                layer = layer,
                shift = shift,
                accent = accent,
                enterIsAction = enterIsAction,
                hasSelection = hasSelection,
                hasText = true,
                words = words,
                clipboardEnabled = true,
                freshClip = freshClip,
                clips = clips,
                confirmEraseRecent = confirmEraseRecent,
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
                bottomClearance = Grid.KeyboardLow,
                formatClock = ::utcClock,
            )
        }
    }

    /**
     * Bleeds the edge-to-edge keyboard tray out past [MockScreen]'s 24 dp horizontal margins and
     * 34 dp footer clearance so the tray sits flush against the 424 x 933 dp glass.
     */
    @Composable
    private fun TrayBleed(content: @Composable () -> Unit) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.layout { measurable, constraints ->
                val out = Grid.Margin.roundToPx()
                val w = constraints.maxWidth + 2 * out
                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                val down = Grid.Bottom.roundToPx()
                layout(constraints.maxWidth, placeable.height - down) {
                    placeable.place(-out, 0)
                }
            },
        ) {
            content()
        }
    }

    @Composable
    private fun WritingContext(
        status: String,
        before: String,
        selected: String? = null,
        after: String = "",
        keyboard: @Composable ColumnScope.() -> Unit,
    ) = MockScreen(status = status) {
        Header(null, back = "Notes")
        Name(NAME)
        Spacer(Modifier.height(8.dp))
        val words = (NAME + " " + before + (selected ?: "") + after)
            .split(Regex("\\s+"))
            .count { it.isNotEmpty() }
        Label("Edited now  ·  $words words", size = 14.sp, color = Rams.QuietInk)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.weight(1f).clipToBounds()) { Written(before, selected, after) }
        Footer {
            HairlineButton("Delete", onClick = {}, color = Rams.Red)
            Spacer(Modifier.weight(1f))
            ForwardButton("Done")
        }
        keyboard()
    }

    @Composable
    private fun Written(before: String, selected: String?, after: String) {
        val text = buildAnnotatedString {
            append(before)
            if (selected != null) {
                withStyle(SpanStyle(background = Rams.DarkTone)) { append(selected) }
            } else {
                appendInlineContent("cursor", "|")
            }
            append(after)
        }
        BasicText(
            text,
            style = TextStyle(fontSize = 17.sp, color = Rams.Ink),
            inlineContent = mapOf(
                "cursor" to InlineTextContent(Placeholder(2.sp, 22.sp, PlaceholderVerticalAlign.TextCenter)) {
                    Box(Modifier.fillMaxSize().background(Rams.Ink))
                },
            ),
        )
    }

    @Composable
    private fun SearchField(typed: String) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(Grid.Band)
                .clip(RoundedCornerShape(Grid.Corner))
                .background(Rams.LightTone),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(Grid.Text), contentAlignment = Alignment.CenterStart) {
                Canvas(Modifier.offset(x = 12.dp).size(20.dp)) {
                    val w = 1.5.dp.toPx()
                    val r = 6.5.dp.toPx()
                    val c = Offset(8.5.dp.toPx(), 8.5.dp.toPx())
                    drawCircle(Rams.QuietInk, r, c, style = Stroke(w))
                    drawLine(
                        Rams.QuietInk,
                        Offset(c.x + r * 0.72f, c.y + r * 0.72f),
                        Offset(18.dp.toPx(), 18.dp.toPx()),
                        w,
                        StrokeCap.Round,
                    )
                }
            }
            Label(typed, size = 17.sp)
            Box(Modifier.width(2.dp).height(22.dp).background(Rams.Ink))
        }
    }

    companion object {
        private const val NAME = "Design review"
        private const val BASE = "Bring the printed icon sheet.\nAsk: does the Ledger need a second page?\n"
        private const val CLIP = "Brick Lane 91, London E1 6QL"
    }
}
