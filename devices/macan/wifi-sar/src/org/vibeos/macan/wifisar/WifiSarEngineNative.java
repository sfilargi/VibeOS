// Copyright (C) 2026 The VibeOS Project
// SPDX-License-Identifier: Apache-2.0

package org.vibeos.macan.wifisar;

import java.lang.ref.Cleaner;
import java.lang.ref.Reference;

/**
 * Thin JNI wrapper owning a native Rust {@code WifiSarEngine} handle
 * ({@code libvibeos_wifisar_jni}).
 *
 * <p>Follows the {@code System.loadLibrary} pattern in
 * {@code packages/modules/NpuManager/service/java/com/android/server/npumanager/NpuAllocator.java}
 * and the {@code AutoCloseable} + {@link Cleaner} native-handle ownership pattern in
 * {@code frameworks/base/core/java/android/hardware/hid/HidFmqSession.java}.
 */
final class WifiSarEngineNative implements AutoCloseable {
    static final int CALL_STATE_IDLE = 0;
    static final int DATA_ACTIVITY_NONE = 0;
    static final int NR_STATE_NONE = 0;

    static {
        System.loadLibrary("vibeos_wifisar_jni");
    }

    private static final Cleaner sCleaner = Cleaner.create();

    private static final class CleanupAction implements Runnable {
        private final long mHandle;

        CleanupAction(long handle) {
            mHandle = handle;
        }

        @Override
        public void run() {
            nativeDestroy(mHandle);
        }
    }

    private final Cleaner.Cleanable mCleanable;
    private long mNativeHandle;

    WifiSarEngineNative() {
        long handle = nativeCreateMacanDefault();
        if (handle == 0L) {
            throw new IllegalStateException("Failed to create native WifiSarEngine");
        }
        mNativeHandle = handle;
        mCleanable = sCleaner.register(this, new CleanupAction(handle));
    }

    private long requireHandleLocked() {
        if (mNativeHandle == 0L) {
            throw new IllegalStateException("WifiSarEngineNative is closed");
        }
        return mNativeHandle;
    }

    @Override
    public void close() {
        synchronized (this) {
            mNativeHandle = 0L;
        }
        mCleanable.clean();
    }

    synchronized boolean setCountryCode(String countryCode) {
        try {
            return nativeSetCountryCode(requireHandleLocked(), countryCode);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setSettingsHeadSar(boolean active) {
        try {
            return nativeSetSettingsHeadSar(requireHandleLocked(), active);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setAudioManagerHeadSar(boolean active) {
        try {
            return nativeSetAudioManagerHeadSar(requireHandleLocked(), active);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setCallState(int callState) {
        try {
            return nativeSetCallState(requireHandleLocked(), callState);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setDataActivity(int direction) {
        try {
            return nativeSetDataActivity(requireHandleLocked(), direction);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setNrState(int nrState) {
        try {
            return nativeSetNrState(requireHandleLocked(), nrState);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setWifiEnabled(boolean enabled) {
        try {
            return nativeSetWifiEnabled(requireHandleLocked(), enabled);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setStaState(boolean connected, int freqMHz) {
        try {
            return nativeSetStaState(requireHandleLocked(), connected, freqMHz);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setSoftApFrequencies(int[] freqsMHz) {
        try {
            return nativeSetSoftApFrequencies(requireHandleLocked(), freqsMHz);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setP2pState(boolean connected, int freqMHz) {
        try {
            return nativeSetP2pState(requireHandleLocked(), connected, freqMHz);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setBluetoothTxBroadcast(boolean transmitting) {
        try {
            return nativeSetBluetoothTxBroadcast(requireHandleLocked(), transmitting);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setBluetoothAdapterOn(boolean on) {
        try {
            return nativeSetBluetoothAdapterOn(requireHandleLocked(), on);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean setTestModeSarDisabled(boolean disabled) {
        try {
            return nativeSetTestModeSarDisabled(requireHandleLocked(), disabled);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized void setDcStatsAvailable(boolean available) {
        try {
            nativeSetDcStatsAvailable(requireHandleLocked(), available);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized void setDcTestConfig(boolean enabled, int dutyState) {
        try {
            nativeSetDcTestConfig(requireHandleLocked(), enabled, dutyState);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean onRadioStatsSample(
            long[] radioIds, long[] onTimesMs, long[] txTimesMs) {
        try {
            return nativeOnRadioStatsSample(
                    requireHandleLocked(), radioIds, onTimesMs, txTimesMs);
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean isWifi2g() {
        try {
            return nativeIsWifi2g(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized int getActive5gBandCode() {
        try {
            return nativeGetActive5gBandCode(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean isWifiSarActive() {
        try {
            return nativeIsWifiSarActive(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized boolean isDbsEnabled() {
        try {
            return nativeIsDbsEnabled(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized String computePropertyValue() {
        try {
            return nativeComputePropertyValue(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    synchronized String describeState() {
        try {
            return nativeDescribeState(requireHandleLocked());
        } finally {
            Reference.reachabilityFence(this);
        }
    }

    private static native long nativeCreateMacanDefault();

    private static native void nativeDestroy(long handle);

    private static native boolean nativeSetCountryCode(long handle, String countryCode);

    private static native boolean nativeSetSettingsHeadSar(long handle, boolean active);

    private static native boolean nativeSetAudioManagerHeadSar(long handle, boolean active);

    private static native boolean nativeSetCallState(long handle, int callState);

    private static native boolean nativeSetDataActivity(long handle, int direction);

    private static native boolean nativeSetNrState(long handle, int nrState);

    private static native boolean nativeSetWifiEnabled(long handle, boolean enabled);

    private static native boolean nativeSetStaState(long handle, boolean connected, int freqMHz);

    private static native boolean nativeSetSoftApFrequencies(long handle, int[] freqsMHz);

    private static native boolean nativeSetP2pState(long handle, boolean connected, int freqMHz);

    private static native boolean nativeSetBluetoothTxBroadcast(long handle, boolean transmitting);

    private static native boolean nativeSetBluetoothAdapterOn(long handle, boolean on);

    private static native boolean nativeSetTestModeSarDisabled(long handle, boolean disabled);

    private static native void nativeSetDcStatsAvailable(long handle, boolean available);

    private static native void nativeSetDcTestConfig(long handle, boolean enabled, int dutyState);

    private static native boolean nativeOnRadioStatsSample(
            long handle, long[] radioIds, long[] onTimesMs, long[] txTimesMs);

    private static native boolean nativeIsWifi2g(long handle);

    private static native int nativeGetActive5gBandCode(long handle);

    private static native boolean nativeIsWifiSarActive(long handle);

    private static native boolean nativeIsDbsEnabled(long handle);

    private static native String nativeComputePropertyValue(long handle);

    private static native String nativeDescribeState(long handle);
}
