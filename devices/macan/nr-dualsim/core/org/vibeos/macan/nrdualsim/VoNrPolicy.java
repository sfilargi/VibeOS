// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.nrdualsim;

/**
 * Pure-Java VoNR switch policy reproducing stock {@code OplusVoNrSwitcher} /
 * {@code OplusVoNrSwitchBase}.
 */
public final class VoNrPolicy {
    private VoNrPolicy() {}

    /** Persisted values for Settings.Global {@code oplus_vonr_switch_setting<subId>}. */
    public static final int SETTING_UNSET = -1;
    public static final int SETTING_AUTO_OFF = 0;
    public static final int SETTING_AUTO_ON = 1;
    public static final int SETTING_USER_OFF = 2;
    public static final int SETTING_USER_ON = 3;

    public static final class Decision {
        public final boolean enabled;
        public final int settingState;
        public final boolean visible;

        public Decision(boolean enabled, int settingState, boolean visible) {
            this.enabled = enabled;
            this.settingState = settingState;
            this.visible = visible;
        }
    }

    /**
     * Resolves effective VoNR state for a subscription.
     *
     * @param carrierVisible     {@code vonr_setting_visibility_bool} from CarrierConfig (which
     *                           already folds stock {@code vo5g_visible}).
     * @param carrierEnabled     {@code vonr_enabled_bool} if explicitly configured, else null.
     * @param propVonrStatus     fallback from {@code ro.oplus.radio.vonr_status == 1}.
     * @param persistedSetting   value of {@code Settings.Global oplus_vonr_switch_setting<subId>}.
     * @param aospSubPropEnabled value of SubscriptionProperty {@code nr_advanced_calling_enabled}
     *                           ({@code -1} if unset, {@code 0} off, {@code 1} on).
     */
    public static Decision resolve(boolean carrierVisible, Boolean carrierEnabled,
            boolean propVonrStatus, int persistedSetting, int aospSubPropEnabled) {
        boolean defaultEnabled = (carrierEnabled != null) ? carrierEnabled : propVonrStatus;

        if (!carrierVisible) {
            return new Decision(defaultEnabled,
                    defaultEnabled ? SETTING_AUTO_ON : SETTING_AUTO_OFF,
                    false);
        }

        if (persistedSetting == SETTING_USER_OFF) {
            return new Decision(false, SETTING_USER_OFF, true);
        }
        if (persistedSetting == SETTING_USER_ON) {
            return new Decision(true, SETTING_USER_ON, true);
        }

        // If user toggled via standard AOSP SIM settings before our app observed it,
        // respect that explicit subscription property when persistedSetting is unset.
        if (persistedSetting == SETTING_UNSET && (aospSubPropEnabled == 0 || aospSubPropEnabled == 1)) {
            boolean enabled = (aospSubPropEnabled == 1);
            return new Decision(enabled,
                    enabled ? SETTING_AUTO_ON : SETTING_AUTO_OFF,
                    true);
        }

        return new Decision(defaultEnabled,
                defaultEnabled ? SETTING_AUTO_ON : SETTING_AUTO_OFF,
                true);
    }

    /** State written to {@code oplus_vonr_switch_setting<subId>} on an explicit user toggle. */
    public static int forUserToggle(boolean userEnabled) {
        return userEnabled ? SETTING_USER_ON : SETTING_USER_OFF;
    }
}
