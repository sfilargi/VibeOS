// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.Manifest;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.os.SystemProperties;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.UiccSlotInfo;
import android.telephony.UiccSlotMapping;
import android.telephony.euicc.EuiccManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Android adapter for {@link EsimSwitchPolicy}. Serializes all HAL / Telephony / Euicc
 * operations on a single worker thread and exposes state queries to the Settings UI
 * and boot receiver.
 */
final class EsimSwitchController implements EsimSwitchPolicy.SwitchOps {
    private static final String TAG = HalBinder.TAG;
    private static final String ACTION_DISABLE_PROFILE_DONE =
            "org.vibeos.macan.esimswitch.ACTION_DISABLE_PROFILE_DONE";
    private static final AtomicInteger sRequestCode = new AtomicInteger(1);

    private static volatile EsimSwitchController sInstance;

    private final Context mContext;
    private final OplusEsimHal mHal = new OplusEsimHal();
    private final Sn220uWakeHelper mSeWake;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "VibeOSEsimSwitch");
        t.setDaemon(true);
        return t;
    });
    private static final class PendingSwitch {
        final int targetGpio;
        final Consumer<EsimSwitchPolicy.SwitchResult> callback;
        final PowerManager.WakeLock wakeLock;

        PendingSwitch(int targetGpio, Consumer<EsimSwitchPolicy.SwitchResult> callback,
                PowerManager.WakeLock wakeLock) {
            this.targetGpio = targetGpio;
            this.callback = callback;
            this.wakeLock = wakeLock;
        }
    }

    private final AtomicBoolean mBusy = new AtomicBoolean(false);
    private final Object mSwitchLock = new Object();
    private PendingSwitch mPendingSwitch;
    private final Object mBootLock = new Object();
    private boolean mBootReconcileQueued = false;
    private final List<Runnable> mBootCallbacks = new ArrayList<>();

    static EsimSwitchController get(Context context) {
        if (sInstance == null) {
            synchronized (EsimSwitchController.class) {
                if (sInstance == null) {
                    sInstance = new EsimSwitchController(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private EsimSwitchController(Context context) {
        mContext = context;
        mSeWake = new Sn220uWakeHelper(context);
    }

    boolean isBusy() {
        return mBusy.get();
    }

    boolean isSwitchSupported() {
        String support = SystemProperties.get(EsimSwitchContract.PROP_ESIM_SUPPORT, "");
        int feature = SystemProperties.getInt(EsimSwitchContract.PROP_ESIM_FEATURE, 0);
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        int phoneCount = tm != null ? tm.getActiveModemCount() : 0;
        return EsimSwitchPolicy.isSwitchSupported(support, feature, phoneCount);
    }

    boolean isAirplaneModeOn() {
        return Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }

    boolean isInCall() {
        TelecomManager telecom = mContext.getSystemService(TelecomManager.class);
        return telecom != null && telecom.isInCall();
    }

    boolean isEuiccManagerEnabled() {
        EuiccManager em = mContext.getSystemService(EuiccManager.class);
        return em != null && em.isEnabled();
    }

    /** Returns true if a physical SIM card is inserted in the given physical slot (0 or 1). */
    boolean isPhysicalSimPresentInSlot(int physicalSlotIndex) {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return false;
        }
        UiccSlotInfo[] slots = tm.getUiccSlotsInfo();
        if (slots == null || physicalSlotIndex < 0 || physicalSlotIndex >= slots.length) {
            return false;
        }
        UiccSlotInfo slot = slots[physicalSlotIndex];
        return slot != null
                && !slot.getIsEuicc()
                && slot.getCardStateInfo() == UiccSlotInfo.CARD_STATE_INFO_PRESENT;
    }

    int resolveCurrentGpio() {
        return EsimSwitchPolicy.resolveCurrentGpio(getEsimGpio(), readSwitchStatusSetting());
    }

    void post(Runnable action) {
        mExecutor.execute(action);
    }

    void switchToAsync(int targetGpio, Consumer<EsimSwitchPolicy.SwitchResult> callback) {
        if (!mBusy.compareAndSet(false, true)) {
            if (callback != null) {
                callback.accept(EsimSwitchPolicy.SwitchResult.BLOCKED_BUSY);
            }
            return;
        }
        PowerManager pm = mContext.getSystemService(PowerManager.class);
        PowerManager.WakeLock wakeLock = null;
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibeOSEsimSwitch:Switch");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(EsimSwitchContract.SWITCH_WAKELOCK_TIMEOUT_MS);
        }
        synchronized (mSwitchLock) {
            mPendingSwitch = new PendingSwitch(targetGpio, callback, wakeLock);
        }
        try {
            EsimSwitchService.start(mContext, targetGpio);
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to start foreground EsimSwitchService; aborting slot-1 switch to target="
                    + targetGpio, e);
            PendingSwitch aborted;
            synchronized (mSwitchLock) {
                aborted = mPendingSwitch;
                mPendingSwitch = null;
            }
            try {
                if (aborted != null && aborted.wakeLock != null && aborted.wakeLock.isHeld()) {
                    aborted.wakeLock.release();
                }
            } finally {
                mBusy.set(false);
            }
            if (aborted != null && aborted.callback != null) {
                aborted.callback.accept(EsimSwitchPolicy.SwitchResult.FAILED_FOREGROUND_SERVICE);
            }
        }
    }

    boolean runForegroundSwitch(int targetGpio, Runnable onServiceDone) {
        PendingSwitch pending;
        synchronized (mSwitchLock) {
            pending = mPendingSwitch;
            mPendingSwitch = null;
        }
        if (pending == null) {
            return false;
        }
        mExecutor.execute(() -> {
            EsimSwitchPolicy.SwitchResult result = EsimSwitchPolicy.SwitchResult.FAILED_HAL_GPIO;
            try {
                EsimSwitchPolicy.SwitchResult blocked = EsimSwitchPolicy.checkPreExecuteGuards(
                        isInCall(), isAirplaneModeOn());
                if (blocked != null) {
                    Log.i(TAG, "Slot-1 switch to target=" + pending.targetGpio
                            + " blocked by runtime guard: " + blocked);
                    result = blocked;
                } else {
                    Log.i(TAG, "Starting slot-1 switch to target=" + pending.targetGpio);
                    result = EsimSwitchPolicy.executeSwitch(pending.targetGpio, this);
                    Log.i(TAG, "Finished slot-1 switch to target=" + pending.targetGpio
                            + " -> " + result);
                }
            } finally {
                try {
                    if (pending.wakeLock != null && pending.wakeLock.isHeld()) {
                        pending.wakeLock.release();
                    }
                } finally {
                    mBusy.set(false);
                    if (onServiceDone != null) {
                        onServiceDone.run();
                    }
                    if (pending.callback != null) {
                        pending.callback.accept(result);
                    }
                }
            }
        });
        return true;
    }

    void reconcileAtBootAsync(Runnable onComplete) {
        synchronized (mBootLock) {
            if (onComplete != null) {
                mBootCallbacks.add(onComplete);
            }
            if (mBootReconcileQueued) {
                return;
            }
            mBootReconcileQueued = true;
        }
        mExecutor.execute(() -> {
            try {
                sleepMs(EsimSwitchContract.BOOT_RECONCILE_DELAY_MS);
                if (mBusy.get()) {
                    return;
                }
                boolean reconciled = EsimSwitchPolicy.reconcileAtBoot(this);
                Log.i(TAG, "Boot reconciliation complete, mappingReapplied=" + reconciled);
            } finally {
                List<Runnable> callbacks;
                synchronized (mBootLock) {
                    mBootReconcileQueued = false;
                    callbacks = new ArrayList<>(mBootCallbacks);
                    mBootCallbacks.clear();
                }
                for (Runnable r : callbacks) {
                    try {
                        r.run();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Boot reconciliation completion callback failed: " + e);
                    }
                }
            }
        });
    }

    // ---- EsimSwitchPolicy.SwitchOps ----

    @Override
    public int getEsimGpio() {
        return mHal.getEsimGpio();
    }

    @Override
    public int setEsimGpio(int value) {
        return mHal.setEsimGpio(value);
    }

    @Override
    public boolean notifyModemEsimStatus(int value) {
        return mHal.notifyModemEsimStatus(value);
    }

    @Override
    public boolean openEseWakeChannel() {
        return mSeWake.open();
    }

    @Override
    public void closeEseWakeChannel() {
        mSeWake.close();
    }

    @Override
    public Collection<SlotMappingSpec.Entry> getSimSlotMapping() {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return Collections.emptyList();
        }
        try {
            Collection<UiccSlotMapping> current = tm.getSimSlotMapping();
            if (current == null || current.isEmpty()) {
                return Collections.emptyList();
            }
            List<SlotMappingSpec.Entry> out = new ArrayList<>(current.size());
            for (UiccSlotMapping m : current) {
                out.add(new SlotMappingSpec.Entry(
                        m.getPortIndex(), m.getPhysicalSlotIndex(),
                        m.getLogicalSlotIndex(), m.getSimType()));
            }
            return out;
        } catch (RuntimeException e) {
            Log.w(TAG, "getSimSlotMapping failed: " + e);
            return Collections.emptyList();
        }
    }

    @Override
    public boolean setSimSlotMapping(List<SlotMappingSpec.Entry> mapping) {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return false;
        }
        List<UiccSlotMapping> aosp = new ArrayList<>(mapping.size());
        for (SlotMappingSpec.Entry e : mapping) {
            aosp.add(new UiccSlotMapping(
                    e.portIndex, e.physicalSlotIndex, e.logicalSlotIndex, e.simType));
        }
        try {
            Log.i(TAG, "setSimSlotMapping(" + aosp + ")");
            tm.setSimSlotMapping(aosp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "setSimSlotMapping failed: " + e);
            return false;
        }
    }

    @Override
    public List<EsimSwitchPolicy.ActiveProfile> getActiveEmbeddedSubscriptions() {
        SubscriptionManager sm = mContext.getSystemService(SubscriptionManager.class);
        if (sm == null) {
            return Collections.emptyList();
        }
        List<SubscriptionInfo> active = sm.getActiveSubscriptionInfoList();
        if (active == null || active.isEmpty()) {
            return Collections.emptyList();
        }
        List<EsimSwitchPolicy.ActiveProfile> embedded = new ArrayList<>();
        for (SubscriptionInfo info : active) {
            if (info != null && info.isEmbedded()) {
                embedded.add(new EsimSwitchPolicy.ActiveProfile(
                        info.getSubscriptionId(), info.getPortIndex()));
            }
        }
        return embedded;
    }

    @Override
    public boolean disableEmbeddedSubscription(int subscriptionId, int portIndex) {
        EuiccManager em = mContext.getSystemService(EuiccManager.class);
        if (em == null || !em.isEnabled()) {
            Log.w(TAG, "disableEmbeddedSubscription: EuiccManager not enabled for active subId="
                    + subscriptionId);
            return false;
        }
        int token = sRequestCode.getAndIncrement();
        String action = ACTION_DISABLE_PROFILE_DONE + "." + token;
        CountDownLatch latch = new CountDownLatch(1);
        AtomicInteger resultCode = new AtomicInteger(EuiccManager.EMBEDDED_SUBSCRIPTION_RESULT_ERROR);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                resultCode.set(getResultCode());
                latch.countDown();
            }
        };
        mContext.registerReceiver(receiver, new IntentFilter(action),
                Manifest.permission.WRITE_EMBEDDED_SUBSCRIPTIONS, null, Context.RECEIVER_EXPORTED);
        try {
            Intent intent = new Intent(action);
            intent.setPackage(mContext.getPackageName());
            PendingIntent pi = PendingIntent.getBroadcast(mContext, token, intent,
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Log.i(TAG, "Disabling active eSIM subId=" + subscriptionId + " port=" + portIndex);
            if (portIndex >= 0) {
                em.switchToSubscription(SubscriptionManager.INVALID_SUBSCRIPTION_ID, portIndex, pi);
            } else {
                em.switchToSubscription(SubscriptionManager.INVALID_SUBSCRIPTION_ID, pi);
            }
            boolean completed = latch.await(EsimSwitchContract.PROFILE_DISABLE_TIMEOUT_MS,
                    TimeUnit.MILLISECONDS);
            int code = resultCode.get();
            Log.i(TAG, "Disable eSIM subId=" + subscriptionId
                    + " completed=" + completed + " resultCode=" + code);
            return completed && code == EuiccManager.EMBEDDED_SUBSCRIPTION_RESULT_OK;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "Disable eSIM interrupted");
            return false;
        } catch (RuntimeException e) {
            Log.w(TAG, "Disable eSIM failed: " + e);
            return false;
        } finally {
            try {
                mContext.unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @Override
    public boolean isPhysicalSim2Ready() {
        SubscriptionManager sm = mContext.getSystemService(SubscriptionManager.class);
        if (sm != null) {
            SubscriptionInfo info = sm.getActiveSubscriptionInfoForSimSlotIndex(1);
            if (info != null && !info.isEmbedded()) {
                return true;
            }
        }
        // Also stop waiting once slot 1 is reported as non-eUICC and no physical SIM is inserted.
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm != null) {
            UiccSlotInfo[] slots = tm.getUiccSlotsInfo();
            if (slots != null && slots.length > 1 && slots[1] != null
                    && !slots[1].getIsEuicc()
                    && slots[1].getCardStateInfo() == UiccSlotInfo.CARD_STATE_INFO_ABSENT) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int readSwitchStatusSetting() {
        return Settings.System.getInt(mContext.getContentResolver(),
                EsimSwitchContract.SETTING_ESIM_SWITCH_STATUS, EsimSwitchContract.GPIO_UNKNOWN);
    }

    @Override
    public void writeSwitchStatusSetting(int value) {
        try {
            Settings.System.putInt(mContext.getContentResolver(),
                    EsimSwitchContract.SETTING_ESIM_SWITCH_STATUS, value);
        } catch (RuntimeException e) {
            Log.w(TAG, "writeSwitchStatusSetting(" + value + ") failed: " + e);
        }
    }

    @Override
    public void sleepMs(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
