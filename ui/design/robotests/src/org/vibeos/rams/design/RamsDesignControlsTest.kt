/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.rams.design

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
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
class RamsDesignControlsTest {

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
                HairlineButton("Delete", onClick = { activeClicks++ }, color = Rams.Red)
                HairlineButton("Send", onClick = { idleClicks++ }, color = Rams.QuietInk)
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
        composeRule.setContent {
            StatusLine(
                state = StatusLineState(
                    time = "09:41",
                    date = "Sun 13 Dec",
                    ongoingCallDuration = "06:02",
                ),
                onStatusClick = { statusClicks++ },
                onCallClick = { callClicks++ },
            )
        }

        val callNode = composeRule.onNodeWithText("On a call  06:02")
        callNode.assertHeightIsAtLeast(Device.HoleCentre * 2)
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
        statusNode.assertHeightIsAtLeast(Device.HoleCentre * 2)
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
}
