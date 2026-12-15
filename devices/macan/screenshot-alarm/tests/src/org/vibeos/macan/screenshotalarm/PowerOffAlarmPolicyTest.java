// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy;
import org.vibeos.macan.screenshotalarm.core.PowerOffAlarmPolicy.ScheduleDecision;

public class PowerOffAlarmPolicyTest {

    @Test
    public void subtractsTwoMinuteLeadTimeWhenSufficientlyInFuture() {
        long nowWallMs = 1_700_000_000_000L;
        long alarmWallMs = nowWallMs + 30 * 60_000L; // +30 minutes
        long rtcNowSec = 100_000L; // PMIC RTC intentionally offset far from wall clock

        ScheduleDecision d = PowerOffAlarmPolicy.computeSchedule(
                true, alarmWallMs, nowWallMs, rtcNowSec, false);

        assertEquals(ScheduleDecision.Action.SET_RTC, d.action);
        assertEquals(alarmWallMs - 120_000L, d.wakeWallMs);
        // Delta is 28 minutes = 1680 seconds relative to PMIC RTC timebase!
        assertEquals(rtcNowSec + 28 * 60L, d.rtcTargetSec);
    }

    @Test
    public void keepsExactTriggerWhenWithinTwoMinuteLeadWindow() {
        long nowWallMs = 1_700_000_000_000L;
        long alarmWallMs = nowWallMs + 90_000L; // +90s (< 120s buffer)
        long rtcNowSec = 50_000L;

        ScheduleDecision d = PowerOffAlarmPolicy.computeSchedule(
                true, alarmWallMs, nowWallMs, rtcNowSec, false);

        assertEquals(ScheduleDecision.Action.SET_RTC, d.action);
        assertEquals(alarmWallMs, d.wakeWallMs);
        assertEquals(rtcNowSec + 90L, d.rtcTargetSec);
    }

    @Test
    public void shutdownAppliesFiveSecondRemovalBuffer() {
        long nowWallMs = 1_700_000_000_000L;
        long rtcNowSec = 50_000L;

        // 4 seconds away -> pruned on shutdown (<= 5s removal buffer)
        ScheduleDecision pruned = PowerOffAlarmPolicy.computeSchedule(
                true, nowWallMs + 4_000L, nowWallMs, rtcNowSec, true);
        assertEquals(ScheduleDecision.Action.CANCEL_RTC, pruned.action);

        // Exactly 5 seconds away -> pruned on shutdown
        ScheduleDecision boundary = PowerOffAlarmPolicy.computeSchedule(
                true, nowWallMs + 5_000L, nowWallMs, rtcNowSec, true);
        assertEquals(ScheduleDecision.Action.CANCEL_RTC, boundary.action);

        // 6 seconds away -> kept on shutdown
        ScheduleDecision kept = PowerOffAlarmPolicy.computeSchedule(
                true, nowWallMs + 6_000L, nowWallMs, rtcNowSec, true);
        assertEquals(ScheduleDecision.Action.SET_RTC, kept.action);
        assertEquals(rtcNowSec + 6L, kept.rtcTargetSec);
    }

    @Test
    public void disabledOrMissingAlarmCancelsRtc() {
        long nowWallMs = 1_700_000_000_000L;
        long alarmWallMs = nowWallMs + 600_000L;

        assertEquals(
                ScheduleDecision.Action.CANCEL_RTC,
                PowerOffAlarmPolicy.computeSchedule(false, alarmWallMs, nowWallMs, 1000L, false)
                        .action);
        assertEquals(
                ScheduleDecision.Action.CANCEL_RTC,
                PowerOffAlarmPolicy.computeSchedule(true, 0L, nowWallMs, 1000L, false).action);
        assertEquals(
                ScheduleDecision.Action.CANCEL_RTC,
                PowerOffAlarmPolicy.computeSchedule(true, nowWallMs - 1000L, nowWallMs, 1000L, false)
                        .action);
    }

    @Test
    public void negativeRtcReadbackReportsErrorInsteadOfClobbering() {
        long nowWallMs = 1_700_000_000_000L;
        long alarmWallMs = nowWallMs + 600_000L;

        ScheduleDecision d = PowerOffAlarmPolicy.computeSchedule(
                true, alarmWallMs, nowWallMs, -1L, false);
        assertEquals(ScheduleDecision.Action.ERROR_INVALID_RTC, d.action);
    }

    @Test
    public void detectsAlarmBootFromMirroredOrBootReasonProps() {
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("1", "", ""));
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("true", "", ""));
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("", "rtc", ""));
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("", "", "reboot,rtc"));
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("", "cold,rtc", ""));
        assertTrue(PowerOffAlarmPolicy.isAlarmBoot("", "power_off_alarm", ""));
        assertFalse(PowerOffAlarmPolicy.isAlarmBoot("0", "reboot,userrequested", "reboot,normal"));
        assertFalse(PowerOffAlarmPolicy.isAlarmBoot("", "", ""));
    }
}
