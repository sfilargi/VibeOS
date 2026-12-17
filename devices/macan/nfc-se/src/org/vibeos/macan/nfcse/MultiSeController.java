// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.nfc.NfcOemExtension;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Log;

import org.vibeos.macan.nfcse.core.MultiSeRouter;
import org.vibeos.macan.nfcse.core.NfcChipTable;

import java.io.PrintWriter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Reimplements stock {@code SecureElementSelector} and {@code OplusNfcRouteManager} on top
 * of AOSP 17's {@link NfcOemExtension} system API.
 *
 * Maintains {@code Settings.Global.nfc_multise_list}, {@code nfc_multise_active}, and
 * {@code nfc_multise_active_by_user}, and applies user SE route selections via
 * {@link NfcOemExtension#overwriteRoutingTable}. All calls are defensively guarded so a
 * missing or temporarily unavailable NFC service never disrupts basic NFC.
 */
final class MultiSeController {
    private static final String ACTION_SIM_STATE_CHANGED =
            "android.intent.action.SIM_STATE_CHANGED";
    private static final String EXTRA_SIM_STATE = "ss";
    private static final String EXTRA_PHONE_ID = "phone";
    private static final String EXTRA_SLOT_INDEX = "android.telephony.extra.SLOT_INDEX";
    private static final String PROP_GPFELICA = "ro.oplus.nfc.gpfelica.support";

    private final Context mContext;
    private final OplusNfcHal mOplusNfcHal;
    private final Handler mWorker;

    private volatile boolean mSim1NotReady = false;
    private volatile boolean mRestoreSim1OnReady = false;
    private volatile int mActiveByUserBeforeSimRemoval = 0;
    private volatile MultiSeRouter.RouteConfig mLastAppliedRoute = null;

    MultiSeController(Context context, OplusNfcHal oplusNfcHal) {
        mContext = context;
        mOplusNfcHal = oplusNfcHal;
        HandlerThread ht = new HandlerThread("VibeOSMultiSe");
        ht.start();
        mWorker = new Handler(ht.getLooper());
    }

    void start() {
        ContentResolver cr = mContext.getContentResolver();
        cr.registerContentObserver(
                Settings.Global.getUriFor(MultiSeRouter.SETTING_MULTISE_ACTIVE),
                false,
                new ContentObserver(mWorker) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        mWorker.post(() -> applyActiveSeFromSettings("settings_changed"));
                    }
                });

        IntentFilter nfcFilter = new IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                int state = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF);
                if (state == NfcAdapter.STATE_ON) {
                    mWorker.post(() -> refreshAndApply("nfc_state_on"));
                }
            }
        }, nfcFilter, Context.RECEIVER_EXPORTED);

        IntentFilter simFilter = new IntentFilter(ACTION_SIM_STATE_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                int slot = intent.getIntExtra(EXTRA_PHONE_ID,
                        intent.getIntExtra(EXTRA_SLOT_INDEX, -1));
                if (slot != 0) {
                    return;
                }
                String state = intent.getStringExtra(EXTRA_SIM_STATE);
                if ("ABSENT".equals(state)) {
                    mWorker.post(() -> onSim1Removed());
                } else if ("LOADED".equals(state) || "READY".equals(state)) {
                    mWorker.post(() -> onSim1Ready());
                }
            }
        }, simFilter, Context.RECEIVER_EXPORTED);

        mWorker.post(() -> refreshAndApply("boot_init"));
    }

    void refreshAndApply(String reason) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
            if (adapter == null || !adapter.isEnabled()) {
                Log.d(HalBinder.TAG, "refreshAndApply(" + reason + "): NFC not enabled");
                return;
            }
            List<String> available = refreshSupportedSeList(adapter);
            ContentResolver cr = mContext.getContentResolver();
            String current = Settings.Global.getString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE);
            int byUser = Settings.Global.getInt(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 0);
            String defaultPay = Settings.Secure.getString(cr, "nfc_payment_default_component");
            boolean gpFelica = SystemProperties.getBoolean(PROP_GPFELICA, false);

            String effective = MultiSeRouter.resolveEffectiveActiveSe(
                    current, byUser, defaultPay, available, gpFelica);
            if (!effective.equals(current)) {
                Settings.Global.putString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE, effective);
                if (gpFelica || (MultiSeRouter.SE_SIM1.equals(effective) && byUser != 1)) {
                    Settings.Global.putInt(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 0);
                }
            }
            applyRoute(adapter, effective, reason);
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "refreshAndApply(" + reason + ") permission denied", e);
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "refreshAndApply(" + reason + ") failed", e);
        }
    }

    List<String> refreshSupportedSeList(NfcAdapter adapter) {
        Map<String, Integer> activeNfcee = Collections.emptyMap();
        try {
            NfcOemExtension ext = adapter.getNfcOemExtension();
            if (ext != null) {
                Map<String, Integer> list = ext.getActiveNfceeList();
                if (list != null) {
                    activeNfcee = list;
                }
            }
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "getActiveNfceeList permission denied", e);
        } catch (IllegalStateException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "getActiveNfceeList failed", e);
        }
        boolean hasUicc = mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_UICC);
        boolean gpFelica = SystemProperties.getBoolean(PROP_GPFELICA, false);
        List<String> supported = MultiSeRouter.buildSupportedSeList(
                activeNfcee.keySet(), hasUicc, gpFelica, mSim1NotReady);
        String formatted = MultiSeRouter.formatSeList(supported);
        Settings.Global.putString(
                mContext.getContentResolver(), MultiSeRouter.SETTING_MULTISE_LIST, formatted);
        Log.i(HalBinder.TAG, "nfc_multise_list=" + formatted + " (raw=" + activeNfcee.keySet() + ")");
        return supported;
    }

    void selectActiveSeByUser(String seName) {
        ContentResolver cr = mContext.getContentResolver();
        Settings.Global.putInt(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 1);
        Settings.Global.putString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE, seName);
        mRestoreSim1OnReady = false;
        mWorker.post(() -> applyActiveSeFromSettings("user_select"));
    }

    private void applyActiveSeFromSettings(String reason) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
            if (adapter == null || !adapter.isEnabled()) {
                return;
            }
            String activeSe = Settings.Global.getString(
                    mContext.getContentResolver(), MultiSeRouter.SETTING_MULTISE_ACTIVE);
            applyRoute(adapter, activeSe, reason);
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "applyActiveSeFromSettings(" + reason + ") permission denied", e);
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "applyActiveSeFromSettings(" + reason + ") failed", e);
        }
    }

    private void applyRoute(NfcAdapter adapter, String activeSe, String reason) {
        NfcOemExtension ext = adapter.getNfcOemExtension();
        if (ext == null) {
            Log.w(HalBinder.TAG, "applyRoute: NfcOemExtension unavailable");
            return;
        }
        boolean isTms = NfcChipTable.isTmsChip(mOplusNfcHal.getChipVersion());
        MultiSeRouter.RouteConfig route = MultiSeRouter.routeForActiveSe(activeSe, isTms);
        try {
            ext.overwriteRoutingTable(
                    route.protocol,
                    route.technologyAB,
                    route.technologyF,
                    route.emptyAid,
                    route.systemCode);
            mLastAppliedRoute = route;
            Log.i(HalBinder.TAG, "applyRoute(" + reason + "): activeSe=" + activeSe
                    + " -> " + route);
        } catch (SecurityException e) {
            Log.e(HalBinder.TAG, "overwriteRoutingTable permission denied for " + activeSe, e);
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
            Log.e(HalBinder.TAG, "overwriteRoutingTable failed for " + activeSe, e);
        }
    }

    private void onSim1Removed() {
        ContentResolver cr = mContext.getContentResolver();
        String current = Settings.Global.getString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE);
        mSim1NotReady = true;
        if (MultiSeRouter.SE_SIM1.equals(current)) {
            mActiveByUserBeforeSimRemoval = Settings.Global.getInt(
                    cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 0);
            mRestoreSim1OnReady = true;
            Settings.Global.putString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE, MultiSeRouter.SE_HCE);
            Settings.Global.putInt(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER, 0);
        }
        refreshAndApply("sim1_removed");
    }

    private void onSim1Ready() {
        mSim1NotReady = false;
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(mContext);
        if (adapter == null || !adapter.isEnabled()) {
            return;
        }
        List<String> available = refreshSupportedSeList(adapter);
        ContentResolver cr = mContext.getContentResolver();
        String current = Settings.Global.getString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE);
        String defaultPay = Settings.Secure.getString(cr, "nfc_payment_default_component");
        boolean gpFelica = SystemProperties.getBoolean(PROP_GPFELICA, false);
        if (MultiSeRouter.shouldRestoreSim1(
                mRestoreSim1OnReady, gpFelica, available, current, defaultPay)) {
            mRestoreSim1OnReady = false;
            Settings.Global.putString(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE, MultiSeRouter.SE_SIM1);
            Settings.Global.putInt(cr, MultiSeRouter.SETTING_MULTISE_ACTIVE_BY_USER,
                    mActiveByUserBeforeSimRemoval);
            applyRoute(adapter, MultiSeRouter.SE_SIM1, "sim1_restored");
        }
    }

    void dump(PrintWriter pw) {
        pw.println("  lastAppliedRoute: " + mLastAppliedRoute);
        pw.println("  sim1NotReady: " + mSim1NotReady
                + ", restoreSim1OnReady: " + mRestoreSim1OnReady);
    }
}
