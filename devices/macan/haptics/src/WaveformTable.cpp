/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/WaveformTable.h"

#include <android-base/logging.h>

#include <algorithm>
#include <array>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <fstream>
#include <sstream>

namespace vibeos::macan::haptics {

namespace {

constexpr std::array<Effect, 12> kCandidateEffects = {
        Effect::CLICK,
        Effect::DOUBLE_CLICK,
        Effect::TICK,
        Effect::THUD,
        Effect::POP,
        Effect::HEAVY_CLICK,
        Effect::RINGTONE_1,
        Effect::RINGTONE_2,
        Effect::RINGTONE_3,
        Effect::RINGTONE_4,
        Effect::RINGTONE_5,
        Effect::TEXTURE_TICK,
};

constexpr std::array<CompositePrimitive, 8> kCandidatePrimitives = {
        CompositePrimitive::CLICK,
        CompositePrimitive::THUD,
        CompositePrimitive::SPIN,
        CompositePrimitive::QUICK_RISE,
        CompositePrimitive::SLOW_RISE,
        CompositePrimitive::QUICK_FALL,
        CompositePrimitive::LIGHT_TICK,
        CompositePrimitive::LOW_TICK,
};

std::string trim(const std::string& s) {
    size_t start = 0;
    while (start < s.size() && std::isspace(static_cast<unsigned char>(s[start]))) {
        ++start;
    }
    size_t end = s.size();
    while (end > start && std::isspace(static_cast<unsigned char>(s[end - 1]))) {
        --end;
    }
    return s.substr(start, end - start);
}

bool parseInt32(const std::string& s, int32_t* out) {
    std::string t = trim(s);
    if (t.empty()) {
        return false;
    }
    char* endPtr = nullptr;
    long val = std::strtol(t.c_str(), &endPtr, 10);
    if (endPtr == t.c_str() || *endPtr != '\0') {
        return false;
    }
    *out = static_cast<int32_t>(val);
    return true;
}

bool equalsIgnoreCase(const std::string& a, const char* b) {
    size_t i = 0;
    for (; i < a.size() && b[i] != '\0'; ++i) {
        if (std::toupper(static_cast<unsigned char>(a[i])) !=
            std::toupper(static_cast<unsigned char>(b[i]))) {
            return false;
        }
    }
    return i == a.size() && b[i] == '\0';
}

// Extracts XML attributes from a single <effect ... /> tag body.
bool extractAttribute(const std::string& tagBody, const std::string& attrName, std::string* out) {
    size_t pos = 0;
    while (pos < tagBody.size()) {
        // Skip whitespace.
        while (pos < tagBody.size() && std::isspace(static_cast<unsigned char>(tagBody[pos]))) {
            ++pos;
        }
        if (pos >= tagBody.size() || tagBody[pos] == '/' || tagBody[pos] == '>') {
            break;
        }
        size_t nameStart = pos;
        while (pos < tagBody.size() && tagBody[pos] != '=' &&
               !std::isspace(static_cast<unsigned char>(tagBody[pos])) && tagBody[pos] != '/' &&
               tagBody[pos] != '>') {
            ++pos;
        }
        std::string name = tagBody.substr(nameStart, pos - nameStart);
        while (pos < tagBody.size() && std::isspace(static_cast<unsigned char>(tagBody[pos]))) {
            ++pos;
        }
        if (pos >= tagBody.size() || tagBody[pos] != '=') {
            continue;
        }
        ++pos;  // skip '='
        while (pos < tagBody.size() && std::isspace(static_cast<unsigned char>(tagBody[pos]))) {
            ++pos;
        }
        if (pos >= tagBody.size() || (tagBody[pos] != '"' && tagBody[pos] != '\'')) {
            continue;
        }
        char quote = tagBody[pos++];
        size_t valStart = pos;
        while (pos < tagBody.size() && tagBody[pos] != quote) {
            ++pos;
        }
        std::string val = tagBody.substr(valStart, pos - valStart);
        if (pos < tagBody.size()) {
            ++pos;  // skip closing quote
        }
        if (name == attrName) {
            *out = std::move(val);
            return true;
        }
    }
    return false;
}

}  // namespace

bool WaveformTable::loadFromDir(const std::string& dir) {
    mEntries.clear();
    mLoadedDir.clear();

    const std::string basePath = dir + "/" + kBaseXmlName;
    if (!parseXmlFile(basePath)) {
        LOG(ERROR) << "Failed to load base waveform table: " << basePath;
        return false;
    }

    const std::string overridePath = dir + "/" + kOverrideXmlName;
    std::ifstream overrideCheck(overridePath);
    if (overrideCheck.good()) {
        overrideCheck.close();
        if (!parseXmlFile(overridePath)) {
            LOG(WARNING) << "Failed to parse waveform override table: " << overridePath;
        }
    }

    if (mEntries.empty()) {
        LOG(ERROR) << "Loaded 0 waveform entries from " << basePath;
        return false;
    }

    mLoadedDir = dir;
    LOG(INFO) << "Loaded " << mEntries.size() << " waveform entries from " << dir;
    return true;
}

bool WaveformTable::parseXmlFile(const std::string& path) {
    std::ifstream in(path);
    if (!in.is_open()) {
        return false;
    }
    std::ostringstream ss;
    ss << in.rdbuf();
    return parseXmlString(ss.str());
}

bool WaveformTable::parseXmlString(const std::string& xml) {
    size_t pos = 0;
    bool parsedAny = false;
    while (pos < xml.size()) {
        size_t open = xml.find('<', pos);
        if (open == std::string::npos) {
            break;
        }
        // Skip XML comments.
        if (xml.compare(open, 4, "<!--") == 0) {
            size_t closeComment = xml.find("-->", open + 4);
            if (closeComment == std::string::npos) {
                break;
            }
            pos = closeComment + 3;
            continue;
        }
        size_t close = xml.find('>', open + 1);
        if (close == std::string::npos) {
            break;
        }
        pos = close + 1;

        // Match strictly "<effect " or "<effect\t" (not "<effect_...").
        static constexpr const char kTag[] = "<effect";
        static constexpr size_t kTagLen = sizeof(kTag) - 1;
        if (close - open <= kTagLen || xml.compare(open, kTagLen, kTag) != 0 ||
            !std::isspace(static_cast<unsigned char>(xml[open + kTagLen]))) {
            continue;
        }

        std::string body = xml.substr(open + kTagLen, close - (open + kTagLen));
        std::string idStr, wfStr, durStr, typeStr, usageStr, descStr;
        if (!extractAttribute(body, "effect_id", &idStr) ||
            !extractAttribute(body, "waveform_id", &wfStr) ||
            !extractAttribute(body, "duration", &durStr)) {
            continue;
        }
        extractAttribute(body, "type", &typeStr);
        extractAttribute(body, "usage", &usageStr);
        extractAttribute(body, "desc", &descStr);

        int32_t effectId = -1;
        int32_t waveformId = -1;
        int32_t durationMs = 0;
        if (!parseInt32(idStr, &effectId) || !parseInt32(wfStr, &waveformId) ||
            !parseInt32(durStr, &durationMs) || effectId < 0 || waveformId < 0 || durationMs <= 0) {
            LOG(WARNING) << "Skipping malformed <effect> entry: effect_id=" << idStr;
            continue;
        }

        WaveformEntry entry;
        entry.effectId = effectId;
        entry.waveformId = waveformId;
        entry.durationMs = durationMs;
        entry.isRtp = equalsIgnoreCase(trim(typeStr), "RTP");
        entry.usage = std::move(usageStr);
        entry.desc = std::move(descStr);
        mEntries[effectId] = std::move(entry);
        parsedAny = true;
    }
    return parsedAny;
}

const WaveformEntry* WaveformTable::getByEffectId(int32_t effectId) const {
    auto it = mEntries.find(effectId);
    return (it != mEntries.end()) ? &it->second : nullptr;
}

int32_t WaveformTable::effectToStockId(Effect effect, bool isIme) {
    // Stock mapping derived from decompiled OplusHapticFeedbackVibrationProvider.java,
    // VibrationEffectConvertor.java (IME transfer: 0/68->157, 1->158, 69->159 -> kernel-embedded
    // Awinic RTP keyboard arrays 110/111/112), Telecom.apk n2/a.java (ringtones 4..8),
    // and stock effect_waveform.xml SRAM waveforms (0, 1, 2, 10, 68, 69).
    switch (effect) {
        case Effect::CLICK:
            return isIme ? 157 : 0;  // wf 1 RAM 35ms (IME: wf 110 RTP 36ms)
        case Effect::DOUBLE_CLICK:
            return 3;  // wf 46 RTP 480ms (effect_moderate_short_vibrate_twice)
        case Effect::TICK:
            return isIme ? 157 : 68;  // wf 7 RAM 30ms (effect_customized_weak_granular)
        case Effect::THUD:
            return 2;  // wf 3 RAM 110ms (effect_moderate_short_vibrate_once)
        case Effect::POP:
            return isIme ? 159 : 69;  // wf 6 RAM 45ms (effect_customized_strong_granular)
        case Effect::HEAVY_CLICK:
            return isIme ? 158 : 1;  // wf 2 RAM 45ms (effect_weak_short_vibrate_once)
        case Effect::RINGTONE_1:
            return 4;  // wf 41 RTP 2760ms (Waltz)
        case Effect::RINGTONE_2:
            return 5;  // wf 42 RTP 2101ms (Syncopation)
        case Effect::RINGTONE_3:
            return 6;  // wf 43 RTP 3968ms (Heartbeat)
        case Effect::RINGTONE_4:
            return 7;  // wf 44 RTP 6000ms (Long)
        case Effect::RINGTONE_5:
            return 8;  // wf 45 RTP 4516ms (Volley)
        case Effect::TEXTURE_TICK:
            return isIme ? 157 : 10;  // wf 14 RAM 15ms (effect_other_small_scale)
        default:
            return -1;
    }
}

int32_t WaveformTable::primitiveToStockId(CompositePrimitive primitive, bool isIme) {
    // Maps all 8 non-NOOP AOSP primitives (VTS requires NOOP, CLICK, QUICK_RISE, SLOW_RISE,
    // QUICK_FALL, LIGHT_TICK, LOW_TICK; THUD and SPIN are optional) to macan's stock SRAM/RTP
    // waveforms from effect_waveform.xml.
    switch (primitive) {
        case CompositePrimitive::CLICK:
            return isIme ? 157 : 0;  // wf 1 RAM 35ms (IME: wf 110 RTP 36ms)
        case CompositePrimitive::THUD:
            return 2;  // wf 3 RAM 110ms (effect_moderate_short_vibrate_once)
        case CompositePrimitive::SPIN:
            return 53;  // wf 5 RAM 110ms (effect_customized_rush_left_to_right)
        case CompositePrimitive::QUICK_RISE:
            return 49;  // wf 4 RAM 80ms (effect_customized_three_dimension_touch)
        case CompositePrimitive::SLOW_RISE:
            return 74;  // wf 55 RTP 620ms (effect_customized_breathe_spread_out)
        case CompositePrimitive::QUICK_FALL:
            return isIme ? 159 : 69;  // wf 6 RAM 45ms (effect_customized_strong_granular)
        case CompositePrimitive::LIGHT_TICK:
            return isIme ? 157 : 68;  // wf 7 RAM 30ms (effect_customized_weak_granular)
        case CompositePrimitive::LOW_TICK:
            return isIme ? 157 : 10;  // wf 14 RAM 15ms (effect_other_small_scale)
        case CompositePrimitive::NOOP:
        default:
            return -1;
    }
}

const WaveformEntry* WaveformTable::resolveEffect(Effect effect, bool isIme) const {
    int32_t id = effectToStockId(effect, isIme);
    if (id < 0) {
        return nullptr;
    }
    const WaveformEntry* entry = getByEffectId(id);
    if (entry == nullptr && isIme) {
        // If an IME-specific RTP entry is absent in a trimmed test table, try non-IME ID.
        int32_t baseId = effectToStockId(effect, false);
        if (baseId >= 0) {
            return getByEffectId(baseId);
        }
    }
    return entry;
}

const WaveformEntry* WaveformTable::resolvePrimitive(CompositePrimitive primitive,
                                                     bool isIme) const {
    int32_t id = primitiveToStockId(primitive, isIme);
    if (id < 0) {
        return nullptr;
    }
    const WaveformEntry* entry = getByEffectId(id);
    if (entry == nullptr && isIme) {
        int32_t baseId = primitiveToStockId(primitive, false);
        if (baseId >= 0) {
            return getByEffectId(baseId);
        }
    }
    return entry;
}

std::vector<Effect> WaveformTable::getSupportedEffects() const {
    std::vector<Effect> out;
    out.reserve(kCandidateEffects.size());
    for (Effect effect : kCandidateEffects) {
        if (resolveEffect(effect, /*isIme=*/false) != nullptr) {
            out.push_back(effect);
        }
    }
    return out;
}

std::vector<CompositePrimitive> WaveformTable::getSupportedPrimitives() const {
    std::vector<CompositePrimitive> out;
    out.reserve(kCandidatePrimitives.size() + 1);
    for (CompositePrimitive prim : kCandidatePrimitives) {
        if (resolvePrimitive(prim, /*isIme=*/false) != nullptr) {
            out.push_back(prim);
        }
    }
    if (!out.empty()) {
        out.insert(out.begin(), CompositePrimitive::NOOP);
    }
    return out;
}

int32_t WaveformTable::effectStrengthToVmax(EffectStrength strength) {
    // Stock VibrationEffectConvertor.convertEffectStrength(int):
    // LIGHT (0) -> 800, MEDIUM (1) -> 1600, STRONG (2) -> 2400.
    switch (strength) {
        case EffectStrength::LIGHT:
            return 800;
        case EffectStrength::MEDIUM:
            return 1600;
        case EffectStrength::STRONG:
            return kMaxVmax;
        default:
            return 1600;
    }
}

int32_t WaveformTable::scaleToVmax(float scale) {
    if (!(scale > 0.0f)) {
        return 0;
    }
    float clamped = std::min(scale, 1.0f);
    int32_t vmax = kMinVmax + static_cast<int32_t>(std::lround((kMaxVmax - kMinVmax) * clamped));
    return std::clamp(vmax, kMinVmax, kMaxVmax);
}

int32_t WaveformTable::roundVmaxStep(int32_t vmax) {
    int32_t clamped = std::clamp(vmax, 0, kMaxVmax);
    int32_t rounded = static_cast<int32_t>(std::lround(clamped / static_cast<float>(kVmaxStep))) *
                      kVmaxStep;
    return std::clamp(rounded, 0, kMaxVmax);
}

int32_t WaveformTable::amplitudeToVmax(float amplitude) {
    if (!(amplitude > 0.0f)) {
        return 0;
    }
    int32_t rounded = roundVmaxStep(scaleToVmax(amplitude));
    return std::clamp(rounded, kMinVmax, kMaxVmax);
}

}  // namespace vibeos::macan::haptics
