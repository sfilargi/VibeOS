/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.phone.incall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vibeos.phone.NumberPresentation

class InCallFormattingTest {

    @Test
    fun formatsElapsedDurationInMmSsAndHMmSs() {
        assertEquals("00:00", InCallFormatting.formatCallElapsed(-5L))
        assertEquals("00:00", InCallFormatting.formatCallElapsed(0L))
        assertEquals("04:12", InCallFormatting.formatCallElapsed(4L * 60 + 12))
        assertEquals("06:02", InCallFormatting.formatCallElapsed(6L * 60 + 2))
        assertEquals("1:02:05", InCallFormatting.formatCallElapsed(3600L + 2 * 60 + 5))

        assertEquals("00:00", InCallFormatting.formatElapsedSince(0L, 1_000_000L))
        assertEquals("04:12", InCallFormatting.formatElapsedSince(100_000L, 100_000L + 252_000L))
    }

    @Test
    fun formatsCallerTitleAndSubtitleForKnownUnknownAndRestricted() {
        val known = ActiveCallUiState(
            callId = "1",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+447700900412",
            formattedNumber = "+44 7700 900 412",
            contactName = "Anna Weber",
            contactLabel = "Mobile",
        )
        assertEquals("Anna Weber", known.displayTitle)
        assertFalse(known.isTitleTabular)
        assertEquals("Mobile  \u00B7  +44 7700 900 412", known.subtitleLine)
        assertTrue(known.isSubtitleTabular)

        val unknown = ActiveCallUiState(
            callId = "2",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+442079460321",
            formattedNumber = "+44 20 7946 0321",
            contactName = null,
            contactLabel = null,
        )
        assertEquals("+44 20 7946 0321", unknown.displayTitle)
        assertTrue(unknown.isTitleTabular)
        assertEquals("Not in People", unknown.subtitleLine)
        assertFalse(unknown.isSubtitleTabular)

        val withheld = ActiveCallUiState(
            callId = "3",
            phase = ActiveCallPhase.INCOMING,
            presentation = NumberPresentation.RESTRICTED,
        )
        assertEquals("Withheld number", withheld.displayTitle)
        assertFalse(withheld.isTitleTabular)
        assertEquals("Number withheld", withheld.subtitleLine)
    }

    @Test
    fun formatsMuteSpeakerPhaseAndDtmfWording() {
        assertEquals("Incoming call", InCallFormatting.formatPhaseLabel(ActiveCallPhase.INCOMING))
        assertEquals("Calling", InCallFormatting.formatPhaseLabel(ActiveCallPhase.DIALING))
        assertEquals("On the call", InCallFormatting.formatPhaseLabel(ActiveCallPhase.ACTIVE))
        assertEquals("On hold", InCallFormatting.formatPhaseLabel(ActiveCallPhase.HOLDING))
        assertEquals("Call ended", InCallFormatting.formatPhaseLabel(ActiveCallPhase.DISCONNECTED))

        assertEquals("They cannot hear you", InCallFormatting.formatMuteSubtitle(true))
        assertEquals("Microphone on", InCallFormatting.formatMuteSubtitle(false))

        assertEquals("Sound from the earpiece", InCallFormatting.formatSpeakerSubtitle(AudioOutputRoute.EARPIECE))
        assertEquals("Sound from the speaker", InCallFormatting.formatSpeakerSubtitle(AudioOutputRoute.SPEAKER))
        assertEquals("Sound from the headset", InCallFormatting.formatSpeakerSubtitle(AudioOutputRoute.WIRED_HEADSET))
        assertEquals("Sound from Bluetooth", InCallFormatting.formatSpeakerSubtitle(AudioOutputRoute.BLUETOOTH))
        assertEquals("Sound from Car Audio", InCallFormatting.formatSpeakerSubtitle(AudioOutputRoute.BLUETOOTH, "Car Audio"))

        assertEquals("", InCallFormatting.formatDtmfTones(""))
        assertEquals("1 4 #", InCallFormatting.formatDtmfTones("14#"))
        assertEquals("* 0 #", InCallFormatting.formatDtmfTones("*0#abc"))
        assertTrue(InCallFormatting.isValidDtmfChar('5'))
        assertTrue(InCallFormatting.isValidDtmfChar('*'))
        assertTrue(InCallFormatting.isValidDtmfChar('#'))
        assertFalse(InCallFormatting.isValidDtmfChar('A'))
    }

    @Test
    fun proximityWakeLockHeldOnEarpieceWhileOffHookEvenWhenBackgrounded() {
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.DIALING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.HOLDING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
        // Follows AOSP Dialer: stays held on earpiece even when InCallActivity is closed/stopped.
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = false,
            ),
        )
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.DIALING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = false,
            ),
        )
        assertTrue(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.HOLDING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = false,
            ),
        )
        // Never held on speaker, Bluetooth, or wired headset.
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.SPEAKER,
                inCallUiVisible = true,
            ),
        )
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.BLUETOOTH,
                inCallUiVisible = true,
            ),
        )
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.ACTIVE,
                route = AudioOutputRoute.WIRED_HEADSET,
                inCallUiVisible = true,
            ),
        )
        // Never held while incoming call is ringing, disconnecting, or disconnected.
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.INCOMING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.DISCONNECTING,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
        assertFalse(
            InCallFormatting.shouldAcquireProximityWakeLock(
                phase = ActiveCallPhase.DISCONNECTED,
                route = AudioOutputRoute.EARPIECE,
                inCallUiVisible = true,
            ),
        )
    }

    @Test
    fun selectsPrimaryCallDeterministically() {
        assertEquals(-1, InCallFormatting.selectPrimaryCallIndex(emptyList()))
        assertEquals(
            1,
            InCallFormatting.selectPrimaryCallIndex(
                listOf(ActiveCallPhase.HOLDING, ActiveCallPhase.ACTIVE),
            ),
        )
        assertEquals(
            0,
            InCallFormatting.selectPrimaryCallIndex(
                listOf(ActiveCallPhase.INCOMING, ActiveCallPhase.HOLDING),
            ),
        )
    }

    @Test
    fun selectsWaitingAndHeldSecondaryCallsWithoutCollidingWithPrimary() {
        val activeAndWaiting = listOf(ActiveCallPhase.ACTIVE, ActiveCallPhase.INCOMING)
        val primary = InCallFormatting.selectPrimaryCallIndex(activeAndWaiting)
        assertEquals(0, primary)
        assertEquals(1, InCallFormatting.selectWaitingCallIndex(activeAndWaiting, primary))
        assertEquals(-1, InCallFormatting.selectHeldCallIndex(activeAndWaiting, primary))

        val activeAndHeld = listOf(ActiveCallPhase.ACTIVE, ActiveCallPhase.HOLDING)
        assertEquals(0, InCallFormatting.selectPrimaryCallIndex(activeAndHeld))
        assertEquals(-1, InCallFormatting.selectWaitingCallIndex(activeAndHeld, 0))
        assertEquals(1, InCallFormatting.selectHeldCallIndex(activeAndHeld, 0))

        // When only INCOMING + HOLDING exist, INCOMING is primary and HOLDING is secondary.
        val incomingAndHeld = listOf(ActiveCallPhase.INCOMING, ActiveCallPhase.HOLDING)
        assertEquals(0, InCallFormatting.selectPrimaryCallIndex(incomingAndHeld))
        assertEquals(-1, InCallFormatting.selectWaitingCallIndex(incomingAndHeld, 0))
        assertEquals(1, InCallFormatting.selectHeldCallIndex(incomingAndHeld, 0))

        // Single held call is primary itself, not a secondary held call.
        assertEquals(-1, InCallFormatting.selectHeldCallIndex(listOf(ActiveCallPhase.HOLDING), 0))

        val waitingKnown = SecondaryCallUiState(
            callId = "wait-1",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+447700900518",
            formattedNumber = "+44 7700 900 518",
            contactName = "Jonas Berg",
            contactLabel = "Work",
        )
        assertEquals("Jonas Berg", waitingKnown.displayTitle)
        assertFalse(waitingKnown.isTitleTabular)
        assertEquals("Work  \u00B7  +44 7700 900 518", waitingKnown.subtitleLine)

        val waitingUnknown = SecondaryCallUiState(
            callId = "wait-2",
            phase = ActiveCallPhase.INCOMING,
            rawNumber = "+442079460321",
            formattedNumber = "+44 20 7946 0321",
        )
        assertEquals("+44 20 7946 0321", waitingUnknown.displayTitle)
        assertTrue(waitingUnknown.isTitleTabular)
        assertEquals("Not in People", waitingUnknown.subtitleLine)
    }
}
