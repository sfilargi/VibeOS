// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.charging;

import java.io.IOException;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/**
 * The final high-temperature step's settings, from the stock odm file the Battery app's
 * ThermalManager reads (sys_high_temp_protect_<project>.xml). Elements that are absent or
 * not positive keep TM's built-in defaults: shutdown at 75.0 °C, 15 s countdown, on.
 */
final class HighTempConfig {
    static final HighTempConfig DEFAULTS = new HighTempConfig(true, 750, 15);

    final boolean shutdownSwitch;
    /** Battery temperature in 0.1 °C. */
    final int shutdownTemp;
    final int shutdownSeconds;

    HighTempConfig(boolean shutdownSwitch, int shutdownTemp, int shutdownSeconds) {
        this.shutdownSwitch = shutdownSwitch;
        this.shutdownTemp = shutdownTemp;
        this.shutdownSeconds = shutdownSeconds;
    }

    static HighTempConfig parse(XmlPullParser p) throws XmlPullParserException, IOException {
        boolean sw = DEFAULTS.shutdownSwitch;
        int temp = DEFAULTS.shutdownTemp;
        int secs = DEFAULTS.shutdownSeconds;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev != XmlPullParser.START_TAG) {
                continue;
            }
            switch (p.getName()) {
                case "HighTemperatureShutdownSwitch":
                    sw = Boolean.parseBoolean(p.nextText().trim());
                    break;
                case "HighTemperatureProtectShutDown":
                    temp = positive(p.nextText(), temp);
                    break;
                case "HighTemperatureShutdownUpdateTime":
                    secs = positive(p.nextText(), secs);
                    break;
                default:
                    break;
            }
        }
        return new HighTempConfig(sw, temp, secs);
    }

    private static int positive(String s, int fallback) {
        try {
            int v = Integer.parseInt(s.trim());
            return v > 0 ? v : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
