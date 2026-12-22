/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Reverse-engineered under-display ambient light & ambient CCT calibration math
 * for OnePlus 15R (macan / CPH2771, AA607_P_7_A0020 panel + TCS3720 + STK37600).
 *
 * Stock references (CPH2771_17.0.1.200EX01):
 * - /system_ext/lib64/libsensorserviceextimpl.so:
 *     OplusFusionLightNextGen::{calculateLinearity, calculate_comp_channel_data,
 *     calculate_cwb_compensation_value, calculate_ir_ratio, calculate_lux,
 *     calculate_cct (0x84c70..0x852dc)}, LuxMedianFiltering::getNextLux
 *     (0x54720..0x548b0), OplusFusionRGBSensor::process (0x92c38..0x92f7c)
 * - /my_product/etc/fusionlight_profile/fusionlight_Main_2_3.json
 * - /my_product/vendor/etc/p_7_a0020_sensor_lock.xml (Hbm_Lux=7775, Hbm_Cct=78)
 * - /system_ext/framework/oplus-services.jar:
 *     OplusColorAmbientAdapter::{onSingleSensorChanged, onDualSensorChanged,
 *     decisionDataUsage} (10-sample rolling front/rear lux selection)
 *     OplusFeatureAmbientColor::applyHbmCctOffset
 */

#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <deque>
#include <string>
#include <vector>

namespace vibeos::macan::sensors {

struct FusionLightRect {
    int32_t left = 0;
    int32_t top = 0;
    int32_t right = 0;
    int32_t bottom = 0;
};

struct FusionLightLinearityRange {
    int32_t minBri = -1;
    int32_t maxBri = 4095;
};

// Calibration tables for one brightness tier (0 = L, 1 = M, 2 = H).
struct FusionLightTier {
    // [channel: R,G,B,C][color: R,G,B,W]
    double golden[4][4] = {};
    // [channel: R,G,B,C][rgb: R,G,B]
    double greyScale[4][3] = {};
    // [channel: R,G,B,C][color: R,G,B,W][coeff: p0,p1,p2,p3]
    // Evaluated as p3*x^3 + p2*x^2 + p1*x + p0.
    double params[4][4][4] = {};
    // [channel: R,G,B,C][color: R,G,B,W] per-device ratio (device / golden), default 1.0.
    double calibration[4][4] = {
            {1.0, 1.0, 1.0, 1.0},
            {1.0, 1.0, 1.0, 1.0},
            {1.0, 1.0, 1.0, 1.0},
            {1.0, 1.0, 1.0, 1.0},
    };
    // [irBand: LIR,HIR,SuperHIR][channel: R,G,B,C]
    double luxCoeff[3][4] = {};
    // [irBand: 0=LIR, 1=HIR][component: 0=X, 1=Y, 2=Z][channel: R,G,B,C]
    double cctCoeff[2][3][4] = {};
    bool hasCctCoeff = false;
};

struct FusionLightProfile {
    FusionLightRect cwbRect;
    int32_t cwbPeriodMs = 240;
    int32_t brightnessMax = 4095;
    int32_t tierLMax = 1076;
    int32_t tierMMax = 1356;

    double lowLightAccuracy = 1.5;
    bool channelCountPolicySupported = true;
    double channelCountCMax = 4500.0;
    bool screenOffCalLuxSupported = true;
    bool medianFilteringSupported = true;
    int32_t luxFilterNum = 8;
    float luxDeltaMax = 60.0f;

    // Upper bounds of IR ratio bands 0 (LIR) and 1 (HIR).
    double irLirMax = 0.06;
    double irHirMax = 0.25;

    // 0 = L, 1 = M, 2 = H
    FusionLightTier tiers[3];

    // Piecewise cubic linearity: linearity[seg][ch] = {p0, p1, p2, p3}
    // Evaluated as p0*bri^3 + p1*bri^2 + p2*bri + p3.
    std::vector<FusionLightLinearityRange> linearityRanges;
    std::vector<std::array<std::array<double, 4>, 4>> linearity;

    // Screen-off lux coefficients: [irBand][level: 0=lowC, 1=normal][ch]
    double luxCoeffScreenOff[3][2][4] = {};

    // Channel-count policy (low-C) lux coefficients: [irBand][ch]
    double luxCoeffChCount[3][4] = {};
};

// Parses macan's stock fusionlight_Main_*.json calibration profile into |out|.
bool parseFusionLightProfileJson(const std::string& jsonText, FusionLightProfile* out,
                                 std::string* errorOut = nullptr);

// Applies optional per-device factory leak calibration JSON returned by
// ISensorFeature.getSensorCalibrationData() onto |profile|.
bool applyDeviceLeakCalibrationJson(const std::string& jsonText, FusionLightProfile* profile);

// Selects brightness tier index: 0 (L), 1 (M), 2 (H).
int selectFusionLightTier(const FusionLightProfile& profile, int brightness);

// Computes per-channel screen-light leakage compensation counts [R, G, B, C]
// for panel backlight |brightness| and CWB capture |cwbRgb| (0..255).
void computeScreenLeakage(const FusionLightProfile& profile, int brightness,
                          const int cwbRgb[3], double outLeak[4]);

// Computes compensated ambient lux from raw sensor [R, G, B, C] counts,
// panel backlight |brightness|, and CWB capture |cwbRgb| (0..255).
double computeCompensatedLux(const FusionLightProfile& profile, int brightness,
                             const double rawRgbc[4], const int cwbRgb[3]);

// Computes compensated ambient CCT (Kelvin) using stock CCTCoeffLIR/CCTCoeffHIR
// CIE XYZ matrices and McCamy's cubic polynomial. Returns <= 0 on invalid/dark input.
double computeCompensatedCct(const FusionLightProfile& profile, int brightness,
                             const double rawRgbc[4], const int cwbRgb[3],
                             double* outLux = nullptr, double outComp[4] = nullptr);

// Mirrors android.view.Display.STATE_* values for CWB display-power gating.
inline constexpr int32_t kDisplayStateUnknown = 0;
inline constexpr int32_t kDisplayStateOff = 1;
inline constexpr int32_t kDisplayStateOn = 2;
inline constexpr int32_t kDisplayStateDoze = 3;
inline constexpr int32_t kDisplayStateDozeSuspend = 4;
inline constexpr int32_t kDisplayStateVr = 5;
inline constexpr int32_t kDisplayStateOnSuspend = 6;

// Stock OplusFusionLightNextGen::isCwbAvailableInternal + odm/build.prop
// ro.vendor.oplus.display.cwb.aod_forbidden=1: CWB capture is permitted only
// while the display is actively lit (STATE_ON or STATE_VR), never during
// STATE_OFF / STATE_DOZE / STATE_DOZE_SUSPEND (AOD).
inline bool isDisplayStateCwbAllowed(int32_t displayState) {
    return displayState == kDisplayStateOn || displayState == kDisplayStateVr;
}

// Sliding-window median filter matching stock LuxMedianFiltering::getNextLux.
class LuxMedianFilter {
public:
    explicit LuxMedianFilter(size_t windowSize = 8, float deltaMax = 60.0f);

    void configure(size_t windowSize, float deltaMax);
    void reset();
    float filter(float lux, int64_t timestampNs);

private:
    size_t mWindowSize;
    float mDeltaMax;
    int64_t mLastTimestampNs = -1;
    float mLastRawLux = -1.0f;
    std::deque<float> mWindow;
};

// Deterministic mode/algo predicate matching stock libsensorserviceextimpl.so
// OplusFusionRGBSensor::process (0x92e04..0x92ee4):
// true  -> CWB RGB compensation (33171070) owns front CCT output
// false -> DSP-native high_pwm_cct (33171074) owns front CCT output.
inline constexpr int32_t kHighPwmCctAlgoFusion = 5;
inline constexpr int32_t kHighPwmModeCwbMask = 0x3;

inline bool fusionRgbNeedsCwbPath(int32_t mode, int32_t algo) {
    return ((mode & kHighPwmModeCwbMask) != 0) || (algo == kHighPwmCctAlgoFusion);
}

// Stock HBM ambient CCT offset from /my_product/vendor/etc/p_7_a0020_sensor_lock.xml
// and oplus-services.jar OplusFeatureAmbientColor::applyHbmCctOffset.
inline constexpr float kHbmCctLuxThreshold = 7775.0f;
inline constexpr float kHbmCctOffsetKelvin = 78.0f;
inline constexpr size_t kDualSensorWindowSize = 10;

// Dual front/rear ambient colour sensor selector matching stock
// oplus-services.jar OplusColorAmbientAdapter::{onSingleSensorChanged,
// onDualSensorChanged, decisionDataUsage}:
// maintains 10-sample rolling windows for front and rear (cct, lux), selects
// front when frontAvgLux >= rearAvgLux and rear otherwise, and applies the
// stock +78 K HBM offset when lux > 7775.
class DualAmbientCctSelector {
public:
    struct Sample {
        float cct = 0.0f;
        float lux = 0.0f;
    };

    // The inputs and outcome of the last successful selection, for debug logging.
    struct Decision {
        Sample selected;
        bool fromRear = false;
        float frontAvgLux = -1.0f;  // -1 when the front window is empty
        float rearAvgLux = -1.0f;   // -1 when the rear window is empty
        size_t frontCount = 0;
        size_t rearCount = 0;
    };

    void reset();
    bool onFrontSample(float cct, float lux, Sample* outSelected);
    bool onRearSample(float cct, float lux, Sample* outSelected);
    const Decision& lastDecision() const { return mLastDecision; }

    static float applyHbmOffset(float cct, float lux);

private:
    static float averageLux(const std::deque<Sample>& q);
    bool select(Sample* outSelected);

    std::deque<Sample> mFront;
    std::deque<Sample> mRear;
    Decision mLastDecision;
};

}  // namespace vibeos::macan::sensors
