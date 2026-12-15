// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public final class BeaconDbResponseParserTest {

    @Test
    public void parsesValidResponse() {
        BeaconDbFix fix = BeaconDbResponseParser.parse(
                "{\"location\": {\"lat\": 37.7749, \"lng\": -122.4194}, \"accuracy\": 45.2}");
        assertNotNull(fix);
        assertEquals(37.7749, fix.latitude, 1e-6);
        assertEquals(-122.4194, fix.longitude, 1e-6);
        assertEquals(45.2f, fix.accuracyMeters, 1e-3f);
    }

    @Test
    public void ignoresExtraFieldsAndHandlesScientificNotation() {
        BeaconDbFix fix = BeaconDbResponseParser.parse(
                "{\"fallback\":\"lacf\",\"extra\":[1,true,null,{\"a\":\"b\"}],"
                        + "\"accuracy\":1.5e2,\"location\":{\"lng\":13.405,\"lat\":52.52}}");
        assertNotNull(fix);
        assertEquals(52.52, fix.latitude, 1e-6);
        assertEquals(13.405, fix.longitude, 1e-6);
        assertEquals(150.0f, fix.accuracyMeters, 1e-3f);
    }

    @Test
    public void clampsTinyAndHugeAccuracy() {
        BeaconDbFix tiny = BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":1.0,\"lng\":2.0},\"accuracy\":0.5}");
        assertNotNull(tiny);
        assertEquals(BeaconDbResponseParser.MIN_ACCURACY_METERS, tiny.accuracyMeters, 1e-3f);

        BeaconDbFix huge = BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":1.0,\"lng\":2.0},\"accuracy\":99999999}");
        assertNotNull(huge);
        assertEquals(BeaconDbResponseParser.MAX_ACCURACY_METERS, huge.accuracyMeters, 1e-3f);
    }

    @Test
    public void rejectsInvalidOrOutOfRangeResponses() {
        assertNull(BeaconDbResponseParser.parse(null));
        assertNull(BeaconDbResponseParser.parse(""));
        assertNull(BeaconDbResponseParser.parse("{}"));
        assertNull(BeaconDbResponseParser.parse("{\"error\":{\"code\":404}}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":91.0,\"lng\":0.0},\"accuracy\":50}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":0.0,\"lng\":-181.0},\"accuracy\":50}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":0}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":-10}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":10.0},\"accuracy\":50}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0}}"));
        assertNull(BeaconDbResponseParser.parse(
                "{\"location\":{\"lat\":10.0,\"lng\":20.0},\"accuracy\":50} trailing"));
    }
}
