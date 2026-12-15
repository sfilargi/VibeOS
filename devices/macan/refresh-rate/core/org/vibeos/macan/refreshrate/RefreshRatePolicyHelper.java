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
    public static final String CAMERA_PACKAGE_NAME = "com.oplus.camera";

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
        private final Set<String> mNotSupportOverridePackages;

        public AppConfigCatalog(
                int defaultHighRateId,
                Map<String, Integer> highRateIds,
                Set<String> originalPolicyPackages,
                Set<String> notSupportOverridePackages) {
            mDefaultHighRateId = defaultHighRateId;
            mHighRateIds = Collections.unmodifiableMap(highRateIds);
            mOriginalPolicyPackages = Collections.unmodifiableSet(originalPolicyPackages);
            mNotSupportOverridePackages = Collections.unmodifiableSet(notSupportOverridePackages);
        }

        public static AppConfigCatalog empty() {
            return new AppConfigCatalog(
                    RATE_ID_120,
                    Collections.emptyMap(),
                    Collections.emptySet(),
                    Collections.emptySet());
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
         * Stock {@code ScreenRefreshRateAppPreLoad} + {@code OplusRefreshRateConfigs}:
         * excludes {@code com.oplus.camera}, game apps, {@code <notSupportOverride>},
         * {@code <enableAwlaysOriginal>} CTS packages, and 144/165 Hz extreme-high games.
         */
        public boolean isUnsupportedForOverride(String pkg, boolean isGameApp) {
            if (pkg == null || pkg.isEmpty()) {
                return true;
            }
            if (CAMERA_PACKAGE_NAME.equals(pkg)
                    || isGameApp
                    || mOriginalPolicyPackages.contains(pkg)
                    || mNotSupportOverridePackages.contains(pkg)) {
                return true;
            }
            int highId = getDefaultHighRateId(pkg);
            return highId == RATE_ID_144 || highId == RATE_ID_165;
        }

        public boolean isUnsupportedForOverride(String pkg) {
            return isUnsupportedForOverride(pkg, false);
        }

        /**
         * Exact stock {@code ScreenRefreshUtils.getAppSwitchTargets} on macan
         * ({@code choiceModeRate = 120}, {@code isLowRefreshRatePhone() = false}):
         * returns {@code [onHz, offHz]} (e.g. {@code [120, 60]} for 60 Hz apps,
         * {@code [120, 90]} for 90 Hz / 120 Hz / unlisted apps).
         */
        public int[] getSwitchTargets(String pkg) {
            return getHighModeSwitchTargets(getDefaultHighHz(pkg));
        }

        /** Exact stock {@code ScreenRefreshAppPreference.isSwitchOn}. */
        public boolean isSwitchChecked(String pkg, Map<String, Integer> overrides) {
            int effectiveHz = 0;
            if (overrides != null && pkg != null) {
                Integer overrideId = overrides.get(pkg);
                if (overrideId != null) {
                    effectiveHz = rateIdToHz(overrideId);
                }
            }
            if (effectiveHz <= 0) {
                effectiveHz = getDefaultHighHz(pkg);
            }
            int[] targets = getSwitchTargets(pkg);
            return resolveSwitchChecked(effectiveHz, targets[0], targets[1]);
        }

        /** Exact stock {@code ScreenRefreshAppPreference.applyOverride(boolean)}. */
        public String toggleOverride(String raw, String pkg, boolean checked) {
            if (pkg == null || pkg.isEmpty() || isUnsupportedForOverride(pkg, false)) {
                return raw == null ? "" : raw;
            }
            int[] targets = getSwitchTargets(pkg);
            int targetRateId = hzToRateId(checked ? targets[0] : targets[1]);
            return updateOverride(raw, pkg, targetRateId);
        }

        /**
         * Migrates any legacy {@code oplus_refreshrate_app_override_map} (e.g. from the prior
         * 4-option picker) to stock's binary switch targets, dropping unsupported packages.
         */
        public String migrateOverrideMap(String raw) {
            return migrateOverrideMap(raw, Collections.emptySet());
        }

        /**
         * Migrates any legacy {@code oplus_refreshrate_app_override_map} to stock's binary switch
         * targets, also dropping any packages in {@code extraUnsupportedPackages} (such as
         * non-extreme game apps discovered via {@code PackageManager}).
         */
        public String migrateOverrideMap(String raw, Set<String> extraUnsupportedPackages) {
            Map<String, Integer> parsed = parseOverrideMap(raw);
            if (parsed.isEmpty()) {
                return "";
            }
            Map<String, Integer> migrated = new HashMap<>();
            for (Map.Entry<String, Integer> e : parsed.entrySet()) {
                String pkg = e.getKey();
                Integer rawId = e.getValue();
                boolean isExtraUnsupported =
                        extraUnsupportedPackages != null && extraUnsupportedPackages.contains(pkg);
                if (rawId == null || isUnsupportedForOverride(pkg, isExtraUnsupported)) {
                    continue;
                }
                int rawHz = rateIdToHz(rawId);
                if (rawHz <= 0) {
                    continue;
                }
                int[] targets = getSwitchTargets(pkg);
                boolean checked = resolveSwitchChecked(rawHz, targets[0], targets[1]);
                int normId = hzToRateId(checked ? targets[0] : targets[1]);
                if (normId != RATE_ID_UNSPECIFIED) {
                    migrated.put(pkg, normId);
                }
            }
            return serializeOverrideMap(migrated);
        }

        public int size() {
            return mHighRateIds.size();
        }
    }

    private RefreshRatePolicyHelper() {}

    public static int[] getHighModeSwitchTargets(int defaultHighHz) {
        if (defaultHighHz <= 0) {
            return new int[]{120, 90};
        }
        return defaultHighHz < 120
                ? new int[]{120, defaultHighHz}
                : new int[]{defaultHighHz, 90};
    }

    public static boolean resolveSwitchChecked(int effectiveHz, int onHz, int offHz) {
        if (onHz == offHz) {
            return false;
        }
        if (effectiveHz == onHz) {
            return true;
        }
        return effectiveHz != offHz && effectiveHz >= onHz;
    }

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
        Set<String> notSupport = new HashSet<>();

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
                } else if ("notSupportOverride".equals(tag)) {
                    String pkg = p.getAttributeValue(null, "package");
                    if (pkg != null && !pkg.isEmpty()) {
                        notSupport.add(pkg);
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
                        } else if ("notSupportOverride".equals(section)) {
                            notSupport.add(pkg);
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
        return new AppConfigCatalog(defaultHigh, highRates, orig, notSupport);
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
