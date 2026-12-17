// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.NetworkInfo;
import android.net.wifi.SoftApInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiUsabilityStatsEntry;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.SystemProperties;
import android.provider.Settings;
import android.telephony.ServiceState;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Android runtime controller for OnePlus 15R (macan) Wi-Fi SAR v2.
 *
 * <p>Collects the stock SAR v2 inputs (country, earpiece/head routing, cellular
 * voice/data/NR, Wi-Fi STA/SoftAP/P2P bands, Bluetooth TX state, Wi-Fi TX duty
 * cycle) on a dedicated handler thread, debounces updates by 2000 ms (matching
 * stock {@code SarCommand}), and writes {@code sys.oplus.wlan.sar_idx} so the
 * immutable stock {@code /odm/etc/init/hw/init.oplus.wifi.rc} trigger invokes
 * {@code /odm/bin/wifisar}.
 */
public final class WifiSarController {
    private static final String TAG = "VibeOSWifiSar";

    // Stock system property consumed by /odm/etc/init/hw/init.oplus.wifi.rc -> /odm/bin/wifisar
    static final String PROP_WIFI_SAR_IDX = "sys.oplus.wlan.sar_idx";
    // Stock SarCommand debounce and single-retry interval
    private static final long SAR_UPDATE_DELAY_MS = 2000L;
    private static final int MAX_WRITE_RETRIES = 1;

    // Stock Settings keys
    private static final String SETTING_DISABLE_SAR = "oplus_wifi_disable_sar";
    private static final String SETTING_AUDIO_DEVICE_ROUTE = "audio_device_route";
    private static final String SETTING_WIFI_DBS_ENABLE = "wifi_dbs_enable";

    // Stock broadcasts
    private static final String ACTION_BT_SAR_TX_STATUS = "oplus.bluetooth.sar.TX_STATUS";
    private static final String EXTRA_BT_SAR_TX_STATUS = "is_transmiting";
    private static final String ACTION_WIFI_SAR_STATE_CHANGED =
            "oplus.sar.action.wifi.state.changed";
    private static final String EXTRA_WIFI_2G_ENABLE = "wifi.2g.enable";
    private static final String EXTRA_WIFI_5G_BAND = "wifi.5g.band";
    private static final String ACTION_WIFI_SAR_TEST_CONFIG =
            "oplus.intent.action.WIFI_SAR_TEST_CONFIG";
    private static final String EXTRA_ENABLE_SAR_TEST = "enableSarTest";
    private static final String EXTRA_DC_SAR_STATE = "dcSarState";

    private static final int MSG_INIT = 1;
    private static final int MSG_WRITE_SAR_PROP = 2;

    private final Context mContext;
    private final WifiSarEngine mEngine;
    private final HandlerThread mThread;
    private final Handler mHandler;
    private final Executor mExecutor;

    private WifiManager mWifiManager;
    private TelephonyManager mTelephonyManager;
    private AudioManager mAudioManager;
    private BluetoothAdapter mBluetoothAdapter;

    private SarTelephonyCallback mTelephonyCallback;
    private boolean mTelephonyRegistered;
    private boolean mCountryCallbackRegistered;
    private int mWriteRetryCount;

    // Cached side-effect outputs to avoid redundant writes/broadcasts
    private int mLastDbsSetting = -1;
    private boolean mLastBroadcast2g;
    private int mLastBroadcast5g = -1;

    public WifiSarController(Context context) {
        mContext = context.getApplicationContext();
        mEngine = new WifiSarEngine(WifiSarConfig.macanDefault());
        mThread = new HandlerThread("VibeOSWifiSar");
        mThread.start();
        mHandler = new Handler(mThread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                switch (msg.what) {
                    case MSG_INIT:
                        initOnHandlerThread();
                        break;
                    case MSG_WRITE_SAR_PROP:
                        writeSarPropertyIfChanged();
                        break;
                    default:
                        break;
                }
            }
        };
        mExecutor = mHandler::post;
    }

    public void start() {
        mHandler.sendEmptyMessage(MSG_INIT);
    }

    /** Returns a snapshot of live engine state and the current system property. */
    public String dumpState() {
        AtomicReference<String> ref = new AtomicReference<>("unavailable");
        CountDownLatch latch = new CountDownLatch(1);
        mHandler.post(() -> {
            try {
                refreshWifiStaAndCountry();
                refreshAudioHeadSar();
                String actualProp = SystemProperties.get(PROP_WIFI_SAR_IDX, "<unset>");
                ref.set(mEngine.describeState()
                        + " countryCbOk=" + mCountryCallbackRegistered
                        + " actual_prop=" + actualProp);
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String summary = ref.get();
        Log.i(TAG, "DUMP: " + summary);
        return summary;
    }

    private void initOnHandlerThread() {
        mWifiManager = mContext.getSystemService(WifiManager.class);
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mAudioManager = mContext.getSystemService(AudioManager.class);
        BluetoothManager btMgr = mContext.getSystemService(BluetoothManager.class);
        mBluetoothAdapter = btMgr != null ? btMgr.getAdapter() : null;

        registerSettingsObservers();
        registerAudioListeners();
        registerBroadcastReceivers();
        registerWifiCallbacks();

        // Seed initial state from all providers
        readDisableSarSetting();
        readAudioRouteSetting();
        refreshAudioHeadSar();
        refreshBluetoothInitialState();
        refreshWifiStaAndCountry();
        updateTelephonyRegistration();
        updateSideEffects();
        schedulePropertyWrite();

        Log.i(TAG, "initialized: " + mEngine.describeState());
    }

    private void registerSettingsObservers() {
        ContentResolver cr = mContext.getContentResolver();
        try {
            cr.registerContentObserver(
                    Settings.Global.getUriFor(SETTING_DISABLE_SAR),
                    false,
                    new ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (readDisableSarSetting()) {
                                onStateChanged("disable_sar_setting");
                            }
                        }
                    });
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "failed to observe " + SETTING_DISABLE_SAR, e);
        }

        try {
            cr.registerContentObserver(
                    Settings.Global.getUriFor(SETTING_AUDIO_DEVICE_ROUTE),
                    false,
                    new ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (readAudioRouteSetting()) {
                                onStateChanged("audio_device_route_setting");
                            }
                        }
                    });
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "failed to observe " + SETTING_AUDIO_DEVICE_ROUTE, e);
        }
    }

    private boolean readDisableSarSetting() {
        boolean disabled = Settings.Global.getInt(
                mContext.getContentResolver(), SETTING_DISABLE_SAR, 0) == 1;
        return mEngine.setTestModeSarDisabled(disabled);
    }

    private boolean readAudioRouteSetting() {
        boolean earpiece = Settings.Global.getInt(
                mContext.getContentResolver(), SETTING_AUDIO_DEVICE_ROUTE, 0) == 1;
        return mEngine.setSettingsHeadSar(earpiece);
    }

    private void registerAudioListeners() {
        if (mAudioManager == null) {
            return;
        }
        try {
            mAudioManager.addOnCommunicationDeviceChangedListener(
                    mExecutor, device -> {
                        if (refreshAudioHeadSar()) {
                            onStateChanged("audio_comm_device");
                        }
                    });
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            Log.e(TAG, "failed to register communication device listener", e);
        }
        try {
            mAudioManager.addOnModeChangedListener(
                    mExecutor, mode -> {
                        if (refreshAudioHeadSar()) {
                            onStateChanged("audio_mode");
                        }
                    });
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            Log.e(TAG, "failed to register audio mode listener", e);
        }
    }

    private boolean refreshAudioHeadSar() {
        if (mAudioManager == null) {
            return false;
        }
        try {
            int mode = mAudioManager.getMode();
            boolean inCallMode = (mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION);
            AudioDeviceInfo comm = mAudioManager.getCommunicationDevice();
            boolean earpiece = inCallMode
                    && comm != null
                    && comm.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
            return mEngine.setAudioManagerHeadSar(earpiece);
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "failed to query AudioManager earpiece state", e);
            return false;
        }
    }

    private void refreshBluetoothInitialState() {
        if (mBluetoothAdapter == null) {
            return;
        }
        try {
            boolean on = mBluetoothAdapter.getState() == BluetoothAdapter.STATE_ON;
            mEngine.setBluetoothAdapterOn(on);
        } catch (SecurityException e) {
            Log.e(TAG, "failed to query BluetoothAdapter state", e);
        }
    }

    private void registerBroadcastReceivers() {
        BroadcastReceiver systemReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) {
                    return;
                }
                handleBroadcast(intent);
            }
        };

        IntentFilter systemFilter = new IntentFilter();
        systemFilter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        systemFilter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        systemFilter.addAction(WifiManager.WIFI_AP_STATE_CHANGED_ACTION);
        systemFilter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        systemFilter.addAction(TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED);
        systemFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        mContext.registerReceiver(
                systemReceiver, systemFilter, null, mHandler, Context.RECEIVER_EXPORTED);

        // Guard OEM Bluetooth SAR TX broadcasts behind signature|privileged BLUETOOTH_PRIVILEGED
        // so unprivileged apps cannot clear ISBTTXING and defeat regulatory SAR backoff.
        IntentFilter btSarFilter = new IntentFilter(ACTION_BT_SAR_TX_STATUS);
        mContext.registerReceiver(
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent != null && ACTION_BT_SAR_TX_STATUS.equals(intent.getAction())) {
                            handleBroadcast(intent);
                        }
                    }
                },
                btSarFilter,
                Manifest.permission.BLUETOOTH_PRIVILEGED,
                mHandler,
                Context.RECEIVER_EXPORTED);

        // Guard test-only DC SAR override behind DUMP and debuggable builds only.
        if (Build.IS_DEBUGGABLE) {
            IntentFilter testFilter = new IntentFilter(ACTION_WIFI_SAR_TEST_CONFIG);
            mContext.registerReceiver(
                    new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context context, Intent intent) {
                            if (intent != null
                                    && ACTION_WIFI_SAR_TEST_CONFIG.equals(intent.getAction())) {
                                handleBroadcast(intent);
                            }
                        }
                    },
                    testFilter,
                    Manifest.permission.DUMP,
                    mHandler,
                    Context.RECEIVER_EXPORTED);
        }
    }

    private void handleBroadcast(Intent intent) {
        String action = intent.getAction();
        boolean changed = false;
        if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(action)) {
            int state = intent.getIntExtra(
                    WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN);
            boolean enabled = (state == WifiManager.WIFI_STATE_ENABLED);
            changed |= mEngine.setWifiEnabled(enabled);
            changed |= refreshWifiStaAndCountry();
        } else if (WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(action)) {
            NetworkInfo ni = intent.getParcelableExtra(
                    WifiManager.EXTRA_NETWORK_INFO, NetworkInfo.class);
            boolean connected = ni != null && ni.isConnected();
            int freq = 0;
            if (connected && mWifiManager != null) {
                WifiInfo info = mWifiManager.getConnectionInfo();
                if (info != null) {
                    freq = info.getFrequency();
                }
            }
            changed |= mEngine.setStaState(connected, freq);
            changed |= refreshCountryCode();
        } else if (WifiManager.WIFI_AP_STATE_CHANGED_ACTION.equals(action)) {
            int apState = intent.getIntExtra(
                    WifiManager.EXTRA_WIFI_AP_STATE, WifiManager.WIFI_AP_STATE_DISABLED);
            if (apState != WifiManager.WIFI_AP_STATE_ENABLED) {
                changed |= mEngine.setSoftApFrequencies(new int[0]);
            }
            changed |= refreshCountryCode();
        } else if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
            NetworkInfo ni = intent.getParcelableExtra(
                    WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo.class);
            WifiP2pGroup group = intent.getParcelableExtra(
                    WifiP2pManager.EXTRA_WIFI_P2P_GROUP, WifiP2pGroup.class);
            boolean connected = ni != null && ni.isConnected();
            int freq = (connected && group != null) ? group.getFrequency() : 0;
            changed |= mEngine.setP2pState(connected, freq);
            changed |= refreshCountryCode();
        } else if (TelephonyManager.ACTION_NETWORK_COUNTRY_CHANGED.equals(action)) {
            changed |= refreshCountryCode();
        } else if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
            int btState = intent.getIntExtra(
                    BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_OFF);
            if (btState == BluetoothAdapter.STATE_ON) {
                changed |= mEngine.setBluetoothAdapterOn(true);
            } else if (btState == BluetoothAdapter.STATE_OFF) {
                changed |= mEngine.setBluetoothAdapterOn(false);
            }
        } else if (ACTION_BT_SAR_TX_STATUS.equals(action)) {
            // Stock BluetoothState defaults extra "is_transmiting" to true.
            boolean txing = intent.getBooleanExtra(EXTRA_BT_SAR_TX_STATUS, true);
            changed |= mEngine.setBluetoothTxBroadcast(txing);
        } else if (ACTION_WIFI_SAR_TEST_CONFIG.equals(action)) {
            boolean enable = intent.getIntExtra(EXTRA_ENABLE_SAR_TEST, 0) != 0;
            int dcState = intent.getIntExtra(EXTRA_DC_SAR_STATE, 0);
            mEngine.dcTracker().setTestConfig(enable, dcState);
            changed = true;
        }

        if (changed) {
            onStateChanged(action);
        }
    }

    private void registerWifiCallbacks() {
        if (mWifiManager == null) {
            Log.w(TAG, "WifiManager unavailable at init");
            return;
        }

        // SoftAP frequencies (supports single and bridged dual-band SoftAP)
        try {
            mWifiManager.registerSoftApCallback(mExecutor, new WifiManager.SoftApCallback() {
                @Override
                public void onStateChanged(int state, int failureReason) {
                    boolean changed = false;
                    if (state != WifiManager.WIFI_AP_STATE_ENABLED) {
                        changed |= mEngine.setSoftApFrequencies(new int[0]);
                    }
                    changed |= refreshCountryCode();
                    if (changed) {
                        WifiSarController.this.onStateChanged("softap_state");
                    }
                }

                @Override
                public void onInfoChanged(List<SoftApInfo> softApInfoList) {
                    int[] freqs;
                    if (softApInfoList == null || softApInfoList.isEmpty()) {
                        freqs = new int[0];
                    } else {
                        freqs = new int[softApInfoList.size()];
                        for (int i = 0; i < softApInfoList.size(); i++) {
                            SoftApInfo info = softApInfoList.get(i);
                            freqs[i] = info != null ? info.getFrequency() : 0;
                        }
                    }
                    boolean changed = mEngine.setSoftApFrequencies(freqs);
                    changed |= refreshCountryCode();
                    if (changed) {
                        WifiSarController.this.onStateChanged("softap_info");
                    }
                }
            });
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            Log.e(TAG, "failed to register SoftApCallback", e);
        }

        // Active Wi-Fi country code callback (supplemented by WifiManager.getCountryCode())
        try {
            mWifiManager.registerActiveCountryCodeChangedCallback(
                    mExecutor, new WifiManager.ActiveCountryCodeChangedCallback() {
                        @Override
                        public void onActiveCountryCodeChanged(String countryCode) {
                            if (mEngine.setCountryCode(countryCode)) {
                                onStateChanged("active_country_code");
                            }
                        }

                        @Override
                        public void onCountryCodeInactive() {
                            // Stock CountryState keeps previous country bits on inactive.
                        }
                    });
            mCountryCallbackRegistered = true;
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException e) {
            mCountryCallbackRegistered = false;
            Log.e(TAG, "failed to register ActiveCountryCodeChangedCallback", e);
        }

        // Wi-Fi TX duty-cycle stats for DC SAR v2
        try {
            mWifiManager.addOnWifiUsabilityStatsListener(
                    mExecutor, (seqNum, isSameBssidAndFreq, stats) -> {
                        if (stats == null) {
                            return;
                        }
                        DcSarTracker.RadioCounter[] counters = extractRadioCounters(stats);
                        if (mEngine.dcTracker().onRadioStatsSample(counters)) {
                            onStateChanged("dc_sar_duty");
                        }
                    });
            mEngine.dcTracker().setStatsAvailable(true);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            // BDF monotonicity proof guarantees DC=00 is strictly <= all other DC states.
            Log.e(TAG, "failed to register OnWifiUsabilityStatsListener; DC SAR pinned to DC=00",
                    e);
            mEngine.dcTracker().setStatsAvailable(false);
        }
    }

    private static DcSarTracker.RadioCounter[] extractRadioCounters(WifiUsabilityStatsEntry stats) {
        List<WifiUsabilityStatsEntry.RadioStats> radios = stats.getWifiLinkLayerRadioStats();
        if (radios != null && !radios.isEmpty()) {
            DcSarTracker.RadioCounter[] out = new DcSarTracker.RadioCounter[radios.size()];
            for (int i = 0; i < radios.size(); i++) {
                WifiUsabilityStatsEntry.RadioStats r = radios.get(i);
                out[i] = new DcSarTracker.RadioCounter(
                        r.getRadioId(),
                        r.getTotalRadioOnTimeMillis(),
                        r.getTotalRadioTxTimeMillis());
            }
            return out;
        }
        return new DcSarTracker.RadioCounter[] {
            new DcSarTracker.RadioCounter(
                    0L,
                    stats.getTotalRadioOnTimeMillis(),
                    stats.getTotalRadioTxTimeMillis())
        };
    }

    private boolean refreshWifiStaAndCountry() {
        boolean changed = false;
        if (mWifiManager != null) {
            try {
                boolean enabled = mWifiManager.isWifiEnabled();
                changed |= mEngine.setWifiEnabled(enabled);
                if (enabled) {
                    WifiInfo info = mWifiManager.getConnectionInfo();
                    if (info != null && info.getNetworkId() != -1 && info.getFrequency() > 0) {
                        changed |= mEngine.setStaState(true, info.getFrequency());
                    } else if (info == null || info.getNetworkId() == -1) {
                        changed |= mEngine.setStaState(false, 0);
                    }
                }
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "failed to refresh Wi-Fi STA info", e);
            }
        }
        changed |= refreshCountryCode();
        return changed;
    }

    private boolean refreshCountryCode() {
        String cc = null;
        if (mWifiManager != null) {
            try {
                cc = mWifiManager.getCountryCode();
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "WifiManager.getCountryCode failed", e);
            }
        }
        if ((cc == null || cc.trim().isEmpty()) && mTelephonyManager != null) {
            try {
                cc = mTelephonyManager.getNetworkCountryIso();
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "TelephonyManager.getNetworkCountryIso failed", e);
            }
        }
        if (cc != null && !cc.trim().isEmpty()) {
            return mEngine.setCountryCode(cc);
        }
        return false;
    }

    private void updateTelephonyRegistration() {
        if (mTelephonyManager == null) {
            return;
        }
        boolean shouldListen = mEngine.isWifiSarActive();
        if (shouldListen && !mTelephonyRegistered) {
            if (mTelephonyCallback == null) {
                mTelephonyCallback = new SarTelephonyCallback();
            }
            try {
                mTelephonyManager.registerTelephonyCallback(mExecutor, mTelephonyCallback);
                mTelephonyRegistered = true;
            } catch (SecurityException | IllegalStateException e) {
                Log.e(TAG, "failed to register TelephonyCallback", e);
            }
        } else if (!shouldListen && mTelephonyRegistered) {
            try {
                mTelephonyManager.unregisterTelephonyCallback(mTelephonyCallback);
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "failed to unregister TelephonyCallback", e);
            }
            mTelephonyRegistered = false;
            mEngine.setCallState(WifiSarEngine.CALL_STATE_IDLE);
            mEngine.setDataActivity(WifiSarEngine.DATA_ACTIVITY_NONE);
            mEngine.setNrState(WifiSarEngine.NR_STATE_NONE);
        }
    }

    private void onStateChanged(String reason) {
        updateTelephonyRegistration();
        updateSideEffects();
        Log.d(TAG, "state changed (" + reason + "): " + mEngine.describeState());
        schedulePropertyWrite();
    }

    private void updateSideEffects() {
        int dbs = mEngine.isDbsEnabled() ? 1 : 0;
        if (dbs != mLastDbsSetting) {
            mLastDbsSetting = dbs;
            try {
                Settings.System.putInt(
                        mContext.getContentResolver(), SETTING_WIFI_DBS_ENABLE, dbs);
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "failed to update " + SETTING_WIFI_DBS_ENABLE, e);
            }
        }

        boolean is2g = mEngine.isWifi2g();
        int band5g = mEngine.getActive5gBand().code();
        if (is2g != mLastBroadcast2g || band5g != mLastBroadcast5g) {
            mLastBroadcast2g = is2g;
            mLastBroadcast5g = band5g;
            try {
                Intent intent = new Intent(ACTION_WIFI_SAR_STATE_CHANGED);
                intent.putExtra(EXTRA_WIFI_2G_ENABLE, is2g);
                intent.putExtra(EXTRA_WIFI_5G_BAND, band5g);
                mContext.sendBroadcast(intent);
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "failed to broadcast " + ACTION_WIFI_SAR_STATE_CHANGED, e);
            }
        }
    }

    private void schedulePropertyWrite() {
        mWriteRetryCount = 0;
        mHandler.removeMessages(MSG_WRITE_SAR_PROP);
        mHandler.sendEmptyMessageDelayed(MSG_WRITE_SAR_PROP, SAR_UPDATE_DELAY_MS);
    }

    private void writeSarPropertyIfChanged() {
        String desired = mEngine.computePropertyValue();
        String current = SystemProperties.get(PROP_WIFI_SAR_IDX, "");
        if (desired.equals(current)) {
            return;
        }
        try {
            SystemProperties.set(PROP_WIFI_SAR_IDX, desired);
            mWriteRetryCount = 0;
            Log.i(TAG, "set " + PROP_WIFI_SAR_IDX + "=" + desired
                    + " (was '" + current + "') " + mEngine.describeState());
        } catch (RuntimeException e) {
            Log.e(TAG, "failed to set " + PROP_WIFI_SAR_IDX + "=" + desired, e);
            if (mWriteRetryCount < MAX_WRITE_RETRIES) {
                mWriteRetryCount++;
                mHandler.sendEmptyMessageDelayed(MSG_WRITE_SAR_PROP, SAR_UPDATE_DELAY_MS);
            }
        }
    }

    private final class SarTelephonyCallback extends TelephonyCallback
            implements TelephonyCallback.CallStateListener,
                    TelephonyCallback.DataActivityListener,
                    TelephonyCallback.ServiceStateListener {
        @Override
        public void onCallStateChanged(int state) {
            if (mEngine.setCallState(state)) {
                onStateChanged("call_state");
            }
        }

        @Override
        public void onDataActivity(int direction) {
            if (mEngine.setDataActivity(direction)) {
                onStateChanged("data_activity");
            }
        }

        @Override
        public void onServiceStateChanged(ServiceState serviceState) {
            int nrState = serviceState != null
                    ? serviceState.getNrState()
                    : WifiSarEngine.NR_STATE_NONE;
            if (mEngine.setNrState(nrState)) {
                onStateChanged("nr_state");
            }
        }
    }
}
