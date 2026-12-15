// SPDX-License-Identifier: Apache-2.0
package org.vibeos.location.network.core;

/**
 * Minimal, dependency-free parser for Ichnaea/BeaconDB {@code /v1/geolocate} responses:
 * {@code {"location":{"lat":...,"lng":...},"accuracy":...}}.
 *
 * <p>Validates coordinate ranges and finite positive accuracy; returns {@code null} on any
 * malformed or out-of-range response.
 */
public final class BeaconDbResponseParser {
    public static final float MIN_ACCURACY_METERS = 10.0f;
    public static final float MAX_ACCURACY_METERS = 1_000_000.0f;

    private BeaconDbResponseParser() {}

    public static BeaconDbFix parse(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        Parser p = new Parser(json);
        return p.parseRoot();
    }

    private static final class Parser {
        private final String s;
        private int pos;

        Parser(String s) {
            this.s = s;
        }

        BeaconDbFix parseRoot() {
            skipWs();
            if (!consume('{')) {
                return null;
            }
            Double lat = null;
            Double lng = null;
            Double accuracy = null;

            skipWs();
            if (peek() != '}') {
                while (true) {
                    String key = readString();
                    if (key == null) return null;
                    skipWs();
                    if (!consume(':')) return null;
                    skipWs();
                    if ("location".equals(key)) {
                        double[] coords = readLocationObject();
                        if (coords == null) return null;
                        lat = coords[0];
                        lng = coords[1];
                    } else if ("accuracy".equals(key)) {
                        Double v = readNumber();
                        if (v == null) return null;
                        accuracy = v;
                    } else {
                        if (!skipValue(0)) return null;
                    }
                    skipWs();
                    if (consume(',')) {
                        skipWs();
                        continue;
                    }
                    break;
                }
            }
            if (!consume('}')) {
                return null;
            }
            skipWs();
            if (pos != s.length()) {
                return null;
            }
            if (lat == null || lng == null || accuracy == null) {
                return null;
            }
            if (!Double.isFinite(lat) || lat < -90.0 || lat > 90.0) {
                return null;
            }
            if (!Double.isFinite(lng) || lng < -180.0 || lng > 180.0) {
                return null;
            }
            if (!Double.isFinite(accuracy) || accuracy <= 0.0) {
                return null;
            }
            float acc = (float) Math.max(MIN_ACCURACY_METERS,
                    Math.min(MAX_ACCURACY_METERS, accuracy));
            return new BeaconDbFix(lat, lng, acc);
        }

        private double[] readLocationObject() {
            if (!consume('{')) {
                return null;
            }
            Double lat = null;
            Double lng = null;
            skipWs();
            if (peek() != '}') {
                while (true) {
                    String key = readString();
                    if (key == null) return null;
                    skipWs();
                    if (!consume(':')) return null;
                    skipWs();
                    if ("lat".equals(key)) {
                        lat = readNumber();
                        if (lat == null) return null;
                    } else if ("lng".equals(key)) {
                        lng = readNumber();
                        if (lng == null) return null;
                    } else {
                        if (!skipValue(0)) return null;
                    }
                    skipWs();
                    if (consume(',')) {
                        skipWs();
                        continue;
                    }
                    break;
                }
            }
            if (!consume('}') || lat == null || lng == null) {
                return null;
            }
            return new double[] {lat, lng};
        }

        private String readString() {
            if (!consume('"')) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= s.length()) return null;
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"':
                        case '\\':
                        case '/':
                            sb.append(esc);
                            break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > s.length()) return null;
                            try {
                                int cp = Integer.parseInt(s.substring(pos, pos + 4), 16);
                                sb.append((char) cp);
                                pos += 4;
                            } catch (NumberFormatException e) {
                                return null;
                            }
                            break;
                        default:
                            return null;
                    }
                } else if (c < 0x20) {
                    return null;
                } else {
                    sb.append(c);
                }
            }
            return null;
        }

        private Double readNumber() {
            int start = pos;
            if (pos < s.length() && s.charAt(pos) == '-') {
                pos++;
            }
            if (pos >= s.length()) return null;
            if (s.charAt(pos) == '0') {
                pos++;
            } else if (s.charAt(pos) >= '1' && s.charAt(pos) <= '9') {
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
            } else {
                return null;
            }
            if (pos < s.length() && s.charAt(pos) == '.') {
                pos++;
                int fracStart = pos;
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
                if (pos == fracStart) return null;
            }
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                    pos++;
                }
                int expStart = pos;
                while (pos < s.length() && s.charAt(pos) >= '0' && s.charAt(pos) <= '9') {
                    pos++;
                }
                if (pos == expStart) return null;
            }
            try {
                return Double.parseDouble(s.substring(start, pos));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private boolean skipValue(int depth) {
            if (depth > 16) return false;
            skipWs();
            if (pos >= s.length()) return false;
            char c = s.charAt(pos);
            if (c == '"') {
                return readString() != null;
            } else if (c == '{') {
                pos++;
                skipWs();
                if (consume('}')) return true;
                while (true) {
                    if (readString() == null) return false;
                    skipWs();
                    if (!consume(':')) return false;
                    if (!skipValue(depth + 1)) return false;
                    skipWs();
                    if (consume(',')) {
                        skipWs();
                        continue;
                    }
                    return consume('}');
                }
            } else if (c == '[') {
                pos++;
                skipWs();
                if (consume(']')) return true;
                while (true) {
                    if (!skipValue(depth + 1)) return false;
                    skipWs();
                    if (consume(',')) {
                        skipWs();
                        continue;
                    }
                    return consume(']');
                }
            } else if (c == 't' && s.startsWith("true", pos)) {
                pos += 4;
                return true;
            } else if (c == 'f' && s.startsWith("false", pos)) {
                pos += 5;
                return true;
            } else if (c == 'n' && s.startsWith("null", pos)) {
                pos += 4;
                return true;
            } else {
                return readNumber() != null;
            }
        }

        private void skipWs() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private char peek() {
            return pos < s.length() ? s.charAt(pos) : '\0';
        }

        private boolean consume(char expected) {
            if (pos < s.length() && s.charAt(pos) == expected) {
                pos++;
                return true;
            }
            return false;
        }
    }
}
