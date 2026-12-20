/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/android/hardware/vibrator/CompositePrimitive.h>
#include <aidl/android/hardware/vibrator/Effect.h>
#include <aidl/android/hardware/vibrator/EffectStrength.h>

#include <cstddef>
#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

namespace vibeos::macan::haptics {

using aidl::android::hardware::vibrator::CompositePrimitive;
using aidl::android::hardware::vibrator::Effect;
using aidl::android::hardware::vibrator::EffectStrength;

/**
 * Single waveform entry parsed from stock /system_ext/etc/vibrator/effect_waveform.xml
 * (and effect_waveform_override.xml) for the macan Awinic AW8697/AW86927 LRA.
 */
struct WaveformEntry {
    int32_t effectId = -1;
    int32_t waveformId = -1;
    int32_t durationMs = 0;
    bool isRtp = false;
    std::string usage;
    std::string desc;
};

/**
 * Hardware waveform table for macan's linear resonant actuator.
 *
 * Parses the stock OnePlus effect_waveform.xml + effect_waveform_override.xml
 * data tables (matching decompiled stock WaveformEffectParser.java) and maps
 * standard AOSP AIDL Effect / CompositePrimitive values to stock effect IDs
 * (derived from decompiled stock OplusHapticFeedbackVibrationProvider.java,
 * VibrationEffectConvertor.java, and Telecom.apk n2/a.java).
 */
class WaveformTable {
  public:
    // Verified from stock /odm/etc/devices_config/devices_config.json (170 Hz nominal f0).
    static constexpr float kResonantFrequencyHz = 170.0f;

    // Effective motor drive voltage (vmax) bounds from stock VibrationSettingsExtImpl.java
    // and OplusVibratorManager.setVmax (700..2400 mV, 100-unit step rounding).
    static constexpr int32_t kMinVmax = 700;
    static constexpr int32_t kMaxVmax = 2400;
    static constexpr int32_t kVmaxStep = 100;

    // Stock PrebakedCompleteEffectVibratorStep.java rule: RAM clicks <= 66 ms finish
    // naturally in hardware without being clipped by linearMotorVibratorOff().
    static constexpr int32_t kShortEffectCompleteThresholdMs = 66;

    static constexpr const char* kDefaultConfigDir = "/system_ext/etc/vibrator";
    static constexpr const char* kBaseXmlName = "effect_waveform.xml";
    static constexpr const char* kOverrideXmlName = "effect_waveform_override.xml";

    /**
     * Loads effect_waveform.xml and (if present) effect_waveform_override.xml from dir.
     * Override entries replace base entries with the same effect_id.
     * Returns true iff effect_waveform.xml opened and yielded at least one entry.
     */
    bool loadFromDir(const std::string& dir);

    /** Parses a single XML file into this table, overwriting existing effect_id keys. */
    bool parseXmlFile(const std::string& path);

    /** Parses XML text directly (used by unit tests and parseXmlFile). */
    bool parseXmlString(const std::string& xml);

    /** Looks up a raw stock effect_id, or nullptr if absent. */
    const WaveformEntry* getByEffectId(int32_t effectId) const;

    /** Maps a standard AOSP Effect to its stock macan waveform entry, or nullptr if unsupported. */
    const WaveformEntry* resolveEffect(Effect effect, bool isIme = false) const;

    /**
     * Maps a standard AOSP CompositePrimitive to its stock macan waveform entry.
     * Returns nullptr for NOOP (zero-duration delay-only primitive) and unsupported primitives.
     */
    const WaveformEntry* resolvePrimitive(CompositePrimitive primitive, bool isIme = false) const;

    /** Returns every AOSP Effect currently backed by an entry in the loaded table. */
    std::vector<Effect> getSupportedEffects() const;

    /**
     * Returns every AOSP CompositePrimitive supported by the loaded table.
     * Includes NOOP whenever at least one real primitive is loaded.
     */
    std::vector<CompositePrimitive> getSupportedPrimitives() const;

    /** Maps AOSP EffectStrength (LIGHT/MEDIUM/STRONG) to motor vmax (800/1600/2400). */
    static int32_t effectStrengthToVmax(EffectStrength strength);

    /**
     * Maps a normalized scale in [0.0, 1.0] to motor vmax.
     * Returns 0 for scale <= 0.0f; linearly maps (0.0f, 1.0f] across [kMinVmax, kMaxVmax].
     */
    static int32_t scaleToVmax(float scale);

    /** Rounds vmax to nearest 100 within [0, kMaxVmax] (matching stock OplusVibratorManager). */
    static int32_t roundVmaxStep(int32_t vmax);

    /** Maps AOSP IVibrator.setAmplitude (0.0, 1.0] to 100-step rounded vmax in [700, 2400]. */
    static int32_t amplitudeToVmax(float amplitude);

    size_t size() const { return mEntries.size(); }
    const std::string& loadedDir() const { return mLoadedDir; }

  private:
    static int32_t effectToStockId(Effect effect, bool isIme);
    static int32_t primitiveToStockId(CompositePrimitive primitive, bool isIme);

    std::unordered_map<int32_t, WaveformEntry> mEntries;
    std::string mLoadedDir;
};

}  // namespace vibeos::macan::haptics
