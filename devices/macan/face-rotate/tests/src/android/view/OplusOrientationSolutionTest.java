/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package android.view;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.StrictMode;
import android.os.SystemProperties;

import org.junit.Test;

import java.io.File;
import java.io.StringReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

public class OplusOrientationSolutionTest {

    private static final String STOCK_XML = ""
            + "<?xml version='1.0' encoding='utf-8'?>\n"
            + "<filter-conf>\n"
            + "    <OrientationEventListener>\n"
            + "        <version>20251024</version>\n"
            + "        <solution>0</solution>\n"
            + "        <sample_rate>-1</sample_rate>\n"
            + "        <filter_param>0.8</filter_param>\n"
            + "        <resample_delay>100</resample_delay>\n"
            + "        <solutions_override>\n"
            + "            <item app=\"com.tencent.mm\" solution=\"1\" sample_rate=\"3\" filter_param=\"0.6\" resample_delay=\"100\"/>\n"
            + "            <item app=\"com.youku.phone\" solution=\"1\" sample_rate=\"3\" filter_param=\"0.6\" resample_delay=\"100\"/>\n"
            + "        </solutions_override>\n"
            + "    </OrientationEventListener>\n"
            + "</filter-conf>\n";

    private static OplusOrientationSolution newInstance(OplusOrientationSolution.Solution sol)
            throws Exception {
        Constructor<OplusOrientationSolution> ctor =
                OplusOrientationSolution.class.getDeclaredConstructor(
                        OplusOrientationSolution.Solution.class);
        ctor.setAccessible(true);
        return ctor.newInstance(sol);
    }

    @Test
    public void parseStockConfigAndOverrides() {
        OplusOrientationSolution.Config cfg =
                OplusOrientationSolution.parseConfig(new StringReader(STOCK_XML));
        assertEquals(20251024, cfg.version);

        OplusOrientationSolution.Solution def = cfg.getForPackage("com.example.app");
        assertEquals(0, def.solution);
        assertEquals(-1, def.sampleDelay);
        assertEquals(0.8f, def.filterParam, 1e-6f);
        assertEquals(100L, def.resampleDelayMs);

        OplusOrientationSolution.Solution mm = cfg.getForPackage("com.tencent.mm");
        assertEquals(1, mm.solution);
        assertEquals(3, mm.sampleDelay);
        assertEquals(0.6f, mm.filterParam, 1e-6f);
        assertEquals(100L, mm.resampleDelayMs);

        OplusOrientationSolution.Solution youku = cfg.getForPackage("com.youku.phone");
        assertEquals(1, youku.solution);
        assertEquals(3, youku.sampleDelay);
        assertEquals(0.6f, youku.filterParam, 1e-6f);
        assertEquals(100L, youku.resampleDelayMs);
    }

    @Test
    public void missingFileFallsBackToDefaultSolution0() {
        OplusOrientationSolution.Config cfg =
                OplusOrientationSolution.loadConfigFromFile(new File("/nonexistent/sensor.xml"));
        assertEquals(-1, cfg.version);
        assertEquals(0, cfg.getForPackage("com.tencent.mm").solution);
    }

    @Test
    public void invalidOverrideItemIsRejected() {
        String xml = "<filter-conf><OrientationEventListener>"
                + "<version>1</version><solution>0</solution>"
                + "<solutions_override>"
                + "<item app=\"bad.sol\" solution=\"9\" sample_rate=\"3\" filter_param=\"0.6\" resample_delay=\"100\"/>"
                + "<item app=\"bad.filter\" solution=\"1\" sample_rate=\"3\" filter_param=\"1.5\" resample_delay=\"100\"/>"
                + "<item app=\"good.defaults\" solution=\"1\"/>"
                + "</solutions_override>"
                + "</OrientationEventListener></filter-conf>";
        OplusOrientationSolution.Config cfg =
                OplusOrientationSolution.parseConfig(new StringReader(xml));
        assertEquals(0, cfg.getForPackage("bad.sol").solution);
        assertEquals(0, cfg.getForPackage("bad.filter").solution);

        OplusOrientationSolution.Solution good = cfg.getForPackage("good.defaults");
        assertEquals(1, good.solution);
        assertEquals(-1, good.sampleDelay);
        assertEquals(0.8f, good.filterParam, 1e-6f);
        assertEquals(100L, good.resampleDelayMs);
    }

    @Test
    public void disabledByDefaultProperty() {
        SystemProperties.BOOLS.clear();
        assertFalse(OplusOrientationSolution.isEnabled());
        assertNull(OplusOrientationSolution.createIfEnabled(new Context("com.tencent.mm")));

        SystemProperties.BOOLS.put(OplusOrientationSolution.PROP_ENABLED, true);
        assertTrue(OplusOrientationSolution.isEnabled());
        assertNotNull(OplusOrientationSolution.createIfEnabled(new Context("com.tencent.mm")));
        SystemProperties.BOOLS.clear();
    }

    @Test
    public void sensorTypeSelectionGravityOnlyWithRealGyro() throws Exception {
        OplusOrientationSolution.Solution gravitySol =
                new OplusOrientationSolution.Solution(2, 3, -1.0f, -1L);
        OplusOrientationSolution impl = newInstance(gravitySol);

        SensorManager noGyro = new SensorManager();
        assertEquals(Sensor.TYPE_ACCELEROMETER, impl.getSensorType(noGyro));

        SensorManager pseudoGyro = new SensorManager();
        pseudoGyro.putSensor(new Sensor(Sensor.TYPE_GYROSCOPE, "qti pseudo gyro"));
        assertEquals(Sensor.TYPE_ACCELEROMETER, impl.getSensorType(pseudoGyro));

        SensorManager realGyroNoGravity = new SensorManager();
        realGyroNoGravity.putSensor(new Sensor(Sensor.TYPE_GYROSCOPE, "icm42607 Gyroscope"));
        assertEquals(Sensor.TYPE_ACCELEROMETER, impl.getSensorType(realGyroNoGravity));

        SensorManager realGyroAndGravity = new SensorManager();
        realGyroAndGravity.putSensor(new Sensor(Sensor.TYPE_GYROSCOPE, "icm42607 Gyroscope"));
        realGyroAndGravity.putSensor(new Sensor(Sensor.TYPE_GRAVITY, "qti gravity"));
        assertEquals(Sensor.TYPE_GRAVITY, impl.getSensorType(realGyroAndGravity));
        assertEquals(3, impl.getSampleDelay(0));
    }

    @Test
    public void malformedOverrideItemDoesNotAbortValidOverrides() {
        String xml = "<filter-conf><OrientationEventListener>"
                + "<version>20251024</version><solution>0</solution>"
                + "<solutions_override>"
                + "<item app=\"bad.parse\" solution=\"notanint\" sample_rate=\"3\"/>"
                + "<item app=\"com.tencent.mm\" solution=\"1\" sample_rate=\"3\" filter_param=\"0.6\" resample_delay=\"100\"/>"
                + "</solutions_override>"
                + "</OrientationEventListener></filter-conf>";
        OplusOrientationSolution.Config cfg =
                OplusOrientationSolution.parseConfig(new StringReader(xml));
        assertEquals(0, cfg.getForPackage("bad.parse").solution);
        OplusOrientationSolution.Solution mm = cfg.getForPackage("com.tencent.mm");
        assertEquals(1, mm.solution);
        assertEquals(3, mm.sampleDelay);
        assertEquals(0.6f, mm.filterParam, 1e-6f);
        assertEquals(100L, mm.resampleDelayMs);
    }

    @Test
    public void createIfEnabledGuardsDiskReadWithStrictMode() throws Exception {
        Field cacheField = OplusOrientationSolution.class.getDeclaredField("sCachedConfig");
        cacheField.setAccessible(true);
        cacheField.set(null, null);
        StrictMode.resetCounters();
        SystemProperties.BOOLS.put(OplusOrientationSolution.PROP_ENABLED, true);
        try {
            assertNotNull(OplusOrientationSolution.createIfEnabled(new Context("com.example.app")));
            assertEquals(1, StrictMode.sAllowDiskReadsCount);
            assertEquals(1, StrictMode.sRestorePolicyCount);
            assertNotNull(StrictMode.sLastRestoredPolicy);
            // Second call uses cached config without touching disk or StrictMode again.
            assertNotNull(OplusOrientationSolution.createIfEnabled(new Context("com.example.app")));
            assertEquals(1, StrictMode.sAllowDiskReadsCount);
            assertEquals(1, StrictMode.sRestorePolicyCount);
        } finally {
            SystemProperties.BOOLS.clear();
            cacheField.set(null, null);
        }
    }

    @Test
    public void solution1ResampleLowPassAndGapReset() throws Exception {
        OplusOrientationSolution.Solution mmSol =
                new OplusOrientationSolution.Solution(1, 3, 0.6f, 100L);
        OplusOrientationSolution impl = newInstance(mmSol);

        // Sample 1 at t=100ms seeds the filter with raw values.
        float[] r1 = impl.preProcess(new float[] {0.0f, 10.0f, 0.0f}, 100_000_000L);
        assertArrayEquals(new float[] {0.0f, 10.0f, 0.0f}, r1, 1e-5f);

        // Sample 2 at t=150ms (delta=50ms < 100ms) is dropped; cached values returned.
        float[] r2 = impl.preProcess(new float[] {10.0f, 0.0f, 0.0f}, 150_000_000L);
        assertArrayEquals(new float[] {0.0f, 10.0f, 0.0f}, r2, 1e-5f);

        // Sample 3 at t=210ms (delta=110ms >= 100ms): low-pass filter with alpha=0.6:
        // x = 0 + 0.6*(10-0) = 6.0; y = 10 + 0.6*(0-10) = 4.0
        float[] r3 = impl.preProcess(new float[] {10.0f, 0.0f, 0.0f}, 210_000_000L);
        assertArrayEquals(new float[] {6.0f, 4.0f, 0.0f}, r3, 1e-5f);

        // Sample 4 after > 1000ms gap (t=1500ms): resets to raw before filter.
        float[] r4 = impl.preProcess(new float[] {0.0f, 0.0f, 9.8f}, 1_500_000_000L);
        assertArrayEquals(new float[] {0.0f, 0.0f, 9.8f}, r4, 1e-5f);

        // resetFilter() clears state for next enable().
        impl.resetFilter();
        float[] r5 = impl.preProcess(new float[] {1.0f, 2.0f, 3.0f}, 1_510_000_000L);
        assertArrayEquals(new float[] {1.0f, 2.0f, 3.0f}, r5, 1e-5f);
    }

    @Test
    public void solution0PassesThroughUnmodified() throws Exception {
        OplusOrientationSolution.Solution defSol =
                new OplusOrientationSolution.Solution(0, -1, 0.8f, 100L);
        OplusOrientationSolution impl = newInstance(defSol);
        float[] raw = new float[] {1.5f, -2.5f, 9.1f};
        assertArrayEquals(raw, impl.preProcess(raw, 100_000_000L), 1e-6f);
        assertEquals(2, impl.getSampleDelay(2));
    }
}
