/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.keyboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibeos.ui.components.HeaderNav
import com.vibeos.ui.components.ScreenHeader
import com.vibeos.ui.components.TextWithCaret
import com.vibeos.ui.components.VibeScreen
import com.vibeos.ui.components.VibeText
import com.vibeos.ui.components.cssBorderInset
import com.vibeos.ui.components.vibeOutline
import com.vibeos.ui.theme.VibeAlpha
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.design.Grid
import org.vibeos.screenshot.VibeScreenshotRule
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Host Robolectric Native Graphics (RNG) screenshot and interaction test suite for [VibeImeKeyboard]
 * and [NumericKeyboard] at exact reference phone geometry (`424 x 933 dp`, `1272 x 2800 px`).
 *
 * Captures the 3 VibeOS v5 keyboard mockup screens (`KeyboardEnglish`, `KeyboardGreek`,
 * `KeyboardSymbols`) using the production [VibeKeyboardTray] composable for offline pixelmatch
 * scoring, renders all non-mockup v5 IME surfaces (shift/caps, Greek accents, SymbolsMore,
 * clipboard, numeric/phone keypad), and verifies end-to-end typing and security invariants.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeKeyboardScreenshotTest {

    @get:Rule
    val screenshotRule = VibeScreenshotRule()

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

    @Test
    fun captureV5KeyboardMockupScreens() {
        val filter = VibeScreenshotRule.requestedV5Screens()
        val outDir = VibeScreenshotRule.resolveV5CaptureDir()
        val specs = listOf(
            V5KeyboardSpec(
                name = "KeyboardEnglish",
                label = "English",
                text = "See you Sunday! I",
                language = KeyboardLanguage.English,
                nextLanguage = KeyboardLanguage.Greek,
                layer = KeyboardLayer.Letters,
                words = WordStrip(typed = "I", known = true, suggestions = listOf("I")),
            ),
            V5KeyboardSpec(
                name = "KeyboardGreek",
                label = "Ελληνικά",
                text = "Τα λέμε την Κυριακή",
                language = KeyboardLanguage.Greek,
                nextLanguage = KeyboardLanguage.English,
                layer = KeyboardLayer.Letters,
                words = WordStrip(typed = "Κυριακή", known = true, suggestions = listOf("Κυριακή")),
            ),
            V5KeyboardSpec(
                name = "KeyboardSymbols",
                label = "Numbers and symbols",
                text = "Dinner at 6:30 @ Mom\u2019s",
                language = KeyboardLanguage.English,
                nextLanguage = KeyboardLanguage.Greek,
                layer = KeyboardLayer.Symbols,
                words = WordStrip(typed = "Mom\u2019s", known = false, suggestions = listOf("Mom\u2019s")),
            ),
        ).filter { filter == null || it.name in filter }

        for (spec in specs) {
            screenshotRule.composeRule.mainClock.autoAdvance = false
            try {
                val bmp = screenshotRule.captureV5Screen(name = spec.name, outputDir = outDir) {
                    VibeTheme {
                        KeyboardMockupDemoFrame(spec)
                    }
                }
                assertEquals(VibeScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
                assertEquals(VibeScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
                bmp.recycle()
            } finally {
                screenshotRule.composeRule.mainClock.autoAdvance = true
            }
        }
    }

    @Test
    fun v5NonMockupKeyboardStatesRenderAtReferenceResolution() {
        val states = listOf<Pair<String, @Composable () -> Unit>>(
            "v5-keyboard-shift-once" to {
                V5ImePreviewFrame("Shift on") {
                    TestTray(shift = ShiftState.Once, freshClip = sampleFreshClip)
                }
            },
            "v5-keyboard-shift-locked" to {
                V5ImePreviewFrame("Caps lock") {
                    TestTray(shift = ShiftState.Locked, freshClip = sampleFreshClip)
                }
            },
            "v5-keyboard-greek-accent" to {
                V5ImePreviewFrame("Ελληνικά (τόνος)") {
                    TestTray(
                        language = KeyboardLanguage.Greek,
                        nextLanguage = KeyboardLanguage.English,
                        accent = AccentState.Tonos,
                        freshClip = sampleFreshClip,
                    )
                }
            },
            "v5-keyboard-symbols-more" to {
                V5ImePreviewFrame("More symbols") {
                    TestTray(layer = KeyboardLayer.SymbolsMore, freshClip = sampleFreshClip)
                }
            },
            "v5-keyboard-words" to {
                V5ImePreviewFrame("Suggestions") {
                    TestTray(
                        words = WordStrip(
                            typed = "pape",
                            known = false,
                            suggestions = listOf("paper", "papers", "paperback"),
                        ),
                    )
                }
            },
            "v5-keyboard-selection" to {
                V5ImePreviewFrame("Selection") {
                    TestTray(hasSelection = true, freshClip = sampleFreshClip)
                }
            },
            "v5-keyboard-clipboard" to {
                V5ImePreviewFrame("Clipboard") {
                    TestTray(layer = KeyboardLayer.Clipboard, clips = sampleClips)
                }
            },
            "v5-keyboard-clipboard-erase" to {
                V5ImePreviewFrame("Erase recent") {
                    TestTray(
                        layer = KeyboardLayer.Clipboard,
                        clips = sampleClips,
                        confirmEraseRecent = true,
                    )
                }
            },
            "v5-keyboard-clipboard-empty" to {
                V5ImePreviewFrame("Clipboard empty") {
                    TestTray(layer = KeyboardLayer.Clipboard, clips = emptyList())
                }
            },
        )
        for ((name, content) in states) {
            val bmp = screenshotRule.captureScreen(name, content = content)
            assertEquals(VibeScreenshotRule.REFERENCE_WIDTH_PX, bmp.width)
            assertEquals(VibeScreenshotRule.REFERENCE_HEIGHT_PX, bmp.height)
            bmp.recycle()
        }
    }

    /**
     * Owner 2026-12-19: shift, ?123, backspace and the language key have no outline. Samples the
     * middle of each key's left and top edges: the background shows there, not a cream line.
     */
    @Test
    fun specialKeysHaveNoOutline() {
        screenshotRule.composeRule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = {},
                    onDelete = {},
                    onEnter = {},
                    clipboard = null,
                    allowCopyCut = false,
                    hasText = false,
                    onEdit = {},
                )
            }
        }
        val r = screenshotRule.composeRule
        val pixels = r.onRoot().captureToImage().toPixelMap()
        for (key in listOf("Shift", "Erase", "Numbers and symbols")) {
            val b = r.onNodeWithContentDescription(key).fetchSemanticsNode().boundsInRoot
            val cx = b.center.x.toInt()
            val cy = b.center.y.toInt()
            for ((x, y) in listOf(b.left.toInt() + 1 to cy, cx to b.top.toInt() + 1)) {
                val c = pixels[x, y]
                assertTrue("$key has an outline at ($x, $y): $c", c.red + c.green + c.blue < 0.3f)
            }
        }
    }

    @Test
    fun numericEraseAndNonActionEnterHaveNoOutline() {
        screenshotRule.composeRule.setContent {
            VibeTheme {
                NumericKeyboard(
                    inputMode = InputMode.Phone,
                    enterIsAction = false,
                    onDigit = {},
                    onErase = {},
                    onEnter = {},
                )
            }
        }
        val r = screenshotRule.composeRule
        val pixels = r.onRoot().captureToImage().toPixelMap()
        val b = r.onNodeWithContentDescription("Erase").fetchSemanticsNode().boundsInRoot
        val cx = b.center.x.toInt()
        val cy = b.center.y.toInt()
        for ((x, y) in listOf(b.left.toInt() + 1 to cy, cx to b.top.toInt() + 1)) {
            val c = pixels[x, y]
            assertTrue("Erase has an outline at ($x, $y): $c", c.red + c.green + c.blue < 0.3f)
        }
    }

    @Test
    fun interactiveComplexPasswordTypesEveryMissingAsciiAndCurrencySymbol() {
        val typed = mutableListOf<String>()
        // End-to-end interactive password entry across Letters -> ?123 -> =\< -> ?123 -> ABC.
        screenshotRule.composeRule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = { typed += it },
                    onDelete = {},
                    onEnter = {},
                    clipboard = null,
                    allowCopyCut = false,
                    hasText = false,
                    onEdit = {},
                )
            }
        }
        val r = screenshotRule.composeRule
        r.onNodeWithContentDescription("p").performClick()
        r.onNodeWithContentDescription("Numbers and symbols").performClick()
        for (ch in listOf("@", "#", "\$", "_", "&", "-", "+", "(", ")", "/", "*", "\"", "'", ":", ";", "!", "?")) {
            r.onNodeWithContentDescription(ch).performClick()
        }
        r.onNodeWithContentDescription("More symbols").performClick()
        for (ch in listOf("~", "`", "|", "<", ">", "£", "€", "^", "=", "{", "}", "\\", "%", "[", "]")) {
            r.onNodeWithContentDescription(ch).performClick()
        }
        // Return to ?123 page via row 3 col 1, type a digit, then return to ABC letters.
        r.onNodeWithContentDescription("Numbers and symbols").performClick()
        r.onNodeWithContentDescription("7").performClick()
        r.onNodeWithContentDescription("Letters").performClick()
        r.onNodeWithContentDescription("z").performClick()

        assertEquals(
            "p@#\$_&-+()/*\"':;!?~`|<>£€^={}\\%[]7z",
            typed.joinToString(""),
        )
    }

    @Test
    fun shiftAndCapsLockDisplayUppercaseKeycapsAndTypeUppercase() {
        val typed = mutableListOf<String>()
        screenshotRule.composeRule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = { typed += it },
                    onDelete = {},
                    onEnter = {},
                    clipboard = null,
                    hasText = false,
                    onEdit = {},
                )
            }
        }
        val r = screenshotRule.composeRule
        // Initially lowercase.
        r.onNodeWithContentDescription("a").assertIsDisplayed()
        // Tap Shift once -> keycaps turn uppercase; typing releases back to lowercase.
        r.onNodeWithContentDescription("Shift").performClick()
        r.onNodeWithContentDescription("Shift on").assertIsDisplayed()
        r.onNodeWithContentDescription("A").performClick()
        r.onNodeWithContentDescription("b").performClick()
        // Double-tap Shift -> Caps lock stays uppercase across letters.
        r.onNodeWithContentDescription("Shift").performClick()
        r.onNodeWithContentDescription("Shift on").performClick()
        r.onNodeWithContentDescription("Shift locked").assertIsDisplayed()
        r.onNodeWithContentDescription("C").performClick()
        r.onNodeWithContentDescription("D").performClick()

        assertEquals(listOf("A", "b", "C", "D"), typed)
    }

    @Test
    fun greekSymbolsShowsGreekLettersLabelAndMoreSymbols() {
        val bitmap = screenshotRule.captureScreen("v5-keyboard-greek-symbols") {
            V5ImePreviewFrame("Ελληνικά · Σύμβολα") {
                TestTray(
                    language = KeyboardLanguage.Greek,
                    nextLanguage = KeyboardLanguage.English,
                    layer = KeyboardLayer.Symbols,
                    freshClip = sampleFreshClip,
                )
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)
        screenshotRule.composeRule.onNodeWithContentDescription("Letters").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("More symbols").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("\$").assertIsDisplayed()

        val bitmapMore = screenshotRule.captureScreen("v5-keyboard-greek-symbols-more") {
            V5ImePreviewFrame("Ελληνικά · Περισσότερα") {
                TestTray(
                    language = KeyboardLanguage.Greek,
                    nextLanguage = KeyboardLanguage.English,
                    layer = KeyboardLayer.SymbolsMore,
                    freshClip = sampleFreshClip,
                )
            }
        }
        assertEquals(1272, bitmapMore.width)
        assertEquals(2800, bitmapMore.height)
        screenshotRule.composeRule.onNodeWithContentDescription("£").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription("<").assertIsDisplayed()
        screenshotRule.composeRule.onNodeWithContentDescription(">").assertIsDisplayed()
    }

    @Test
    fun numericKeyboardPlainPinHidesOptionalSymbolsAndPasteStrip() {
        val typed = mutableListOf<String>()
        var deletes = 0
        var enters = 0
        val bitmap = screenshotRule.captureScreen("v5-keyboard-numeric-number") {
            V5ImePreviewFrame("Enter PIN") {
                VibeImeKeyboard(
                    onText = { typed += it },
                    onDelete = { deletes++ },
                    onEnter = { enters++ },
                    clipboard = null,
                    allowCopyCut = false,
                    inputMode = InputMode.Number,
                    allowDecimal = false,
                    allowSigned = false,
                    enterIsAction = true,
                )
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        val r = screenshotRule.composeRule
        r.onNodeWithContentDescription("5").performClick()
        r.onNodeWithContentDescription("0").performClick()
        r.onNodeWithContentDescription("Erase").performClick()
        r.onNodeWithContentDescription("Enter").performClick()
        assertEquals(listOf("5", "0"), typed)
        assertEquals(1, deletes)
        assertEquals(1, enters)

        // Plain PIN / number mode omits '.', '-', '+', and clipboard/Paste strip.
        assertTrue(r.onAllNodes(hasContentDescription("Decimal point")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasContentDescription("Minus")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasContentDescription("Plus")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasContentDescription("Clipboard")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun numericKeyboardDecimalSignedAndPasteStrip() {
        val typed = mutableListOf<String>()
        var enters = 0
        val otpClip = Clip(text = "482910", time = utcMillis(20, 44), sensitive = false, pinned = false)
        val bitmap = screenshotRule.captureScreen("v5-keyboard-numeric-decimal-signed") {
            V5ImePreviewFrame("Amount") {
                NumericKeyboard(
                    inputMode = InputMode.Number,
                    allowDecimal = true,
                    allowSigned = true,
                    enterIsAction = true,
                    onDigit = { typed += it },
                    onErase = {},
                    onEnter = { enters++ },
                    clipboardEnabled = true,
                    freshClip = otpClip,
                    clips = listOf(otpClip),
                    onPasteFresh = { typed += it.text },
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        val r = screenshotRule.composeRule
        r.onNodeWithContentDescription("Minus").performClick()
        r.onNodeWithContentDescription("1").performClick()
        r.onNodeWithContentDescription("Decimal point").performClick()
        r.onNodeWithContentDescription("5").performClick()
        r.onNodeWithContentDescription("Paste 482910").performClick()
        r.onNodeWithContentDescription("Enter").performClick()
        assertEquals(listOf("-", "1", ".", "5", "482910"), typed)
        assertEquals(1, enters)
    }

    @Test
    fun phoneKeyboardRendersPlusMinusEnterAndPasteStrip() {
        val typed = mutableListOf<String>()
        var deletes = 0
        var enters = 0
        val phoneClip = Clip(text = "+302101234567", time = utcMillis(20, 44), sensitive = false, pinned = false)
        val bitmap = screenshotRule.captureScreen("v5-keyboard-numeric-phone") {
            V5ImePreviewFrame("Phone number") {
                NumericKeyboard(
                    inputMode = InputMode.Phone,
                    enterIsAction = true,
                    onDigit = { typed += it },
                    onErase = { deletes++ },
                    onEnter = { enters++ },
                    clipboardEnabled = true,
                    freshClip = phoneClip,
                    clips = listOf(phoneClip),
                    onPasteFresh = { typed += it.text },
                    bottomClearance = Grid.KeyboardLow,
                    formatClock = ::utcClock,
                )
            }
        }
        assertEquals(1272, bitmap.width)
        assertEquals(2800, bitmap.height)

        val r = screenshotRule.composeRule
        r.onNodeWithContentDescription("Plus").performClick()
        r.onNodeWithContentDescription("3").performClick()
        r.onNodeWithContentDescription("0").performClick()
        r.onNodeWithContentDescription("Minus").performClick()
        r.onNodeWithContentDescription("Erase").performClick()
        r.onNodeWithContentDescription("Enter").performClick()
        assertEquals(listOf("+", "3", "0", "-"), typed)
        assertEquals(1, deletes)
        assertEquals(1, enters)
    }

    @Test
    @Config(qualifiers = "w933dp-h424dp-xxhdpi")
    fun numericKeyboardLandscapeCapsHeight() {
        var measuredHeightDp = 0f
        val otpClip = Clip(text = "482910", time = utcMillis(20, 44), sensitive = false, pinned = false)
        screenshotRule.composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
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
                        freshClip = otpClip,
                        clips = listOf(otpClip),
                        modifier = Modifier.onSizeChanged { size ->
                            measuredHeightDp = with(density) { size.height.toDp().value }
                        },
                        formatClock = ::utcClock,
                    )
                }
            }
        }
        screenshotRule.composeRule.waitForIdle()
        assertTrue(
            "Landscape NumericKeyboard height (${measuredHeightDp}dp) must leave input field visible on 424dp display",
            measuredHeightDp in 100f..255f,
        )
    }

    @Test
    fun twoStepEraseRecentRequiresSecondTap() {
        var erasedCount = 0
        screenshotRule.composeRule.setContent {
            VibeTheme {
                var clips by remember { mutableStateOf(sampleClips) }
                var confirm by remember { mutableStateOf(false) }
                VibeKeyboardTray(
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
        }

        // First tap shows the confirmation sentence and does NOT erase yet.
        screenshotRule.composeRule.onNodeWithContentDescription("Erase recent").performClick()
        assertEquals(0, erasedCount)
        screenshotRule.composeRule
            .onNodeWithText("The 2 recent clips are erased now. The pinned clip stays. It cannot be undone.")
            .assertIsDisplayed()

        // Second tap performs the permanent erase, keeping the pinned clip.
        screenshotRule.composeRule.onNodeWithContentDescription("Erase recent").performClick()
        assertEquals(1, erasedCount)
        screenshotRule.composeRule.onNodeWithContentDescription("Paste office@studio.example").assertIsDisplayed()
    }

    @Test
    fun passwordFieldHidesClipboardPasteCutAndCopyButKeepsSelectAll() {
        val edits = mutableListOf<EditAction>()
        screenshotRule.composeRule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = {},
                    onDelete = {},
                    onEnter = {},
                    clipboard = null,
                    hasSelection = true,
                    hasText = true,
                    allowCopyCut = false,
                    onEdit = { edits += it },
                )
            }
        }
        val r = screenshotRule.composeRule
        assertTrue(r.onAllNodes(hasContentDescription("Clipboard")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasText("Paste")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasContentDescription("Cut")).fetchSemanticsNodes().isEmpty())
        assertTrue(r.onAllNodes(hasContentDescription("Copy")).fetchSemanticsNodes().isEmpty())
        r.onNodeWithContentDescription("Select all").performClick()
        assertEquals(listOf(EditAction.SelectAll), edits)
    }

    @Test
    fun talkBackSingleFocusAndNoSensitiveDotsChildNode() {
        val sensitiveClip = Clip(text = "hunter2", time = utcMillis(20, 44), sensitive = true, pinned = false)
        screenshotRule.composeRule.setContent {
            VibeTheme {
                TestTray(
                    layer = KeyboardLayer.Letters,
                    freshClip = sensitiveClip,
                    clips = listOf(sensitiveClip),
                )
            }
        }
        val r = screenshotRule.composeRule
        // Single semantic node for PasteKey; masked "••••••••" child text must NOT be focusable separately.
        r.onNodeWithContentDescription("Paste hidden text").assertIsDisplayed()
        assertTrue(r.onAllNodes(hasText("••••••••")).fetchSemanticsNodes().isEmpty())
        // Single semantic node for typing keys: no separate child Text node "q".
        r.onNodeWithContentDescription("q").assertIsDisplayed()
        assertTrue(r.onAllNodes(hasText("q")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun sessionChangeResetsTransientSymbolsLayerToLetters() {
        var session by mutableStateOf(1)
        screenshotRule.composeRule.setContent {
            VibeTheme {
                VibeImeKeyboard(
                    onText = {},
                    onDelete = {},
                    onEnter = {},
                    inputSessionId = session,
                )
            }
        }
        val r = screenshotRule.composeRule
        r.onNodeWithContentDescription("Numbers and symbols").performClick()
        r.onNodeWithContentDescription("More symbols").assertIsDisplayed()

        // Switching to a new field increments inputSessionId -> resets to Letters.
        session = 2
        r.waitForIdle()
        r.onNodeWithContentDescription("q").assertIsDisplayed()
        assertTrue(r.onAllNodes(hasContentDescription("More symbols")).fetchSemanticsNodes().isEmpty())
    }

    private data class V5KeyboardSpec(
        val name: String,
        val label: String,
        val text: String,
        val language: KeyboardLanguage,
        val nextLanguage: KeyboardLanguage,
        val layer: KeyboardLayer,
        val words: WordStrip,
    )

    @Composable
    private fun KeyboardMockupDemoFrame(spec: V5KeyboardSpec) {
        val d = VibeTheme.dimens
        val labelStyle = vibeTextStyle(
            size = 13.sp,
            weight = FontWeight.Light,
            lineHeight = interNormalLineHeight(13.sp),
            letterSpacing = 0.4.sp,
        )
        val typingStyle = vibeTextStyle(24.sp, FontWeight.Light, 34.sp)
        val hintStyle = vibeTextStyle(13.sp, FontWeight.Light, 18.sp)
        val typingAreaShape = RoundedCornerShape(24.dp)

        VibeScreen {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = d.pageMargin, end = d.pageMargin, top = d.listTop, bottom = 368.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VibeText(spec.label, labelStyle, alpha = VibeAlpha.Muted)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(typingAreaShape)
                        .vibeOutline(typingAreaShape)
                        .semantics { contentDescription = "Typing area" }
                        .padding(20.dp + cssBorderInset()),
                ) {
                    TextWithCaret(spec.text, typingStyle, caretHeight = 28.dp, caretDrop = 5.dp)
                }
                VibeText(DEMO_HINT, hintStyle, alpha = VibeAlpha.Muted)
            }
            ScreenHeader(
                title = "Keyboard",
                nav = HeaderNav.back({}),
                modifier = Modifier.align(Alignment.TopStart),
            )
            VibeKeyboardTray(
                language = spec.language,
                multiLanguage = true,
                nextLanguage = spec.nextLanguage,
                layer = spec.layer,
                shift = ShiftState.Off,
                accent = AccentState.Off,
                enterIsAction = true,
                hasSelection = false,
                hasText = true,
                words = spec.words,
                clipboardEnabled = false,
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
                onWord = {},
                onEdit = null,
                onPasteFresh = {},
                onToggleClipboard = {},
                onPasteClip = {},
                onTogglePin = {},
                onEraseRecentClick = {},
                modifier = Modifier.align(Alignment.BottomCenter),
                showHomeBar = true,
                formatClock = ::utcClock,
            )
        }
    }

    @Composable
    private fun V5ImePreviewFrame(
        title: String,
        keyboard: @Composable () -> Unit,
    ) {
        VibeTheme {
            VibeScreen {
                ScreenHeader(
                    title = title,
                    nav = HeaderNav.back({}),
                    modifier = Modifier.align(Alignment.TopStart),
                )
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.weight(1f))
                    keyboard()
                }
            }
        }
    }

    @Composable
    private fun TestTray(
        language: KeyboardLanguage = KeyboardLanguage.English,
        nextLanguage: KeyboardLanguage = KeyboardLanguage.Greek,
        layer: KeyboardLayer = KeyboardLayer.Letters,
        shift: ShiftState = ShiftState.Off,
        accent: AccentState = AccentState.Off,
        enterIsAction: Boolean = true,
        hasSelection: Boolean = false,
        words: WordStrip? = null,
        freshClip: Clip? = null,
        clips: List<Clip> = emptyList(),
        confirmEraseRecent: Boolean = false,
    ) {
        VibeKeyboardTray(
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

    companion object {
        private const val DEMO_HINT =
            "Tap the globe to switch between English and Greek. In Greek, tap ΄ then a vowel for an accent."
        private const val CLIP = "Brick Lane 91, London E1 6QL"
    }
}
