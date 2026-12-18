// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.database.ContentObserver;
import android.location.Location;
import android.location.LocationManager;
import android.location.provider.LocationProviderBase;
import android.location.provider.ProviderProperties;
import android.location.provider.ProviderRequest;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.vibeos.location.network.core.BeaconDbClient;
import org.vibeos.location.network.core.BeaconDbFix;
import org.vibeos.location.network.core.NetworkLocationNative;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * AOSP {@link LocationProviderBase} implementation for {@link LocationManager#NETWORK_PROVIDER}
 * backed by BeaconDB's lookup-only geolocate API.
 *
 * <p>Off by default: when the user's setting ({@link SettingsKeys#KEY_ENABLED}) is off, calls
 * {@link #setAllowed(boolean) setAllowed(false)} so {@code LocationManagerService} marks
 * {@code NETWORK_PROVIDER} disabled and clients fall back cleanly to GPS without hanging.
 *
 * <p>Privacy: never logs coordinates, BSSIDs, SSIDs, or cell IDs; never writes cache to disk;
 * never submits measurements.
 */
final class BeaconDbLocationProvider extends LocationProviderBase {
    static final String TAG = "VibeOSNetworkLocation";

    private static final ProviderProperties PROPERTIES = new ProviderProperties.Builder()
            .setHasNetworkRequirement(true)
            .setHasCellRequirement(true)
            .setHasSatelliteRequirement(false)
            .setHasMonetaryCost(false)
            .setHasAltitudeSupport(false)
            .setHasSpeedSupport(false)
            .setHasBearingSupport(false)
            .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
            .setAccuracy(ProviderProperties.ACCURACY_COARSE)
            .build();

    private final Object mLock = new Object();
    private final Context mContext;
    private final NetworkLocationNative.NativeLocationCache mCache;
    private final NetworkLocationNative.NativeRateLimiter mRateLimiter;
    private final BeaconDbClient mClient;
    private final ScheduledExecutorService mExecutor;
    private final ContentObserver mSettingObserver;

    private ProviderRequest mRequest = ProviderRequest.EMPTY_REQUEST;
    @Nullable private ScheduledFuture<?> mScheduledTask;
    private boolean mStarted;
    private int mLastHttpStatus;
    private long mLastLookupElapsedMs;

    BeaconDbLocationProvider(Context context) {
        super(context, TAG, PROPERTIES);
        mContext = context;
        mCache = new NetworkLocationNative.NativeLocationCache(SystemClock::elapsedRealtime);
        mRateLimiter = new NetworkLocationNative.NativeRateLimiter(SystemClock::elapsedRealtime);
        mClient = new BeaconDbClient();
        mExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "BeaconDbLookup");
            t.setDaemon(true);
            return t;
        });
        mSettingObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                syncEnabledState();
            }
        };
        // Set initial allowed state before LocationManagerService receives onInitialize().
        setAllowed(SettingsKeys.isEnabled(context));
    }

    void start() {
        synchronized (mLock) {
            if (mStarted) {
                return;
            }
            mStarted = true;
        }
        mContext.getContentResolver().registerContentObserver(
                SettingsKeys.enabledUri(), false, mSettingObserver);
        syncEnabledState();
    }

    void stop() {
        boolean wasStarted;
        synchronized (mLock) {
            wasStarted = mStarted;
            mStarted = false;
            mRequest = ProviderRequest.EMPTY_REQUEST;
            cancelScheduledLocked();
            mCache.clear();
        }
        if (wasStarted) {
            mContext.getContentResolver().unregisterContentObserver(mSettingObserver);
        }
        mExecutor.shutdownNow();
        mCache.close();
        mRateLimiter.close();
    }

    private void syncEnabledState() {
        boolean enabled = SettingsKeys.isEnabled(mContext);
        setAllowed(enabled);
        synchronized (mLock) {
            if (!enabled) {
                cancelScheduledLocked();
                mCache.clear();
                mLastHttpStatus = 0;
                mLastLookupElapsedMs = 0L;
            } else if (mRequest.isActive()) {
                scheduleLocked(0L);
            }
        }
    }

    @Override
    public void onSetRequest(@NonNull ProviderRequest request) {
        synchronized (mLock) {
            mRequest = request;
            cancelScheduledLocked();
            if (mStarted && request.isActive() && isAllowed()) {
                scheduleLocked(0L);
            }
        }
    }

    @Override
    public void onFlush(@NonNull OnFlushCompleteCallback callback) {
        callback.onFlushComplete();
    }

    @Override
    public void onSendExtraCommand(@NonNull String command, @Nullable Bundle extras) {
        // No extra commands supported.
    }

    private void scheduleLocked(long delayMs) {
        cancelScheduledLocked();
        if (!mStarted || !mRequest.isActive() || !isAllowed() || mExecutor.isShutdown()) {
            return;
        }
        mScheduledTask = mExecutor.schedule(this::runLookup, Math.max(0L, delayMs),
                TimeUnit.MILLISECONDS);
    }

    private void cancelScheduledLocked() {
        if (mScheduledTask != null) {
            mScheduledTask.cancel(false);
            mScheduledTask = null;
        }
    }

    private void runLookup() {
        long requestedIntervalMs;
        synchronized (mLock) {
            if (!mStarted || !mRequest.isActive() || !isAllowed()) {
                return;
            }
            requestedIntervalMs = mRequest.getIntervalMillis();
        }

        long nextDelayMs =
                Math.max(requestedIntervalMs, NetworkLocationNative.DEFAULT_MIN_INTERVAL_MS);
        try {
            if (!hasInternetConnectivity()) {
                return;
            }

            RadioCollector.Snapshot snap = RadioCollector.collect(mContext);
            try (NetworkLocationNative.FilteredQuery query =
                    NetworkLocationNative.filter(snap.wifi, snap.cells)) {
                if (!query.isQueryable()) {
                    return;
                }

                NetworkLocationNative.LookupResult cached;
                synchronized (mLock) {
                    if (!mStarted || !isAllowed()) {
                        return;
                    }
                    cached = mCache.lookup(query);
                }
                if (cached.hit) {
                    if (cached.fix != null && isAllowed()) {
                        reportLocation(buildLocation(cached.fix));
                    }
                    return;
                }

                if (!mRateLimiter.tryAcquire()) {
                    long waitMs = mRateLimiter.remainingDelayMs();
                    nextDelayMs = Math.max(nextDelayMs, waitMs);
                    return;
                }

                String json = NetworkLocationNative.buildJson(query);
                if (json == null) {
                    return;
                }

                BeaconDbClient.Response resp = mClient.geolocate(json);
                BeaconDbFix fixToReport = null;
                synchronized (mLock) {
                    if (!mStarted || !isAllowed()) {
                        return;
                    }
                    mLastHttpStatus = resp.httpStatus;
                    mLastLookupElapsedMs = SystemClock.elapsedRealtime();

                    if (resp.httpStatus == 200 && resp.fix != null) {
                        mRateLimiter.recordNormalResponse();
                        mCache.putPositive(query, resp.fix);
                        fixToReport = resp.fix;
                    } else if (resp.isNotFound()) {
                        mRateLimiter.recordNormalResponse();
                        mCache.putNegative(query);
                    } else if (resp.isBackoffRequired()) {
                        mRateLimiter.recordServerBackoff(resp.retryAfter);
                        nextDelayMs = Math.max(nextDelayMs, mRateLimiter.remainingDelayMs());
                        Log.w(TAG, "geolocate backoff: http " + resp.httpStatus);
                    } else {
                        Log.w(TAG, "geolocate failed: http " + resp.httpStatus);
                    }
                }
                if (fixToReport != null && isAllowed()) {
                    reportLocation(buildLocation(fixToReport));
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "geolocate I/O error: " + e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            Log.w(TAG, "geolocate error: " + e.getClass().getSimpleName());
        } finally {
            synchronized (mLock) {
                if (mStarted && mRequest.isActive() && isAllowed()) {
                    scheduleLocked(nextDelayMs);
                }
            }
        }
    }

    private boolean hasInternetConnectivity() {
        ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
        if (cm == null) {
            return false;
        }
        Network active = cm.getActiveNetwork();
        if (active == null) {
            return false;
        }
        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private static Location buildLocation(BeaconDbFix fix) {
        Location loc = new Location(LocationManager.NETWORK_PROVIDER);
        loc.setLatitude(fix.latitude);
        loc.setLongitude(fix.longitude);
        loc.setAccuracy(fix.accuracyMeters);
        loc.setTime(System.currentTimeMillis());
        loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        return loc;
    }

    void dump(PrintWriter pw) {
        synchronized (mLock) {
            pw.println("VibeOSNetworkLocation (BeaconDB, lookup-only):");
            pw.println("  allowed: " + isAllowed());
            pw.println("  request active: " + mRequest.isActive()
                    + ", intervalMs: " + (mRequest.isActive() ? mRequest.getIntervalMillis() : -1)
                    + ", quality: " + mRequest.getQuality());
            pw.println("  cache entries: " + mCache.size());
            pw.println("  rate limit recent10m: " + mRateLimiter.recentRequestCount()
                    + ", remainingDelayMs: " + mRateLimiter.remainingDelayMs());
            long ageMs = mLastLookupElapsedMs > 0
                    ? Math.max(0L, SystemClock.elapsedRealtime() - mLastLookupElapsedMs) : -1L;
            pw.println("  last http status: " + mLastHttpStatus + ", last lookup ageMs: " + ageMs);
        }
    }
}
