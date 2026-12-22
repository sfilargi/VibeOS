/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.vibeos.ui.components

import android.graphics.Insets as AndroidInsets
import android.view.View
import android.view.WindowInsets as AndroidWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.text.Paragraph
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.vibeos.ui.icons.VibeIcons
import com.vibeos.ui.theme.VibeAlpha
import com.vibeos.ui.theme.VibeDimens
import com.vibeos.ui.theme.VibeTheme
import com.vibeos.ui.theme.interNormalLineHeightPx
import com.vibeos.ui.theme.resolveBlinkLineHeight
import com.vibeos.ui.theme.vibeTextStyle
import com.vibeos.ui.theme.vibeTopExtraInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.vibeos.ui.components.vibeOutline
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.contentDescription

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeDesignComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun outlineWidthSnapsLikeCssBorder() {
        // CSS Values 4 "snap as a border width": whole device px kept, (0,1) -> 1, >1 floored.
        org.junit.Assert.assertEquals(4f, snapBorderWidth(4.5f), 0f) // 1.5 dp at 3x
        org.junit.Assert.assertEquals(3f, snapBorderWidth(3f), 0f)
        org.junit.Assert.assertEquals(1f, snapBorderWidth(0.5f), 0f)
        org.junit.Assert.assertEquals(0f, snapBorderWidth(0f), 0f)
    }

    @Test
    fun cssBorderInsetAndNormalLineHeightMatchBlinkAt3x() {
        // Blink SimpleFontData::PlatformInit (lroundf(ascent) + lroundf(descent)) for Inter 4.1 at 3x.
        assertEquals(40f, interNormalLineHeightPx(11f * 3f), 0f)
        assertEquals(44f, interNormalLineHeightPx(12f * 3f), 0f)
        assertEquals(47f, interNormalLineHeightPx(13f * 3f), 0f)
        assertEquals(51f, interNormalLineHeightPx(14f * 3f), 0f)
        assertEquals(55f, interNormalLineHeightPx(15f * 3f), 0f)
        assertEquals(59f, interNormalLineHeightPx(16f * 3f), 0f)
        assertEquals(61f, interNormalLineHeightPx(17f * 3f), 0f)
        assertEquals(95f, interNormalLineHeightPx(26f * 3f), 0f)

        var insetPx = 0f
        var labelHeightPx = 0
        var rowValueHeightPx = 0
        composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
                insetPx = with(density) { cssBorderInset().toPx() }
                Column {
                    VibeText(
                        text = "About 1 d 4 hr left",
                        style = VibeTheme.type.label,
                        modifier = Modifier.onGloballyPositioned { labelHeightPx = it.size.height },
                    )
                    RowValue(
                        text = "09:41",
                        modifier = Modifier.onGloballyPositioned { rowValueHeightPx = it.size.height },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(4f, insetPx, 0.01f)
        assertEquals(59, labelHeightPx)
        assertEquals(55, rowValueHeightPx)
    }

    @Test
    fun vibeTextStyleUsesSubpixelLinearAdvancesMatchingBlink() {
        val sample = "Wi-Fi, mobile, data saver, hotspot"
        assertEquals(TextMotion.Animated, vibeTextStyle(14.sp).textMotion)
        var lastRight14 = 0f
        var lastRight19 = 0f
        composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
                val resolver = LocalFontFamilyResolver.current
                val p14 = Paragraph(
                    text = sample,
                    style = vibeTextStyle(14.sp, FontWeight.Light),
                    constraints = Constraints(),
                    density = density,
                    fontFamilyResolver = resolver,
                )
                val p19 = Paragraph(
                    text = sample,
                    style = vibeTextStyle(19.sp, FontWeight.Light),
                    constraints = Constraints(),
                    density = density,
                    fontFamilyResolver = resolver,
                )
                lastRight14 = p14.getBoundingBox(sample.lastIndex).right
                lastRight19 = p19.getBoundingBox(sample.lastIndex).right
            }
        }
        composeRule.waitForIdle()
        // Chromium Blink linear subpixel advances at 3x: 651.30 px (14sp), 883.89 px (19sp).
        // Under TextMotion.Static integer rounding these drift to 654.73 px (+3.44) and 881.21 px (-2.68).
        assertEquals(651.30f, lastRight14, 0.15f)
        assertEquals(883.89f, lastRight19, 0.15f)
    }

    @Test
    fun resolveBlinkLineHeightMatchesBlinkBaselinesAt3x() {
        data class Case(
            val label: String,
            val style: androidx.compose.ui.text.TextStyle,
            val expectedBaseline: Float,
            val expectedHeight: Float,
        )

        val observed = mutableMapOf<String, Pair<Float, Float>>()
        var previewBaseline = -1
        var previewHeight = -1
        var normal16Baseline = -1
        var normal16Height = -1
        var metaInLabelBaseline = -1
        var metaInLabelHeight = -1

        composeRule.setContent {
            VibeTheme {
                val density = LocalDensity.current
                val resolver = LocalFontFamilyResolver.current
                val cases = listOf(
                    // Fractional line-heights where Compose ceil(lh) previously shifted baseline +1 px down:
                    Case("19/1.45em", vibeTextStyle(19.sp, lineHeight = 1.45.em), 61f, 83f),
                    Case("14/1.45em", vibeTextStyle(14.sp, lineHeight = 1.45.em), 45f, 61f),
                    Case("13/1.45em", vibeTextStyle(13.sp, lineHeight = 1.45.em), 42f, 57f),
                    // Half-integer negative ascent (16 sp @ 3x = 48 px -> -46.5):
                    Case("16/normal", vibeTextStyle(16.sp), 47f, 59f),
                    Case("16/21", vibeTextStyle(16.sp, lineHeight = 21.sp), 49f, 63f),
                    // Already-matching styles must remain unchanged:
                    Case("19/24", VibeTheme.type.body, 56f, 72f),
                    Case("14/18", VibeTheme.type.supporting, 42f, 54f),
                    Case("15/20", VibeTheme.type.bodySmall, 46f, 60f),
                    Case("25/48", VibeTheme.type.titleMedium, 99f, 144f),
                    Case("30/48", VibeTheme.type.titleLarge, 104f, 144f),
                    Case("96/1em", VibeTheme.type.clockHero, 249f, 288f),
                    Case("label", VibeTheme.type.label, 47f, 59f),
                    Case("metaInLabelLineBox", VibeTheme.type.metaInLabelLineBox, 47f, 59f),
                )
                for (c in cases) {
                    val p = Paragraph(
                        text = "Bring the blue dish",
                        style = resolveBlinkLineHeight(c.style, density),
                        constraints = Constraints(),
                        density = density,
                        fontFamilyResolver = resolver,
                    )
                    observed[c.label] = p.firstBaseline to p.height
                    assertEquals("${c.label} baseline", c.expectedBaseline, p.firstBaseline, 0.01f)
                    assertEquals("${c.label} height", c.expectedHeight, p.height, 0.01f)
                }

                Column {
                    VibeText(
                        text = "Bring the blue dish if you can",
                        style = vibeTextStyle(19.sp, lineHeight = 1.45.em),
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            previewBaseline = placeable[FirstBaseline]
                            previewHeight = placeable.height
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        },
                    )
                    VibeText(
                        text = "Sample 16sp normal",
                        style = vibeTextStyle(16.sp),
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            normal16Baseline = placeable[FirstBaseline]
                            normal16Height = placeable.height
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        },
                    )
                    VibeText(
                        text = "Preview",
                        style = VibeTheme.type.metaInLabelLineBox,
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            metaInLabelBaseline = placeable[FirstBaseline]
                            metaInLabelHeight = placeable.height
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(13, observed.size)
        assertEquals(61, previewBaseline)
        assertEquals(83, previewHeight)
        assertEquals(47, normal16Baseline)
        assertEquals(59, normal16Height)
        assertEquals(47, metaInLabelBaseline)
        assertEquals(59, metaInLabelHeight)
    }

    @Test
    fun screenHeaderAndSwitchRowAndButtonsWorkInVibeTheme() {
        var backed = false
        var saved = false
        var chipClicked = false
        composeRule.setContent {
            VibeTheme {
                var wifiOn by remember { mutableStateOf(false) }
                ListScreen(
                    header = {
                        ScreenHeader(
                            title = "Network",
                            nav = HeaderNav.back(onClick = { backed = true }),
                        )
                    },
                ) {
                    SectionLabel("Connectivity")
                    SwitchRow(
                        title = "Wi-Fi",
                        subtitle = "Home",
                        checked = wifiOn,
                        onCheckedChange = { wifiOn = it },
                        leading = { IconBadge(VibeIcons.Wifi) },
                    )
                    PillButton("Save", onClick = { saved = true }, filled = true)
                    Chip("5 GHz", onClick = { chipClicked = true }, selected = true)
                }
            }
        }

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backed)

        val sw = composeRule.onNodeWithContentDescription("Wi-Fi")
        sw.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        sw.assertIsOff()
        sw.performClick()
        sw.assertIsOn()

        composeRule.onNodeWithText("Save").performClick()
        assertTrue(saved)

        composeRule.onNodeWithText("5 GHz").performClick()
        assertTrue(chipClicked)
    }

    @Test
    fun segmentedTabsAndLevelSliderAndKeyboardAndFieldsWork() {
        var selectedTab = 0
        var volume = 40
        var typedState: KeyboardState? = null
        composeRule.setContent {
            VibeTheme {
                var tab by remember { mutableIntStateOf(0) }
                var level by remember { mutableIntStateOf(40) }
                val kb = rememberKeyboardState()
                typedState = kb
                val fieldState = rememberTextFieldState()
                Column {
                    BottomBar {
                        SegmentedTabs(
                            items = listOf("Alarms", "World", "Timer"),
                            selectedIndex = tab,
                            onSelect = {
                                tab = it
                                selectedTab = it
                            },
                        )
                    }
                    LevelSlider(
                        value = level,
                        onValueChange = {
                            level = it
                            volume = it
                        },
                        contentDescription = "Media volume",
                    )
                    UnderlineTextField(
                        state = fieldState,
                        placeholder = "Search",
                        height = 48.dp,
                    )
                    VibeKeyboard(kb)
                }
            }
        }

        val worldTab = composeRule.onNodeWithText("World")
        worldTab.performClick()
        worldTab.assertIsSelected()
        assertEquals(1, selectedTab)

        val slider = composeRule.onNodeWithContentDescription("Media volume")
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(40f, 0f..100f, steps = 0),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(80f) }
        assertEquals(80, volume)

        composeRule.onNodeWithContentDescription("a").performClick()
        composeRule.onNodeWithContentDescription("b").performClick()
        assertEquals("ab", typedState?.text)
    }

    @Test
    fun topExtraInsetsMoveHeaderBelowATallerStatusBarInLayoutPhase() {
        val base = VibeDimens()
        // VibeDimens holds pure mockup constants (no status-bar inset baked in).
        assertEquals(40.dp, base.headerTop)
        assertEquals(104.dp, base.headerHeight)
        assertEquals(120.dp, base.listTop)

        // WindowInsets.exclude yields max(statusBarTop - 40.dp, 0) in layout-phase pixel math.
        val density = androidx.compose.ui.unit.Density(3f)
        assertEquals(21, WindowInsets(top = 47.dp).exclude(WindowInsets(top = base.headerTop)).getTop(density))
        assertEquals(0, WindowInsets(top = 40.dp).exclude(WindowInsets(top = base.headerTop)).getTop(density))
        assertEquals(0, WindowInsets(top = 24.dp).exclude(WindowInsets(top = base.headerTop)).getTop(density))
        assertEquals(0, WindowInsets(top = 0.dp).exclude(WindowInsets(top = base.headerTop)).getTop(density))
    }

    @Test
    fun v51DesignTokensBorderlessPillAndKeyboardControlsWork() {
        assertEquals(0.05f, VibeAlpha.ViewfinderSurface, 0f)
        assertEquals(0.16f, VibeAlpha.ViewfinderForeground, 0f)
        assertEquals(0.3f, VibeAlpha.ViewfinderGrid, 0f)
        assertEquals(0.85f, VibeAlpha.ViewfinderOverlay, 0f)
        assertEquals("Zap", VibeIcons.Zap.name)

        var pillClicked = false
        var sliderVal = 50f
        var swipeCompleted = false
        composeRule.setContent {
            VibeTheme {
                assertEquals(14.sp, VibeTheme.type.cameraLabel.fontSize)
                assertEquals(14.sp, VibeTheme.type.cameraControl.fontSize)
                assertEquals("tnum", VibeTheme.type.cameraControl.fontFeatureSettings)
                assertEquals(15.sp, VibeTheme.type.cameraMode.fontSize)
                assertEquals(11.sp, VibeTheme.type.cameraZoom.fontSize)
                assertEquals(17.sp, VibeTheme.type.cameraRecordingTime.fontSize)
                assertEquals(120.sp, VibeTheme.type.cameraCountdown.fontSize)

                var value by remember { mutableStateOf(50f) }
                Column {
                    PillButton(
                        text = "Flash",
                        onClick = { pillClicked = true },
                        filled = false,
                        bordered = false,
                        icon = VibeIcons.Zap,
                        iconGap = 6.dp,
                    )
                    ScaleSlider(
                        value = value,
                        onValueChange = {
                            value = it
                            sliderVal = it
                        },
                        labels = listOf("0", "50", "100"),
                        contentDescription = "Exposure",
                        valueText = "${value.toInt()}",
                        step = 10f,
                        labelStyle = VibeTheme.type.cameraZoom,
                        tickIntervals = 16,
                        scaleWidth = 240.dp,
                        roundTickPositions = false,
                        keyboardEnabled = true,
                    )
                    SwipeTrack(
                        direction = SwipeDirection.Right,
                        length = 174.dp,
                        goalIcon = VibeIcons.Camera,
                        contentDescription = "Swipe right to open the camera",
                        knobSize = 48.dp,
                        goalIconSize = 22.dp,
                        onComplete = { swipeCompleted = true },
                        completionDelayMillis = 260L,
                        keyboardEnabled = true,
                    )
                }
            }
        }

        composeRule.onNodeWithText("Flash").performClick()
        assertTrue(pillClicked)

        val slider = composeRule.onNodeWithContentDescription("Exposure")
        // With keyboardEnabled = true, setProgress rounds to the nearest step (10f).
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(64f) }
        assertEquals(60f, sliderVal, 0.01f)
        slider.requestFocus()
        slider.performKeyPress(
            ComposeKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_DPAD_RIGHT)),
        )
        assertEquals(70f, sliderVal, 0.01f)

        val knob = composeRule.onNodeWithContentDescription("Swipe right to open the camera")
        knob.requestFocus()
        knob.performKeyPress(
            ComposeKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_DPAD_RIGHT)),
        )
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertTrue(swipeCompleted)
    }

    @Test
    fun floatingOverlayContextPropagatesInBottomFloatingAndResetsInContainers() {
        var rootFloating: Boolean? = null
        var insideBottomFloating: Boolean? = null
        var insideBottomBar: Boolean? = null
        var insideHeader: Boolean? = null
        var insideSearchPill: Boolean? = null
        var pillClicks = 0
        val searchState = androidx.compose.foundation.text.input.TextFieldState("cam")

        composeRule.setContent {
            VibeTheme {
                rootFloating = LocalFloatingOverlay.current
                Box(Modifier.fillMaxSize()) {
                    ScreenHeader(
                        title = "Demo",
                        nav = HeaderNav.back(onClick = {}),
                    ) {
                        insideHeader = LocalFloatingOverlay.current
                    }
                    FloatingSearchField(
                        state = searchState,
                        placeholder = "Search items",
                    )
                    FloatingSearchPill {
                        insideSearchPill = LocalFloatingOverlay.current
                    }
                    BottomFloating {
                        insideBottomFloating = LocalFloatingOverlay.current
                        PillButton(
                            text = "Cancel",
                            onClick = { pillClicks++ },
                            contentAlpha = VibeAlpha.Placeholder,
                        )
                        BottomBar {
                            insideBottomBar = LocalFloatingOverlay.current
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(false, rootFloating)
        assertEquals(true, insideBottomFloating)
        assertEquals(false, insideBottomBar)
        assertEquals(false, insideHeader)
        assertEquals(false, insideSearchPill)

        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(1, pillClicks)

        composeRule.onNodeWithContentDescription("Clear search").performClick()
        composeRule.waitForIdle()
        assertEquals("", searchState.text.toString())
    }

    @Test
    fun pinnedListScreenKeepsPinnedBarFixedOnScrollAndTogglesHeaderHalo() {
        var headerHaloWithPinned: Boolean? = null
        var headerHaloWithoutPinned: Boolean? = null
        var pinnedFloating: Boolean? = null
        var showPinned by mutableStateOf(true)
        lateinit var scrollState: androidx.compose.foundation.ScrollState

        composeRule.setContent {
            VibeTheme {
                scrollState = androidx.compose.foundation.rememberScrollState()
                PinnedListScreen(
                    header = { halo ->
                        if (showPinned) {
                            headerHaloWithPinned = halo
                        } else {
                            headerHaloWithoutPinned = halo
                        }
                        ScreenHeader(
                            title = "Catalog",
                            nav = HeaderNav.back(onClick = {}),
                            halo = halo,
                        )
                    },
                    pinned = if (showPinned) {
                        {
                            pinnedFloating = LocalFloatingOverlay.current
                            FloatingSearchPill(height = 52.dp) {
                                VibeTextLine("Search catalog", VibeTheme.type.label)
                            }
                        }
                    } else {
                        null
                    },
                    pinnedBottomGap = 12.dp,
                    scrollState = scrollState,
                ) {
                    repeat(25) { idx ->
                        ListRow(title = "Item $idx")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(false, headerHaloWithPinned)
        assertEquals(false, pinnedFloating)
        val pinnedTopBefore = composeRule.onNodeWithText("Search catalog").fetchSemanticsNode().boundsInRoot.top
        val item0TopBefore = composeRule.onNodeWithText("Item 0").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Pinned bar must be placed below header", pinnedTopBefore > 0f)

        composeRule.runOnUiThread {
            scrollState.dispatchRawDelta(600f)
        }
        composeRule.waitForIdle()
        assertTrue("List must scroll", scrollState.value > 0)
        val pinnedTopAfter = composeRule.onNodeWithText("Search catalog").fetchSemanticsNode().boundsInRoot.top
        val item0TopAfter = composeRule.onNodeWithText("Item 0").fetchSemanticsNode().boundsInRoot.top
        assertEquals(pinnedTopBefore, pinnedTopAfter, 0.5f)
        assertTrue("List item must scroll upward under pinned bar", item0TopAfter < item0TopBefore - 100f)

        showPinned = false
        composeRule.waitForIdle()
        assertEquals(true, headerHaloWithoutPinned)
    }

    @Test
    fun pinnedHeaderScaffoldMeasuresExactTopPaddingWithAndWithoutPinnedBar() {
        var measuredTopWithPinned: androidx.compose.ui.unit.Dp? = null
        var measuredTopWithoutPinned: androidx.compose.ui.unit.Dp? = null

        composeRule.setContent {
            VibeTheme {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        PinnedHeaderScaffold(
                            header = { halo -> ScreenHeader("A", null, halo = halo) },
                            pinned = {
                                Chip(text = "All", onClick = {})
                            },
                            pinnedBottomGap = 8.dp,
                        ) { top ->
                            measuredTopWithPinned = top
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        PinnedHeaderScaffold(
                            header = { halo -> ScreenHeader("B", null, halo = halo) },
                            pinned = null,
                        ) { top ->
                            measuredTopWithoutPinned = top
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(104.dp + 36.dp + 8.dp, measuredTopWithPinned)
        assertEquals(120.dp, measuredTopWithoutPinned)
    }

    @Test
    fun pinnedSearchPillSits16DpBelowTitleRowWithUndimmedOutline() {
        var densityScale = 0f
        composeRule.setContent {
            VibeTheme {
                densityScale = LocalDensity.current.density
                PinnedListScreen(
                    header = { halo ->
                        ScreenHeader(
                            title = "App store",
                            nav = HeaderNav.home(onClick = {}),
                            halo = halo,
                        )
                    },
                    pinned = {
                        FloatingSearchPill(
                            height = 52.dp,
                            floating = LocalFloatingOverlay.current,
                            onClick = {},
                            contentDescription = "Search the store",
                        ) {
                            VibeIcon(VibeIcons.Search, 18.dp)
                            VibeTextLine("Search the store", VibeTheme.type.label, alpha = VibeAlpha.Muted)
                        }
                    },
                ) {
                    SectionLabel("Installed by you", top = 8.dp)
                    repeat(15) { idx ->
                        ListRow(title = "App $idx")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val titleRowBottom = composeRule.onNodeWithContentDescription("Home")
            .fetchSemanticsNode().boundsInRoot.bottom
        val pillBounds = composeRule.onNodeWithContentDescription("Search the store")
            .fetchSemanticsNode().boundsInRoot
        val gapDp = (pillBounds.top - titleRowBottom) / densityScale
        assertEquals("Search pill must start 16 dp below the title row", 16f, gapDp, 0.5f)
        assertEquals("Search pill top must match headerHeight (104 dp)", 104f, pillBounds.top / densityScale, 0.5f)

        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val x = pillBounds.center.x.toInt()
        fun brightest(y0: Int, y1: Int): Float =
            (y0 until y1).maxOf { y -> pixels[x, y].let { it.red + it.green + it.blue } }
        val band = 8
        val topOutline = brightest(pillBounds.top.toInt(), pillBounds.top.toInt() + band)
        val bottomOutline = brightest(pillBounds.bottom.toInt() - band, pillBounds.bottom.toInt())
        assertTrue("Search pill top outline must be full cream brightness ($topOutline)", topOutline > 2.5f)
        assertEquals(
            "Search pill top outline must match bottom outline brightness (no header halo on pill)",
            bottomOutline,
            topOutline,
            0.03f,
        )
    }

    @Test
    fun firstTileUnderThePinnedBlockIsNotDimmedByItsHalo() {
        // Owner 2026-12-19 (v35-pinned-search DECISION, option A): the pinned block's halo is
        // HaloSize.Header, short enough that a bordered tile starting pinnedBottomGap (12 dp)
        // under the search bar shows its top border as bright as its bottom border at rest.
        composeRule.setContent {
            VibeTheme {
                PinnedListScreen(
                    header = { halo -> ScreenHeader(title = "Music", nav = HeaderNav.home(onClick = {}), halo = halo) },
                    pinned = {
                        FloatingSearchPill(
                            height = 48.dp,
                            floating = LocalFloatingOverlay.current,
                            onClick = {},
                            contentDescription = "Search music",
                        ) {
                            VibeIcon(VibeIcons.Search, 18.dp)
                        }
                    },
                ) {
                    Box(
                        androidx.compose.ui.Modifier
                            .padding(horizontal = 24.dp)
                            .fillMaxWidth()
                            .height(120.dp)
                            .vibeOutline(androidx.compose.ui.graphics.RectangleShape)
                            .then(
                                androidx.compose.ui.Modifier.semantics { contentDescription = "First tile" },
                            ),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val tile = composeRule.onNodeWithContentDescription("First tile").fetchSemanticsNode().boundsInRoot
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val x = tile.center.x.toInt()
        fun brightest(y0: Int, y1: Int): Float =
            (y0 until y1).maxOf { y -> pixels[x, y].let { it.red + it.green + it.blue } }
        val band = 8
        val top = brightest(tile.top.toInt(), tile.top.toInt() + band)
        val bottom = brightest(tile.bottom.toInt() - band, tile.bottom.toInt())
        assertTrue("First tile bottom border must be cream ($bottom)", bottom > 2.5f)
        assertEquals("First tile top border must be as bright as its bottom border", bottom, top, 0.03f)
    }

    @Test
    fun firstCardUnderAPlainHeaderIsNotDimmedByItsHalo() {
        // Owner 2026-12-19: "Halo of the header is affecting the notes outline. Make the header
        // halo smaller everywhere." A bordered card at listTop (16 dp under the header, as the
        // Notes list) shows its top border as bright as its bottom border.
        composeRule.setContent {
            VibeTheme {
                PinnedListScreen(
                    header = { halo -> ScreenHeader(title = "Notes", nav = HeaderNav.back(onClick = {}), halo = halo) },
                    pinned = null,
                ) {
                    Box(
                        androidx.compose.ui.Modifier
                            .padding(horizontal = 24.dp)
                            .fillMaxWidth()
                            .height(140.dp)
                            .vibeOutline(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                            .then(androidx.compose.ui.Modifier.semantics { contentDescription = "First card" }),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val card = composeRule.onNodeWithContentDescription("First card").fetchSemanticsNode().boundsInRoot
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val x = card.center.x.toInt()
        fun brightest(y0: Int, y1: Int): Float =
            (y0 until y1).maxOf { y -> pixels[x, y].let { it.red + it.green + it.blue } }
        val band = 8
        val top = brightest(card.top.toInt(), card.top.toInt() + band)
        val bottom = brightest(card.bottom.toInt() - band, card.bottom.toInt())
        assertTrue("First card bottom border must be cream ($bottom)", bottom > 2.5f)
        assertEquals("First card top border must be as bright as its bottom border", bottom, top, 0.03f)
    }

    @Test
    fun pinnedSearchPillPreserves16DpGapBelowTallerStatusBarOnFirstLayoutPass() {
        var hostView: View? = null
        var densityScale = 0f
        composeRule.setContent {
            hostView = LocalView.current
            VibeTheme {
                densityScale = LocalDensity.current.density
                PinnedListScreen(
                    header = { halo ->
                        ScreenHeader(
                            title = "App store",
                            nav = HeaderNav.home(onClick = {}),
                            halo = halo,
                        )
                    },
                    pinned = {
                        FloatingSearchPill(
                            height = 52.dp,
                            floating = LocalFloatingOverlay.current,
                            onClick = {},
                            contentDescription = "Search the store",
                        ) {
                            VibeIcon(VibeIcons.Search, 18.dp)
                            VibeTextLine("Search the store", VibeTheme.type.label, alpha = VibeAlpha.Muted)
                        }
                    },
                ) {
                    ListRow(title = "First app", onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        // Pause the frame clock so no recomposition can run; deliver a 47 dp status bar inset
        // and perform a synchronous layout pass (matching ViewRootImpl.performTraversals).
        composeRule.mainClock.autoAdvance = false
        try {
            val statusBarTopPx = (47f * densityScale).toInt()
            composeRule.runOnUiThread {
                val view = requireNotNull(hostView)
                val insets = AndroidWindowInsets.Builder()
                    .setInsets(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setInsetsIgnoringVisibility(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusBarTopPx, 0, 0),
                    )
                    .setVisible(AndroidWindowInsets.Type.statusBars(), true)
                    .build()
                view.dispatchApplyWindowInsets(insets)
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }

            val homeBounds = composeRule.onNodeWithContentDescription("Home")
                .fetchSemanticsNode().boundsInRoot
            val pillTop = composeRule.onNodeWithContentDescription("Search the store")
                .fetchSemanticsNode().boundsInRoot.top
            val firstRowTop = composeRule.onNodeWithText("First app")
                .fetchSemanticsNode().boundsInRoot.top
            assertEquals(47f, homeBounds.top / densityScale, 0.5f)
            assertEquals(111f, pillTop / densityScale, 0.5f)
            assertEquals(16f, (pillTop - homeBounds.bottom) / densityScale, 0.5f)
            assertEquals(175f, firstRowTop / densityScale, 0.5f)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }
}
