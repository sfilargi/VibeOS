// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class BeaconDbRequestBuilderTest {

    @Test
    public void hiddenSsidsAreSkipped() {
        assertTrue(BeaconDbRequestBuilder.isHiddenSsid(null));
        assertTrue(BeaconDbRequestBuilder.isHiddenSsid(""));
        assertTrue(BeaconDbRequestBuilder.isHiddenSsid("\"\""));
        assertTrue(BeaconDbRequestBuilder.isHiddenSsid("   "));
        assertTrue(BeaconDbRequestBuilder.isHiddenSsid("\0\0\0"));
        assertFalse(BeaconDbRequestBuilder.isHiddenSsid("HomeWifi"));
        assertFalse(BeaconDbRequestBuilder.isHiddenSsid("\"Cafe\""));
    }

    @Test
    public void nomapSsidsAreSkippedCaseInsensitively() {
        assertTrue(BeaconDbRequestBuilder.isOptOutSsid("MyNetwork_nomap"));
        assertTrue(BeaconDbRequestBuilder.isOptOutSsid("MyNetwork_NOMAP"));
        assertTrue(BeaconDbRequestBuilder.isOptOutSsid("\"MyNetwork_NoMap\""));
        assertTrue(BeaconDbRequestBuilder.isOptOutSsid("_nomap"));
        assertFalse(BeaconDbRequestBuilder.isOptOutSsid("nomap_prefix"));
        assertFalse(BeaconDbRequestBuilder.isOptOutSsid("MyNetwork"));
    }

    @Test
    public void bssidValidationAndNormalization() {
        assertEquals("aa:bb:cc:dd:ee:ff",
                BeaconDbRequestBuilder.normalizeBssid("AA:BB:CC:DD:EE:FF"));
        assertEquals("02:11:22:33:44:55",
                BeaconDbRequestBuilder.normalizeBssid(" 02:11:22:33:44:55 "));
        // All-zero, broadcast, multicast (LSB of first octet = 1), malformed
        assertNull(BeaconDbRequestBuilder.normalizeBssid("00:00:00:00:00:00"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("ff:ff:ff:ff:ff:ff"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("01:23:45:67:89:ab"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("33:33:00:00:00:01"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("aa-bb-cc-dd-ee-ff"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("aa:bb:cc:dd:ee"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid("zz:bb:cc:dd:ee:ff"));
        assertNull(BeaconDbRequestBuilder.normalizeBssid(null));
    }

    @Test
    public void filterWifiSkipsHiddenNomapInvalidStaleAndDeduplicates() {
        List<WifiObservation> wifi = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Office", -70, 5_000),
                new WifiObservation("aa:bb:cc:dd:ee:01", "Office", -55, 1_000), // duplicate stronger
                new WifiObservation("AA:BB:CC:DD:EE:02", "Neighbor", -62, 10_000),
                new WifiObservation("AA:BB:CC:DD:EE:03", "", -40, 1_000), // hidden
                new WifiObservation("AA:BB:CC:DD:EE:04", null, -40, 1_000), // hidden
                new WifiObservation("AA:BB:CC:DD:EE:05", "Private_nomap", -35, 1_000), // _nomap
                new WifiObservation("AA:BB:CC:DD:EE:06", "Private_NOMAP", -35, 1_000), // _NOMAP
                new WifiObservation("01:00:5e:00:00:01", "Multicast", -40, 1_000), // multicast
                new WifiObservation("00:00:00:00:00:00", "Zero", -40, 1_000), // zero
                new WifiObservation("AA:BB:CC:DD:EE:07", "Stale", -40, 180_000) // > 2 min stale
        );

        BeaconDbRequestBuilder.FilteredQuery q =
                BeaconDbRequestBuilder.filter(wifi, Collections.emptyList());
        assertTrue(q.isQueryable());
        assertEquals(2, q.wifiAps.size());
        assertEquals("aa:bb:cc:dd:ee:01", q.wifiAps.get(0).bssid);
        assertEquals(-55, q.wifiAps.get(0).signalStrengthDbm);
        assertEquals("aa:bb:cc:dd:ee:02", q.wifiAps.get(1).bssid);
        assertEquals(-62, q.wifiAps.get(1).signalStrengthDbm);
    }

    @Test
    public void singleWifiApWithoutCellIsNotQueryable() {
        List<WifiObservation> wifi = Collections.singletonList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "OnlyOne", -60, 1_000));
        BeaconDbRequestBuilder.FilteredQuery q =
                BeaconDbRequestBuilder.filter(wifi, Collections.emptyList());
        assertFalse(q.isQueryable());
        assertNull(BeaconDbRequestBuilder.buildJson(q));
    }

    @Test
    public void capsWifiAtMaxAndKeepsStrongest() {
        List<WifiObservation> wifi = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            String mac = String.format("02:00:00:00:00:%02x", i);
            wifi.add(new WifiObservation(mac, "AP" + i, -90 + i, 1_000));
        }
        BeaconDbRequestBuilder.FilteredQuery q =
                BeaconDbRequestBuilder.filter(wifi, Collections.emptyList());
        assertEquals(BeaconDbRequestBuilder.MAX_WIFI_APS, q.wifiAps.size());
        assertEquals(-61, q.wifiAps.get(0).signalStrengthDbm);
        assertEquals(-80, q.wifiAps.get(q.wifiAps.size() - 1).signalStrengthDbm);
    }

    @Test
    public void buildsMinimalJsonWithWifiAndCellsIncludingNrLongCellId() {
        List<WifiObservation> wifi = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "SecretSsidName", -65, 2_000),
                new WifiObservation("AA:BB:CC:DD:EE:02", "AnotherSsid", -72, 2_000));
        List<CellObservation> cells = Arrays.asList(
                new CellObservation("lte", 310, 410, 12345, 67890123L, -88, true),
                new CellObservation("nr", 310, 410, 54321, 34359738367L, null, false),
                // Invalid cells that must be skipped:
                new CellObservation("cdma", 310, 410, 1, 2, -80, false),
                new CellObservation("lte", 0, 410, 1, 2, -80, false),
                new CellObservation("lte", 310, 410, Integer.MAX_VALUE, 2, -80, false),
                new CellObservation("nr", 310, 410, 1, Long.MAX_VALUE, -80, false));

        BeaconDbRequestBuilder.FilteredQuery q = BeaconDbRequestBuilder.filter(wifi, cells);
        String json = BeaconDbRequestBuilder.buildJson(q);
        assertNotNull(json);

        // Must never leak SSIDs and must explicitly disable IP fallback.
        assertFalse(json.contains("SecretSsidName"));
        assertFalse(json.contains("AnotherSsid"));
        assertTrue(json.startsWith("{\"considerIp\":false,"));

        String expected = "{\"considerIp\":false,"
                + "\"wifiAccessPoints\":["
                + "{\"macAddress\":\"aa:bb:cc:dd:ee:01\",\"signalStrength\":-65},"
                + "{\"macAddress\":\"aa:bb:cc:dd:ee:02\",\"signalStrength\":-72}],"
                + "\"cellTowers\":["
                + "{\"radioType\":\"lte\",\"mobileCountryCode\":310,\"mobileNetworkCode\":410,"
                + "\"locationAreaCode\":12345,\"cellId\":67890123,\"signalStrength\":-88},"
                + "{\"radioType\":\"nr\",\"mobileCountryCode\":310,\"mobileNetworkCode\":410,"
                + "\"locationAreaCode\":54321,\"cellId\":34359738367}]}";
        assertEquals(expected, json);
    }

    @Test
    public void cellOnlyQueryIsValidAndOmitsWifiArray() {
        List<CellObservation> cells = Collections.singletonList(
                new CellObservation("gsm", 262, 1, 100, 200, -75, true));
        BeaconDbRequestBuilder.FilteredQuery q =
                BeaconDbRequestBuilder.filter(Collections.emptyList(), cells);
        assertTrue(q.isQueryable());
        String json = BeaconDbRequestBuilder.buildJson(q);
        assertEquals(
                "{\"considerIp\":false,\"cellTowers\":[{\"radioType\":\"gsm\","
                        + "\"mobileCountryCode\":262,\"mobileNetworkCode\":1,"
                        + "\"locationAreaCode\":100,\"cellId\":200,\"signalStrength\":-75}]}",
                json);
    }

    @Test
    public void needsBlockingWifiScanWhenAllScansAreStaleOrInsufficient() {
        // Empty or all-stale lists require a blocking refresh.
        assertTrue(BeaconDbRequestBuilder.needsBlockingWifiScan(Collections.emptyList()));
        List<WifiObservation> stale = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Office", -60, 121_000),
                new WifiObservation("AA:BB:CC:DD:EE:02", "Cafe", -65, 300_000));
        assertTrue(BeaconDbRequestBuilder.needsBlockingWifiScan(stale));

        // Only 1 usable AP (others hidden / _nomap) still requires a blocking refresh.
        List<WifiObservation> insufficient = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Office", -60, 10_000),
                new WifiObservation("AA:BB:CC:DD:EE:02", "", -50, 5_000),
                new WifiObservation("AA:BB:CC:DD:EE:03", "Home_nomap", -50, 5_000));
        assertTrue(BeaconDbRequestBuilder.needsBlockingWifiScan(insufficient));

        // 2 usable APs within MAX_WIFI_AGE_MS do not need a blocking wait.
        List<WifiObservation> usable = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Office", -60, 90_000),
                new WifiObservation("AA:BB:CC:DD:EE:02", "Cafe", -65, 119_000));
        assertFalse(BeaconDbRequestBuilder.needsBlockingWifiScan(usable));
    }

    @Test
    public void blockingWifiScanRespectsFreshnessAndCooldownInZeroOrOneApEnvironments() {
        long cooldownMs = 30_000L;

        // Outdoors (0 APs): first lookup triggers a blocking scan; 15 s later is throttled;
        // at 30 s cooldown elapses and allows the next scan.
        assertTrue(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                Collections.emptyList(), 100_000L, Long.MIN_VALUE, cooldownMs));
        assertFalse(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                Collections.emptyList(), 115_000L, 100_000L, cooldownMs));
        assertFalse(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                Collections.emptyList(), 129_999L, 100_000L, cooldownMs));
        assertTrue(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                Collections.emptyList(), 130_000L, 100_000L, cooldownMs));

        // Single-router home (1 fresh AP, age <= 30 s): must NOT re-scan even if cooldown elapsed.
        List<WifiObservation> singleFresh = Collections.singletonList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Home", -55, 15_000));
        assertFalse(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                singleFresh, 200_000L, Long.MIN_VALUE, cooldownMs));

        // Single-router home once scan ages past 30 s and cooldown elapsed: allowed to re-scan.
        List<WifiObservation> singleAged = Collections.singletonList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Home", -55, 35_000));
        assertTrue(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                singleAged, 200_000L, 160_000L, cooldownMs));
        assertFalse(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                singleAged, 180_000L, 160_000L, cooldownMs));

        // Stationary stale-scan loop (> 2 min): breaks immediately once cooldown has elapsed.
        List<WifiObservation> stale = Arrays.asList(
                new WifiObservation("AA:BB:CC:DD:EE:01", "Office", -60, 125_000),
                new WifiObservation("AA:BB:CC:DD:EE:02", "Cafe", -65, 130_000));
        assertTrue(BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                stale, 300_000L, 160_000L, cooldownMs));
    }
}
