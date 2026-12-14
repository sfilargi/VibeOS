// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser and incremental command engine for stock edge-touch (node 23 -> node 8) and
 * effect-touch / touch-scene (node 187 -> node 188) XML configs:
 * {@code odm/firmware/tp/macan/vnd_edge_touch_config_main.xml} and
 * {@code vnd_touch_scene_config_main.xml}.
 *
 * <p>Matches stock {@code OplusGestureUI} {@code ha/{a,b,c}.java}, {@code fa/{b,c}.java}
 * and {@code ga/a.java}:
 * <ul>
 * <li>Parses {@code <device name="default" [gear="..."] [device_id="..."]>} blocks (skipping
 * panel-id-specific blocks when panel id is unknown).
 * <li>Collects {@code <default><command name="..." value="..."/>} into the base default map
 * (later entries for the same command name overwrite earlier ones, matching stock's HashMap).
 * <li>Collects {@code <packages>} blocks into per-package ({@code pkg + "default"}) and
 * per-activity ({@code pkg + activity}) override maps.
 * <li>Applies overrides incrementally: entering a matched rule emits
 * {@code [...previousRuleRestores, ...newOverrides]} joined by {@code ";"}, then remembers
 * {@code newRestores} (the corresponding base default values) for the next transition.
 * Entering an unmatched app (or non-fullscreen mode) resets to the full base defaults.
 * </ul>
 */
final class TouchParamConfig {
    static final String DELIMITER = ";";
    /** Stock maximum command payload length (ga/a.java:831, ja/a.java:765). */
    static final int MAX_PAYLOAD_LEN = 38912;

    static final class DeviceConfig {
        final int gear;
        final int deviceId;
        final Map<String, String> defaults = new LinkedHashMap<>();
        final Map<String, Map<String, String>> rules = new LinkedHashMap<>();

        DeviceConfig(int gear, int deviceId) {
            this.gear = gear;
            this.deviceId = deviceId;
        }
    }

    private final int mVersion;
    private final List<DeviceConfig> mConfigs;
    private final int mMinGear;
    private final int mMaxGear;

    private DeviceConfig mActive;
    private List<String> mPendingRestore = new ArrayList<>();
    private boolean mAtDefaults = false;

    private TouchParamConfig(int version, List<DeviceConfig> configs, int minGear, int maxGear) {
        mVersion = version;
        mConfigs = configs;
        mMinGear = minGear;
        mMaxGear = maxGear;
        selectGear(0, 0);
    }

    int version() {
        return mVersion;
    }

    int minGear() {
        return mMinGear;
    }

    int maxGear() {
        return mMaxGear;
    }

    boolean hasMultipleGears() {
        return mMaxGear > mMinGear;
    }

    boolean hasConfig() {
        return mActive != null && !mActive.defaults.isEmpty();
    }

    /**
     * Selects the config matching (gear, deviceId). Out-of-range gear falls back to
     * {@link #minGear()}, matching stock {@code ga/a.java:423-431}.
     */
    boolean selectGear(int gear, int deviceId) {
        int clamped = (gear < mMinGear || gear > mMaxGear) ? mMinGear : gear;
        DeviceConfig found = null;
        for (DeviceConfig cfg : mConfigs) {
            if (cfg.gear == clamped && cfg.deviceId == deviceId) {
                found = cfg;
                break;
            }
        }
        mActive = found;
        mPendingRestore = new ArrayList<>();
        mAtDefaults = false;
        return mActive != null;
    }

    /** All base default commands joined by ";", resetting pending incremental restores. */
    String resetToDefaults() {
        mPendingRestore = new ArrayList<>();
        if (mActive == null || mActive.defaults.isEmpty()) {
            return null;
        }
        mAtDefaults = true;
        return joinIfFits(new ArrayList<>(mActive.defaults.values()));
    }

    /**
     * Computes the command payload to write when the foreground app/activity changes.
     * Returns null if no write is needed (no config, or already at defaults and unmatched).
     */
    String onForegroundChanged(String pkg, String activity, boolean fullscreen) {
        if (mActive == null || mActive.defaults.isEmpty()) {
            return null;
        }
        if (!fullscreen || pkg == null || pkg.isEmpty()) {
            if (mAtDefaults && mPendingRestore.isEmpty()) {
                return null;
            }
            return resetToDefaults();
        }
        Map<String, String> overrides = null;
        if (activity != null && !activity.isEmpty()) {
            overrides = mActive.rules.get(pkg + activity);
        }
        if (overrides == null) {
            overrides = mActive.rules.get(pkg + "default");
        }
        if (overrides == null || overrides.isEmpty()) {
            if (mAtDefaults && mPendingRestore.isEmpty()) {
                return null;
            }
            return resetToDefaults();
        }
        return applyOverrides(overrides);
    }

    /**
     * Applies a named synthetic package scene (such as stock's {@code "oplus.inputting_method"}
     * in {@code vnd_touch_scene_config_main.xml}), matching stock {@code ja/a.java#n(String)}.
     * Returns null without resetting defaults if the XML has no rule for {@code scenePkg}.
     */
    String applyScene(String scenePkg) {
        if (mActive == null || mActive.defaults.isEmpty()
                || scenePkg == null || scenePkg.isEmpty()) {
            return null;
        }
        Map<String, String> overrides = mActive.rules.get(scenePkg + "default");
        if (overrides == null || overrides.isEmpty()) {
            return null;
        }
        return applyOverrides(overrides);
    }

    private String applyOverrides(Map<String, String> overrides) {
        List<String> newCmds = new ArrayList<>(overrides.size());
        List<String> nextRestore = new ArrayList<>(overrides.size());
        for (Map.Entry<String, String> e : overrides.entrySet()) {
            newCmds.add(e.getValue());
            String def = mActive.defaults.get(e.getKey());
            if (def != null) {
                nextRestore.add(def);
            }
        }
        if (newCmds.isEmpty()) {
            return null;
        }
        List<String> toWrite = new ArrayList<>(mPendingRestore.size() + newCmds.size());
        toWrite.addAll(mPendingRestore);
        toWrite.addAll(newCmds);
        mPendingRestore = nextRestore;
        mAtDefaults = false;
        return joinIfFits(toWrite);
    }

    /** Returns the list of all base default commands for the active gear (for inspection/tests). */
    List<String> defaultCommands() {
        if (mActive == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(mActive.defaults.values());
    }

    private static String joinIfFits(List<String> cmds) {
        if (cmds.isEmpty()) {
            return null;
        }
        String joined = String.join(DELIMITER, cmds);
        return joined.length() <= MAX_PAYLOAD_LEN ? joined : null;
    }

    static TouchParamConfig parse(XmlPullParser parser) throws XmlPullParserException, IOException {
        int version = 0;
        int minGear = 0;
        int maxGear = 0;
        List<DeviceConfig> configs = new ArrayList<>();

        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("version".equals(tag)) {
                    String txt = parser.nextText().trim();
                    try {
                        version = Integer.parseInt(txt);
                    } catch (NumberFormatException ignored) {
                    }
                } else if ("device".equals(tag)) {
                    DeviceConfig cfg = parseDevice(parser);
                    if (cfg != null) {
                        if (cfg.gear < minGear) {
                            minGear = cfg.gear;
                        }
                        if (cfg.gear > maxGear) {
                            maxGear = cfg.gear;
                        }
                        configs.add(cfg);
                    }
                }
            }
            event = parser.next();
        }
        return new TouchParamConfig(version, configs, minGear, maxGear);
    }

    private static DeviceConfig parseDevice(XmlPullParser parser)
            throws XmlPullParserException, IOException {
        String name = parser.getAttributeValue(null, "name");
        String gearAttr = parser.getAttributeValue(null, "gear");
        String deviceIdAttr = parser.getAttributeValue(null, "device_id");
        String panelIdAttr = parser.getAttributeValue(null, "panel_id");
        int depth = parser.getDepth();

        if (!"default".equals(name) || panelIdAttr != null) {
            skipTag(parser, depth);
            return null;
        }
        int gear = parseIntOr(gearAttr, 0);
        int deviceId = parseIntOr(deviceIdAttr, 0);
        DeviceConfig cfg = new DeviceConfig(gear, deviceId);

        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT
                    || (event == XmlPullParser.END_TAG && parser.getDepth() <= depth)) {
                break;
            }
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("default".equals(tag)) {
                    parseCommandsInto(parser, cfg.defaults);
                } else if ("packages".equals(tag)) {
                    parsePackages(parser, cfg);
                }
            }
        }
        return cfg;
    }

    private static void parsePackages(XmlPullParser parser, DeviceConfig cfg)
            throws XmlPullParserException, IOException {
        int depth = parser.getDepth();
        List<String> pkgs = null;
        Map<String, String> pkgDefault = null;

        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT
                    || (event == XmlPullParser.END_TAG && parser.getDepth() <= depth)) {
                break;
            }
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("pkg_list".equals(tag)) {
                    pkgs = parsePkgList(parser);
                } else if ("default".equals(tag)) {
                    pkgDefault = new LinkedHashMap<>();
                    parseCommandsInto(parser, pkgDefault);
                } else if ("activity".equals(tag)) {
                    String pkgName = parser.getAttributeValue(null, "pkg_name");
                    String actName = parser.getAttributeValue(null, "activity_name");
                    Map<String, String> actCmds = new LinkedHashMap<>();
                    parseCommandsInto(parser, actCmds);
                    if (pkgName != null && actName != null && !actCmds.isEmpty()) {
                        cfg.rules.put(pkgName + actName, actCmds);
                    }
                }
            }
        }
        if (pkgs != null && pkgDefault != null && !pkgDefault.isEmpty()) {
            for (String pkg : pkgs) {
                cfg.rules.put(pkg + "default", pkgDefault);
            }
        }
    }

    private static List<String> parsePkgList(XmlPullParser parser)
            throws XmlPullParserException, IOException {
        int depth = parser.getDepth();
        List<String> pkgs = new ArrayList<>();
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT
                    || (event == XmlPullParser.END_TAG && parser.getDepth() <= depth)) {
                break;
            }
            if (event == XmlPullParser.START_TAG && "item".equals(parser.getName())) {
                String name = parser.getAttributeValue(null, "name");
                if (name != null && !name.isEmpty()) {
                    pkgs.add(name);
                }
            }
        }
        return pkgs;
    }

    private static void parseCommandsInto(XmlPullParser parser, Map<String, String> out)
            throws XmlPullParserException, IOException {
        int depth = parser.getDepth();
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT
                    || (event == XmlPullParser.END_TAG && parser.getDepth() <= depth)) {
                break;
            }
            if (event == XmlPullParser.START_TAG && "command".equals(parser.getName())) {
                String name = parser.getAttributeValue(null, "name");
                String value = parser.getAttributeValue(null, "value");
                if (name != null && value != null) {
                    out.put(name, value);
                }
            }
        }
    }

    private static void skipTag(XmlPullParser parser, int depth)
            throws XmlPullParserException, IOException {
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_DOCUMENT
                    || (event == XmlPullParser.END_TAG && parser.getDepth() <= depth)) {
                break;
            }
        }
    }

    private static int parseIntOr(String s, int fallback) {
        if (s == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
