// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.screenshotalarm.core;

/**
 * Plain-Java power-off alarm scheduling and RTC timebase policy matching stock
 * OnePlus 15R (CPH2771) AlarmManagerServiceExtImpl$PowerOffAlarm and libalarm_jni.so.
 *
 * Key stock invariants (verified from oplus-service-jobscheduler.jar and libalarm_jni.so):
 * - Alarm clock lead-time buffer: 120,000 ms (2 minutes) subtracted before programming RTC
 *   when (alarmTriggerMs - nowWallMs) > leadTimeMs.
 * - Shutdown removal buffer: 5,000 ms (entries whose adjusted wake time <= nowWallMs + 5000
 *   are pruned at ACTION_SHUTDOWN so an imminent/expired alarm does not trigger a spurious wake).
 * - RTC timebase offset: Qualcomm PMIC /dev/rtc0 does not necessarily match CLOCK_REALTIME.
 *   Target RTC epoch seconds MUST be computed as:
 *       rtcTargetSec = rtcNowSec + (adjustedWakeWallMs - nowWallMs) / 1000
 *   matching libalarm_jni.so android::setAlarmToRtc() and /vendor/bin/power_off_alarm.
 */
public final class PowerOffAlarmPolicy {
    /** Stock POWER_OFF_ALARMCLOCK_BUFFER_TIME = 120,000 ms (2 minutes). */
    public static final long ALARM_CLOCK_LEAD_TIME_MS = 120_000L;

    /** Stock POWER_OFF_ALARM_BUFFER_TIME = 150,000 ms (2.5 minutes) for non-clock callers. */
    public static final long DEFAULT_LEAD_TIME_MS = 150_000L;

    /** Stock POWER_OFF_REMOVAL_BUFFER_TIME = 5,000 ms at ACTION_SHUTDOWN. */
    public static final long SHUTDOWN_REMOVAL_BUFFER_MS = 5_000L;

    /** Settings.System toggle controlling whether AlarmClock entries arm the hardware RTC. */
    public static final String SETTING_POWER_OFF_ALARM_ENABLED = "vibeos_power_off_alarm_enabled";
    public static final int DEFAULT_POWER_OFF_ALARM_ENABLED = 1;

    private PowerOffAlarmPolicy() {}

    /** Decision produced by {@link #computeSchedule}. */
    public static final class ScheduleDecision {
        public enum Action {
            /** Program hardware RTC via IAlarm.setAlarm(rtcTargetSec). */
            SET_RTC,
            /** Clear hardware RTC via IAlarm.cancelAlarm(). */
            CANCEL_RTC,
            /** Skip programming due to invalid RTC readback (do not clobber state). */
            ERROR_INVALID_RTC,
        }

        public final Action action;
        /** Adjusted wall-clock wake timestamp (epoch ms), or 0 if not SET_RTC. */
        public final long wakeWallMs;
        /** Target PMIC RTC epoch seconds to pass to IAlarm.setAlarm(), or 0 if not SET_RTC. */
        public final long rtcTargetSec;

        private ScheduleDecision(Action action, long wakeWallMs, long rtcTargetSec) {
            this.action = action;
            this.wakeWallMs = wakeWallMs;
            this.rtcTargetSec = rtcTargetSec;
        }

        public static ScheduleDecision setRtc(long wakeWallMs, long rtcTargetSec) {
            return new ScheduleDecision(Action.SET_RTC, wakeWallMs, rtcTargetSec);
        }

        public static ScheduleDecision cancelRtc() {
            return new ScheduleDecision(Action.CANCEL_RTC, 0L, 0L);
        }

        public static ScheduleDecision invalidRtc() {
            return new ScheduleDecision(Action.ERROR_INVALID_RTC, 0L, 0L);
        }
    }

    /**
     * Computes the adjusted wall-clock wake time before programming /dev/rtc0, matching
     * stock AlarmManagerServiceExtImpl$PowerOffAlarm.schedulePoweroffAlarm().
     *
     * @param alarmTriggerWallMs next alarm trigger time in wall-clock epoch ms (0 if none)
     * @param nowWallMs current wall-clock epoch ms
     * @param leadTimeMs lead time to subtract (e.g. {@link #ALARM_CLOCK_LEAD_TIME_MS})
     * @return adjusted wake wall-clock ms, or 0 if alarmTriggerWallMs <= 0
     */
    public static long computeAdjustedWakeWallMs(
            long alarmTriggerWallMs, long nowWallMs, long leadTimeMs) {
        if (alarmTriggerWallMs <= 0L) {
            return 0L;
        }
        long buffer = Math.max(0L, leadTimeMs);
        if (alarmTriggerWallMs - nowWallMs > buffer) {
            return alarmTriggerWallMs - buffer;
        }
        return alarmTriggerWallMs;
    }

    /**
     * Computes whether to arm or cancel the hardware RTC alarm for the given next AlarmClock.
     *
     * @param enabled user toggle state (true by default)
     * @param alarmTriggerWallMs next alarm clock trigger time in wall-clock ms, or 0 if none
     * @param nowWallMs current wall-clock ms (System.currentTimeMillis())
     * @param rtcNowSec current PMIC RTC epoch seconds from IAlarm.getRtcTime()
     * @param isShutdown true during ACTION_SHUTDOWN (applies 5s removal buffer)
     * @return schedule decision
     */
    public static ScheduleDecision computeSchedule(
            boolean enabled,
            long alarmTriggerWallMs,
            long nowWallMs,
            long rtcNowSec,
            boolean isShutdown) {
        if (!enabled || alarmTriggerWallMs <= 0L) {
            return ScheduleDecision.cancelRtc();
        }
        long wakeWallMs = computeAdjustedWakeWallMs(
                alarmTriggerWallMs, nowWallMs, ALARM_CLOCK_LEAD_TIME_MS);
        long minHorizonMs = isShutdown ? SHUTDOWN_REMOVAL_BUFFER_MS : 0L;
        long deltaMs = wakeWallMs - nowWallMs;
        if (deltaMs <= minHorizonMs) {
            return ScheduleDecision.cancelRtc();
        }
        long deltaSec = deltaMs / 1000L;
        if (deltaSec <= 0L) {
            return ScheduleDecision.cancelRtc();
        }
        if (rtcNowSec < 0L) {
            return ScheduleDecision.invalidRtc();
        }
        long rtcTargetSec = rtcNowSec + deltaSec;
        return ScheduleDecision.setRtc(wakeWallMs, rtcTargetSec);
    }

    /**
     * Returns true if boot reason properties indicate the device was powered on by an RTC
     * alarm (either PMIC cold-boot wake or /vendor/bin/power_off_alarm "reboot,rtc" from charger).
     */
    public static boolean isAlarmBoot(
            String vibeosAlarmBootProp,
            String bootReasonProp,
            String sysBootReasonProp) {
        if ("1".equals(vibeosAlarmBootProp) || "true".equalsIgnoreCase(vibeosAlarmBootProp)) {
            return true;
        }
        return isRtcReason(bootReasonProp) || isRtcReason(sysBootReasonProp);
    }

    private static boolean isRtcReason(String reason) {
        if (reason == null || reason.isEmpty()) {
            return false;
        }
        String lower = reason.trim().toLowerCase(java.util.Locale.ROOT);
        return "rtc".equals(lower)
                || "reboot,rtc".equals(lower)
                || lower.endsWith(",rtc")
                || lower.contains("alarm");
    }
}
