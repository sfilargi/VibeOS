// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java state cache and IPC contract for forwarding modem DSDA/MSIM sub-mode
 * ({@code ISubsysRadio.getMsimSubModeState} / {@code radioMsimSubModeInd}) from
 * {@code VibeOSRfExposure} to {@code VibeOSMacanNrDualSim}.
 *
 * <p>Kept completely independent of {@link CellularSarEngine} and {@link FccRoamingTracker}
 * so DSDA forwarding can never alter regulatory cellular SAR state or HAL sequencing.
 */
public final class MsimSubModeForwarder {
    /** Signature-level permission guarding both state and request broadcasts. */
    public static final String PERMISSION_MSIM_SUB_MODE =
            "org.vibeos.rfexposure.permission.MSIM_SUB_MODE";

    /** Protected broadcast sent explicitly to {@code org.vibeos.macan.nrdualsim}. */
    public static final String ACTION_MSIM_SUB_MODE_CHANGED =
            "org.vibeos.rfexposure.action.MSIM_SUB_MODE_CHANGED";

    /** Protected broadcast sent by {@code org.vibeos.macan.nrdualsim} on startup / refresh. */
    public static final String ACTION_REQUEST_MSIM_SUB_MODE =
            "org.vibeos.rfexposure.action.REQUEST_MSIM_SUB_MODE";

    public static final String TARGET_PACKAGE_NR_DUALSIM = "org.vibeos.macan.nrdualsim";

    // Broadcast extras (carry every field stock MsimSubModeManager receives from ISubsysRadio)
    public static final String EXTRA_SLOT = "slot";
    public static final String EXTRA_MSIM_SUB_MODE = "msim_sub_mode";
    public static final String EXTRA_DSDA_TX_MODE = "dsda_tx_mode";
    public static final String EXTRA_INDICATION_TYPE = "indication_type";
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_TIMESTAMP_MS = "timestamp_ms";
    public static final String EXTRA_REFRESH = "refresh";

    public static final int INDICATION_TYPE_RESPONSE = -1;
    public static final String SOURCE_RESPONSE = "response";
    public static final String SOURCE_INDICATION = "indication";
    public static final String SOURCE_CACHED = "cached";

    // Stock MsimSubModeManager enums (subsys-litefeature-plugin.jar)
    public static final int MSIM_SUB_MODE_DSDS = 0;
    public static final int MSIM_SUB_MODE_DSDA = 1;
    public static final int MSIM_SUB_MODE_DSDA_MTK_ONGOING = 2;
    public static final int MSIM_SUB_MODE_DSDA_MTK_DSDA = 3;
    public static final int MSIM_SUB_MODE_DSDA_MTK_DSDS = 4;
    public static final int MSIM_SUB_MODE_INVALID = 255;

    public static final int DSDA_TX_MODE_NONE = 0;
    public static final int DSDA_TX_MODE_TX_FULL = 1;
    public static final int DSDA_TX_MODE_TX_SHARING = 2;
    public static final int DSDA_TX_MODE_TX_FASTSTREAM_GAIN = 3;
    public static final int DSDA_TX_MODE_INVALID = 255;

    /** Immutable per-slot snapshot emitted to {@code VibeOSMacanNrDualSim}. */
    public static final class SlotState {
        public final int slot;
        public final int msimSubMode;
        public final int dsdaTxMode;
        public final int indicationType;
        public final String source;
        public final long timestampMs;

        public SlotState(int slot, int msimSubMode, int dsdaTxMode, int indicationType,
                String source, long timestampMs) {
            this.slot = slot;
            this.msimSubMode = msimSubMode;
            this.dsdaTxMode = dsdaTxMode;
            this.indicationType = indicationType;
            this.source = source;
            this.timestampMs = timestampMs;
        }

        public SlotState withSource(String newSource) {
            return new SlotState(slot, msimSubMode, dsdaTxMode, indicationType,
                    newSource, timestampMs);
        }

        @Override
        public String toString() {
            return "slot=" + slot
                    + " msimSubMode=" + msimSubMode
                    + " dsdaTxMode=" + dsdaTxMode
                    + " indType=" + indicationType
                    + " source=" + source
                    + " ts=" + timestampMs;
        }
    }

    private final SlotState[] mSlots;

    public MsimSubModeForwarder(int slotCount) {
        mSlots = new SlotState[Math.max(1, slotCount)];
    }

    public int slotCount() {
        return mSlots.length;
    }

    /**
     * Records a {@code getMsimSubModeStateResponse} for {@code slot}.
     * Returns the {@link SlotState} to forward, or {@code null} on error or invalid slot
     * (never overwrites a valid cached state on HAL error).
     */
    public SlotState onResponse(int slot, boolean ok, int msimSubMode, int dsdaTxMode,
            long timestampMs) {
        if (!ok || slot < 0 || slot >= mSlots.length) {
            return null;
        }
        SlotState state = new SlotState(slot, msimSubMode, dsdaTxMode,
                INDICATION_TYPE_RESPONSE, SOURCE_RESPONSE, timestampMs);
        mSlots[slot] = state;
        return state;
    }

    /**
     * Records an unsolicited {@code radioMsimSubModeInd} for {@code slot}.
     * Returns the {@link SlotState} to forward, or {@code null} for invalid slot.
     */
    public SlotState onIndication(int slot, int indicationType, int msimSubMode, int dsdaTxMode,
            long timestampMs) {
        if (slot < 0 || slot >= mSlots.length) {
            return null;
        }
        SlotState state = new SlotState(slot, msimSubMode, dsdaTxMode,
                indicationType, SOURCE_INDICATION, timestampMs);
        mSlots[slot] = state;
        return state;
    }

    /**
     * Returns cached states for all slots that have received at least one modem value,
     * tagged with {@link #SOURCE_CACHED}, in slot order for startup replay.
     */
    public List<SlotState> cachedStatesForReplay() {
        List<SlotState> out = new ArrayList<>(mSlots.length);
        for (SlotState s : mSlots) {
            if (s != null) {
                out.add(s.withSource(SOURCE_CACHED));
            }
        }
        return out;
    }

    public SlotState getSlotState(int slot) {
        if (slot < 0 || slot >= mSlots.length) {
            return null;
        }
        return mSlots[slot];
    }

    public String describeState() {
        StringBuilder sb = new StringBuilder("msim=[");
        for (int i = 0; i < mSlots.length; i++) {
            if (i > 0) sb.append(", ");
            SlotState s = mSlots[i];
            if (s == null) {
                sb.append("slot").append(i).append(":none");
            } else {
                sb.append("slot").append(i).append(':')
                        .append(s.msimSubMode).append(':').append(s.dsdaTxMode)
                        .append('(').append(s.source).append(')');
            }
        }
        sb.append(']');
        return sb.toString();
    }
}
