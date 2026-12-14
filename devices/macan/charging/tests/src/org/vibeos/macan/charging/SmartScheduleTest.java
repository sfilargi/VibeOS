// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

public class SmartScheduleTest {
    private static final long MIN = 60_000L;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final TimeZone HELSINKI = TimeZone.getTimeZone("Europe/Helsinki");

    private static long at(TimeZone tz, int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(tz);
        c.clear();
        c.set(y, mo - 1, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void eveningPlugIn() {
        long now = at(UTC, 2026, 12, 14, 20, 0);
        SmartSchedule s = SmartSchedule.at(now, 7 * 60, UTC);
        assertEquals(at(UTC, 2026, 12, 15, 7, 0), s.end);
        assertEquals(at(UTC, 2026, 12, 15, 5, 30), s.realStop);
        assertEquals(at(UTC, 2026, 12, 14, 18, 50), s.start);
        assertTrue(s.inWindow(80));
        assertTrue(s.inWindow(99));
        assertFalse(s.inWindow(100));
        assertFalse(s.startSoon());
    }

    @Test
    public void windowOpensTwelveHoursTenMinutesBeforeTheEnd() {
        long end = at(UTC, 2026, 12, 15, 7, 0);
        assertFalse(SmartSchedule.at(end - 43_800_000L - MIN, 7 * 60, UTC).inWindow(80));
        assertTrue(SmartSchedule.at(end - 43_800_000L, 7 * 60, UTC).inWindow(80));
        // An hour before the start: the start alarm is due.
        assertTrue(SmartSchedule.at(end - 43_800_000L - 60 * MIN, 7 * 60, UTC).startSoon());
        assertFalse(SmartSchedule.at(end - 43_800_000L - 61 * MIN, 7 * 60, UTC).startSoon());
    }

    @Test
    public void releasedNinetyMinutesBeforeTheEnd() {
        long realStop = at(UTC, 2026, 12, 15, 5, 30);
        assertTrue(SmartSchedule.at(realStop - 1, 7 * 60, UTC).inWindow(85));
        assertFalse(SmartSchedule.at(realStop, 7 * 60, UTC).inWindow(85));
        // After 05:30 the next end is still today's 07:00, so no hold until the evening.
        SmartSchedule s = SmartSchedule.at(at(UTC, 2026, 12, 15, 6, 0), 7 * 60, UTC);
        assertEquals(at(UTC, 2026, 12, 15, 7, 0), s.end);
        assertFalse(s.inWindow(85));
    }

    @Test
    public void nextOccurrenceIsStrictlyAfterNow() {
        long seven = at(UTC, 2026, 12, 15, 7, 0);
        assertEquals(seven + 24 * 60 * MIN, SmartSchedule.nextOccurrence(seven, 7 * 60, UTC));
        assertEquals(seven, SmartSchedule.nextOccurrence(seven - 1, 7 * 60, UTC));
        assertEquals(seven, SmartSchedule.nextOccurrence(seven, 7 * 60 + 24 * 60, UTC) - 24 * 60 * MIN);
    }

    @Test
    public void wallClockAcrossDaylightSaving() {
        // Helsinki springs forward on 28 Mar 2027 at 03:00 (UTC+2 -> UTC+3).
        long now = at(HELSINKI, 2027, 3, 27, 22, 0);
        SmartSchedule s = SmartSchedule.at(now, 7 * 60, HELSINKI);
        assertEquals(at(HELSINKI, 2027, 3, 28, 7, 0), s.end);
        assertEquals(8 * 60 * MIN, s.end - now); // 9 wall-clock hours, 8 real ones
        assertTrue(s.inWindow(90));
    }

    @Test
    public void chargeNormallyThisTime() {
        SmartSchedule s = SmartSchedule.at(at(UTC, 2026, 12, 14, 23, 0), 7 * 60, UTC);
        assertTrue(s.closedInWindow(at(UTC, 2026, 12, 14, 22, 0)));
        assertFalse(s.closedInWindow(at(UTC, 2026, 12, 14, 18, 0)));
        assertFalse(s.closedInWindow(-1L));
    }

    @Test
    public void hhmm() {
        assertEquals("07:00", SmartSchedule.hhmm(7 * 60));
        assertEquals("23:05", SmartSchedule.hhmm(23 * 60 + 5));
        assertEquals("00:00", SmartSchedule.hhmm(24 * 60));
    }
}
