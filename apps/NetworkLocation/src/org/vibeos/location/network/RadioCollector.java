// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiSsid;
import android.os.Looper;
import android.os.SystemClock;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellInfoWcdma;
import android.telephony.CellSignalStrength;
import android.telephony.TelephonyManager;

import org.vibeos.location.network.core.BeaconDbRequestBuilder;
import org.vibeos.location.network.core.CellObservation;
import org.vibeos.location.network.core.WifiObservation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reads nearby Wi-Fi scan results and cell tower info from Android platform services.
 * Never logs any BSSIDs, SSIDs, or cell IDs.
 */
final class RadioCollector {
    private static final long FRESH_SCAN_AGE_MS = 30 * 1000L;
    private static final long WIFI_SCAN_WAIT_MS = 4 * 1000L;
    private static final AtomicLong sLastScanAttemptElapsedMs = new AtomicLong(Long.MIN_VALUE);

    static final class Snapshot {
        final List<WifiObservation> wifi;
        final List<CellObservation> cells;

        Snapshot(List<WifiObservation> wifi, List<CellObservation> cells) {
            this.wifi = wifi;
            this.cells = cells;
        }
    }

    private RadioCollector() {}

    static Snapshot collect(Context context) {
        return new Snapshot(collectWifi(context), collectCells(context));
    }

    @SuppressWarnings("deprecation")
    private static List<WifiObservation> collectWifi(Context context) {
        WifiManager wm = context.getSystemService(WifiManager.class);
        if (wm == null) {
            return Collections.emptyList();
        }
        List<WifiObservation> out = readWifiScanResults(wm);
        boolean canScan = wm.isWifiEnabled() || wm.isScanAlwaysAvailable();
        if (!canScan) {
            return out;
        }

        // If fewer than MIN_WIFI_ONLY_APS usable APs are within MAX_WIFI_AGE_MS, no fresh scan
        // result is already cached, and the scan cooldown has elapsed, initiate a fresh scan and
        // wait briefly on the lookup worker thread so stationary devices break stale-scan loops
        // without hammering WifiManager in 0-1 AP environments.
        long nowElapsedMs = SystemClock.elapsedRealtime();
        long lastAttemptMs = sLastScanAttemptElapsedMs.get();
        if (Looper.myLooper() != Looper.getMainLooper()
                && BeaconDbRequestBuilder.shouldTriggerBlockingWifiScan(
                        out, nowElapsedMs, lastAttemptMs, FRESH_SCAN_AGE_MS)) {
            sLastScanAttemptElapsedMs.set(nowElapsedMs);
            List<WifiObservation> refreshed = triggerAndAwaitScan(context, wm);
            sLastScanAttemptElapsedMs.set(SystemClock.elapsedRealtime());
            if (!refreshed.isEmpty()) {
                return refreshed;
            }
            return out;
        }

        if (!BeaconDbRequestBuilder.hasFreshWifiScan(out, FRESH_SCAN_AGE_MS)
                && BeaconDbRequestBuilder.isScanCooldownElapsed(
                        nowElapsedMs, lastAttemptMs, FRESH_SCAN_AGE_MS)) {
            sLastScanAttemptElapsedMs.set(nowElapsedMs);
            try {
                wm.startScan();
            } catch (SecurityException ignored) {
                // Best-effort refresh; proceed with available observations.
            }
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static List<WifiObservation> triggerAndAwaitScan(Context context, WifiManager wm) {
        CountDownLatch latch = new CountDownLatch(1);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (intent != null
                        && WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction())) {
                    latch.countDown();
                }
            }
        };
        boolean registered = false;
        try {
            // SCAN_RESULTS_AVAILABLE_ACTION is a protected broadcast from system_server (UID 1000),
            // which can always deliver to RECEIVER_NOT_EXPORTED receivers.
            context.registerReceiver(
                    receiver,
                    new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                    Context.RECEIVER_NOT_EXPORTED);
            registered = true;
            if (!wm.startScan()) {
                return Collections.emptyList();
            }
            latch.await(WIFI_SCAN_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Collections.emptyList();
        } catch (RuntimeException ignored) {
            return Collections.emptyList();
        } finally {
            if (registered) {
                try {
                    context.unregisterReceiver(receiver);
                } catch (RuntimeException ignored) {
                }
            }
        }
        return readWifiScanResults(wm);
    }

    private static List<WifiObservation> readWifiScanResults(WifiManager wm) {
        List<ScanResult> results;
        try {
            results = wm.getScanResults();
        } catch (SecurityException e) {
            return Collections.emptyList();
        }
        long nowMs = SystemClock.elapsedRealtime();
        List<WifiObservation> out = new ArrayList<>();
        if (results != null) {
            for (ScanResult sr : results) {
                if (sr == null) {
                    continue;
                }
                long scanTimeMs = sr.timestamp / 1000L;
                long ageMs = Math.max(0L, nowMs - scanTimeMs);
                String ssid = extractSsid(sr);
                out.add(new WifiObservation(sr.BSSID, ssid, sr.level, ageMs));
            }
        }
        return out;
    }

    private static String extractSsid(ScanResult sr) {
        WifiSsid wifiSsid = sr.getWifiSsid();
        if (wifiSsid == null) {
            return null;
        }
        byte[] bytes = wifiSsid.getBytes();
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static List<CellObservation> collectCells(Context context) {
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);
        if (tm == null) {
            return Collections.emptyList();
        }
        List<CellInfo> infos;
        try {
            infos = tm.getAllCellInfo();
        } catch (SecurityException e) {
            return Collections.emptyList();
        }
        if (infos == null || infos.isEmpty()) {
            return Collections.emptyList();
        }
        List<CellObservation> out = new ArrayList<>(infos.size());
        for (CellInfo ci : infos) {
            CellObservation obs = convertCell(ci);
            if (obs != null) {
                out.add(obs);
            }
        }
        return out;
    }

    private static CellObservation convertCell(CellInfo ci) {
        if (ci instanceof CellInfoLte) {
            CellInfoLte lte = (CellInfoLte) ci;
            CellIdentityLte id = lte.getCellIdentity();
            int mcc = parseIntOrInvalid(id.getMccString());
            int mnc = parseIntOrInvalid(id.getMncString());
            return new CellObservation(
                    CellObservation.RADIO_LTE,
                    mcc,
                    mnc,
                    id.getTac(),
                    id.getCi(),
                    extractDbm(lte.getCellSignalStrength()),
                    ci.isRegistered());
        } else if (ci instanceof CellInfoNr) {
            CellInfoNr nr = (CellInfoNr) ci;
            if (!(nr.getCellIdentity() instanceof CellIdentityNr)) {
                return null;
            }
            CellIdentityNr id = (CellIdentityNr) nr.getCellIdentity();
            int mcc = parseIntOrInvalid(id.getMccString());
            int mnc = parseIntOrInvalid(id.getMncString());
            return new CellObservation(
                    CellObservation.RADIO_NR,
                    mcc,
                    mnc,
                    id.getTac(),
                    id.getNci(),
                    extractDbm(nr.getCellSignalStrength()),
                    ci.isRegistered());
        } else if (ci instanceof CellInfoWcdma) {
            CellInfoWcdma wcdma = (CellInfoWcdma) ci;
            CellIdentityWcdma id = wcdma.getCellIdentity();
            int mcc = parseIntOrInvalid(id.getMccString());
            int mnc = parseIntOrInvalid(id.getMncString());
            return new CellObservation(
                    CellObservation.RADIO_WCDMA,
                    mcc,
                    mnc,
                    id.getLac(),
                    id.getCid(),
                    extractDbm(wcdma.getCellSignalStrength()),
                    ci.isRegistered());
        } else if (ci instanceof CellInfoGsm) {
            CellInfoGsm gsm = (CellInfoGsm) ci;
            CellIdentityGsm id = gsm.getCellIdentity();
            int mcc = parseIntOrInvalid(id.getMccString());
            int mnc = parseIntOrInvalid(id.getMncString());
            return new CellObservation(
                    CellObservation.RADIO_GSM,
                    mcc,
                    mnc,
                    id.getLac(),
                    id.getCid(),
                    extractDbm(gsm.getCellSignalStrength()),
                    ci.isRegistered());
        }
        return null;
    }

    private static int parseIntOrInvalid(String s) {
        if (s == null || s.isEmpty()) {
            return -1;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Integer extractDbm(CellSignalStrength ss) {
        if (ss == null) {
            return null;
        }
        int dbm = ss.getDbm();
        return dbm == CellInfo.UNAVAILABLE ? null : dbm;
    }
}
