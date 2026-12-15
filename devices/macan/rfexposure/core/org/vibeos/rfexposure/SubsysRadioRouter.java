// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import java.util.List;

/**
 * Pure-Java lifecycle and callback router for {@code ISubsysRadio} slot events,
 * isolating cellular SAR sequencing from DSDA/MSIM sub-mode forwarding so host tests
 * can prove SAR behaviour is byte-for-byte unchanged.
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
        void queryMsimSubModeState(int slotIndex, String reason);
        void emitMsimSubMode(MsimSubModeForwarder.SlotState state);
    }

    private final CellularSarEngine mEngine;
    private final FccRoamingTracker mFccRoaming;
    private final MsimSubModeForwarder mMsimForwarder;
    private final int mSlotCount;

    public SubsysRadioRouter(CellularSarEngine engine, FccRoamingTracker fccRoaming,
            MsimSubModeForwarder msimForwarder, int slotCount) {
        mEngine = engine;
        mFccRoaming = fccRoaming;
        mMsimForwarder = msimForwarder;
        mSlotCount = slotCount;
    }

    /**
     * Exact slot-connect order:
     * 1. SAR ready sequence ({@code setSarControlState(0)}, {@code setSarState(0, state)},
     *    optional {@code setRtSarMode}, in-call refresh timer, diagnostic DSI readback).
     * 2. {@code getSimCardType} if test-card probing is initialized.
     * 3. {@code getMsimSubModeState} query for DSDA forwarding (strictly after SAR).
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
        transport.queryMsimSubModeState(slotIndex, "connect");
    }

    /**
     * Exact {@code radioStateChanged} order:
     * When {@code state != SERVICE_STATE_UNAVAILABLE}, runs the full SAR ready sequence,
     * test-card query, SWTP query, and finally {@code getMsimSubModeState}.
     */
    public void onRadioStateChanged(int slotIndex, int state, RadioTransport transport) {
        if (slotIndex < 0 || slotIndex >= mSlotCount) {
            return;
        }
        if (state != SERVICE_STATE_UNAVAILABLE) {
            applySlotReadySequence(slotIndex, "radio_available", transport);
            transport.queryTestCard(slotIndex);
            transport.querySwtpStatus("radio_available");
            transport.queryMsimSubModeState(slotIndex, "radio_available");
        }
    }

    /**
     * Runs the exact stock SAR slot-ready sequence without any DSDA side effects.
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

    /** Handles {@code getMsimSubModeStateResponse}; never alters SAR state or sends SAR calls. */
    public void onMsimSubModeResponse(int slotIndex, boolean ok, int msimSubMode, int dsdaTxMode,
            long nowMs, RadioTransport transport) {
        MsimSubModeForwarder.SlotState state = mMsimForwarder.onResponse(
                slotIndex, ok, msimSubMode, dsdaTxMode, nowMs);
        if (state != null) {
            transport.emitMsimSubMode(state);
        }
    }

    /** Handles {@code radioMsimSubModeInd}; never alters SAR state or sends SAR calls. */
    public void onMsimSubModeIndication(int slotIndex, int indicationType, int msimSubMode,
            int dsdaTxMode, long nowMs, RadioTransport transport) {
        MsimSubModeForwarder.SlotState state = mMsimForwarder.onIndication(
                slotIndex, indicationType, msimSubMode, dsdaTxMode, nowMs);
        if (state != null) {
            transport.emitMsimSubMode(state);
        }
    }

    /**
     * Answers a startup or refresh request from {@code VibeOSMacanNrDualSim}:
     * immediately replays cached per-slot state and optionally re-queries connected slots.
     * Never alters SAR state or sends SAR HAL calls.
     */
    public void onMsimSubModeStateRequested(boolean refresh, RadioTransport transport) {
        List<MsimSubModeForwarder.SlotState> cached = mMsimForwarder.cachedStatesForReplay();
        for (MsimSubModeForwarder.SlotState state : cached) {
            transport.emitMsimSubMode(state);
        }
        if (refresh) {
            for (int slot = 0; slot < mSlotCount; slot++) {
                if (transport.isRadioConnected(slot)) {
                    transport.queryMsimSubModeState(slot, "client_request");
                }
            }
        }
    }
}
