// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/**
 * The thermal charging policy, read from the stock odm file the Battery app reads
 * (/odm/etc/temperature_profile/sys_thermal_control_config.xml; spec A.5.1, thermal-side 3.3-3.5).
 *
 * A row is a gear_config: tempGear plus the attributes it sets. Rows of every section except
 * complexscene inherit missing attributes from the globalPolicy row of the same gear. A table
 * is chosen by key (stock ThermalPolicyDecision.w()), then the row is the one at the gear or
 * the nearest lower gear (e()); no row means no policy, which stock turns into level 0.
 */
final class ThermalPolicy {
    static final String PATH = "/odm/etc/temperature_profile/sys_thermal_control_config.xml";

    /** An attribute the row does not set. */
    static final int UNSET = Integer.MIN_VALUE;

    static final String GLOBAL = "globalPolicy";
    static final String SCREEN_OFF = "screen_off";
    static final String COMMON = "common_config";
    static final String SCENE_CALL = "scene_102";

    /** One gear_config, after inheritance. */
    static final class Row {
        int gear;
        int charge = UNSET;
        int speedAdd = UNSET;
        int restrict = UNSET;
        int disWifiHotSpot = UNSET;
        int disTorch = UNSET;
        int disFrameInsert = UNSET;
    }

    /** What applies now. */
    static final class Decision {
        /** The table that was chosen ("" when the feature is off). */
        final String table;
        /** The gear of the row used, or -1 when there is none. */
        final int rowGear;
        final int charge;
        final int speedAdd;
        final int restrict;
        final int disWifiHotSpot;
        final int disTorch;
        final int disFrameInsert;

        Decision(String table, Row r) {
            this.table = table;
            rowGear = r == null ? -1 : r.gear;
            charge = r == null ? 0 : orZero(r.charge);
            speedAdd = r == null ? 0 : orZero(r.speedAdd);
            restrict = r == null ? 0 : orZero(r.restrict);
            disWifiHotSpot = r == null ? 0 : orZero(r.disWifiHotSpot);
            disTorch = r == null ? 0 : orZero(r.disTorch);
            disFrameInsert = r == null ? 0 : orZero(r.disFrameInsert);
        }

        @Override
        public String toString() {
            return table + "@" + rowGear + " charge=" + charge + " speedAdd=" + speedAdd
                    + " restrict=" + restrict + " disWifiHotSpot=" + disWifiHotSpot
                    + " disTorch=" + disTorch + " disFrameInsert=" + disFrameInsert;
        }
    }

    /** section -> key -> gear -> row. */
    private final Map<String, Map<String, TreeMap<Integer, Row>>> mSections = new HashMap<>();
    private final Map<String, String> mItems = new HashMap<>();
    private final Map<String, Integer> mAppType = new HashMap<>();
    private String mVersion = "";

    private ThermalPolicy() {}

    String version() {
        return mVersion;
    }

    /** featureConfigItem feature_enable_item (LH.U0()); absent means on. */
    boolean enabled() {
        String v = mItems.get("feature_enable_item");
        return v == null || Boolean.parseBoolean(v);
    }

    /** An int featureConfigItem, or the stock built-in default. */
    int item(String name, int fallback) {
        String v = mItems.get(name);
        if (v == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The gear offset for the power mode (TCU.n0(): powersave_mode_item or normal_mode_item). */
    int modeOffset(boolean powerSave) {
        return powerSave ? item("powersave_mode_item", 0) : item("normal_mode_item", 0);
    }

    /** high_temp_safety_level_item: horae level from which the third step runs (built-in 15). */
    int safetyLevel() {
        return item("high_temp_safety_level_item", 15);
    }

    /** notification_temp_level_item: level of the low-importance notice (built-in 13). */
    int noticeLevel() {
        return item("notification_temp_level_item", 13);
    }

    /** keyguard_show_cancel_charge_limit_item in seconds (built-in 15). */
    int keyguardCancelSeconds() {
        return item("keyguard_show_cancel_charge_limit_item", 15);
    }

    /** app_type of a package (games are 4), 0 when unlisted. */
    int appType(String pkg) {
        Integer t = pkg == null ? null : mAppType.get(pkg);
        return t == null ? 0 : t;
    }

    boolean hasTable(String section, String key) {
        Map<String, TreeMap<Integer, Row>> s = mSections.get(section);
        return s != null && s.containsKey(key);
    }

    /** The row at gear or the nearest lower one, or null. */
    Row lookup(String section, String key, int gear) {
        Map<String, TreeMap<Integer, Row>> s = mSections.get(section);
        TreeMap<Integer, Row> t = s == null ? null : s.get(key);
        if (t == null) {
            return null;
        }
        Map.Entry<Integer, Row> e = t.floorEntry(gear);
        return e == null ? null : e.getValue();
    }

    /**
     * The policy for a gear (horae level plus offsets), following stock's table order
     * (thermal-side 3.4) for the inputs VibeOS has: screen state, call state and the
     * foreground package. Scenes VibeOS cannot detect (video, game, live, video call,
     * backup/restore, float windows) are not chosen.
     */
    Decision decide(int gear, boolean screenOn, boolean inCall, String pkg) {
        if (!enabled()) {
            return new Decision("", null);
        }
        List<String[]> order = new ArrayList<>();
        int cat = appType(pkg);
        if (!screenOn && !inCall) {
            order.add(new String[] {"screenOff", SCREEN_OFF});
        } else {
            if (inCall && pkg != null) {
                order.add(new String[] {"specificScene", pkg + "_" + SCENE_CALL});
            }
            if (screenOn && pkg != null) {
                order.add(new String[] {"specific", pkg});
            }
            if (inCall) {
                order.add(new String[] {"scene", SCENE_CALL});
            }
            if (cat > 0) {
                order.add(new String[] {"category", "category_" + cat});
            }
            order.add(new String[] {"default", COMMON});
        }
        for (String[] k : order) {
            if (hasTable(k[0], k[1])) {
                return new Decision(k[1], lookup(k[0], k[1], gear));
            }
        }
        return new Decision("", null);
    }

    static int orZero(int v) {
        return v == UNSET ? 0 : v;
    }

    /** Parses the stock file. */
    static ThermalPolicy parse(XmlPullParser p) throws XmlPullParserException, IOException {
        ThermalPolicy t = new ThermalPolicy();
        List<String> path = new ArrayList<>();
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                String name = p.getName();
                path.add(name);
                int d = path.size();
                if (d == 2 && "version".equals(name)) {
                    t.mVersion = p.nextText().trim();
                    path.remove(path.size() - 1);
                } else if (d == 3 && "featureConfigItem".equals(path.get(1))) {
                    String v = p.getAttributeValue(null, "intVal");
                    if (v == null) {
                        v = p.getAttributeValue(null, "booleanVal");
                    }
                    if (v == null) {
                        v = p.getAttributeValue(null, "stringVal");
                    }
                    if (v != null) {
                        t.mItems.put(name, v);
                    }
                } else if (d == 4 && "item".equals(name) && "feature".equals(path.get(1))) {
                    String item = p.getAttributeValue(null, "name");
                    String type = p.getAttributeValue(null, "type");
                    if (item != null && type != null) {
                        try {
                            t.mAppType.put(item, Integer.parseInt(type.trim()));
                        } catch (NumberFormatException ignored) {
                            // not an app type entry
                        }
                    }
                } else if (d == 5 && "gear_config".equals(name)
                        && "thermalPolicyConfigItem".equals(path.get(1))) {
                    Row r = row(p);
                    if (r != null) {
                        Map<String, TreeMap<Integer, Row>> s =
                                t.mSections.computeIfAbsent(path.get(2), k -> new HashMap<>());
                        for (String key : path.get(3).split("-")) {
                            s.computeIfAbsent(key, k -> new TreeMap<>()).put(r.gear, copy(r));
                        }
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if (!path.isEmpty()) {
                    path.remove(path.size() - 1);
                }
            }
        }
        t.inherit();
        return t;
    }

    private static Row row(XmlPullParser p) {
        Integer gear = attr(p, "tempGear");
        if (gear == null) {
            return null;
        }
        Row r = new Row();
        r.gear = gear;
        r.charge = orUnset(attr(p, "charge"));
        r.speedAdd = orUnset(attr(p, "speedChargeAdd"));
        r.restrict = orUnset(attr(p, "restrict"));
        r.disWifiHotSpot = orUnset(attr(p, "disWifiHotSpot"));
        r.disTorch = orUnset(attr(p, "disTorch"));
        r.disFrameInsert = orUnset(attr(p, "disFrameInsert"));
        return r;
    }

    private static Row copy(Row r) {
        Row c = new Row();
        c.gear = r.gear;
        c.charge = r.charge;
        c.speedAdd = r.speedAdd;
        c.restrict = r.restrict;
        c.disWifiHotSpot = r.disWifiHotSpot;
        c.disTorch = r.disTorch;
        c.disFrameInsert = r.disFrameInsert;
        return c;
    }

    /** Missing attributes come from the same-gear global row; in complexscene charge means 0. */
    private void inherit() {
        Map<String, TreeMap<Integer, Row>> g = mSections.get(GLOBAL);
        TreeMap<Integer, Row> global = g == null ? null : g.get(GLOBAL);
        for (Map.Entry<String, Map<String, TreeMap<Integer, Row>>> s : mSections.entrySet()) {
            if (GLOBAL.equals(s.getKey())) {
                continue;
            }
            boolean complex = "complexscene".equals(s.getKey());
            for (TreeMap<Integer, Row> table : s.getValue().values()) {
                for (Row r : table.values()) {
                    Row base = global == null ? null : global.get(r.gear);
                    if (r.charge == UNSET) {
                        r.charge = complex || base == null ? 0 : base.charge;
                    }
                    if (r.speedAdd == UNSET && base != null) {
                        r.speedAdd = base.speedAdd;
                    }
                    if (r.restrict == UNSET && base != null) {
                        r.restrict = base.restrict;
                    }
                    if (r.disWifiHotSpot == UNSET && base != null) {
                        r.disWifiHotSpot = base.disWifiHotSpot;
                    }
                    if (r.disTorch == UNSET && base != null) {
                        r.disTorch = base.disTorch;
                    }
                    if (r.disFrameInsert == UNSET && base != null) {
                        r.disFrameInsert = base.disFrameInsert;
                    }
                }
            }
        }
    }

    private static Integer attr(XmlPullParser p, String name) {
        String v = p.getAttributeValue(null, name);
        if (v == null) {
            return null;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int orUnset(Integer v) {
        return v == null ? UNSET : v;
    }
}
