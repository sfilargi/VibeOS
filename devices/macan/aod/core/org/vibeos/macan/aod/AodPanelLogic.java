// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.aod;

/**
 * Pure state machine driving macan's panel AOD light mode and auto-brightness mode through
 * IDisplayPanelFeature, matching stock OplusPowerManagerHelper, OplusOSAodManager,
 * SmoothTransitionController and DisplayPowerController.
 *
 * Host-tested without Android dependencies (see tests/).
 */
public final class AodPanelLogic {
    /** OMMDP_AOD_LIGHT_MODE (SetDisplayPanelAod, _IOW('o', 0x08, 4)). */
    public static final int FEATURE_AOD_LIGHT_MODE = 7;
    /** qcom,mdss-dsi-aod-high-mode-command: DBV 0x03da (986, ~50 nit). */
    public static final int AOD_LIGHT_BRIGHT = 0;
    /** qcom,mdss-dsi-aod-low-mode-command: DBV 0x01b9 (441, ~10 nit). */
    public static final int AOD_LIGHT_DARK = 1;

    /** OMMDP_LONGRUI_AOD (SetDisplayLongruiAOD): 0 = classic AOD (ON -> OFF -> DOZE). */
    public static final int FEATURE_LONGRUI_AOD = 217;
    public static final int LONGRUI_CLASSIC_AOD = 0;

    /** OMMDP_AUTO_BRIGHTNESS: 0 = manual, 1 = auto. */
    public static final int FEATURE_AUTO_BRIGHTNESS = 245;

    /** Vendor QSH sensor type and stringType (odm/etc/sensor/config/lux_aod.json: 12/50 lux). */
    public static final int SENSOR_TYPE_LUX_AOD = 33171032;
    public static final String SENSOR_STRING_TYPE_LUX_AOD = "qti.sensor.lux_aod";

    /** Stock OplusPowerManagerHelper.handleLightSensorEvent debounce after initial apply. */
    public static final long LIGHT_DEBOUNCE_MS = 500L;

    // Matches android.view.Display.STATE_* constants so this class stays plain Java.
    public static final int DISPLAY_STATE_UNKNOWN = 0;
    public static final int DISPLAY_STATE_OFF = 1;
    public static final int DISPLAY_STATE_ON = 2;
    public static final int DISPLAY_STATE_DOZE = 3;
    public static final int DISPLAY_STATE_DOZE_SUSPEND = 4;

    public interface PanelSink {
        void setPanelFeature(int featureId, int value);
        void setLuxAodSensorEnabled(boolean enabled);
    }

    public interface Scheduler {
        void schedule(Runnable action, long delayMs);
        void cancel(Runnable action);
    }

    private final PanelSink mSink;
    private final Scheduler mScheduler;

    private boolean mInDoze;
    private boolean mInitialApplied;
    private int mLastWrittenAodMode = -1;
    private int mPendingAodMode = -1;
    private int mLastAutoBrightnessMode = -1;

    private final Runnable mApplyPendingRunnable = new Runnable() {
        @Override
        public void run() {
            int mode = mPendingAodMode;
            mPendingAodMode = -1;
            if (mInDoze && mode >= 0) {
                applyAodModeLocked(mode);
            }
        }
    };

    public AodPanelLogic(PanelSink sink, Scheduler scheduler) {
        mSink = sink;
        mScheduler = scheduler;
    }

    public static boolean isDozeState(int displayState) {
        return displayState == DISPLAY_STATE_DOZE || displayState == DISPLAY_STATE_DOZE_SUSPEND;
    }

    /** Maps qti.sensor.lux_aod event values[0] (1.0=bright, 0.0=dark) to panel feature id 7. */
    public static int mapLuxAodValueToPanelMode(float sensorValue) {
        return sensorValue >= 0.5f ? AOD_LIGHT_BRIGHT : AOD_LIGHT_DARK;
    }

    /** Initializes panel features at boot: classic Longrui AOD and auto-brightness mode. */
    public void onBoot(boolean autoBrightnessEnabled) {
        mSink.setPanelFeature(FEATURE_LONGRUI_AOD, LONGRUI_CLASSIC_AOD);
        onAutoBrightnessSettingChanged(autoBrightnessEnabled);
    }

    /** Syncs Settings.System.SCREEN_BRIGHTNESS_MODE -> IDisplayPanelFeature id 245. */
    public void onAutoBrightnessSettingChanged(boolean enabled) {
        int mode = enabled ? 1 : 0;
        if (mode != mLastAutoBrightnessMode) {
            mLastAutoBrightnessMode = mode;
            mSink.setPanelFeature(FEATURE_AUTO_BRIGHTNESS, mode);
        }
    }

    /** Tracks Display.DEFAULT_DISPLAY state transitions. */
    public void onDisplayStateChanged(int displayState) {
        boolean nowDoze = isDozeState(displayState);
        if (nowDoze && !mInDoze) {
            mInDoze = true;
            mInitialApplied = false;
            mLastWrittenAodMode = -1;
            cancelPending();
            mSink.setLuxAodSensorEnabled(true);
        } else if (!nowDoze && mInDoze) {
            mInDoze = false;
            mInitialApplied = false;
            mLastWrittenAodMode = -1;
            cancelPending();
            mSink.setLuxAodSensorEnabled(false);
        }
    }

    /** Handles qti.sensor.lux_aod event while dozing (immediate first apply, 500 ms debounce). */
    public void onLuxAodEvent(float sensorValue) {
        // Stock OplusOSAodManager.setAODLightMode: never write id 7 while display is OFF/ON.
        if (!mInDoze) {
            return;
        }
        int targetMode = mapLuxAodValueToPanelMode(sensorValue);
        if (!mInitialApplied) {
            cancelPending();
            mInitialApplied = true;
            applyAodModeLocked(targetMode);
            return;
        }
        if (targetMode == mLastWrittenAodMode) {
            // Reverted back to current mode within debounce window; cancel pending switch.
            cancelPending();
            return;
        }
        if (targetMode == mPendingAodMode) {
            return;
        }
        cancelPending();
        mPendingAodMode = targetMode;
        mScheduler.schedule(mApplyPendingRunnable, LIGHT_DEBOUNCE_MS);
    }

    public boolean isInDoze() {
        return mInDoze;
    }

    private void cancelPending() {
        if (mPendingAodMode >= 0) {
            mScheduler.cancel(mApplyPendingRunnable);
            mPendingAodMode = -1;
        }
    }

    private void applyAodModeLocked(int mode) {
        if (mode != mLastWrittenAodMode) {
            mLastWrittenAodMode = mode;
            mSink.setPanelFeature(FEATURE_AOD_LIGHT_MODE, mode);
        }
    }
}
