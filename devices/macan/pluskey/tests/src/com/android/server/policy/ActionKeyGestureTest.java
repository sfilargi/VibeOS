// SPDX-License-Identifier: Apache-2.0
package com.android.server.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The press timing of ActionKeyGesture (compiled from the exported frameworks/base patch). */
public class ActionKeyGestureTest {
    private static final long LP = 495;

    @Test
    public void shortPressIsATap() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        assertTrue(g.down(1000));
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(1000 + LP - 1));
        assertFalse(g.isDown());
    }

    @Test
    public void liveCapturedShortPressesAreTaps() {
        // Live phone capture (2026-12-15): short presses 0.15 s and 0.17 s.
        ActionKeyGesture g = new ActionKeyGesture(LP);
        assertTrue(g.down(10_000));
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(10_150));
        assertTrue(g.down(20_000));
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(20_170));
    }

    @Test
    public void holdFiresALongPressThenUp() {
        // Live phone capture (2026-12-15): long press 1.99 s.
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(1000);
        assertTrue(g.longPressTimeout());
        assertEquals(ActionKeyGesture.LONG_PRESS_UP, g.up(2990));
        // A second timeout for the same press does nothing.
        assertFalse(g.longPressTimeout());
    }

    @Test
    public void longPressFiresOnce() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        assertTrue(g.longPressTimeout());
        assertFalse(g.longPressTimeout());
    }

    @Test
    public void releaseAtTheThresholdBeforeTheTimerIsNeither() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        // Up processed at exactly the threshold while the timer has not run yet.
        assertEquals(ActionKeyGesture.NONE, g.up(LP));
        // The timer then finds no press.
        assertFalse(g.longPressTimeout());
    }

    @Test
    public void releaseAfterTheTimerFiredIsALongPressEvenIfEarlyByTheClock() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        assertTrue(g.longPressTimeout());
        assertEquals(ActionKeyGesture.LONG_PRESS_UP, g.up(LP - 5));
    }

    @Test
    public void anotherKeyCancelsAPendingLongPress() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        g.cancelLongPress();
        assertFalse(g.longPressTimeout());
        // Released after the threshold: nothing (stock). Before it: still a tap.
        assertEquals(ActionKeyGesture.NONE, g.up(900));
        g.down(2000);
        g.cancelLongPress();
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(2100));
    }

    @Test
    public void anotherKeyDoesNotCancelAFiredLongPress() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        assertTrue(g.longPressTimeout());
        g.cancelLongPress();
        assertEquals(ActionKeyGesture.LONG_PRESS_UP, g.up(900));
    }

    @Test
    public void upWithoutDownAndDoubleDownAreIgnored() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        assertEquals(ActionKeyGesture.NONE, g.up(10));
        assertFalse(g.longPressTimeout());
        assertTrue(g.down(100));
        assertFalse(g.down(200));
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(300));
    }

    @Test
    public void pressesAreIndependent() {
        ActionKeyGesture g = new ActionKeyGesture(LP);
        g.down(0);
        g.longPressTimeout();
        g.up(600);
        g.down(1000);
        assertEquals(ActionKeyGesture.SINGLE_TAP, g.up(1100));
    }
}
