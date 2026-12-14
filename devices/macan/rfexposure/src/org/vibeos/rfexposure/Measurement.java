// SPDX-License-Identifier: Apache-2.0
package org.vibeos.rfexposure;

import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemProperties;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.vibeos.rfexposure.SubsysContract.ISubsys;
import org.vibeos.rfexposure.SubsysContract.ISubsysIndication;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadio;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadioIndication;
import org.vibeos.rfexposure.SubsysContract.ISubsysRadioResponse;
import org.vibeos.rfexposure.SubsysContract.ISubsysResponse;

/**
 * Read-only measurement of the modem's SAR inputs as the vendor side reports them:
 * per slot the SAR DSI state, the SAR region code and the SIM card type, and the
 * SWTP (antenna vs RF test cable) status. Nothing is set. Every line is logged with
 * tag RfExposure, prefixed "measure".
 *
 * Callbacks are registered once per process, as stock's client does; the vendor
 * side keeps one client per instance (stock's SubsystemApp is not on VibeOS).
 */
final class Measurement {
    private static final String TAG = SubsysHal.TAG;
    private static final String[] SLOTS = {"slot1", "slot2"};
    private static final long WAIT_MS = 5000;

    private static final Object sLock = new Object();
    // Strong references: the vendor side holds only what we keep alive.
    private static final List<IBinder> sKeep = new ArrayList<>();
    private static final IBinder[] sRadio = new IBinder[SLOTS.length];
    private static IBinder sSubsys;
    private static volatile CountDownLatch sPending;

    private Measurement() {}

    static void run(String reason) {
        synchronized (sLock) {
            Log.i(TAG, "measure: start (" + reason + "), ro.vendor.oplus.radio.sar_regionmark="
                    + SystemProperties.get("ro.vendor.oplus.radio.sar_regionmark", "")
                    + ", build " + SystemProperties.get("ro.build.version.incremental", ""));
            connect();
            int expected = 0;
            for (IBinder b : sRadio) {
                if (b != null) expected += 3;
            }
            if (sSubsys != null) expected += 1;
            CountDownLatch latch = new CountDownLatch(expected);
            sPending = latch;
            for (int i = 0; i < SLOTS.length; i++) {
                IBinder b = sRadio[i];
                if (b == null) continue;
                ask(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSarDsiState",
                        ISubsysRadio.TX_GET_SAR_DSI_STATE);
                ask(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSarRegionCode",
                        ISubsysRadio.TX_GET_SAR_REGION_CODE);
                ask(b, ISubsysRadio.DESCRIPTOR, SLOTS[i], "getSimCardType",
                        ISubsysRadio.TX_GET_SIM_CARD_TYPE);
            }
            if (sSubsys != null) {
                ask(sSubsys, ISubsys.DESCRIPTOR, "default", "getSwtpStatus",
                        ISubsys.TX_GET_SWTP_STATUS);
            }
            try {
                boolean all = latch.await(WAIT_MS, TimeUnit.MILLISECONDS);
                Log.i(TAG, "measure: done, " + (all ? "all answered"
                        : latch.getCount() + " of " + expected + " unanswered after " + WAIT_MS + " ms"));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void ask(IBinder b, String descriptor, String instance, String what, int code) {
        int serial = SubsysHal.nextSerial();
        boolean sent = SubsysHal.request(b, descriptor, code, serial);
        Log.i(TAG, "measure: " + instance + " " + what + " serial=0x" + Integer.toHexString(serial)
                + (sent ? " sent" : " NOT SENT"));
        if (!sent && sPending != null) sPending.countDown();
    }

    private static void answered() {
        CountDownLatch l = sPending;
        if (l != null) l.countDown();
    }

    private static void connect() {
        for (int i = 0; i < SLOTS.length; i++) {
            if (sRadio[i] != null && sRadio[i].isBinderAlive()) continue;
            sRadio[i] = null;
            IBinder b = SubsysHal.service(ISubsysRadio.DESCRIPTOR, SLOTS[i]);
            if (b == null) continue;
            describe(b, ISubsysRadio.DESCRIPTOR + "/" + SLOTS[i], ISubsysRadio.DESCRIPTOR,
                    ISubsysRadio.VERSION, ISubsysRadio.HASH);
            String slot = SLOTS[i];
            IBinder resp = new SubsysHal.Callback(ISubsysRadioResponse.DESCRIPTOR,
                    ISubsysRadioResponse.VERSION, ISubsysRadioResponse.HASH,
                    (code, data) -> radioResponse(slot, code, data));
            IBinder ind = new SubsysHal.Callback(ISubsysRadioIndication.DESCRIPTOR,
                    ISubsysRadioIndication.VERSION, ISubsysRadioIndication.HASH,
                    (code, data) -> Log.i(TAG, "measure: " + slot + " indication " + code));
            if (SubsysHal.setCallback(b, ISubsysRadio.DESCRIPTOR, ISubsysRadio.TX_SET_CALLBACK,
                    resp, ind)) {
                sKeep.add(resp);
                sKeep.add(ind);
                sRadio[i] = b;
                Log.i(TAG, "measure: " + slot + " callbacks registered");
            }
        }
        if (sSubsys == null || !sSubsys.isBinderAlive()) {
            sSubsys = null;
            IBinder b = SubsysHal.service(ISubsys.DESCRIPTOR, "default");
            if (b != null) {
                describe(b, ISubsys.DESCRIPTOR + "/default", ISubsys.DESCRIPTOR, ISubsys.VERSION,
                        ISubsys.HASH);
                IBinder resp = new SubsysHal.Callback(ISubsysResponse.DESCRIPTOR,
                        ISubsysResponse.VERSION, ISubsysResponse.HASH, Measurement::subsysResponse);
                IBinder ind = new SubsysHal.Callback(ISubsysIndication.DESCRIPTOR,
                        ISubsysIndication.VERSION, ISubsysIndication.HASH,
                        Measurement::subsysIndication);
                if (SubsysHal.setCallback(b, ISubsys.DESCRIPTOR, ISubsys.TX_SET_CALLBACK, resp, ind)) {
                    sKeep.add(resp);
                    sKeep.add(ind);
                    sSubsys = b;
                    Log.i(TAG, "measure: subsys callbacks registered");
                }
            }
        }
    }

    private static void describe(IBinder b, String name, String descriptor, int version, String hash) {
        int v = SubsysHal.remoteVersion(b, descriptor);
        String h = SubsysHal.remoteHash(b, descriptor);
        Log.i(TAG, "measure: " + name + " version " + v + " hash " + h
                + ((v == version && hash.equals(h)) ? " (as stock's client)"
                        : " (stock's client: version " + version + " hash " + hash + ")"));
    }

    private static void radioResponse(String slot, int code, Parcel data) {
        SubsysHal.Info info = SubsysHal.Info.read(data);
        String value;
        String what;
        if (code == ISubsysRadioResponse.TX_GET_SAR_DSI_STATE_RESPONSE) {
            what = "getSarDsiState";
            value = Integer.toString(data.readInt());
        } else if (code == ISubsysRadioResponse.TX_GET_SAR_REGION_CODE_RESPONSE) {
            what = "getSarRegionCode";
            value = Integer.toString(data.readInt());
        } else if (code == ISubsysRadioResponse.TX_GET_SIM_CARD_TYPE_RESPONSE) {
            what = "getSimCardType";
            value = Integer.toString(data.readByte());
        } else {
            Log.i(TAG, "measure: " + slot + " response " + code + " " + info);
            return;
        }
        Log.i(TAG, "measure: " + slot + " " + what + " = " + value + " (" + info + ")");
        answered();
    }

    private static void subsysResponse(int code, Parcel data) {
        SubsysHal.Info info = SubsysHal.Info.read(data);
        if (code == ISubsysResponse.TX_GET_SWTP_STATUS_RESPONSE) {
            Log.i(TAG, "measure: getSwtpStatus = " + data.readByte() + " (" + info + ")");
            answered();
        } else {
            Log.i(TAG, "measure: subsys response " + code + " " + info);
        }
    }

    private static void subsysIndication(int code, Parcel data) {
        if (code == ISubsysIndication.TX_SWTP_STATUS_CHANGED) {
            int type = data.readInt();
            Log.i(TAG, "measure: swtpStatusChanged type=" + type + " status=" + data.readByte());
        } else {
            Log.i(TAG, "measure: subsys indication " + code);
        }
    }
}
