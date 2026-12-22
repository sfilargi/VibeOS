/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Host gtest suite for devices/macan/sensors (FusionLightMath + MacanSensorPlugin).
 */

#include <gtest/gtest.h>

#include <cmath>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>
#include <memory>
#include <sstream>
#include <string>
#include <vector>

#include "macan_sensors/FusionLightMath.h"
#include "macan_sensors/MacanSensorPlugin.h"

namespace vibeos::macan::sensors {
namespace {

std::string readProfileJson() {
    const char* envPath = std::getenv("MACAN_FUSIONLIGHT_PROFILE");
    std::string path =
            (envPath && envPath[0] != '\0')
                    ? std::string(envPath)
                    : std::string("vendor/vibeos/devices/macan/sensors/fusionlight_profile.json");
    std::ifstream ifs(path);
    EXPECT_TRUE(ifs.is_open()) << "Could not open profile: " << path;
    std::ostringstream oss;
    oss << ifs.rdbuf();
    return oss.str();
}

class FakeCwbProvider final : public CwbAndCalProvider {
public:
    bool captureCwbRgb(const FusionLightRect& /*rect*/, int outRgb[3]) override {
        ++captureCount;
        if (!cwbOk) return false;
        outRgb[0] = rgb[0];
        outRgb[1] = rgb[1];
        outRgb[2] = rgb[2];
        return true;
    }

    void startCalibrationWatch(std::function<void(const std::string&)> onCalJson) override {
        calCallback = std::move(onCalJson);
    }

    void stopCalibrationWatch() override { calCallback = nullptr; }

    int64_t elapsedRealtimeNs() const override { return nowNs; }

    int rgb[3] = {255, 255, 255};
    bool cwbOk = true;
    int captureCount = 0;
    int64_t nowNs = 1000000000LL;
    std::function<void(const std::string&)> calCallback;
};

struct FakeBackendState {
    std::vector<sensor_t> sensors;
    std::map<int32_t, bool> active;
    std::map<int32_t, int64_t> batchPeriod;
    std::vector<sensors_event_t> nextEvents;
    int flushCount = 0;

    SensorHalBackend makeBackend() {
        return SensorHalBackend{
                .ctx = this,
                .connect = [](void*) { return true; },
                .prepareForReconnect = [](void*) {},
                .supportsPolling = [](void*) { return false; },
                .supportsMessageQueues = [](void*) { return true; },
                .poll = [](void*, sensors_event_t*, size_t) -> ssize_t { return 0; },
                .pollFmq = [](void* c, sensors_event_t* buf, size_t maxN) -> ssize_t {
                    auto* s = static_cast<FakeBackendState*>(c);
                    size_t n = std::min(s->nextEvents.size(), maxN);
                    for (size_t i = 0; i < n; ++i) {
                        buf[i] = s->nextEvents[i];
                    }
                    s->nextEvents.erase(s->nextEvents.begin(),
                                        s->nextEvents.begin() + static_cast<ptrdiff_t>(n));
                    return static_cast<ssize_t>(n);
                },
                .getSensorsList = [](void* c, sensor_t* out, size_t maxN) -> size_t {
                    auto* s = static_cast<FakeBackendState*>(c);
                    if (out && maxN > 0) {
                        size_t n = std::min(s->sensors.size(), maxN);
                        std::memcpy(out, s->sensors.data(), n * sizeof(sensor_t));
                    }
                    return s->sensors.size();
                },
                .setOperationMode = [](void*, uint32_t) { return 0; },
                .activate = [](void* c, int32_t h, bool en) {
                    static_cast<FakeBackendState*>(c)->active[h] = en;
                    return 0;
                },
                .batch = [](void* c, int32_t h, int64_t p, int64_t) {
                    static_cast<FakeBackendState*>(c)->batchPeriod[h] = p;
                    return 0;
                },
                .flush = [](void* c, int32_t) {
                    ++static_cast<FakeBackendState*>(c)->flushCount;
                    return 0;
                },
                .injectSensorData = [](void*, const sensors_event_t*) { return 0; },
                .registerDirectChannel = [](void*, const sensors_direct_mem_t*, int32_t*) {
                    return 0;
                },
                .unregisterDirectChannel = [](void*, int32_t) { return 0; },
                .configureDirectChannel = [](void*, int32_t, int32_t,
                                             const struct sensors_direct_cfg_t*) { return 0; },
                .writeWakeLockHandled = [](void*, uint32_t) {},
        };
    }
};

std::vector<sensor_t> makeMacanVendorSensors() {
    sensor_t accel{};
    accel.name = "LSM6DSV Accelerometer";
    accel.vendor = "ST";
    accel.handle = 1;
    accel.type = SENSOR_TYPE_ACCELEROMETER;
    accel.stringType = SENSOR_STRING_TYPE_ACCELEROMETER;
    accel.maxRange = 78.4f;
    accel.resolution = 0.001f;
    accel.power = 0.2f;

    sensor_t rawLight{};
    rawLight.name = "tcs3720 Oplus High_pwm Light Sensor";
    rawLight.vendor = "AMS";
    rawLight.handle = 10;
    rawLight.type = kSensorTypeHighPwmLight;
    rawLight.stringType = "qti.sensor.high_pwm_rgb";
    rawLight.maxRange = 100000.0f;
    rawLight.resolution = 1.0f;
    rawLight.power = 0.1f;

    sensor_t rawCct{};
    rawCct.name = "tcs3720 Oplus High_pwm CCT Sensor";
    rawCct.vendor = "AMS";
    rawCct.handle = 11;
    rawCct.type = kSensorTypeHighPwmCct;
    rawCct.stringType = "qti.sensor.high_pwm_cct";
    rawCct.maxRange = 100000.0f;
    rawCct.resolution = 1.0f;
    rawCct.power = 0.1f;

    sensor_t rearRgb{};
    rearRgb.name = "stk37600 Oplus RGB Sensor Rear";
    rearRgb.vendor = "Sensortek";
    rearRgb.handle = 12;
    rearRgb.type = kSensorTypeRearRgb;
    rearRgb.stringType = "qti.sensor.rgb_rear";
    rearRgb.maxRange = 100000.0f;
    rearRgb.resolution = 1.0f;
    rearRgb.power = 0.1f;

    return {accel, rawLight, rawCct, rearRgb};
}

TEST(MacanSensorsHalTest, ProfileGoldenLeakageAndHbmScaling) {
    FusionLightProfile p;
    std::string err;
    ASSERT_TRUE(parseFusionLightProfileJson(readProfileJson(), &p, &err)) << err;

    EXPECT_EQ(p.cwbRect.left, 764);
    EXPECT_EQ(p.cwbRect.top, 68);
    EXPECT_EQ(p.cwbRect.right, 808);
    EXPECT_EQ(p.cwbRect.bottom, 118);
    EXPECT_EQ(p.cwbPeriodMs, 240);
    EXPECT_EQ(p.tierLMax, 1076);
    EXPECT_EQ(p.tierMMax, 1356);
    EXPECT_EQ(p.brightnessMax, 4095);
    EXPECT_EQ(p.linearityRanges.size(), 9u);

    const int white[3] = {255, 255, 255};
    double leakL[4] = {};
    double leakM[4] = {};
    double leak3515[4] = {};
    double leak4095[4] = {};
    computeScreenLeakage(p, 1076, white, leakL);
    computeScreenLeakage(p, 1356, white, leakM);
    computeScreenLeakage(p, 3515, white, leak3515);
    computeScreenLeakage(p, 4095, white, leak4095);

    for (int ch = 0; ch < 4; ++ch) {
        EXPECT_NEAR(leakL[ch], p.tiers[0].golden[ch][3],
                    std::max(1.0, p.tiers[0].golden[ch][3] * 0.025));
        EXPECT_NEAR(leakM[ch], p.tiers[1].golden[ch][3],
                    std::max(1.0, p.tiers[1].golden[ch][3] * 0.025));
    }
    EXPECT_NEAR(leak4095[3] / leak3515[3], 1772.0 / 784.0, (1772.0 / 784.0) * 0.03);
}

TEST(MacanSensorsHalTest, CompensationBandsAndDeviceCalibration) {
    FusionLightProfile p;
    ASSERT_TRUE(parseFusionLightProfileJson(readProfileJson(), &p));

    const int white[3] = {255, 255, 255};
    double leak[4] = {};
    computeScreenLeakage(p, 3515, white, leak);
    EXPECT_NEAR(computeCompensatedLux(p, 3515, leak, white), 0.0, 1e-6);

    double rawLowC[4] = {leak[0] + 1000.0, leak[1] + 1000.0, leak[2] + 1000.0, leak[3] + 2000.0};
    EXPECT_NEAR(computeCompensatedLux(p, 3515, rawLowC, white), 2000.0 * 0.007340171446, 0.01);

    // Below LowLightAccuracy (1.5 lux) clamps to 0.
    double rawVeryDark[4] = {leak[0], leak[1], leak[2], leak[3] + 100.0};
    EXPECT_DOUBLE_EQ(computeCompensatedLux(p, 3515, rawVeryDark, white), 0.0);

    // Per-device leak calibration doubles H-tier leakage when ratio is 2.0.
    std::ostringstream cal;
    cal << "{";
    const char* cols[4] = {"R_VIEW_", "G_VIEW_", "B_VIEW_", "W_VIEW_"};
    const char* chs[4] = {"R", "G", "B", "C"};
    bool first = true;
    for (int col = 0; col < 4; ++col) {
        for (int ch = 0; ch < 4; ++ch) {
            if (!first) cal << ",";
            first = false;
            cal << "\"" << cols[col] << chs[ch] << "_MAX\":" << (2.0 * p.tiers[2].golden[ch][col]);
        }
    }
    cal << "}";
    ASSERT_TRUE(applyDeviceLeakCalibrationJson(cal.str(), &p));
    double leakScaled[4] = {};
    computeScreenLeakage(p, 3515, white, leakScaled);
    for (int ch = 0; ch < 4; ++ch) {
        EXPECT_NEAR(leakScaled[ch], 2.0 * leak[ch], std::max(1.0, 2.0 * leak[ch] * 0.001));
    }
}

TEST(MacanSensorsHalTest, MedianFilterAndCompensatedCctAndDualSelector) {
    LuxMedianFilter f(8, 60.0f);
    const int64_t step = 200000000LL;
    EXPECT_NEAR(f.filter(100.0f, 1 * step), 100.0f, 1e-4f);
    EXPECT_NEAR(f.filter(120.0f, 2 * step), 110.0f, 1e-4f);
    EXPECT_NEAR(f.filter(105.0f, 3 * step), 105.0f, 1e-4f);
    // >60 lux jump resets window immediately.
    EXPECT_NEAR(f.filter(250.0f, 4 * step), 250.0f, 1e-4f);
    // >2 s gap resets window immediately.
    EXPECT_NEAR(f.filter(240.0f, 4 * step + 2500000000LL), 240.0f, 1e-4f);

    FusionLightProfile p;
    ASSERT_TRUE(parseFusionLightProfileJson(readProfileJson(), &p));
    EXPECT_TRUE(p.tiers[0].hasCctCoeff);
    EXPECT_TRUE(p.tiers[1].hasCctCoeff);
    EXPECT_TRUE(p.tiers[2].hasCctCoeff);

    const int black[3] = {0, 0, 0};
    // Realistic TCS3720 D65-like daylight counts (B photodiode has lower responsivity
    // than R/G under OLED, so CCTCoeff weights B higher) vs warm tungsten counts.
    double daylightRgbc[4] = {12000.0, 15000.0, 7500.0, 34500.0};
    double warmRgbc[4] = {18000.0, 12000.0, 4000.0, 34000.0};
    double outLux = 0.0;
    double daylightCct = computeCompensatedCct(p, 0, daylightRgbc, black, &outLux);
    double warmCct = computeCompensatedCct(p, 0, warmRgbc, black);
    EXPECT_GT(daylightCct, 3500.0);
    EXPECT_LT(daylightCct, 10000.0);
    EXPECT_GT(warmCct, 1800.0);
    EXPECT_LT(warmCct, daylightCct);
    EXPECT_GT(outLux, 100.0);

    // Deterministic mode/algo gating.
    EXPECT_FALSE(fusionRgbNeedsCwbPath(0, 1));
    EXPECT_TRUE(fusionRgbNeedsCwbPath(0, kHighPwmCctAlgoFusion));
    EXPECT_TRUE(fusionRgbNeedsCwbPath(1, 0));
    EXPECT_TRUE(fusionRgbNeedsCwbPath(2, 1));

    // Display-state CWB gate.
    EXPECT_TRUE(isDisplayStateCwbAllowed(kDisplayStateOn));
    EXPECT_TRUE(isDisplayStateCwbAllowed(kDisplayStateVr));
    EXPECT_FALSE(isDisplayStateCwbAllowed(kDisplayStateOff));
    EXPECT_FALSE(isDisplayStateCwbAllowed(kDisplayStateDoze));
    EXPECT_FALSE(isDisplayStateCwbAllowed(kDisplayStateDozeSuspend));

    // Dual front/rear selector chooses whichever side has higher rolling average lux
    // and applies stock +78 K HBM offset above 7775 lux.
    DualAmbientCctSelector sel;
    DualAmbientCctSelector::Sample out;
    ASSERT_TRUE(sel.onFrontSample(5500.0f, 200.0f, &out));
    EXPECT_FLOAT_EQ(out.cct, 5500.0f);
    ASSERT_TRUE(sel.onRearSample(3200.0f, 500.0f, &out));
    EXPECT_FLOAT_EQ(out.cct, 3200.0f);  // rear avg 500 > front avg 200
    ASSERT_TRUE(sel.onFrontSample(6000.0f, 8000.0f, &out));
    // front avg = (200 + 8000)/2 = 4100 > rear 500, and lux 8000 > 7775 -> +78 K
    EXPECT_FLOAT_EQ(out.cct, 6000.0f + kHbmCctOffsetKelvin);
}

TEST(MacanSensorsHalTest, DualSelectorRecordsLastDecisionForLogging) {
    DualAmbientCctSelector sel;
    DualAmbientCctSelector::Sample out;
    EXPECT_EQ(sel.lastDecision().frontCount, 0u);

    ASSERT_TRUE(sel.onFrontSample(5500.0f, 200.0f, &out));
    EXPECT_FALSE(sel.lastDecision().fromRear);
    EXPECT_FLOAT_EQ(sel.lastDecision().selected.cct, 5500.0f);
    EXPECT_FLOAT_EQ(sel.lastDecision().frontAvgLux, 200.0f);
    EXPECT_FLOAT_EQ(sel.lastDecision().rearAvgLux, -1.0f);
    EXPECT_EQ(sel.lastDecision().frontCount, 1u);
    EXPECT_EQ(sel.lastDecision().rearCount, 0u);

    ASSERT_TRUE(sel.onRearSample(3200.0f, 500.0f, &out));
    EXPECT_TRUE(sel.lastDecision().fromRear);
    EXPECT_FLOAT_EQ(sel.lastDecision().selected.cct, 3200.0f);
    EXPECT_FLOAT_EQ(sel.lastDecision().frontAvgLux, 200.0f);
    EXPECT_FLOAT_EQ(sel.lastDecision().rearAvgLux, 500.0f);
    EXPECT_EQ(sel.lastDecision().rearCount, 1u);

    sel.reset();
    EXPECT_EQ(sel.lastDecision().frontCount, 0u);
    EXPECT_EQ(sel.lastDecision().rearCount, 0u);
}

TEST(MacanSensorsHalTest, PluginSynthesizesLightAndRgbAndGatesCwbOnDoze) {
    FakeBackendState fake;
    fake.sensors = makeMacanVendorSensors();
    SensorHalBackend backend = fake.makeBackend();

    auto providerUnique = std::make_unique<FakeCwbProvider>();
    FakeCwbProvider* provider = providerUnique.get();

    MacanSensorPlugin plugin(&backend, std::move(providerUnique), readProfileJson());
    ASSERT_TRUE(plugin.needsDisplayState());

    size_t count = plugin.getSensorsList(nullptr, 0);
    ASSERT_EQ(count, 6u);  // 4 vendor + virtual TYPE_LIGHT + virtual qti.sensor.rgb
    std::vector<sensor_t> list(count);
    plugin.getSensorsList(list.data(), list.size());

    bool foundLight = false;
    bool foundRgb = false;
    for (const auto& s : list) {
        if (s.type == SENSOR_TYPE_LIGHT && s.handle == kVirtualLightHandle) foundLight = true;
        if (s.type == kSensorTypeAmbientRgb && s.handle == kVirtualRgbHandle) foundRgb = true;
    }
    EXPECT_TRUE(foundLight);
    EXPECT_TRUE(foundRgb);

    // Activate virtual light -> activates underlying raw light (handle 10), not rear RGB.
    ASSERT_EQ(plugin.activate(kVirtualLightHandle, true), 0);
    EXPECT_TRUE(fake.active[10]);
    EXPECT_FALSE(fake.active[11]);
    EXPECT_FALSE(fake.active[12]);

    // Compute exact screen-leakage raw counts for white screen at bri=3515.
    FusionLightProfile p;
    ASSERT_TRUE(parseFusionLightProfileJson(readProfileJson(), &p));
    const int white[3] = {255, 255, 255};
    double leak[4] = {};
    computeScreenLeakage(p, 3515, white, leak);

    // Feed raw 33171070 event with pure screen leakage + 2000 C ambient -> compensated lux ~14.68.
    sensors_event_t raw{};
    raw.version = sizeof(sensors_event_t);
    raw.sensor = 10;
    raw.type = kSensorTypeHighPwmLight;
    raw.timestamp = 1000000000LL;
    raw.data[2] = 0.0f;
    raw.data[3] = 3515.0f;
    raw.data[4] = static_cast<float>(leak[0] + 1000.0);
    raw.data[5] = static_cast<float>(leak[1] + 1000.0);
    raw.data[6] = static_cast<float>(leak[2] + 1000.0);
    raw.data[7] = static_cast<float>(leak[3] + 2000.0);
    raw.data[8] = static_cast<float>(kHighPwmCctAlgoFusion);
    fake.nextEvents.push_back(raw);

    sensors_event_t outBuf[8] = {};
    ssize_t n = plugin.pollFmq(outBuf, 8);
    // Raw 33171070 is suppressed (no external client active), only synthetic TYPE_LIGHT emitted.
    ASSERT_EQ(n, 1);
    EXPECT_EQ(outBuf[0].sensor, kVirtualLightHandle);
    EXPECT_EQ(outBuf[0].type, SENSOR_TYPE_LIGHT);
    EXPECT_NEAR(outBuf[0].light, 2000.0f * 0.007340171446f, 0.05f);
    const float lastGoodLux = outBuf[0].light;

    // Enter DOZE (AOD): CWB must NOT be called; virtual light holds last valid lux.
    plugin.onDisplayStateChanged(0, kDisplayStateDoze);
    const int capturesBeforeDoze = provider->captureCount;
    raw.timestamp = 2000000000LL;
    raw.data[4] = 99999.0f;
    raw.data[5] = 99999.0f;
    raw.data[6] = 99999.0f;
    raw.data[7] = 99999.0f;
    fake.nextEvents.push_back(raw);

    n = plugin.pollFmq(outBuf, 8);
    EXPECT_EQ(provider->captureCount, capturesBeforeDoze);
    ASSERT_EQ(n, 1);
    EXPECT_FLOAT_EQ(outBuf[0].light, lastGoodLux);

    // Flush virtual light emits META_DATA_FLUSH_COMPLETE.
    ASSERT_EQ(plugin.flush(kVirtualLightHandle), 0);
    n = plugin.pollFmq(outBuf, 8);
    ASSERT_EQ(n, 1);
    EXPECT_EQ(outBuf[0].type, SENSOR_TYPE_META_DATA);
    EXPECT_EQ(outBuf[0].meta_data.what, META_DATA_FLUSH_COMPLETE);
    EXPECT_EQ(outBuf[0].meta_data.sensor, kVirtualLightHandle);

    // Direct channel on virtual sensor is rejected with -EINVAL.
    EXPECT_LT(plugin.configureDirectChannel(kVirtualLightHandle, 1, nullptr), 0);

    // Activate virtual RGB -> activates 33171070, 33171074, and 33171052.
    plugin.onDisplayStateChanged(0, kDisplayStateOn);
    ASSERT_EQ(plugin.activate(kVirtualRgbHandle, true), 0);
    EXPECT_TRUE(fake.active[10]);
    EXPECT_TRUE(fake.active[11]);
    EXPECT_TRUE(fake.active[12]);

    // Feed rear RGB sample -> emits qti.sensor.rgb with data[0] = CCT, data[9] = lux.
    sensors_event_t rear{};
    rear.version = sizeof(sensors_event_t);
    rear.sensor = 12;
    rear.type = kSensorTypeRearRgb;
    rear.timestamp = 3000000000LL;
    rear.data[0] = 4200.0f;
    rear.data[9] = 350.0f;
    fake.nextEvents.push_back(rear);

    n = plugin.pollFmq(outBuf, 8);
    ASSERT_EQ(n, 1);
    EXPECT_EQ(outBuf[0].sensor, kVirtualRgbHandle);
    EXPECT_EQ(outBuf[0].type, kSensorTypeAmbientRgb);
    EXPECT_FLOAT_EQ(outBuf[0].data[0], 4200.0f);
    EXPECT_FLOAT_EQ(outBuf[0].data[9], 350.0f);

    // Deactivating virtual light keeps 33171070 active while virtual RGB is still active.
    ASSERT_EQ(plugin.activate(kVirtualLightHandle, false), 0);
    EXPECT_TRUE(fake.active[10]);
    // Deactivating virtual RGB turns off all three underlying sensors.
    ASSERT_EQ(plugin.activate(kVirtualRgbHandle, false), 0);
    EXPECT_FALSE(fake.active[10]);
    EXPECT_FALSE(fake.active[11]);
    EXPECT_FALSE(fake.active[12]);
}

}  // namespace
}  // namespace vibeos::macan::sensors
