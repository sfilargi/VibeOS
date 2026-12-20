/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include "macan_vibrator/VendorVibratorBackend.h"
#include "macan_vibrator/WaveformTable.h"

#include <aidl/android/hardware/vibrator/BnVibrator.h>
#include <aidl/android/hardware/vibrator/VibrationUsage.h>
#include <android-base/thread_annotations.h>

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <memory>
#include <mutex>
#include <optional>
#include <thread>
#include <vector>

namespace vibeos::macan::haptics {

using aidl::android::hardware::vibrator::BnVibrator;
using aidl::android::hardware::vibrator::Braking;
using aidl::android::hardware::vibrator::CompositeEffect;
using aidl::android::hardware::vibrator::CompositePrimitive;
using aidl::android::hardware::vibrator::CompositePwleV2;
using aidl::android::hardware::vibrator::Effect;
using aidl::android::hardware::vibrator::EffectStrength;
using aidl::android::hardware::vibrator::FrequencyAccelerationMapEntry;
using aidl::android::hardware::vibrator::IVibratorCallback;
using aidl::android::hardware::vibrator::PrimitivePwle;
using aidl::android::hardware::vibrator::VendorEffect;
using aidl::android::hardware::vibrator::VibrationUsage;

/**
 * Standard AOSP AIDL V5 IVibrator implementation for OnePlus 15R (macan).
 *
 * Wraps macan's immutable stock vendor vibrator HAL (which only implements
 * IVibrator.on(ms) plus the IOplusVibrator V2 binder extension) behind the
 * standard Android IVibrator contract: perform(), compose(), setAmplitude(),
 * on(), off(), and getResonantFrequency().
 *
 * Modeled on hardware/interfaces/vibrator/aidl/default/Vibrator.cpp.
 */
class MacanVibrator final : public BnVibrator {
  public:
    static constexpr int32_t kComposeDelayMaxMs = 1000;
    static constexpr int32_t kComposeSizeMax = 256;

    MacanVibrator(std::shared_ptr<WaveformTable> table,
                  std::shared_ptr<IVendorVibratorBackend> backend);
    ~MacanVibrator() override;

    // Context-aware vibration hint delivered by MacanVibratorManager::setVibrationMetadata.
    void setCurrentUsage(VibrationUsage usage);

    // IVibrator AIDL V5 methods:
    ndk::ScopedAStatus getCapabilities(int32_t* _aidl_return) override;
    ndk::ScopedAStatus off() override;
    ndk::ScopedAStatus on(int32_t timeoutMs,
                          const std::shared_ptr<IVibratorCallback>& callback) override;
    ndk::ScopedAStatus perform(Effect effect, EffectStrength strength,
                               const std::shared_ptr<IVibratorCallback>& callback,
                               int32_t* _aidl_return) override;
    ndk::ScopedAStatus getSupportedEffects(std::vector<Effect>* _aidl_return) override;
    ndk::ScopedAStatus setAmplitude(float amplitude) override;
    ndk::ScopedAStatus setExternalControl(bool enabled) override;
    ndk::ScopedAStatus getCompositionDelayMax(int32_t* maxDelayMs) override;
    ndk::ScopedAStatus getCompositionSizeMax(int32_t* maxSize) override;
    ndk::ScopedAStatus getSupportedPrimitives(
            std::vector<CompositePrimitive>* supported) override;
    ndk::ScopedAStatus getPrimitiveDuration(CompositePrimitive primitive,
                                            int32_t* durationMs) override;
    ndk::ScopedAStatus compose(const std::vector<CompositeEffect>& composite,
                               const std::shared_ptr<IVibratorCallback>& callback) override;
    ndk::ScopedAStatus getSupportedAlwaysOnEffects(std::vector<Effect>* _aidl_return) override;
    ndk::ScopedAStatus alwaysOnEnable(int32_t id, Effect effect, EffectStrength strength) override;
    ndk::ScopedAStatus alwaysOnDisable(int32_t id) override;
    ndk::ScopedAStatus getResonantFrequency(float* resonantFreqHz) override;
    ndk::ScopedAStatus getQFactor(float* qFactor) override;
    ndk::ScopedAStatus getFrequencyResolution(float* freqResolutionHz) override;
    ndk::ScopedAStatus getFrequencyMinimum(float* freqMinimumHz) override;
    ndk::ScopedAStatus getBandwidthAmplitudeMap(std::vector<float>* _aidl_return) override;
    ndk::ScopedAStatus getPwlePrimitiveDurationMax(int32_t* durationMs) override;
    ndk::ScopedAStatus getPwleCompositionSizeMax(int32_t* maxSize) override;
    ndk::ScopedAStatus getSupportedBraking(std::vector<Braking>* supported) override;
    ndk::ScopedAStatus composePwle(const std::vector<PrimitivePwle>& composite,
                                   const std::shared_ptr<IVibratorCallback>& callback) override;
    ndk::ScopedAStatus performVendorEffect(
            const VendorEffect& effect,
            const std::shared_ptr<IVibratorCallback>& callback) override;
    ndk::ScopedAStatus getFrequencyToOutputAccelerationMap(
            std::vector<FrequencyAccelerationMapEntry>* _aidl_return) override;
    ndk::ScopedAStatus getPwleV2PrimitiveDurationMaxMillis(int32_t* maxDurationMs) override;
    ndk::ScopedAStatus getPwleV2PrimitiveDurationMinMillis(int32_t* minDurationMs) override;
    ndk::ScopedAStatus getPwleV2CompositionSizeMax(int32_t* maxSize) override;
    ndk::ScopedAStatus composePwleV2(const CompositePwleV2& composite,
                                     const std::shared_ptr<IVibratorCallback>& callback) override;

    binder_status_t dump(int fd, const char** args, uint32_t numArgs) override;

  private:
    struct OneShotCallback {
        explicit OneShotCallback(std::shared_ptr<IVibratorCallback> cb)
            : callback(std::move(cb)) {}

        void fire();

        std::shared_ptr<IVibratorCallback> callback;
        std::atomic_flag fired = ATOMIC_FLAG_INIT;
    };

    struct WorkerStep {
        int32_t delayMs = 0;
        bool triggerLinearMotor = false;
        int32_t waveformId = -1;
        int32_t vmax = 0;
        bool isRtp = false;
        int32_t durationMs = 0;
    };

    struct WorkerTask {
        uint64_t generation = 0;
        std::vector<WorkerStep> steps;
        std::shared_ptr<OneShotCallback> callback;
    };

    enum class ActiveMode {
        NONE,
        VENDOR_ON,
        LINEAR_MOTOR,
        COMPOSE,
    };

    void workerLoop();
    bool isImeUsageLocked() const REQUIRES(mMutex);

    const std::shared_ptr<WaveformTable> mTable;
    const std::shared_ptr<IVendorVibratorBackend> mBackend;

    mutable std::mutex mMutex;
    std::condition_variable mCv;
    bool mShutdown GUARDED_BY(mMutex) = false;
    uint64_t mGeneration GUARDED_BY(mMutex) = 0;
    ActiveMode mActiveMode GUARDED_BY(mMutex) = ActiveMode::NONE;
    bool mActiveIsRtp GUARDED_BY(mMutex) = false;
    int32_t mActiveDurationMs GUARDED_BY(mMutex) = 0;
    std::chrono::steady_clock::time_point mActiveStart GUARDED_BY(mMutex);
    float mCurrentAmplitude GUARDED_BY(mMutex) = 1.0f;
    VibrationUsage mCurrentUsage GUARDED_BY(mMutex) = VibrationUsage::UNKNOWN;
    std::shared_ptr<OneShotCallback> mActiveCallback GUARDED_BY(mMutex);
    std::optional<WorkerTask> mPendingTask GUARDED_BY(mMutex);

    std::thread mWorkerThread;
};

}  // namespace vibeos::macan::haptics
