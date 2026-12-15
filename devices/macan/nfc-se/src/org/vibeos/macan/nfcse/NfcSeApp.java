// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nfcse;

import android.app.Application;
import android.os.ServiceManager;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent system-UID application hosting macan's reimplemented {@code oplus_nfc_service},
 * {@code IOplusNfc} chip detection, and Multi-SE routing controller. Every startup hook is
 * defensively isolated so no failure can disrupt basic AOSP NFC.
 */
public final class NfcSeApp extends Application {
    private static volatile NfcSeApp sInstance;

    private OplusNfcHal mOplusNfcHal;
    private NfcExtnsHal mNfcExtnsHal;
    private MultiSeController mMultiSeController;
    private OplusNfcAdapterService mAdapterService;

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        mOplusNfcHal = new OplusNfcHal();
        mNfcExtnsHal = new NfcExtnsHal();
        mMultiSeController = new MultiSeController(this, mOplusNfcHal);
        mAdapterService = new OplusNfcAdapterService(
                this, mOplusNfcHal, mNfcExtnsHal, mMultiSeController);

        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            return;
        }

        // Probe IOplusNfc chip version in background so boot is never blocked.
        new Thread(() -> {
            try {
                String chip = mOplusNfcHal.getChipVersionName();
                Log.i(HalBinder.TAG, "Detected NFC controller: " + chip);
            } catch (Throwable t) {
                Log.w(HalBinder.TAG, "NFC chip probe failed: " + t.getMessage());
            }
        }, "VibeOSNfcChipProbe").start();

        // Register oplus_nfc_service if SELinux allows it.
        try {
            ServiceManager.addService(OplusNfcAdapterService.SERVICE_NAME, mAdapterService);
            Log.i(HalBinder.TAG, "Registered binder service: " + OplusNfcAdapterService.SERVICE_NAME);
        } catch (Throwable t) {
            Log.w(HalBinder.TAG, "Failed to register " + OplusNfcAdapterService.SERVICE_NAME
                    + ": " + t.getMessage());
        }

        try {
            mMultiSeController.start();
        } catch (Throwable t) {
            Log.w(HalBinder.TAG, "MultiSeController start failed: " + t.getMessage());
        }
    }

    static NfcSeApp get() {
        return sInstance;
    }

    OplusNfcHal getOplusNfcHal() {
        return mOplusNfcHal;
    }

    MultiSeController getMultiSeController() {
        return mMultiSeController;
    }

    OplusNfcAdapterService getAdapterService() {
        return mAdapterService;
    }
}
