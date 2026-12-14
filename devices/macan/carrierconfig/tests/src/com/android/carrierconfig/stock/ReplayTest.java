/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.carrierconfig.stock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Replays every Oplus carrier's representative SIM (tests/gen_expected.py) through the app's
 * merge and compares with the separate Python implementation of stock: the Oplus carrier id,
 * the whole stock bundle, and, after {@link OplusVoiceKeys}, what AOSP's ImsManager reports
 * (VoLTE/VoWiFi/VoNR availability and defaults) against what stock's reports.
 * Run by tests/run.sh: -Dcarrierconfig.data=<data dir> -Dcarrierconfig.expected=<json>.
 */
public class ReplayTest {
    private static JSONObject sExpected;
    private static StockCarrierConfig sStock;

    @BeforeClass
    public static void load() throws Exception {
        File data = new File(System.getProperty("carrierconfig.data"));
        sExpected = new JSONObject(new String(Files.readAllBytes(
                new File(System.getProperty("carrierconfig.expected")).toPath()),
                StandardCharsets.UTF_8));
        sStock = new StockCarrierConfig(StockData.of(data), MapConfig.FACTORY,
                new StockProps("", ""),
                new StockCarrierConfig.Log() {
                    @Override
                    public void i(String msg) {}

                    @Override
                    public void e(String msg, Throwable t) {
                        System.err.println("E " + msg + (t != null ? ": " + t : ""));
                    }
                });
    }

    @Test
    public void noSimBundleIsStocks() throws Exception {
        assertEquals(render(sExpected.getJSONObject("nosim")), render(sStock.loadNoSim()));
    }

    @Test
    public void everyCarrierMatchesStock() throws Exception {
        JSONArray carriers = sExpected.getJSONArray("carriers");
        List<String> idDiffs = new ArrayList<>();
        List<String> bundleDiffs = new ArrayList<>();
        List<String> effectiveDiffs = new ArrayList<>();
        List<String> mode10 = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int sameEffective = 0;
        for (int i = 0; i < carriers.length(); i++) {
            JSONObject c = carriers.getJSONObject(i);
            String name = c.getString("carrier");
            SimIdentity sim = sim(c.getJSONObject("sim"));

            String resolved = sStock.oplusCarrierId(sim);
            if (!resolved.equals(c.getString("resolved"))) {
                idDiffs.add(name + ": " + resolved + ", expected " + c.getString("resolved"));
            }

            MapConfig bundle = (MapConfig) sStock.load(sim);
            Map<String, String> want = entries(c.getJSONObject("bundle"));
            Map<String, String> got = entries(bundle);
            if (!want.equals(got)) {
                bundleDiffs.add(name + ": " + diff(want, got));
            }

            for (String n : OplusVoiceKeys.apply(bundle)) {
                notes.add(name + ": " + n);
            }
            Map<String, Object> aosp = aospEffective(bundle);
            JSONObject stock = c.getJSONObject("effective");
            List<String> d = new ArrayList<>();
            boolean onlyMode10 = true;
            for (Map.Entry<String, Object> e : aosp.entrySet()) {
                Object s = stock.get(e.getKey());
                if (!String.valueOf(s).equals(String.valueOf(e.getValue()))) {
                    d.add(e.getKey() + " stock " + s + ", ours " + e.getValue());
                    onlyMode10 &= e.getKey().startsWith("wfc_") && e.getKey().endsWith("mode")
                            && !Arrays.asList(0, 1, 2).contains(((Number) s).intValue());
                }
            }
            if (d.isEmpty()) {
                sameEffective++;
            } else if (onlyMode10) {
                mode10.add(name + ": " + d);
            } else {
                effectiveDiffs.add(name + ": " + d);
            }
        }
        int n = carriers.length();
        System.out.println("Oplus carrier id differs: " + idDiffs.size() + "/" + n);
        idDiffs.forEach(s -> System.out.println("  " + s));
        System.out.println("stock bundle differs: " + bundleDiffs.size() + "/" + n);
        bundleDiffs.stream().limit(20).forEach(s -> System.out.println("  " + s));
        System.out.println("VoLTE/VoWiFi/VoNR availability and defaults as stock: "
                + sameEffective + "/" + n);
        System.out.println("  differing only by Wi-Fi calling mode 10 (not an AOSP mode): "
                + mode10.size());
        mode10.forEach(s -> System.out.println("    " + s));
        System.out.println("  differing otherwise: " + effectiveDiffs.size());
        effectiveDiffs.forEach(s -> System.out.println("    " + s));
        System.out.println("translation notes: " + notes.size());
        notes.forEach(s -> System.out.println("  " + s));
        assertTrue("Oplus carrier ids differ", idDiffs.isEmpty());
        assertTrue("bundles differ", bundleDiffs.isEmpty());
        assertTrue("effective values differ", effectiveDiffs.isEmpty());
    }

    /** What AOSP's ImsManager reports for a SIM no user setting was written for. */
    static Map<String, Object> aospEffective(MapConfig c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("volte_avail", c.getBoolean("carrier_volte_available_bool", false));
        m.put("volte_on", c.getBoolean("enhanced_4g_lte_on_by_default_bool", true));
        m.put("volte_visible", !c.getBoolean("hide_enhanced_4g_lte_bool", false));
        m.put("wfc_avail", c.getBoolean("carrier_wfc_ims_available_bool", false));
        m.put("wfc_on", c.getBoolean("carrier_default_wfc_ims_enabled_bool", false));
        int mode = c.getInt("carrier_default_wfc_ims_mode_int", 2);
        m.put("wfc_mode", mode);
        m.put("wfc_roam_mode",
                c.getBoolean("use_wfc_home_network_mode_in_roaming_network_bool", false)
                        ? mode : c.getInt("carrier_default_wfc_ims_roaming_mode_int", 2));
        m.put("vonr_enabled", c.getBoolean("vonr_enabled_bool", false));
        Object nr = c.map.get("carrier_nr_availabilities_int_array");
        int[] nrs = nr instanceof int[] ? (int[]) nr : new int[] {1, 2};
        m.put("nr_sa", Arrays.stream(nrs).anyMatch(x -> x == 2));
        m.put("vonr_visible", c.getBoolean("vonr_setting_visibility_bool", true));
        return m;
    }

    private static SimIdentity sim(JSONObject s) throws Exception {
        return new SimIdentity(str(s, "mcc"), str(s, "mnc"), str(s, "spn"), str(s, "imsi"),
                str(s, "gid1"), str(s, "gid2"), str(s, "iccid"), s.getInt("carrierId"),
                s.getInt("specificCarrierId"), s.getInt("mccmncCarrierId"));
    }

    private static String str(JSONObject o, String k) throws Exception {
        return o.isNull(k) ? null : o.getString(k);
    }

    private static String diff(Map<String, String> want, Map<String, String> got) {
        List<String> d = new ArrayList<>();
        for (String k : want.keySet()) {
            if (!got.containsKey(k)) {
                d.add("-" + k);
            } else if (!got.get(k).equals(want.get(k))) {
                d.add(k + " " + want.get(k) + " -> " + got.get(k));
            }
        }
        for (String k : got.keySet()) {
            if (!want.containsKey(k)) {
                d.add("+" + k);
            }
        }
        return d.size() + " keys " + d.subList(0, Math.min(5, d.size()));
    }

    // Both sides rendered as "type:value" per key.

    private static String render(Object bundle) throws Exception {
        return entries(bundle).toString();
    }

    private static Map<String, String> entries(Object bundle) throws Exception {
        Map<String, String> out = new TreeMap<>();
        if (bundle instanceof MapConfig) {
            for (Map.Entry<String, Object> e : ((MapConfig) bundle).map.entrySet()) {
                out.put(String.valueOf(e.getKey()), value(e.getValue()));
            }
        } else {
            JSONObject o = (JSONObject) bundle;
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                out.put(k, expectedValue(o.getJSONObject(k)));
            }
        }
        return out;
    }

    private static String value(Object v) throws Exception {
        if (v == null) return "null:null";
        if (v instanceof String) return "string:" + JSONObject.quote((String) v);
        if (v instanceof Integer) return "int:" + v;
        if (v instanceof Long) return "long:" + v;
        if (v instanceof Double) return "double:" + v;
        if (v instanceof Boolean) return "boolean:" + v;
        if (v instanceof int[]) return "int-array:" + Arrays.toString((int[]) v);
        if (v instanceof long[]) return "long-array:" + Arrays.toString((long[]) v);
        if (v instanceof double[]) return "double-array:" + Arrays.toString((double[]) v);
        if (v instanceof boolean[]) return "boolean-array:" + Arrays.toString((boolean[]) v);
        if (v instanceof String[]) {
            List<String> l = new ArrayList<>();
            for (String s : (String[]) v) l.add(s == null ? "null" : JSONObject.quote(s));
            return "string-array:" + l;
        }
        if (v instanceof MapConfig) return "bundle:" + entries(v);
        return "unknown:" + v;
    }

    private static String expectedValue(JSONObject tv) throws Exception {
        String t = tv.getString("t");
        Object v = tv.get("v");
        switch (t) {
            case "null": return "null:null";
            case "string": return "string:" + JSONObject.quote((String) v);
            case "int":
            case "long": return t + ":" + ((Number) v).longValue();
            case "double": return "double:" + ((Number) v).doubleValue();
            case "boolean": return "boolean:" + v;
            case "bundle": return "bundle:" + entries(v);
            default: break;
        }
        JSONArray a = (JSONArray) v;
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object x = a.get(i);
            if (t.equals("string-array")) {
                l.add(a.isNull(i) ? "null" : JSONObject.quote((String) x));
            } else if (t.equals("double-array")) {
                l.add(String.valueOf(((Number) x).doubleValue()));
            } else {
                l.add(String.valueOf(x));
            }
        }
        return t + ":" + l;
    }
}
