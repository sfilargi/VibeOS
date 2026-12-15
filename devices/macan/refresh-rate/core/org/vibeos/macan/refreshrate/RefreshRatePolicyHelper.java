/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.refreshrate;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Plain-Java refresh-rate settings & per-app config helper shared by the Settings UI
 * and host JUnit tests.
 */
public final class RefreshRatePolicyHelper {
    public static final String CONFIG_XML_PATH = "/my_product/etc/refresh_rate_config.xml";

    public static final String SETTING_SCREEN_REFRESH_RATE = "oplus_customize_screen_refresh_rate";
    public static final String SETTING_OVERRIDE_ENABLE = "oplus_refreshrate_override";
    public static final String SETTING_APP_OVERRIDE_MAP = "oplus_refreshrate_app_override_map";
    public static final String SETTING_SYS_FORCE_60HZ = "sys_force_60Hz";

    public static final int MODE_AUTO = 0;
    public static final int MODE_STANDARD = 2;
    public static final int MODE_HIGH = 3;

    public static final int RATE_ID_UNSPECIFIED = 0;
    public static final int RATE_ID_90 = 1;
    public static final int RATE_ID_60 = 2;
    public static final int RATE_ID_120 = 3;
    public static final int RATE_ID_144 = 4;
    public static final int RATE_ID_72 = 5;
    public static final int RATE_ID_30 = 6;
    public static final int RATE_ID_165 = 7;

    public static final class AppConfigCatalog {
        private final int mDefaultHighRateId;
        private final Map<String, Integer> mHighRateIds;
        private final Set<String> mOriginalPolicyPackages;

        public AppConfigCatalog(
                int defaultHighRateId,
                Map<String, Integer> highRateIds,
                Set<String> originalPolicyPackages) {
            mDefaultHighRateId = defaultHighRateId;
            mHighRateIds = Collections.unmodifiableMap(highRateIds);
            mOriginalPolicyPackages = Collections.unmodifiableSet(originalPolicyPackages);
        }

        public static AppConfigCatalog empty() {
            return new AppConfigCatalog(
                    RATE_ID_120, Collections.emptyMap(), Collections.emptySet());
        }

        public int getDefaultHighRateId(String pkg) {
            Integer id = mHighRateIds.get(pkg);
            if (id != null && id != RATE_ID_UNSPECIFIED) {
                return id;
            }
            return mDefaultHighRateId;
        }

        public int getDefaultHighHz(String pkg) {
            return rateIdToHz(getDefaultHighRateId(pkg));
        }

        /**
         * Apps in CTS original-policy list or whitelisted 144/165 Hz extreme-high games
         * follow in-app settings rather than the 60/90/120 Hz system override picker.
         */
        public boolean isUnsupportedForOverride(String pkg) {
            if (pkg == null) {
                return true;
            }
            if (mOriginalPolicyPackages.contains(pkg)) {
                return true;
            }
            int highId = getDefaultHighRateId(pkg);
            return highId == RATE_ID_144 || highId == RATE_ID_165;
        }

        public int size() {
            return mHighRateIds.size();
        }
    }

    private RefreshRatePolicyHelper() {}

    public static int sanitizeMode(int rawMode) {
        if (rawMode == MODE_STANDARD || rawMode == MODE_HIGH || rawMode == MODE_AUTO) {
            return rawMode;
        }
        return MODE_AUTO;
    }

    public static int rateIdToHz(int rateId) {
        switch (rateId) {
            case RATE_ID_90:
                return 90;
            case RATE_ID_60:
            case RATE_ID_72:
                return 60;
            case RATE_ID_120:
                return 120;
            case RATE_ID_144:
                return 144;
            case RATE_ID_30:
                return 30;
            case RATE_ID_165:
                return 165;
            default:
                return 0;
        }
    }

    public static int hzToRateId(int hz) {
        if (hz <= 0) {
            return RATE_ID_UNSPECIFIED;
        }
        if (hz <= 35) {
            return RATE_ID_30;
        }
        if (hz <= 65) {
            return RATE_ID_60;
        }
        if (hz <= 95) {
            return RATE_ID_90;
        }
        if (hz <= 125) {
            return RATE_ID_120;
        }
        if (hz <= 148) {
            return RATE_ID_144;
        }
        return RATE_ID_165;
    }

    public static Map<String, Integer> parseOverrideMap(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new HashMap<>();
        }
        Map<String, Integer> out = new HashMap<>();
        for (String entry : raw.split(";")) {
            int eq = entry.indexOf('=');
            if (eq <= 0 || eq >= entry.length() - 1) {
                continue;
            }
            String pkg = entry.substring(0, eq).trim();
            String val = entry.substring(eq + 1).trim();
            if (pkg.isEmpty()) {
                continue;
            }
            try {
                int id = Integer.parseInt(val);
                if (rateIdToHz(id) > 0) {
                    out.put(pkg, id);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static String serializeOverrideMap(Map<String, Integer> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return "";
        }
        TreeMap<String, Integer> sorted = new TreeMap<>(overrides);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : sorted.entrySet()) {
            String pkg = e.getKey();
            Integer id = e.getValue();
            if (pkg == null || pkg.isEmpty() || id == null || rateIdToHz(id) <= 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(pkg).append('=').append(id);
        }
        return sb.toString();
    }

    /**
     * Updates or removes a single package override. Passing {@code RATE_ID_UNSPECIFIED}
     * removes the override so the package reverts to stock's config default.
     */
    public static String updateOverride(String raw, String pkg, int rateId) {
        Map<String, Integer> map = parseOverrideMap(raw);
        if (pkg != null && !pkg.isEmpty()) {
            if (rateId == RATE_ID_UNSPECIFIED || rateIdToHz(rateId) <= 0) {
                map.remove(pkg);
            } else {
                map.put(pkg, rateId);
            }
        }
        return serializeOverrideMap(map);
    }

    public static AppConfigCatalog loadCatalogFromFile(String path) {
        File f = new File(path);
        if (!f.isFile()) {
            return AppConfigCatalog.empty();
        }
        try (InputStreamReader r = new InputStreamReader(
                new FileInputStream(f), StandardCharsets.UTF_8)) {
            return parseCatalog(r);
        } catch (Exception e) {
            return AppConfigCatalog.empty();
        }
    }

    public static AppConfigCatalog parseCatalog(Reader reader) throws Exception {
        int defaultHigh = RATE_ID_120;
        Map<String, Integer> highRates = new HashMap<>();
        Set<String> orig = new HashSet<>();

        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        XmlPullParser p = factory.newPullParser();
        p.setInput(reader);
        String section = "";
        int event = p.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = p.getName();
                if ("config".equals(tag)) {
                    String def = p.getAttributeValue(null, "defaultRateId");
                    int id = parseHighSlot(def);
                    if (id != RATE_ID_UNSPECIFIED) {
                        defaultHigh = id;
                    }
                } else if ("enableAwlaysOriginal".equals(tag)
                        || "enableAlwaysOriginal".equals(tag)) {
                    String pkg = p.getAttributeValue(null, "package");
                    if (pkg != null && !pkg.isEmpty()) {
                        orig.add(pkg);
                    } else {
                        section = tag;
                    }
                } else if ("cameraOverride".equals(tag) || "record".equals(tag)) {
                    if (p.getAttributeValue(null, "package") == null) {
                        section = tag;
                    }
                } else if ("item".equals(tag)) {
                    String pkg = p.getAttributeValue(null, "package");
                    if (pkg != null && !pkg.isEmpty()) {
                        if ("enableAwlaysOriginal".equals(section)
                                || "enableAlwaysOriginal".equals(section)) {
                            orig.add(pkg);
                        } else if (section.isEmpty()) {
                            String act = p.getAttributeValue(null, "activity");
                            if (act == null || act.isEmpty()) {
                                int highId = parseHighSlot(p.getAttributeValue(null, "rateId"));
                                if (highId != RATE_ID_UNSPECIFIED) {
                                    highRates.put(pkg, highId);
                                }
                            }
                        }
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                if (p.getName().equals(section)) {
                    section = "";
                }
            }
            event = p.next();
        }
        return new AppConfigCatalog(defaultHigh, highRates, orig);
    }

    private static int parseHighSlot(String rateIdAttr) {
        if (rateIdAttr == null || rateIdAttr.isEmpty()) {
            return RATE_ID_UNSPECIFIED;
        }
        String[] parts = rateIdAttr.trim().split("-");
        if (parts.length < 4) {
            return RATE_ID_UNSPECIFIED;
        }
        try {
            return Integer.parseInt(parts[3].trim());
        } catch (NumberFormatException e) {
            return RATE_ID_UNSPECIFIED;
        }
    }
}
