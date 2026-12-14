// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.touch;

/**
 * Plain-Java encodings and timer logic for stock OxygenOS touch modes (host-testable).
 * Every constant and encoding is verified against CPH2771_17.0.1.200EX01; see
 * review/touchmodes-spec-2026-12-14.md.
 */
final class TouchNodeLogic {
    private TouchNodeLogic() {}

    /** Stock auto-off timeout for waterproof pouch, rain touch and underwater modes (12 h). */
    static final long AUTO_OFF_DURATION_MS = 43_200_000L;
    static final long NO_DEADLINE = -1L;

    /** BatteryManager.BATTERY_PLUGGED_* bit values (duplicated so core has no Android dep). */
    static final int PLUGGED_AC = 1;
    static final int PLUGGED_USB = 2;
    static final int PLUGGED_WIRELESS = 4;

    /** Stock WindowStateExtImpl.setEdgeTouchNode(boolean) payloads for node 8. */
    static final String IME_EDGE_SHOWING_CMD = "mod para_V2 set_ime_showing:1";
    static final String IME_EDGE_HIDDEN_CMD = "mod para_V2 set_ime_showing:0";

    /** Stock EffectTouchService / vnd_touch_scene_config_main.xml scene key for node 188. */
    static final String IME_EFFECT_SCENE_PKG = "oplus.inputting_method";

    /** Returns the stock node 8 command for soft keyboard (IME) visibility. */
    static String edgeImeShowingCommand(boolean visible) {
        return visible ? IME_EDGE_SHOWING_CMD : IME_EDGE_HIDDEN_CMD;
    }

    /**
     * Stock OplusEdgeTouchManagerService.updateRotation(int) -> node 5 (oplus_tp_direction):
     * ROTATION_0 (0) -> "0", ROTATION_90 (1) -> "1", ROTATION_180 (2) -> "0",
     * ROTATION_270 (3) -> "2". Returns null for unknown rotation values.
     */
    static String panelDirectionForRotation(int rotation) {
        switch (rotation) {
            case 0:
            case 2:
                return "0";
            case 1:
                return "1";
            case 3:
                return "2";
            default:
                return null;
        }
    }

    /**
     * Stock SmartTouchPreferenceController / SmartTouchUtils:
     * Settings.Global "smart_touch_value" is a 2-char binary string "BM":
     * char 0 = waterproof pouch (bag), char 1 = screen protector (membrane).
     */
    static String smartTouchEncode(boolean bag, boolean membrane) {
        return (bag ? "1" : "0") + (membrane ? "1" : "0");
    }

    static boolean smartTouchBagEnabled(String raw) {
        return isValidSmartTouchBits(raw) && raw.charAt(0) == '1';
    }

    static boolean smartTouchMembraneEnabled(String raw) {
        return isValidSmartTouchBits(raw) && raw.charAt(1) == '1';
    }

    /** Clears bit 0 (waterproof pouch), preserving bit 1 (screen protector). */
    static String smartTouchClearBag(String raw) {
        return smartTouchEncode(false, smartTouchMembraneEnabled(raw));
    }

    /**
     * Encodes "00".."11" into the decimal string written to node 179 (diaphragm_touch):
     * "0", "1", "2", or "3". Invalid or null input maps to "0".
     */
    static String smartTouchNodeValue(String raw) {
        if (!isValidSmartTouchBits(raw)) {
            return "0";
        }
        return Integer.toString(Integer.parseInt(raw, 2));
    }

    static boolean isValidSmartTouchBits(String raw) {
        if (raw == null || raw.length() != 2) {
            return false;
        }
        char c0 = raw.charAt(0);
        char c1 = raw.charAt(1);
        return (c0 == '0' || c0 == '1') && (c1 == '0' || c1 == '1');
    }

    /**
     * Stock OplusEdgeTouchManagerService.touchNodeRequest(Intent) -> nodes 10 (charge_detect)
     * and 11 (wireless_charge_detect). Returns {wired, wireless} as 0 or 1.
     */
    static int[] chargerNodesForPlugged(int plugged) {
        if ((plugged & (PLUGGED_AC | PLUGGED_USB)) != 0) {
            return new int[] {1, 0};
        }
        if ((plugged & PLUGGED_WIRELESS) != 0) {
            return new int[] {0, 1};
        }
        return new int[] {0, 0};
    }

    /**
     * Stock OplusGestureEngineService.writeNodeForReclining(float) -> node 171 (reclining_mode):
     * String.valueOf((int) values[0]).
     */
    static String recliningNodeValue(float sensorValue) {
        return Integer.toString((int) sensorValue);
    }

    /**
     * Returns true when a stored epoch-ms deadline has passed. A missing deadline
     * ({@link #NO_DEADLINE}) is not expired (stock re-arms a fresh 12 h alarm).
     */
    static boolean isDeadlineExpired(long nowMs, long deadlineMs) {
        return deadlineMs != NO_DEADLINE && nowMs >= deadlineMs;
    }

    /** Returns the stored deadline if set, or nowMs + AUTO_OFF_DURATION_MS if missing. */
    static long effectiveDeadline(long nowMs, long storedDeadlineMs) {
        return storedDeadlineMs == NO_DEADLINE ? nowMs + AUTO_OFF_DURATION_MS : storedDeadlineMs;
    }
}
