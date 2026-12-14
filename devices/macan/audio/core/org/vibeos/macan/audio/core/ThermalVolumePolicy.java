// SPDX-License-Identifier: Apache-2.0
package org.vibeos.macan.audio.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Pure policy implementing stock OplusAtlasDecreaseVolumeforTemp (ro.oplus.audio.thermal_control=1):
 * lowers STREAM_MUSIC on the internal speaker when at maximum volume and Horae thermal level
 * meets or exceeds the configured threshold.
 *
 * Verified against stock OplusAtlasDecreaseVolumeforTemp DEX bytecode and
 * system_ext/etc/Multimedia_Daemon_List.xml:5921-5930.
 */
public final class ThermalVolumePolicy {
    public static final long STEP_INTERVAL_MS = 2_000L;

    public static final class Rule {
        public final int threshold;
        public final int degree;
        public final long cooldownSec;
        public final boolean enabled;

        public Rule(int threshold, int degree, long cooldownSec, boolean enabled) {
            this.threshold = threshold;
            this.degree = degree;
            this.cooldownSec = cooldownSec;
            this.enabled = enabled;
        }
    }

    public static final class TriggerPlan {
        public final int steps;
        public final long stepIntervalMs;
        public final boolean showNotification;

        public TriggerPlan(int steps, long stepIntervalMs, boolean showNotification) {
            this.steps = steps;
            this.stepIntervalMs = stepIntervalMs;
            this.showNotification = showNotification;
        }
    }

    /** Stock Multimedia_Daemon_List.xml <decrease-volume-for-temp> rules for CPH2771. */
    public static final Map<String, Rule> STOCK_APP_RULES;
    public static final Rule THERMAL_SAFETY_FALLBACK_RULE = new Rule(9, 1, 0L, true);

    static {
        Map<String, Rule> m = new HashMap<>();
        m.put("com.tencent.tmgp.sgame", new Rule(10, 2, 10_800L, true));
        m.put("com.mobile.legends", new Rule(10, 2, 10_800L, true));
        STOCK_APP_RULES = Collections.unmodifiableMap(m);
    }

    private final Map<String, Rule> mRules;
    private boolean mFirstTime = true;
    private long mLastTriggerMs = 0L;

    public ThermalVolumePolicy() {
        this(STOCK_APP_RULES);
    }

    public ThermalVolumePolicy(Map<String, Rule> rules) {
        mRules = rules;
    }

    /**
     * Evaluate a Horae thermal level update.
     *
     * @param thermalLevel Horae integer thermal level (0..N)
     * @param foregroundPackage currently visible foreground app package name (may be null)
     * @param thermalSafetyMode Settings.Secure.thermal_safety_mode == 1 (all-apps fallback)
     * @param isSpeakerOutput true iff STREAM_MUSIC routes to internal speaker (DEVICE_OUT_SPEAKER)
     * @param isAtMaxVolume true iff getStreamVolume(STREAM_MUSIC) == getStreamMaxVolume(STREAM_MUSIC)
     * @param nowElapsedMs SystemClock.elapsedRealtime()
     * @return TriggerPlan if volume should be lowered, or null otherwise
     */
    public TriggerPlan evaluate(
            int thermalLevel,
            String foregroundPackage,
            boolean thermalSafetyMode,
            boolean isSpeakerOutput,
            boolean isAtMaxVolume,
            long nowElapsedMs) {
        Rule rule = foregroundPackage != null ? mRules.get(foregroundPackage) : null;
        boolean matchedFallback = false;
        if (rule == null && thermalSafetyMode) {
            rule = THERMAL_SAFETY_FALLBACK_RULE;
            matchedFallback = true;
        }
        if (rule == null || !rule.enabled || rule.degree <= 0) {
            return null;
        }
        if (thermalLevel < rule.threshold) {
            return null;
        }
        if (!isSpeakerOutput || !isAtMaxVolume) {
            return null;
        }
        long cooldownMs = rule.cooldownSec * 1_000L;
        if (!mFirstTime && (nowElapsedMs - mLastTriggerMs) <= cooldownMs) {
            return null;
        }

        mFirstTime = false;
        mLastTriggerMs = nowElapsedMs;
        // Stock posts the user notification when not in thermal_safety_new_mode (mTheamalSafetyNewMode == 0).
        return new TriggerPlan(rule.degree, STEP_INTERVAL_MS, !matchedFallback);
    }
}
