// SPDX-License-Identifier: Apache-2.0
// Host unit tests for OplusFusionLightMath CCT computation against macan's profile.

#include <cassert>
#include <cmath>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>

#include "OplusFusionLightMath.h"

using namespace android;

int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream in(argv[1]);
    assert(in.good());
    std::stringstream ss;
    ss << in.rdbuf();
    const std::string json = ss.str();

    FusionLightProfile profile;
    std::string err;
    const bool parsed = parseFusionLightProfileJson(json, &profile, &err);
    if (!parsed) {
        std::cerr << "parse failed: " << err << "\n";
        return 1;
    }

    // 1. All 3 brightness tiers must load stock CCTCoeffLIR/HIR matrices.
    for (int t = 0; t < 3; ++t) {
        assert(profile.tiers[t].hasCctCoeff);
    }

    // 2. Dark/zero sensor counts must return invalid (<= 0) CCT and 0 lux.
    {
        const double zeroRgbc[4] = {0.0, 0.0, 0.0, 0.0};
        const int blackCwb[3] = {0, 0, 0};
        double lux = -1.0;
        double cct = computeCompensatedCct(profile, 0, zeroRgbc, blackCwb, &lux, nullptr);
        assert(cct <= 0.0);
        assert(lux == 0.0);
    }

    // 3. Screen-off daylight-like TCS3720 RGBC (matching panel WGolden ratios: R:G:B:C ~ 52:32:20:100)
    // yields ~5945 K CCT and positive lux.
    double daylightCct = 0.0;
    double daylightLux = 0.0;
    {
        const double rawRgbc[4] = {5165.8, 3200.2, 1996.3, 9979.3};
        const int blackCwb[3] = {0, 0, 0};
        double comp[4] = {};
        daylightCct = computeCompensatedCct(profile, 0, rawRgbc, blackCwb, &daylightLux, comp);
        assert(std::isfinite(daylightCct));
        assert(daylightCct > 5500.0 && daylightCct < 6500.0);
        assert(daylightLux > 0.0);
        assert(std::fabs(comp[3] - 9979.3) < 1e-3);
    }

    // 4. Adding screen-on leakage + subtracting via CWB recovers the exact ambient CCT.
    {
        const int bri = 2000;
        const int whiteCwb[3] = {200, 200, 200};
        double leak[4] = {};
        computeScreenLeakage(profile, bri, whiteCwb, leak);
        assert(leak[3] > 0.0);

        const double ambientRgbc[4] = {5165.8, 3200.2, 1996.3, 9979.3};
        double contaminated[4];
        for (int i = 0; i < 4; ++i) {
            contaminated[i] = ambientRgbc[i] + leak[i];
        }
        double comp[4] = {};
        double recoveredCct =
                computeCompensatedCct(profile, bri, contaminated, whiteCwb, nullptr, comp);
        assert(std::fabs(recoveredCct - daylightCct) < 1.0);
        for (int i = 0; i < 4; ++i) {
            assert(std::fabs(comp[i] - ambientRgbc[i]) < 1e-3);
        }
    }

    // 5. Warmer spectrum (higher R, lower B at same Clear) produces lower CCT than daylight.
    {
        const double warmRgbc[4] = {5600.0, 3200.0, 1560.0, 9979.3};
        const int blackCwb[3] = {0, 0, 0};
        double warmCct = computeCompensatedCct(profile, 0, warmRgbc, blackCwb, nullptr, nullptr);
        assert(std::isfinite(warmCct));
        assert(warmCct > 2000.0 && warmCct < daylightCct);
    }

    // 6. Deterministic mode/algo gating between 33171070 (CWB) and 33171074 (DSP native),
    // matching stock libsensorserviceextimpl.so OplusFusionRGBSensor::process.
    {
        // Normal mode (0) + non-fusion algo (0, 1, 2): DSP-native 33171074 owns output.
        assert(!fusionRgbNeedsCwbPath(0, 0));
        assert(!fusionRgbNeedsCwbPath(0, 1));
        assert(!fusionRgbNeedsCwbPath(0, 2));
        // High-PWM fusion algo == 5: CWB 33171070 owns output.
        assert(fusionRgbNeedsCwbPath(0, kHighPwmCctAlgoFusion));
        // PWM turbo (bit 0) or HBM/DC mode (bit 1): CWB 33171070 owns output regardless of algo.
        assert(fusionRgbNeedsCwbPath(1, 0));
        assert(fusionRgbNeedsCwbPath(2, 1));
        assert(fusionRgbNeedsCwbPath(3, 0));
        assert(fusionRgbNeedsCwbPath(3, kHighPwmCctAlgoFusion));
        // Higher unrelated mode bits without bit 0/1 and algo != 5 stay on DSP-native 33171074.
        assert(!fusionRgbNeedsCwbPath(4, 1));
    }

    std::cout << "OK (6 C++ CCT test groups passed; daylight=" << daylightCct << "K)\n";
    return 0;
}
