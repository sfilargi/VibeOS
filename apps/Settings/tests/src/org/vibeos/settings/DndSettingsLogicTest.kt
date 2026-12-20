/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DndSettingsLogicTest {

    @Test
    fun peopleAndSubSummariesMatchAospZenModeSummaryHelper() {
        assertEquals(
            "All people can interrupt",
            DndSettingsLogic.formatPeopleSummary(
                callSenders = DndSettingsLogic.SENDERS_ANY,
                messageSenders = DndSettingsLogic.SENDERS_ANY,
                conversationSenders = DndSettingsLogic.CONVO_ANYONE,
                repeatCallersAllowed = false,
            ),
        )
        assertEquals(
            "No one can interrupt",
            DndSettingsLogic.formatPeopleSummary(
                callSenders = DndSettingsLogic.SENDERS_NONE,
                messageSenders = DndSettingsLogic.SENDERS_NONE,
                conversationSenders = DndSettingsLogic.CONVO_NONE,
                repeatCallersAllowed = false,
            ),
        )
        assertEquals(
            "Repeat callers can interrupt",
            DndSettingsLogic.formatPeopleSummary(
                callSenders = DndSettingsLogic.SENDERS_NONE,
                messageSenders = DndSettingsLogic.SENDERS_NONE,
                conversationSenders = DndSettingsLogic.CONVO_NONE,
                repeatCallersAllowed = true,
            ),
        )
        assertEquals(
            "Some people can interrupt",
            DndSettingsLogic.formatPeopleSummary(
                callSenders = DndSettingsLogic.SENDERS_STARRED,
                messageSenders = DndSettingsLogic.SENDERS_NONE,
                conversationSenders = DndSettingsLogic.CONVO_NONE,
                repeatCallersAllowed = false,
            ),
        )

        assertEquals("Anyone", DndSettingsLogic.formatCallsSummary(DndSettingsLogic.SENDERS_ANY, true))
        assertEquals(
            "Starred contacts and repeat callers",
            DndSettingsLogic.formatCallsSummary(DndSettingsLogic.SENDERS_STARRED, true),
        )
        assertEquals("Contacts", DndSettingsLogic.formatCallsSummary(DndSettingsLogic.SENDERS_CONTACTS, false))
        assertEquals("Repeat callers", DndSettingsLogic.formatCallsSummary(DndSettingsLogic.SENDERS_NONE, true))
        assertEquals("None", DndSettingsLogic.formatCallsSummary(DndSettingsLogic.SENDERS_NONE, false))

        assertEquals(
            "Anyone",
            DndSettingsLogic.formatMessagesSummary(DndSettingsLogic.SENDERS_ANY, DndSettingsLogic.CONVO_ANYONE),
        )
        assertEquals(
            "Contacts and priority conversations",
            DndSettingsLogic.formatMessagesSummary(DndSettingsLogic.SENDERS_CONTACTS, DndSettingsLogic.CONVO_IMPORTANT),
        )
        assertEquals(
            "Priority conversations",
            DndSettingsLogic.formatMessagesSummary(DndSettingsLogic.SENDERS_NONE, DndSettingsLogic.CONVO_IMPORTANT),
        )
        assertEquals(
            "None",
            DndSettingsLogic.formatMessagesSummary(DndSettingsLogic.SENDERS_NONE, DndSettingsLogic.CONVO_NONE),
        )
    }

    @Test
    fun messageAndConversationOverlapRulesMatchAosp() {
        assertEquals(
            Pair(DndSettingsLogic.SENDERS_ANY, DndSettingsLogic.CONVO_ANYONE),
            DndSettingsLogic.applyMessageSenderSelection(
                DndSettingsLogic.SENDERS_NONE,
                DndSettingsLogic.CONVO_NONE,
                DndSettingsLogic.SENDERS_ANY,
            ),
        )
        assertEquals(
            Pair(DndSettingsLogic.SENDERS_NONE, DndSettingsLogic.CONVO_NONE),
            DndSettingsLogic.applyMessageSenderSelection(
                DndSettingsLogic.SENDERS_CONTACTS,
                DndSettingsLogic.CONVO_IMPORTANT,
                DndSettingsLogic.SENDERS_NONE,
            ),
        )
        assertEquals(
            Pair(DndSettingsLogic.SENDERS_STARRED, DndSettingsLogic.CONVO_NONE),
            DndSettingsLogic.applyMessageSenderSelection(
                DndSettingsLogic.SENDERS_ANY,
                DndSettingsLogic.CONVO_ANYONE,
                DndSettingsLogic.SENDERS_STARRED,
            ),
        )
        assertEquals(
            Pair(DndSettingsLogic.SENDERS_NONE, DndSettingsLogic.CONVO_IMPORTANT),
            DndSettingsLogic.applyConversationSenderSelection(
                DndSettingsLogic.SENDERS_ANY,
                DndSettingsLogic.CONVO_IMPORTANT,
            ),
        )
    }

    @Test
    fun appsAndOtherSoundsAndSchedulesSummariesMatchAosp() {
        assertEquals("None", DndSettingsLogic.formatAppsSummary(false, listOf("Clock")))
        assertEquals("No apps can interrupt", DndSettingsLogic.formatAppsSummary(true, emptyList()))
        assertEquals("Clock can interrupt", DndSettingsLogic.formatAppsSummary(true, listOf("Clock")))
        assertEquals(
            "Clock and Calendar can interrupt",
            DndSettingsLogic.formatAppsSummary(true, listOf("Clock", "Calendar")),
        )
        assertEquals(
            "Clock, Calendar, and Messages can interrupt",
            DndSettingsLogic.formatAppsSummary(true, listOf("Clock", "Calendar", "Messages")),
        )
        assertEquals(
            "Clock, Calendar, and 2 more can interrupt",
            DndSettingsLogic.formatAppsSummary(true, listOf("Clock", "Calendar", "Messages", "Phone")),
        )

        assertEquals(
            "Nothing can interrupt",
            DndSettingsLogic.formatOtherSoundsSummary(false, false, false, false, false),
        )
        assertEquals(
            "Alarms and media can interrupt",
            DndSettingsLogic.formatOtherSoundsSummary(true, true, false, false, false),
        )
        assertEquals(
            "Alarms, media, and 2 more can interrupt",
            DndSettingsLogic.formatOtherSoundsSummary(true, true, true, true, false),
        )

        assertEquals("None", DndSettingsLogic.formatSchedulesSummary(emptyList()))
        assertEquals(
            "Sleeping · Sun–Thu · 10:00 PM – 7:00 AM",
            DndSettingsLogic.formatSchedulesSummary(listOf("Sleeping" to "Sun–Thu · 10:00 PM – 7:00 AM")),
        )
        assertEquals(
            "Sleeping and Work",
            DndSettingsLogic.formatSchedulesSummary(listOf("Sleeping" to "", "Work" to "")),
        )
        assertEquals(
            "3 schedules on",
            DndSettingsLogic.formatSchedulesSummary(listOf("A" to "", "B" to "", "C" to "")),
        )
    }

    @Test
    fun visualEffectsPresetsDependenciesAndDurationBucketsMatchAosp() {
        assertEquals(
            "Notifications shown",
            DndSettingsLogic.formatDisplayOptionsSummary(0, hasLed = false),
        )
        val allHidden = DndSettingsLogic.applyVisualPreset(
            DndSettingsLogic.VisualEffectPreset.NO_VISUALS_OR_SOUND,
            0,
            hasLed = false,
        )
        assertEquals(
            "Notifications hidden",
            DndSettingsLogic.formatDisplayOptionsSummary(allHidden, hasLed = false),
        )
        assertTrue((allHidden and DndSettingsLogic.SUPPRESSED_SCREEN_OFF) != 0)
        assertTrue((allHidden and DndSettingsLogic.SUPPRESSED_SCREEN_ON) != 0)

        val shadeOnly = DndSettingsLogic.toggleVisualEffect(0, DndSettingsLogic.SUPPRESSED_NOTIFICATION_LIST, true)
        assertEquals(
            "Notifications partially hidden",
            DndSettingsLogic.formatDisplayOptionsSummary(shadeOnly, hasLed = false),
        )
        assertTrue(DndSettingsLogic.isEffectControlledByShadeSuppression(shadeOnly, DndSettingsLogic.SUPPRESSED_STATUS_BAR))
        assertTrue(DndSettingsLogic.isEffectControlledByShadeSuppression(shadeOnly, DndSettingsLogic.SUPPRESSED_PEEK))
        assertTrue(DndSettingsLogic.isEffectChecked(shadeOnly, DndSettingsLogic.SUPPRESSED_STATUS_BAR))
        assertFalse(DndSettingsLogic.isEffectControlledByShadeSuppression(shadeOnly, DndSettingsLogic.SUPPRESSED_BADGE))

        assertEquals("Until you turn off", DndSettingsLogic.formatDurationSummary(0))
        assertEquals("Ask every time", DndSettingsLogic.formatDurationSummary(-1))
        assertEquals("30 minutes", DndSettingsLogic.formatDurationSummary(30))
        assertEquals("1 hour", DndSettingsLogic.formatDurationSummary(60))
        assertEquals("3 hours", DndSettingsLogic.formatDurationSummary(180))

        assertEquals(45, DndSettingsLogic.stepDurationBucket(60, -1))
        assertEquals(120, DndSettingsLogic.stepDurationBucket(60, +1))
        assertEquals(15, DndSettingsLogic.stepDurationBucket(15, -1))
        assertEquals(720, DndSettingsLogic.stepDurationBucket(720, +1))

        assertEquals("Every day", DndSettingsLogic.formatScheduleDays(DndSettingsLogic.ALL_DAYS))
        assertEquals("Mon–Fri", DndSettingsLogic.formatScheduleDays(listOf(2, 3, 4, 5, 6)))
        assertEquals("Weekends", DndSettingsLogic.formatScheduleDays(listOf(1, 7)))
        assertEquals("10:30 PM", DndSettingsLogic.formatScheduleTime(22, 30, use24Hour = false))
        assertEquals("22:30", DndSettingsLogic.formatScheduleTime(22, 30, use24Hour = true))
    }
}
