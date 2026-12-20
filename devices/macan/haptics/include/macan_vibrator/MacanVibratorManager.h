/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include "macan_vibrator/MacanVibrator.h"

#include <aidl/android/hardware/vibrator/BnVibratorManager.h>

#include <cstdint>
#include <memory>
#include <vector>

namespace vibeos::macan::haptics {

using aidl::android::hardware::vibrator::BnVibratorManager;
using aidl::android::hardware::vibrator::HapticGeneratorConfig;
using aidl::android::hardware::vibrator::HapticGeneratorSession;
using aidl::android::hardware::vibrator::IVibrationSession;
using aidl::android::hardware::vibrator::IVibrator;
using aidl::android::hardware::vibrator::IVibratorCallback;
using aidl::android::hardware::vibrator::VibrationMetadata;
using aidl::android::hardware::vibrator::VibrationSessionConfig;

/**
 * Standard AOSP AIDL V5 IVibratorManager implementation for OnePlus 15R (macan).
 *
 * Exposes the single MacanVibrator (ID 0) wrapping stock vendor IVibrator/default +
 * IOplusVibrator V2 so unmodified AOSP VibratorManagerService selects our HAL via
 * VintfHalVibratorManager (IVibratorManager/default takes precedence over IVibrator/default).
 *
 * Modeled on hardware/interfaces/vibrator/aidl/default/VibratorManager.cpp.
 */
class MacanVibratorManager final : public BnVibratorManager {
  public:
    static constexpr int32_t kDefaultVibratorId = 0;

    explicit MacanVibratorManager(std::shared_ptr<MacanVibrator> vibrator);

    ndk::ScopedAStatus getCapabilities(int32_t* _aidl_return) override;
    ndk::ScopedAStatus getVibratorIds(std::vector<int32_t>* _aidl_return) override;
    ndk::ScopedAStatus getVibrator(int32_t vibratorId,
                                   std::shared_ptr<IVibrator>* _aidl_return) override;
    ndk::ScopedAStatus prepareSynced(const std::vector<int32_t>& vibratorIds) override;
    ndk::ScopedAStatus triggerSynced(const std::shared_ptr<IVibratorCallback>& callback) override;
    ndk::ScopedAStatus cancelSynced() override;
    ndk::ScopedAStatus startSession(const std::vector<int32_t>& vibratorIds,
                                    const VibrationSessionConfig& config,
                                    const std::shared_ptr<IVibratorCallback>& callback,
                                    std::shared_ptr<IVibrationSession>* _aidl_return) override;
    ndk::ScopedAStatus clearSessions() override;
    ndk::ScopedAStatus startHapticGeneratorSession(
            const std::vector<int32_t>& vibratorIds, const HapticGeneratorConfig& config,
            const std::shared_ptr<IVibratorCallback>& callback,
            HapticGeneratorSession* _aidl_return) override;
    ndk::ScopedAStatus setVibrationMetadata(
            const std::vector<VibrationMetadata>& metadata) override;

    binder_status_t dump(int fd, const char** args, uint32_t numArgs) override;

  private:
    const std::shared_ptr<MacanVibrator> mVibrator;
};

}  // namespace vibeos::macan::haptics
