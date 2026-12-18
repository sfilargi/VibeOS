/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Thin JNI entry point for the Rust RAM Expansion core ({@code libvibeos_ramexpand_jni}).
 * Follows the {@code System.loadLibrary} pattern in
 * {@code packages/modules/NpuManager/service/java/com/android/server/npumanager/NpuAllocator.java}.
 */
final class RamExpandNative {
    static final String PROP_NANDSWAP = "persist.sys.oplus.nandswap";
    static final String PROP_NANDSWAP_CFG = "persist.sys.oplus.nandswap.cfg";
    static final String PROP_NANDSWAP_CONDITION = "persist.sys.oplus.nandswap.condition";
    static final String PROP_NANDSWAP_LVL = "persist.sys.oplus.nandswap.lvl";
    static final String PROP_NANDSWAP_STORAGE_MIN = "persist.sys.oplus.nandswap.storage.min";
    static final String PROP_NANDSWAP_SWAPSIZE = "persist.sys.oplus.nandswap.swapsize";
    static final String PROP_NANDSWAP_SWAPSIZE_CURR = "persist.sys.oplus.nandswap.swapsize.curr";

    static final long BYTES_PER_GIB = 1073741824L;

    static {
        System.loadLibrary("vibeos_ramexpand_jni");
    }

    private RamExpandNative() {}

    static List<Integer> parseExpandOptions(String cfgProp) {
        int[] raw = nativeParseExpandOptions(cfgProp);
        if (raw == null || raw.length == 0) {
            return Collections.emptyList();
        }
        List<Integer> out = new ArrayList<>(raw.length);
        for (int v : raw) {
            out.add(v);
        }
        return Collections.unmodifiableList(out);
    }

    private static native int[] nativeParseExpandOptions(String cfgProp);

    static native boolean isSupportRamExpand(String cfgProp);

    static native int getExpandCurr(String conditionProp, String swapsizeCurrProp);

    static native int getExpandLvl(String lvlProp, int optionCount);

    static native int getEffectiveExpandLvl(String cfgProp, String swapsizeProp);

    static native boolean isDataDirectoryEnough(String storageMinProp, long availableBytes);

    static native boolean isUserSetIneffective(
            boolean checked,
            int selectedLvl,
            String cfgProp,
            String conditionProp,
            String swapsizeCurrProp);

    static native int classifyPhysicalRamGb(long totalMemBytes);

    static native String formatAboutPhoneSummary(int physicalRamGb, int expandCurrGb);
}
