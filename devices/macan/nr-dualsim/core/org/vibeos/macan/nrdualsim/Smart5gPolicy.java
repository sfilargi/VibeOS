// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Pure-Java Smart 5G policy: stock carrier visibility/default resolution plus real
 * EN-DC power management (driven via {@code IQtiRadio.enableEndc}) replacing the
 * excluded OBrain/RUS cloud stack.
 */
public final class Smart5gPolicy {
    private Smart5gPolicy() {}

    public static final int SWITCH_UNSET = -1;
    public static final int SWITCH_OFF = 0;
    public static final int SWITCH_ON = 1;

    /** Matches android.os.PowerManager.THERMAL_STATUS_MODERATE. */
    public static final int THERMAL_STATUS_MODERATE = 2;

    /** Throughput threshold (bytes/sec) above which screen-off downloads keep EN-DC enabled (~1 Mbps). */
    public static final long HIGH_THROUGHPUT_BYTES_PER_SEC = 128L * 1024L;

    /** Delay after screen-off before measuring actual screen-off throughput. */
    public static final long SCREEN_OFF_INITIAL_SAMPLE_MS = 5_000L;

    /** Follow-up delay while an active screen-off transfer keeps EN-DC enabled. */
    public static final long SCREEN_OFF_FOLLOWUP_SAMPLE_MS = 30_000L;

    /**
     * Tracks mobile throughput specifically across screen-off windows (never reusing a prior
     * screen-on average). Returns the next recheck delay in ms, or 0 when idle and no further
     * polling is needed.
     */
    public static final class ScreenOffThroughputMonitor {
        private long mBaselineBytes = -1L;
        private long mBaselineTimeMs = 0L;
        private long mLastBytesPerSec = 0L;
        private boolean mSamplePending = false;

        /** Captures a fresh baseline at screen-off and returns the initial sample delay (5 s). */
        public long onScreenOff(long totalBytes, long nowMs) {
            mBaselineBytes = (totalBytes >= 0L) ? totalBytes : -1L;
            mBaselineTimeMs = nowMs;
            mSamplePending = true;
            return SCREEN_OFF_INITIAL_SAMPLE_MS;
        }

        /** Cancels screen-off sampling state when the screen turns back on. */
        public void onScreenOn() {
            mBaselineBytes = -1L;
            mBaselineTimeMs = 0L;
            mLastBytesPerSec = 0L;
            mSamplePending = false;
        }

        /**
         * Measures throughput since the last screen-off baseline. Returns
         * {@link #SCREEN_OFF_FOLLOWUP_SAMPLE_MS} only while throughput remains at or above
         * {@link #HIGH_THROUGHPUT_BYTES_PER_SEC}, or {@code 0L} once idle.
         */
        public long onSampleWindowElapsed(long totalBytes, long nowMs) {
            if (totalBytes >= 0L && mBaselineBytes >= 0L && nowMs > mBaselineTimeMs) {
                long deltaBytes = Math.max(0L, totalBytes - mBaselineBytes);
                long deltaMs = nowMs - mBaselineTimeMs;
                mLastBytesPerSec = (deltaBytes * 1000L) / deltaMs;
            } else {
                mLastBytesPerSec = 0L;
            }
            mBaselineBytes = (totalBytes >= 0L) ? totalBytes : -1L;
            mBaselineTimeMs = nowMs;
            mSamplePending = false;
            return (mLastBytesPerSec >= HIGH_THROUGHPUT_BYTES_PER_SEC)
                    ? SCREEN_OFF_FOLLOWUP_SAMPLE_MS : 0L;
        }

        /**
         * Effective throughput fed into {@link #shouldEnableEndc(EndcInput)}: holds EN-DC open
         * during the initial 5 s measurement window after screen-off so active background
         * transfers are not cut prematurely, then reflects the measured screen-off rate.
         */
        public long effectiveBytesPerSec() {
            return mSamplePending ? HIGH_THROUGHPUT_BYTES_PER_SEC : mLastBytesPerSec;
        }

        public long lastMeasuredBytesPerSec() {
            return mLastBytesPerSec;
        }

        public boolean isSamplePending() {
            return mSamplePending;
        }
    }

    public static final class EndcInput {
        public final boolean smart5gEnabled;
        public final boolean inVoiceCall;
        public final boolean batterySaverActive;
        public final int thermalStatus;
        public final boolean screenOn;
        public final long mobileBytesPerSec;

        public EndcInput(boolean smart5gEnabled, boolean inVoiceCall,
                boolean batterySaverActive, int thermalStatus,
                boolean screenOn, long mobileBytesPerSec) {
            this.smart5gEnabled = smart5gEnabled;
            this.inVoiceCall = inVoiceCall;
            this.batterySaverActive = batterySaverActive;
            this.thermalStatus = thermalStatus;
            this.screenOn = screenOn;
            this.mobileBytesPerSec = mobileBytesPerSec;
        }
    }

    /** Stock carrier config {@code smart5g_visible}: visible unless explicitly 0. */
    public static boolean isVisible(int carrierSmart5gVisible) {
        return carrierSmart5gVisible != 0;
    }

    /**
     * Resolves Smart 5G enabled state from persisted Settings.System value and carrier default
     * {@code smart5g_status} (stock global default is 1 = ON).
     */
    public static boolean resolveEnabled(int persistedSwitch, int carrierSmart5gStatus) {
        if (persistedSwitch == SWITCH_OFF) {
            return false;
        }
        if (persistedSwitch == SWITCH_ON) {
            return true;
        }
        return carrierSmart5gStatus != 0;
    }

    /**
     * Decides whether EN-DC should be enabled on the modem via {@code IQtiRadio.enableEndc}.
     * Always returns {@code true} when Smart 5G is OFF or during an active voice call.
     */
    public static boolean shouldEnableEndc(EndcInput in) {
        if (!in.smart5gEnabled) {
            return true;
        }
        if (in.inVoiceCall) {
            return true;
        }
        if (in.batterySaverActive) {
            return false;
        }
        if (in.thermalStatus >= THERMAL_STATUS_MODERATE) {
            return false;
        }
        if (!in.screenOn && in.mobileBytesPerSec < HIGH_THROUGHPUT_BYTES_PER_SEC) {
            return false;
        }
        return true;
    }
}
