// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.haptics;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Plain-Java parser for stock {@code effect_waveform.xml} and {@code effect_waveform_override.xml}
 * using kxml2 so both host JUnit tests and the Settings app can validate and query waveform tables.
 */
public final class WaveformConfig {
    public static final class Entry {
        public final int effectId;
        public final int waveformId;
        public final long durationMs;
        public final boolean isRtp;
        public final String usage;
        public final String desc;

        public Entry(int effectId, int waveformId, long durationMs, boolean isRtp,
                String usage, String desc) {
            this.effectId = effectId;
            this.waveformId = waveformId;
            this.durationMs = durationMs;
            this.isRtp = isRtp;
            this.usage = usage;
            this.desc = desc;
        }
    }

    private final Map<Integer, Entry> mEffects = new HashMap<>();
    private final Map<String, Integer> mRingtoneEffects = new HashMap<>();
    private final Map<String, Integer> mRingtoneEffectsLower = new HashMap<>();

    public void parse(XmlPullParser parser) throws IOException, XmlPullParserException {
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("effect".equals(tag)) {
                    parseEffect(parser);
                } else if ("ringtone_effect".equals(tag)) {
                    parseRingtone(parser);
                }
            }
            event = parser.next();
        }
    }

    private void parseEffect(XmlPullParser parser) {
        String idStr = parser.getAttributeValue(null, "effect_id");
        String wfStr = parser.getAttributeValue(null, "waveform_id");
        String durStr = parser.getAttributeValue(null, "duration");
        String typeStr = parser.getAttributeValue(null, "type");
        String usage = parser.getAttributeValue(null, "usage");
        String desc = parser.getAttributeValue(null, "desc");
        if (idStr == null || wfStr == null || durStr == null) {
            return;
        }
        int effectId = Integer.parseInt(idStr.trim());
        int waveformId = Integer.parseInt(wfStr.trim());
        long durationMs = Long.parseLong(durStr.trim());
        boolean isRtp = "RTP".equalsIgnoreCase(typeStr != null ? typeStr.trim() : "");
        mEffects.put(effectId, new Entry(effectId, waveformId, durationMs, isRtp,
                usage != null ? usage : "", desc != null ? desc : ""));
    }

    private void parseRingtone(XmlPullParser parser) {
        String name = parser.getAttributeValue(null, "ringtone_name");
        String idStr = parser.getAttributeValue(null, "effect_id");
        if (name == null || name.isEmpty() || idStr == null) {
            return;
        }
        int effectId = Integer.parseInt(idStr.trim());
        mRingtoneEffects.put(name, effectId);
        mRingtoneEffectsLower.put(name.toLowerCase(Locale.ROOT), effectId);
    }

    public Entry getEffect(int effectId) {
        return mEffects.get(effectId);
    }

    public int effectCount() {
        return mEffects.size();
    }

    public int ringtoneMappingCount() {
        return mRingtoneEffects.size();
    }

    public int getRingtoneEffectId(String name) {
        if (name == null || name.isEmpty()) {
            return -1;
        }
        Integer exact = mRingtoneEffects.get(name);
        if (exact != null) {
            return exact;
        }
        Integer lower = mRingtoneEffectsLower.get(name.toLowerCase(Locale.ROOT));
        return lower != null ? lower : -1;
    }
}
