// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Smart charging's window, the fixed-schedule variant (owner decision; see README).
 *
 * Stock (x8/f ChargeProtectionController) takes protectEnd as the earliest of the next alarm,
 * the next calendar event and DeepThinker's predicted wake-up, and protectStart as the
 * predicted sleep start. VibeOS has a single user-set "ready by" time instead: protectEnd is
 * its next occurrence, and the window opens as far before it as stock ever holds. The rest is
 * stock's arithmetic (x8/f U() and I()):
 * <ul>
 * <li>realStop = protectEnd - RecoveryChargingDuration (90 min), when the hold is released so
 *     the battery is full by protectEnd;</li>
 * <li>a hold needs start <= now < realStop, protectEnd - now <= 12 h 10 min and level < 100.</li>
 * </ul>
 */
final class SmartSchedule {
    /** r6.a.J(), RecoveryChargingDuration: 5 400 000 ms. */
    static final long RECOVERY_MS = 5_400_000L;
    /** x8/f I(): protectEnd - now <= 43 800 000 ms (12 h 10 min). */
    static final long MAX_TO_END_MS = 43_800_000L;
    /** x8/f K(): the start alarm is set when the start is at most an hour away. */
    static final long START_LEAD_MS = 3_600_000L;
    /** VibeOS default "ready by" time, 07:00 (stock has no such setting). */
    static final int DEFAULT_MINUTE = 7 * 60;

    final long now;
    final long start;
    final long end;
    final long realStop;

    private SmartSchedule(long now, long end) {
        this.now = now;
        this.end = end;
        this.realStop = end - RECOVERY_MS;
        this.start = end - MAX_TO_END_MS;
    }

    /** The window around now for a "ready by" time given as minutes after local midnight. */
    static SmartSchedule at(long now, int minuteOfDay, TimeZone tz) {
        return new SmartSchedule(now, nextOccurrence(now, minuteOfDay, tz));
    }

    /** The first wall-clock minuteOfDay strictly after now, in tz (DST-safe via Calendar). */
    static long nextOccurrence(long now, int minuteOfDay, TimeZone tz) {
        int m = Math.floorMod(minuteOfDay, 24 * 60);
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, m / 60);
        c.set(Calendar.MINUTE, m % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return c.getTimeInMillis();
    }

    /** x8/f I(): a hold may run now. */
    boolean inWindow(int level) {
        return start <= now && now < realStop && end - now <= MAX_TO_END_MS && level < 100;
    }

    /** x8/f K(): 0 < start - now <= 1 h, so the start alarm should be set at {@link #start}. */
    boolean startSoon() {
        long d = start - now;
        return 0 < d && d <= START_LEAD_MS;
    }

    /** x8/f U(): a "Charge normally this time" press at t was inside this window. */
    boolean closedInWindow(long lastClose) {
        return start < lastClose && lastClose <= end;
    }

    /** "HH:mm" for the settings summary. */
    static String hhmm(int minuteOfDay) {
        int m = Math.floorMod(minuteOfDay, 24 * 60);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", m / 60, m % 60);
    }
}
