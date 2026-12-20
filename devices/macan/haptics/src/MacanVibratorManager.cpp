/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/MacanVibratorManager.h"

#include <android-base/logging.h>

#include <cstdio>

namespace vibeos::macan::haptics {

MacanVibratorManager::MacanVibratorManager(std::shared_ptr<MacanVibrator> vibrator)
    : mVibrator(std::move(vibrator)) {}

ndk::ScopedAStatus MacanVibratorManager::getCapabilities(int32_t* _aidl_return) {
    *_aidl_return = IVibratorManager::CAP_CONTEXT_AWARE_VIBRATION;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibratorManager::getVibratorIds(std::vector<int32_t>* _aidl_return) {
    *_aidl_return = {kDefaultVibratorId};
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibratorManager::getVibrator(int32_t vibratorId,
                                                     std::shared_ptr<IVibrator>* _aidl_return) {
    if (vibratorId == kDefaultVibratorId) {
        *_aidl_return = mVibrator;
        return ndk::ScopedAStatus::ok();
    }
    *_aidl_return = nullptr;
    return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
}

ndk::ScopedAStatus MacanVibratorManager::prepareSynced(
        const std::vector<int32_t>& /*vibratorIds*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::triggerSynced(
        const std::shared_ptr<IVibratorCallback>& /*callback*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::cancelSynced() {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::startSession(
        const std::vector<int32_t>& /*vibratorIds*/, const VibrationSessionConfig& /*config*/,
        const std::shared_ptr<IVibratorCallback>& /*callback*/,
        std::shared_ptr<IVibrationSession>* _aidl_return) {
    *_aidl_return = nullptr;
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::clearSessions() {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::startHapticGeneratorSession(
        const std::vector<int32_t>& /*vibratorIds*/, const HapticGeneratorConfig& /*config*/,
        const std::shared_ptr<IVibratorCallback>& /*callback*/,
        HapticGeneratorSession* /*_aidl_return*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibratorManager::setVibrationMetadata(
        const std::vector<VibrationMetadata>& metadata) {
    // Validation mirrors hardware/interfaces/vibrator/aidl/default/VibratorManager.cpp:158-194
    // and hardware/interfaces/vibrator/aidl/vts/VtsHalVibratorManagerTargetTest.cpp.
    if (metadata.empty()) {
        LOG(ERROR) << "setVibrationMetadata: metadata list is empty";
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    constexpr uint32_t kValidMask = 1u << kDefaultVibratorId;
    VibrationUsage resolvedUsage = VibrationUsage::UNKNOWN;
    for (const VibrationMetadata& entry : metadata) {
        if (entry.vibratorMask != 0 && (entry.vibratorMask & ~kValidMask) != 0) {
            LOG(ERROR) << "setVibrationMetadata: invalid vibratorMask " << entry.vibratorMask;
            return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }

        bool validUsage = false;
        for (VibrationUsage candidate : ndk::enum_range<VibrationUsage>()) {
            if (entry.usage == candidate) {
                validUsage = true;
                break;
            }
        }
        if (!validUsage) {
            LOG(ERROR) << "setVibrationMetadata: invalid usage";
            return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }
        resolvedUsage = entry.usage;
    }

    mVibrator->setCurrentUsage(resolvedUsage);
    return ndk::ScopedAStatus::ok();
}

binder_status_t MacanVibratorManager::dump(int fd, const char** args, uint32_t numArgs) {
    dprintf(fd, "VibeOS MacanVibratorManager HAL (vibratorIds=[%d]):\n", kDefaultVibratorId);
    return mVibrator->dump(fd, args, numArgs);
}

}  // namespace vibeos::macan::haptics
