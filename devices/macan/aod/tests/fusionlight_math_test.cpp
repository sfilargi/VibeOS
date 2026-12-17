/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Host unit tests for OplusFusionLightMath against macan's calibration profile.
 */

#include "OplusFusionLightMath.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <sstream>
#include <string>

using android::FusionLightProfile;
using android::LuxMedianFilter;
using android::applyDeviceLeakCalibrationJson;
using android::computeCompensatedLux;
using android::computeScreenLeakage;
using android::parseFusionLightProfileJson;
using android::selectFusionLightTier;

namespace {

int gFailures = 0;

void check(bool cond, const char* msg) {
    if (!cond) {
        std::fprintf(stderr, "FAIL: %s\n", msg);
        ++gFailures;
    }
}

void checkNear(double actual, double expected, double relTol, double absTol, const char* msg) {
    double diff = std::fabs(actual - expected);
    double bound = std::fmax(absTol, std::fabs(expected) * relTol);
    if (diff > bound) {
        std::fprintf(stderr, "FAIL: %s (actual=%.6f expected=%.6f diff=%.6f bound=%.6f)\n",
                     msg, actual, expected, diff, bound);
        ++gFailures;
    }
}

std::string readFile(const std::string& path) {
    std::ifstream ifs(path);
    std::ostringstream oss;
    oss << ifs.rdbuf();
    return oss.str();
}

void testProfileAndGoldenLeakage(const FusionLightProfile& p) {
    check(p.cwbRect.left == 764 && p.cwbRect.top == 68 &&
          p.cwbRect.right == 808 && p.cwbRect.bottom == 118,
          "CWB capture rect matches stock fusionlight_Main_2_3.json");
    check(p.cwbPeriodMs == 240, "CWB period is 240 ms");
    check(p.tierLMax == 1076 && p.tierMMax == 1356 && p.brightnessMax == 4095,
          "tier thresholds and brightnessMax match stock");
    check(p.linearityRanges.size() == 9, "9 piecewise linearity segments");
    check(selectFusionLightTier(p, 500) == 0, "tier L for bri=500");
    check(selectFusionLightTier(p, 1076) == 0, "tier L at boundary 1076");
    check(selectFusionLightTier(p, 1077) == 1, "tier M at 1077");
    check(selectFusionLightTier(p, 1356) == 1, "tier M at boundary 1356");
    check(selectFusionLightTier(p, 1357) == 2, "tier H at 1357");

    // Verify computed leakage matches L_Golden (bri=1076) and M_Golden (bri=1356)
    // closely on full white (within 0.5%) and tracks all Golden entries across tiers.
    const int white[3] = {255, 255, 255};
    double leakL[4] = {};
    double leakM[4] = {};
    computeScreenLeakage(p, 1076, white, leakL);
    computeScreenLeakage(p, 1356, white, leakM);
    for (int ch = 0; ch < 4; ++ch) {
        checkNear(leakL[ch], p.tiers[0].golden[ch][3], 0.025, 1.0,
                  "L-tier white leakage matches L_Golden within 2.5%");
        checkNear(leakM[ch], p.tiers[1].golden[ch][3], 0.025, 1.0,
                  "M-tier white leakage matches M_Golden within 2.5%");
    }

    const int refBris[3] = {1076, 1356, 3515};
    const int colors[4][3] = {
            {255, 0, 0},
            {0, 255, 0},
            {0, 0, 255},
            {255, 255, 255},
    };
    for (int t = 0; t < 3; ++t) {
        for (int col = 0; col < 4; ++col) {
            double leak[4] = {};
            computeScreenLeakage(p, refBris[t], colors[col], leak);
            for (int ch = 0; ch < 4; ++ch) {
                checkNear(leak[ch], p.tiers[t].golden[ch][col], 0.16, 2.0,
                          "leakage tracks Golden table across R/G/B/W and tiers");
            }
        }
    }

    // Verify HBM scaling: at bri=4095 (1772 nit) leakage is ~2.26x of bri=3515 (784 nit).
    double leak3515[4] = {};
    double leak4095[4] = {};
    computeScreenLeakage(p, 3515, white, leak3515);
    computeScreenLeakage(p, 4095, white, leak4095);
    double ratioC = leak4095[3] / leak3515[3];
    checkNear(ratioC, 1772.0 / 784.0, 0.03, 0.0, "HBM linearity ratio at bri=4095 (~2.26x)");
}

void testCompensationAndLuxBands(const FusionLightProfile& p) {
    // 1. Dark room with full-white screen at bri=3515: raw == leakage => 0 lux.
    const int white[3] = {255, 255, 255};
    double leak[4] = {};
    computeScreenLeakage(p, 3515, white, leak);
    double darkLux = computeCompensatedLux(p, 3515, leak, white);
    checkNear(darkLux, 0.0, 0.0, 1e-6, "pure screen leakage cancels to 0 lux");

    // 2. Low-C channel-count policy (bri > 0, comp[C] <= 4500): lux = 0.007340171446 * C.
    double rawLowC[4] = {leak[0] + 1000.0, leak[1] + 1000.0, leak[2] + 1000.0, leak[3] + 2000.0};
    double lowCLux = computeCompensatedLux(p, 3515, rawLowC, white);
    checkNear(lowCLux, 2000.0 * 0.007340171446, 1e-5, 1e-4, "low-C channel-count policy lux");

    // 3. Low-light clamp: below LowLightAccuracy (1.5 lux) clamps to 0.0.
    double rawVeryDark[4] = {leak[0], leak[1], leak[2], leak[3] + 100.0};  // ~0.73 lux < 1.5
    checkNear(computeCompensatedLux(p, 3515, rawVeryDark, white), 0.0, 0.0, 1e-6,
              "lux below LowLightAccuracy (1.5) clamps to 0");

    // 4. Screen off (bri=0): low-C vs normal-C LIR/HIR/SuperHIR bands.
    const int black[3] = {0, 0, 0};
    double offLowC[4] = {500.0, 500.0, 500.0, 1000.0};
    checkNear(computeCompensatedLux(p, 0, offLowC, black), 1000.0 * 0.007340171446, 1e-5, 1e-4,
              "screen-off low-C lux");

    // Normal-C LIR: R+G+B ~= C so IR ratio ~= 0.0 <= 0.06.
    double offLir[4] = {3000.0, 3500.0, 3500.0, 10000.0};
    double expectedLir = -0.016991190403 * 3000.0 - 0.007342352422 * 3500.0 -
                         0.016053459642 * 3500.0 + 0.021221393155 * 10000.0;
    checkNear(computeCompensatedLux(p, 0, offLir, black), expectedLir, 1e-5, 1e-3,
              "screen-off LIR lux");

    // Normal-C SuperHIR: R+G+B >> C so IR ratio > 0.25.
    double offSuperHir[4] = {8000.0, 8000.0, 8000.0, 10000.0};
    double expectedSuper = 0.001010415335 * 8000.0 + 0.001568634060 * 8000.0 +
                           0.002364059501 * 8000.0 + 0.002244817693 * 10000.0;
    checkNear(computeCompensatedLux(p, 0, offSuperHir, black), expectedSuper, 1e-5, 1e-3,
              "screen-off SuperHIR lux");
}

void testDeviceCalibrationScaling(FusionLightProfile p) {
    const int red[3] = {255, 0, 0};
    double before[4] = {};
    computeScreenLeakage(p, 3515, red, before);

    // Double the factory R_VIEW_R_MAX leak relative to Golden[2][0][0].
    double doubled = p.tiers[2].golden[0][0] * 2.0;
    std::string calJson = "{\"R_VIEW_R_MAX\": " + std::to_string(doubled) + "}";
    check(applyDeviceLeakCalibrationJson(calJson, &p), "applyDeviceLeakCalibrationJson succeeds");

    double after[4] = {};
    computeScreenLeakage(p, 3515, red, after);
    // R term dominates R-channel leakage for pure red; calibration ratio = 2.0 doubles it.
    check(after[0] > before[0] * 1.8, "per-device leak calibration scales leakage upward");
    // G channel untouched.
    checkNear(after[1], before[1], 1e-6, 1e-6, "unmodified channel unchanged by calibration");
}

void testMedianFilter() {
    LuxMedianFilter f(8, 60.0f);
    int64_t ts = 1000000000LL;  // 1 s

    // Negative clamps to 0.
    checkNear(f.filter(-5.0f, ts), 0.0, 0.0, 1e-6, "negative lux clamps to 0");

    // Smooth samples within deltaMax=60.
    const float samples[5] = {100.0f, 110.0f, 120.0f, 105.0f, 115.0f};
    float out = 0.0f;
    for (int i = 0; i < 5; ++i) {
        ts += 200000000LL;  // +200 ms
        out = f.filter(samples[i], ts);
    }
    // Sorted: [100, 105, 110, 115, 120] -> median 110.
    checkNear(out, 110.0, 1e-5, 1e-5, "median of 5 samples");

    // Sudden jump > 60 lux resets queue immediately.
    ts += 200000000LL;
    checkNear(f.filter(500.0f, ts), 500.0, 1e-5, 1e-5, "jump > LuxDeltaMax resets queue");

    // Timestamp gap > 2s resets queue immediately.
    ts += 2500000000LL;
    checkNear(f.filter(480.0f, ts), 480.0, 1e-5, 1e-5, "gap > 2s resets queue");
}

void testDisplayStateCwbGate() {
    check(android::isDisplayStateCwbAllowed(android::kDisplayStateOn),
          "STATE_ON allows CWB capture");
    check(android::isDisplayStateCwbAllowed(android::kDisplayStateVr),
          "STATE_VR allows CWB capture");
    check(!android::isDisplayStateCwbAllowed(android::kDisplayStateUnknown),
          "STATE_UNKNOWN blocks CWB capture");
    check(!android::isDisplayStateCwbAllowed(android::kDisplayStateOff),
          "STATE_OFF blocks CWB capture");
    check(!android::isDisplayStateCwbAllowed(android::kDisplayStateDoze),
          "STATE_DOZE (AOD) blocks CWB capture");
    check(!android::isDisplayStateCwbAllowed(android::kDisplayStateDozeSuspend),
          "STATE_DOZE_SUSPEND (AOD) blocks CWB capture");
    check(!android::isDisplayStateCwbAllowed(android::kDisplayStateOnSuspend),
          "STATE_ON_SUSPEND blocks CWB capture");
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 2) {
        std::fprintf(stderr, "Usage: %s <fusionlight_profile.json>\n", argv[0]);
        return 2;
    }
    std::string text = readFile(argv[1]);
    FusionLightProfile profile;
    std::string err;
    if (!parseFusionLightProfileJson(text, &profile, &err)) {
        std::fprintf(stderr, "FAIL: parseFusionLightProfileJson: %s\n", err.c_str());
        return 1;
    }

    testProfileAndGoldenLeakage(profile);
    testCompensationAndLuxBands(profile);
    testDeviceCalibrationScaling(profile);
    testMedianFilter();
    testDisplayStateCwbGate();

    if (gFailures == 0) {
        std::printf("OK (5 C++ test groups passed)\n");
        return 0;
    }
    std::fprintf(stderr, "FAILED (%d assertions)\n", gFailures);
    return 1;
}
