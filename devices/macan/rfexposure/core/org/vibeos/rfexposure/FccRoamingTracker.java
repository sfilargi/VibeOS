// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Pure-Java implementation of stock {@code com.oplus.epa.FccRoamingEvent}
 * ({@code oplus-subsystem-service.jar}, {@code [12b288]}–{@code [12b836]}).
 *
 * <p>Tracks the serving MCC across all active SIM slots against stock's exact
 * 46 FCC-region MCC table. When {@code fccDisableDcSar} is enabled (matching
 * {@code TelephonyFeature.OPLUS_FEATURE_FCC_DISABLE_DC_SAR}), transitions into
 * an FCC MCC emit {@link #DUTY_CYCLE_SAR_MODE_DISABLE} (2) and transitions out
 * emit {@link #DUTY_CYCLE_SAR_MODE_ENABLE} (0) for {@code ISubsysRadio.setRtSarMode}.
 *
 * <p>On CPH2771EX01 (macan), {@code oplus.software.radio.fcc_disable_dc_sar} is
 * absent ({@code false}), so stock never calls {@code setRtSarMode}.
 */
public final class FccRoamingTracker {
    /** Stock {@code FccRoamingEvent.DUTY_CYCLE_SAR_MODE_ENABLE}. */
    public static final int DUTY_CYCLE_SAR_MODE_ENABLE = 0;

    /** Stock {@code FccRoamingEvent.DUTY_CYCLE_SAR_MODE_DISABLE}. */
    public static final int DUTY_CYCLE_SAR_MODE_DISABLE = 2;

    /** Exact 46-entry {@code FccRoamingEvent.mFccMcc} table from stock {@code <clinit>}. */
    public static final Set<String> FCC_MCCS = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(
                    "310", "311", "312", "313", "314", "315", "316", "330", "332",
                    "534", "535", "544", "334", "722", "734", "732", "740", "730",
                    "716", "748", "708", "710", "714", "744", "363", "364", "362",
                    "302", "704", "706", "368", "372", "370", "338", "374", "342",
                    "352", "358", "360", "738", "746", "356", "702", "344", "736",
                    "712")));

    private final boolean mFccDisableDcSar;
    private final String[] mSlotMccs;
    private boolean mIsFccRoaming = false;
    private boolean mHasTransitioned = false;

    public FccRoamingTracker(int slotCount, boolean fccDisableDcSar) {
        if (slotCount < 1) {
            throw new IllegalArgumentException("slotCount must be >= 1");
        }
        mFccDisableDcSar = fccDisableDcSar;
        mSlotMccs = new String[slotCount];
        Arrays.fill(mSlotMccs, "");
    }

    public static boolean isFccMcc(String mcc) {
        return mcc != null && !mcc.isEmpty() && FCC_MCCS.contains(mcc.trim());
    }

    public static boolean isFccMcc(int mcc) {
        if (mcc <= 0) {
            return false;
        }
        return FCC_MCCS.contains(Integer.toString(mcc));
    }

    /** Extracts a 3-digit MCC from a PLMN numeric string (e.g. "310260" -> "310"). */
    public static String extractMccFromNumeric(String operatorNumeric) {
        if (operatorNumeric == null) {
            return "";
        }
        String trimmed = operatorNumeric.trim();
        if (trimmed.length() < 3) {
            return "";
        }
        for (int i = 0; i < 3; i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return "";
            }
        }
        return trimmed.substring(0, 3);
    }

    public boolean isFccDisableDcSarEnabled() {
        return mFccDisableDcSar;
    }

    public boolean isFccRoaming() {
        return mIsFccRoaming;
    }

    public boolean hasTransitioned() {
        return mHasTransitioned;
    }

    /** Returns the mode corresponding to the current roaming state. */
    public int currentRtSarMode() {
        return mIsFccRoaming ? DUTY_CYCLE_SAR_MODE_DISABLE : DUTY_CYCLE_SAR_MODE_ENABLE;
    }

    /**
     * Updates the MCC for {@code slot}.
     *
     * @return the {@code setRtSarMode} argument to send if {@code fccDisableDcSar} is enabled
     *         and {@link #isFccRoaming()} changed; otherwise {@code null}.
     */
    public Integer updateSlotMcc(int slot, String mcc) {
        if (slot < 0 || slot >= mSlotMccs.length) {
            return null;
        }
        mSlotMccs[slot] = (mcc == null) ? "" : mcc.trim();
        boolean nowRoaming = false;
        for (String m : mSlotMccs) {
            if (isFccMcc(m)) {
                nowRoaming = true;
                break;
            }
        }
        if (nowRoaming == mIsFccRoaming) {
            return null;
        }
        mIsFccRoaming = nowRoaming;
        mHasTransitioned = true;
        if (!mFccDisableDcSar) {
            return null;
        }
        return currentRtSarMode();
    }

    /**
     * Updates the MCC for {@code slot} from a numeric integer (as carried in
     * {@code MccChangeIndInfo.mcc}).
     */
    public Integer updateSlotMcc(int slot, int mcc) {
        return updateSlotMcc(slot, mcc > 0 ? Integer.toString(mcc) : "");
    }

    public String describeState() {
        return "fccDisableDcSar=" + mFccDisableDcSar
                + " fccRoaming=" + mIsFccRoaming
                + " slotMccs=" + Arrays.toString(mSlotMccs);
    }
}
