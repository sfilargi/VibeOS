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
