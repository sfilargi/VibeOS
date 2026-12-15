/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.vibeos.macan.ramexpand;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemProperties;

import java.util.List;

/**
 * Android system-property and storage adapter for {@link RamExpandCore}.
 */
final class RamExpandProps {
    private RamExpandProps() {}

    static List<Integer> getExpandOptions() {
        return RamExpandCore.parseExpandOptions(
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CFG, ""));
    }

    static boolean isSupportRamExpand() {
        return RamExpandCore.isSupportRamExpand(
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CFG, ""));
    }

    static boolean isRamExpandChecked() {
        return "true".equals(SystemProperties.get(RamExpandCore.PROP_NANDSWAP, "true"));
    }

    static void setRamExpandChecked(boolean checked) {
        SystemProperties.set(RamExpandCore.PROP_NANDSWAP, checked ? "true" : "false");
    }

    static int getExpandLvl() {
        return RamExpandCore.getExpandLvl(
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_LVL, "0"),
                getExpandOptions().size());
    }

    static void setExpandLvl(int lvl) {
        SystemProperties.set(RamExpandCore.PROP_NANDSWAP_LVL, Integer.toString(lvl));
    }

    static int getExpandCurr() {
        return RamExpandCore.getExpandCurr(
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CONDITION, "false"),
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_SWAPSIZE_CURR, "0"));
    }

    static int getEffectiveExpandLvl() {
        return RamExpandCore.getEffectiveExpandLvl(
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CFG, ""),
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_SWAPSIZE, "0"));
    }

    static boolean isDataDirectoryEnough() {
        String storageMin = SystemProperties.get(RamExpandCore.PROP_NANDSWAP_STORAGE_MIN, "");
        long availableBytes;
        try {
            availableBytes = new StatFs(Environment.getDataDirectory().getPath())
                    .getAvailableBytes();
        } catch (IllegalArgumentException e) {
            return false;
        }
        return RamExpandCore.isDataDirectoryEnough(storageMin, availableBytes);
    }

    static boolean isUserSetIneffective() {
        return RamExpandCore.isUserSetIneffective(
                isRamExpandChecked(),
                getExpandLvl(),
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CFG, ""),
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_CONDITION, "false"),
                SystemProperties.get(RamExpandCore.PROP_NANDSWAP_SWAPSIZE_CURR, "0"));
    }

    /** Matches stock {@code RamExpandUtils.cancelUserSet()}. */
    static void cancelUserSet() {
        setRamExpandChecked(getExpandCurr() > 0);
        setExpandLvl(getEffectiveExpandLvl());
    }

    static String getAboutPhoneSummary(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        long totalMem = 0L;
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            totalMem = mi.totalMem;
        }
        int physicalGb = RamExpandCore.classifyPhysicalRamGb(totalMem);
        return RamExpandCore.formatAboutPhoneSummary(physicalGb, getExpandCurr());
    }
}
