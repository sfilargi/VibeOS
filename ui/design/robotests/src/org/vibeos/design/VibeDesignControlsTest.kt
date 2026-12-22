/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.design

import android.content.Context
import android.graphics.Insets as AndroidInsets
import android.view.View
import android.view.WindowInsets as AndroidWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w424dp-h933dp-xxhdpi")
class VibeDesignControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun headerBackAndCloseKeysExposeSpokenDescriptionsAndMinTargets() {
        var backed = false
        var closed = false
        composeRule.setContent {
            Header(
                title = "Messages",
                back = "Home",
                close = true,
                onBack = { backed = true },
                onClose = { closed = true },
            )
        }

        val back = composeRule.onNodeWithContentDescription("Back to Home")
        back.assertWidthIsAtLeast(48.dp)
        back.assertHeightIsAtLeast(48.dp)
        back.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        back.performClick()
        assertTrue(backed)

        val close = composeRule.onNodeWithContentDescription("Close")
        close.assertWidthIsAtLeast(48.dp)
        close.assertHeightIsAtLeast(48.dp)
        close.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        close.performClick()
        assertTrue(closed)
    }

    @Test
    fun hairlineAndForwardButtonsKeepFixedWidthAndIdleDisabledState() {
        var activeClicks = 0
        var idleClicks = 0
        composeRule.setContent {
            Column {
                HairlineButton("Delete", onClick = { activeClicks++ }, color = Vibe.Red)
                HairlineButton("Send", onClick = { idleClicks++ }, color = Vibe.QuietInk)
                ForwardButton("All apps", arrow = "↑", onClick = { activeClicks++ })
            }
        }

        val deleteNode = composeRule.onNodeWithText("Delete")
        deleteNode.assertWidthIsAtLeast(Grid.Button)
        deleteNode.assertHeightIsAtLeast(48.dp)
        deleteNode.assertIsEnabled()
        deleteNode.performClick()

        val sendNode = composeRule.onNodeWithText("Send")
        sendNode.assertWidthIsAtLeast(Grid.Button)
        sendNode.assertHeightIsAtLeast(48.dp)
        sendNode.assertIsNotEnabled()

        val forwardNode = composeRule.onNodeWithText("All apps")
        forwardNode.assertWidthIsEqualTo(Grid.Button)
        forwardNode.assertHeightIsAtLeast(48.dp)
        forwardNode.performClick()

        assertEquals(2, activeClicks)
        assertEquals(0, idleClicks)
    }

    @Test
    fun toggleMeetsMinTouchTargetAndTogglesState() {
        composeRule.setContent {
            var checked by remember { mutableStateOf(false) }
            Toggle(
                checked = checked,
                onChange = { checked = it },
                description = "Silence",
            )
        }

        val toggle = composeRule.onNodeWithContentDescription("Silence")
        toggle.assertWidthIsAtLeast(48.dp)
        toggle.assertHeightIsAtLeast(48.dp)
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        toggle.assertIsOff()
        toggle.performClick()
        toggle.assertIsOn()
    }

    @Test
    fun switchRowSupportsDualTextOpenAndRightEdgeToggle() {
        var opened = false
        var toggledTo: Boolean? = null
        composeRule.setContent {
            var on by remember { mutableStateOf(true) }
            SwitchRow(
                title = "06:45",
                state = "Weekdays",
                on = on,
                onToggle = {
                    on = it
                    toggledTo = it
                },
                onOpen = { opened = true },
                tabularTitle = true,
            )
        }

        composeRule.onNodeWithText("06:45").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(opened)

        val switchNode = composeRule.onNodeWithContentDescription("06:45")
        switchNode.assertHeightIsAtLeast(48.dp)
        switchNode.assertIsOn()
        switchNode.performClick()
        switchNode.assertIsOff()
        assertEquals(false, toggledTo)
    }

    @Test
    fun calibratedSliderExposesDescriptionRangeAndSetProgress() {
        var lastValue = 40
        composeRule.setContent {
            var level by remember { mutableIntStateOf(40) }
            CalibratedSlider(
                label = "Brightness",
                value = level,
                onValue = {
                    level = it
                    lastValue = it
                },
            )
        }

        val slider = composeRule.onNodeWithContentDescription("Brightness")
        slider.assertHeightIsAtLeast(48.dp)
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(40f, 0f..100f, steps = 99),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(75f) }
        assertEquals(75, lastValue)
    }

    @Test
    fun lightButtonAndChoiceExposeSwitchAndRadioSemantics() {
        var chosenIndex = 0
        composeRule.setContent {
            var torch by remember { mutableStateOf(false) }
            var selected by remember { mutableIntStateOf(0) }
            Column {
                LightButton("Torch", on = torch, onClick = { torch = !torch })
                Choice(
                    label = "Text size",
                    options = listOf("Standard", "Large", "Largest"),
                    chosen = selected,
                    onChoose = {
                        selected = it
                        chosenIndex = it
                    },
                )
            }
        }

        val torchNode = composeRule.onNodeWithText("Torch")
        torchNode.assertHeightIsAtLeast(48.dp)
        torchNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        torchNode.assertIsOff()
        torchNode.performClick()
        torchNode.assertIsOn()

        val largeNode = composeRule.onNodeWithText("Large")
        largeNode.assertHeightIsAtLeast(48.dp)
        largeNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        largeNode.performClick()
        largeNode.assertIsSelected()
        assertEquals(1, chosenIndex)
    }

    @Test
    fun formFieldAcceptsTextInputAndKeypadDispatchesDigitsAndErase() {
        var typed = ""
        val enteredDigits = mutableListOf<String>()
        var erased = 0
        composeRule.setContent {
            var value by remember { mutableStateOf("") }
            Column {
                FormField(
                    label = "Name",
                    text = value,
                    onTextChange = {
                        value = it
                        typed = it
                    },
                    example = "Anna Weber",
                )
                Keypad(
                    starHash = true,
                    erase = true,
                    onDigit = { enteredDigits.add(it) },
                    onErase = { erased++ },
                )
            }
        }

        val nameField = composeRule.onNodeWithContentDescription("Name")
        nameField.performTextInput("Dieter")
        assertEquals("Dieter", typed)

        composeRule.onNodeWithContentDescription("5").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithContentDescription("Star").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithContentDescription("Erase").assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf("5", "*"), enteredDigits)
        assertEquals(1, erased)
    }

    @Test
    fun composeViewOwnerManagesLifecycleAndViewTreeOwners() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = ComposeViewOwner()
        val view = View(context)

        owner.onCreate()
        assertEquals(Lifecycle.State.CREATED, owner.lifecycle.currentState)

        owner.attachTo(view)
        assertNotNull(view.findViewTreeLifecycleOwner())
        assertNotNull(view.findViewTreeViewModelStoreOwner())
        assertNotNull(view.findViewTreeSavedStateRegistryOwner())

        owner.onResume()
        assertEquals(Lifecycle.State.RESUMED, owner.lifecycle.currentState)

        owner.onPause()
        assertEquals(Lifecycle.State.STARTED, owner.lifecycle.currentState)

        owner.detachFrom(view)
        assertNull(view.findViewTreeLifecycleOwner())
        assertNull(view.findViewTreeViewModelStoreOwner())
        assertNull(view.findViewTreeSavedStateRegistryOwner())

        owner.onDestroy()
        assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
    }

    @Test
    fun statusLineKeepsCallReturnTargetIndependentlyFocusableAndClickable() {
        var statusClicks = 0
        var callClicks = 0
        val expectedBandHeight = 44.dp
        composeRule.setContent {
            StatusLine(
                state = StatusLineState(
                    time = "09:41",
                    date = "Sun 13 Dec",
                    ongoingCallDuration = "06:02",
                ),
                bandHeight = expectedBandHeight,
                onStatusClick = { statusClicks++ },
                onCallClick = { callClicks++ },
            )
        }

        val callNode = composeRule.onNodeWithText("On a call  06:02")
        callNode.assertHeightIsAtLeast(expectedBandHeight)
        callNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        callNode.assert(
            SemanticsMatcher("OnClick label is Return to call") { node ->
                node.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Return to call"
            },
        )
        callNode.performClick()
        assertEquals(1, callClicks)
        assertEquals(0, statusClicks)

        val statusNode = composeRule.onNodeWithText("09:41", substring = true)
        statusNode.assertHeightIsAtLeast(expectedBandHeight)
        statusNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        statusNode.assert(
            SemanticsMatcher("OnClick label is Open Controls") { node ->
                node.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "Open Controls"
            },
        )
        statusNode.performClick()
        assertEquals(1, statusClicks)
        assertEquals(1, callClicks)
    }

    @Test
    fun runtimeGeometryHelpersReadPlatformDefaultsInLayoutPhaseWithoutHardcodedDeviceConstants() {
        var hostView: View? = null
        var densityScale = 3f
        var cornerRadiusPx = -1
        var topCutoutRect: android.graphics.Rect? = android.graphics.Rect(0, 0, 1, 1)
        composeRule.setContent {
            val view = LocalView.current
            hostView = view
            densityScale = LocalDensity.current.density
            val statusBarInsets = vibeStatusBarWindowInsets()
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(statusBarInsets)
                    .testTag("status_band"),
            )
            cornerRadiusPx = readDisplayCornerRadiusPx(view)
            topCutoutRect = readTopDisplayCutoutRect(view)
        }
        composeRule.waitForIdle()

        // Without a device framework-res overlay, Robolectric uses AOSP's 24 dp
        // status_bar_height_default, never a hardcoded device cutout height.
        val initialHeightDp = composeRule.onNodeWithTag("status_band")
            .fetchSemanticsNode().boundsInRoot.height / densityScale
        assertEquals(24f, initialHeightDp, 0.5f)
        assertEquals(0, cornerRadiusPx)
        assertNull(topCutoutRect)

        // Delivering a 47 dp status bar inset updates the band height on the same layout pass
        // without advancing the Compose frame clock.
        composeRule.mainClock.autoAdvance = false
        try {
            val statusTopPx = (47f * densityScale).toInt()
            composeRule.runOnUiThread {
                val view = requireNotNull(hostView)
                val insets = AndroidWindowInsets.Builder()
                    .setInsets(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusTopPx, 0, 0),
                    )
                    .setInsetsIgnoringVisibility(
                        AndroidWindowInsets.Type.statusBars(),
                        AndroidInsets.of(0, statusTopPx, 0, 0),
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
            val updatedHeightDp = composeRule.onNodeWithTag("status_band")
                .fetchSemanticsNode().boundsInRoot.height / densityScale
            assertEquals(47f, updatedHeightDp, 0.5f)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun keypadDenseGridRoutesEveryPointToNearestKeyAcrossAllVariants() {
        verifyKeypadDenseGrid(starHash = false, erase = true)
    }

    @Test
    fun keypadStarHashDialDenseGridRoutesEveryPointToNearestKey() {
        verifyKeypadDenseGrid(starHash = true, erase = true)
    }

    @Test
    fun keypadDtmfWithoutEraseDenseGridRoutesEveryPointToNearestKey() {
        verifyKeypadDenseGrid(starHash = true, erase = false)
    }

    @Test
    fun keypadMultiTouchRolloverSlideOffCancelAndDisabledKeys() {
        val fired = mutableListOf<String>()
        var eraseEnabled by mutableStateOf(true)
        var lockedOut by mutableStateOf(false)

        composeRule.setContent {
            Keypad(
                starHash = true,
                erase = true,
                eraseEnabled = eraseEnabled && !lockedOut,
                onDigit = if (lockedOut) null else ({ d -> fired.add(d) }),
                onErase = if (lockedOut) null else ({ fired.add("Erase") }),
                modifier = Modifier.testTag("keypad"),
            )
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag("keypad")
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        fun centerLocal(desc: String): Offset {
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            return Offset(b.center.x - areaBounds.left, b.center.y - areaBounds.top)
        }

        val k1 = centerLocal("1")
        val k2 = centerLocal("2")
        val k9 = centerLocal("9")
        val kErase = centerLocal("Erase")

        // Multi-touch rollover: finger 1 down on "1", finger 2 down on "2", lift 1 then 2 -> "1", "2".
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = k1)
            down(pointerId = 2, position = k2)
            up(pointerId = 1)
            up(pointerId = 2)
        }
        assertEquals(listOf("1", "2"), fired)

        // Reverse release order: lift 2 before 1 -> "2", "1".
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = k1)
            down(pointerId = 2, position = k2)
            up(pointerId = 2)
            up(pointerId = 1)
        }
        assertEquals(listOf("2", "1"), fired)

        // Slide off "1" onto "9" and lift: still fires "1" (key went down on).
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = k1)
            moveTo(pointerId = 1, position = k9)
            up(pointerId = 1)
        }
        assertEquals(listOf("1"), fired)

        // Gesture cancellation does not fire.
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = k1)
            cancel()
        }
        assertEquals(emptyList<String>(), fired)

        // Disabled Erase key absorbs taps on Erase without misrouting to a neighbour.
        eraseEnabled = false
        composeRule.waitForIdle()
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = kErase)
            up(pointerId = 1)
        }
        assertEquals(emptyList<String>(), fired)

        // Full lockout (onDigit = null, onErase = null) ignores all touches.
        lockedOut = true
        composeRule.waitForIdle()
        fired.clear()
        areaNode.performTouchInput {
            down(pointerId = 1, position = k1)
            up(pointerId = 1)
        }
        assertEquals(emptyList<String>(), fired)
    }

    private fun verifyKeypadDenseGrid(starHash: Boolean, erase: Boolean) {
        val fired = mutableListOf<String>()
        var densityPx = 3f
        composeRule.setContent {
            densityPx = LocalDensity.current.density
            Keypad(
                starHash = starHash,
                erase = erase,
                eraseEnabled = erase,
                onDigit = { fired.add(it) },
                onErase = { fired.add("Erase") },
                modifier = Modifier.testTag("keypad"),
            )
        }
        composeRule.waitForIdle()

        val areaNode = composeRule.onNodeWithTag("keypad")
        val areaBounds = areaNode.fetchSemanticsNode().boundsInRoot
        assertTrue(areaBounds.width > 0f && areaBounds.height > 0f)

        val expectedKeys = buildList {
            for (d in 1..9) add(d.toString() to d.toString())
            if (starHash) add("Star" to "*")
            add("0" to "0")
            if (starHash) add("Hash" to "#")
            if (erase) add("Erase" to "Erase")
        }

        val keyRects = expectedKeys.map { (desc, label) ->
            val b = composeRule.onNodeWithContentDescription(desc).fetchSemanticsNode().boundsInRoot
            label to KeyBoundsRect(
                left = b.left - areaBounds.left,
                top = b.top - areaBounds.top,
                right = b.right - areaBounds.left,
                bottom = b.bottom - areaBounds.top,
            )
        }

        val stepPx = 2f * densityPx
        val xs = buildGridCoords(areaBounds.width, stepPx)
        val ys = buildGridCoords(areaBounds.height, stepPx)
        val hitCounts = HashMap<String, Int>()

        composeRule.mainClock.autoAdvance = false
        try {
            for (y in ys) {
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

        for ((_, label) in expectedKeys) {
            assertTrue("Key '$label' was never hit", (hitCounts[label] ?: 0) > 0)
        }
    }

    @Test
    fun pairRowSharesWidthEquallyWithoutClippingOnNarrowDisplay() {
        composeRule.setContent {
            // 360 dp display (Display size: Larger) minus 2 * 24 dp margins = 312 dp content width.
            Column(Modifier.width(312.dp)) {
                PairRow(
                    left = {
                        LightButton("Torch", on = false, modifier = Modifier.fillMaxWidth(), onClick = {})
                    },
                    right = {
                        HairlineButton("Camera", onClick = {}, modifier = Modifier.fillMaxWidth())
                    },
                )
            }
        }
        composeRule.waitForIdle()

        val torchBounds = composeRule.onNodeWithText("Torch").getUnclippedBoundsInRoot()
        val cameraBounds = composeRule.onNodeWithText("Camera").getUnclippedBoundsInRoot()
        val expectedWidthDp = (312f - GridSpec.KEY_GAP_DP) / 2f // 151.5 dp
        assertEquals(expectedWidthDp, (torchBounds.right - torchBounds.left).value, 1f)
        assertEquals(expectedWidthDp, (cameraBounds.right - cameraBounds.left).value, 1f)
        assertTrue(
            "Camera button right edge (${cameraBounds.right.value} dp) must not exceed 312 dp container",
            cameraBounds.right.value <= 312.5f,
        )
        assertTrue(
            "Gap between paired buttons must be >= KeyGap",
            cameraBounds.left.value - torchBounds.right.value >= GridSpec.KEY_GAP_DP - 1f,
        )
    }

    private fun buildGridCoords(extentPx: Float, stepPx: Float): List<Float> {
        val out = ArrayList<Float>()
        var c = 0f
        while (c < extentPx - 0.5f) {
            out.add(c)
            c += stepPx
        }
        val last = (extentPx - 1f).coerceAtLeast(0f)
        if (out.isEmpty() || kotlin.math.abs(out.last() - last) > 0.5f) {
            out.add(last)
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
            kotlin.math.abs(rd - bestRectDistSq) <= rectEps &&
                kotlin.math.abs(cd - bestCenterDistSq) <= centerEps
        }.mapTo(LinkedHashSet()) { it.first }
    }
}
