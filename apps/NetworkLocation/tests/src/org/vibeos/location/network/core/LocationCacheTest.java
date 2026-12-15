// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicLong;

public final class LocationCacheTest {

    private static BeaconDbRequestBuilder.FilteredQuery wifiQuery(String... macs) {
        WifiObservation[] obs = new WifiObservation[macs.length];
        for (int i = 0; i < macs.length; i++) {
            obs[i] = new WifiObservation(macs[i], "AP" + i, -60 - i, 1_000);
        }
        return BeaconDbRequestBuilder.filter(Arrays.asList(obs), Collections.emptyList());
    }

    private static BeaconDbRequestBuilder.FilteredQuery cellQuery(long cid) {
        return BeaconDbRequestBuilder.filter(
                Collections.emptyList(),
                Collections.singletonList(
                        new CellObservation("lte", 310, 410, 100, cid, -85, true)));
    }

    @Test
    public void exactAndHighOverlapWifiHitsAndLowOverlapMisses() {
        AtomicLong now = new AtomicLong(10_000L);
        LocationCache cache = new LocationCache(now::get);
        BeaconDbFix fix = new BeaconDbFix(48.8566, 2.3522, 35.0f);

        BeaconDbRequestBuilder.FilteredQuery q1 = wifiQuery(
                "02:00:00:00:00:01", "02:00:00:00:00:02", "02:00:00:00:00:03");
        cache.putPositive(q1, fix);

        // Exact hit
        LocationCache.LookupResult r1 = cache.lookup(q1);
        assertTrue(r1.hit);
        assertNotNull(r1.fix);
        assertEquals(48.8566, r1.fix.latitude, 1e-6);

        // Overlap 2/3 (Jaccard = 2/3 = 0.667 >= 0.5) -> hit
        BeaconDbRequestBuilder.FilteredQuery q2 = wifiQuery(
                "02:00:00:00:00:01", "02:00:00:00:00:02");
        LocationCache.LookupResult r2 = cache.lookup(q2);
        assertTrue(r2.hit);
        assertNotNull(r2.fix);

        // Overlap 1/4 (Jaccard = 0.25 < 0.5) -> miss
        BeaconDbRequestBuilder.FilteredQuery q3 = wifiQuery(
                "02:00:00:00:00:01", "02:00:00:00:00:99");
        LocationCache.LookupResult r3 = cache.lookup(q3);
        assertFalse(r3.hit);
    }

    @Test
    public void cellOnlyHitAndExpiry() {
        AtomicLong now = new AtomicLong(1_000L);
        LocationCache cache = new LocationCache(now::get, 8, 5_000L, 1_000L);
        BeaconDbFix fix = new BeaconDbFix(35.6762, 139.6503, 500.0f);

        BeaconDbRequestBuilder.FilteredQuery c1 = cellQuery(11111L);
        cache.putPositive(c1, fix);
        assertTrue(cache.lookup(c1).hit);
        assertFalse(cache.lookup(cellQuery(22222L)).hit);

        // Advance past positive TTL
        now.addAndGet(5_000L);
        assertFalse(cache.lookup(c1).hit);
        assertEquals(0, cache.size());
    }

    @Test
    public void negativeCacheHasShorterTtlAndClearEmpties() {
        AtomicLong now = new AtomicLong(1_000L);
        LocationCache cache = new LocationCache(now::get, 8, 5_000L, 1_000L);

        BeaconDbRequestBuilder.FilteredQuery c1 = cellQuery(99999L);
        cache.putNegative(c1);
        LocationCache.LookupResult hit = cache.lookup(c1);
        assertTrue(hit.hit);
        assertNull(hit.fix);

        now.addAndGet(1_000L);
        assertFalse(cache.lookup(c1).hit);

        cache.putPositive(c1, new BeaconDbFix(1.0, 2.0, 50.0f));
        assertEquals(1, cache.size());
        cache.clear();
        assertEquals(0, cache.size());
    }

    @Test
    public void lruEvictsOldestEntryAtCapacity() {
        AtomicLong now = new AtomicLong(1_000L);
        LocationCache cache = new LocationCache(now::get, 2, 60_000L, 60_000L);
        BeaconDbFix f = new BeaconDbFix(1.0, 2.0, 20.0f);

        BeaconDbRequestBuilder.FilteredQuery c1 = cellQuery(1L);
        BeaconDbRequestBuilder.FilteredQuery c2 = cellQuery(2L);
        BeaconDbRequestBuilder.FilteredQuery c3 = cellQuery(3L);

        cache.putPositive(c1, f);
        cache.putPositive(c2, f);
        // Touch c1 so c2 becomes LRU
        assertTrue(cache.lookup(c1).hit);
        cache.putPositive(c3, f);

        assertTrue(cache.lookup(c1).hit);
        assertFalse(cache.lookup(c2).hit);
        assertTrue(cache.lookup(c3).hit);
    }
}
