/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Device-side Binder client for stock macan vendor HALs:
 * - vendor.oplus.hardware.cwb.ICwbService/default (AIDL V2, hash checked)
 * - vendor.oplus.hardware.oplusSensor.ISensorFeature/default (AIDL V1, hash checked)
 *
 * Exports the C ABI factory symbol createSensorHalPlugin() loaded by AOSP
 * SensorDevice via ro.vibeos.sensor.hal_wrapper_lib.
 */

#include <android-base/file.h>
#include <android-base/properties.h>
#include <android/binder_auto_utils.h>
#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <android/binder_parcel.h>
#include <android/binder_parcel_utils.h>
#include <android/binder_status.h>
#include <binder/IBinder.h>
#include <binder/IServiceManager.h>
#include <binder/Parcel.h>
#include <log/log.h>
#include <sensorservice/SensorHalPlugin.h>
#include <utils/String16.h>
#include <utils/SystemClock.h>

#include <algorithm>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "macan_sensors/MacanSensorPlugin.h"

namespace vibeos::macan::sensors {
namespace {

constexpr uint32_t kTxGetInterfaceHash = 16777214;
constexpr uint32_t kTxGetInterfaceVersion = 16777215;

// Verified in stock CPH2771_17.0.1.200EX01 /vendor/lib64/libcwb_qcom_aidl.so
// and /odm/etc/vintf/manifest/manifest_oplus_cwb_aidl.xml.
constexpr char kCwbDescriptor[] = "vendor.oplus.hardware.cwb.ICwbService";
constexpr char kCwbInstance[] = "vendor.oplus.hardware.cwb.ICwbService/default";
constexpr int32_t kCwbVersion = 2;
constexpr char kCwbHash[] = "4fb4cb02257f0df716d661457e6c7f315e5eea4a";
constexpr uint32_t kTxGetCwbValue = 11;
constexpr int32_t kCwbFeatureFusionLight = 1;
constexpr int32_t kCwbErrorOk = 0;
constexpr int32_t kCwbErrorBlackScreen = 3;

// Verified in stock CPH2771_17.0.1.200EX01
// /odm/etc/vintf/manifest/manifest_oplusSensor_aidl.xml and
// /system_ext/lib64/libsensorserviceextimpl.so (OplusFusionLightConfig::loadLeakFromHal).
constexpr char kSensorFeatureDescriptor[] = "vendor.oplus.hardware.oplusSensor.ISensorFeature";
constexpr char kSensorFeatureInstance[] =
        "vendor.oplus.hardware.oplusSensor.ISensorFeature/default";
constexpr int32_t kSensorFeatureVersion = 1;
constexpr char kSensorFeatureHash[] = "11597a0080b32caa5e6b8494d84965bb46d77eb6";
constexpr uint32_t kTxGetSensorCalibrationData = 2;

constexpr char kProfilePathProp[] = "ro.vibeos.sensor.fusionlight_profile";
constexpr char kDefaultProfilePath[] = "/product/etc/vibeos/fusionlight_profile.json";

void* noopOnCreate(void*) { return nullptr; }
void noopOnDestroy(void*) {}
binder_status_t noopOnTransact(AIBinder*, transaction_code_t, const AParcel*, AParcel*) {
    return STATUS_UNKNOWN_TRANSACTION;
}

const AIBinder_Class* getCwbClass() {
    static const AIBinder_Class* kClass =
            AIBinder_Class_define(kCwbDescriptor, noopOnCreate, noopOnDestroy, noopOnTransact);
    return kClass;
}

bool checkNdkContract(AIBinder* binder, const char* instance, int32_t expectedVersion,
                      const char* expectedHash) {
    int32_t version = -1;
    {
        ndk::ScopedAParcel in;
        ndk::ScopedAParcel out;
        if (AIBinder_prepareTransaction(binder, in.getR()) != STATUS_OK) return false;
        if (AIBinder_transact(binder, kTxGetInterfaceVersion, in.getR(), out.getR(), 0) !=
            STATUS_OK) {
            return false;
        }
        ndk::ScopedAStatus status;
        if (AParcel_readStatusHeader(out.get(), status.getR()) != STATUS_OK || !status.isOk()) {
            return false;
        }
        if (AParcel_readInt32(out.get(), &version) != STATUS_OK) return false;
    }

    std::string hash;
    {
        ndk::ScopedAParcel in;
        ndk::ScopedAParcel out;
        if (AIBinder_prepareTransaction(binder, in.getR()) != STATUS_OK) return false;
        if (AIBinder_transact(binder, kTxGetInterfaceHash, in.getR(), out.getR(), 0) != STATUS_OK) {
            return false;
        }
        ndk::ScopedAStatus status;
        if (AParcel_readStatusHeader(out.get(), status.getR()) != STATUS_OK || !status.isOk()) {
            return false;
        }
        if (ndk::AParcel_readData(out.get(), &hash) != STATUS_OK) return false;
    }

    ALOGI("MacanSensors: %s version=%d hash=%s", instance, version, hash.c_str());
    if (version < expectedVersion) {
        ALOGE("MacanSensors: %s version %d < %d", instance, version, expectedVersion);
        return false;
    }
    if (version == expectedVersion && hash != expectedHash) {
        ALOGE("MacanSensors: %s hash mismatch (expected %s)", instance, expectedHash);
        return false;
    }
    return true;
}

bool checkLibBinderContract(const android::sp<android::IBinder>& binder, const char* descriptor,
                            const char* instance, int32_t expectedVersion,
                            const char* expectedHash) {
    int32_t version = -1;
    {
        android::Parcel data;
        android::Parcel reply;
        if (data.writeInterfaceToken(android::String16(descriptor)) != android::NO_ERROR ||
            binder->transact(kTxGetInterfaceVersion, data, &reply) != android::NO_ERROR ||
            reply.readExceptionCode() != 0 || reply.readInt32(&version) != android::NO_ERROR) {
            ALOGE("MacanSensors: %s getInterfaceVersion failed", instance);
            return false;
        }
    }

    std::string hash;
    {
        android::Parcel data;
        android::Parcel reply;
        if (data.writeInterfaceToken(android::String16(descriptor)) != android::NO_ERROR ||
            binder->transact(kTxGetInterfaceHash, data, &reply) != android::NO_ERROR ||
            reply.readExceptionCode() != 0 || reply.readUtf8FromUtf16(&hash) != android::NO_ERROR) {
            ALOGE("MacanSensors: %s getInterfaceHash failed", instance);
            return false;
        }
    }

    ALOGI("MacanSensors: %s version=%d hash=%s", instance, version, hash.c_str());
    if (version < expectedVersion) {
        ALOGE("MacanSensors: %s version %d < %d", instance, version, expectedVersion);
        return false;
    }
    if (version == expectedVersion && hash != expectedHash) {
        ALOGE("MacanSensors: %s hash mismatch (expected %s)", instance, expectedHash);
        return false;
    }
    return true;
}

class BinderCwbAndCalProvider final : public CwbAndCalProvider {
public:
    BinderCwbAndCalProvider() = default;
    ~BinderCwbAndCalProvider() override { stopCalibrationWatch(); }

    bool captureCwbRgb(const FusionLightRect& rect, int outRgb[3]) override {
        std::lock_guard<std::mutex> lock(mCwbLock);
        if (mCwbBinder.get() == nullptr || !AIBinder_isAlive(mCwbBinder.get())) {
            ndk::SpAIBinder binder(AServiceManager_checkService(kCwbInstance));
            if (binder.get() == nullptr) {
                return false;
            }
            if (!AIBinder_associateClass(binder.get(), getCwbClass()) ||
                !checkNdkContract(binder.get(), kCwbInstance, kCwbVersion, kCwbHash)) {
                return false;
            }
            mCwbBinder = std::move(binder);
        }

        ndk::ScopedAParcel in;
        ndk::ScopedAParcel out;
        if (AIBinder_prepareTransaction(mCwbBinder.get(), in.getR()) != STATUS_OK) {
            mCwbBinder.set(nullptr);
            return false;
        }

        if (AParcel_writeInt32(in.get(), kCwbFeatureFusionLight) != STATUS_OK ||
            AParcel_writeInt32(in.get(), 1) != STATUS_OK ||
            AParcel_writeInt32(in.get(), 20) != STATUS_OK ||
            AParcel_writeInt32(in.get(), rect.left) != STATUS_OK ||
            AParcel_writeInt32(in.get(), rect.top) != STATUS_OK ||
            AParcel_writeInt32(in.get(), rect.right) != STATUS_OK ||
            AParcel_writeInt32(in.get(), rect.bottom) != STATUS_OK ||
            AParcel_writeInt32(in.get(), 4) != STATUS_OK) {
            return false;
        }

        binder_status_t txStatus =
                AIBinder_transact(mCwbBinder.get(), kTxGetCwbValue, in.getR(), out.getR(), 0);
        if (txStatus != STATUS_OK) {
            ALOGW("MacanSensors: ICwbService.getCwbValue transact failed (%d)", txStatus);
            mCwbBinder.set(nullptr);
            return false;
        }

        ndk::ScopedAStatus status;
        int32_t cwbError = -1;
        std::vector<int32_t> rgb;
        if (AParcel_readStatusHeader(out.get(), status.getR()) != STATUS_OK || !status.isOk() ||
            AParcel_readInt32(out.get(), &cwbError) != STATUS_OK ||
            ndk::AParcel_readData(out.get(), &rgb) != STATUS_OK) {
            ALOGW("MacanSensors: ICwbService.getCwbValue reply parse error");
            return false;
        }

        if (cwbError != mLastCwbError) {
            // ICwbService reports why a capture failed only through this code; log each change.
            ALOGW("MacanSensors: ICwbService.getCwbValue error code %d (was %d), %zu values",
                  cwbError, mLastCwbError, rgb.size());
            mLastCwbError = cwbError;
        }
        if (cwbError == kCwbErrorBlackScreen) {
            outRgb[0] = outRgb[1] = outRgb[2] = 0;
            return true;
        }
        if (cwbError != kCwbErrorOk || rgb.size() < 3) {
            return false;
        }

        outRgb[0] = std::clamp(rgb[0], 0, 255);
        outRgb[1] = std::clamp(rgb[1], 0, 255);
        outRgb[2] = std::clamp(rgb[2], 0, 255);
        return true;
    }

    void startCalibrationWatch(std::function<void(const std::string&)> onCalJson) override {
        auto state = std::make_shared<CallbackState>();
        state->onCalJson = std::move(onCalJson);
        mCallbackState = state;
        mRegCallback = android::sp<SensorFeatureRegCallback>::make(state);

        android::sp<android::IServiceManager> sm = android::defaultServiceManager();
        if (sm != nullptr) {
            android::status_t st = sm->registerForNotifications(
                    android::String16(kSensorFeatureInstance), mRegCallback);
            if (st != android::OK) {
                ALOGE("MacanSensors: registerForNotifications(%s) failed (%d)",
                      kSensorFeatureInstance, st);
            }
        }
    }

    void stopCalibrationWatch() override {
        if (mRegCallback != nullptr) {
            android::sp<android::IServiceManager> sm = android::defaultServiceManager();
            if (sm != nullptr) {
                sm->unregisterForNotifications(android::String16(kSensorFeatureInstance),
                                               mRegCallback);
            }
            mRegCallback.clear();
        }
        if (mCallbackState != nullptr) {
            std::lock_guard<std::mutex> lock(mCallbackState->lock);
            mCallbackState->onCalJson = nullptr;
        }
    }

    int64_t elapsedRealtimeNs() const override { return android::elapsedRealtimeNano(); }

private:
    struct CallbackState {
        std::mutex lock;
        std::function<void(const std::string&)> onCalJson;
        bool done = false;
    };

    class SensorFeatureRegCallback final : public android::IServiceManager::LocalRegistrationCallback {
    public:
        explicit SensorFeatureRegCallback(std::shared_ptr<CallbackState> state)
            : mState(std::move(state)) {}

        void onServiceRegistration(const android::String16& /*instance*/,
                                   const android::sp<android::IBinder>& binder) override {
            if (binder == nullptr || mState == nullptr) return;
            {
                std::lock_guard<std::mutex> lock(mState->lock);
                if (!mState->onCalJson || mState->done) return;
            }
            if (!checkLibBinderContract(binder, kSensorFeatureDescriptor, kSensorFeatureInstance,
                                        kSensorFeatureVersion, kSensorFeatureHash)) {
                return;
            }

            android::Parcel data;
            android::Parcel reply;
            if (data.writeInterfaceToken(android::String16(kSensorFeatureDescriptor)) !=
                        android::NO_ERROR ||
                data.writeInt32(kSensorTypeHighPwmLight) != android::NO_ERROR) {
                return;
            }
            if (binder->transact(kTxGetSensorCalibrationData, data, &reply) != android::NO_ERROR) {
                ALOGE("MacanSensors: getSensorCalibrationData transact failed");
                return;
            }
            std::string calJson;
            if (reply.readExceptionCode() != 0 ||
                reply.readUtf8FromUtf16(&calJson) != android::NO_ERROR) {
                ALOGE("MacanSensors: getSensorCalibrationData reply error");
                return;
            }

            std::function<void(const std::string&)> cb;
            {
                std::lock_guard<std::mutex> lock(mState->lock);
                if (!mState->onCalJson || mState->done) return;
                mState->done = true;
                cb = mState->onCalJson;
            }
            if (cb && !calJson.empty()) {
                cb(calJson);
            }
        }

    private:
        std::shared_ptr<CallbackState> mState;
    };

    std::mutex mCwbLock;
    ndk::SpAIBinder mCwbBinder;
    int32_t mLastCwbError = kCwbErrorOk;  // guarded by mCwbLock
    std::shared_ptr<CallbackState> mCallbackState;
    android::sp<SensorFeatureRegCallback> mRegCallback;
};

}  // namespace
}  // namespace vibeos::macan::sensors

extern "C" __attribute__((visibility("default"))) SensorHalPlugin* createSensorHalPlugin(
        const SensorHalBackend* backend) {
    if (backend == nullptr) {
        return nullptr;
    }
    const std::string profilePath = android::base::GetProperty(
            vibeos::macan::sensors::kProfilePathProp,
            vibeos::macan::sensors::kDefaultProfilePath);
    std::string profileJson;
    if (!profilePath.empty() && !android::base::ReadFileToString(profilePath, &profileJson)) {
        ALOGE("MacanSensors: could not read calibration profile %s", profilePath.c_str());
    }
    auto provider = std::make_unique<vibeos::macan::sensors::BinderCwbAndCalProvider>();
    auto* plugin = new vibeos::macan::sensors::MacanSensorPlugin(backend, std::move(provider),
                                                                 profileJson);
    return plugin->asCPlugin();
}
