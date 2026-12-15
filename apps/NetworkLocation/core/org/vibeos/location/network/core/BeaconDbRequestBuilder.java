// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Filters Wi-Fi and cell observations and builds a minimal Ichnaea/BeaconDB
 * {@code /v1/geolocate} JSON request body.
 *
 * <p>Privacy and Android Wi-Fi geolocation rules enforced here:
 * <ul>
 *   <li>Skip hidden Wi-Fi networks (null, empty, whitespace-only, or NUL-only SSID).</li>
 *   <li>Skip any SSID ending in {@code _nomap} (case-insensitive).</li>
 *   <li>Skip malformed, all-zero, broadcast, and multicast BSSIDs.</li>
 *   <li>Skip stale Wi-Fi scans older than {@link #MAX_WIFI_AGE_MS}.</li>
 *   <li>Never include SSIDs or device identifiers in the payload; send only BSSID + signal
 *       strength and minimal cell IDs, with {@code "considerIp":false}.</li>
 *   <li>Require at least 2 usable Wi-Fi APs or at least 1 usable cell tower before querying.</li>
 * </ul>
 */
public final class BeaconDbRequestBuilder {
    public static final long MAX_WIFI_AGE_MS = 2 * 60 * 1000L;
    public static final int MAX_WIFI_APS = 20;
    public static final int MAX_CELL_TOWERS = 10;
    public static final int MIN_WIFI_ONLY_APS = 2;

    private static final int MIN_WIFI_DBM = -120;
    private static final int MAX_WIFI_DBM = 0;
    private static final int MIN_CELL_DBM = -150;
    private static final int MAX_CELL_DBM = 0;

    private BeaconDbRequestBuilder() {}

    /** Filtered, deduplicated, capped observation set ready for caching and serialization. */
    public static final class FilteredQuery {
        public final List<WifiObservation> wifiAps;
        public final List<CellObservation> cells;

        FilteredQuery(List<WifiObservation> wifiAps, List<CellObservation> cells) {
            this.wifiAps = Collections.unmodifiableList(wifiAps);
            this.cells = Collections.unmodifiableList(cells);
        }

        public boolean isQueryable() {
            return wifiAps.size() >= MIN_WIFI_ONLY_APS || !cells.isEmpty();
        }

        public Set<String> bssidSet() {
            Set<String> out = new LinkedHashSet<>(wifiAps.size());
            for (WifiObservation ap : wifiAps) {
                out.add(ap.bssid);
            }
            return out;
        }

        public List<String> cellKeys() {
            List<String> out = new ArrayList<>(cells.size());
            for (CellObservation c : cells) {
                out.add(c.key());
            }
            return out;
        }
    }

    /** Returns true if the SSID is hidden (null, empty, whitespace-only, or NUL-only). */
    public static boolean isHiddenSsid(String rawSsid) {
        if (rawSsid == null) {
            return true;
        }
        String s = stripOuterQuotes(rawSsid);
        if (s.isEmpty()) {
            return true;
        }
        boolean hasVisibleChar = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\0' && !Character.isWhitespace(c)) {
                hasVisibleChar = true;
                break;
            }
        }
        return !hasVisibleChar;
    }

    /** Returns true if the SSID opts out of geolocation ({@code _nomap} suffix). */
    public static boolean isOptOutSsid(String rawSsid) {
        if (rawSsid == null) {
            return false;
        }
        String s = stripOuterQuotes(rawSsid);
        return s.toLowerCase(Locale.ROOT).endsWith("_nomap");
    }

    /**
     * Validates and normalizes a BSSID to lowercase {@code aa:bb:cc:dd:ee:ff}.
     * Returns {@code null} for invalid syntax, all-zero, broadcast, or multicast MACs.
     */
    public static String normalizeBssid(String bssid) {
        if (bssid == null) {
            return null;
        }
        String s = bssid.trim().toLowerCase(Locale.ROOT);
        if (s.length() != 17) {
            return null;
        }
        int[] octets = new int[6];
        for (int i = 0; i < 6; i++) {
            int pos = i * 3;
            if (i > 0 && s.charAt(pos - 1) != ':') {
                return null;
            }
            int hi = hexVal(s.charAt(pos));
            int lo = hexVal(s.charAt(pos + 1));
            if (hi < 0 || lo < 0) {
                return null;
            }
            octets[i] = (hi << 4) | lo;
        }
        // Reject all-zero (00:00:00:00:00:00) and broadcast (ff:ff:ff:ff:ff:ff).
        boolean allZero = true;
        boolean allFf = true;
        for (int b : octets) {
            if (b != 0) allZero = false;
            if (b != 0xff) allFf = false;
        }
        if (allZero || allFf) {
            return null;
        }
        // Reject multicast MACs (LSB of first octet = 1).
        if ((octets[0] & 0x01) != 0) {
            return null;
        }
        return s;
    }

    /**
     * Returns true when fewer than {@link #MIN_WIFI_ONLY_APS} usable Wi-Fi APs (valid BSSID,
     * non-hidden, non-{@code _nomap}, and within {@link #MAX_WIFI_AGE_MS}) are present, so the
     * caller should trigger and wait for a fresh Wi-Fi scan before querying BeaconDB.
     */
    public static boolean needsBlockingWifiScan(List<WifiObservation> rawWifi) {
        return filter(rawWifi, Collections.emptyList()).wifiAps.size() < MIN_WIFI_ONLY_APS;
    }

    /**
     * Returns true when at least one raw Wi-Fi observation is newer than or equal to
     * {@code maxFreshAgeMs}.
     */
    public static boolean hasFreshWifiScan(List<WifiObservation> rawWifi, long maxFreshAgeMs) {
        if (rawWifi == null) {
            return false;
        }
        for (WifiObservation ap : rawWifi) {
            if (ap != null && ap.ageMs >= 0L && ap.ageMs <= maxFreshAgeMs) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true when enough elapsed time has passed since the last scan attempt (or no scan
     * has been attempted yet, indicated by {@link Long#MIN_VALUE}).
     */
    public static boolean isScanCooldownElapsed(
            long nowElapsedMs, long lastAttemptElapsedMs, long cooldownMs) {
        if (lastAttemptElapsedMs == Long.MIN_VALUE) {
            return true;
        }
        return nowElapsedMs - lastAttemptElapsedMs >= cooldownMs;
    }

    /**
     * Returns true when the collector should issue a blocking Wi-Fi scan: fewer than
     * {@link #MIN_WIFI_ONLY_APS} usable APs are present, no fresh scan result is already cached,
     * and the scan-attempt cooldown has elapsed (preventing 15 s scan loops when 0-1 APs are in
     * range).
     */
    public static boolean shouldTriggerBlockingWifiScan(
            List<WifiObservation> rawWifi,
            long nowElapsedMs,
            long lastAttemptElapsedMs,
            long freshScanAgeMs) {
        return needsBlockingWifiScan(rawWifi)
                && !hasFreshWifiScan(rawWifi, freshScanAgeMs)
                && isScanCooldownElapsed(nowElapsedMs, lastAttemptElapsedMs, freshScanAgeMs);
    }

    /** Filters, deduplicates, sorts, and caps Wi-Fi and cell observations. */
    public static FilteredQuery filter(
            List<WifiObservation> rawWifi, List<CellObservation> rawCells) {
        Map<String, WifiObservation> bestWifi = new LinkedHashMap<>();
        if (rawWifi != null) {
            for (WifiObservation ap : rawWifi) {
                if (ap == null) {
                    continue;
                }
                if (ap.ageMs < 0 || ap.ageMs > MAX_WIFI_AGE_MS) {
                    continue;
                }
                if (isHiddenSsid(ap.ssid) || isOptOutSsid(ap.ssid)) {
                    continue;
                }
                String mac = normalizeBssid(ap.bssid);
                if (mac == null) {
                    continue;
                }
                WifiObservation normalized =
                        new WifiObservation(mac, "", ap.signalStrengthDbm, ap.ageMs);
                WifiObservation prev = bestWifi.get(mac);
                if (prev == null || normalized.signalStrengthDbm > prev.signalStrengthDbm) {
                    bestWifi.put(mac, normalized);
                }
            }
        }
        List<WifiObservation> wifiList = new ArrayList<>(bestWifi.values());
        Collections.sort(wifiList, (a, b) -> {
            int cmp = Integer.compare(b.signalStrengthDbm, a.signalStrengthDbm);
            return cmp != 0 ? cmp : a.bssid.compareTo(b.bssid);
        });
        if (wifiList.size() > MAX_WIFI_APS) {
            wifiList = new ArrayList<>(wifiList.subList(0, MAX_WIFI_APS));
        }

        Map<String, CellObservation> bestCells = new LinkedHashMap<>();
        if (rawCells != null) {
            for (CellObservation c : rawCells) {
                if (!isValidCell(c)) {
                    continue;
                }
                Integer dbm = (c.signalStrengthDbm != null
                        && c.signalStrengthDbm >= MIN_CELL_DBM
                        && c.signalStrengthDbm <= MAX_CELL_DBM)
                        ? c.signalStrengthDbm : null;
                CellObservation clean = new CellObservation(
                        c.radioType.toLowerCase(Locale.ROOT),
                        c.mcc,
                        c.mnc,
                        c.locationAreaCode,
                        c.cellId,
                        dbm,
                        c.registered);
                String k = clean.key();
                CellObservation prev = bestCells.get(k);
                if (prev == null || preferCell(clean, prev)) {
                    bestCells.put(k, clean);
                }
            }
        }
        List<CellObservation> cellList = new ArrayList<>(bestCells.values());
        Collections.sort(cellList, new Comparator<CellObservation>() {
            @Override
            public int compare(CellObservation a, CellObservation b) {
                if (a.registered != b.registered) {
                    return a.registered ? -1 : 1;
                }
                int sa = a.signalStrengthDbm != null ? a.signalStrengthDbm : Integer.MIN_VALUE;
                int sb = b.signalStrengthDbm != null ? b.signalStrengthDbm : Integer.MIN_VALUE;
                int cmp = Integer.compare(sb, sa);
                return cmp != 0 ? cmp : a.key().compareTo(b.key());
            }
        });
        if (cellList.size() > MAX_CELL_TOWERS) {
            cellList = new ArrayList<>(cellList.subList(0, MAX_CELL_TOWERS));
        }

        return new FilteredQuery(wifiList, cellList);
    }

    /**
     * Serializes a filtered query to minimal Ichnaea/BeaconDB JSON.
     * Returns {@code null} if {@link FilteredQuery#isQueryable()} is false.
     */
    public static String buildJson(FilteredQuery query) {
        if (query == null || !query.isQueryable()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"considerIp\":false");
        if (!query.wifiAps.isEmpty()) {
            sb.append(",\"wifiAccessPoints\":[");
            for (int i = 0; i < query.wifiAps.size(); i++) {
                if (i > 0) sb.append(',');
                WifiObservation ap = query.wifiAps.get(i);
                sb.append("{\"macAddress\":\"").append(ap.bssid).append('"');
                if (ap.signalStrengthDbm >= MIN_WIFI_DBM && ap.signalStrengthDbm <= MAX_WIFI_DBM) {
                    sb.append(",\"signalStrength\":").append(ap.signalStrengthDbm);
                }
                sb.append('}');
            }
            sb.append(']');
        }
        if (!query.cells.isEmpty()) {
            sb.append(",\"cellTowers\":[");
            for (int i = 0; i < query.cells.size(); i++) {
                if (i > 0) sb.append(',');
                CellObservation c = query.cells.get(i);
                sb.append("{\"radioType\":\"").append(c.radioType).append('"')
                        .append(",\"mobileCountryCode\":").append(c.mcc)
                        .append(",\"mobileNetworkCode\":").append(c.mnc)
                        .append(",\"locationAreaCode\":").append(c.locationAreaCode)
                        .append(",\"cellId\":").append(c.cellId);
                if (c.signalStrengthDbm != null) {
                    sb.append(",\"signalStrength\":").append(c.signalStrengthDbm);
                }
                sb.append('}');
            }
            sb.append(']');
        }
        sb.append('}');
        return sb.toString();
    }

    private static boolean isValidCell(CellObservation c) {
        if (c == null || c.radioType == null) {
            return false;
        }
        String r = c.radioType.toLowerCase(Locale.ROOT);
        if (!CellObservation.RADIO_GSM.equals(r)
                && !CellObservation.RADIO_WCDMA.equals(r)
                && !CellObservation.RADIO_LTE.equals(r)
                && !CellObservation.RADIO_NR.equals(r)) {
            return false;
        }
        if (c.mcc < 1 || c.mcc > 999) {
            return false;
        }
        if (c.mnc < 0 || c.mnc > 999) {
            return false;
        }
        if (c.locationAreaCode < 0 || c.locationAreaCode == Integer.MAX_VALUE) {
            return false;
        }
        if (c.cellId < 0 || c.cellId == Long.MAX_VALUE) {
            return false;
        }
        if (!CellObservation.RADIO_NR.equals(r) && c.cellId == Integer.MAX_VALUE) {
            return false;
        }
        return true;
    }

    private static boolean preferCell(CellObservation candidate, CellObservation current) {
        if (candidate.registered != current.registered) {
            return candidate.registered;
        }
        int sc = candidate.signalStrengthDbm != null ? candidate.signalStrengthDbm : Integer.MIN_VALUE;
        int su = current.signalStrengthDbm != null ? current.signalStrengthDbm : Integer.MIN_VALUE;
        return sc > su;
    }

    private static String stripOuterQuotes(String s) {
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            return s.substring(1, s.length() - 1);
        }
        return s;
    }

    private static int hexVal(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return 10 + (c - 'a');
        return -1;
    }
}
