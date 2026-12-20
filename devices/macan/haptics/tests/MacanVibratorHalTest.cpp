/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/MacanVibrator.h"
#include "macan_vibrator/MacanVibratorManager.h"
#include "macan_vibrator/VendorVibratorBackend.h"
#include "macan_vibrator/WaveformTable.h"

#include <aidl/android/hardware/vibrator/BnVibratorCallback.h>
#include <gtest/gtest.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <filesystem>
#include <future>
#include <limits>
#include <mutex>
#include <string>
#include <vector>

namespace vibeos::macan::haptics {
namespace {

using aidl::android::hardware::vibrator::BnVibratorCallback;
using aidl::android::hardware::vibrator::CompositeEffect;
using aidl::android::hardware::vibrator::CompositePrimitive;
using aidl::android::hardware::vibrator::Effect;
using aidl::android::hardware::vibrator::EffectStrength;
using aidl::android::hardware::vibrator::IVibrator;
using aidl::android::hardware::vibrator::IVibratorCallback;
using aidl::android::hardware::vibrator::IVibratorManager;
using aidl::android::hardware::vibrator::VibrationMetadata;
using aidl::android::hardware::vibrator::VibrationUsage;

// Subset of stock /my_product/etc/vibrator/effect_waveform.xml with short durations
// for fast deterministic timing tests alongside real-stock XML tests.
constexpr const char* kFastTestXml = R"xml(<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<vibration_effect_map>
<effect effect_id="0" waveform_id="1" duration="10" type="RAM" usage="TOUCH" desc="effect_weakest_short_vibrate_once"/>
<effect effect_id="1" waveform_id="2" duration="12" type="RAM" usage="TOUCH" desc="effect_weak_short_vibrate_once"/>
<effect effect_id="2" waveform_id="3" duration="20" type="RAM" usage="TOUCH" desc="effect_moderate_short_vibrate_once"/>
<effect effect_id="3" waveform_id="46" duration="200" type="RTP" usage="TOUCH" desc="effect_moderate_short_vibrate_twice"/>
<effect effect_id="4" waveform_id="41" duration="30" type="RTP" usage="RINGTONE" desc="effect_notification_symphonic"/>
<effect effect_id="5" waveform_id="42" duration="30" type="RTP" usage="RINGTONE" desc="effect_notification_streak"/>
<effect effect_id="6" waveform_id="43" duration="30" type="RTP" usage="RINGTONE" desc="effect_notification_heartbeat"/>
<effect effect_id="7" waveform_id="44" duration="30" type="RTP" usage="RINGTONE" desc="effect_notification_remind"/>
<effect effect_id="8" waveform_id="45" duration="30" type="RTP" usage="RINGTONE" desc="effect_notification_rapid"/>
<effect effect_id="10" waveform_id="14" duration="8" type="RAM" usage="TOUCH" desc="effect_other_small_scale"/>
<effect effect_id="49" waveform_id="4" duration="15" type="RAM" usage="TOUCH" desc="effect_customized_three_dimension_touch"/>
<effect effect_id="53" waveform_id="5" duration="15" type="RAM" usage="TOUCH" desc="effect_customized_rush_left_to_right"/>
<effect effect_id="68" waveform_id="7" duration="10" type="RAM" usage="TOUCH" desc="effect_customized_weak_granular"/>
<effect effect_id="69" waveform_id="6" duration="12" type="RAM" usage="TOUCH" desc="effect_customized_strong_granular"/>
<effect effect_id="74" waveform_id="55" duration="25" type="RTP" usage="TOUCH" desc="effect_customized_breathe_spread_out"/>
<effect effect_id="157" waveform_id="110" duration="10" type="RTP" usage="TOUCH" desc="effect_other_keyboard_weak"/>
<effect effect_id="158" waveform_id="111" duration="10" type="RTP" usage="TOUCH" desc="effect_other_keyboard_medium"/>
<effect effect_id="159" waveform_id="112" duration="10" type="RTP" usage="TOUCH" desc="effect_other_keyboard_strong"/>
</vibration_effect_map>
)xml";

struct LinearMotorCall {
    int32_t waveformId = -1;
    int32_t vmax = 0;
    bool isRtp = false;
};

class MockVendorVibratorBackend final : public IVendorVibratorBackend {
  public:
    bool linearMotorVibratorOn(int32_t waveformId, int32_t vmax, bool isRtp) override {
        std::lock_guard lock(mMutex);
        if (failNextCall) {
            failNextCall = false;
            return false;
        }
        linearMotorOnCalls.push_back({waveformId, vmax, isRtp});
        return true;
    }

    bool linearMotorVibratorOff() override {
        std::lock_guard lock(mMutex);
        ++linearMotorOffCount;
        return true;
    }

    bool setVmax(int32_t vmax) override {
        std::lock_guard lock(mMutex);
        if (failNextCall) {
            failNextCall = false;
            return false;
        }
        vmaxCalls.push_back(vmax);
        return true;
    }

    bool setTouchStyle(int32_t style) override {
        std::lock_guard lock(mMutex);
        touchStyleCalls.push_back(style);
        return true;
    }

    bool vendorOn(int32_t timeoutMs, const std::shared_ptr<IVibratorCallback>& cb) override {
        std::lock_guard lock(mMutex);
        if (failNextCall) {
            failNextCall = false;
            return false;
        }
        vendorOnDurations.push_back(timeoutMs);
        lastVendorCallback = cb;
        return true;
    }

    bool vendorOff() override {
        std::lock_guard lock(mMutex);
        ++vendorOffCount;
        return true;
    }

    std::string describeStatus() const override { return "mock"; }

    mutable std::mutex mMutex;
    bool failNextCall = false;
    std::vector<LinearMotorCall> linearMotorOnCalls;
    int linearMotorOffCount = 0;
    std::vector<int32_t> vmaxCalls;
    std::vector<int32_t> touchStyleCalls;
    std::vector<int32_t> vendorOnDurations;
    int vendorOffCount = 0;
    std::shared_ptr<IVibratorCallback> lastVendorCallback;
};

class TestCallback final : public BnVibratorCallback {
  public:
    ndk::ScopedAStatus onComplete() override {
        if (++callCount == 1) {
            mPromise.set_value();
        }
        return ndk::ScopedAStatus::ok();
    }

    std::future_status waitFor(std::chrono::milliseconds timeout) {
        return mFuture.wait_for(timeout);
    }

    std::atomic<int> callCount{0};

  private:
    std::promise<void> mPromise;
    std::future<void> mFuture{mPromise.get_future()};
};

std::string findStockVibratorDir() {
    if (const char* env = std::getenv("MACAN_VIBRATOR_DATA_DIR"); env != nullptr && *env != '\0') {
        return env;
    }
    const std::vector<std::string> candidates = {
            "vendor/oneplus/macan/ports/my_product/etc/vibrator",
            "/src/vendor/oneplus/macan/ports/my_product/etc/vibrator",
    };
    for (const std::string& dir : candidates) {
        if (std::filesystem::exists(dir + "/effect_waveform.xml")) {
            return dir;
        }
    }
    return {};
}

class MacanVibratorHalTest : public ::testing::Test {
  protected:
    void SetUp() override {
        mTable = std::make_shared<WaveformTable>();
        ASSERT_TRUE(mTable->parseXmlString(kFastTestXml));
        mBackend = std::make_shared<MockVendorVibratorBackend>();
        mVibrator = ndk::SharedRefBase::make<MacanVibrator>(mTable, mBackend);
        mManager = ndk::SharedRefBase::make<MacanVibratorManager>(mVibrator);
    }

    std::shared_ptr<WaveformTable> mTable;
    std::shared_ptr<MockVendorVibratorBackend> mBackend;
    std::shared_ptr<MacanVibrator> mVibrator;
    std::shared_ptr<MacanVibratorManager> mManager;
};

TEST(WaveformTableUnitTest, ParsesStockXmlAndOverridePrecedence) {
    const std::string stockDir = findStockVibratorDir();
    if (stockDir.empty()) {
        GTEST_SKIP() << "Stock vibrator XMLs not staged (set MACAN_VIBRATOR_DATA_DIR)";
    }

    WaveformTable table;
    ASSERT_TRUE(table.loadFromDir(stockDir));
    EXPECT_GT(table.size(), 400u);

    // Verify override entry took precedence (effect 185 -> wf 206, 20150ms, RTP).
    const WaveformEntry* override185 = table.getByEffectId(185);
    ASSERT_NE(override185, nullptr);
    EXPECT_EQ(override185->waveformId, 206);
    EXPECT_EQ(override185->durationMs, 20150);
    EXPECT_TRUE(override185->isRtp);

    // Verify all 12 standard mapped AOSP effects resolve to exact stock waveforms.
    auto checkEffect = [&](Effect effect, bool isIme, int32_t expectedId, int32_t expectedWf,
                           int32_t expectedDur, bool expectedRtp) {
        const WaveformEntry* e = table.resolveEffect(effect, isIme);
        ASSERT_NE(e, nullptr) << "Missing effect " << static_cast<int>(effect);
        EXPECT_EQ(e->effectId, expectedId);
        EXPECT_EQ(e->waveformId, expectedWf);
        EXPECT_EQ(e->durationMs, expectedDur);
        EXPECT_EQ(e->isRtp, expectedRtp);
    };

    checkEffect(Effect::CLICK, false, 0, 1, 35, false);
    checkEffect(Effect::CLICK, true, 157, 110, 36, true);
    checkEffect(Effect::DOUBLE_CLICK, false, 3, 46, 480, true);
    checkEffect(Effect::TICK, false, 68, 7, 30, false);
    checkEffect(Effect::TICK, true, 157, 110, 36, true);
    checkEffect(Effect::THUD, false, 2, 3, 110, false);
    checkEffect(Effect::POP, false, 69, 6, 45, false);
    checkEffect(Effect::POP, true, 159, 112, 36, true);
    checkEffect(Effect::HEAVY_CLICK, false, 1, 2, 45, false);
    checkEffect(Effect::HEAVY_CLICK, true, 158, 111, 36, true);
    checkEffect(Effect::TEXTURE_TICK, false, 10, 14, 15, false);
    checkEffect(Effect::RINGTONE_1, false, 4, 41, 2760, true);
    checkEffect(Effect::RINGTONE_2, false, 5, 42, 2101, true);
    checkEffect(Effect::RINGTONE_3, false, 6, 43, 3968, true);
    checkEffect(Effect::RINGTONE_4, false, 7, 44, 6000, true);
    checkEffect(Effect::RINGTONE_5, false, 8, 45, 4516, true);

    // Verify all 8 non-NOOP primitives resolve to exact stock waveforms.
    auto checkPrim = [&](CompositePrimitive prim, int32_t expectedId, int32_t expectedWf,
                         int32_t expectedDur, bool expectedRtp) {
        const WaveformEntry* e = table.resolvePrimitive(prim, false);
        ASSERT_NE(e, nullptr) << "Missing primitive " << static_cast<int>(prim);
        EXPECT_EQ(e->effectId, expectedId);
        EXPECT_EQ(e->waveformId, expectedWf);
        EXPECT_EQ(e->durationMs, expectedDur);
        EXPECT_EQ(e->isRtp, expectedRtp);
    };
    checkPrim(CompositePrimitive::CLICK, 0, 1, 35, false);
    checkPrim(CompositePrimitive::THUD, 2, 3, 110, false);
    checkPrim(CompositePrimitive::SPIN, 53, 5, 110, false);
    checkPrim(CompositePrimitive::QUICK_RISE, 49, 4, 80, false);
    checkPrim(CompositePrimitive::SLOW_RISE, 74, 55, 620, true);
    checkPrim(CompositePrimitive::QUICK_FALL, 69, 6, 45, false);
    checkPrim(CompositePrimitive::LIGHT_TICK, 68, 7, 30, false);
    checkPrim(CompositePrimitive::LOW_TICK, 10, 14, 15, false);

    EXPECT_EQ(table.getSupportedEffects().size(), 12u);
    EXPECT_EQ(table.getSupportedPrimitives().size(), 9u);
}

TEST(WaveformTableUnitTest, OverrideReplacesBaseAndSkipsMalformed) {
    WaveformTable table;
    ASSERT_TRUE(table.parseXmlString(R"xml(
        <vibration_effect_map>
            <!-- comment with <effect effect_id="0" waveform_id="99" duration="99"/> -->
            <effect effect_id="0" waveform_id="1" duration="35" type="RAM"/>
            <effect effect_id="bad" waveform_id="1" duration="35" type="RAM"/>
            <effect effect_id="99" waveform_id="1" duration="0" type="RAM"/>
        </vibration_effect_map>
    )xml"));
    EXPECT_EQ(table.size(), 1u);
    EXPECT_EQ(table.getByEffectId(0)->waveformId, 1);

    ASSERT_TRUE(table.parseXmlString(R"xml(
        <vibration_effect_map>
            <effect effect_id="0" waveform_id="7" duration="50" type="RTP"/>
        </vibration_effect_map>
    )xml"));
    EXPECT_EQ(table.getByEffectId(0)->waveformId, 7);
    EXPECT_EQ(table.getByEffectId(0)->durationMs, 50);
    EXPECT_TRUE(table.getByEffectId(0)->isRtp);
}

TEST(WaveformTableUnitTest, VmaxConversionsMatchStockBounds) {
    EXPECT_EQ(WaveformTable::effectStrengthToVmax(EffectStrength::LIGHT), 800);
    EXPECT_EQ(WaveformTable::effectStrengthToVmax(EffectStrength::MEDIUM), 1600);
    EXPECT_EQ(WaveformTable::effectStrengthToVmax(EffectStrength::STRONG), 2400);

    EXPECT_EQ(WaveformTable::scaleToVmax(0.0f), 0);
    EXPECT_EQ(WaveformTable::scaleToVmax(-0.5f), 0);
    EXPECT_EQ(WaveformTable::scaleToVmax(std::numeric_limits<float>::quiet_NaN()), 0);
    EXPECT_EQ(WaveformTable::scaleToVmax(0.5f), 1550);
    EXPECT_EQ(WaveformTable::scaleToVmax(1.0f), 2400);

    EXPECT_EQ(WaveformTable::roundVmaxStep(1549), 1500);
    EXPECT_EQ(WaveformTable::roundVmaxStep(1550), 1600);
    EXPECT_EQ(WaveformTable::roundVmaxStep(3000), 2400);

    EXPECT_EQ(WaveformTable::amplitudeToVmax(0.01f), 700);
    EXPECT_EQ(WaveformTable::amplitudeToVmax(0.5f), 1600);
    EXPECT_EQ(WaveformTable::amplitudeToVmax(1.0f), 2400);
}

TEST_F(MacanVibratorHalTest, ManagerCapabilitiesIdsAndUnsupportedOps) {
    int32_t caps = 0;
    ASSERT_TRUE(mManager->getCapabilities(&caps).isOk());
    EXPECT_EQ(caps, IVibratorManager::CAP_CONTEXT_AWARE_VIBRATION);

    std::vector<int32_t> ids;
    ASSERT_TRUE(mManager->getVibratorIds(&ids).isOk());
    ASSERT_EQ(ids.size(), 1u);
    EXPECT_EQ(ids[0], 0);

    std::shared_ptr<IVibrator> vib;
    ASSERT_TRUE(mManager->getVibrator(0, &vib).isOk());
    EXPECT_EQ(vib.get(), mVibrator.get());

    std::shared_ptr<IVibrator> invalidVib;
    auto badStatus = mManager->getVibrator(1, &invalidVib);
    EXPECT_EQ(badStatus.getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    EXPECT_EQ(invalidVib, nullptr);

    EXPECT_EQ(mManager->prepareSynced({0}).getExceptionCode(), EX_UNSUPPORTED_OPERATION);
    EXPECT_EQ(mManager->triggerSynced(nullptr).getExceptionCode(), EX_UNSUPPORTED_OPERATION);
    EXPECT_EQ(mManager->cancelSynced().getExceptionCode(), EX_UNSUPPORTED_OPERATION);
    EXPECT_EQ(mManager->clearSessions().getExceptionCode(), EX_UNSUPPORTED_OPERATION);
}

TEST_F(MacanVibratorHalTest, ContextAwareImeRoutingSelectsKeyboardWaveforms) {
    // Reject empty metadata and out-of-range vibrator masks per VTS.
    EXPECT_EQ(mManager->setVibrationMetadata({}).getExceptionCode(), EX_ILLEGAL_ARGUMENT);

    VibrationMetadata badMask;
    badMask.vibratorMask = 1 << 2;
    badMask.usage = VibrationUsage::TOUCH;
    EXPECT_EQ(mManager->setVibrationMetadata({badMask}).getExceptionCode(), EX_ILLEGAL_ARGUMENT);

    // Switch to IME_FEEDBACK via wildcard mask 0 (matches SetVibrationMetadataStep.java).
    VibrationMetadata imeMeta;
    imeMeta.vibratorMask = 0;
    imeMeta.usage = VibrationUsage::IME_FEEDBACK;
    ASSERT_TRUE(mManager->setVibrationMetadata({imeMeta}).isOk());

    int32_t dur = 0;
    ASSERT_TRUE(mVibrator->perform(Effect::CLICK, EffectStrength::MEDIUM, nullptr, &dur).isOk());
    ASSERT_EQ(mBackend->linearMotorOnCalls.size(), 1u);
    EXPECT_EQ(mBackend->linearMotorOnCalls[0].waveformId, 110);  // effect 157 keyboard_weak
    EXPECT_TRUE(mBackend->linearMotorOnCalls[0].isRtp);

    // Switch back to TOUCH.
    VibrationMetadata touchMeta;
    touchMeta.vibratorMask = 1;
    touchMeta.usage = VibrationUsage::TOUCH;
    ASSERT_TRUE(mManager->setVibrationMetadata({touchMeta}).isOk());

    ASSERT_TRUE(mVibrator->perform(Effect::CLICK, EffectStrength::STRONG, nullptr, &dur).isOk());
    ASSERT_EQ(mBackend->linearMotorOnCalls.size(), 2u);
    EXPECT_EQ(mBackend->linearMotorOnCalls[1].waveformId, 1);  // effect 0 SRAM
    EXPECT_FALSE(mBackend->linearMotorOnCalls[1].isRtp);
    EXPECT_EQ(mBackend->linearMotorOnCalls[1].vmax, 2400);
}

TEST_F(MacanVibratorHalTest, CapabilitiesResonantFrequencyAndRequiredPrimitives) {
    int32_t caps = 0;
    ASSERT_TRUE(mVibrator->getCapabilities(&caps).isOk());
    EXPECT_EQ(caps, IVibrator::CAP_ON_CALLBACK | IVibrator::CAP_PERFORM_CALLBACK |
                            IVibrator::CAP_AMPLITUDE_CONTROL | IVibrator::CAP_COMPOSE_EFFECTS |
                            IVibrator::CAP_GET_RESONANT_FREQUENCY);

    float f0 = 0.0f;
    ASSERT_TRUE(mVibrator->getResonantFrequency(&f0).isOk());
    EXPECT_FLOAT_EQ(f0, 170.0f);

    float q = 0.0f;
    EXPECT_EQ(mVibrator->getQFactor(&q).getExceptionCode(), EX_UNSUPPORTED_OPERATION);
    EXPECT_EQ(mVibrator->setExternalControl(true).getExceptionCode(), EX_UNSUPPORTED_OPERATION);

    std::vector<CompositePrimitive> prims;
    ASSERT_TRUE(mVibrator->getSupportedPrimitives(&prims).isOk());
    const std::vector<CompositePrimitive> vtsRequired = {
            CompositePrimitive::NOOP,       CompositePrimitive::CLICK,
            CompositePrimitive::QUICK_RISE, CompositePrimitive::SLOW_RISE,
            CompositePrimitive::QUICK_FALL, CompositePrimitive::LIGHT_TICK,
            CompositePrimitive::LOW_TICK,
    };
    for (CompositePrimitive req : vtsRequired) {
        EXPECT_NE(std::find(prims.begin(), prims.end(), req), prims.end());
        int32_t dur = -1;
        ASSERT_TRUE(mVibrator->getPrimitiveDuration(req, &dur).isOk());
        if (req == CompositePrimitive::NOOP) {
            EXPECT_EQ(dur, 0);
        } else {
            EXPECT_GT(dur, 0);
        }
    }
}

TEST_F(MacanVibratorHalTest, PerformSupportedAndUnsupportedEffectsWithCallback) {
    std::vector<Effect> supported;
    ASSERT_TRUE(mVibrator->getSupportedEffects(&supported).isOk());
    EXPECT_EQ(supported.size(), 12u);

    auto cb = ndk::SharedRefBase::make<TestCallback>();
    int32_t lengthMs = 0;
    ASSERT_TRUE(mVibrator->perform(Effect::TEXTURE_TICK, EffectStrength::LIGHT, cb, &lengthMs)
                        .isOk());
    EXPECT_EQ(lengthMs, 8);
    EXPECT_EQ(cb->waitFor(std::chrono::milliseconds(500)), std::future_status::ready);
    EXPECT_EQ(cb->callCount.load(), 1);
    ASSERT_EQ(mBackend->linearMotorOnCalls.size(), 1u);
    EXPECT_EQ(mBackend->linearMotorOnCalls[0].waveformId, 14);
    EXPECT_EQ(mBackend->linearMotorOnCalls[0].vmax, 800);

    // Unsupported effect & invalid strength return EX_UNSUPPORTED_OPERATION per VTS.
    EXPECT_EQ(mVibrator->perform(Effect::RINGTONE_15, EffectStrength::MEDIUM, nullptr, &lengthMs)
                      .getExceptionCode(),
              EX_UNSUPPORTED_OPERATION);
    EXPECT_EQ(mVibrator
                      ->perform(Effect::CLICK, static_cast<EffectStrength>(99), nullptr, &lengthMs)
                      .getExceptionCode(),
              EX_UNSUPPORTED_OPERATION);
}

TEST_F(MacanVibratorHalTest, OffPreservesShortRamClickAndStopsLongRtp) {
    // Short RAM click (<= 66 ms): off() must NOT clip it via linearMotorVibratorOff().
    int32_t lengthMs = 0;
    ASSERT_TRUE(mVibrator->perform(Effect::CLICK, EffectStrength::MEDIUM, nullptr, &lengthMs)
                        .isOk());
    ASSERT_TRUE(mVibrator->off().isOk());
    EXPECT_EQ(mBackend->linearMotorOffCount, 0);

    // RTP effect (200 ms): off() must stop it immediately and fire callback once.
    auto cb = ndk::SharedRefBase::make<TestCallback>();
    ASSERT_TRUE(mVibrator->perform(Effect::DOUBLE_CLICK, EffectStrength::STRONG, cb, &lengthMs)
                        .isOk());
    ASSERT_TRUE(mVibrator->off().isOk());
    EXPECT_EQ(mBackend->linearMotorOffCount, 1);
    EXPECT_EQ(cb->waitFor(std::chrono::milliseconds(500)), std::future_status::ready);
    EXPECT_EQ(cb->callCount.load(), 1);
}

TEST_F(MacanVibratorHalTest, ComposeBoundariesExecutionAndCancellation) {
    int32_t maxDelay = 0;
    int32_t maxSize = 0;
    ASSERT_TRUE(mVibrator->getCompositionDelayMax(&maxDelay).isOk());
    ASSERT_TRUE(mVibrator->getCompositionSizeMax(&maxSize).isOk());

    // Size > max -> EX_ILLEGAL_ARGUMENT.
    std::vector<CompositeEffect> tooMany(maxSize + 1);
    for (auto& e : tooMany) {
        e.primitive = CompositePrimitive::CLICK;
        e.scale = 1.0f;
        e.delayMs = 0;
    }
    EXPECT_EQ(mVibrator->compose(tooMany, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);

    // Delay > maxDelay or < 0 -> EX_ILLEGAL_ARGUMENT.
    CompositeEffect badDelay;
    badDelay.primitive = CompositePrimitive::CLICK;
    badDelay.scale = 1.0f;
    badDelay.delayMs = maxDelay + 1;
    EXPECT_EQ(mVibrator->compose({badDelay}, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    badDelay.delayMs = -1;
    EXPECT_EQ(mVibrator->compose({badDelay}, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);

    // Scale out of [0.0, 1.0] or NaN -> EX_ILLEGAL_ARGUMENT.
    CompositeEffect badScale;
    badScale.primitive = CompositePrimitive::CLICK;
    badScale.delayMs = 0;
    badScale.scale = -0.01f;
    EXPECT_EQ(mVibrator->compose({badScale}, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    badScale.scale = 1.01f;
    EXPECT_EQ(mVibrator->compose({badScale}, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    badScale.scale = std::numeric_limits<float>::quiet_NaN();
    EXPECT_EQ(mVibrator->compose({badScale}, nullptr).getExceptionCode(), EX_ILLEGAL_ARGUMENT);

    // Unsupported primitive -> EX_UNSUPPORTED_OPERATION.
    CompositeEffect badPrim;
    badPrim.primitive = static_cast<CompositePrimitive>(99);
    badPrim.scale = 1.0f;
    badPrim.delayMs = 0;
    EXPECT_EQ(mVibrator->compose({badPrim}, nullptr).getExceptionCode(), EX_UNSUPPORTED_OPERATION);

    // Valid composition: NOOP + zero-scale CLICK (silent) + LOW_TICK(0.5) + CLICK(1.0).
    CompositeEffect e0;
    e0.primitive = CompositePrimitive::NOOP;
    e0.delayMs = 5;
    e0.scale = 0.0f;

    CompositeEffect e1;
    e1.primitive = CompositePrimitive::CLICK;
    e1.delayMs = 0;
    e1.scale = 0.0f;

    CompositeEffect e2;
    e2.primitive = CompositePrimitive::LOW_TICK;
    e2.delayMs = 5;
    e2.scale = 0.5f;

    CompositeEffect e3;
    e3.primitive = CompositePrimitive::CLICK;
    e3.delayMs = 5;
    e3.scale = 1.0f;

    auto cb = ndk::SharedRefBase::make<TestCallback>();
    ASSERT_TRUE(mVibrator->compose({e0, e1, e2, e3}, cb).isOk());
    EXPECT_EQ(cb->waitFor(std::chrono::milliseconds(1000)), std::future_status::ready);
    EXPECT_EQ(cb->callCount.load(), 1);

    std::lock_guard lock(mBackend->mMutex);
    ASSERT_EQ(mBackend->linearMotorOnCalls.size(), 2u);
    EXPECT_EQ(mBackend->linearMotorOnCalls[0].waveformId, 14);  // LOW_TICK
    EXPECT_EQ(mBackend->linearMotorOnCalls[0].vmax, 1550);
    EXPECT_EQ(mBackend->linearMotorOnCalls[1].waveformId, 1);  // CLICK
    EXPECT_EQ(mBackend->linearMotorOnCalls[1].vmax, 2400);
}

TEST_F(MacanVibratorHalTest, AmplitudeControlAndVendorOnOffForwarding) {
    EXPECT_EQ(mVibrator->setAmplitude(0.0f).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    EXPECT_EQ(mVibrator->setAmplitude(-0.1f).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    EXPECT_EQ(mVibrator->setAmplitude(1.1f).getExceptionCode(), EX_ILLEGAL_ARGUMENT);
    EXPECT_EQ(mVibrator->setAmplitude(std::numeric_limits<float>::quiet_NaN()).getExceptionCode(),
              EX_ILLEGAL_ARGUMENT);

    ASSERT_TRUE(mVibrator->setAmplitude(0.5f).isOk());
    ASSERT_EQ(mBackend->vmaxCalls.size(), 1u);
    EXPECT_EQ(mBackend->vmaxCalls[0], 1600);

    auto cb = ndk::SharedRefBase::make<TestCallback>();
    ASSERT_TRUE(mVibrator->on(250, cb).isOk());
    ASSERT_EQ(mBackend->vendorOnDurations.size(), 1u);
    EXPECT_EQ(mBackend->vendorOnDurations[0], 250);
    ASSERT_NE(mBackend->lastVendorCallback, nullptr);

    // off() stops vendor vibrator, resets amplitude to 1.0, and guarantees callback fires once.
    ASSERT_TRUE(mVibrator->off().isOk());
    EXPECT_EQ(mBackend->vendorOffCount, 1);
    EXPECT_EQ(cb->waitFor(std::chrono::milliseconds(500)), std::future_status::ready);
    EXPECT_EQ(cb->callCount.load(), 1);

    // Late vendor callback after off() must NOT double-fire the client callback.
    ASSERT_TRUE(mBackend->lastVendorCallback->onComplete().isOk());
    EXPECT_EQ(cb->callCount.load(), 1);

    // Subsequent on() uses reset amplitude 1.0 -> vmax 2400.
    ASSERT_TRUE(mVibrator->on(100, nullptr).isOk());
    EXPECT_EQ(mBackend->vmaxCalls.back(), 2400);
}

TEST(MacanVibratorEmptyTableTest, MissingXmlReportsNoSupportedEffectsOrPrimitives) {
    auto emptyTable = std::make_shared<WaveformTable>();
    auto backend = std::make_shared<MockVendorVibratorBackend>();
    auto vib = ndk::SharedRefBase::make<MacanVibrator>(emptyTable, backend);

    int32_t caps = 0;
    ASSERT_TRUE(vib->getCapabilities(&caps).isOk());
    EXPECT_EQ(caps & IVibrator::CAP_COMPOSE_EFFECTS, 0);

    std::vector<Effect> effects;
    ASSERT_TRUE(vib->getSupportedEffects(&effects).isOk());
    EXPECT_TRUE(effects.empty());

    std::vector<CompositePrimitive> prims;
    ASSERT_TRUE(vib->getSupportedPrimitives(&prims).isOk());
    EXPECT_TRUE(prims.empty());

    int32_t dur = 0;
    EXPECT_EQ(vib->perform(Effect::CLICK, EffectStrength::MEDIUM, nullptr, &dur).getExceptionCode(),
              EX_UNSUPPORTED_OPERATION);
}

}  // namespace
}  // namespace vibeos::macan::haptics
