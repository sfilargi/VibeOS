// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * Custom charging limit: what the stored settings mean.
 *
 * <p>Keys regular_charge_protection_switch_state and regular_charge_protection_open_power_level
 * (Settings.System, user 0). Stock defaults them to off and 90 (80 if the switch is on, x8/k
 * constructor). VibeOS defaults them to on at 80 % (owner decision 2026-12-14): a missing key
 * means the default, written once at start, never over a value that is there.
 */
final class ChargeLimit {
    /** What Settings returns for a missing key when asked with this default. */
    static final int MISSING = -1;

    static final int DEFAULT_SWITCH = 1;
    static final int DEFAULT_LEVEL = 80;

    /** RegularChargePowerLevelPicker: 80..100 in steps of 5, 80 at the start. */
    static final int MIN = 80;
    static final int MAX = 100;
    static final int STEP = 5;
    /** The picker's fallback position for a level below MIN (h(90)). */
    static final int PICKER_FALLBACK = 90;

    private ChargeLimit() {}

    /**
     * The switch: the stored value, or the default when it is missing. Smart charging and the
     * limit exclude each other (t6/n M3, c4), so a missing switch stays off if Smart charging
     * is already on: the default never overrides a choice the user made.
     */
    static int resolveSwitch(int stored, boolean smartOn) {
        if (stored != MISSING) {
            return stored;
        }
        return smartOn ? 0 : DEFAULT_SWITCH;
    }

    /** The level: the stored value, or the default when it is missing. */
    static int resolveLevel(int stored) {
        return stored == MISSING ? DEFAULT_LEVEL : stored;
    }

    /** RegularChargePowerLevelPicker.i() and k(): the level the picker shows for a stored one. */
    static int pickerLevel(int stored) {
        int v = stored > MAX ? MAX : stored;
        v -= v % STEP;
        return v < MIN ? PICKER_FALLBACK : v;
    }

    /** RegularChargePowerLevelPicker.i(): the value it writes back, or MISSING for none. */
    static int pickerWriteBack(int stored) {
        if (stored > MAX) {
            return MAX;
        }
        if (stored < MIN) {
            return MIN;
        }
        return MISSING;
    }
}
