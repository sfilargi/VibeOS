// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Bounded in-memory LRU cache of recent BeaconDB lookup results (positive fixes and short-lived
 * negative 404 results). Never persisted to disk and cleared whenever the user disables network
 * location.
 */
public final class LocationCache {
    public static final int DEFAULT_MAX_ENTRIES = 32;
    public static final long DEFAULT_POSITIVE_TTL_MS = 5 * 60 * 1000L;
    public static final long DEFAULT_NEGATIVE_TTL_MS = 60 * 1000L;
    public static final double WIFI_OVERLAP_THRESHOLD = 0.5;

    /** Result of a cache lookup: distinguishes a miss from a cached negative (404) entry. */
    public static final class LookupResult {
        public final boolean hit;
        /** Non-null on a positive hit; null on a negative hit or miss. */
        public final BeaconDbFix fix;

        private LookupResult(boolean hit, BeaconDbFix fix) {
            this.hit = hit;
            this.fix = fix;
        }

        public static LookupResult miss() {
            return new LookupResult(false, null);
        }

        public static LookupResult positive(BeaconDbFix fix) {
            return new LookupResult(true, fix);
        }

        public static LookupResult negative() {
            return new LookupResult(true, null);
        }
    }

    private static final class Entry {
        final Set<String> bssids;
        final String primaryCellKey;
        final BeaconDbFix fix; // null means negative (404)
        final long expiresAtMs;

        Entry(Set<String> bssids, String primaryCellKey, BeaconDbFix fix, long expiresAtMs) {
            this.bssids = bssids;
            this.primaryCellKey = primaryCellKey;
            this.fix = fix;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final LongSupplier clockMs;
    private final int maxEntries;
    private final long positiveTtlMs;
    private final long negativeTtlMs;
    private final LinkedList<Entry> entries = new LinkedList<>();

    public LocationCache(LongSupplier clockMs) {
        this(clockMs, DEFAULT_MAX_ENTRIES, DEFAULT_POSITIVE_TTL_MS, DEFAULT_NEGATIVE_TTL_MS);
    }

    public LocationCache(
            LongSupplier clockMs, int maxEntries, long positiveTtlMs, long negativeTtlMs) {
        this.clockMs = clockMs;
        this.maxEntries = maxEntries;
        this.positiveTtlMs = positiveTtlMs;
        this.negativeTtlMs = negativeTtlMs;
    }

    public synchronized LookupResult lookup(BeaconDbRequestBuilder.FilteredQuery query) {
        if (query == null || !query.isQueryable()) {
            return LookupResult.miss();
        }
        long now = clockMs.getAsLong();
        pruneExpiredLocked(now);

        Set<String> queryBssids = query.bssidSet();
        String queryCell = query.cells.isEmpty() ? null : query.cells.get(0).key();

        Entry best = null;
        double bestScore = -1.0;
        for (Entry e : entries) {
            double score = matchScore(queryBssids, queryCell, e);
            if (score >= 0.0 && score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        if (best == null) {
            return LookupResult.miss();
        }
        // Promote to MRU.
        entries.remove(best);
        entries.addFirst(best);
        return best.fix != null ? LookupResult.positive(best.fix) : LookupResult.negative();
    }

    public synchronized void putPositive(
            BeaconDbRequestBuilder.FilteredQuery query, BeaconDbFix fix) {
        if (query == null || !query.isQueryable() || fix == null) {
            return;
        }
        putLocked(query, fix, positiveTtlMs);
    }

    public synchronized void putNegative(BeaconDbRequestBuilder.FilteredQuery query) {
        if (query == null || !query.isQueryable()) {
            return;
        }
        putLocked(query, null, negativeTtlMs);
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        pruneExpiredLocked(clockMs.getAsLong());
        return entries.size();
    }

    private void putLocked(
            BeaconDbRequestBuilder.FilteredQuery query, BeaconDbFix fix, long ttlMs) {
        long now = clockMs.getAsLong();
        pruneExpiredLocked(now);
        Set<String> bssids = query.bssidSet();
        String primaryCell = query.cells.isEmpty() ? null : query.cells.get(0).key();

        // Replace any identical fingerprint before inserting at MRU head.
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            if (e.bssids.equals(bssids)
                    && ((primaryCell == null && e.primaryCellKey == null)
                            || (primaryCell != null && primaryCell.equals(e.primaryCellKey)))) {
                it.remove();
            }
        }

        entries.addFirst(new Entry(bssids, primaryCell, fix, now + ttlMs));
        while (entries.size() > maxEntries) {
            entries.removeLast();
        }
    }

    private void pruneExpiredLocked(long now) {
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            if (now >= it.next().expiresAtMs) {
                it.remove();
            }
        }
    }

    private static double matchScore(Set<String> queryBssids, String queryCell, Entry entry) {
        if (!queryBssids.isEmpty() && !entry.bssids.isEmpty()) {
            int intersection = 0;
            for (String mac : queryBssids) {
                if (entry.bssids.contains(mac)) {
                    intersection++;
                }
            }
            if (intersection == 0) {
                return -1.0;
            }
            int union = queryBssids.size() + entry.bssids.size() - intersection;
            double jaccard = (double) intersection / (double) union;
            return jaccard >= WIFI_OVERLAP_THRESHOLD ? jaccard : -1.0;
        }
        if (queryBssids.isEmpty() && entry.bssids.isEmpty()
                && queryCell != null && queryCell.equals(entry.primaryCellKey)) {
            return 1.0;
        }
        return -1.0;
    }
}
