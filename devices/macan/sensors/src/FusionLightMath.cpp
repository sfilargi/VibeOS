/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_sensors/FusionLightMath.h"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>
#include <map>

namespace vibeos::macan::sensors {
namespace {

// Minimal dependency-free JSON DOM parser for calibration profiles.
struct JsonValue {
    enum Type { kNull, kBool, kNumber, kString, kArray, kObject };
    Type type = kNull;
    bool boolVal = false;
    double numVal = 0.0;
    std::string strVal;
    std::vector<JsonValue> arrVal;
    std::map<std::string, JsonValue> objVal;

    const JsonValue* get(const std::string& key) const {
        if (type != kObject) return nullptr;
        auto it = objVal.find(key);
        return it == objVal.end() ? nullptr : &it->second;
    }

    bool asDouble(double* out) const {
        if (type == kNumber) {
            *out = numVal;
            return true;
        }
        if (type == kString && !strVal.empty()) {
            char* end = nullptr;
            double v = std::strtod(strVal.c_str(), &end);
            if (end != strVal.c_str() && std::isfinite(v)) {
                *out = v;
                return true;
            }
        }
        return false;
    }

    bool asInt(int32_t* out) const {
        double v = 0.0;
        if (!asDouble(&v)) return false;
        *out = static_cast<int32_t>(std::llround(v));
        return true;
    }

    bool asBool(bool* out) const {
        if (type == kBool) {
            *out = boolVal;
            return true;
        }
        if (type == kNumber) {
            *out = (numVal != 0.0);
            return true;
        }
        return false;
    }
};

class JsonParser {
public:
    explicit JsonParser(const std::string& s) : mSrc(s), mPos(0) {}

    bool parse(JsonValue* out) {
        skipWs();
        if (!parseValue(out)) return false;
        skipWs();
        return mPos == mSrc.size();
    }

private:
    void skipWs() {
        while (mPos < mSrc.size() && std::isspace(static_cast<unsigned char>(mSrc[mPos]))) {
            ++mPos;
        }
    }

    bool parseValue(JsonValue* out) {
        skipWs();
        if (mPos >= mSrc.size()) return false;
        char c = mSrc[mPos];
        if (c == '{') return parseObject(out);
        if (c == '[') return parseArray(out);
        if (c == '"') {
            out->type = JsonValue::kString;
            return parseString(&out->strVal);
        }
        if (c == 't' && mSrc.compare(mPos, 4, "true") == 0) {
            mPos += 4;
            out->type = JsonValue::kBool;
            out->boolVal = true;
            return true;
        }
        if (c == 'f' && mSrc.compare(mPos, 5, "false") == 0) {
            mPos += 5;
            out->type = JsonValue::kBool;
            out->boolVal = false;
            return true;
        }
        if (c == 'n' && mSrc.compare(mPos, 4, "null") == 0) {
            mPos += 4;
            out->type = JsonValue::kNull;
            return true;
        }
        if (c == '-' || std::isdigit(static_cast<unsigned char>(c))) {
            return parseNumber(out);
        }
        return false;
    }

    bool parseString(std::string* out) {
        if (mPos >= mSrc.size() || mSrc[mPos] != '"') return false;
        ++mPos;
        out->clear();
        while (mPos < mSrc.size()) {
            char c = mSrc[mPos++];
            if (c == '"') return true;
            if (c == '\\') {
                if (mPos >= mSrc.size()) return false;
                char esc = mSrc[mPos++];
                switch (esc) {
                    case '"': case '\\': case '/': out->push_back(esc); break;
                    case 'b': out->push_back('\b'); break;
                    case 'f': out->push_back('\f'); break;
                    case 'n': out->push_back('\n'); break;
                    case 'r': out->push_back('\r'); break;
                    case 't': out->push_back('\t'); break;
                    case 'u':
                        if (mPos + 4 > mSrc.size()) return false;
                        mPos += 4;
                        out->push_back('?');
                        break;
                    default:
                        return false;
                }
            } else {
                out->push_back(c);
            }
        }
        return false;
    }

    bool parseNumber(JsonValue* out) {
        const char* start = mSrc.c_str() + mPos;
        char* end = nullptr;
        double val = std::strtod(start, &end);
        if (end == start || !std::isfinite(val)) return false;
        mPos = static_cast<size_t>(end - mSrc.c_str());
        out->type = JsonValue::kNumber;
        out->numVal = val;
        return true;
    }

    bool parseArray(JsonValue* out) {
        if (mPos >= mSrc.size() || mSrc[mPos] != '[') return false;
        ++mPos;
        out->type = JsonValue::kArray;
        out->arrVal.clear();
        skipWs();
        if (mPos < mSrc.size() && mSrc[mPos] == ']') {
            ++mPos;
            return true;
        }
        while (true) {
            JsonValue elem;
            if (!parseValue(&elem)) return false;
            out->arrVal.push_back(std::move(elem));
            skipWs();
            if (mPos >= mSrc.size()) return false;
            if (mSrc[mPos] == ']') {
                ++mPos;
                return true;
            }
            if (mSrc[mPos] != ',') return false;
            ++mPos;
        }
    }

    bool parseObject(JsonValue* out) {
        if (mPos >= mSrc.size() || mSrc[mPos] != '{') return false;
        ++mPos;
        out->type = JsonValue::kObject;
        out->objVal.clear();
        skipWs();
        if (mPos < mSrc.size() && mSrc[mPos] == '}') {
            ++mPos;
            return true;
        }
        while (true) {
            skipWs();
            std::string key;
            if (!parseString(&key)) return false;
            skipWs();
            if (mPos >= mSrc.size() || mSrc[mPos] != ':') return false;
            ++mPos;
            JsonValue val;
            if (!parseValue(&val)) return false;
            out->objVal[std::move(key)] = std::move(val);
            skipWs();
            if (mPos >= mSrc.size()) return false;
            if (mSrc[mPos] == '}') {
                ++mPos;
                return true;
            }
            if (mSrc[mPos] != ',') return false;
            ++mPos;
        }
    }

    const std::string& mSrc;
    size_t mPos;
};

bool readDoubleField(const JsonValue& obj, const char* key, double* out) {
    const JsonValue* v = obj.get(key);
    return v != nullptr && v->asDouble(out);
}

bool readIntField(const JsonValue& obj, const char* key, int32_t* out) {
    const JsonValue* v = obj.get(key);
    return v != nullptr && v->asInt(out);
}

bool parseLuxCoeffEntry(const JsonValue& obj, double out[4]) {
    return readDoubleField(obj, "ChannelR", &out[0]) &&
           readDoubleField(obj, "ChannelG", &out[1]) &&
           readDoubleField(obj, "ChannelB", &out[2]) &&
           readDoubleField(obj, "ChannelC", &out[3]);
}

bool parseTier(const JsonValue& root, const char* prefix, FusionLightTier* tier) {
    std::string p(prefix);

    const JsonValue* golden = root.get(p + "Golden");
    if (!golden || golden->type != JsonValue::kArray || golden->arrVal.size() < 4) return false;
    for (size_t i = 0; i < 4; ++i) {
        const JsonValue& e = golden->arrVal[i];
        int32_t ch = static_cast<int32_t>(i);
        readIntField(e, "Channel", &ch);
        if (ch < 0 || ch >= 4) return false;
        if (!readDoubleField(e, "RGolden", &tier->golden[ch][0]) ||
            !readDoubleField(e, "GGolden", &tier->golden[ch][1]) ||
            !readDoubleField(e, "BGolden", &tier->golden[ch][2]) ||
            !readDoubleField(e, "WGolden", &tier->golden[ch][3])) {
            return false;
        }
    }

    const JsonValue* grey = root.get(p + "GreyScale");
    if (!grey || grey->type != JsonValue::kArray || grey->arrVal.size() < 4) return false;
    for (size_t i = 0; i < 4; ++i) {
        const JsonValue& e = grey->arrVal[i];
        int32_t ch = static_cast<int32_t>(i);
        readIntField(e, "Channel", &ch);
        if (ch < 0 || ch >= 4) return false;
        if (!readDoubleField(e, "RGreyscale", &tier->greyScale[ch][0]) ||
            !readDoubleField(e, "GGreyscale", &tier->greyScale[ch][1]) ||
            !readDoubleField(e, "BGreyscale", &tier->greyScale[ch][2])) {
            return false;
        }
    }

    static const char* kParamKeys[4] = {"RParameters", "GParameters", "BParameters", "CParameters"};
    for (int ch = 0; ch < 4; ++ch) {
        const JsonValue* arr = root.get(p + kParamKeys[ch]);
        if (!arr || arr->type != JsonValue::kArray || arr->arrVal.size() < 4) return false;
        for (size_t i = 0; i < 4; ++i) {
            const JsonValue& e = arr->arrVal[i];
            int32_t col = static_cast<int32_t>(i);
            readIntField(e, "Color", &col);
            if (col < 0 || col >= 4) return false;
            if (!readDoubleField(e, "Parameter0", &tier->params[ch][col][0]) ||
                !readDoubleField(e, "Parameter1", &tier->params[ch][col][1]) ||
                !readDoubleField(e, "Parameter2", &tier->params[ch][col][2]) ||
                !readDoubleField(e, "Parameter3", &tier->params[ch][col][3])) {
                return false;
            }
        }
    }

    static const char* kLuxKeys[3] = {"LuxCoeffLIR", "LuxCoeffHIR", "LuxCoeffSuperHIR"};
    for (int band = 0; band < 3; ++band) {
        const JsonValue* arr = root.get(p + kLuxKeys[band]);
        if (!arr || arr->type != JsonValue::kArray || arr->arrVal.empty()) return false;
        if (!parseLuxCoeffEntry(arr->arrVal[0], tier->luxCoeff[band])) return false;
    }

    static const char* kCctKeys[2] = {"CCTCoeffLIR", "CCTCoeffHIR"};
    bool allCctOk = true;
    for (int band = 0; band < 2; ++band) {
        const JsonValue* arr = root.get(p + kCctKeys[band]);
        if (!arr || arr->type != JsonValue::kArray || arr->arrVal.size() < 3) {
            allCctOk = false;
            break;
        }
        bool seenComp[3] = {false, false, false};
        for (const auto& entry : arr->arrVal) {
            int32_t level = 0;
            int32_t comp = -1;
            readIntField(entry, "Level", &level);
            if (level != 0) continue;
            if (!readIntField(entry, "Component", &comp) || comp < 0 || comp >= 3) continue;
            if (parseLuxCoeffEntry(entry, tier->cctCoeff[band][comp])) {
                seenComp[comp] = true;
            }
        }
        if (!seenComp[0] || !seenComp[1] || !seenComp[2]) {
            allCctOk = false;
            break;
        }
    }
    tier->hasCctCoeff = allCctOk;

    for (int ch = 0; ch < 4; ++ch) {
        for (int col = 0; col < 4; ++col) {
            tier->calibration[ch][col] = 1.0;
        }
    }
    return true;
}

double dot4(const double a[4], const double b[4]) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
}

}  // namespace

bool parseFusionLightProfileJson(const std::string& jsonText, FusionLightProfile* out,
                                 std::string* errorOut) {
    if (!out) return false;
    JsonValue root;
    JsonParser parser(jsonText);
    if (!parser.parse(&root) || root.type != JsonValue::kObject) {
        if (errorOut) *errorOut = "invalid JSON root";
        return false;
    }

    FusionLightProfile p;

    const JsonValue* cc = root.get("CommonConfig");
    if (cc && cc->type == JsonValue::kObject) {
        if (const JsonValue* rect = cc->get("ScreenShotRect");
            rect && rect->type == JsonValue::kObject) {
            readIntField(*rect, "LeftTopX", &p.cwbRect.left);
            readIntField(*rect, "LeftTopY", &p.cwbRect.top);
            readIntField(*rect, "RightBottomX", &p.cwbRect.right);
            readIntField(*rect, "RightBottomY", &p.cwbRect.bottom);
        }
        readIntField(*cc, "CWBScreenshotPeriod", &p.cwbPeriodMs);
        readIntField(*cc, "BrightnessMax", &p.brightnessMax);
        readDoubleField(*cc, "LowLightAccuracy", &p.lowLightAccuracy);
        if (const JsonValue* v = cc->get("ChannelCountPolicySupported")) {
            v->asBool(&p.channelCountPolicySupported);
        }
        if (const JsonValue* v = cc->get("ScreenOffCalLuxSupported")) {
            v->asBool(&p.screenOffCalLuxSupported);
        }
        if (const JsonValue* v = cc->get("MedianFilteringSupported")) {
            v->asBool(&p.medianFilteringSupported);
        }
        readIntField(*cc, "LuxFilterNum", &p.luxFilterNum);
        double dmax = p.luxDeltaMax;
        if (readDoubleField(*cc, "LuxDeltaMax", &dmax)) {
            p.luxDeltaMax = static_cast<float>(dmax);
        }
    }

    if (const JsonValue* bris = root.get("FusionLightBrightnesses");
        bris && bris->type == JsonValue::kArray && bris->arrVal.size() >= 3) {
        for (const auto& e : bris->arrVal) {
            int32_t level = -1;
            int32_t bri = 0;
            if (readIntField(e, "Level", &level) && readIntField(e, "Brightness", &bri)) {
                if (level == 1) p.tierMMax = bri;
                if (level == 2) p.tierLMax = bri;
            }
        }
    }

    if (const JsonValue* ir = root.get("IRThreshold");
        ir && ir->type == JsonValue::kArray && ir->arrVal.size() >= 2) {
        for (const auto& e : ir->arrVal) {
            int32_t level = -1;
            double maxVal = 0.0;
            if (readIntField(e, "Level", &level) && readDoubleField(e, "IR_Ratio_Max", &maxVal)) {
                if (level == 0) p.irLirMax = maxVal;
                if (level == 1) p.irHirMax = maxVal;
            }
        }
    }

    if (const JsonValue* cct = root.get("ChannelCountThreshold");
        cct && cct->type == JsonValue::kArray && !cct->arrVal.empty()) {
        readDoubleField(cct->arrVal[0], "CMax", &p.channelCountCMax);
    }

    if (!parseTier(root, "L_", &p.tiers[0]) ||
        !parseTier(root, "M_", &p.tiers[1]) ||
        !parseTier(root, "", &p.tiers[2])) {
        if (errorOut) *errorOut = "missing L_/M_/H tier calibration tables";
        return false;
    }

    const JsonValue* ranges = root.get("LinearityBrightnessRange");
    const JsonValue* lin = root.get("Linearity");
    if (!ranges || ranges->type != JsonValue::kArray ||
        !lin || lin->type != JsonValue::kArray ||
        ranges->arrVal.empty() || ranges->arrVal.size() != lin->arrVal.size()) {
        if (errorOut) *errorOut = "missing or mismatched Linearity tables";
        return false;
    }
    p.linearityRanges.resize(ranges->arrVal.size());
    for (size_t i = 0; i < ranges->arrVal.size(); ++i) {
        const JsonValue& e = ranges->arrVal[i];
        if (!readIntField(e, "BrightnessMin", &p.linearityRanges[i].minBri) ||
            !readIntField(e, "BrightnessMax", &p.linearityRanges[i].maxBri)) {
            if (errorOut) *errorOut = "invalid LinearityBrightnessRange entry";
            return false;
        }
    }
    p.linearity.resize(lin->arrVal.size());
    for (size_t i = 0; i < lin->arrVal.size(); ++i) {
        const JsonValue* lp = lin->arrVal[i].get("LinearityParameter");
        if (!lp || lp->type != JsonValue::kArray || lp->arrVal.size() < 4) {
            if (errorOut) *errorOut = "invalid LinearityParameter entry";
            return false;
        }
        for (size_t j = 0; j < 4; ++j) {
            const JsonValue& ce = lp->arrVal[j];
            int32_t ch = static_cast<int32_t>(j);
            readIntField(ce, "Channel", &ch);
            if (ch < 0 || ch >= 4) return false;
            if (!readDoubleField(ce, "Parameter0", &p.linearity[i][ch][0]) ||
                !readDoubleField(ce, "Parameter1", &p.linearity[i][ch][1]) ||
                !readDoubleField(ce, "Parameter2", &p.linearity[i][ch][2]) ||
                !readDoubleField(ce, "Parameter3", &p.linearity[i][ch][3])) {
                if (errorOut) *errorOut = "invalid LinearityParameter coefficients";
                return false;
            }
        }
    }

    static const char* kOffKeys[3] = {
            "LuxCoeffLirScreenOff", "LuxCoeffHirScreenOff", "LuxCoeffSuperHirScreenOff"};
    for (int band = 0; band < 3; ++band) {
        const JsonValue* arr = root.get(kOffKeys[band]);
        if (!arr || arr->type != JsonValue::kArray || arr->arrVal.size() < 2) {
            if (errorOut) *errorOut = "missing ScreenOff lux coefficients";
            return false;
        }
        if (!parseLuxCoeffEntry(arr->arrVal[0], p.luxCoeffScreenOff[band][0]) ||
            !parseLuxCoeffEntry(arr->arrVal[1], p.luxCoeffScreenOff[band][1])) {
            if (errorOut) *errorOut = "invalid ScreenOff lux coefficients";
            return false;
        }
    }

    static const char* kChKeys[3] = {
            "LuxCoeffLirChCountPolicy", "LuxCoeffHirChCountPolicy", "LuxCoeffSuperHirChCountPolicy"};
    for (int band = 0; band < 3; ++band) {
        const JsonValue* arr = root.get(kChKeys[band]);
        if (!arr || arr->type != JsonValue::kArray || arr->arrVal.empty()) {
            if (errorOut) *errorOut = "missing ChCountPolicy lux coefficients";
            return false;
        }
        if (!parseLuxCoeffEntry(arr->arrVal[0], p.luxCoeffChCount[band])) {
            if (errorOut) *errorOut = "invalid ChCountPolicy lux coefficients";
            return false;
        }
    }

    *out = std::move(p);
    return true;
}

bool applyDeviceLeakCalibrationJson(const std::string& jsonText, FusionLightProfile* profile) {
    if (!profile || jsonText.empty()) return false;
    JsonValue root;
    JsonParser parser(jsonText);
    if (!parser.parse(&root) || root.type != JsonValue::kObject) return false;

    static const char* kColorPrefix[4] = {"R_VIEW_", "G_VIEW_", "B_VIEW_", "W_VIEW_"};
    static const char* kChanName[4] = {"R", "G", "B", "C"};
    static const char* kTierSuffix[3] = {"_MAX_L", "_MAX_M", "_MAX"};

    int applied = 0;
    for (int tier = 0; tier < 3; ++tier) {
        for (int col = 0; col < 4; ++col) {
            for (int ch = 0; ch < 4; ++ch) {
                std::string key = std::string(kColorPrefix[col]) + kChanName[ch] + kTierSuffix[tier];
                double leakVal = 0.0;
                double goldenVal = profile->tiers[tier].golden[ch][col];
                if (readDoubleField(root, key.c_str(), &leakVal) &&
                    leakVal > 0.0 && goldenVal > 0.0) {
                    profile->tiers[tier].calibration[ch][col] = leakVal / goldenVal;
                    ++applied;
                }
            }
        }
    }
    return applied > 0;
}

int selectFusionLightTier(const FusionLightProfile& profile, int brightness) {
    if (brightness <= profile.tierLMax) return 0;
    if (brightness <= profile.tierMMax) return 1;
    return 2;
}

void computeScreenLeakage(const FusionLightProfile& profile, int brightness,
                          const int cwbRgb[3], double outLeak[4]) {
    if (brightness <= 0 || profile.linearityRanges.empty()) {
        outLeak[0] = outLeak[1] = outLeak[2] = outLeak[3] = 0.0;
        return;
    }

    int clampedBri = std::clamp(brightness, 0, profile.brightnessMax);
    const int tierIdx = selectFusionLightTier(profile, clampedBri);
    const FusionLightTier& tier = profile.tiers[tierIdx];

    size_t seg = profile.linearityRanges.size() - 1;
    for (size_t i = 0; i < profile.linearityRanges.size(); ++i) {
        if (clampedBri > profile.linearityRanges[i].minBri &&
            clampedBri <= profile.linearityRanges[i].maxBri) {
            seg = i;
            break;
        }
    }

    const double b1 = static_cast<double>(clampedBri);
    const double b2 = b1 * b1;
    const double b3 = b2 * b1;

    const double rs = static_cast<double>(std::clamp(cwbRgb[0], 0, 255));
    const double gs = static_cast<double>(std::clamp(cwbRgb[1], 0, 255));
    const double bs = static_cast<double>(std::clamp(cwbRgb[2], 0, 255));

    for (int ch = 0; ch < 4; ++ch) {
        const auto& lc = profile.linearity[seg][ch];
        const double lin = lc[0] * b3 + lc[1] * b2 + lc[2] * b1 + lc[3];

        const double grey = tier.greyScale[ch][0] * rs +
                            tier.greyScale[ch][1] * gs +
                            tier.greyScale[ch][2] * bs;

        const double inputs[4] = {rs, gs, bs, grey};
        double terms[4];
        for (int c = 0; c < 4; ++c) {
            const double x = inputs[c];
            const double* k = tier.params[ch][c];
            const double poly = ((k[3] * x + k[2]) * x + k[1]) * x + k[0];
            terms[c] = poly * tier.calibration[ch][c];
        }

        const double leak = (terms[0] + terms[1] + terms[2] - terms[3]) * lin;
        outLeak[ch] = leak > 0.0 ? leak : 0.0;
    }
}

double computeCompensatedLux(const FusionLightProfile& profile, int brightness,
                             const double rawRgbc[4], const int cwbRgb[3]) {
    double leak[4] = {0.0, 0.0, 0.0, 0.0};
    if (brightness > 0) {
        computeScreenLeakage(profile, brightness, cwbRgb, leak);
    }

    double comp[4];
    for (int ch = 0; ch < 4; ++ch) {
        double v = rawRgbc[ch] - leak[ch];
        comp[ch] = v > 0.0 ? v : 0.0;
    }

    double irRatio = 0.0;
    if (comp[3] > 0.0) {
        irRatio = std::fabs(0.5 * (comp[0] + comp[1] + comp[2] - comp[3]) / comp[3]);
    }
    int irBand = 2;
    if (irRatio <= profile.irLirMax) {
        irBand = 0;
    } else if (irRatio <= profile.irHirMax) {
        irBand = 1;
    }

    double lux = 0.0;
    if (brightness <= 0 && profile.screenOffCalLuxSupported) {
        int lvl = (comp[3] <= profile.channelCountCMax) ? 0 : 1;
        lux = dot4(profile.luxCoeffScreenOff[irBand][lvl], comp);
    } else if (profile.channelCountPolicySupported && comp[3] <= profile.channelCountCMax) {
        lux = dot4(profile.luxCoeffChCount[irBand], comp);
    } else {
        int tierIdx = selectFusionLightTier(profile, std::clamp(brightness, 0, profile.brightnessMax));
        lux = dot4(profile.tiers[tierIdx].luxCoeff[irBand], comp);
    }

    if (lux < profile.lowLightAccuracy || lux < 0.0 || !std::isfinite(lux)) {
        return 0.0;
    }
    return lux;
}

double computeCompensatedCct(const FusionLightProfile& profile, int brightness,
                             const double rawRgbc[4], const int cwbRgb[3],
                             double* outLux, double outComp[4]) {
    double leak[4] = {0.0, 0.0, 0.0, 0.0};
    if (brightness > 0) {
        computeScreenLeakage(profile, brightness, cwbRgb, leak);
    }

    double comp[4];
    for (int ch = 0; ch < 4; ++ch) {
        double v = rawRgbc[ch] - leak[ch];
        comp[ch] = v > 0.0 ? v : 0.0;
        if (outComp) {
            outComp[ch] = comp[ch];
        }
    }

    double irRatio = 0.0;
    if (comp[3] > 0.0) {
        irRatio = std::fabs(0.5 * (comp[0] + comp[1] + comp[2] - comp[3]) / comp[3]);
    }

    int irBand = 2;
    if (irRatio <= profile.irLirMax) {
        irBand = 0;
    } else if (irRatio <= profile.irHirMax) {
        irBand = 1;
    }

    const int clampedBri = std::clamp(brightness, 0, profile.brightnessMax);
    const int tierIdx = selectFusionLightTier(profile, clampedBri);

    if (outLux) {
        double lux = 0.0;
        if (brightness <= 0 && profile.screenOffCalLuxSupported) {
            int lvl = (comp[3] <= profile.channelCountCMax) ? 0 : 1;
            lux = dot4(profile.luxCoeffScreenOff[irBand][lvl], comp);
        } else if (profile.channelCountPolicySupported && comp[3] <= profile.channelCountCMax) {
            lux = dot4(profile.luxCoeffChCount[irBand], comp);
        } else {
            lux = dot4(profile.tiers[tierIdx].luxCoeff[irBand], comp);
        }
        if (lux < profile.lowLightAccuracy || lux < 0.0 || !std::isfinite(lux)) {
            lux = 0.0;
        }
        *outLux = lux;
    }

    const FusionLightTier& tier = profile.tiers[tierIdx];
    if (!tier.hasCctCoeff) {
        return -1.0;
    }

    const int cctBand = (irRatio <= profile.irLirMax) ? 0 : 1;
    const double X = dot4(tier.cctCoeff[cctBand][0], comp);
    const double Y = dot4(tier.cctCoeff[cctBand][1], comp);
    const double Z = dot4(tier.cctCoeff[cctBand][2], comp);
    const double sum = X + Y + Z;
    if (!std::isfinite(sum) || std::fabs(sum) < 1e-9 || X <= 0.0 || Y <= 0.0) {
        return -1.0;
    }

    const double x = X / sum;
    const double y = Y / sum;
    const double denom = y - 0.1858;
    if (!std::isfinite(denom) || std::fabs(denom) < 1e-9) {
        return -1.0;
    }

    const double n = (x - 0.3320) / denom;
    const double cct = ((-449.0 * n + 3525.0) * n - 6823.3) * n + 5520.33;
    if (!std::isfinite(cct) || cct <= 0.0) {
        return -1.0;
    }
    return cct;
}

LuxMedianFilter::LuxMedianFilter(size_t windowSize, float deltaMax)
    : mWindowSize(std::max<size_t>(1, windowSize)), mDeltaMax(deltaMax) {}

void LuxMedianFilter::configure(size_t windowSize, float deltaMax) {
    mWindowSize = std::max<size_t>(1, windowSize);
    mDeltaMax = deltaMax;
    reset();
}

void LuxMedianFilter::reset() {
    mWindow.clear();
    mLastTimestampNs = -1;
    mLastRawLux = -1.0f;
}

float LuxMedianFilter::filter(float lux, int64_t timestampNs) {
    if (lux < 0.0f || !std::isfinite(lux)) {
        return 0.0f;
    }

    constexpr int64_t kMaxGapNs = 1999999999LL;  // 2.0 s - 1 ns (stock 0x773593ff)
    bool resetQueue = false;
    if (mLastTimestampNs >= 0) {
        int64_t dt = timestampNs - mLastTimestampNs;
        if (dt <= 0 || dt > kMaxGapNs) {
            resetQueue = true;
        }
    }
    if (mLastRawLux >= 0.0f && std::fabs(lux - mLastRawLux) > mDeltaMax) {
        resetQueue = true;
    }

    mLastTimestampNs = timestampNs;
    mLastRawLux = lux;

    if (resetQueue) {
        mWindow.clear();
    }

    mWindow.push_back(lux);
    while (mWindow.size() > mWindowSize) {
        mWindow.pop_front();
    }

    std::vector<float> sorted(mWindow.begin(), mWindow.end());
    std::sort(sorted.begin(), sorted.end());
    const size_t n = sorted.size();
    if (n % 2 == 1) {
        return sorted[n / 2];
    }
    return 0.5f * (sorted[n / 2 - 1] + sorted[n / 2]);
}

void DualAmbientCctSelector::reset() {
    mFront.clear();
    mRear.clear();
    mLastDecision = Decision{};
}

float DualAmbientCctSelector::averageLux(const std::deque<Sample>& q) {
    if (q.empty()) {
        return -1.0f;
    }
    double sum = 0.0;
    for (const auto& s : q) {
        sum += static_cast<double>(s.lux);
    }
    return static_cast<float>(sum / static_cast<double>(q.size()));
}

float DualAmbientCctSelector::applyHbmOffset(float cct, float lux) {
    if (lux > kHbmCctLuxThreshold) {
        return cct + kHbmCctOffsetKelvin;
    }
    return cct;
}

bool DualAmbientCctSelector::select(Sample* outSelected) {
    if (mFront.empty() && mRear.empty()) {
        return false;
    }
    const float frontAvg = averageLux(mFront);
    const float rearAvg = averageLux(mRear);
    Sample chosen;
    float avgLux = 0.0f;
    bool fromRear = false;
    if (mRear.empty()) {
        chosen = mFront.back();
        avgLux = frontAvg;
    } else if (mFront.empty()) {
        chosen = mRear.back();
        avgLux = rearAvg;
        fromRear = true;
    } else if (frontAvg >= rearAvg) {
        chosen = mFront.back();
        avgLux = frontAvg;
    } else {
        chosen = mRear.back();
        avgLux = rearAvg;
        fromRear = true;
    }
    if (!(chosen.cct > 0.0f) || !std::isfinite(chosen.cct)) {
        return false;
    }
    outSelected->cct = applyHbmOffset(chosen.cct, std::max(chosen.lux, avgLux));
    outSelected->lux = std::max(0.0f, chosen.lux);
    mLastDecision.selected = *outSelected;
    mLastDecision.fromRear = fromRear;
    mLastDecision.frontAvgLux = frontAvg;
    mLastDecision.rearAvgLux = rearAvg;
    mLastDecision.frontCount = mFront.size();
    mLastDecision.rearCount = mRear.size();
    return true;
}

bool DualAmbientCctSelector::onFrontSample(float cct, float lux, Sample* outSelected) {
    if (!(cct > 0.0f) || !std::isfinite(cct) || !std::isfinite(lux)) {
        return false;
    }
    mFront.push_back(Sample{cct, std::max(0.0f, lux)});
    while (mFront.size() > kDualSensorWindowSize) {
        mFront.pop_front();
    }
    return select(outSelected);
}

bool DualAmbientCctSelector::onRearSample(float cct, float lux, Sample* outSelected) {
    if (!(cct > 0.0f) || !std::isfinite(cct) || !std::isfinite(lux)) {
        return false;
    }
    mRear.push_back(Sample{cct, std::max(0.0f, lux)});
    while (mRear.size() > kDualSensorWindowSize) {
        mRear.pop_front();
    }
    return select(outSelected);
}

}  // namespace vibeos::macan::sensors
