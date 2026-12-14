/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The Oplus carrier id of a SIM, as stock's oplus-services resolves it: {@code
 * OplusCarrierIdProvider} loads oplus_carrier_list.xml into an SQLite table, and {@code
 * OplusCarrierIdResolver} scores the rows that have the SIM's MCC-MNC and takes the first with
 * the highest score. The rows come in the order SQLite returns them for {@code mccmnc=?}: the
 * order of the table's UNIQUE index (its ten columns, NULL first, text by bytes), then rowid.
 * That order decides ties.
 */
public final class OplusCarrierList {
    /** The ten columns of the stock table, in the order of its UNIQUE index. */
    static final class Rule {
        final String[] cols;  // mccmnc imsi_prefix iccid_prefix gid1 gid2 spn imsi_range
                              // iccid_range carrier_id country_region_code
        final int rowid;

        Rule(String[] cols, int rowid) {
            this.cols = cols;
            this.rowid = rowid;
        }

        String mccmnc() { return cols[0]; }
        String imsiPrefix() { return cols[1]; }
        String iccidPrefix() { return cols[2]; }
        String gid1() { return cols[3]; }
        String gid2() { return cols[4]; }
        String spn() { return cols[5]; }
        String imsiRange() { return cols[6]; }
        String iccidRange() { return cols[7]; }
        String carrierId() { return cols[8]; }
    }

    private static final String[] SIMINFO_ATTRS = {"mccmnc", "imsi_prefix", "iccid_prefix",
            "gid1", "gid2", "spn", "imsi_range", "iccid_range"};
    private static final String COMMON_CHARACTER_SPN = "XXXXXX";

    private final Map<String, List<Rule>> mByMccmnc = new HashMap<>();
    private final int mRows;

    private OplusCarrierList(List<Rule> rules) {
        for (Rule r : rules) {
            mByMccmnc.computeIfAbsent(r.mccmnc(), k -> new ArrayList<>()).add(r);
        }
        for (List<Rule> l : mByMccmnc.values()) {
            l.sort(INDEX_ORDER);
        }
        mRows = rules.size();
    }

    public int size() {
        return mRows;
    }

    /** Reads oplus_carrier_list.xml as OplusCarrierIdProvider does. */
    public static OplusCarrierList parse(XmlPullParser parser)
            throws IOException, XmlPullParserException {
        List<Rule> rules = new ArrayList<>();
        Set<List<String>> unique = new HashSet<>();
        String carrierId = null;
        String region = null;
        while (parser.getEventType() != XmlPullParser.END_DOCUMENT) {
            if (parser.getEventType() == XmlPullParser.START_TAG) {
                if ("carrier".equals(parser.getName())) {
                    carrierId = parser.getAttributeValue(null, "carrier_id");
                    region = parser.getAttributeValue(null, "country_region_code");
                } else if ("siminfo".equals(parser.getName())) {
                    if (!isEmpty(carrierId)) {
                        carrierId = carrierId.replace("\"", "").trim();
                    }
                    String[] cols = new String[10];
                    for (int i = 0; i < SIMINFO_ATTRS.length; i++) {
                        cols[i] = clean(parser.getAttributeValue(null, SIMINFO_ATTRS[i]));
                    }
                    cols[8] = carrierId;
                    cols[9] = clean(region);
                    // INSERT ... ON CONFLICT IGNORE: mccmnc is NOT NULL, and the ten columns are
                    // UNIQUE (rows with a NULL column never conflict).
                    boolean hasNull = false;
                    for (String c : cols) {
                        hasNull |= c == null;
                    }
                    if (cols[0] != null && (hasNull || unique.add(List.of(cols)))) {
                        rules.add(new Rule(cols, rules.size() + 1));
                    }
                }
            }
            parser.next();
        }
        return new OplusCarrierList(rules);
    }

    private static String clean(String v) {
        return isEmpty(v) ? v : v.replace("\"", "").trim();
    }

    /** SQLite's order for the UNIQUE index: NULL first, then text compared as UTF-8 bytes. */
    static final Comparator<Rule> INDEX_ORDER = (a, b) -> {
        for (int i = 0; i < 10; i++) {
            int c = compareText(a.cols[i], b.cols[i]);
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.rowid, b.rowid);
    };

    static int compareText(String a, String b) {
        if (Objects.equals(a, b)) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        byte[] x = a.getBytes(StandardCharsets.UTF_8);
        byte[] y = b.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            int c = Integer.compare(x[i] & 0xff, y[i] & 0xff);
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(x.length, y.length);
    }

    /** The Oplus carrier id, or null when no row matches (stock: "UNKNOWN"). */
    public String resolve(SimIdentity sim) {
        String mccmnc = sim.mccmnc();
        int maxScore = -1;
        String carrierId = null;
        for (Rule rule : mByMccmnc.getOrDefault(mccmnc, Collections.emptyList())) {
            int score = score(rule, mccmnc, sim);
            if (score > maxScore) {
                maxScore = score;
                carrierId = rule.carrierId();
            }
        }
        return carrierId;
    }

    /** OplusCarrierIdResolver.CarrierMatchingRule.match. */
    static int score(Rule r, String mccmnc, SimIdentity sim) {
        int score = 0;
        if (r.mccmnc() != null) {
            if (!r.mccmnc().equals(mccmnc)) {
                return -1;
            }
            score += 256;
        }
        if (r.imsiPrefix() != null) {
            if (!prefixMatch(sim.imsi, r.imsiPrefix())) {
                return -1;
            }
            score += 128;
        }
        if (r.iccidPrefix() != null) {
            if (!prefixMatch(sim.iccid, r.iccidPrefix())) {
                return -1;
            }
            score += 64;
        }
        if (r.gid1() != null) {
            if (!gidMatch(sim.gid1, r.gid1())) {
                return -1;
            }
            score += 32;
        }
        if (r.gid2() != null) {
            if (!gidMatch(sim.gid2, r.gid2())) {
                return -1;
            }
            score += 16;
        }
        if (r.spn() != null) {
            if (sim.spn != null && sim.spn.equalsIgnoreCase(r.spn())) {
                score += 8;
            } else if (sim.spn != null && !sim.spn.isEmpty()
                    && r.spn().equals(COMMON_CHARACTER_SPN)) {
                score += 1;
            } else {
                return -1;
            }
        }
        if (r.imsiRange() != null) {
            if (!rangeMatch(sim.imsi, r.imsiRange())) {
                return -1;
            }
            score += 4;
        }
        if (r.iccidRange() != null) {
            if (!rangeMatch(sim.iccid, r.iccidRange())) {
                return -1;
            }
            score += 2;
        }
        return score;
    }

    private static boolean prefixMatch(String target, String prefix) {
        if (isEmpty(prefix)) {
            return true;
        }
        if (isEmpty(target) || target.length() < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            char c = prefix.charAt(i);
            if (c != 'x' && c != 'X' && c != target.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean gidMatch(String fromSim, String gid) {
        return fromSim != null && fromSim.toLowerCase().startsWith(gid.toLowerCase());
    }

    /** Stock throws on a value that is not a decimal number; here the row does not match. */
    private static boolean rangeMatch(String target, String range) {
        if (isEmpty(range)) {
            return true;
        }
        if (isEmpty(target)) {
            return false;
        }
        String[] parts = range.split(",");
        if (parts.length != 2) {
            return false;
        }
        try {
            BigInteger start = new BigInteger(parts[0].replace("\"", "").trim(), 10);
            BigInteger end = new BigInteger(parts[1].replace("\"", "").trim(), 10);
            BigInteger value = new BigInteger(target, 10);
            return value.compareTo(start) >= 0 && value.compareTo(end) <= 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * OplusCfgFilePolicy.getParentCarrierId: "1024S1Euskaltel_Yoigo" -> "1024_Yoigo", the
     * carrier a sub-brand ("S") id belongs to; null when there is none.
     */
    public static String parentOf(String carrierId) {
        if (isEmpty(carrierId)) {
            return null;
        }
        int s = carrierId.indexOf('S');
        int u = carrierId.indexOf('_');
        if (s < 1 || u <= s || u == carrierId.length() - 1) {
            return null;
        }
        return carrierId.substring(0, s) + carrierId.substring(u);
    }

    private static boolean isEmpty(String s) {
        return s == null || s.length() == 0;
    }
}
