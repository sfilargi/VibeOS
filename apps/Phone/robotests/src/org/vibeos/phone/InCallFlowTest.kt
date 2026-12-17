/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.ParcelUuid
import android.telecom.CallEndpoint
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vibeos.rams.design.RamsScreen

/**
 * End-to-end Robolectric tests for P4.7 InCallService, CallStateRepository, CallNotificationHelper,
 * CallActionReceiver, InCallActivity lifecycle, and interactive incoming/active/DTMF call UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h933dp-xxhdpi")
class InCallFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        CallStateRepository.instance.reset()
    }

    @Test
    fun incomingCallSilenceDeclineAndAnswerFlows() {
        val repo = CallStateRepository()
        val delegate = RecordingCallDelegate(repo)
        repo.attachDelegate(delegate)
        repo.updateCallState(
            ActiveCallUiState(
                callId = "call-1",
                phase = ActiveCallPhase.INCOMING,
                rawNumber = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                contactLabel = "Mobile",
            ),
        )

        composeRule.setContent {
            val state by repo.callState.collectAsState()
            val call = state
            if (call != null) {
                RamsScreen {
                    InCallScreenHost(
                        call = call,
                        enableLiveTicker = false,
                        nowMillisProvider = { 10_000L },
                        onSilence = { repo.silenceRinger() },
                        onDecline = { repo.decline() },
                        onAnswer = { repo.answer() },
                        onToggleMute = { repo.setMuted(it) },
                        onToggleSpeaker = { repo.setSpeaker(it) },
                        onDtmfDigit = { repo.sendDtmfTone(it) },
                        onEndCall = { repo.endCall() },
                        onCloseScreen = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
        composeRule.onNodeWithText("Mobile  \u00B7  +44 7700 900 412").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming call").assertIsDisplayed()

        // Silence ringer -> updates button to disabled "Silenced".
        composeRule.onNodeWithText("Silence").performClick()
        composeRule.waitForIdle()
        assertEquals(1, delegate.silenceCount)
        composeRule.onNodeWithText("Silenced").assertIsDisplayed()
        composeRule.onNodeWithText("Silenced").assertIsNotEnabled()

        // Decline invokes Call.reject path.
        composeRule.onNodeWithText("Decline").performClick()
        assertEquals(1, delegate.declineCount)

        // Answer transitions cleanly to active call.
        composeRule.onNodeWithText("Answer").performClick()
        composeRule.waitForIdle()
        assertEquals(1, delegate.answerCount)
        composeRule.onNodeWithText("On the call").assertIsDisplayed()
    }

    @Test
    fun activeCallMuteSpeakerDtmfCloseElsewhereAndEndCallFlows() {
        val repo = CallStateRepository()
        val delegate = RecordingCallDelegate(repo)
        repo.attachDelegate(delegate)
        repo.updateCallState(
            ActiveCallUiState(
                callId = "call-2",
                phase = ActiveCallPhase.ACTIVE,
                rawNumber = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                contactLabel = "Mobile",
                connectTimeMillis = 100_000L,
                isMuted = false,
                audioRoute = AudioOutputRoute.EARPIECE,
            ),
        )
        var closeScreenCount = 0

        composeRule.setContent {
            val state by repo.callState.collectAsState()
            val call = state
            if (call != null) {
                RamsScreen {
                    InCallScreenHost(
                        call = call,
                        enableLiveTicker = false,
                        nowMillisProvider = { 100_000L + 252_000L },
                        onSilence = { repo.silenceRinger() },
                        onDecline = { repo.decline() },
                        onAnswer = { repo.answer() },
                        onToggleMute = { repo.setMuted(it) },
                        onToggleSpeaker = { repo.setSpeaker(it) },
                        onDtmfDigit = { repo.sendDtmfTone(it) },
                        onEndCall = { repo.endCall() },
                        onCloseScreen = { closeScreenCount++ },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("04:12").assertIsDisplayed()
        composeRule.onNodeWithText("Microphone on").assertIsDisplayed()
        composeRule.onNodeWithText("Sound from the earpiece").assertIsDisplayed()

        // Toggle Mute on.
        composeRule.onNodeWithText("Mute").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), delegate.mutedHistory)
        composeRule.onNodeWithText("They cannot hear you").assertIsDisplayed()

        // Toggle Speaker on.
        composeRule.onNodeWithText("Speaker").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), delegate.speakerHistory)
        composeRule.onNodeWithText("Sound from the speaker").assertIsDisplayed()

        // Open DTMF keypad, send 1, 4, #, verify display and return.
        composeRule.onNodeWithText("Keypad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tones are sent as you press").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("1").performClick()
        composeRule.onNodeWithContentDescription("4").performClick()
        composeRule.onNodeWithContentDescription("Hash").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf('1', '4', '#'), delegate.dtmfSent)
        composeRule.onNodeWithText("1 4 #").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back to Anna Weber").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("On the call").assertIsDisplayed()

        // Close finishes screen WITHOUT ending the call (call continues in StatusLine).
        composeRule.onNodeWithContentDescription("Close").performClick()
        assertEquals(1, closeScreenCount)
        assertEquals(0, delegate.endCallCount)

        // End call disconnects.
        composeRule.onNodeWithText("End call").performClick()
        assertEquals(1, delegate.endCallCount)
    }

    @Test
    fun callStyleNotificationsBuildIncomingFullScreenAndOngoingStatusLineBridge() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val incomingState = ActiveCallUiState(
            callId = "in-1",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+44 7700 900 412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
        )
        val incomingNotif = CallNotificationHelper.buildCallNotification(context, incomingState)
        assertEquals(Notification.CATEGORY_CALL, incomingNotif.category)
        assertNotNull("Incoming call must carry fullScreenIntent", incomingNotif.fullScreenIntent)
        assertNotNull("Incoming call must carry contentIntent", incomingNotif.contentIntent)
        assertTrue((incomingNotif.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(
            Notification.CallStyle::class.java.name,
            incomingNotif.extras.getString(Notification.EXTRA_TEMPLATE),
        )

        val connectMs = 1_797_192_000_000L
        val activeState = incomingState.copy(
            phase = ActiveCallPhase.ACTIVE,
            connectTimeMillis = connectMs,
        )
        val activeNotif = CallNotificationHelper.buildCallNotification(context, activeState)
        assertEquals(Notification.CATEGORY_CALL, activeNotif.category)
        assertNull("Ongoing call must not fire fullScreenIntent", activeNotif.fullScreenIntent)
        assertNotNull("Ongoing call must carry contentIntent to return to InCallActivity", activeNotif.contentIntent)
        assertEquals(connectMs, activeNotif.`when`)
        assertTrue((activeNotif.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(
            Notification.CallStyle::class.java.name,
            activeNotif.extras.getString(Notification.EXTRA_TEMPLATE),
        )

        // Dialing call before connect keeps when == 0L (matching SystemUI OngoingCallModel.InCall).
        val dialingState = incomingState.copy(
            phase = ActiveCallPhase.DIALING,
            connectTimeMillis = 0L,
        )
        val dialingNotif = CallNotificationHelper.buildCallNotification(context, dialingState)
        assertEquals(0L, dialingNotif.`when`)
    }

    @Test
    fun callActionReceiverRoutesNotificationActionsToRepositoryDelegate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = CallStateRepository.instance
        val delegate = RecordingCallDelegate(repo)
        repo.attachDelegate(delegate)
        val receiver = CallActionReceiver()

        receiver.onReceive(context, Intent(CallNotificationHelper.ACTION_ANSWER))
        receiver.onReceive(context, Intent(CallNotificationHelper.ACTION_DECLINE))
        receiver.onReceive(context, Intent(CallNotificationHelper.ACTION_ANSWER_WAITING))
        receiver.onReceive(context, Intent(CallNotificationHelper.ACTION_DECLINE_WAITING))
        receiver.onReceive(context, Intent(CallNotificationHelper.ACTION_END_CALL))

        assertEquals(1, delegate.answerCount)
        assertEquals(1, delegate.declineCount)
        assertEquals(1, delegate.answerWaitingCount)
        assertEquals(1, delegate.declineWaitingCount)
        assertEquals(1, delegate.endCallCount)
    }

    @Test
    fun callWaitingSurfacesOverActiveCallSupportsAnswerSwapHoldAndDistinctNotification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = CallStateRepository()
        val delegate = RecordingCallDelegate(repo)
        repo.attachDelegate(delegate)
        val waiting = SecondaryCallUiState(
            callId = "call-wait",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+44 7700 900 518",
            formattedNumber = "+44 7700 900 518",
            contactName = "Jonas Berg",
            contactLabel = "Work",
        )
        repo.updateCallState(
            ActiveCallUiState(
                callId = "call-active",
                phase = ActiveCallPhase.ACTIVE,
                rawNumber = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                contactLabel = "Mobile",
                connectTimeMillis = 100_000L,
                waitingCall = waiting,
            ),
        )

        val waitingNotif = CallNotificationHelper.buildWaitingCallNotification(context, waiting)
        assertEquals(Notification.CATEGORY_CALL, waitingNotif.category)
        assertNotNull("Waiting call notification must carry fullScreenIntent", waitingNotif.fullScreenIntent)
        assertTrue(
            CallNotificationHelper.WAITING_CALL_NOTIFICATION_ID != CallNotificationHelper.CALL_NOTIFICATION_ID,
        )
        assertEquals(
            Notification.CallStyle::class.java.name,
            waitingNotif.extras.getString(Notification.EXTRA_TEMPLATE),
        )

        composeRule.setContent {
            val state by repo.callState.collectAsState()
            val call = state
            if (call != null) {
                RamsScreen {
                    InCallScreenHost(
                        call = call,
                        enableLiveTicker = false,
                        nowMillisProvider = { 100_000L + 60_000L },
                        onSilence = { repo.silenceRinger() },
                        onDecline = { repo.decline() },
                        onAnswer = { repo.answer() },
                        onAnswerWaiting = { repo.answerWaitingCall() },
                        onDeclineWaiting = { repo.declineWaitingCall() },
                        onSwapCalls = { repo.swapCalls() },
                        onEndHeldCall = { repo.endHeldCall() },
                        onToggleMute = { repo.setMuted(it) },
                        onToggleSpeaker = { repo.setSpeaker(it) },
                        onDtmfDigit = { repo.sendDtmfTone(it) },
                        onEndCall = { repo.endCall() },
                        onCloseScreen = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
        composeRule.onNodeWithText("Incoming call").assertIsDisplayed()
        composeRule.onNodeWithText("Jonas Berg").assertIsDisplayed()

        // Declining waiting call invokes declineWaitingCall without touching active call.
        composeRule.onNodeWithText("Decline").performClick()
        assertEquals(1, delegate.declineWaitingCount)
        assertEquals(0, delegate.endCallCount)

        // Answering waiting call puts Anna on hold and surfaces Swap / End held controls.
        composeRule.onNodeWithText("Answer").performClick()
        composeRule.waitForIdle()
        assertEquals(1, delegate.answerWaitingCount)
        composeRule.onNodeWithText("Jonas Berg").assertIsDisplayed()
        composeRule.onNodeWithText("On hold  \u00B7  Anna Weber").assertIsDisplayed()

        composeRule.onNodeWithText("Swap").performClick()
        composeRule.waitForIdle()
        assertEquals(1, delegate.swapCount)
        composeRule.onNodeWithText("Anna Weber").assertIsDisplayed()
        composeRule.onNodeWithText("On hold  \u00B7  Jonas Berg").assertIsDisplayed()

        composeRule.onNodeWithText("End held").performClick()
        composeRule.waitForIdle()
        assertEquals(1, delegate.endHeldCount)

        // Single call on hold exposes Resume control.
        repo.transformCallState { it.copy(phase = ActiveCallPhase.HOLDING, heldCall = null, waitingCall = null) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("On hold").assertIsDisplayed()
        composeRule.onNodeWithText("Resume").performClick()
        assertEquals(2, delegate.swapCount)
    }

    @Test
    fun selectTargetEndpointPrefersSpeakerOnAndBluetoothHeadsetEarpieceOff() {
        val earpiece = CallEndpoint("Earpiece", CallEndpoint.TYPE_EARPIECE, ParcelUuid(UUID.randomUUID()))
        val speaker = CallEndpoint("Speaker", CallEndpoint.TYPE_SPEAKER, ParcelUuid(UUID.randomUUID()))
        val headset = CallEndpoint("Headset", CallEndpoint.TYPE_WIRED_HEADSET, ParcelUuid(UUID.randomUUID()))
        val bt = CallEndpoint("Car BT", CallEndpoint.TYPE_BLUETOOTH, ParcelUuid(UUID.randomUUID()))

        assertEquals(speaker, RamsInCallService.selectTargetEndpoint(true, listOf(earpiece, speaker, bt)))
        assertEquals(bt, RamsInCallService.selectTargetEndpoint(false, listOf(earpiece, speaker, headset, bt)))
        assertEquals(headset, RamsInCallService.selectTargetEndpoint(false, listOf(earpiece, speaker, headset)))
        assertEquals(earpiece, RamsInCallService.selectTargetEndpoint(false, listOf(earpiece, speaker)))
    }

    @Test
    fun inCallActivityTracksVisibilityAndFinishesWhenCallEnds() {
        val repo = CallStateRepository.instance
        val visibilityEvents = mutableListOf<Boolean>()
        repo.attachDelegate(
            controlDelegate = RecordingCallDelegate(repo),
            onActivityVisibilityChanged = { visibilityEvents.add(it) },
        )
        repo.updateCallState(
            ActiveCallUiState(
                callId = "act-9",
                phase = ActiveCallPhase.ACTIVE,
                rawNumber = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                connectTimeMillis = System.currentTimeMillis() - 30_000L,
            ),
        )

        val controller = Robolectric.buildActivity(InCallActivity::class.java).create().start().resume()
        assertTrue(repo.inCallActivityVisible.value)
        assertTrue(visibilityEvents.last())
        assertFalse(controller.get().isFinishing)

        // Stopping InCallActivity (e.g. CloseKey) clears visibility while proximity wake lock
        // remains held on earpiece (matching AOSP Dialer).
        controller.pause().stop()
        assertFalse(repo.inCallActivityVisible.value)
        assertFalse(visibilityEvents.last())
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = repo.inCallActivityVisible.value,
            ),
        )

        // Restarting with no call finishes immediately.
        repo.updateCallState(null)
        controller.start()
        assertTrue(controller.get().isFinishing)
        controller.destroy()
    }

    @Test
    fun openKeypadRequestIsConsumedAndResetForSubsequentCalls() {
        val repo = CallStateRepository()
        val delegate = RecordingCallDelegate(repo)
        repo.attachDelegate(delegate)
        repo.updateCallState(
            ActiveCallUiState(
                callId = "call-1",
                phase = ActiveCallPhase.ACTIVE,
                rawNumber = "+44 7700 900 412",
                formattedNumber = "+44 7700 900 412",
                contactName = "Anna Weber",
                connectTimeMillis = 100_000L,
            ),
        )

        composeRule.setContent {
            val state by repo.callState.collectAsState()
            val openKeypadRequests by repo.openKeypadRequests.collectAsState()
            val call = state
            if (call != null) {
                RamsScreen {
                    InCallScreenHost(
                        call = call,
                        openKeypadRequests = openKeypadRequests,
                        onKeypadRequestConsumed = { repo.consumeOpenKeypadRequests() },
                        enableLiveTicker = false,
                        nowMillisProvider = { 110_000L },
                        onSilence = { repo.silenceRinger() },
                        onDecline = { repo.decline() },
                        onAnswer = { repo.answer() },
                        onToggleMute = { repo.setMuted(it) },
                        onToggleSpeaker = { repo.setSpeaker(it) },
                        onDtmfDigit = { repo.sendDtmfTone(it) },
                        onEndCall = { repo.endCall() },
                        onCloseScreen = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("On the call").assertIsDisplayed()

        // onBringToForeground(showDialpad = true) opens keypad once and consumes the request.
        repo.requestOpenKeypad()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tones are sent as you press").assertIsDisplayed()
        assertEquals(0, repo.openKeypadRequests.value)

        // End Call 1 with an unconsumed request queued; updateCallState(null) must reset it.
        repo.requestOpenKeypad()
        assertEquals(1, repo.openKeypadRequests.value)
        repo.updateCallState(null)
        assertEquals(0, repo.openKeypadRequests.value)

        // Subsequent Call 2 must open to the normal call screen, never auto-opening the keypad.
        repo.updateCallState(
            ActiveCallUiState(
                callId = "call-2",
                phase = ActiveCallPhase.ACTIVE,
                rawNumber = "+44 7700 900 518",
                formattedNumber = "+44 7700 900 518",
                contactName = "Jonas Berg",
                connectTimeMillis = 200_000L,
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Jonas Berg").assertIsDisplayed()
        composeRule.onNodeWithText("On the call").assertIsDisplayed()
    }

    @Test
    fun rapidDtmfTonesStopPreviousToneBeforePlayingNext() {
        val events = mutableListOf<String>()
        val scheduled = mutableListOf<Runnable>()
        val cancelled = mutableListOf<Runnable>()
        val scheduler = DtmfToneScheduler(
            durationMs = 180L,
            scheduleStop = { _, task -> scheduled.add(task) },
            cancelStop = { task -> cancelled.add(task) },
        )

        scheduler.play(
            playTone = { events.add("play:1") },
            stopTone = { events.add("stop:1") },
        )
        assertEquals(listOf("play:1"), events)
        assertEquals(1, scheduled.size)

        // Second digit pressed within 180 ms must stop tone 1 before playing tone 4.
        scheduler.play(
            playTone = { events.add("play:4") },
            stopTone = { events.add("stop:4") },
        )
        assertEquals(listOf("play:1", "stop:1", "play:4"), events)
        assertEquals(listOf(scheduled[0]), cancelled)
        assertEquals(2, scheduled.size)

        // Stale first runnable does nothing even if fired; second runnable stops tone 4.
        scheduled[0].run()
        assertEquals(listOf("play:1", "stop:1", "play:4"), events)
        scheduled[1].run()
        assertEquals(listOf("play:1", "stop:1", "play:4", "stop:4"), events)

        // Disconnecting mid-tone stops the active tone and cancels its pending runnable.
        scheduler.play(
            playTone = { events.add("play:#") },
            stopTone = { events.add("stop:#") },
        )
        scheduler.stopActive()
        assertEquals(listOf("play:1", "stop:1", "play:4", "stop:4", "play:#", "stop:#"), events)
        assertTrue(cancelled.contains(scheduled[2]))
    }

    @Test
    fun inCallServiceMuteStateOnlyUpdatesFromOnMuteStateChanged() {
        val service = Robolectric.setupService(RamsInCallService::class.java)
        val field = RamsInCallService::class.java.getDeclaredField("isMuted").apply {
            isAccessible = true
        }
        assertEquals(false, field.getBoolean(service))

        // Calling setCallMuted when Telecom is unbound throws/fails inside InCallService.setMuted;
        // isMuted MUST NOT optimistically flip to true.
        service.setCallMuted(true)
        assertEquals(false, field.getBoolean(service))

        // Only Telecom's authoritative callback updates isMuted.
        service.onMuteStateChanged(true)
        assertEquals(true, field.getBoolean(service))
        service.onMuteStateChanged(false)
        assertEquals(false, field.getBoolean(service))
    }

    private class RecordingCallDelegate(
        private val repo: CallStateRepository,
    ) : CallControlDelegate {
        var answerCount = 0
        var declineCount = 0
        var answerWaitingCount = 0
        var declineWaitingCount = 0
        var swapCount = 0
        var endHeldCount = 0
        var endCallCount = 0
        var silenceCount = 0
        val mutedHistory = mutableListOf<Boolean>()
        val speakerHistory = mutableListOf<Boolean>()
        val dtmfSent = mutableListOf<Char>()

        override fun answer() {
            answerCount++
            repo.transformCallState {
                it.copy(phase = ActiveCallPhase.ACTIVE, connectTimeMillis = 10_000L)
            }
        }

        override fun decline() {
            declineCount++
        }

        override fun answerWaitingCall() {
            answerWaitingCount++
            repo.transformCallState { current ->
                val waiting = current.waitingCall ?: return@transformCallState current
                val previousHeld = SecondaryCallUiState(
                    callId = current.callId,
                    phase = ActiveCallPhase.HOLDING,
                    rawNumber = current.rawNumber,
                    formattedNumber = current.formattedNumber,
                    presentation = current.presentation,
                    contactName = current.contactName,
                    contactLabel = current.contactLabel,
                )
                current.copy(
                    callId = waiting.callId,
                    phase = ActiveCallPhase.ACTIVE,
                    rawNumber = waiting.rawNumber,
                    formattedNumber = waiting.formattedNumber,
                    presentation = waiting.presentation,
                    contactName = waiting.contactName,
                    contactLabel = waiting.contactLabel,
                    waitingCall = null,
                    heldCall = previousHeld,
                )
            }
        }

        override fun declineWaitingCall() {
            declineWaitingCount++
        }

        override fun swapCalls() {
            swapCount++
            repo.transformCallState { current ->
                val held = current.heldCall ?: return@transformCallState current.copy(phase = ActiveCallPhase.ACTIVE)
                val nextHeld = SecondaryCallUiState(
                    callId = current.callId,
                    phase = ActiveCallPhase.HOLDING,
                    rawNumber = current.rawNumber,
                    formattedNumber = current.formattedNumber,
                    presentation = current.presentation,
                    contactName = current.contactName,
                    contactLabel = current.contactLabel,
                )
                current.copy(
                    callId = held.callId,
                    phase = ActiveCallPhase.ACTIVE,
                    rawNumber = held.rawNumber,
                    formattedNumber = held.formattedNumber,
                    presentation = held.presentation,
                    contactName = held.contactName,
                    contactLabel = held.contactLabel,
                    heldCall = nextHeld,
                )
            }
        }

        override fun endHeldCall() {
            endHeldCount++
            repo.transformCallState { it.copy(heldCall = null) }
        }

        override fun endCall() {
            endCallCount++
        }

        override fun silenceRinger() {
            silenceCount++
        }

        override fun setCallMuted(muted: Boolean) {
            mutedHistory.add(muted)
            repo.transformCallState { it.copy(isMuted = muted) }
        }

        override fun setSpeaker(enabled: Boolean) {
            speakerHistory.add(enabled)
            repo.transformCallState {
                it.copy(
                    audioRoute = if (enabled) AudioOutputRoute.SPEAKER else AudioOutputRoute.EARPIECE,
                )
            }
        }

        override fun sendDtmfTone(digit: Char) {
            dtmfSent.add(digit)
        }
    }
}
