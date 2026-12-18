// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * Thin JNI bridge to the Rust {@code vibeos_netloc_core} library
 * ({@code libvibeos_netloc_jni.so}).
 *
 * <p>Follows the AOSP {@code System.loadLibrary} + native handle pattern from
 * {@code packages/modules/NpuManager/service/java/com/android/server/npumanager/NpuAllocator.java}
 * and {@code packages/modules/Nfc/rust/jni/src/manager.rs}.
 */
public final class NetworkLocationNative {
    public static final long DEFAULT_MIN_INTERVAL_MS = 15 * 1000L;
    public static final int DEFAULT_MAX_REQUESTS_PER_WINDOW = 20;
    public static final long DEFAULT_WINDOW_MS = 10 * 60 * 1000L;
    public static final int DEFAULT_CACHE_MAX_ENTRIES = 32;
    public static final long DEFAULT_CACHE_POSITIVE_TTL_MS = 5 * 60 * 1000L;
    public static final long DEFAULT_CACHE_NEGATIVE_TTL_MS = 60 * 1000L;

    static {
        System.loadLibrary("vibeos_netloc_jni");
    }

    private NetworkLocationNative() {}

    /** Result of a cache lookup: distinguishes a miss from a cached negative (404) entry. */
    public static final class LookupResult {
        public final boolean hit;
        /** Non-null on a positive hit; null on a negative hit or miss. */
        public final BeaconDbFix fix;

        private LookupResult(boolean hit, BeaconDbFix fix) {
            this.hit = hit;
            this.fix = fix;
        }

        static LookupResult miss() {
            return new LookupResult(false, null);
        }

        static LookupResult positive(BeaconDbFix fix) {
            return new LookupResult(true, fix);
        }

        static LookupResult negative() {
            return new LookupResult(true, null);
        }
    }

    /** Owned native handle to a filtered, deduplicated, capped Rust {@code FilteredQuery}. */
    public static final class FilteredQuery implements AutoCloseable {
        private long mHandle;

        private FilteredQuery(long handle) {
            mHandle = handle;
        }

        public synchronized boolean isQueryable() {
            return mHandle != 0L && nativeQueryIsQueryable(mHandle);
        }

        synchronized long handleLocked() {
            return mHandle;
        }

        @Override
        public synchronized void close() {
            if (mHandle != 0L) {
                long handle = mHandle;
                mHandle = 0L;
                nativeQueryDestroy(handle);
            }
        }
    }

    /** Owned native handle to a Rust {@code LocationCache} with injectable millisecond clock. */
    public static final class NativeLocationCache implements AutoCloseable {
        private final LongSupplier mClockMs;
        private long mHandle;

        public NativeLocationCache(LongSupplier clockMs) {
            this(
                    clockMs,
                    DEFAULT_CACHE_MAX_ENTRIES,
                    DEFAULT_CACHE_POSITIVE_TTL_MS,
                    DEFAULT_CACHE_NEGATIVE_TTL_MS);
        }

        public NativeLocationCache(
                LongSupplier clockMs, int maxEntries, long positiveTtlMs, long negativeTtlMs) {
            mClockMs = clockMs;
            mHandle = nativeCacheCreate(maxEntries, positiveTtlMs, negativeTtlMs);
        }

        public synchronized LookupResult lookup(FilteredQuery query) {
            if (mHandle == 0L || query == null) {
                return LookupResult.miss();
            }
            synchronized (query) {
                long qh = query.handleLocked();
                if (qh == 0L || !nativeQueryIsQueryable(qh)) {
                    return LookupResult.miss();
                }
                double[] res = nativeCacheLookup(mHandle, qh, mClockMs.getAsLong());
                if (res == null) {
                    return LookupResult.miss();
                }
                if (res.length == 0) {
                    return LookupResult.negative();
                }
                return LookupResult.positive(new BeaconDbFix(res[0], res[1], (float) res[2]));
            }
        }

        public synchronized void putPositive(FilteredQuery query, BeaconDbFix fix) {
            if (mHandle == 0L || query == null || fix == null) {
                return;
            }
            synchronized (query) {
                long qh = query.handleLocked();
                if (qh == 0L || !nativeQueryIsQueryable(qh)) {
                    return;
                }
                nativeCachePutPositive(
                        mHandle,
                        qh,
                        fix.latitude,
                        fix.longitude,
                        fix.accuracyMeters,
                        mClockMs.getAsLong());
            }
        }

        public synchronized void putNegative(FilteredQuery query) {
            if (mHandle == 0L || query == null) {
                return;
            }
            synchronized (query) {
                long qh = query.handleLocked();
                if (qh == 0L || !nativeQueryIsQueryable(qh)) {
                    return;
                }
                nativeCachePutNegative(mHandle, qh, mClockMs.getAsLong());
            }
        }

        public synchronized void clear() {
            if (mHandle != 0L) {
                nativeCacheClear(mHandle);
            }
        }

        public synchronized int size() {
            if (mHandle == 0L) {
                return 0;
            }
            return nativeCacheSize(mHandle, mClockMs.getAsLong());
        }

        @Override
        public synchronized void close() {
            if (mHandle != 0L) {
                long handle = mHandle;
                mHandle = 0L;
                nativeCacheDestroy(handle);
            }
        }
    }

    /** Owned native handle to a Rust {@code RateLimiter} with injectable millisecond clock. */
    public static final class NativeRateLimiter implements AutoCloseable {
        private final LongSupplier mClockMs;
        private long mHandle;

        public NativeRateLimiter(LongSupplier clockMs) {
            this(
                    clockMs,
                    DEFAULT_MIN_INTERVAL_MS,
                    DEFAULT_MAX_REQUESTS_PER_WINDOW,
                    DEFAULT_WINDOW_MS);
        }

        public NativeRateLimiter(
                LongSupplier clockMs,
                long minIntervalMs,
                int maxRequestsPerWindow,
                long windowMs) {
            mClockMs = clockMs;
            mHandle = nativeRateLimiterCreate(minIntervalMs, maxRequestsPerWindow, windowMs);
        }

        public synchronized boolean tryAcquire() {
            return mHandle != 0L && nativeRateLimiterTryAcquire(mHandle, mClockMs.getAsLong());
        }

        public synchronized long remainingDelayMs() {
            if (mHandle == 0L) {
                return 0L;
            }
            return nativeRateLimiterRemainingDelayMs(mHandle, mClockMs.getAsLong());
        }

        public synchronized void recordNormalResponse() {
            if (mHandle != 0L) {
                nativeRateLimiterRecordNormalResponse(mHandle);
            }
        }

        public synchronized void recordServerBackoff(String retryAfterHeader) {
            if (mHandle != 0L) {
                nativeRateLimiterRecordServerBackoff(
                        mHandle, retryAfterHeader, mClockMs.getAsLong());
            }
        }

        public synchronized int recentRequestCount() {
            if (mHandle == 0L) {
                return 0;
            }
            return nativeRateLimiterRecentRequestCount(mHandle, mClockMs.getAsLong());
        }

        public synchronized void reset() {
            if (mHandle != 0L) {
                nativeRateLimiterReset(mHandle);
            }
        }

        @Override
        public synchronized void close() {
            if (mHandle != 0L) {
                long handle = mHandle;
                mHandle = 0L;
                nativeRateLimiterDestroy(handle);
            }
        }
    }

    public static BeaconDbFix parseResponse(String json) {
        double[] parsed = nativeParseResponse(json);
        if (parsed == null || parsed.length < 3) {
            return null;
        }
        return new BeaconDbFix(parsed[0], parsed[1], (float) parsed[2]);
    }

    public static FilteredQuery filter(
            List<WifiObservation> rawWifi, List<CellObservation> rawCells) {
        int wifiCount = countNonNull(rawWifi);
        String[] wifiBssids = new String[wifiCount];
        String[] wifiSsids = new String[wifiCount];
        int[] wifiDbms = new int[wifiCount];
        long[] wifiAges = new long[wifiCount];
        if (rawWifi != null) {
            int idx = 0;
            for (WifiObservation ap : rawWifi) {
                if (ap == null) {
                    continue;
                }
                wifiBssids[idx] = ap.bssid;
                wifiSsids[idx] = ap.ssid;
                wifiDbms[idx] = ap.signalStrengthDbm;
                wifiAges[idx] = ap.ageMs;
                idx++;
            }
        }

        int cellCount = countNonNull(rawCells);
        String[] cellRadios = new String[cellCount];
        int[] cellMccs = new int[cellCount];
        int[] cellMncs = new int[cellCount];
        int[] cellLacs = new int[cellCount];
        long[] cellIds = new long[cellCount];
        boolean[] cellHasDbm = new boolean[cellCount];
        int[] cellDbms = new int[cellCount];
        boolean[] cellRegistered = new boolean[cellCount];
        if (rawCells != null) {
            int idx = 0;
            for (CellObservation c : rawCells) {
                if (c == null) {
                    continue;
                }
                cellRadios[idx] = c.radioType;
                cellMccs[idx] = c.mcc;
                cellMncs[idx] = c.mnc;
                cellLacs[idx] = c.locationAreaCode;
                cellIds[idx] = c.cellId;
                cellHasDbm[idx] = c.signalStrengthDbm != null;
                cellDbms[idx] = c.signalStrengthDbm != null ? c.signalStrengthDbm : 0;
                cellRegistered[idx] = c.registered;
                idx++;
            }
        }

        return new FilteredQuery(
                nativeFilter(
                        wifiBssids,
                        wifiSsids,
                        wifiDbms,
                        wifiAges,
                        cellRadios,
                        cellMccs,
                        cellMncs,
                        cellLacs,
                        cellIds,
                        cellHasDbm,
                        cellDbms,
                        cellRegistered));
    }

    public static String buildJson(FilteredQuery query) {
        if (query == null) {
            return null;
        }
        synchronized (query) {
            long qh = query.handleLocked();
            if (qh == 0L) {
                return null;
            }
            return nativeQueryBuildJson(qh);
        }
    }

    public static boolean shouldTriggerBlockingWifiScan(
            List<WifiObservation> rawWifi,
            long nowElapsedMs,
            long lastAttemptElapsedMs,
            long freshScanAgeMs) {
        int wifiCount = countNonNull(rawWifi);
        String[] wifiBssids = new String[wifiCount];
        String[] wifiSsids = new String[wifiCount];
        int[] wifiDbms = new int[wifiCount];
        long[] wifiAges = new long[wifiCount];
        if (rawWifi != null) {
            int idx = 0;
            for (WifiObservation ap : rawWifi) {
                if (ap == null) {
                    continue;
                }
                wifiBssids[idx] = ap.bssid;
                wifiSsids[idx] = ap.ssid;
                wifiDbms[idx] = ap.signalStrengthDbm;
                wifiAges[idx] = ap.ageMs;
                idx++;
            }
        }
        return nativeShouldTriggerBlockingWifiScan(
                wifiBssids,
                wifiSsids,
                wifiDbms,
                wifiAges,
                nowElapsedMs,
                lastAttemptElapsedMs,
                freshScanAgeMs);
    }

    public static boolean hasFreshWifiScan(List<WifiObservation> rawWifi, long maxFreshAgeMs) {
        int wifiCount = countNonNull(rawWifi);
        long[] wifiAges = new long[wifiCount];
        if (rawWifi != null) {
            int idx = 0;
            for (WifiObservation ap : rawWifi) {
                if (ap == null) {
                    continue;
                }
                wifiAges[idx++] = ap.ageMs;
            }
        }
        return nativeHasFreshWifiScan(wifiAges, maxFreshAgeMs);
    }

    public static boolean isScanCooldownElapsed(
            long nowElapsedMs, long lastAttemptElapsedMs, long cooldownMs) {
        return nativeIsScanCooldownElapsed(nowElapsedMs, lastAttemptElapsedMs, cooldownMs);
    }

    private static int countNonNull(List<?> list) {
        if (list == null) {
            return 0;
        }
        int n = 0;
        for (Object o : list) {
            if (o != null) {
                n++;
            }
        }
        return n;
    }

    private static native double[] nativeParseResponse(String json);

    private static native long nativeFilter(
            String[] wifiBssids,
            String[] wifiSsids,
            int[] wifiDbms,
            long[] wifiAgesMs,
            String[] cellRadios,
            int[] cellMccs,
            int[] cellMncs,
            int[] cellLacs,
            long[] cellIds,
            boolean[] cellHasDbms,
            int[] cellDbms,
            boolean[] cellRegistered);

    private static native boolean nativeQueryIsQueryable(long queryHandle);

    private static native String nativeQueryBuildJson(long queryHandle);

    private static native void nativeQueryDestroy(long queryHandle);

    private static native boolean nativeShouldTriggerBlockingWifiScan(
            String[] wifiBssids,
            String[] wifiSsids,
            int[] wifiDbms,
            long[] wifiAgesMs,
            long nowElapsedMs,
            long lastAttemptElapsedMs,
            long freshScanAgeMs);

    private static native boolean nativeHasFreshWifiScan(long[] wifiAgesMs, long maxFreshAgeMs);

    private static native boolean nativeIsScanCooldownElapsed(
            long nowElapsedMs, long lastAttemptElapsedMs, long cooldownMs);

    private static native long nativeCacheCreate(
            int maxEntries, long positiveTtlMs, long negativeTtlMs);

    private static native double[] nativeCacheLookup(
            long cacheHandle, long queryHandle, long nowMs);

    private static native void nativeCachePutPositive(
            long cacheHandle,
            long queryHandle,
            double latitude,
            double longitude,
            float accuracyMeters,
            long nowMs);

    private static native void nativeCachePutNegative(
            long cacheHandle, long queryHandle, long nowMs);

    private static native void nativeCacheClear(long cacheHandle);

    private static native int nativeCacheSize(long cacheHandle, long nowMs);

    private static native void nativeCacheDestroy(long cacheHandle);

    private static native long nativeRateLimiterCreate(
            long minIntervalMs, int maxRequestsPerWindow, long windowMs);

    private static native boolean nativeRateLimiterTryAcquire(long handle, long nowMs);

    private static native long nativeRateLimiterRemainingDelayMs(long handle, long nowMs);

    private static native void nativeRateLimiterRecordNormalResponse(long handle);

    private static native void nativeRateLimiterRecordServerBackoff(
            long handle, String retryAfterHeader, long nowMs);

    private static native int nativeRateLimiterRecentRequestCount(long handle, long nowMs);

    private static native void nativeRateLimiterReset(long handle);

    private static native void nativeRateLimiterDestroy(long handle);
}
