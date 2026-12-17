// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import java.util.Arrays;

/**
 * Pure-Java state machine implementing stock OxygenOS Wi-Fi SAR v2
 * ({@code OplusWifiSarManagerV2} + {@code EventManager} + {@code SarCommand})
 * for OnePlus 15R (CPH2771 / macan).
 *
 * <p>Bit order in the 13-character {@code sys.oplus.wlan.sar_idx} prefix
 * (leftmost = index 0 = MSB bit 12, rightmost = index 12 = LSB bit 0):
 * <pre>
 *   [0]  bit 12: always '1' when active
 *   [1]  bit 11: DCSAR1
 *   [2]  bit 10: DCSAR0
 *   [3]  bit  9: ISBTTXING
 *   [4]  bit  8: ISWIFI6G
 *   [5]  bit  7: ISWIFI5G
 *   [6]  bit  6: ISWIFI2G
 *   [7]  bit  5: ISMODEM5G
 *   [8]  bit  4: ISMODEM4G
 *   [9]  bit  3: ISHEADSAR
 *   [10] bit  2: COUNTRY2
 *   [11] bit  1: COUNTRY1
 *   [12] bit  0: COUNTRY0
 * </pre>
 */
public final class WifiSarEngine {
    // TelephonyManager constants duplicated here so core stays plain Java.
    public static final int CALL_STATE_IDLE = 0;
    public static final int CALL_STATE_RINGING = 1;
    public static final int CALL_STATE_OFFHOOK = 2;

    public static final int DATA_ACTIVITY_NONE = 0;
    public static final int DATA_ACTIVITY_IN = 1;
    public static final int DATA_ACTIVITY_OUT = 2;
    public static final int DATA_ACTIVITY_INOUT = 3;
    public static final int DATA_ACTIVITY_DORMANT = 4;

    public static final int NR_STATE_NONE = 0;
    public static final int NR_STATE_RESTRICTED = 1;
    public static final int NR_STATE_NOT_RESTRICTED = 2;
    public static final int NR_STATE_CONNECTED = 3;

    private final WifiSarConfig mConfig;
    private final DcSarTracker mDcTracker;

    // CountryState
    private CountryGroup mCountryGroup = CountryGroup.INDIA; // default bits 000
    private String mCurrentRegion = "";
    private String mLastCountryCode = "";

    // HeadState
    private boolean mSettingsHeadSar;
    private boolean mAudioManagerHeadSar;

    // ModemState
    private boolean mCellOn;
    private boolean mDataOn;
    private boolean mModem5gOn;

    // WifiState
    private boolean mWifiEnabled;
    private boolean mStaConnected;
    private int mStaFreqMHz;
    private int[] mSoftApFreqsMHz = new int[0];
    private boolean mP2pConnected;
    private int mP2pFreqMHz;

    // BluetoothState
    private boolean mHasBtTxBroadcast;
    private boolean mBtTxBroadcastValue;
    private boolean mBtAdapterOn;

    // Global kill switch: Settings.Global "oplus_wifi_disable_sar" == 1
    private boolean mTestModeSarDisabled;

    public WifiSarEngine(WifiSarConfig config) {
        mConfig = config;
        mDcTracker = new DcSarTracker(config);
    }

    public DcSarTracker dcTracker() {
        return mDcTracker;
    }

    /** Updates country bits per stock {@code CountryState}. */
    public boolean setCountryCode(String countryCode) {
        String normalized = countryCode == null ? "" : countryCode.trim();
        CountryGroup mapped = mConfig.mapCountry(normalized);
        CountryGroup prevGroup = mCountryGroup;
        String prevRegion = mCurrentRegion;
        mLastCountryCode = normalized;
        if (mapped != null) {
            mCountryGroup = mapped;
            mCurrentRegion = mapped.regionName();
        } else {
            // Stock leaves the 3 country bits untouched when unlisted and clears mCurRegion.
            mCurrentRegion = "";
        }
        return prevGroup != mCountryGroup || !prevRegion.equals(mCurrentRegion);
    }

    /** Updates stock {@code Settings.Global "audio_device_route" == 1}. */
    public boolean setSettingsHeadSar(boolean active) {
        boolean prev = isHeadSar();
        mSettingsHeadSar = active;
        return prev != isHeadSar();
    }

    /** Updates AOSP {@code AudioManager} earpiece communication routing state. */
    public boolean setAudioManagerHeadSar(boolean active) {
        boolean prev = isHeadSar();
        mAudioManagerHeadSar = active;
        return prev != isHeadSar();
    }

    public boolean isHeadSar() {
        return mSettingsHeadSar || mAudioManagerHeadSar;
    }

    /** Updates voice call state per stock {@code ModemState}. */
    public boolean setCallState(int callState) {
        boolean prev = isModem4g();
        mCellOn = (callState == CALL_STATE_RINGING || callState == CALL_STATE_OFFHOOK);
        return prev != isModem4g();
    }

    /**
     * Updates cellular data activity per stock {@code ModemState}.
     *
     * <p>Stock only updates {@code mDataOn} when {@code !mCellOn}.
     */
    public boolean setDataActivity(int direction) {
        if (mCellOn) {
            return false;
        }
        boolean prev = isModem4g();
        if (direction == DATA_ACTIVITY_IN
                || direction == DATA_ACTIVITY_OUT
                || direction == DATA_ACTIVITY_INOUT) {
            mDataOn = true;
        } else if (direction == DATA_ACTIVITY_NONE || direction == DATA_ACTIVITY_DORMANT) {
            mDataOn = false;
        }
        return prev != isModem4g();
    }

    /** Updates 5G NR state per stock {@code ModemState}. */
    public boolean setNrState(int nrState) {
        boolean prev = mModem5gOn;
        mModem5gOn = (nrState == NR_STATE_CONNECTED || nrState == NR_STATE_NOT_RESTRICTED);
        return prev != mModem5gOn;
    }

    public boolean isModem4g() {
        return mCellOn || mDataOn;
    }

    public boolean isModem5g() {
        return mModem5gOn;
    }

    public boolean setWifiEnabled(boolean enabled) {
        boolean prev = mWifiEnabled;
        mWifiEnabled = enabled;
        if (!enabled) {
            mStaConnected = false;
            mStaFreqMHz = 0;
            mDcTracker.resetRadioHistory();
        }
        return prev != mWifiEnabled;
    }

    public boolean setStaState(boolean connected, int freqMHz) {
        boolean prevConn = mStaConnected;
        int prevFreq = mStaFreqMHz;
        mStaConnected = connected;
        mStaFreqMHz = connected ? freqMHz : 0;
        if (!connected) {
            mDcTracker.resetRadioHistory();
        }
        return prevConn != mStaConnected || prevFreq != mStaFreqMHz;
    }

    public boolean setSoftApFrequencies(int[] freqsMHz) {
        int[] next = freqsMHz == null ? new int[0] : Arrays.copyOf(freqsMHz, freqsMHz.length);
        if (Arrays.equals(mSoftApFreqsMHz, next)) {
            return false;
        }
        mSoftApFreqsMHz = next;
        return true;
    }

    public boolean setP2pState(boolean connected, int freqMHz) {
        boolean prevConn = mP2pConnected;
        int prevFreq = mP2pFreqMHz;
        mP2pConnected = connected;
        mP2pFreqMHz = connected ? freqMHz : 0;
        return prevConn != mP2pConnected || prevFreq != mP2pFreqMHz;
    }

    /** Updates from stock broadcast {@code oplus.bluetooth.sar.TX_STATUS}. */
    public boolean setBluetoothTxBroadcast(boolean transmitting) {
        boolean prev = isBluetoothTxing();
        mHasBtTxBroadcast = true;
        mBtTxBroadcastValue = transmitting;
        return prev != isBluetoothTxing();
    }

    /** Updates from AOSP {@code BluetoothAdapter} ON/OFF state (fallback when no BT SAR broadcast). */
    public boolean setBluetoothAdapterOn(boolean on) {
        boolean prev = isBluetoothTxing();
        mBtAdapterOn = on;
        if (!on) {
            // If Bluetooth is turned off, clear any stale TX broadcast.
            mHasBtTxBroadcast = false;
            mBtTxBroadcastValue = false;
        }
        return prev != isBluetoothTxing();
    }

    public boolean isBluetoothTxing() {
        return mHasBtTxBroadcast ? mBtTxBroadcastValue : mBtAdapterOn;
    }

    public boolean setTestModeSarDisabled(boolean disabled) {
        boolean prev = mTestModeSarDisabled;
        mTestModeSarDisabled = disabled;
        return prev != mTestModeSarDisabled;
    }

    public boolean isWifi2g() {
        if (WifiBand.is2g(mStaFreqMHz) || WifiBand.is2g(mP2pFreqMHz)) {
            return true;
        }
        for (int f : mSoftApFreqsMHz) {
            if (WifiBand.is2g(f)) {
                return true;
            }
        }
        return false;
    }

    public WifiBand getActive5gBand() {
        WifiBand b = WifiBand.classify5g(mStaFreqMHz);
        if (b != WifiBand.WIFI_5G_DISABLE) {
            return b;
        }
        for (int f : mSoftApFreqsMHz) {
            b = WifiBand.classify5g(f);
            if (b != WifiBand.WIFI_5G_DISABLE) {
                return b;
            }
        }
        return WifiBand.classify5g(mP2pFreqMHz);
    }

    public WifiBand getActive6gBand() {
        WifiBand b = WifiBand.classify6g(mStaFreqMHz);
        if (b != WifiBand.WIFI_5G_DISABLE) {
            return b;
        }
        for (int f : mSoftApFreqsMHz) {
            b = WifiBand.classify6g(f);
            if (b != WifiBand.WIFI_5G_DISABLE) {
                return b;
            }
        }
        return WifiBand.classify6g(mP2pFreqMHz);
    }

    public boolean isWifi5g() {
        return getActive5gBand() != WifiBand.WIFI_5G_DISABLE;
    }

    public boolean isWifi6g() {
        return getActive6gBand() != WifiBand.WIFI_5G_DISABLE;
    }

    public boolean isWifiSarActive() {
        return isWifi2g() || isWifi5g() || isWifi6g();
    }

    public boolean isDbsEnabled() {
        return isWifi2g() && (isWifi5g() || isWifi6g());
    }

    public int getEffectiveDcState() {
        return mDcTracker.getEffectiveDutyState(
                mWifiEnabled, mStaConnected, mP2pConnected, mCurrentRegion);
    }

    public CountryGroup getCountryGroup() {
        return mCountryGroup;
    }

    public String getCurrentRegion() {
        return mCurrentRegion;
    }

    /**
     * Computes the 13-bit SAR index string (or {@code "0"} when disabled/inactive),
     * matching {@code OplusWifiSarManagerV2.getSarIndexString}.
     */
    public String computeIndexBits() {
        if (mTestModeSarDisabled || !isWifiSarActive()) {
            return "0";
        }
        int dc = getEffectiveDcState();
        char[] bits = new char[13];
        bits[0]  = '1';                                  // bit 12: active prefix
        bits[1]  = ((dc & 2) != 0) ? '1' : '0';          // bit 11: DCSAR1
        bits[2]  = ((dc & 1) != 0) ? '1' : '0';          // bit 10: DCSAR0
        bits[3]  = isBluetoothTxing() ? '1' : '0';       // bit  9: ISBTTXING
        bits[4]  = isWifi6g() ? '1' : '0';               // bit  8: ISWIFI6G
        bits[5]  = isWifi5g() ? '1' : '0';               // bit  7: ISWIFI5G
        bits[6]  = isWifi2g() ? '1' : '0';               // bit  6: ISWIFI2G
        bits[7]  = isModem5g() ? '1' : '0';              // bit  5: ISMODEM5G
        bits[8]  = isModem4g() ? '1' : '0';              // bit  4: ISMODEM4G
        bits[9]  = isHeadSar() ? '1' : '0';              // bit  3: ISHEADSAR
        bits[10] = mCountryGroup.bit2() ? '1' : '0';     // bit  2: COUNTRY2
        bits[11] = mCountryGroup.bit1() ? '1' : '0';     // bit  1: COUNTRY1
        bits[12] = mCountryGroup.bit0() ? '1' : '0';     // bit  0: COUNTRY0
        return new String(bits);
    }

    /**
     * Formats the Qualcomm {@code sys.oplus.wlan.sar_idx} property string
     * matching {@code SarCommand.setSarIndex}:
     * {@code <bits>:<2g_0_or_1>:<5g_band>[:<6g_band>]}.
     */
    public String computePropertyValue() {
        String idx = computeIndexBits();
        int is2g = isWifi2g() ? 1 : 0;
        WifiBand b5 = getActive5gBand();
        WifiBand b6 = getActive6gBand();
        if (b6 == WifiBand.WIFI_5G_DISABLE) {
            return idx + ":" + is2g + ":" + b5.code();
        }
        return idx + ":" + is2g + ":" + b5.code() + ":" + b6.code();
    }

    public String describeState() {
        return "prop=" + computePropertyValue()
                + " cc=" + mLastCountryCode
                + " group=" + mCountryGroup.name() + "(" + mCountryGroup.bitsString() + ")"
                + " region=" + mCurrentRegion
                + " head=" + isHeadSar()
                + "(settings=" + mSettingsHeadSar + ",audio=" + mAudioManagerHeadSar + ")"
                + " modem4g=" + isModem4g() + "(cell=" + mCellOn + ",data=" + mDataOn + ")"
                + " modem5g=" + mModem5gOn
                + " wifi(en=" + mWifiEnabled + ",sta=" + mStaConnected + "@" + mStaFreqMHz
                + ",sap=" + Arrays.toString(mSoftApFreqsMHz)
                + ",p2p=" + mP2pConnected + "@" + mP2pFreqMHz + ")"
                + " bt=" + isBluetoothTxing()
                + "(bcast=" + mHasBtTxBroadcast + ":" + mBtTxBroadcastValue
                + ",on=" + mBtAdapterOn + ")"
                + " dc=" + getEffectiveDcState()
                + "(raw=" + mDcTracker.getRawDutyState()
                + ",duty=" + mDcTracker.getLastTxDuty() + "%"
                + ",statsOk=" + mDcTracker.isStatsAvailable() + ")"
                + " disabled=" + mTestModeSarDisabled;
    }
}
