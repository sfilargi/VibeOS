// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.esimswitch;

import android.content.Context;
import android.os.SystemProperties;
import android.se.omapi.Channel;
import android.se.omapi.Reader;
import android.se.omapi.SEService;
import android.se.omapi.Session;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Wakes the NXP SN220U eSE/eSIM chip out of Deep Power Down (DPD) by opening an OMAPI
 * logical channel on reader "eSE1" before toggling the GPIO mux and modem SIM type,
 * then closes it afterward. Matches stock OplusEsimController.startSEService/openChannel/closeChannels.
 */
final class Sn220uWakeHelper {
    private static final String TAG = HalBinder.TAG;

    private final Context mContext;
    private SEService mService;
    private Session mSession;
    private Channel mChannel;

    Sn220uWakeHelper(Context context) {
        mContext = context.getApplicationContext();
    }

    synchronized boolean open() {
        close();
        long timeoutMs = SystemProperties.getLong(
                EsimSwitchContract.PROP_SE_CONNECT_TIMEOUT,
                EsimSwitchContract.DEFAULT_SE_CONNECT_TIMEOUT_MS);
        if (timeoutMs <= 0) {
            timeoutMs = EsimSwitchContract.DEFAULT_SE_CONNECT_TIMEOUT_MS;
        }

        CountDownLatch latch = new CountDownLatch(1);
        try {
            mService = new SEService(mContext, Runnable::run, latch::countDown);
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS) || !mService.isConnected()) {
                Log.w(TAG, "SN220U OMAPI SEService connect timed out after " + timeoutMs + " ms");
                close();
                return false;
            }
            Reader target = null;
            for (Reader reader : mService.getReaders()) {
                if (EsimSwitchContract.OMAPI_ESE_READER.equals(reader.getName())) {
                    target = reader;
                    break;
                }
            }
            if (target == null) {
                Log.w(TAG, "SN220U OMAPI reader " + EsimSwitchContract.OMAPI_ESE_READER + " not found");
                // Stock OplusEsimController.openChannel() returns true if myReader==null (only
                // IOException/IllegalStateException/TimeoutException triggers rollback).
                return true;
            }
            mSession = target.openSession();
            if (mSession != null) {
                mChannel = mSession.openLogicalChannel(null);
            }
            Log.i(TAG, "SN220U eSE1 wake channel opened");
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, "SN220U OMAPI connect interrupted");
            close();
            return false;
        } catch (IOException | IllegalStateException | SecurityException e) {
            Log.w(TAG, "SN220U eSE1 wake failed: " + e);
            close();
            return false;
        }
    }

    synchronized void close() {
        if (mChannel != null) {
            try {
                mChannel.close();
            } catch (RuntimeException e) {
                Log.w(TAG, "close eSE1 channel: " + e);
            }
            mChannel = null;
        }
        if (mSession != null) {
            try {
                if (!mSession.isClosed()) {
                    mSession.closeChannels();
                    mSession.close();
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "close eSE1 session: " + e);
            }
            mSession = null;
        }
        if (mService != null) {
            try {
                mService.shutdown();
            } catch (RuntimeException e) {
                Log.w(TAG, "shutdown SEService: " + e);
            }
            mService = null;
        }
    }
}
