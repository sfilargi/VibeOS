// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.rfexposure;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.provider.Settings;
import android.telephony.ServiceState;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import org.vibeos.rfexposure.SubsysContract.ISubsys;
import org.vibeos.rfexposure.SubsysContract.ISubsysIndication;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadio;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadioIndication;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadioResponse;
import org.vibeos.rfexposure.SubsysContract.ISubsysResponse;

/**
 * Runtime cellular SAR controller replacing stock OxygenOS {@code QtiSarService}
 * ({@code SubsystemApp}) on OnePlus 15R (CPH2771 / macan).
 *
 * <p>Talks directly to the immutable stock vendor AIDL HALs:
 * <ul>
 *   <li>{@code vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio/slot1,slot2}</li>
 *   <li>{@code vendor.oplus.hardware.subsys_interface.subsys.ISubsys/default}</li>
 * </ul>
 *
 * <p>Exact stock sequence on slot connect and {@code radioStateChanged(AVAILABLE)}:
 * <ol>
 *   <li>{@code setSarControlState(serial, 0 /* SAR_BACKOFF_ENABLE *\/)}</li>
 *   <li>{@code setSarState(serial, 0 /* SET_SAR_STATE_SRC_AP *\/, sarState)}</li>
 *   <li>Diagnostic {@code getSarDsiState} readback logged for verification.</li>
 * </ol>
 */
final class CellularSarController {
    private static final String TAG = SubsysHal.TAG;
    private static final String[] SLOTS = {"slot1", "slot2"};

    private static final String PROP_SAR_REGIONMARK = "ro.vendor.oplus.radio.sar_regionmark";
    private static final String PROP_FCC_DISABLE_DC_SAR = "persist.vibeos.sar.fcc_disable_dc_sar";
    private static final String SETTING_AUDIO_DEVICE_ROUTE = "audio_device_route";

    // Stock broadcasts
    private static final String ACTION_SIM_STATE_CHANGED =
            "android.intent.action.SIM_STATE_CHANGED";
    private static final String EXTRA_SIM_STATE = "ss";
    private static final String EXTRA_SIM_SLOT = "android.telephony.extra.SLOT_INDEX";
    private static final String ACTION_MCC_CHANGE = "oplus.intent.action.MCC_CHANGE";
    private static final String ACTION_WIFI_SAR_STATE_CHANGED =
            "oplus.sar.action.wifi.state.changed";
    private static final String EXTRA_WIFI_2G_ENABLE = "wifi.2g.enable";
    private static final String EXTRA_WIFI_5G_BAND = "wifi.5g.band";
    private static final String ACTION_BT_SAR_TX_STATUS = "oplus.bluetooth.sar.TX_STATUS";
    private static final String EXTRA_BT_SAR_TX_STATUS = "is_transmiting";

    // Stock TestCardEvent timings (oplus-subsystem-service.jar)
    private static final long TEST_CARD_INIT_DELAY_MS = 500L;
    private static final long TEST_CARD_RETRY_DELAY_MS = 3000L;
    private static final int TEST_CARD_MAX_RETRIES = 5;

    // Reconnect and safety refresh timings
    private static final long INITIAL_RECONNECT_MS = 2000L;
    private static final long MAX_RECONNECT_MS = 30000L;
    private static final long IN_CALL_REFRESH_MS = 60000L;
    private static final long READBACK_DELAY_MS = 500L;
    private static final long MEASURE_WAIT_MS = 5000L;

    // Handler messages
    private static final int MSG_INIT = 1;
    private static final int MSG_CONNECT = 2;
    private static final int MSG_RADIO_DIED = 3;
    private static final int MSG_SUBSYS_DIED = 4;
    private static final int MSG_RADIO_STATE_CHANGED = 5;
    private static final int MSG_INIT_TEST_CARD = 6;
    private static final int MSG_RETRY_TEST_CARD = 7;
    private static final int MSG_IN_CALL_REFRESH = 8;
    private static final int MSG_DIAG_READBACK = 9;

    private final Context mContext;
    private final CellularSarEngine mEngine;
    private final FccRoamingTracker mFccRoaming;
    private final MsimSubModeForwarder mMsimForwarder;
    private final SubsysRadioRouter mRadioRouter;
    private final SubsysRadioRouter.RadioTransport mRadioTransport;
    private final HandlerThread mThread;
    private final Handler mHandler;
    private final Executor mExecutor;

    // HAL handles and strong callback references (vendor holds weak references only)
    private final IBinder[] mRadio = new IBinder[SLOTS.length];
    private final IBinder[] mRadioResp = new IBinder[SLOTS.length];
    private final IBinder[] mRadioInd = new IBinder[SLOTS.length];
    private final IBinder.DeathRecipient[] mRadioDeath = new IBinder.DeathRecipient[SLOTS.length];
    private IBinder mSubsys;
    private IBinder mSubsysResp;
    private IBinder mSubsysInd;
    private IBinder.DeathRecipient mSubsysDeath;

    private long mReconnectDelayMs = INITIAL_RECONNECT_MS;
    private final int[] mTestCardRetries = new int[SLOTS.length];
    private boolean mTestCardInitialized;
    private int mLastServiceState = ServiceState.STATE_POWER_OFF;

    private AudioManager mAudioManager;
    private TelephonyManager mTelephonyManager;

    private final Object mMeasureLock = new Object();
    private final Set<Integer> mMeasureSerials = Collections.synchronizedSet(new HashSet<>());
    private volatile CountDownLatch mMeasureLatch;

    CellularSarController(Context context) {
        mContext = context.getApplicationContext();
        String region = SystemProperties.get(PROP_SAR_REGIONMARK, "CE");
        boolean fccDisableDcSar = SystemProperties.getBoolean(PROP_FCC_DISABLE_DC_SAR, false);
        mEngine = new CellularSarEngine(region, SLOTS.length);
        mFccRoaming = new FccRoamingTracker(SLOTS.length, fccDisableDcSar);
        mMsimForwarder = new MsimSubModeForwarder(SLOTS.length);
        mRadioRouter = new SubsysRadioRouter(mEngine, mFccRoaming, mMsimForwarder, SLOTS.length);
        mRadioTransport = new ControllerRadioTransport();

        mThread = new HandlerThread("VibeOSCellularSar");
        mThread.start();
        mHandler = new Handler(mThread.getLooper()) {
            @Override
            public void handleMessage(Message msg) {
                CellularSarController.this.handleMessage(msg);
            }
        };
        mExecutor = mHandler::post;
    }

    void start() {
        mHandler.sendEmptyMessage(MSG_INIT);
    }

    /**
     * Answers a startup or refresh request from {@code VibeOSMacanNrDualSim}: replays any
     * cached per-slot DSDA/MSIM sub-mode immediately and, when {@code refresh} is true,
     * queries {@code ISubsysRadio.getMsimSubModeState} on connected slots.
     */
    void requestMsimSubModeState(boolean refresh) {
        mHandler.post(() -> {
            Log.d(TAG, "msimSubMode state requested by dual-SIM app (refresh=" + refresh + ")");
            mRadioRouter.onMsimSubModeStateRequested(refresh, mRadioTransport);
        });
    }

    /**
     * Runs a diagnostic measurement (matching step 1's {@code org.vibeos.rfexposure.MEASURE}
     * broadcast) over the live HAL connections without disrupting registered callbacks.
     */
    String measure(String reason) {
        synchronized (mMeasureLock) {
            final CountDownLatch[] latchHolder = new CountDownLatch[1];
            final String[] snapshot = new String[1];
            CountDownLatch setupDone = new CountDownLatch(1);
            mHandler.post(() -> {
                try {
                    refreshAudioHeadState();
                    readAudioRouteSetting();
                    connectMissingHals();
                    snapshot[0] = mEngine.describeState() + " | " + mFccRoaming.describeState()
                            + " | " + mMsimForwarder.describeState();
                    Log.i(TAG, "measure: start (" + reason + "), " + snapshot[0]
                            + ", build " + SystemProperties.get("ro.build.version.incremental", ""));

                    int expected = 0;
                    for (IBinder b : mRadio) {
                        if (b != null) expected += 3;
                    }
                    if (mSubsys != null) expected += 1;
                    CountDownLatch latch = new CountDownLatch(expected);
                    mMeasureSerials.clear();
                    mMeasureLatch = latch;
                    latchHolder[0] = latch;

                    for (int i = 0; i < SLOTS.length; i++) {
                        IBinder b = mRadio[i];
                        if (b == null) continue;
                        askMeasure(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSarDsiState",
                                ISubsysRadio.TX_GET_SAR_DSI_STATE);
                        askMeasure(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSarRegionCode",
                                ISubsysRadio.TX_GET_SAR_REGION_CODE);
                        askMeasure(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSimCardType",
                                ISubsysRadio.TX_GET_SIM_CARD_TYPE);
                    }
                    if (mSubsys != null) {
                        askMeasure(mSubsys, ISubsys.DESCRIPTOR, "default", "getSwtpStatus",
                                ISubsys.TX_GET_SWTP_STATUS);
                    }
                } finally {
                    setupDone.countDown();
                }
            });

            try {
                setupDone.await(MEASURE_WAIT_MS, TimeUnit.MILLISECONDS);
                CountDownLatch latch = latchHolder[0];
                if (latch != null) {
                    boolean all = latch.await(MEASURE_WAIT_MS, TimeUnit.MILLISECONDS);
                    Log.i(TAG, "measure: done, " + (all ? "all answered"
                            : latch.getCount() + " unanswered after " + MEASURE_WAIT_MS + " ms"));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                mMeasureLatch = null;
                mMeasureSerials.clear();
            }
            return snapshot[0] != null ? snapshot[0] : "unavailable";
        }
    }

    private void askMeasure(IBinder b, String descriptor, String instance, String what, int code) {
        int serial = SubsysHal.nextSerial();
        mMeasureSerials.add(serial);
        boolean sent = SubsysHal.request(b, descriptor, code, serial);
        Log.i(TAG, "measure: " + instance + " " + what + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
        if (!sent) {
            if (mMeasureSerials.remove(serial)) {
                CountDownLatch l = mMeasureLatch;
                if (l != null) {
                    l.countDown();
                }
            }
        }
    }

    private void countDownMeasure(SubsysHal.Info info) {
        if (info != null && mMeasureSerials.remove(info.serial)) {
            CountDownLatch l = mMeasureLatch;
            if (l != null) {
                l.countDown();
            }
        }
    }

    private void handleMessage(Message msg) {
        switch (msg.what) {
            case MSG_INIT:
                initOnHandlerThread();
                break;
            case MSG_CONNECT:
                connectMissingHals();
                break;
            case MSG_RADIO_DIED:
                onRadioDied(msg.arg1, (IBinder) msg.obj);
                break;
            case MSG_SUBSYS_DIED:
                onSubsysDied((IBinder) msg.obj);
                break;
            case MSG_RADIO_STATE_CHANGED:
                onRadioStateChanged(msg.arg1, msg.arg2);
                break;
            case MSG_INIT_TEST_CARD:
                if (!mTestCardInitialized) {
                    mTestCardInitialized = true;
                    queryAllTestCards();
                }
                break;
            case MSG_RETRY_TEST_CARD: {
                int slot = msg.arg1;
                if (slot >= 0 && slot < SLOTS.length) {
                    mTestCardRetries[slot]++;
                    Log.d(TAG, SLOTS[slot] + ": retrying getSimCardType attempt="
                            + mTestCardRetries[slot]);
                    queryTestCardForSlot(slot);
                }
                break;
            }
            case MSG_IN_CALL_REFRESH:
                if (mEngine.isHeadNear()) {
                    int state = mEngine.computeSarState();
                    Log.i(TAG, "in-call safety refresh: setSarState=" + state);
                    dispatchSarStateAllSlots(state, "in_call_refresh");
                    mHandler.sendEmptyMessageDelayed(MSG_IN_CALL_REFRESH, IN_CALL_REFRESH_MS);
                }
                break;
            case MSG_DIAG_READBACK:
                requestDiagnosticDsiReadback();
                break;
            default:
                break;
        }
    }

    private void initOnHandlerThread() {
        mAudioManager = mContext.getSystemService(AudioManager.class);
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);

        registerSettingsObserver();
        registerAudioListeners();
        registerTelephonyListener();
        registerBroadcastReceivers();

        // Seed initial local state
        readAudioRouteSetting();
        refreshAudioHeadState();
        refreshAllSlotMccs("init");

        Log.i(TAG, "initialized: " + mEngine.describeState() + " | " + mFccRoaming.describeState());

        // Connect to HALs (non-blocking with retry) and push initial SAR state
        connectMissingHals();

        // Match stock TestCardEvent: initial SIM card type query 500 ms after init
        mHandler.sendEmptyMessageDelayed(MSG_INIT_TEST_CARD, TEST_CARD_INIT_DELAY_MS);
    }

    private void connectMissingHals() {
        boolean missing = false;
        for (int i = 0; i < SLOTS.length; i++) {
            if (mRadio[i] != null && mRadio[i].isBinderAlive()) {
                continue;
            }
            mRadio[i] = null;
            if (!connectRadioSlot(i)) {
                missing = true;
            }
        }
        if (mSubsys == null || !mSubsys.isBinderAlive()) {
            mSubsys = null;
            if (!connectSubsys()) {
                missing = true;
            }
        }

        mHandler.removeMessages(MSG_CONNECT);
        if (missing) {
            Log.d(TAG, "HAL not fully ready, retrying connect in " + mReconnectDelayMs + " ms");
            mHandler.sendEmptyMessageDelayed(MSG_CONNECT, mReconnectDelayMs);
            mReconnectDelayMs = Math.min(mReconnectDelayMs * 2, MAX_RECONNECT_MS);
        } else {
            mReconnectDelayMs = INITIAL_RECONNECT_MS;
        }
    }

    private boolean connectRadioSlot(int slotIndex) {
        String slotName = SLOTS[slotIndex];
        IBinder b = SubsysHal.checkService(ISubsysRadio.DESCRIPTOR, slotName);
        if (b == null) {
            return false;
        }
        if (!verifyHalContract(b, ISubsysRadio.DESCRIPTOR + "/" + slotName,
                ISubsysRadio.DESCRIPTOR, ISubsysRadio.VERSION, ISubsysRadio.HASH)) {
            return false;
        }

        IBinder resp = new SubsysHal.Callback(ISubsysRadioResponse.DESCRIPTOR,
                ISubsysRadioResponse.VERSION, ISubsysRadioResponse.HASH,
                (code, data) -> onRadioResponse(slotIndex, code, data));
        IBinder ind = new SubsysHal.Callback(ISubsysRadioIndication.DESCRIPTOR,
                ISubsysRadioIndication.VERSION, ISubsysRadioIndication.HASH,
                (code, data) -> onRadioIndication(slotIndex, code, data));

        if (!SubsysHal.setCallback(b, ISubsysRadio.DESCRIPTOR, ISubsysRadio.TX_SET_CALLBACK,
                resp, ind)) {
            return false;
        }

        IBinder.DeathRecipient death = () -> mHandler.obtainMessage(
                MSG_RADIO_DIED, slotIndex, 0, b).sendToTarget();
        try {
            b.linkToDeath(death, 0);
        } catch (RemoteException e) {
            Log.w(TAG, slotName + ": linkToDeath failed: " + e);
            return false;
        }

        mRadio[slotIndex] = b;
        mRadioResp[slotIndex] = resp;
        mRadioInd[slotIndex] = ind;
        mRadioDeath[slotIndex] = death;
        Log.i(TAG, slotName + ": HAL connected and callbacks registered");

        // Exact stock order: setSarControlState(0 /* ENABLE */) first, then setSarState(0, state),
        // followed by optional test-card query and finally getMsimSubModeState for DSDA forwarding.
        mRadioRouter.onSlotConnected(slotIndex, mTestCardInitialized, mRadioTransport);
        return true;
    }

    private boolean connectSubsys() {
        IBinder b = SubsysHal.checkService(ISubsys.DESCRIPTOR, "default");
        if (b == null) {
            return false;
        }
        if (!verifyHalContract(b, ISubsys.DESCRIPTOR + "/default", ISubsys.DESCRIPTOR,
                ISubsys.VERSION, ISubsys.HASH)) {
            return false;
        }

        IBinder resp = new SubsysHal.Callback(ISubsysResponse.DESCRIPTOR,
                ISubsysResponse.VERSION, ISubsysResponse.HASH,
                this::onSubsysResponse);
        IBinder ind = new SubsysHal.Callback(ISubsysIndication.DESCRIPTOR,
                ISubsysIndication.VERSION, ISubsysIndication.HASH,
                this::onSubsysIndication);

        if (!SubsysHal.setCallback(b, ISubsys.DESCRIPTOR, ISubsys.TX_SET_CALLBACK, resp, ind)) {
            return false;
        }

        IBinder.DeathRecipient death = () -> mHandler.obtainMessage(MSG_SUBSYS_DIED, b)
                .sendToTarget();
        try {
            b.linkToDeath(death, 0);
        } catch (RemoteException e) {
            Log.w(TAG, "subsys: linkToDeath failed: " + e);
            return false;
        }

        mSubsys = b;
        mSubsysResp = resp;
        mSubsysInd = ind;
        mSubsysDeath = death;
        Log.i(TAG, "subsys: HAL connected and callbacks registered");
        querySwtpStatus("connect");
        return true;
    }

    private void onRadioDied(int slotIndex, IBinder dead) {
        if (slotIndex < 0 || slotIndex >= SLOTS.length || mRadio[slotIndex] != dead) {
            return;
        }
        Log.w(TAG, SLOTS[slotIndex] + ": HAL binder died; scheduling reconnect");
        mRadio[slotIndex] = null;
        mRadioResp[slotIndex] = null;
        mRadioInd[slotIndex] = null;
        mRadioDeath[slotIndex] = null;
        mReconnectDelayMs = INITIAL_RECONNECT_MS;
        mHandler.removeMessages(MSG_CONNECT);
        mHandler.sendEmptyMessageDelayed(MSG_CONNECT, mReconnectDelayMs);
    }

    private void onSubsysDied(IBinder dead) {
        if (mSubsys != dead) {
            return;
        }
        Log.w(TAG, "subsys: HAL binder died; scheduling reconnect");
        mSubsys = null;
        mSubsysResp = null;
        mSubsysInd = null;
        mSubsysDeath = null;
        mReconnectDelayMs = INITIAL_RECONNECT_MS;
        mHandler.removeMessages(MSG_CONNECT);
        mHandler.sendEmptyMessageDelayed(MSG_CONNECT, mReconnectDelayMs);
    }

    private void onRadioStateChanged(int slotIndex, int state) {
        if (slotIndex < 0 || slotIndex >= SLOTS.length) {
            return;
        }
        Log.i(TAG, SLOTS[slotIndex] + ": radioStateChanged state=" + state
                + (state != SubsysHal.SERVICE_STATE_UNAVAILABLE ? " (AVAILABLE)" : " (UNAVAILABLE)"));
        mRadioRouter.onRadioStateChanged(slotIndex, state, mRadioTransport);
    }

    private void sendSarControlStateToSlot(int slotIndex, int controlState, String reason) {
        IBinder b = mRadio[slotIndex];
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int ctrlSerial = SubsysHal.nextSerial();
        boolean ctrlSent = SubsysHal.requestInt(b, ISubsysRadio.DESCRIPTOR,
                ISubsysRadio.TX_SET_SAR_CONTROL_STATE, ctrlSerial, controlState);
        Log.i(TAG, SLOTS[slotIndex] + ": setSarControlState(" + controlState
                + "=ENABLE) reason=" + reason
                + " serial=0x" + Integer.toHexString(ctrlSerial)
                + (ctrlSent ? " sent" : " NOT SENT"));
    }

    private void queryMsimSubModeStateForSlot(int slotIndex, String reason) {
        IBinder b = mRadio[slotIndex];
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.request(b, ISubsysRadio.DESCRIPTOR,
                ISubsysRadio.TX_GET_MSIM_SUB_MODE_STATE, serial);
        Log.d(TAG, SLOTS[slotIndex] + ": getMsimSubModeState reason=" + reason
                + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
    }

    private void emitMsimSubModeBroadcast(MsimSubModeForwarder.SlotState state) {
        Intent intent = new Intent(MsimSubModeForwarder.ACTION_MSIM_SUB_MODE_CHANGED);
        intent.setPackage(MsimSubModeForwarder.TARGET_PACKAGE_NR_DUALSIM);
        intent.putExtra(MsimSubModeForwarder.EXTRA_SLOT, state.slot);
        intent.putExtra(MsimSubModeForwarder.EXTRA_MSIM_SUB_MODE, state.msimSubMode);
        intent.putExtra(MsimSubModeForwarder.EXTRA_DSDA_TX_MODE, state.dsdaTxMode);
        intent.putExtra(MsimSubModeForwarder.EXTRA_INDICATION_TYPE, state.indicationType);
        intent.putExtra(MsimSubModeForwarder.EXTRA_SOURCE, state.source);
        intent.putExtra(MsimSubModeForwarder.EXTRA_TIMESTAMP_MS, state.timestampMs);
        try {
            mContext.sendBroadcast(intent, MsimSubModeForwarder.PERMISSION_MSIM_SUB_MODE);
            Log.i(TAG, "forwarded MsimSubMode to " + MsimSubModeForwarder.TARGET_PACKAGE_NR_DUALSIM
                    + ": " + state);
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to forward MsimSubMode broadcast: " + e);
        }
    }

    private final class ControllerRadioTransport implements SubsysRadioRouter.RadioTransport {
        @Override
        public boolean isRadioConnected(int slotIndex) {
            if (slotIndex < 0 || slotIndex >= SLOTS.length) {
                return false;
            }
            IBinder b = mRadio[slotIndex];
            return b != null && b.isBinderAlive();
        }

        @Override
        public void sendSetSarControlState(int slotIndex, int controlState, String reason) {
            sendSarControlStateToSlot(slotIndex, controlState, reason);
        }

        @Override
        public void sendSetSarState(int slotIndex, int src, int state, String reason) {
            sendSarStateToSlot(slotIndex, src, state, reason);
        }

        @Override
        public void sendSetRtSarMode(int slotIndex, int mode, String reason) {
            sendRtSarModeToSlot(slotIndex, mode, reason);
        }

        @Override
        public void updateInCallRefreshTimer() {
            CellularSarController.this.updateInCallRefreshTimer();
        }

        @Override
        public void scheduleDiagnosticReadback() {
            CellularSarController.this.scheduleDiagnosticReadback();
        }

        @Override
        public void queryTestCard(int slotIndex) {
            queryTestCardForSlot(slotIndex);
        }

        @Override
        public void querySwtpStatus(String reason) {
            CellularSarController.this.querySwtpStatus(reason);
        }

        @Override
        public void queryMsimSubModeState(int slotIndex, String reason) {
            queryMsimSubModeStateForSlot(slotIndex, reason);
        }

        @Override
        public void emitMsimSubMode(MsimSubModeForwarder.SlotState state) {
            emitMsimSubModeBroadcast(state);
        }
    }

    private void onInputsChanged(String reason) {
        int newState = mEngine.computeSarState();
        boolean changed = mEngine.recordSentState(newState);
        updateInCallRefreshTimer();
        if (!changed) {
            return;
        }
        Log.i(TAG, "state changed (" + reason + "): " + mEngine.describeState());
        dispatchSarStateAllSlots(newState, reason);
        scheduleDiagnosticReadback();
    }

    private void dispatchSarStateAllSlots(int state, String reason) {
        for (int i = 0; i < SLOTS.length; i++) {
            sendSarStateToSlot(i, state, reason);
        }
    }

    private void sendSarStateToSlot(int slotIndex, int state, String reason) {
        sendSarStateToSlot(slotIndex, CellularSarEngine.SET_SAR_STATE_SRC_AP, state, reason);
    }

    private void sendSarStateToSlot(int slotIndex, int src, int state, String reason) {
        IBinder b = mRadio[slotIndex];
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.requestTwoInts(b, ISubsysRadio.DESCRIPTOR,
                ISubsysRadio.TX_SET_SAR_STATE, serial, src, state);
        Log.i(TAG, SLOTS[slotIndex] + ": setSarState(src=" + src + ", state=" + state
                + "/0x" + Integer.toHexString(state) + ") reason=" + reason
                + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
    }

    private void sendRtSarModeAllSlots(int mode, String reason) {
        for (int i = 0; i < SLOTS.length; i++) {
            sendRtSarModeToSlot(i, mode, reason);
        }
    }

    private void sendRtSarModeToSlot(int slotIndex, int mode, String reason) {
        IBinder b = mRadio[slotIndex];
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.requestInt(b, ISubsysRadio.DESCRIPTOR,
                ISubsysRadio.TX_SET_RT_SAR_MODE, serial, mode);
        Log.i(TAG, SLOTS[slotIndex] + ": setRtSarMode(mode=" + mode + ") reason=" + reason
                + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
    }

    private void updateInCallRefreshTimer() {
        mHandler.removeMessages(MSG_IN_CALL_REFRESH);
        if (mEngine.isHeadNear()) {
            mHandler.sendEmptyMessageDelayed(MSG_IN_CALL_REFRESH, IN_CALL_REFRESH_MS);
        }
    }

    private void scheduleDiagnosticReadback() {
        mHandler.removeMessages(MSG_DIAG_READBACK);
        mHandler.sendEmptyMessageDelayed(MSG_DIAG_READBACK, READBACK_DELAY_MS);
    }

    private void requestDiagnosticDsiReadback() {
        for (int i = 0; i < SLOTS.length; i++) {
            IBinder b = mRadio[i];
            if (b == null || !b.isBinderAlive()) continue;
            int serial = SubsysHal.nextSerial();
            SubsysHal.request(b, ISubsysRadio.DESCRIPTOR, ISubsysRadio.TX_GET_SAR_DSI_STATE,
                    serial);
        }
    }

    // ---- Input providers ----

    private void registerSettingsObserver() {
        ContentResolver cr = mContext.getContentResolver();
        try {
            cr.registerContentObserver(
                    Settings.Global.getUriFor(SETTING_AUDIO_DEVICE_ROUTE),
                    false,
                    new ContentObserver(mHandler) {
                        @Override
                        public void onChange(boolean selfChange) {
                            if (readAudioRouteSetting()) {
                                onInputsChanged("audio_device_route_setting");
                            }
                        }
                    });
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to observe " + SETTING_AUDIO_DEVICE_ROUTE, e);
        }
    }

    private boolean readAudioRouteSetting() {
        try {
            int route = Settings.Global.getInt(
                    mContext.getContentResolver(), SETTING_AUDIO_DEVICE_ROUTE, 0);
            return mEngine.setSettingsAudioRoute(route);
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to read " + SETTING_AUDIO_DEVICE_ROUTE, e);
            return false;
        }
    }

    private void registerAudioListeners() {
        if (mAudioManager == null) {
            return;
        }
        try {
            mAudioManager.addOnCommunicationDeviceChangedListener(mExecutor, device -> {
                if (refreshAudioHeadState()) {
                    onInputsChanged("audio_comm_device");
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to register communication device listener", e);
        }
        try {
            mAudioManager.addOnModeChangedListener(mExecutor, mode -> {
                if (refreshAudioHeadState()) {
                    onInputsChanged("audio_mode");
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to register audio mode listener", e);
        }
        try {
            mAudioManager.registerAudioPlaybackCallback(
                    new AudioManager.AudioPlaybackCallback() {
                        @Override
                        public void onPlaybackConfigChanged(
                                List<AudioPlaybackConfiguration> configs) {
                            if (updatePlaybackEarpiece(configs)) {
                                onInputsChanged("audio_playback_route");
                            }
                        }
                    }, mHandler);
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to register audio playback callback", e);
        }
    }

    private boolean refreshAudioHeadState() {
        if (mAudioManager == null) {
            return false;
        }
        boolean changed = false;
        try {
            int mode = mAudioManager.getMode();
            boolean inCallMode = (mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION);
            AudioDeviceInfo comm = mAudioManager.getCommunicationDevice();
            boolean commEarpiece = inCallMode
                    && comm != null
                    && comm.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
            changed |= mEngine.setCommDeviceEarpiece(commEarpiece);
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to query audio communication device", e);
        }
        try {
            changed |= updatePlaybackEarpiece(mAudioManager.getActivePlaybackConfigurations());
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to query active audio playback configurations", e);
        }
        return changed;
    }

    private boolean updatePlaybackEarpiece(List<AudioPlaybackConfiguration> configs) {
        boolean earpiece = false;
        if (configs != null) {
            for (AudioPlaybackConfiguration cfg : configs) {
                if (cfg == null || !cfg.isActive()) {
                    continue;
                }
                List<AudioDeviceInfo> devices = cfg.getAudioDeviceInfos();
                for (AudioDeviceInfo dev : devices) {
                    if (dev != null && dev.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                        earpiece = true;
                        break;
                    }
                }
                if (earpiece) {
                    break;
                }
            }
        }
        return mEngine.setPlaybackEarpiece(earpiece);
    }

    private void registerTelephonyListener() {
        if (mTelephonyManager == null) {
            return;
        }
        try {
            mTelephonyManager.registerTelephonyCallback(mExecutor, new SarTelephonyCallback());
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to register TelephonyCallback", e);
        }
    }

    private final class SarTelephonyCallback extends TelephonyCallback
            implements TelephonyCallback.ServiceStateListener {
        @Override
        public void onServiceStateChanged(ServiceState serviceState) {
            if (serviceState == null) {
                return;
            }
            int currState = serviceState.getState();
            // Match stock SwtpEvent$1: re-query SWTP on transition into STATE_IN_SERVICE (0)
            if (currState == ServiceState.STATE_IN_SERVICE && mLastServiceState != currState) {
                querySwtpStatus("in_service");
            }
            mLastServiceState = currState;
            refreshAllSlotMccs("service_state");
        }
    }

    private void registerBroadcastReceivers() {
        // 1. AOSP protected broadcast sent by com.android.phone (PHONE_UID=1001).
        //    Must be RECEIVER_EXPORTED so PHONE_UID can deliver to SYSTEM_UID (1000);
        //    non-system senders are blocked by <protected-broadcast> in framework-res.
        registerGuardedReceiver(ACTION_SIM_STATE_CHANGED, null, Context.RECEIVER_EXPORTED);

        // 2. Stock MCC change broadcast (sent by com.android.phone on stock, also declared
        //    <protected-broadcast> in our manifest). Guarded by MODIFY_PHONE_STATE matching stock
        //    TeleService so unprivileged apps cannot trigger binder IPCs.
        registerGuardedReceiver(
                ACTION_MCC_CHANGE, Manifest.permission.MODIFY_PHONE_STATE, Context.RECEIVER_EXPORTED);

        if (mEngine.getProfile() != CellularSarEngine.RegionProfile.FCC) {
            // 3. Protected broadcast sent by VibeOSMacanWifiSar (also android.uid.system /
            //    SYSTEM_UID=1000). RECEIVER_NOT_EXPORTED restricts delivery to ROOT/SYSTEM UID.
            registerGuardedReceiver(
                    ACTION_WIFI_SAR_STATE_CHANGED, null, Context.RECEIVER_NOT_EXPORTED);

            // 4. Stock BT SAR TX status (sent by com.android.bluetooth / BLUETOOTH_UID=1002 on
            //    stock with OPLUS_COMPONENT_SAFE, also declared <protected-broadcast> in our
            //    manifest). Guarded by signature|privileged BLUETOOTH_PRIVILEGED matching
            //    WifiSarController so unprivileged apps cannot spoof BIT_BT.
            registerGuardedReceiver(
                    ACTION_BT_SAR_TX_STATUS,
                    Manifest.permission.BLUETOOTH_PRIVILEGED,
                    Context.RECEIVER_EXPORTED);
        }
    }

    private void registerGuardedReceiver(String expectedAction, String permission, int flags) {
        IntentFilter filter = new IntentFilter(expectedAction);
        try {
            mContext.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !expectedAction.equals(intent.getAction())) {
                        return;
                    }
                    handleBroadcast(intent);
                }
            }, filter, permission, mHandler, flags);
        } catch (RuntimeException e) {
            Log.w(TAG, "failed to register broadcast receiver for " + expectedAction, e);
        }
    }

    private void handleBroadcast(Intent intent) {
        String action = intent.getAction();
        if (ACTION_SIM_STATE_CHANGED.equals(action)) {
            String ss = intent.getStringExtra(EXTRA_SIM_STATE);
            int slot = intent.getIntExtra(EXTRA_SIM_SLOT, -1);
            Log.d(TAG, "SIM_STATE_CHANGED ss=" + ss + " slot=" + slot);
            if ("LOADED".equals(ss)) {
                mTestCardInitialized = true;
                for (int i = 0; i < mTestCardRetries.length; i++) {
                    mTestCardRetries[i] = 0;
                }
                queryAllTestCards();
                refreshAllSlotMccs("sim_loaded");
            } else if ("ABSENT".equals(ss) || "NOT_READY".equals(ss)) {
                if (slot >= 0 && slot < SLOTS.length && mEngine.clearSlotTestCard(slot)) {
                    onInputsChanged("sim_absent_" + SLOTS[slot]);
                }
            }
        } else if (ACTION_MCC_CHANGE.equals(action)) {
            refreshAllSlotMccs("mcc_change_broadcast");
        } else if (ACTION_WIFI_SAR_STATE_CHANGED.equals(action)) {
            boolean wifi2g = intent.getBooleanExtra(EXTRA_WIFI_2G_ENABLE, false);
            int band5g = intent.getIntExtra(EXTRA_WIFI_5G_BAND, 0);
            if (mEngine.setWifiBands(wifi2g, band5g > 0)) {
                onInputsChanged("wifi_band");
            }
        } else if (ACTION_BT_SAR_TX_STATUS.equals(action)) {
            boolean tx = intent.getBooleanExtra(EXTRA_BT_SAR_TX_STATUS, true);
            if (mEngine.setBluetoothTx(tx)) {
                onInputsChanged("bt_tx");
            }
        }
    }

    private void querySwtpStatus(String reason) {
        IBinder b = mSubsys;
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.request(b, ISubsys.DESCRIPTOR, ISubsys.TX_GET_SWTP_STATUS, serial);
        Log.d(TAG, "getSwtpStatus reason=" + reason + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
    }

    private void queryAllTestCards() {
        for (int i = 0; i < SLOTS.length; i++) {
            queryTestCardForSlot(i);
        }
    }

    private void queryTestCardForSlot(int slotIndex) {
        if (!isSimReady(slotIndex)) {
            if (mEngine.clearSlotTestCard(slotIndex)) {
                onInputsChanged("sim_not_ready_" + SLOTS[slotIndex]);
            }
            return;
        }
        IBinder b = mRadio[slotIndex];
        if (b == null || !b.isBinderAlive()) {
            return;
        }
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.request(b, ISubsysRadio.DESCRIPTOR,
                ISubsysRadio.TX_GET_SIM_CARD_TYPE, serial);
        Log.d(TAG, SLOTS[slotIndex] + ": getSimCardType serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
    }

    private boolean isSimReady(int slotIndex) {
        if (mTelephonyManager == null) {
            return false;
        }
        try {
            int state = mTelephonyManager.getSimState(slotIndex);
            return state == TelephonyManager.SIM_STATE_READY
                    || state == TelephonyManager.SIM_STATE_LOADED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void refreshAllSlotMccs(String reason) {
        if (mTelephonyManager == null) {
            return;
        }
        for (int slot = 0; slot < SLOTS.length; slot++) {
            String mcc = "";
            try {
                int[] subIds = SubscriptionManager.getSubId(slot);
                if (subIds != null && subIds.length > 0
                        && SubscriptionManager.isValidSubscriptionId(subIds[0])) {
                    TelephonyManager slotTm = mTelephonyManager.createForSubscriptionId(subIds[0]);
                    mcc = FccRoamingTracker.extractMccFromNumeric(slotTm.getNetworkOperator());
                } else if (slot == 0) {
                    mcc = FccRoamingTracker.extractMccFromNumeric(
                            mTelephonyManager.getNetworkOperator());
                }
            } catch (RuntimeException e) {
                Log.d(TAG, SLOTS[slot] + ": MCC lookup failed: " + e);
            }
            Integer rtSarMode = mFccRoaming.updateSlotMcc(slot, mcc);
            if (rtSarMode != null) {
                Log.i(TAG, "FccRoaming transition (" + reason + "): "
                        + mFccRoaming.describeState() + " -> setRtSarMode=" + rtSarMode);
                sendRtSarModeAllSlots(rtSarMode, reason);
            }
        }
    }

    // ---- Vendor HAL callbacks (run on Binder threads; hop to mHandler for state changes) ----

    private void onRadioResponse(int slotIndex, int code, Parcel data) {
        SubsysHal.Info info = SubsysHal.Info.read(data);
        String slot = SLOTS[slotIndex];
        if (code == ISubsysRadioResponse.TX_SET_SAR_STATE_RESPONSE) {
            if (info == null || info.error != 0) {
                Log.w(TAG, slot + ": setSarStateResponse failed (" + info + ")");
            } else {
                Log.i(TAG, slot + ": setSarStateResponse (" + info + ")");
            }
        } else if (code == ISubsysRadioResponse.TX_SET_SAR_CONTROL_STATE_RESPONSE) {
            if (info == null || info.error != 0) {
                Log.w(TAG, slot + ": setSarControlStateResponse failed (" + info + ")");
            } else {
                Log.i(TAG, slot + ": setSarControlStateResponse (" + info + ")");
            }
        } else if (code == ISubsysRadioResponse.TX_SET_RT_SAR_MODE_RESPONSE) {
            if (info == null || info.error != 0) {
                Log.w(TAG, slot + ": setRtSarModeResponse failed (" + info + ")");
            } else {
                Log.i(TAG, slot + ": setRtSarModeResponse (" + info + ")");
            }
        } else if (code == ISubsysRadioResponse.TX_GET_SAR_DSI_STATE_RESPONSE) {
            int dsi = data.readInt();
            mHandler.post(() -> {
                Log.i(TAG, "measure: " + slot + " getSarDsiState = " + dsi
                        + " (expected=" + mEngine.expectedScenarioDsi() + ", " + info + ")");
                countDownMeasure(info);
            });
        } else if (code == ISubsysRadioResponse.TX_GET_SAR_REGION_CODE_RESPONSE) {
            int regionCode = data.readInt();
            Log.i(TAG, "measure: " + slot + " getSarRegionCode = " + regionCode
                    + " (" + info + ")");
            countDownMeasure(info);
        } else if (code == ISubsysRadioResponse.TX_GET_SIM_CARD_TYPE_RESPONSE) {
            byte cardType = data.readByte();
            Log.i(TAG, "measure: " + slot + " getSimCardType = " + cardType + " (" + info + ")");
            countDownMeasure(info);
            boolean ok = (info != null && info.error == 0);
            mHandler.post(() -> handleSimCardTypeResult(slotIndex, ok, cardType));
        } else if (code == ISubsysRadioResponse.TX_GET_MSIM_SUB_MODE_STATE_RESPONSE) {
            int msimSubMode = data.readInt();
            int dsdaTxMode = data.readInt();
            boolean ok = (info != null && info.error == 0);
            long nowMs = SystemClock.elapsedRealtime();
            if (!ok) {
                Log.w(TAG, slot + ": getMsimSubModeStateResponse failed (" + info + ")");
            } else {
                Log.i(TAG, slot + ": getMsimSubModeStateResponse msimSubMode=" + msimSubMode
                        + " dsdaTxMode=" + dsdaTxMode + " (" + info + ")");
            }
            mHandler.post(() -> mRadioRouter.onMsimSubModeResponse(
                    slotIndex, ok, msimSubMode, dsdaTxMode, nowMs, mRadioTransport));
        } else {
            Log.d(TAG, slot + ": radio response code=" + code + " (" + info + ")");
        }
    }

    private void handleSimCardTypeResult(int slotIndex, boolean ok, byte cardType) {
        if (ok) {
            mTestCardRetries[slotIndex] = 0;
            if (mEngine.onSimCardType(slotIndex, cardType)) {
                onInputsChanged("test_card_" + SLOTS[slotIndex]);
            }
            return;
        }
        if (mTestCardRetries[slotIndex] < TEST_CARD_MAX_RETRIES) {
            mHandler.removeMessages(MSG_RETRY_TEST_CARD, SLOTS[slotIndex]);
            Message retry = mHandler.obtainMessage(MSG_RETRY_TEST_CARD, slotIndex, 0,
                    SLOTS[slotIndex]);
            mHandler.sendMessageDelayed(retry, TEST_CARD_RETRY_DELAY_MS);
        } else {
            if (mEngine.clearSlotTestCard(slotIndex)) {
                onInputsChanged("test_card_error_" + SLOTS[slotIndex]);
            }
        }
    }

    private void onRadioIndication(int slotIndex, int code, Parcel data) {
        if (code == ISubsysRadioIndication.TX_RADIO_STATE_CHANGED) {
            int type = data.readInt();
            int state = data.readInt();
            Log.d(TAG, SLOTS[slotIndex] + ": radioStateChanged ind type=" + type
                    + " state=" + state);
            mHandler.obtainMessage(MSG_RADIO_STATE_CHANGED, slotIndex, state).sendToTarget();
        } else if (code == ISubsysRadioIndication.TX_RADIO_MCC_CHANGE_IND) {
            int type = data.readInt();
            SubsysHal.MccInfo mccInfo = SubsysHal.MccInfo.read(data);
            Log.d(TAG, SLOTS[slotIndex] + ": radioMccChangeInd type=" + type + " " + mccInfo);
            if (mccInfo != null) {
                int mcc = mccInfo.mcc;
                mHandler.post(() -> {
                    Integer rtSarMode = mFccRoaming.updateSlotMcc(slotIndex, mcc);
                    if (rtSarMode != null) {
                        Log.i(TAG, "FccRoaming transition (radioMccChangeInd): "
                                + mFccRoaming.describeState() + " -> setRtSarMode=" + rtSarMode);
                        sendRtSarModeAllSlots(rtSarMode, "radio_mcc_ind");
                    }
                });
            }
        } else if (code == ISubsysRadioIndication.TX_RADIO_MSIM_SUB_MODE_IND) {
            int type = data.readInt();
            int msimSubMode = data.readInt();
            int dsdaTxMode = data.readInt();
            long nowMs = SystemClock.elapsedRealtime();
            Log.i(TAG, SLOTS[slotIndex] + ": radioMsimSubModeInd type=" + type
                    + " msimSubMode=" + msimSubMode + " dsdaTxMode=" + dsdaTxMode);
            mHandler.post(() -> mRadioRouter.onMsimSubModeIndication(
                    slotIndex, type, msimSubMode, dsdaTxMode, nowMs, mRadioTransport));
        } else {
            Log.v(TAG, SLOTS[slotIndex] + ": radio indication code=" + code);
        }
    }

    private void onSubsysResponse(int code, Parcel data) {
        SubsysHal.Info info = SubsysHal.Info.read(data);
        if (code == ISubsysResponse.TX_GET_SWTP_STATUS_RESPONSE) {
            byte status = data.readByte();
            Log.i(TAG, "measure: getSwtpStatus = " + status + " (" + info + ")");
            countDownMeasure(info);
            boolean ok = (info != null && info.error == 0);
            mHandler.post(() -> {
                boolean changed = ok ? mEngine.onSwtpStatus(status) : mEngine.onSwtpError();
                if (changed) {
                    onInputsChanged("swtp_response");
                }
            });
        } else {
            Log.d(TAG, "subsys response code=" + code + " (" + info + ")");
        }
    }

    private void onSubsysIndication(int code, Parcel data) {
        if (code == ISubsysIndication.TX_SWTP_STATUS_CHANGED) {
            int type = data.readInt();
            byte status = data.readByte();
            Log.i(TAG, "swtpStatusChanged type=" + type + " status=" + status);
            mHandler.post(() -> {
                if (mEngine.onSwtpStatus(status)) {
                    onInputsChanged("swtp_indication");
                }
            });
        } else {
            Log.v(TAG, "subsys indication code=" + code);
        }
    }

    private static boolean verifyHalContract(IBinder b, String name, String descriptor,
            int version, String hash) {
        int v = SubsysHal.remoteVersion(b, descriptor);
        String h = SubsysHal.remoteHash(b, descriptor);
        if (v < version || (v == version && !hash.equals(h))) {
            Log.e(TAG, name + ": contract mismatch (got version " + v + " hash " + h
                    + ", expected version >=" + version + " hash " + hash + ")");
            return false;
        }
        Log.i(TAG, name + " version " + v + " hash " + h
                + ((v == version && hash.equals(h)) ? " (as stock's client)"
                        : " (newer than stock's client V" + version + ")"));
        return true;
    }
}
