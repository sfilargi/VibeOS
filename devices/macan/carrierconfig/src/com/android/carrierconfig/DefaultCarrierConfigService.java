/*
 * Copyright (C) 2020 The Android Open Source Project
 * Copyright (C) 2026 The VibeOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.carrierconfig;

import android.annotation.Nullable;
import android.content.res.AssetManager;
import android.os.PersistableBundle;
import android.os.SystemProperties;
import android.service.carrier.CarrierIdentifier;
import android.service.carrier.CarrierService;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import com.android.carrierconfig.stock.OplusVoiceKeys;
import com.android.carrierconfig.stock.SimIdentity;
import com.android.carrierconfig.stock.StockCarrierConfig;
import com.android.carrierconfig.stock.StockData;
import com.android.carrierconfig.stock.StockProps;

import java.io.IOException;
import java.io.InputStream;

/**
 * AOSP's DefaultCarrierConfigService, loading the carrier config as stock OxygenOS does: stock's
 * data (this app's assets, from vos blobs carrierconfig) merged by {@link StockCarrierConfig},
 * then {@link OplusVoiceKeys}. See the README next to this app's sources.
 */
public class DefaultCarrierConfigService extends CarrierService {
    private static final String TAG = "DefaultCarrierConfigService";

    private StockCarrierConfig mStock;

    public DefaultCarrierConfigService() {
        Log.d(TAG, "Service created");
    }

    private synchronized StockCarrierConfig stock() {
        if (mStock == null) {
            StockProps props = new StockProps(
                    SystemProperties.get("ro.boot.product.vendor.sku", ""),
                    SystemProperties.get("ro.boot.product.hardware.sku", ""));
            AssetManager assets = getApplicationContext().getAssets();
            StockData data = new StockData() {
                @Override
                public String[] list(String dir) throws IOException {
                    String[] names = assets.list(dir);
                    return names != null ? names : new String[0];
                }

                @Override
                public InputStream open(String path) throws IOException {
                    return assets.open(path);
                }
            };
            mStock = new StockCarrierConfig(data, new BundleConfig.Factory(), props,
                    new StockCarrierConfig.Log() {
                        @Override
                        public void i(String msg) {
                            Log.i(TAG, msg);
                        }

                        @Override
                        public void e(String msg, Throwable t) {
                            Log.e(TAG, msg, t);
                        }
                    });
        }
        return mStock;
    }

    @Override
    public PersistableBundle onLoadConfig(@Nullable CarrierIdentifier id) {
        return onLoadConfig(SubscriptionManager.INVALID_SUBSCRIPTION_ID, id);
    }

    @Override
    public PersistableBundle onLoadConfig(int subId, @Nullable CarrierIdentifier id) {
        // Stock catches everything here and returns an empty bundle, which
        // CarrierConfigLoader then saves and applies (an exception would make it
        // skip saving, and with no SIM skip applying).
        try {
            return loadConfig(subId, id);
        } catch (Exception e) {
            Log.e(TAG, "Failed to load config", e);
            return new PersistableBundle();
        }
    }

    private PersistableBundle loadConfig(int subId, @Nullable CarrierIdentifier id) {
        Log.d(TAG, "Config being fetched");
        if (id == null) {
            return ((BundleConfig) stock().loadNoSim()).bundle;
        }
        String mccmnc = id.getMcc() + id.getMnc();
        int mccmncCarrierId = TelephonyManager.UNKNOWN_CARRIER_ID;
        if (id.getCarrierId() != TelephonyManager.UNKNOWN_CARRIER_ID) {
            mccmncCarrierId = getSystemService(TelephonyManager.class)
                    .getCarrierIdFromMccMnc(mccmnc);
        }
        SimIdentity sim = new SimIdentity(id.getMcc(), id.getMnc(), id.getSpn(), id.getImsi(),
                id.getGid1(), id.getGid2(), iccid(subId), id.getCarrierId(),
                id.getSpecificCarrierId(), mccmncCarrierId);
        BundleConfig config = (BundleConfig) stock().load(sim);
        for (String note : OplusVoiceKeys.apply(config)) {
            Log.i(TAG, note);
        }
        return config.bundle;
    }

    /**
     * Stock's CarrierIdentifier also has the ICCID (phone.getIccSerialNumber()); AOSP's does
     * not. getSimSerialNumber() returns the same, with READ_PRIVILEGED_PHONE_STATE.
     */
    private String iccid(int subId) {
        if (!SubscriptionManager.isValidSubscriptionId(subId)) {
            return null;
        }
        try {
            return getSystemService(TelephonyManager.class).createForSubscriptionId(subId)
                    .getSimSerialNumber();
        } catch (RuntimeException e) {
            Log.w(TAG, "no ICCID for sub " + subId + ": " + e);
            return null;
        }
    }
}
