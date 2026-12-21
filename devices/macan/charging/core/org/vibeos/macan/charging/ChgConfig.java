// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * Minimal {@code ICharger.setChgConfig} (tx 127) flag/payload builders for macan's
 * hardware charging-limit slot. Plain Java so host unit tests verify wire strings directly.
 */
final class ChgConfig {
    private ChgConfig() {}

    static final int SET_CHG_UP_LIMIT_VALUE = 5;
    static final int SET_CHG_UP_LIMIT_STATE = 14;

    static final int CALLER_BATTERY = 2;
    static final int SLOT_REGULAR = 1;

    /** Flag 5: "4++<hold>+<level>+1+<level>". */
    static String regularHold(boolean hold, int level) {
        return "4++" + (hold ? 1 : 0) + "+" + level + "+" + SLOT_REGULAR + "+" + level;
    }

    /** Flag 14: persistent limit "2++<switch>+<level>". */
    static String chgUpLimitState(int sw, int level) {
        return "2++" + sw + "+" + level;
    }
}
