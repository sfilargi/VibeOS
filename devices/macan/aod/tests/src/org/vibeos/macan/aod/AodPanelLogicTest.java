// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.aod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class AodPanelLogicTest {
    private static final class FakeSink implements AodPanelLogic.PanelSink {
        final List<String> writes = new ArrayList<>();
        final List<Boolean> sensorStates = new ArrayList<>();

        @Override
        public void setPanelFeature(int featureId, int value) {
            writes.add(featureId + "=" + value);
        }

        @Override
        public void setLuxAodSensorEnabled(boolean enabled) {
            sensorStates.add(enabled);
        }
    }

    private static final class FakeScheduler implements AodPanelLogic.Scheduler {
        Runnable pending;
        long lastDelayMs = -1;
        int cancels;

        @Override
        public void schedule(Runnable action, long delayMs) {
            pending = action;
            lastDelayMs = delayMs;
        }

        @Override
        public void cancel(Runnable action) {
            if (pending == action) {
                pending = null;
                cancels++;
            }
        }

        void fire() {
            if (pending != null) {
                Runnable r = pending;
                pending = null;
                r.run();
            }
        }
    }

    @Test
    public void bootSetsClassicLongruiAndAutoBrightnessMode() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onBoot(true);
        assertEquals(List.of("217=0", "245=1"), sink.writes);

        // Duplicate setting does not rewrite.
        logic.onAutoBrightnessSettingChanged(true);
        assertEquals(List.of("217=0", "245=1"), sink.writes);

        // Switching to manual writes 245=0.
        logic.onAutoBrightnessSettingChanged(false);
        assertEquals(List.of("217=0", "245=1", "245=0"), sink.writes);
    }

    @Test
    public void ignoresLuxAodWhenNotDozing() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_OFF);
        logic.onLuxAodEvent(1.0f);
        logic.onLuxAodEvent(0.0f);
        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_ON);
        logic.onLuxAodEvent(1.0f);

        assertTrue(sink.writes.isEmpty());
        assertTrue(sink.sensorStates.isEmpty());
    }

    @Test
    public void initialEventImmediateThenDebounced500Ms() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_DOZE);
        assertTrue(logic.isInDoze());
        assertEquals(List.of(true), sink.sensorStates);

        // First event (bright >= 50 lux -> 1.0f) writes id 7 = 0 immediately.
        logic.onLuxAodEvent(1.0f);
        assertEquals(List.of("7=0"), sink.writes);
        assertEquals(-1, sched.lastDelayMs);

        // Subsequent dark event (0.0f) is debounced by 500 ms.
        logic.onLuxAodEvent(0.0f);
        assertEquals(List.of("7=0"), sink.writes);
        assertEquals(AodPanelLogic.LIGHT_DEBOUNCE_MS, sched.lastDelayMs);

        // Firing the timer writes id 7 = 1.
        sched.fire();
        assertEquals(List.of("7=0", "7=1"), sink.writes);
    }

    @Test
    public void bounceBackWithinDebounceCancelsPendingSwitch() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_DOZE_SUSPEND);
        logic.onLuxAodEvent(0.0f); // immediate dark -> 7=1
        assertEquals(List.of("7=1"), sink.writes);

        // Transient bright spike scheduled...
        logic.onLuxAodEvent(1.0f);
        assertTrue(sched.pending != null);
        // ...then reverts to dark before 500 ms expires -> cancelled, no extra write.
        logic.onLuxAodEvent(0.0f);
        assertEquals(null, sched.pending);
        assertEquals(1, sched.cancels);
        assertEquals(List.of("7=1"), sink.writes);
    }

    @Test
    public void leavingDozeCancelsPendingAndUnregistersSensor() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_DOZE);
        logic.onLuxAodEvent(1.0f); // 7=0
        logic.onLuxAodEvent(0.0f); // pending 7=1

        // DOZE -> DOZE_SUSPEND stays in doze without re-registering.
        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_DOZE_SUSPEND);
        assertEquals(List.of(true), sink.sensorStates);
        assertTrue(sched.pending != null);

        // DOZE_SUSPEND -> OFF leaves doze, cancels pending write, unregisters sensor.
        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_OFF);
        assertFalse(logic.isInDoze());
        assertEquals(null, sched.pending);
        assertEquals(List.of(true, false), sink.sensorStates);
        assertEquals(List.of("7=0"), sink.writes);
    }

    @Test
    public void scheduledDebounceIsAlwaysBalancedByFireOrCancel() {
        FakeSink sink = new FakeSink();
        FakeScheduler sched = new FakeScheduler();
        AodPanelLogic logic = new AodPanelLogic(sink, sched);

        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_DOZE_SUSPEND);
        logic.onLuxAodEvent(1.0f); // immediate 7=0
        assertEquals(null, sched.pending);

        // Schedule dark, duplicate dark does not reschedule.
        logic.onLuxAodEvent(0.0f);
        Runnable first = sched.pending;
        assertTrue(first != null);
        logic.onLuxAodEvent(0.0f);
        assertEquals(first, sched.pending);
        assertEquals(0, sched.cancels);

        // Fire completes debounce cleanly.
        sched.fire();
        assertEquals(null, sched.pending);
        assertEquals(List.of("7=0", "7=1"), sink.writes);

        // Schedule bright, then leave doze -> cancelled cleanly.
        logic.onLuxAodEvent(1.0f);
        assertTrue(sched.pending != null);
        logic.onDisplayStateChanged(AodPanelLogic.DISPLAY_STATE_ON);
        assertEquals(null, sched.pending);
        assertEquals(1, sched.cancels);
    }
}
