// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class BypassLogicTest {
    private static final class Rec implements BypassLogic.Out {
        final List<String> log = new ArrayList<>();

        @Override public void send(boolean on, String reason) { log.add((on ? "on:" : "off:") + reason); }
        @Override public void stateOff() { log.add("stateOff"); }
        @Override public void postNotification() { log.add("notify"); }
        @Override public void cancelNotification() { log.add("cancel"); }
        @Override public void armWatchdog(long ms) { log.add("arm" + ms); }
        @Override public void cancelWatchdog() { }
        @Override public void couplingChanged(boolean on) { log.add("coupling" + on); }

        List<String> take() {
            List<String> l = new ArrayList<>(log);
            log.clear();
            return l;
        }
    }

    private static List<String> l(String... s) {
        return List.of(s);
    }

    @Test
    public void switchOnBelowThresholdWaitsForTheLevel() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 0, 60, true, true);
        b.onAdditional(1, 0);
        b.onLevel(50);
        b.onState(1);
        assertEquals(l("notify", "couplingtrue"), r.take());
        b.onLevel(60);
        assertEquals(l("on:batterylevel big", "arm180000"), r.take());
        assertTrue(b.active());
        b.onLevel(59);
        assertEquals(l("off:batterylevel small"), r.take());
        assertFalse(b.active());
    }

    @Test
    public void switchOnAboveThresholdStartsNow() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 0, 20, true, true);
        b.onAdditional(2, 0);
        b.onLevel(70);
        b.onState(1);
        assertEquals(l("notify", "on:switch on", "arm180000", "couplingtrue"), r.take());
        b.onState(0);
        assertEquals(l("cancel", "off:switch off", "couplingfalse"), r.take());
    }

    @Test
    public void screenAndWatchdog() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, true, true);
        b.onAdditional(1, 0);
        b.onLevel(50);
        r.take();
        b.onScreenOff();
        assertEquals(l("off:screen off"), r.take());
        b.onWatchdog();
        assertEquals(l("off:watchDog"), r.take());
        b.onScreenOn();
        assertEquals(l("on:screen on", "arm180000"), r.take());
        b.onWatchdog();
        assertEquals(l("on:watchDog", "arm180000"), r.take());
    }

    @Test
    public void unplugTurnsTheSwitchOff() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, true, true);
        b.onAdditional(1, 0);
        b.onLevel(50);
        r.take();
        b.onAdditional(0, 0);
        assertEquals(l("cancel", "stateOff", "off:plug out"), r.take());
        // Wireless (4) is not bypass-capable either.
        b.onAdditional(4, 0);
        assertEquals(l("cancel", "stateOff", "off:plug out"), r.take());
    }

    @Test
    public void valueChange() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, true, true);
        b.onAdditional(1, 0);
        b.onLevel(50);
        r.take();
        b.onValue(60);
        assertEquals(l("off:switch level big"), r.take());
        b.onValue(40);
        assertEquals(l("on:switch level small", "arm180000"), r.take());
        b.onValue(20); // already active: nothing
        assertEquals(l(), r.take());
    }

    @Test
    public void kernelTimeoutAndShutdownAndNotification() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, false, true);
        b.onAdditional(1, 0);
        b.onLevel(50); // screen off: no start from a level change
        assertEquals(l(), r.take());
        b.onAdditional(1, BypassLogic.STATUS_TIMEOUT);
        assertEquals(l("on:timeout", "arm180000"), r.take());
        b.onNotificationClose();
        assertEquals(l("cancel", "stateOff", "off:noti off"), r.take());
        b.onShutdown();
        assertEquals(l("stateOff", "off:shutdown"), r.take());
    }

    @Test
    public void otherUsers() {
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, true, false);
        b.onAdditional(1, 0);
        b.onLevel(50);
        assertEquals(l(), r.take());
        b.onUser(true);
        assertEquals(l("on:user change", "arm180000"), r.take());
        b.onUser(false);
        assertEquals(l("off:user change"), r.take());
    }

    @Test
    public void screenEventsSendOnlyForUser0() {
        // Review of release 11, finding 4: stock gates msg 1 and 2 on f242o.
        Rec r = new Rec();
        BypassLogic b = new BypassLogic(r, 1, 20, true, true);
        b.onAdditional(1, 0);
        b.onLevel(50);
        r.take();
        b.onUser(false);
        assertEquals(l("off:user change"), r.take());
        b.onScreenOff();
        b.onScreenOn();
        assertEquals(l(), r.take());
    }
}
