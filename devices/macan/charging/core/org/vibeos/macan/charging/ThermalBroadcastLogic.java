// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

/**
 * Pure-Java state machine for stock's thermal broadcasts (W2.11, spec
 * thermal-w211-spec-2026-12-14.md §4):
 * <ul>
 * <li>{@code oplus.intent.action.THERMAL_LEVEL_CHANGE} (stock Battery.apk
 *     {@code ThermalControlUtils.w1}, called from {@code com.oplus.thermalcontrol.m.j}):
 *     emitted when the raw horae level {@code D} changes while policy is enabled, with
 *     extras {@code thermallevel} (int), {@code currenttemperature} (int, whole °C),
 *     and {@code cpuheatcontribution} (int, parsed from horae code 6 {@code heatInfo}
 *     JSON {@code cpu.keyVal}, defaulting to 0).</li>
 * <li>{@code oplus.intent.action.THERMAL_THROTTLING_PW} (stock Battery.apk
 *     {@code rb/g.java} {@code FrameInsertControl}): emitted on transitions of
 *     {@code disFrameInsert == 1} with extra {@code ThermalThrottling} ({@code "1"} or
 *     {@code "0"}), deduplicated from initial state {@code -1}.</li>
 * </ul>
 * Both broadcasts are guarded by {@code oplus.permission.OPLUS_COMPONENT_SAFE}.
 */
final class ThermalBroadcastLogic {
    static final String ACTION_THERMAL_LEVEL_CHANGE =
            "oplus.intent.action.THERMAL_LEVEL_CHANGE";
    static final String EXTRA_THERMAL_LEVEL = "thermallevel";
    static final String EXTRA_CURRENT_TEMPERATURE = "currenttemperature";
    static final String EXTRA_CPU_HEAT_CONTRIBUTION = "cpuheatcontribution";

    static final String ACTION_THERMAL_THROTTLING_PW =
            "oplus.intent.action.THERMAL_THROTTLING_PW";
    static final String EXTRA_THERMAL_THROTTLING = "ThermalThrottling";
    static final String VALUE_THROTTLING_ON = "1";
    static final String VALUE_THROTTLING_OFF = "0";

    static final String PERMISSION_OPLUS_COMPONENT_SAFE =
            "oplus.permission.OPLUS_COMPONENT_SAFE";

    interface Host {
        void sendThermalLevelChange(int level, int tempC, int cpuHeatContribution);
        void sendThermalThrottlingPw(String state);
    }

    private final Host mHost;
    private boolean mHasLevel;
    private int mLastLevel;
    private int mLastFrameInsertState = -1;

    ThermalBroadcastLogic(Host host) {
        mHost = host;
    }

    /** Stock y0.java:156 + m.java:498: (int) ((tempMilliC * 1.0d) / 1000.0d). */
    static int milliCToWholeC(int tempMilliC) {
        return (int) ((tempMilliC * 1.0d) / 1000.0d);
    }

    /**
     * Called when horae reports a raw level D and shell temperature (in m°C), optionally
     * with code 6's JSON heat-source payload. Emits THERMAL_LEVEL_CHANGE only on level
     * changes while thermal policy is enabled (matching stock m.java:502-507).
     */
    void onLevel(boolean policyEnabled, int level, int tempMilliC, String heatInfo) {
        if (mHasLevel && level == mLastLevel) {
            return;
        }
        mHasLevel = true;
        mLastLevel = level;
        if (!policyEnabled) {
            return;
        }
        int tempC = milliCToWholeC(tempMilliC);
        int cpuHeat = parseCpuHeatContribution(heatInfo);
        mHost.sendThermalLevelChange(level, tempC, cpuHeat);
    }

    /**
     * Called on every policy evaluation with the selected row's {@code disFrameInsert}.
     * Matches stock FrameInsertControl (rb/g.java:38-50, 79, 115-121): sends "1" when
     * enabled and disFrameInsert == 1, otherwise "0", deduplicated from initial -1.
     */
    void onPolicy(boolean policyEnabled, int disFrameInsert) {
        boolean throttled = policyEnabled && disFrameInsert == 1;
        int next = throttled ? 1 : 0;
        if (next == mLastFrameInsertState) {
            return;
        }
        mLastFrameInsertState = next;
        mHost.sendThermalThrottlingPw(throttled ? VALUE_THROTTLING_ON : VALUE_THROTTLING_OFF);
    }

    /**
     * Extracts {@code root.getJSONObject("cpu").getInt("keyVal")} from horae code 6's
     * JSON string (stock lb/b.java:186-190), returning 0 on null, empty, missing, or
     * malformed input. Pure Java so host unit tests run without org.json.
     */
    static int parseCpuHeatContribution(String json) {
        if (json == null || json.isEmpty()) {
            return 0;
        }
        JsonCursor c = new JsonCursor(json);
        if (!c.expect('{')) {
            return 0;
        }
        while (c.hasMore()) {
            c.skipWs();
            if (c.peek() == '}') {
                return 0;
            }
            String key = c.readString();
            if (key == null || !c.expect(':')) {
                return 0;
            }
            if ("cpu".equals(key)) {
                return readKeyValInt(c);
            }
            if (!c.skipValue()) {
                return 0;
            }
            c.skipWs();
            if (c.peek() == ',') {
                c.pos++;
            } else if (c.peek() == '}') {
                return 0;
            } else {
                return 0;
            }
        }
        return 0;
    }

    private static int readKeyValInt(JsonCursor c) {
        if (!c.expect('{')) {
            return 0;
        }
        while (c.hasMore()) {
            c.skipWs();
            if (c.peek() == '}') {
                return 0;
            }
            String key = c.readString();
            if (key == null || !c.expect(':')) {
                return 0;
            }
            if ("keyVal".equals(key)) {
                Integer v = c.readInt();
                return v == null ? 0 : v;
            }
            if (!c.skipValue()) {
                return 0;
            }
            c.skipWs();
            if (c.peek() == ',') {
                c.pos++;
            } else if (c.peek() == '}') {
                return 0;
            } else {
                return 0;
            }
        }
        return 0;
    }

    private static final class JsonCursor {
        final String s;
        final int len;
        int pos;

        JsonCursor(String s) {
            this.s = s;
            this.len = s.length();
        }

        boolean hasMore() {
            return pos < len;
        }

        void skipWs() {
            while (pos < len) {
                char ch = s.charAt(pos);
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        char peek() {
            return pos < len ? s.charAt(pos) : '\0';
        }

        boolean expect(char want) {
            skipWs();
            if (pos < len && s.charAt(pos) == want) {
                pos++;
                return true;
            }
            return false;
        }

        String readString() {
            skipWs();
            if (pos >= len || s.charAt(pos) != '"') {
                return null;
            }
            pos++;
            StringBuilder sb = new StringBuilder();
            while (pos < len) {
                char ch = s.charAt(pos++);
                if (ch == '"') {
                    return sb.toString();
                }
                if (ch == '\\') {
                    if (pos >= len) {
                        return null;
                    }
                    char esc = s.charAt(pos++);
                    if (esc == 'u') {
                        if (pos + 4 > len) {
                            return null;
                        }
                        try {
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                        } catch (NumberFormatException e) {
                            return null;
                        }
                    } else {
                        sb.append(esc);
                    }
                } else {
                    sb.append(ch);
                }
            }
            return null;
        }

        Integer readInt() {
            skipWs();
            int start = pos;
            if (pos < len && s.charAt(pos) == '-') {
                pos++;
            }
            int digitsStart = pos;
            while (pos < len && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                pos++;
            }
            if (pos == digitsStart) {
                return null;
            }
            // Reject trailing fraction/exponent or garbage (stock getInt requires numeric).
            if (pos < len) {
                char next = s.charAt(pos);
                if (next == '.' || next == 'e' || next == 'E') {
                    return null;
                }
            }
            try {
                return Integer.parseInt(s.substring(start, pos));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        boolean skipValue() {
            skipWs();
            if (pos >= len) {
                return false;
            }
            char ch = s.charAt(pos);
            if (ch == '"') {
                return readString() != null;
            }
            if (ch == '{' || ch == '[') {
                char close = ch == '{' ? '}' : ']';
                pos++;
                int depth = 1;
                while (pos < len && depth > 0) {
                    char c = s.charAt(pos);
                    if (c == '"') {
                        if (readString() == null) {
                            return false;
                        }
                    } else if (c == ch) {
                        depth++;
                        pos++;
                    } else if (c == close) {
                        depth--;
                        pos++;
                    } else {
                        pos++;
                    }
                }
                return depth == 0;
            }
            int start = pos;
            while (pos < len) {
                char c = s.charAt(pos);
                if (c == ',' || c == '}' || c == ']' || c == ' '
                        || c == '\t' || c == '\n' || c == '\r') {
                    break;
                }
                pos++;
            }
            return pos > start;
        }
    }
}
