// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import java.util.Arrays;

/**
 * Pure-Java cellular SAR state machine replicating stock OxygenOS
 * {@code com.oplus.subsys.SarService} / {@code QtiSarService} and
 * {@code /my_product/etc/sar_config*.xml} on OnePlus 15R (CPH2771 / macan).
 *
 * <p>Bit layout (verified from {@code QtiSarService.<clinit>} and all four stock
 * {@code sar_config*.xml} tables):
 * <ul>
 *   <li>bit 0  ({@code 1 << 0}  = 1):       HEAD (earpiece audio route)</li>
 *   <li>bit 1  ({@code 1 << 1}  = 2):       WIFI2G (non-FCC regions only)</li>
 *   <li>bit 2  ({@code 1 << 2}  = 4):       WIFI5G (non-FCC regions only)</li>
 *   <li>bit 3  ({@code 1 << 3}  = 8):       BT (non-FCC regions only)</li>
 *   <li>bit 21 ({@code 1 << 21} = 2097152): !OTA (SWTP conduction / RF cable)</li>
 *   <li>bit 22 ({@code 1 << 22} = 4194304): TESTCARD (test SIM inserted)</li>
 * </ul>
 */
public final class CellularSarEngine {
    /** Source argument to {@code ISubsysRadio.setSarState(serial, source, state)}. */
    public static final int SET_SAR_STATE_SRC_AP = 0;

    /** Arguments to {@code ISubsysRadio.setSarControlState(serial, state)}. */
    public static final int SAR_BACKOFF_ENABLE = 0;
    public static final int SAR_BACKOFF_DISABLE = 1;

    /** Sentinel for "no state sent yet" (matches stock {@code SarService.SAR_DSI_LEVEL_NONE}). */
    public static final int SAR_STATE_UNSET = -2;

    /** Bitmask constants from {@code QtiSarService.<clinit>}. */
    public static final int BIT_HEAD = 1 << 0;      // 1
    public static final int BIT_WIFI2G = 1 << 1;    // 2
    public static final int BIT_WIFI5G = 1 << 2;    // 4
    public static final int BIT_BT = 1 << 3;        // 8
    public static final int BIT_NOT_OTA = 1 << 21;  // 2097152 (SAR_SERVICE_PCB_MODE_BIT)
    public static final int BIT_TEST_SIM = 1 << 22; // 4194304 (SAR_SERVICE_TEST_SIM_BIT)

    /** Stock {@code HeadNearEvent} audio_device_route values. */
    public static final int ROUTE_EARPIECE = 1;
    public static final int ROUTE_REMOTE_SUBMIX = 32768;

    /** Stock {@code SwtpEvent} status bytes from {@code ISubsys.getSwtpStatus}. */
    public static final byte SWTP_STATUS_RADIATION = 0;
    public static final byte SWTP_STATUS_CONDUCTION = 1;

    /** Stock {@code TestCardEvent} byte from {@code ISubsysRadio.getSimCardType}. */
    public static final byte SIM_CARD_TYPE_TEST = 1;

    /** Stock {@code sar_config*.xml} regional policy profiles on CPH2771. */
    public enum RegionProfile {
        /** {@code sar_config_FCC.xml}: HEAD, TESTCARD, OTA (8 rows). */
        FCC("FCC", true, false, true),
        /** {@code sar_config_EUEX.xml}: HEAD, WIFI2G, WIFI5G, BT, TESTCARD (32 rows). */
        EUEX("EUEX", false, true, false),
        /** {@code sar_config_IN.xml}: HEAD, WIFI2G, WIFI5G, BT, TESTCARD, OTA (64 rows). */
        IN("IN", true, true, true),
        /** {@code sar_config.xml} (CE / fallback): identical to IN (64 rows). */
        DEFAULT("CE", true, true, true);

        final String name;
        final boolean usesOta;
        final boolean usesWifiBt;
        final boolean testCardDsi16;

        RegionProfile(String name, boolean usesOta, boolean usesWifiBt, boolean testCardDsi16) {
            this.name = name;
            this.usesOta = usesOta;
            this.usesWifiBt = usesWifiBt;
            this.testCardDsi16 = testCardDsi16;
        }

        /**
         * Resolves {@code ro.vendor.oplus.radio.sar_regionmark} using stock
         * {@code SarService.<init>} + {@code onLoadPolicyConfig} rules:
         * null/empty -> CE ({@code sar_config.xml}), FCC -> {@code sar_config_FCC.xml},
         * EUEX -> {@code sar_config_EUEX.xml}, IN -> {@code sar_config_IN.xml},
         * any other region -> fallback {@code sar_config.xml}.
         */
        public static RegionProfile fromRegionMark(String regionMark) {
            if (regionMark == null) {
                return DEFAULT;
            }
            String trimmed = regionMark.trim();
            if (trimmed.isEmpty() || "CE".equals(trimmed)) {
                return DEFAULT;
            }
            if ("FCC".equals(trimmed)) {
                return FCC;
            }
            if ("EUEX".equals(trimmed)) {
                return EUEX;
            }
            if ("IN".equals(trimmed)) {
                return IN;
            }
            return DEFAULT;
        }
    }

    private final RegionProfile mProfile;
    private final String mRegionMark;
    private final boolean[] mSlotTestCard;

    // Head inputs (combined via logical OR)
    private int mSettingsAudioRoute = 0;
    private boolean mCommDeviceEarpiece = false;
    private boolean mPlaybackEarpiece = false;

    // OTA input (SwtpEvent initial value = true, i.e. radiation/antenna mode)
    private boolean mOta = true;
    private byte mSwtpStatus = SWTP_STATUS_RADIATION;

    // Non-FCC inputs (ignored when mProfile == FCC)
    private boolean mWifi2g = false;
    private boolean mWifi5g = false;
    private boolean mBtTx = false;

    // Last AP SAR state integer dispatched (SAR_STATE_UNSET until first dispatch)
    private int mLastState = SAR_STATE_UNSET;

    public CellularSarEngine(String regionMark, int slotCount) {
        if (slotCount < 1) {
            throw new IllegalArgumentException("slotCount must be >= 1");
        }
        mRegionMark = (regionMark == null || regionMark.trim().isEmpty()) ? "CE" : regionMark.trim();
        mProfile = RegionProfile.fromRegionMark(mRegionMark);
        mSlotTestCard = new boolean[slotCount];
    }

    public RegionProfile getProfile() {
        return mProfile;
    }

    public String getRegionMark() {
        return mRegionMark;
    }

    /**
     * Updates the stock {@code Settings.Global "audio_device_route"} value.
     * Matches stock {@code HeadNearEvent.deliverAudioDeviceRouteFromContentObserver}:
     * ignores {@link #ROUTE_REMOTE_SUBMIX} (32768) so casting/recording never clobbers
     * the head state.
     *
     * @return {@code true} if the effective HEAD state changed.
     */
    public boolean setSettingsAudioRoute(int route) {
        if (route == ROUTE_REMOTE_SUBMIX || route == mSettingsAudioRoute) {
            return false;
        }
        boolean before = isHeadNear();
        mSettingsAudioRoute = route;
        return before != isHeadNear();
    }

    /** Updates whether AOSP {@code AudioManager} communication device is earpiece in call/comm mode. */
    public boolean setCommDeviceEarpiece(boolean earpiece) {
        if (mCommDeviceEarpiece == earpiece) {
            return false;
        }
        boolean before = isHeadNear();
        mCommDeviceEarpiece = earpiece;
        return before != isHeadNear();
    }

    /** Updates whether an active {@code AudioPlaybackConfiguration} is routed to earpiece. */
    public boolean setPlaybackEarpiece(boolean earpiece) {
        if (mPlaybackEarpiece == earpiece) {
            return false;
        }
        boolean before = isHeadNear();
        mPlaybackEarpiece = earpiece;
        return before != isHeadNear();
    }

    /**
     * Updates SWTP status from {@code ISubsys.getSwtpStatusResponse} or
     * {@code ISubsysIndication.swtpStatusChanged}.
     * Matches stock {@code SwtpEvent$2}: {@code OTA = (status != SWTP_STATUS_CONDUCTION)}.
     */
    public boolean onSwtpStatus(byte status) {
        mSwtpStatus = status;
        boolean newOta = (status != SWTP_STATUS_CONDUCTION);
        if (mOta == newOta) {
            return false;
        }
        mOta = newOta;
        return true;
    }

    /**
     * Handles {@code getSwtpStatus} error as stock {@code SwtpEvent$2} does:
     * falls back to {@code OTA = true} (radiation / antenna mode).
     */
    public boolean onSwtpError() {
        if (mOta) {
            return false;
        }
        mOta = true;
        return true;
    }

    /**
     * Updates a slot's SIM card type from {@code ISubsysRadio.getSimCardTypeResponse}.
     * Matches stock {@code TestCardEvent}: {@code cardType == 1} marks that slot as a test SIM.
     */
    public boolean onSimCardType(int slot, byte cardType) {
        if (slot < 0 || slot >= mSlotTestCard.length) {
            return false;
        }
        boolean before = isTestCard();
        mSlotTestCard[slot] = (cardType == SIM_CARD_TYPE_TEST);
        return before != isTestCard();
    }

    /** Clears test-SIM flag for a slot (e.g., SIM absent/not ready or retries exhausted). */
    public boolean clearSlotTestCard(int slot) {
        if (slot < 0 || slot >= mSlotTestCard.length) {
            return false;
        }
        boolean before = isTestCard();
        mSlotTestCard[slot] = false;
        return before != isTestCard();
    }

    /** Updates Wi-Fi 2.4 GHz and 5 GHz active states (used only in non-FCC profiles). */
    public boolean setWifiBands(boolean wifi2g, boolean wifi5g) {
        if (mWifi2g == wifi2g && mWifi5g == wifi5g) {
            return false;
        }
        int before = computeSarState();
        mWifi2g = wifi2g;
        mWifi5g = wifi5g;
        return before != computeSarState();
    }

    /** Updates Bluetooth TX active state (used only in non-FCC profiles). */
    public boolean setBluetoothTx(boolean btTx) {
        if (mBtTx == btTx) {
            return false;
        }
        int before = computeSarState();
        mBtTx = btTx;
        return before != computeSarState();
    }

    public boolean isHeadNear() {
        return mSettingsAudioRoute == ROUTE_EARPIECE || mCommDeviceEarpiece || mPlaybackEarpiece;
    }

    public boolean isOta() {
        return mOta;
    }

    public byte getSwtpStatus() {
        return mSwtpStatus;
    }

    public boolean isTestCard() {
        for (boolean t : mSlotTestCard) {
            if (t) {
                return true;
            }
        }
        return false;
    }

    /**
     * Computes the exact integer passed to {@code ISubsysRadio.setSarState(serial, 0, state)}
     * for the active regional profile.
     */
    public int computeSarState() {
        int state = 0;
        if (isHeadNear()) {
            state |= BIT_HEAD;
        }
        if (mProfile.usesWifiBt) {
            if (mWifi2g) {
                state |= BIT_WIFI2G;
            }
            if (mWifi5g) {
                state |= BIT_WIFI5G;
            }
            if (mBtTx) {
                state |= BIT_BT;
            }
        }
        if (mProfile.usesOta && !mOta) {
            state |= BIT_NOT_OTA;
        }
        if (isTestCard()) {
            state |= BIT_TEST_SIM;
        }
        return state;
    }

    /**
     * Expected modem DSI index from stock {@code <ScenarioMap>} in {@code sar_config_<region>.xml},
     * for diagnostic comparison against {@code ISubsysRadio.getSarDsiState} readback.
     */
    public int expectedScenarioDsi() {
        if (isTestCard()) {
            return mProfile.testCardDsi16 ? 16 : 25;
        }
        boolean head = isHeadNear();
        if (mProfile == RegionProfile.FCC) {
            return head ? 5 : 4;
        }
        boolean wifiOrBt = mWifi2g || mWifi5g || mBtTx;
        if (mProfile == RegionProfile.EUEX) {
            if (wifiOrBt) {
                return head ? 13 : 9;
            }
            return head ? 5 : 1;
        }
        // IN / DEFAULT (CE)
        if (wifiOrBt) {
            return head ? 10 : 8;
        }
        return head ? 5 : 3;
    }

    public int getLastState() {
        return mLastState;
    }

    public boolean hasSentState() {
        return mLastState != SAR_STATE_UNSET;
    }

    /**
     * Records a dispatched state. Returns {@code true} if it differed from the previous
     * dispatched state.
     */
    public boolean recordSentState(int state) {
        if (mLastState == state) {
            return false;
        }
        mLastState = state;
        return true;
    }

    public String describeState() {
        int val = computeSarState();
        return "region=" + mRegionMark
                + " profile=" + mProfile.name()
                + " head=" + isHeadNear()
                + "(settingRoute=" + mSettingsAudioRoute
                + ",comm=" + mCommDeviceEarpiece
                + ",playback=" + mPlaybackEarpiece + ")"
                + " ota=" + mOta + "(swtp=" + mSwtpStatus + ")"
                + " testCard=" + isTestCard() + Arrays.toString(mSlotTestCard)
                + (mProfile.usesWifiBt
                        ? " wifi2g=" + mWifi2g + " wifi5g=" + mWifi5g + " bt=" + mBtTx : "")
                + " sarState=" + val + "(0x" + Integer.toHexString(val) + ")"
                + " lastSent=" + mLastState
                + " expectedDsi=" + expectedScenarioDsi();
    }
}
