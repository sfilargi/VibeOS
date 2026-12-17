// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

import static org.vibeos.macan.nrdualsim.NrDualSimContract.ACTION_NR_ICON_OVERRIDE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.ACTION_REQUEST_MSIM_SUB_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.ACTION_REQUEST_NR_ICON_OVERRIDE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_AUTO_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_AUTO_NR_MODE_SUB;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_CELL_MEMORY_DISABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_CUSTOMIZED_NRICON_CONFIG;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_ICON_LTEAD_5GE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_ICON_NRAD_5GPLUS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_ICON_NRAD_5GUC;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_ICON_NRAD_5GUW;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_NOT_SUPPORT_OPT_NR_ICON;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_SMART5G_STATUS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_SMART5G_VISIBLE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_SMOOTH_DELAY_DISABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_VONR_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_VONR_SETTING_VISIBILITY;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.CC_WFC_DISABLE_SA;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.EXTRA_CLIENT_TOKEN;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.EXTRA_NR_ICON_OVERRIDE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.EXTRA_REFRESH;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.EXTRA_SLOT;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.GLOBAL_DUAL_DATA_PREFERENCE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.GLOBAL_ENABLE_TEMP_DDS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.GLOBAL_MSIM_SUB_DSDA_TX_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.GLOBAL_NR_ICON;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.PERMISSION_MSIM_SUB_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.PROP_5GE_TYPE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.PROP_SUB_SLOT_SUPPORT_SA;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.PROP_VENDOR_MSIM_DSDA_TX_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.PROP_VONR_STATUS;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.RF_EXPOSURE_PACKAGE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SLOT_COUNT;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SUB_PROP_NR_ADVANCED_CALLING;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_DATA_SERVICE_ENABLED;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_DUAL_PS_CONFIG;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_MSIM_SUB_DSDA_TX_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_SMART5G_SWITCH;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_SUB_SLOT_SUPPORT_SA;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_UI_DDS_SWITCH_FEATURE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_USER_AUTO_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_USER_NR_MODE;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.SYS_USER_NR_MODE_SUB;
import static org.vibeos.macan.nrdualsim.NrDualSimContract.TELEPHONY_PHONE_PACKAGE;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.AccessNetworkConstants;
import android.telephony.CarrierConfigManager;
import android.telephony.CellIdentity;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.ServiceState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Single-process controller for macan's 5G/NR (W1.13) and Dual-SIM (W1.14) features.
 *
 * <p>All state transitions and HAL calls run on a dedicated worker thread so binder calls
 * never block the main UI thread or system broadcasts.
 */
final class NrDualSimController {
    private static final String TAG = HalBinder.TAG;
    private static final long HAL_RETRY_DELAY_MS = 3_000L;
    // Matches stock MsimSubModeManager.EVENT_SCREEN_ON_GET_MSIM_SUB_MODE_DELAY_TIMER
    private static final long SCREEN_ON_MSIM_QUERY_DELAY_MS = 3_000L;

    interface StateListener {
        void onStateChanged();
    }

    static final class SlotSnapshot {
        final int slotId;
        final int subId;
        final String displayName;
        final boolean active;
        final boolean isDds;
        final int appliedNrHalMode;
        final boolean vonrVisible;
        final boolean vonrEnabled;
        final boolean smart5gVisible;
        final boolean smart5gEnabled;
        final Boolean endcEnabled;
        final int qtiNrIconType;
        final int nrIconOverride;

        SlotSnapshot(int slotId, int subId, String displayName, boolean active, boolean isDds,
                int appliedNrHalMode, boolean vonrVisible, boolean vonrEnabled,
                boolean smart5gVisible, boolean smart5gEnabled, Boolean endcEnabled,
                int qtiNrIconType, int nrIconOverride) {
            this.slotId = slotId;
            this.subId = subId;
            this.displayName = displayName;
            this.active = active;
            this.isDds = isDds;
            this.appliedNrHalMode = appliedNrHalMode;
            this.vonrVisible = vonrVisible;
            this.vonrEnabled = vonrEnabled;
            this.smart5gVisible = smart5gVisible;
            this.smart5gEnabled = smart5gEnabled;
            this.endcEnabled = endcEnabled;
            this.qtiNrIconType = qtiNrIconType;
            this.nrIconOverride = nrIconOverride;
        }
    }

    static final class UiSnapshot {
        final int activeSubCount;
        final int userAutoMode;
        final int userNrMode;
        final boolean smart5gVisible;
        final boolean smart5gEnabled;
        final boolean smartDdsEnabled;
        final boolean tempDdsEnabled;
        final boolean dualDataCapable;
        final boolean dualPsActive;
        final boolean ddsSwitchCapable;
        final String msimSubModeString;
        final SlotSnapshot[] slots;

        UiSnapshot(int activeSubCount, int userAutoMode, int userNrMode,
                boolean smart5gVisible, boolean smart5gEnabled,
                boolean smartDdsEnabled, boolean tempDdsEnabled,
                boolean dualDataCapable, boolean dualPsActive, boolean ddsSwitchCapable,
                String msimSubModeString, SlotSnapshot[] slots) {
            this.activeSubCount = activeSubCount;
            this.userAutoMode = userAutoMode;
            this.userNrMode = userNrMode;
            this.smart5gVisible = smart5gVisible;
            this.smart5gEnabled = smart5gEnabled;
            this.smartDdsEnabled = smartDdsEnabled;
            this.tempDdsEnabled = tempDdsEnabled;
            this.dualDataCapable = dualDataCapable;
            this.dualPsActive = dualPsActive;
            this.ddsSwitchCapable = ddsSwitchCapable;
            this.msimSubModeString = msimSubModeString;
            this.slots = slots;
        }
    }

    private final Context mContext;
    private final ContentResolver mResolver;
    private final TelephonyManager mTelephonyManager;
    private final SubscriptionManager mSubscriptionManager;
    private final CarrierConfigManager mCarrierConfigManager;
    private final PowerManager mPowerManager;

    private final HandlerThread mWorkerThread;
    private final Handler mHandler;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private final OplusRadioHal[] mOplusHals = new OplusRadioHal[SLOT_COUNT];
    private final QtiRadioHal[] mQtiHals = new QtiRadioHal[SLOT_COUNT];
    private final QtiRadioConfigHal mQtiConfigHal;

    private final NrIconPolicy.SlotEvaluator[] mIconEvaluators =
            new NrIconPolicy.SlotEvaluator[SLOT_COUNT];
    private final int[] mSubIdBySlot = new int[] {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID,
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
    };
    private final String[] mDisplayNameBySlot = new String[] {"SIM 1", "SIM 2"};
    private final ServiceState[] mServiceStateBySlot = new ServiceState[SLOT_COUNT];
    private final int[] mCallStateBySlot = new int[SLOT_COUNT];
    private final int[] mQtiNrIconTypeBySlot = new int[] {
            NrIconPolicy.QTI_ICON_UNKNOWN, NrIconPolicy.QTI_ICON_UNKNOWN
    };
    private final int[] mAppliedNrHalModeBySlot = new int[] {
            NrModePolicy.MODE_UNSET, NrModePolicy.MODE_UNSET
    };
    private final int[] mModemReportedNrModeBySlot = new int[] {
            NrModePolicy.MODE_UNSET, NrModePolicy.MODE_UNSET
    };
    private final Boolean[] mAppliedVoNrBySlot = new Boolean[SLOT_COUNT];
    private final Boolean[] mAppliedEndcBySlot = new Boolean[SLOT_COUNT];
    private final int[] mAppliedNrIconOverrideBySlot = new int[] {
            Integer.MIN_VALUE, Integer.MIN_VALUE
    };
    private final IBinder mNrIconClientToken = new Binder();
    private final boolean[] mNrModeDeferredBySlot = new boolean[SLOT_COUNT];

    private final SlotTelephonyCallback[] mSlotCallbacks = new SlotTelephonyCallback[SLOT_COUNT];
    private final TelephonyManager[] mSlotTm = new TelephonyManager[SLOT_COUNT];

    private final CopyOnWriteArrayList<StateListener> mListeners = new CopyOnWriteArrayList<>();

    private final DualSimPolicy.MsimSubModeTracker mMsimTracker =
            new DualSimPolicy.MsimSubModeTracker(SLOT_COUNT);
    private boolean mDualDataCapable;
    private boolean mDualDataActiveNow;
    private boolean mDdsSwitchCapable;
    private Boolean mAppliedDualDataPref;
    private boolean[] mAppliedTempDdsPerSlot;
    private String mLastMsimSubModeStr = "";
    private int mThermalStatus = PowerManager.THERMAL_STATUS_NONE;
    private final Smart5gPolicy.ScreenOffThroughputMonitor mScreenOffMonitor =
            new Smart5gPolicy.ScreenOffThroughputMonitor();
    private boolean mStarted;

    private final Runnable mReconcileAllTask = this::reconcileAllOnWorker;
    private final Runnable mConnectHalsTask = this::connectAndQueryHalsOnWorker;
    private final Runnable mScreenOnMsimRequestTask =
            () -> requestMsimSubModeFromRfExposure(true, "screen_on");
    private final Runnable mScreenOffThroughputTask = this::onScreenOffThroughputSample;
    private final Runnable[] mSmoothTimerTasks = new Runnable[SLOT_COUNT];

    NrDualSimController(Context context) {
        mContext = context.getApplicationContext();
        mResolver = mContext.getContentResolver();
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mSubscriptionManager = mContext.getSystemService(SubscriptionManager.class);
        mCarrierConfigManager = mContext.getSystemService(CarrierConfigManager.class);
        mPowerManager = mContext.getSystemService(PowerManager.class);

        mWorkerThread = new HandlerThread("VibeOSNrDualSim");
        mWorkerThread.start();
        mHandler = new Handler(mWorkerThread.getLooper());

        OplusRadioHal.Listener oplusListener = new OplusRadioHal.Listener() {
            @Override
            public void onNrModeResponse(int slotId, int error, int mode) {
                mHandler.post(() -> {
                    if (error == 0 && slotId >= 0 && slotId < SLOT_COUNT) {
                        mModemReportedNrModeBySlot[slotId] = mode;
                        Log.i(TAG, "slot" + slotId + " modem NR mode="
                                + NrModePolicy.modeName(mode));
                        notifyListeners();
                    }
                });
            }

            @Override
            public void onVoNrEnabledResponse(int slotId, int error, boolean enabled) {
                Log.i(TAG, "slot" + slotId + " modem VoNR err=" + error + " enabled=" + enabled);
            }

            @Override
            public void onHalDied(int slotId) {
                mHandler.post(() -> {
                    if (slotId >= 0 && slotId < SLOT_COUNT) {
                        mAppliedNrHalModeBySlot[slotId] = NrModePolicy.MODE_UNSET;
                        mAppliedVoNrBySlot[slotId] = null;
                    }
                    scheduleHalReconnect();
                });
            }
        };

        QtiRadioHal.Listener qtiListener = new QtiRadioHal.Listener() {
            @Override
            public void onNrIconTypeChanged(int slotId, int iconType) {
                mHandler.post(() -> {
                    if (slotId >= 0 && slotId < SLOT_COUNT) {
                        if (mQtiNrIconTypeBySlot[slotId] != iconType) {
                            Log.i(TAG, "slot" + slotId + " QtiRadio nrIconType=" + iconType);
                            mQtiNrIconTypeBySlot[slotId] = iconType;
                            reconcileNrIconForSlot(slotId);
                            notifyListeners();
                        }
                    }
                });
            }

            @Override
            public void onEndcStatusResponse(int slotId, int errorCode, int endcStatus) {
                Log.i(TAG, "slot" + slotId + " QtiRadio endcStatus err=" + errorCode
                        + " status=" + endcStatus);
            }

            @Override
            public void onDdsSwitchCapability(int slotId, boolean supported) {
                mHandler.post(() -> {
                    if (supported && !mDdsSwitchCapable) {
                        mDdsSwitchCapable = true;
                        reconcileDualSim();
                        notifyListeners();
                    }
                });
            }

            @Override
            public void onDdsSwitchRecommendation(int slotId, int recommendedSlotId) {
                Log.i(TAG, "QtiRadio slot" + slotId + " DDS switch recommendation="
                        + recommendedSlotId);
            }

            @Override
            public void onHalDied(int slotId) {
                mHandler.post(() -> {
                    if (slotId >= 0 && slotId < SLOT_COUNT) {
                        mAppliedEndcBySlot[slotId] = null;
                        mQtiNrIconTypeBySlot[slotId] = NrIconPolicy.QTI_ICON_UNKNOWN;
                    }
                    scheduleHalReconnect();
                });
            }
        };

        QtiRadioConfigHal.Listener qtiConfigListener = new QtiRadioConfigHal.Listener() {
            @Override
            public void onDualDataCapabilityChanged(boolean supported) {
                mHandler.post(() -> {
                    if (mDualDataCapable != supported) {
                        Log.i(TAG, "QtiRadioConfig dualDataCapable=" + supported);
                        mDualDataCapable = supported;
                        reconcileDualSim();
                        notifyListeners();
                    }
                });
            }

            @Override
            public void onDualDataRecommendation(int sub, int action) {
                mHandler.post(() -> {
                    boolean active = (action == 1);
                    Log.i(TAG, "QtiRadioConfig dualDataRec sub=" + sub + " action=" + action);
                    if (mDualDataActiveNow != active) {
                        mDualDataActiveNow = active;
                        updateMsimSubModeStatus();
                        notifyListeners();
                    }
                });
            }

            @Override
            public void onDdsSwitchCapabilityChanged(boolean supported) {
                mHandler.post(() -> {
                    if (mDdsSwitchCapable != supported) {
                        Log.i(TAG, "QtiRadioConfig ddsSwitchCapable=" + supported);
                        mDdsSwitchCapable = supported;
                        reconcileDualSim();
                        notifyListeners();
                    }
                });
            }

            @Override
            public void onDdsSwitchRecommendation(int recommendedSlotId) {
                Log.i(TAG, "QtiRadioConfig DDS switch recommendation slot=" + recommendedSlotId);
            }

            @Override
            public void onHalDied() {
                mHandler.post(() -> {
                    mAppliedDualDataPref = null;
                    mAppliedTempDdsPerSlot = null;
                    scheduleHalReconnect();
                });
            }
        };

        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            final int s = slot;
            mOplusHals[slot] = new OplusRadioHal(slot, oplusListener);
            mQtiHals[slot] = new QtiRadioHal(slot, qtiListener);
            mIconEvaluators[slot] = new NrIconPolicy.SlotEvaluator();
            mSmoothTimerTasks[slot] = () -> {
                reconcileNrIconForSlot(s);
                notifyListeners();
            };
        }
        mQtiConfigHal = new QtiRadioConfigHal(qtiConfigListener);
    }

    void start() {
        mHandler.post(() -> {
            if (mStarted) {
                return;
            }
            mStarted = true;
            Log.i(TAG, "Starting VibeOS macan 5G/NR + Dual-SIM controller");
            // Initialize transient NR icon overrides to pass-through before
            // subscriptions/ServiceState reconcile.
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                writeNrIconOverride(slot, NrIconPolicy.OVERRIDE_PASS_THROUGH);
            }
            seedDefaultSystemSettings();
            registerSystemListeners();
            refreshSubscriptions();
            connectAndQueryHalsOnWorker();
            requestMsimSubModeFromRfExposure(true, "startup");
            reconcileAllOnWorker();
        });
    }

    /** Called by {@link MsimSubModeReceiver} when {@code VibeOSRfExposure} forwards modem mode. */
    void onForwardedMsimSubMode(int slot, int msimSubMode, int dsdaTxMode, int indicationType,
            String source, long timestampMs) {
        mHandler.post(() -> {
            Log.i(TAG, "Received forwarded MsimSubMode slot=" + slot
                    + " msimSubMode=" + msimSubMode + " dsdaTxMode=" + dsdaTxMode
                    + " indType=" + indicationType + " source=" + source);
            mMsimTracker.onForwarded(slot, msimSubMode, dsdaTxMode, indicationType,
                    source, timestampMs);
            reconcileDualSim();
            notifyListeners();
        });
    }

    void addListener(StateListener listener) {
        mListeners.addIfAbsent(listener);
    }

    void removeListener(StateListener listener) {
        mListeners.remove(listener);
    }

    private void notifyListeners() {
        for (StateListener l : mListeners) {
            l.onStateChanged();
        }
    }

    private void scheduleReconcile() {
        mHandler.removeCallbacks(mReconcileAllTask);
        mHandler.postDelayed(mReconcileAllTask, 150L);
    }

    private void scheduleHalReconnect() {
        mHandler.removeCallbacks(mConnectHalsTask);
        mHandler.postDelayed(mConnectHalsTask, HAL_RETRY_DELAY_MS);
    }

    /** Seeds stock system keys if absent (does not overwrite existing user choices). */
    private void seedDefaultSystemSettings() {
        if (Settings.System.getInt(mResolver, SYS_SUB_SLOT_SUPPORT_SA, -1) == -1) {
            int prop = SystemProperties.getInt(PROP_SUB_SLOT_SUPPORT_SA, 1);
            Settings.System.putInt(mResolver, SYS_SUB_SLOT_SUPPORT_SA, prop);
        }
        if (Settings.System.getInt(mResolver, SYS_USER_AUTO_MODE, 0) == 0) {
            Settings.System.putInt(mResolver, SYS_USER_AUTO_MODE, NrModePolicy.AUTO_MODE_ON);
        }
        if (Settings.System.getInt(mResolver, SYS_UI_DDS_SWITCH_FEATURE, -1) == -1) {
            Settings.System.putInt(mResolver, SYS_UI_DDS_SWITCH_FEATURE, 0);
        }
        if (Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, -1) == -1) {
            Settings.Global.putInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0);
        }
        if (Settings.System.getInt(mResolver, SYS_DATA_SERVICE_ENABLED, -1) == -1) {
            int tempDds = Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0);
            Settings.System.putInt(mResolver, SYS_DATA_SERVICE_ENABLED, tempDds);
        }
    }

    private void registerSystemListeners() {
        if (mSubscriptionManager != null) {
            mSubscriptionManager.addOnSubscriptionsChangedListener(
                    mHandler::post,
                    new SubscriptionManager.OnSubscriptionsChangedListener() {
                        @Override
                        public void onSubscriptionsChanged() {
                            refreshSubscriptions();
                            reconcileAllOnWorker();
                        }
                    });
        }
        if (mCarrierConfigManager != null) {
            mCarrierConfigManager.registerCarrierConfigChangeListener(
                    mHandler::post,
                    (slotIndex, subId, carrierId, specificCarrierId) -> {
                        Log.i(TAG, "CarrierConfig changed slot=" + slotIndex + " sub=" + subId);
                        refreshSubscriptions();
                        reconcileAllOnWorker();
                    });
        }

        // Settings observers so external changes (adb settings put, AOSP Settings) reconcile.
        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (uri != null) {
                    String key = uri.getLastPathSegment();
                    if (SYS_DATA_SERVICE_ENABLED.equals(key)) {
                        int val = Settings.System.getInt(mResolver, SYS_DATA_SERVICE_ENABLED, 0);
                        if (Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0) != val) {
                            Settings.Global.putInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, val);
                        }
                    } else if (GLOBAL_ENABLE_TEMP_DDS.equals(key)) {
                        int val = Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0);
                        if (Settings.System.getInt(mResolver, SYS_DATA_SERVICE_ENABLED, 0) != val) {
                            Settings.System.putInt(mResolver, SYS_DATA_SERVICE_ENABLED, val);
                        }
                    }
                }
                scheduleReconcile();
            }
        };
        String[] sysKeys = {
                SYS_USER_NR_MODE, SYS_USER_NR_MODE_SUB, SYS_USER_AUTO_MODE,
                SYS_SUB_SLOT_SUPPORT_SA, SYS_SMART5G_SWITCH, SYS_UI_DDS_SWITCH_FEATURE,
                SYS_DATA_SERVICE_ENABLED, SYS_DUAL_PS_CONFIG
        };
        for (String key : sysKeys) {
            mResolver.registerContentObserver(Settings.System.getUriFor(key), false, observer);
        }
        mResolver.registerContentObserver(
                Settings.Global.getUriFor(GLOBAL_ENABLE_TEMP_DDS), false, observer);

        // Power / screen / thermal listeners for Smart 5G EN-DC management.
        IntentFilter powerFilter = new IntentFilter();
        powerFilter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        powerFilter.addAction(Intent.ACTION_SCREEN_ON);
        powerFilter.addAction(Intent.ACTION_SCREEN_OFF);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = (intent != null) ? intent.getAction() : null;
                mHandler.post(() -> {
                    if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        mHandler.removeCallbacks(mScreenOffThroughputTask);
                        mScreenOffMonitor.onScreenOn();
                        mHandler.removeCallbacks(mScreenOnMsimRequestTask);
                        if (countActiveSubs() >= 2 && areAllActiveSlotsDataInService()) {
                            mHandler.postDelayed(
                                    mScreenOnMsimRequestTask, SCREEN_ON_MSIM_QUERY_DELAY_MS);
                        }
                    } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        mHandler.removeCallbacks(mScreenOnMsimRequestTask);
                        mHandler.removeCallbacks(mScreenOffThroughputTask);
                        long delayMs = mScreenOffMonitor.onScreenOff(
                                readMobileTotalBytes(), SystemClock.elapsedRealtime());
                        mHandler.postDelayed(mScreenOffThroughputTask, delayMs);
                    }
                    reconcileSmart5g();
                    notifyListeners();
                });
            }
        }, powerFilter);

        // Answer DisplayInfoController startup/restart sync requests over transient IPC.
        mContext.registerReceiver(
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null) {
                            return;
                        }
                        int slot = intent.getIntExtra(EXTRA_SLOT, -1);
                        mHandler.post(() -> {
                            if (slot >= 0 && slot < SLOT_COUNT) {
                                int current = mAppliedNrIconOverrideBySlot[slot];
                                sendNrIconOverrideBroadcast(
                                        slot,
                                        current == Integer.MIN_VALUE
                                                ? NrIconPolicy.OVERRIDE_PASS_THROUGH
                                                : current);
                            } else {
                                for (int s = 0; s < SLOT_COUNT; s++) {
                                    int current = mAppliedNrIconOverrideBySlot[s];
                                    sendNrIconOverrideBroadcast(
                                            s,
                                            current == Integer.MIN_VALUE
                                                    ? NrIconPolicy.OVERRIDE_PASS_THROUGH
                                                    : current);
                                }
                            }
                        });
                    }
                },
                new IntentFilter(ACTION_REQUEST_NR_ICON_OVERRIDE),
                Manifest.permission.MODIFY_PHONE_STATE,
                mHandler,
                Context.RECEIVER_EXPORTED);

        if (mPowerManager != null) {
            mThermalStatus = mPowerManager.getCurrentThermalStatus();
            mPowerManager.addThermalStatusListener(mHandler::post, status -> {
                if (mThermalStatus != status) {
                    Log.i(TAG, "Thermal status changed: " + mThermalStatus + " -> " + status);
                    mThermalStatus = status;
                    reconcileSmart5g();
                    notifyListeners();
                }
            });
        }
    }

    private void connectAndQueryHalsOnWorker() {
        boolean allUp = true;
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            if (mOplusHals[slot].ensureConnected()) {
                mOplusHals[slot].getNrMode();
                mOplusHals[slot].getVoNrEnabled();
            } else {
                allUp = false;
            }
            if (mQtiHals[slot].ensureConnected()) {
                mQtiHals[slot].queryNrIconType();
                mQtiHals[slot].queryEndcStatus();
            } else {
                allUp = false;
            }
        }
        if (mQtiConfigHal.ensureConnected()) {
            mQtiConfigHal.getDualDataCapability();
            mQtiConfigHal.getDdsSwitchCapability();
        } else {
            allUp = false;
        }
        if (!allUp) {
            scheduleHalReconnect();
        }
        reconcileAllOnWorker();
    }

    private void refreshSubscriptions() {
        int[] newSubIds = new int[] {
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID
        };
        String[] newNames = new String[] {"SIM 1", "SIM 2"};

        if (mSubscriptionManager != null) {
            List<SubscriptionInfo> list = mSubscriptionManager.getActiveSubscriptionInfoList();
            if (list != null) {
                for (SubscriptionInfo info : list) {
                    int slot = info.getSimSlotIndex();
                    if (slot >= 0 && slot < SLOT_COUNT) {
                        newSubIds[slot] = info.getSubscriptionId();
                        CharSequence name = info.getDisplayName();
                        if (name != null && name.length() > 0) {
                            newNames[slot] = name.toString();
                        }
                    }
                }
            }
        }

        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            mDisplayNameBySlot[slot] = newNames[slot];
            if (mSubIdBySlot[slot] != newSubIds[slot]) {
                unregisterSlotCallback(slot);
                mSubIdBySlot[slot] = newSubIds[slot];
                mServiceStateBySlot[slot] = null;
                mCallStateBySlot[slot] = TelephonyManager.CALL_STATE_IDLE;
                mAppliedNrHalModeBySlot[slot] = NrModePolicy.MODE_UNSET;
                mAppliedVoNrBySlot[slot] = null;
                mAppliedEndcBySlot[slot] = null;
                mIconEvaluators[slot].reset();
                if (SubscriptionManager.isValidSubscriptionId(newSubIds[slot])) {
                    registerSlotCallback(slot, newSubIds[slot]);
                } else {
                    writeNrIconOverride(slot, NrIconPolicy.OVERRIDE_PASS_THROUGH);
                }
            }
        }
    }

    private void registerSlotCallback(int slot, int subId) {
        if (mTelephonyManager == null) {
            return;
        }
        TelephonyManager tm = mTelephonyManager.createForSubscriptionId(subId);
        SlotTelephonyCallback cb = new SlotTelephonyCallback(slot);
        try {
            tm.registerTelephonyCallback(mHandler::post, cb);
            mSlotTm[slot] = tm;
            mSlotCallbacks[slot] = cb;
            mServiceStateBySlot[slot] = tm.getServiceState();
            mCallStateBySlot[slot] = tm.getCallStateForSubscription();
        } catch (RuntimeException e) {
            Log.w(TAG, "registerTelephonyCallback slot=" + slot + " sub=" + subId + ": " + e);
        }
    }

    private void unregisterSlotCallback(int slot) {
        if (mSlotTm[slot] != null && mSlotCallbacks[slot] != null) {
            try {
                mSlotTm[slot].unregisterTelephonyCallback(mSlotCallbacks[slot]);
            } catch (RuntimeException ignored) {
            }
        }
        mSlotTm[slot] = null;
        mSlotCallbacks[slot] = null;
    }

    private final class SlotTelephonyCallback extends TelephonyCallback
            implements TelephonyCallback.ServiceStateListener,
            TelephonyCallback.CallStateListener,
            TelephonyCallback.ActiveDataSubscriptionIdListener {
        private final int mSlot;

        SlotTelephonyCallback(int slot) {
            mSlot = slot;
        }

        @Override
        public void onServiceStateChanged(ServiceState state) {
            mServiceStateBySlot[mSlot] = state;
            reconcileNrModeForSlot(mSlot);
            reconcileNrIconForSlot(mSlot);
            reconcileDualSim();
            notifyListeners();
        }

        @Override
        public void onCallStateChanged(int state) {
            mCallStateBySlot[mSlot] = state;
            reconcileNrModeAllSlots();
            reconcileSmart5g();
            notifyListeners();
        }

        @Override
        public void onActiveDataSubscriptionIdChanged(int subId) {
            reconcileNrModeAllSlots();
            reconcileDualSim();
            notifyListeners();
        }
    }

    private void reconcileAllOnWorker() {
        reconcileNrModeAllSlots();
        reconcileVoNrAllSlots();
        reconcileSmart5g();
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            reconcileNrIconForSlot(slot);
        }
        reconcileDualSim();
        notifyListeners();
    }

    // -------------------------------------------------------------------------
    // W1.13.1 — SA-NSA Mode Control
    // -------------------------------------------------------------------------
    private void reconcileNrModeAllSlots() {
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            reconcileNrModeForSlot(slot);
        }
    }

    private void reconcileNrModeForSlot(int slot) {
        int subId = mSubIdBySlot[slot];
        if (!SubscriptionManager.isValidSubscriptionId(subId)) {
            return;
        }
        int ddsSlot = getDdsSlot();
        boolean isDds = (slot == ddsSlot) || (ddsSlot < 0 && slot == 0);
        int userAuto = Settings.System.getInt(mResolver, SYS_USER_AUTO_MODE,
                NrModePolicy.AUTO_MODE_ON);
        int userNrMode = Settings.System.getInt(mResolver, SYS_USER_NR_MODE,
                NrModePolicy.MODE_UNSET);
        int userNrModeSub = Settings.System.getInt(mResolver, SYS_USER_NR_MODE_SUB,
                NrModePolicy.MODE_UNSET);
        boolean subSupportSa = Settings.System.getInt(mResolver, SYS_SUB_SLOT_SUPPORT_SA,
                SystemProperties.getInt(PROP_SUB_SLOT_SUPPORT_SA, 1)) != 0;

        PersistableBundle cc = getCarrierConfig(subId);
        int ccAutoMode = (cc != null) ? cc.getInt(CC_AUTO_NR_MODE, NrModePolicy.MODE_UNSET)
                : NrModePolicy.MODE_UNSET;
        int ccAutoModeSub = (cc != null) ? cc.getInt(CC_AUTO_NR_MODE_SUB, NrModePolicy.MODE_UNSET)
                : NrModePolicy.MODE_UNSET;
        boolean wfcDisableSa = (cc != null) && (cc.getInt(CC_WFC_DISABLE_SA, 0) == 1);
        boolean imsOverWifi = isImsOverWifi(slot);
        boolean anyCall = isAnySlotInCall();

        NrModePolicy.Decision d = NrModePolicy.resolve(new NrModePolicy.SlotInput(
                isDds, userAuto, userNrMode, userNrModeSub, subSupportSa,
                ccAutoMode, ccAutoModeSub, wfcDisableSa, imsOverWifi, anyCall));

        if (d.deferredForCall) {
            if (mAppliedNrHalModeBySlot[slot] != d.halMode) {
                mNrModeDeferredBySlot[slot] = true;
                Log.i(TAG, "slot" + slot + " deferring NR mode " + NrModePolicy.modeName(d.halMode)
                        + " during active call");
            }
            return;
        }

        if (mAppliedNrHalModeBySlot[slot] != d.halMode || mNrModeDeferredBySlot[slot]) {
            if (mOplusHals[slot].setNrMode(d.halMode)) {
                mAppliedNrHalModeBySlot[slot] = d.halMode;
                mNrModeDeferredBySlot[slot] = false;
            }
        }
    }

    // -------------------------------------------------------------------------
    // W1.13.2 — VoNR Switch
    // -------------------------------------------------------------------------
    private void reconcileVoNrAllSlots() {
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            reconcileVoNrForSlot(slot);
        }
    }

    private void reconcileVoNrForSlot(int slot) {
        int subId = mSubIdBySlot[slot];
        if (!SubscriptionManager.isValidSubscriptionId(subId)) {
            return;
        }
        VoNrPolicy.Decision d = evaluateVoNr(subId);
        String key = NrDualSimContract.vonrSettingKeyForSub(subId);
        if (Settings.Global.getInt(mResolver, key, VoNrPolicy.SETTING_UNSET) != d.settingState) {
            Settings.Global.putInt(mResolver, key, d.settingState);
        }
        if (mAppliedVoNrBySlot[slot] == null || mAppliedVoNrBySlot[slot] != d.enabled) {
            applyVoNr(slot, subId, d.enabled, false);
        }
    }

    private VoNrPolicy.Decision evaluateVoNr(int subId) {
        PersistableBundle cc = getCarrierConfig(subId);
        boolean visible = (cc == null) || cc.getBoolean(CC_VONR_SETTING_VISIBILITY, true);
        Boolean ccEnabled = (cc != null && cc.containsKey(CC_VONR_ENABLED))
                ? cc.getBoolean(CC_VONR_ENABLED) : null;
        boolean propVonr = SystemProperties.getInt(PROP_VONR_STATUS, 1) == 1;
        int persisted = Settings.Global.getInt(mResolver,
                NrDualSimContract.vonrSettingKeyForSub(subId), VoNrPolicy.SETTING_UNSET);
        int aospProp = readAospVoNrSubProp(subId);
        return VoNrPolicy.resolve(visible, ccEnabled, propVonr, persisted, aospProp);
    }

    private void applyVoNr(int slot, int subId, boolean enabled, boolean isUserAction) {
        if (isUserAction) {
            Settings.Global.putInt(mResolver, NrDualSimContract.vonrSettingKeyForSub(subId),
                    VoNrPolicy.forUserToggle(enabled));
            Settings.System.putInt(mResolver, NrDualSimContract.vonrChangeKeyForSlot(slot),
                    enabled ? 1 : 0);
            Settings.System.putLong(mResolver, NrDualSimContract.vonrTimestampKeyForSub(subId),
                    System.currentTimeMillis());
        }
        try {
            SubscriptionManager.setSubscriptionProperty(subId, SUB_PROP_NR_ADVANCED_CALLING,
                    enabled ? "1" : "0");
        } catch (RuntimeException e) {
            Log.w(TAG, "setSubscriptionProperty VoNR sub=" + subId + ": " + e);
        }
        if (mTelephonyManager != null) {
            try {
                int res = mTelephonyManager.createForSubscriptionId(subId).setVoNrEnabled(enabled);
                Log.i(TAG, "slot" + slot + " sub=" + subId + " TelephonyManager.setVoNrEnabled("
                        + enabled + ") -> " + res);
            } catch (RuntimeException e) {
                Log.w(TAG, "TelephonyManager.setVoNrEnabled sub=" + subId + ": " + e);
            }
        }
        boolean halOk = mOplusHals[slot].setVoNrEnabled(enabled);
        if (halOk) {
            mAppliedVoNrBySlot[slot] = enabled;
        }
    }

    private int readAospVoNrSubProp(int subId) {
        try {
            return SubscriptionManager.getIntegerSubscriptionProperty(
                    subId, SUB_PROP_NR_ADVANCED_CALLING, -1, mContext);
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    // -------------------------------------------------------------------------
    // W1.13.3 — Smart 5G
    // -------------------------------------------------------------------------
    private void reconcileSmart5g() {
        boolean inCall = isAnySlotInCall();
        boolean batterySaver = (mPowerManager != null) && mPowerManager.isPowerSaveMode();
        boolean screenOn = (mPowerManager == null) || mPowerManager.isInteractive();

        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            int subId = mSubIdBySlot[slot];
            if (!SubscriptionManager.isValidSubscriptionId(subId)) {
                continue;
            }
            boolean smart5gOn = isSmart5gEnabledForSub(subId);
            boolean enableEndc = Smart5gPolicy.shouldEnableEndc(new Smart5gPolicy.EndcInput(
                    smart5gOn, inCall, batterySaver, mThermalStatus,
                    screenOn, mScreenOffMonitor.effectiveBytesPerSec()));
            if (mAppliedEndcBySlot[slot] == null || mAppliedEndcBySlot[slot] != enableEndc) {
                if (mQtiHals[slot].enableEndc(enableEndc)) {
                    mAppliedEndcBySlot[slot] = enableEndc;
                }
            }
        }
    }

    private boolean isSmart5gVisibleForSub(int subId) {
        PersistableBundle cc = getCarrierConfig(subId);
        int vis = (cc != null) ? cc.getInt(CC_SMART5G_VISIBLE, 1) : 1;
        return Smart5gPolicy.isVisible(vis);
    }

    private boolean isSmart5gEnabledForSub(int subId) {
        PersistableBundle cc = getCarrierConfig(subId);
        int ccStatus = (cc != null) ? cc.getInt(CC_SMART5G_STATUS, 1) : 1;
        int persisted = Settings.System.getInt(mResolver,
                NrDualSimContract.smart5gKeyForSub(subId), Smart5gPolicy.SWITCH_UNSET);
        if (persisted == Smart5gPolicy.SWITCH_UNSET) {
            persisted = Settings.System.getInt(mResolver, SYS_SMART5G_SWITCH,
                    Smart5gPolicy.SWITCH_UNSET);
        }
        return Smart5gPolicy.resolveEnabled(persisted, ccStatus);
    }

    private void onScreenOffThroughputSample() {
        if (mPowerManager == null || mPowerManager.isInteractive()) {
            mScreenOffMonitor.onScreenOn();
            return;
        }
        long nextDelayMs = mScreenOffMonitor.onSampleWindowElapsed(
                readMobileTotalBytes(), SystemClock.elapsedRealtime());
        reconcileSmart5g();
        notifyListeners();
        if (nextDelayMs > 0L) {
            mHandler.removeCallbacks(mScreenOffThroughputTask);
            mHandler.postDelayed(mScreenOffThroughputTask, nextDelayMs);
        }
    }

    private static long readMobileTotalBytes() {
        long rx = TrafficStats.getMobileRxBytes();
        long tx = TrafficStats.getMobileTxBytes();
        if (rx < 0L || tx < 0L) {
            return -1L;
        }
        return rx + tx;
    }

    // -------------------------------------------------------------------------
    // W1.13.4 — NR Icon Rules
    // -------------------------------------------------------------------------
    private void reconcileNrIconForSlot(int slot) {
        mHandler.removeCallbacks(mSmoothTimerTasks[slot]);
        int subId = mSubIdBySlot[slot];
        ServiceState ss = mServiceStateBySlot[slot];
        if (!SubscriptionManager.isValidSubscriptionId(subId) || ss == null) {
            writeNrIconOverride(slot, NrIconPolicy.OVERRIDE_PASS_THROUGH);
            return;
        }

        NetworkRegistrationInfo nri = ss.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN);
        int dataRat = (nri != null) ? nri.getAccessNetworkTechnology() : ss.getDataNetworkType();
        int nrState = (nri != null) ? nri.getNrState() : ss.getNrState();
        boolean isMmwave = (ss.getNrFrequencyRange() == ServiceState.FREQUENCY_RANGE_MMWAVE);
        boolean isLteCa = ss.isUsingCarrierAggregation();
        CellIdentity cid = (nri != null) ? nri.getCellIdentity() : null;
        String cellKey = (cid != null) ? cid.toString() : null;

        PersistableBundle cc = getCarrierConfig(subId);
        NrIconPolicy.CarrierIconConfig cfg = new NrIconPolicy.CarrierIconConfig(
                cc != null ? cc.getInt(CC_CUSTOMIZED_NRICON_CONFIG, NrIconPolicy.CONFIG_DEFAULT)
                        : NrIconPolicy.CONFIG_DEFAULT,
                cc != null && cc.getBoolean(CC_NOT_SUPPORT_OPT_NR_ICON, false),
                cc != null && cc.getBoolean(CC_SMOOTH_DELAY_DISABLED, false),
                cc != null && cc.getBoolean(CC_CELL_MEMORY_DISABLED, false),
                cc != null && cc.getInt(CC_ICON_NRAD_5GUC, 0) != 0,
                cc != null && cc.getInt(CC_ICON_NRAD_5GUW, 0) != 0,
                cc != null && cc.getInt(CC_ICON_NRAD_5GPLUS, 0) != 0,
                cc != null && cc.getInt(CC_ICON_LTEAD_5GE, 0) != 0,
                SystemProperties.getInt(PROP_5GE_TYPE, 2));

        NrIconPolicy.EvalResult res = mIconEvaluators[slot].evaluate(
                new NrIconPolicy.RadioInput(
                        dataRat, nrState, isMmwave, isLteCa,
                        mQtiNrIconTypeBySlot[slot], cellKey, SystemClock.elapsedRealtime()),
                cfg);

        writeNrIconOverride(slot, res.displayOverride);

        int ddsSlot = getDdsSlot();
        if (slot == ddsSlot || (ddsSlot < 0 && slot == 0)) {
            if (Settings.Global.getInt(mResolver, GLOBAL_NR_ICON, -1) != res.stockNrIconValue) {
                Settings.Global.putInt(mResolver, GLOBAL_NR_ICON, res.stockNrIconValue);
            }
        }
        if (res.recheckAfterMs > 0L) {
            mHandler.postDelayed(mSmoothTimerTasks[slot], res.recheckAfterMs + 50L);
        }
    }

    private void writeNrIconOverride(int slot, int overrideValue) {
        if (mAppliedNrIconOverrideBySlot[slot] != overrideValue) {
            mAppliedNrIconOverrideBySlot[slot] = overrideValue;
            sendNrIconOverrideBroadcast(slot, overrideValue);
        }
    }

    private void sendNrIconOverrideBroadcast(int slot, int overrideValue) {
        Intent intent = new Intent(ACTION_NR_ICON_OVERRIDE);
        intent.setPackage(TELEPHONY_PHONE_PACKAGE);
        intent.addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND);
        intent.putExtra(EXTRA_SLOT, slot);
        intent.putExtra(EXTRA_NR_ICON_OVERRIDE, overrideValue);
        Bundle extras = new Bundle(1);
        extras.putBinder(EXTRA_CLIENT_TOKEN, mNrIconClientToken);
        intent.putExtras(extras);
        try {
            mContext.sendBroadcastAsUser(
                    intent, UserHandle.SYSTEM, Manifest.permission.MODIFY_PHONE_STATE);
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to send transient NR icon override for slot=" + slot
                    + " override=" + overrideValue, e);
        }
    }

    // -------------------------------------------------------------------------
    // W1.14 — Dual-SIM: Smart DDS Switch, Data During Calls, Dual-PS, DSDA
    // -------------------------------------------------------------------------
    private void reconcileDualSim() {
        int activeSubs = countActiveSubs();
        int ddsSlot = getDdsSlot();
        boolean smartDds = Settings.System.getInt(mResolver, SYS_UI_DDS_SWITCH_FEATURE, 0) != 0;
        boolean tempDds = Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0) != 0;
        String dualPsCfg = Settings.System.getString(mResolver, SYS_DUAL_PS_CONFIG);

        // Track dual-SIM service availability and resolve exact modem DSDA/MSIM mode
        // (stays INVALID matching stock until real modem state arrives).
        boolean allDataInService = areAllActiveSlotsDataInService();
        if (mMsimTracker.onSimOrServiceAvailabilityChanged(activeSubs, allDataInService)) {
            requestMsimSubModeFromRfExposure(true, "all_in_service");
        }
        DualSimPolicy.MsimResolution msim = resolveCurrentMsimSubMode();
        publishMsimSubModeStatus(msim);

        // 1. Smart DDS Switch -> AOSP MOBILE_DATA_POLICY_AUTO_DATA_SWITCH (3)
        boolean autoSwitch = DualSimPolicy.computeAutoDataSwitchEnabled(activeSubs, smartDds);
        if (mTelephonyManager != null) {
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                int subId = mSubIdBySlot[slot];
                if (!SubscriptionManager.isValidSubscriptionId(subId)) {
                    continue;
                }
                TelephonyManager tm = mTelephonyManager.createForSubscriptionId(subId);
                try {
                    tm.setMobileDataPolicyEnabled(
                            TelephonyManager.MOBILE_DATA_POLICY_AUTO_DATA_SWITCH, autoSwitch);
                } catch (RuntimeException e) {
                    Log.w(TAG, "setMobileDataPolicyEnabled(AUTO_DATA_SWITCH) sub=" + subId
                            + ": " + e);
                }
                // 2. Data during calls on non-default SIM -> AOSP policy (1), respecting stock
                //    OplusPhoneSwitcherImpl DSDA TX_FULL / TX_FASTSTREAM_GAIN suppression when
                //    QTI smart temp-DDS is not supported.
                boolean nonDdsCallData = DualSimPolicy.computeNonDdsCallDataPolicyEnabled(
                        activeSubs, tempDds, slot == ddsSlot, mDdsSwitchCapable,
                        msim.msimSubMode, msim.dsdaTxMode);
                try {
                    tm.setMobileDataPolicyEnabled(
                            TelephonyManager.MOBILE_DATA_POLICY_DATA_ON_NON_DEFAULT_DURING_VOICE_CALL,
                            nonDdsCallData);
                } catch (RuntimeException e) {
                    Log.w(TAG, "setMobileDataPolicyEnabled(DATA_DURING_CALL) sub=" + subId
                            + ": " + e);
                }
            }
        }

        // 3. Dual-PS -> IQtiRadioConfig.setDualDataUserPreference + Settings.Global dual_data_preference
        boolean dualPsEnable = DualSimPolicy.computeDualPsEnabled(
                mDualDataCapable, activeSubs, smartDds, dualPsCfg);
        if (mAppliedDualDataPref == null || mAppliedDualDataPref != dualPsEnable) {
            if (mQtiConfigHal.setDualDataUserPreference(dualPsEnable)) {
                mAppliedDualDataPref = dualPsEnable;
            }
        }
        int dualPrefInt = dualPsEnable ? 1 : 0;
        if (Settings.Global.getInt(mResolver, GLOBAL_DUAL_DATA_PREFERENCE, -1) != dualPrefInt) {
            Settings.Global.putInt(mResolver, GLOBAL_DUAL_DATA_PREFERENCE, dualPrefInt);
        }

        // 4. Temp DDS modem preference -> IQtiRadioConfig.sendUserPreferenceForDataDuringVoiceCall
        boolean ddsDataEnabled = false;
        boolean[] roaming = new boolean[SLOT_COUNT];
        boolean[] dataRoamingOn = new boolean[SLOT_COUNT];
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            int subId = mSubIdBySlot[slot];
            if (!SubscriptionManager.isValidSubscriptionId(subId)) {
                continue;
            }
            if (mTelephonyManager != null) {
                TelephonyManager tm = mTelephonyManager.createForSubscriptionId(subId);
                if (slot == ddsSlot) {
                    ddsDataEnabled = tm.isDataEnabled();
                }
                dataRoamingOn[slot] = tm.isDataRoamingEnabled();
            }
            if (mServiceStateBySlot[slot] != null) {
                roaming[slot] = mServiceStateBySlot[slot].getDataRoaming();
            }
        }
        boolean[] allowedPerSlot = DualSimPolicy.computeTempDdsAllowedPerSlot(
                SLOT_COUNT, ddsSlot, tempDds, ddsDataEnabled, roaming, dataRoamingOn);
        if (mAppliedTempDdsPerSlot == null
                || !Arrays.equals(mAppliedTempDdsPerSlot, allowedPerSlot)) {
            boolean sent = mQtiConfigHal.sendUserPreferenceForDataDuringVoiceCall(allowedPerSlot);
            if (!sent) {
                boolean anyOk = true;
                for (int slot = 0; slot < SLOT_COUNT; slot++) {
                    anyOk &= mQtiHals[slot].sendUserPreferenceForDataDuringVoiceCall(
                            allowedPerSlot[slot]);
                }
                sent = anyOk;
            }
            if (sent) {
                mAppliedTempDdsPerSlot = Arrays.copyOf(allowedPerSlot, allowedPerSlot.length);
            }
        }
    }

    private DualSimPolicy.MsimResolution resolveCurrentMsimSubMode() {
        String vendorProp = mMsimTracker.hasForwarded()
                ? ""
                : SystemProperties.get(PROP_VENDOR_MSIM_DSDA_TX_MODE, "");
        return mMsimTracker.resolve(vendorProp);
    }

    private void updateMsimSubModeStatus() {
        publishMsimSubModeStatus(resolveCurrentMsimSubMode());
    }

    private void publishMsimSubModeStatus(DualSimPolicy.MsimResolution msim) {
        if (!msim.formatted.equals(mLastMsimSubModeStr)) {
            mLastMsimSubModeStr = msim.formatted;
            Settings.System.putString(mResolver, SYS_MSIM_SUB_DSDA_TX_MODE, msim.formatted);
            Settings.Global.putString(mResolver, GLOBAL_MSIM_SUB_DSDA_TX_MODE, msim.formatted);
            Log.i(TAG, "Updated MSIM status=" + msim.formatted
                    + " source=" + msim.source + " slot=" + msim.lastSlot);
        }
    }

    private void requestMsimSubModeFromRfExposure(boolean refresh, String reason) {
        Intent intent = new Intent(ACTION_REQUEST_MSIM_SUB_MODE);
        intent.setPackage(RF_EXPOSURE_PACKAGE);
        intent.putExtra(EXTRA_REFRESH, refresh);
        try {
            mContext.sendBroadcast(intent, PERMISSION_MSIM_SUB_MODE);
            Log.d(TAG, "Requested MsimSubMode from " + RF_EXPOSURE_PACKAGE
                    + " (refresh=" + refresh + ", reason=" + reason + ")");
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to request MsimSubMode from " + RF_EXPOSURE_PACKAGE + ": " + e);
        }
    }

    private boolean areAllActiveSlotsDataInService() {
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            if (!SubscriptionManager.isValidSubscriptionId(mSubIdBySlot[slot])) {
                return false;
            }
            ServiceState ss = mServiceStateBySlot[slot];
            if (ss == null || ss.getDataRegistrationState() != ServiceState.STATE_IN_SERVICE) {
                return false;
            }
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Public API for Settings UI & DumpReceiver
    // -------------------------------------------------------------------------
    void setUserNrModeChoice(int choice) {
        mHandler.post(() -> {
            if (choice == NrModePolicy.MODE_AUTO) {
                Settings.System.putInt(mResolver, SYS_USER_AUTO_MODE, NrModePolicy.AUTO_MODE_ON);
                Settings.System.putInt(mResolver, SYS_USER_NR_MODE, NrModePolicy.MODE_UNSET);
            } else {
                Settings.System.putInt(mResolver, SYS_USER_AUTO_MODE, NrModePolicy.AUTO_MODE_OFF);
                Settings.System.putInt(mResolver, SYS_USER_NR_MODE, choice);
                Settings.System.putInt(mResolver, SYS_USER_NR_MODE_SUB, choice);
            }
            reconcileNrModeAllSlots();
            notifyListeners();
        });
    }

    void setUserSmart5gEnabled(boolean enabled) {
        mHandler.post(() -> {
            int val = enabled ? Smart5gPolicy.SWITCH_ON : Smart5gPolicy.SWITCH_OFF;
            Settings.System.putInt(mResolver, SYS_SMART5G_SWITCH, val);
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                int subId = mSubIdBySlot[slot];
                if (SubscriptionManager.isValidSubscriptionId(subId)) {
                    Settings.System.putInt(mResolver,
                            NrDualSimContract.smart5gKeyForSub(subId), val);
                }
            }
            reconcileSmart5g();
            notifyListeners();
        });
    }

    void setUserVoNrEnabled(int slot, boolean enabled) {
        mHandler.post(() -> {
            if (slot < 0 || slot >= SLOT_COUNT) {
                return;
            }
            int subId = mSubIdBySlot[slot];
            if (!SubscriptionManager.isValidSubscriptionId(subId)) {
                return;
            }
            applyVoNr(slot, subId, enabled, true);
            notifyListeners();
        });
    }

    void setUserSmartDdsEnabled(boolean enabled) {
        mHandler.post(() -> {
            Settings.System.putInt(mResolver, SYS_UI_DDS_SWITCH_FEATURE, enabled ? 1 : 0);
            reconcileDualSim();
            notifyListeners();
        });
    }

    void setUserTempDdsEnabled(boolean enabled) {
        mHandler.post(() -> {
            int val = enabled ? 1 : 0;
            Settings.Global.putInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, val);
            Settings.System.putInt(mResolver, SYS_DATA_SERVICE_ENABLED, val);
            reconcileDualSim();
            notifyListeners();
        });
    }

    /** Collects a thread-safe UI snapshot on the worker thread and delivers it on the main thread. */
    void requestSnapshot(Consumer<UiSnapshot> callback) {
        mHandler.post(() -> {
            UiSnapshot snap = snapshotOnWorker();
            mMainHandler.post(() -> callback.accept(snap));
        });
    }

    /** Collects a diagnostic status dump on the worker thread and delivers it to {@code callback}. */
    void requestDumpStatus(Consumer<String> callback) {
        mHandler.post(() -> callback.accept(dumpStatusOnWorker()));
    }

    private UiSnapshot snapshotOnWorker() {
        int activeSubs = countActiveSubs();
        int ddsSlot = getDdsSlot();
        int userAuto = Settings.System.getInt(mResolver, SYS_USER_AUTO_MODE,
                NrModePolicy.AUTO_MODE_ON);
        int userMode = Settings.System.getInt(mResolver, SYS_USER_NR_MODE,
                NrModePolicy.MODE_UNSET);
        boolean smartDds = Settings.System.getInt(mResolver, SYS_UI_DDS_SWITCH_FEATURE, 0) != 0;
        boolean tempDds = Settings.Global.getInt(mResolver, GLOBAL_ENABLE_TEMP_DDS, 0) != 0;

        SlotSnapshot[] slots = new SlotSnapshot[SLOT_COUNT];
        boolean anySmart5gVisible = false;
        boolean primarySmart5gEnabled = true;
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            int subId = mSubIdBySlot[slot];
            boolean active = SubscriptionManager.isValidSubscriptionId(subId);
            boolean isDds = active && (slot == ddsSlot || (ddsSlot < 0 && slot == 0));
            VoNrPolicy.Decision vonr = active ? evaluateVoNr(subId)
                    : new VoNrPolicy.Decision(false, VoNrPolicy.SETTING_AUTO_OFF, false);
            boolean s5gVis = active && isSmart5gVisibleForSub(subId);
            boolean s5gEn = active && isSmart5gEnabledForSub(subId);
            if (s5gVis) {
                anySmart5gVisible = true;
            }
            if (isDds) {
                primarySmart5gEnabled = s5gEn;
            }
            slots[slot] = new SlotSnapshot(
                    slot, subId, mDisplayNameBySlot[slot], active, isDds,
                    mAppliedNrHalModeBySlot[slot], vonr.visible, vonr.enabled,
                    s5gVis, s5gEn, mAppliedEndcBySlot[slot],
                    mQtiNrIconTypeBySlot[slot], mAppliedNrIconOverrideBySlot[slot]);
        }
        if (activeSubs == 0) {
            anySmart5gVisible = true;
            primarySmart5gEnabled = Settings.System.getInt(mResolver, SYS_SMART5G_SWITCH, 1) != 0;
        }

        return new UiSnapshot(
                activeSubs, userAuto, userMode, anySmart5gVisible, primarySmart5gEnabled,
                smartDds, tempDds, mDualDataCapable, Boolean.TRUE.equals(mAppliedDualDataPref),
                mDdsSwitchCapable, mLastMsimSubModeStr, slots);
    }

    private String dumpStatusOnWorker() {
        UiSnapshot s = snapshotOnWorker();
        StringBuilder sb = new StringBuilder();
        sb.append("VibeOSMacanNrDualSim status:\n");
        sb.append("  HALs: ")
                .append(mOplusHals[0].statusSummary()).append(", ")
                .append(mOplusHals[1].statusSummary()).append(", ")
                .append(mQtiHals[0].statusSummary()).append(", ")
                .append(mQtiHals[1].statusSummary()).append(", ")
                .append(mQtiConfigHal.statusSummary()).append('\n');
        sb.append("  NR mode: auto=").append(s.userAutoMode)
                .append(" user=").append(NrModePolicy.modeName(s.userNrMode)).append('\n');
        sb.append("  Smart5G: visible=").append(s.smart5gVisible)
                .append(" enabled=").append(s.smart5gEnabled)
                .append(" thermal=").append(mThermalStatus).append('\n');
        sb.append("  Dual-SIM: activeSubs=").append(s.activeSubCount)
                .append(" smartDds=").append(s.smartDdsEnabled)
                .append(" tempDds=").append(s.tempDdsEnabled)
                .append(" dualDataCap=").append(s.dualDataCapable)
                .append(" dualPsActive=").append(s.dualPsActive)
                .append(" ddsSwitchCap=").append(s.ddsSwitchCapable).append('\n');
        sb.append("  MSIM: ").append(s.msimSubModeString)
                .append(" [").append(mMsimTracker.describeState()).append("]\n");
        for (SlotSnapshot sl : s.slots) {
            sb.append("  slot").append(sl.slotId)
                    .append("(sub=").append(sl.subId)
                    .append(", active=").append(sl.active)
                    .append(", dds=").append(sl.isDds)
                    .append("): nrHalMode=").append(NrModePolicy.modeName(sl.appliedNrHalMode))
                    .append(" vonr=").append(sl.vonrEnabled)
                    .append("(vis=").append(sl.vonrVisible).append(')')
                    .append(" endc=").append(sl.endcEnabled)
                    .append(" qtiIcon=").append(sl.qtiNrIconType)
                    .append(" iconOverride=").append(sl.nrIconOverride)
                    .append('\n');
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------
    private int countActiveSubs() {
        int c = 0;
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            if (SubscriptionManager.isValidSubscriptionId(mSubIdBySlot[slot])) {
                c++;
            }
        }
        return c;
    }

    private int getDdsSlot() {
        int ddsSubId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (!SubscriptionManager.isValidSubscriptionId(ddsSubId)) {
            return -1;
        }
        return SubscriptionManager.getSlotIndex(ddsSubId);
    }

    private boolean isAnySlotInCall() {
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            if (mCallStateBySlot[slot] != TelephonyManager.CALL_STATE_IDLE) {
                return true;
            }
        }
        return false;
    }

    private boolean isImsOverWifi(int slot) {
        ServiceState ss = mServiceStateBySlot[slot];
        if (ss == null) {
            return false;
        }
        NetworkRegistrationInfo wlan = ss.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WLAN);
        return wlan != null && wlan.isRegistered();
    }

    private PersistableBundle getCarrierConfig(int subId) {
        if (mCarrierConfigManager == null || !SubscriptionManager.isValidSubscriptionId(subId)) {
            return null;
        }
        try {
            return mCarrierConfigManager.getConfigForSubId(subId);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
