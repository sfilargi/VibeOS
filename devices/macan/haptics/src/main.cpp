/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/MacanVibrator.h"
#include "macan_vibrator/MacanVibratorManager.h"
#include "macan_vibrator/VendorVibratorBackend.h"
#include "macan_vibrator/WaveformTable.h"

#include <android-base/logging.h>
#include <android/binder_manager.h>
#include <android/binder_process.h>

#include <cstdlib>
#include <memory>
#include <string>

using vibeos::macan::haptics::MacanVibrator;
using vibeos::macan::haptics::MacanVibratorManager;
using vibeos::macan::haptics::WaveformTable;

int main(int /*argc*/, char* argv[]) {
    android::base::InitLogging(argv, android::base::LogdLogger(android::base::SYSTEM));

    // Reference: hardware/interfaces/vibrator/aidl/default/main.cpp.
    // Reserve extra binder threads because this HAL calls into the stock vendor IVibrator
    // service and receives async IVibratorCallback::onComplete callbacks from it.
    ABinderProcess_setThreadPoolMaxThreadCount(4);
    ABinderProcess_startThreadPool();

    auto table = std::make_shared<WaveformTable>();
    if (!table->loadFromDir(WaveformTable::kDefaultConfigDir)) {
        LOG(ERROR) << "Waveform table failed to load from " << WaveformTable::kDefaultConfigDir
                   << "; predefined effects and compose primitives will report unsupported";
    }

    auto backend = vibeos::macan::haptics::createBinderVendorVibratorBackend();
    auto vibrator = ndk::SharedRefBase::make<MacanVibrator>(std::move(table), std::move(backend));
    auto manager = ndk::SharedRefBase::make<MacanVibratorManager>(std::move(vibrator));

    const std::string instance =
            std::string(MacanVibratorManager::descriptor) + "/default";
    binder_status_t status =
            AServiceManager_addService(manager->asBinder().get(), instance.c_str());
    CHECK_EQ(status, STATUS_OK) << "Failed to register " << instance;

    LOG(INFO) << "Registered " << instance;
    ABinderProcess_joinThreadPool();
    return EXIT_FAILURE;  // unreachable
}
