// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

/**
 * Pure-Java lifecycle router for {@code ISubsysRadio} slot events driving
 * regulatory cellular SAR sequencing on macan.
 */
public final class SubsysRadioRouter {
    /** Matches {@code SubsysHal.SERVICE_STATE_UNAVAILABLE}. */
    public static final int SERVICE_STATE_UNAVAILABLE = 0;

    /** Side-effect transport implemented by {@link CellularSarController} and test fakes. */
    public interface RadioTransport {
        boolean isRadioConnected(int slotIndex);
        void sendSetSarControlState(int slotIndex, int controlState, String reason);
        void sendSetSarState(int slotIndex, int src, int state, String reason);
        void sendSetRtSarMode(int slotIndex, int mode, String reason);
        void updateInCallRefreshTimer();
        void scheduleDiagnosticReadback();
        void queryTestCard(int slotIndex);
        void querySwtpStatus(String reason);
    }

    private final CellularSarEngine mEngine;
    private final FccRoamingTracker mFccRoaming;
    private final int mSlotCount;

    public SubsysRadioRouter(CellularSarEngine engine, FccRoamingTracker fccRoaming,
            int slotCount) {
        mEngine = engine;
        mFccRoaming = fccRoaming;
        mSlotCount = slotCount;
    }

    /**
     * Exact slot-connect order:
     * 1. SAR ready sequence ({@code setSarControlState(0)}, {@code setSarState(0, state)},
     *    optional {@code setRtSarMode}, in-call refresh timer, diagnostic DSI readback).
     * 2. {@code getSimCardType} if test-card probing is initialized.
     */
    public void onSlotConnected(int slotIndex, boolean testCardInitialized,
            RadioTransport transport) {
        if (slotIndex < 0 || slotIndex >= mSlotCount) {
            return;
        }
        applySlotReadySequence(slotIndex, "connect", transport);
        if (testCardInitialized) {
            transport.queryTestCard(slotIndex);
        }
    }

    /**
     * Exact {@code radioStateChanged} order:
     * When {@code state != SERVICE_STATE_UNAVAILABLE}, runs the full SAR ready sequence,
     * test-card query, and SWTP query.
     */
    public void onRadioStateChanged(int slotIndex, int state, RadioTransport transport) {
        if (slotIndex < 0 || slotIndex >= mSlotCount) {
            return;
        }
        if (state != SERVICE_STATE_UNAVAILABLE) {
            applySlotReadySequence(slotIndex, "radio_available", transport);
            transport.queryTestCard(slotIndex);
            transport.querySwtpStatus("radio_available");
        }
    }

    /**
     * Runs the exact stock SAR slot-ready sequence.
     */
    public void applySlotReadySequence(int slotIndex, String reason, RadioTransport transport) {
        if (slotIndex < 0 || slotIndex >= mSlotCount || !transport.isRadioConnected(slotIndex)) {
            return;
        }
        int state = mEngine.computeSarState();
        mEngine.recordSentState(state);

        transport.sendSetSarControlState(slotIndex, CellularSarEngine.SAR_BACKOFF_ENABLE, reason);
        transport.sendSetSarState(slotIndex, CellularSarEngine.SET_SAR_STATE_SRC_AP, state, reason);

        if (mFccRoaming.isFccDisableDcSarEnabled() && mFccRoaming.hasTransitioned()) {
            transport.sendSetRtSarMode(slotIndex, mFccRoaming.currentRtSarMode(), reason);
        }

        transport.updateInCallRefreshTimer();
        transport.scheduleDiagnosticReadback();
    }
}
