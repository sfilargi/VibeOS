// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class TorchHeatLogicTest {
    private static final class FakeHost implements TorchHeatLogic.Host {
        final List<String> events = new ArrayList<>();
        final List<Boolean> horaeCalls = new ArrayList<>();
        boolean setTorchOffResult = true;
        int cameraTorch = -1;
        int hideIcon = -1;
        int setTorchOffCalls;
        long scheduledMs = -1;

        @Override
        public boolean setTorchOff() {
            setTorchOffCalls++;
            events.add("setTorchOff");
            return setTorchOffResult;
        }

        @Override
        public void reportHoraeTorch(boolean on) {
            horaeCalls.add(on);
        }

        @Override
        public void putCameraTorch(int value) {
            cameraTorch = value;
            events.add("cameraTorch=" + value);
        }

        @Override
        public void putFlashlightHideIcon(int value) {
            hideIcon = value;
            events.add("hideIcon=" + value);
        }

        @Override
        public void notifyCountdown(int seconds) {
            events.add("notifyCountdown(" + seconds + ")");
        }

        @Override
        public void notifyUnavailable() {
            events.add("notifyUnavailable");
        }

        @Override
        public void notifyTurnedOff() {
            events.add("notifyTurnedOff");
        }

        @Override
        public void cancelNotifyIn() {
            events.add("cancelNotifyIn");
        }

        @Override
        public void cancelNotifyOut() {
            events.add("cancelNotifyOut");
        }

        @Override
        public void scheduleOff(long delayMs) {
            scheduledMs = delayMs;
            events.add("scheduleOff(" + delayMs + ")");
        }

        @Override
        public void cancelScheduledOff() {
            scheduledMs = -1;
            events.add("cancelScheduledOff");
        }
    }

    @Test
    public void startResetsKeys() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        assertEquals(0, h.cameraTorch);
        assertEquals(0, h.hideIcon);
        // Repeated disTorch=0 or negative does not re-write cameraTorch.
        h.events.clear();
        l.onPolicy(0, false);
        l.onPolicy(-2, false);
        assertTrue(h.events.isEmpty());
    }

    @Test
    public void softWarningIdleWhenTorchOff() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        h.events.clear();

        l.onPolicy(1, false);
        assertEquals(1, h.cameraTorch);
        assertFalse(l.isCountdownActive());
        assertEquals(List.of("cameraTorch=1"), h.events);
    }

    @Test
    public void softCountdownExpiresTurnsOffAndCoolsDown() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        h.events.clear();

        // Enter soft tier (gear 12): 30 s warning.
        l.onPolicy(1, false);
        assertTrue(l.isCountdownActive());
        assertEquals(30_000L, h.scheduledMs);
        assertEquals(List.of("cameraTorch=1", "notifyCountdown(30)", "scheduleOff(30000)"), h.events);

        // 30 s elapses -> turn off torch, cancel warning, post "turned off".
        h.events.clear();
        l.onCountdownExpired();
        assertFalse(l.isCountdownActive());
        assertEquals(1, h.setTorchOffCalls);
        assertEquals(List.of("setTorchOff", "cancelNotifyIn", "notifyTurnedOff"), h.events);

        // CameraManager confirms torch off: our own call, so "turned off" notice stays.
        h.events.clear();
        l.onTorchChanged(false);
        assertFalse(l.isTorchOn());
        assertTrue(h.events.isEmpty());

        // Cool down below gear 12 -> clear keys and "turned off" notice.
        l.onPolicy(0, false);
        assertEquals(0, h.cameraTorch);
        assertEquals(0, h.hideIcon);
        assertTrue(h.events.contains("cancelNotifyOut"));
    }

    @Test
    public void userTapsTurnOffNow() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        l.onPolicy(1, false);
        h.events.clear();

        l.onUserCloseNow();
        assertFalse(l.isCountdownActive());
        assertEquals(List.of("cancelScheduledOff", "setTorchOff", "cancelNotifyIn"), h.events);

        // CameraManager callback arrives after our setTorchOff.
        h.events.clear();
        l.onTorchChanged(false);
        assertTrue(h.events.isEmpty());
    }

    @Test
    public void userTurnsTorchOffManuallyCancelsCountdown() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        l.onPolicy(1, false);
        h.events.clear();

        l.onTorchChanged(false);
        assertFalse(l.isCountdownActive());
        assertEquals(0, h.setTorchOffCalls);
        assertEquals(List.of("cancelScheduledOff", "cancelNotifyIn"), h.events);
    }

    @Test
    public void coolingDuringCountdownLeavesTorchOn() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        l.onPolicy(1, false);
        h.events.clear();

        l.onPolicy(0, false);
        assertFalse(l.isCountdownActive());
        assertEquals(0, h.setTorchOffCalls);
        assertTrue(l.isTorchOn());
        assertEquals(List.of("cameraTorch=0", "hideIcon=0", "cancelScheduledOff", "cancelNotifyIn"), h.events);
    }

    @Test
    public void reenableWhileStillHotStartsFreshCountdown() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onPolicy(1, false);
        h.events.clear();

        l.onTorchChanged(true);
        assertTrue(l.isCountdownActive());
        assertEquals(List.of("notifyCountdown(30)", "scheduleOff(30000)"), h.events);
    }

    @Test
    public void hardProtectTurnsOffImmediatelyAndBlocksReenableUntilCool() {
        FakeHost h = new FakeHost();
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        // Start in soft tier first.
        l.onPolicy(1, false);
        h.events.clear();

        // Escalate to hard tier (gear 14, restrict == 5).
        l.onPolicy(1, true);
        assertTrue(l.isHighTempProtect());
        assertFalse(l.isCountdownActive());
        assertEquals(1, h.hideIcon);
        assertEquals(List.of("cancelScheduledOff", "hideIcon=1", "notifyUnavailable", "setTorchOff"), h.events);

        // CameraManager reports torch off; unavailable notice must remain.
        h.events.clear();
        l.onTorchChanged(false);
        assertTrue(h.events.isEmpty());

        // User tries to turn torch back on while still in hard protect -> immediately turned off.
        h.events.clear();
        l.onTorchChanged(true);
        assertEquals(List.of("setTorchOff"), h.events);
        l.onTorchChanged(false);

        // Exit hard protect (cool to gear 11): clears hideIcon and unavailable notice, torch usable again.
        h.events.clear();
        l.onPolicy(0, false);
        assertFalse(l.isHighTempProtect());
        assertEquals(0, h.hideIcon);
        assertEquals(0, h.cameraTorch);
        assertTrue(h.events.contains("cancelNotifyIn"));

        // Turning torch on now stays on with no warning.
        h.events.clear();
        l.onTorchChanged(true);
        assertTrue(l.isTorchOn());
        assertFalse(l.isCountdownActive());
        assertTrue(h.events.isEmpty());
    }

    @Test
    public void setTorchOffFailureDoesNotWedgeState() {
        FakeHost h = new FakeHost();
        h.setTorchOffResult = false;
        TorchHeatLogic l = new TorchHeatLogic(h);
        l.onStart();
        l.onTorchChanged(true);
        l.onPolicy(1, false);
        h.events.clear();

        l.onCountdownExpired();
        l.onTorchOffFailed();
        assertFalse(l.isTorchOn());
        assertFalse(l.isCountdownActive());
        // horae must be told the torch is off even when setTorchMode(false) threw (B-10).
        assertEquals(List.of(true, false), h.horaeCalls);

        // A late onTorchChanged(false) must not emit a duplicate horae(false).
        l.onTorchChanged(false);
        assertEquals(List.of(true, false), h.horaeCalls);

        // Cooling down and turning torch on later works cleanly and reports horae(true) again.
        l.onPolicy(0, false);
        h.setTorchOffResult = true;
        h.events.clear();
        l.onTorchChanged(true);
        assertTrue(l.isTorchOn());
        assertTrue(h.events.isEmpty());
        assertEquals(List.of(true, false, true), h.horaeCalls);
    }
}
