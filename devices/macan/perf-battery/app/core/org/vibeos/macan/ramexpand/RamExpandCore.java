/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure logic for stock OxygenOS RAM Expansion ({@code RamExpandUtils} /
 * {@code RamInfoPreferenceController}), free of Android runtime dependencies so host JUnit tests
 * compile and verify this exact source file directly.
 */
public final class RamExpandCore {
    public static final String PROP_NANDSWAP = "persist.sys.oplus.nandswap";
    public static final String PROP_NANDSWAP_CFG = "persist.sys.oplus.nandswap.cfg";
    public static final String PROP_NANDSWAP_CONDITION = "persist.sys.oplus.nandswap.condition";
    public static final String PROP_NANDSWAP_LVL = "persist.sys.oplus.nandswap.lvl";
    public static final String PROP_NANDSWAP_STORAGE_MIN = "persist.sys.oplus.nandswap.storage.min";
    public static final String PROP_NANDSWAP_SWAPSIZE = "persist.sys.oplus.nandswap.swapsize";
    public static final String PROP_NANDSWAP_SWAPSIZE_CURR =
            "persist.sys.oplus.nandswap.swapsize.curr";

    public static final long BYTES_PER_GIB = 1073741824L;

    private RamExpandCore() {}

    /** Parses {@code persist.sys.oplus.nandswap.cfg} (e.g. {@code "4,8,12"}). */
    public static List<Integer> parseExpandOptions(String cfgProp) {
        if (cfgProp == null || cfgProp.isEmpty()) {
            return Collections.emptyList();
        }
        String[] parts = cfgProp.split(",");
        if (parts.length <= 1) {
            return Collections.emptyList();
        }
        List<Integer> out = new ArrayList<>();
        for (String raw : parts) {
            String s = raw.trim();
            if (s.isEmpty()) {
                continue;
            }
            try {
                int v = Integer.parseInt(s);
                if (v > 0) {
                    out.add(v);
                }
            } catch (NumberFormatException ignored) {
                // Skip malformed token, matching stock RamExpandUtils.getExpandList().
            }
        }
        return out.size() > 1 ? Collections.unmodifiableList(out) : Collections.emptyList();
    }

    /** Matches stock {@code RamExpandUtils.isSupportRamExpand()}. */
    public static boolean isSupportRamExpand(String cfgProp) {
        return parseExpandOptions(cfgProp).size() > 1;
    }

    /** Matches stock {@code RamExpandUtils.getExpandCurr()}. */
    public static int getExpandCurr(String conditionProp, String swapsizeCurrProp) {
        if (!"true".equals(conditionProp)) {
            return 0;
        }
        return parseNonNegativeInt(swapsizeCurrProp, 0);
    }

    /** Matches stock {@code RamExpandUtils.getExpandLvl()}. */
    public static int getExpandLvl(String lvlProp, int optionCount) {
        int lvl = parseNonNegativeInt(lvlProp, 0);
        if (optionCount <= 0) {
            return 0;
        }
        return Math.min(lvl, optionCount - 1);
    }

    /** Matches stock {@code RamExpandUtils.getEffectiveExpandlvl()}. */
    public static int getEffectiveExpandLvl(String cfgProp, String swapsizeProp) {
        List<Integer> options = parseExpandOptions(cfgProp);
        if (options.isEmpty()) {
            return 0;
        }
        int swapsize = parseNonNegativeInt(swapsizeProp, -1);
        int idx = options.indexOf(swapsize);
        return idx >= 0 ? idx : 0;
    }

    /** Matches stock {@code RamExpandUtils.isDataDirectoryEnough()}. */
    public static boolean isDataDirectoryEnough(String storageMinProp, long availableBytes) {
        if (storageMinProp == null || storageMinProp.trim().isEmpty()) {
            return false;
        }
        long minGb;
        try {
            minGb = Long.parseLong(storageMinProp.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (minGb <= 0L || minGb > Long.MAX_VALUE / BYTES_PER_GIB) {
            return false;
        }
        return minGb * BYTES_PER_GIB <= availableBytes;
    }

    /**
     * Matches stock {@code RamExpandUtils.isRamExpandUserSetIneffective()}: returns true when
     * the user's pending enabled/level setting differs from the currently active boot size.
     */
    public static boolean isUserSetIneffective(
            boolean checked,
            int selectedLvl,
            String cfgProp,
            String conditionProp,
            String swapsizeCurrProp) {
        int expandCurr = getExpandCurr(conditionProp, swapsizeCurrProp);
        int desiredGb = 0;
        if (checked) {
            List<Integer> options = parseExpandOptions(cfgProp);
            if (selectedLvl >= 0 && selectedLvl < options.size()) {
                desiredGb = options.get(selectedLvl);
            }
        }
        return expandCurr != desiredGb;
    }

    /** Maps kernel {@code totalMem} bytes to marketed RAM capacity in GiB. */
    public static int classifyPhysicalRamGb(long totalMemBytes) {
        if (totalMemBytes <= 0L) {
            return 0;
        }
        long kib = totalMemBytes / 1024L;
        if (kib <= 3145728L) return 3;
        if (kib <= 4194304L) return 4;
        if (kib <= 6291456L) return 6;
        if (kib <= 8388608L) return 8;
        if (kib <= 12582912L) return 12;
        if (kib <= 16777216L) return 16;
        return 24;
    }

    /** Formats the About phone > RAM summary string matching stock {@code RamInfoPreferenceController}. */
    public static String formatAboutPhoneSummary(int physicalRamGb, int expandCurrGb) {
        if (physicalRamGb <= 0) {
            return "";
        }
        if (expandCurrGb > 0) {
            return physicalRamGb + " GB + " + expandCurrGb + " GB";
        }
        return physicalRamGb + " GB";
    }

    private static int parseNonNegativeInt(String raw, int fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            int v = Integer.parseInt(raw.trim());
            return v >= 0 ? v : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
