/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/VendorVibratorBackend.h"

#include "macan_vibrator/WaveformTable.h"

#include <aidl/android/hardware/vibrator/IVibrator.h>
#include <android-base/logging.h>
#include <android-base/thread_annotations.h>
#include <android/binder_ibinder.h>
#include <android/binder_manager.h>
#include <android/binder_parcel.h>
#include <android/binder_status.h>

#include <algorithm>
#include <condition_variable>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

namespace vibeos::macan::haptics {

namespace {

using aidl::android::hardware::vibrator::IVibrator;
using aidl::android::hardware::vibrator::IVibratorCallback;

// Stock vendor HAL binder extension contract verified from
// /odm/bin/hw/vendor.oplus.hardware.vibrator-service and vendor.oplus.hardware.oplusvibrator-V2-ndk.so.
// Reference for AIBinder_getExtension usage:
// hardware/interfaces/tests/extension/vibrator/aidl/client/test-ndk-client.cpp:48.
constexpr const char* kVendorVibratorInstance = "android.hardware.vibrator.IVibrator/default";
constexpr const char* kOplusDescriptor = "vendor.oplus.hardware.oplusvibrator.IOplusVibrator";
constexpr int32_t kOplusExpectedVersion = 2;
constexpr const char* kOplusExpectedHash = "b103e6d812aa472b9c5b7deefd7986fa729ce1a8";

// IOplusVibrator V2 transaction codes (verified from disassembly of vendor.oplus.hardware.vibrator-service).
constexpr transaction_code_t kTxLinearMotorOff = FIRST_CALL_TRANSACTION + 13;       // 14
constexpr transaction_code_t kTxLinearMotorOn = FIRST_CALL_TRANSACTION + 14;        // 15
constexpr transaction_code_t kTxSetVmax = FIRST_CALL_TRANSACTION + 18;              // 19
constexpr transaction_code_t kTxGetSupportFeatures = FIRST_CALL_TRANSACTION + 20;   // 21
constexpr transaction_code_t kTxSetTouchStyle = FIRST_CALL_TRANSACTION + 25;        // 26
constexpr transaction_code_t kTxSetPowerOnSwitch = FIRST_CALL_TRANSACTION + 27;     // 28
constexpr transaction_code_t kTxGetInterfaceHash = 16777214;
constexpr transaction_code_t kTxGetInterfaceVersion = 16777215;

// Proxy-only AIBinder_Class callbacks for IOplusVibrator (never instantiated locally).
void* noopOnCreate(void*) {
    return nullptr;
}
void noopOnDestroy(void*) {}
binder_status_t noopOnTransact(AIBinder*, transaction_code_t, const AParcel*, AParcel*) {
    return STATUS_UNKNOWN_TRANSACTION;
}

const AIBinder_Class* getOplusBinderClass() {
    static const AIBinder_Class* kClass =
            AIBinder_Class_define(kOplusDescriptor, noopOnCreate, noopOnDestroy, noopOnTransact);
    return kClass;
}

bool readAidlString(const AParcel* parcel, std::string* out) {
    auto allocator = [](void* stringData, int32_t length, char** buffer) -> bool {
        if (length <= 0) {
            return false;
        }
        auto* str = static_cast<std::string*>(stringData);
        str->resize(static_cast<size_t>(length - 1));
        *buffer = str->data();
        return true;
    };
    return AParcel_readString(parcel, out, allocator) == STATUS_OK;
}

bool readAidlByteArray(const AParcel* parcel, std::vector<uint8_t>* out) {
    auto allocator = [](void* arrayData, int32_t length, int8_t** buffer) -> bool {
        if (length < 0) {
            return false;
        }
        auto* vec = static_cast<std::vector<uint8_t>*>(arrayData);
        vec->resize(static_cast<size_t>(length));
        *buffer = reinterpret_cast<int8_t*>(vec->data());
        return true;
    };
    return AParcel_readByteArray(parcel, out, allocator) == STATUS_OK;
}

bool checkReplyStatus(const AParcel* reply, const char* op) {
    AStatus* status = nullptr;
    binder_status_t st = AParcel_readStatusHeader(reply, &status);
    if (st != STATUS_OK) {
        LOG(ERROR) << "IOplusVibrator::" << op << " failed reading status header: " << st;
        return false;
    }
    ndk::ScopedAStatus scoped(status);
    if (!scoped.isOk()) {
        LOG(ERROR) << "IOplusVibrator::" << op << " returned error: " << scoped.getDescription();
        return false;
    }
    return true;
}

class BinderVendorVibratorBackend final : public IVendorVibratorBackend {
  public:
    BinderVendorVibratorBackend()
        : mDeathRecipient(AIBinder_DeathRecipient_new(onBinderDied)) {
        AIBinder_DeathRecipient_setOnUnlinked(mDeathRecipient.get(), onBinderUnlinked);
    }

    ~BinderVendorVibratorBackend() override {
        {
            std::lock_guard lock(mMutex);
            mBaseBinder.set(nullptr);
            mExtBinder.set(nullptr);
            mVendorVibrator.reset();
        }
        // Deleting the death recipient triggers onBinderUnlinked for any linked binder.
        AIBinder_DeathRecipient_delete(mDeathRecipient.release());
        std::unique_lock lock(mMutex);
        mDeathCv.wait(lock, [this] { return mLinkedCount == 0; });
    }

    bool linearMotorVibratorOn(int32_t waveformId, int32_t vmax, bool isRtp) override {
        ndk::SpAIBinder ext = getExtBinder();
        if (ext.get() == nullptr) {
            return false;
        }
        int32_t clamped = std::clamp(vmax, 0, WaveformTable::kMaxVmax);
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext.get(), &in) != STATUS_OK) {
            return false;
        }
        binder_status_t st = AParcel_writeInt32(in, waveformId);
        if (st == STATUS_OK) st = AParcel_writeInt32(in, clamped);
        if (st == STATUS_OK) st = AParcel_writeBool(in, isRtp);
        if (st != STATUS_OK) {
            AParcel_delete(in);
            return false;
        }
        st = AIBinder_transact(ext.get(), kTxLinearMotorOn, &in, &out, 0);
        if (st != STATUS_OK) {
            LOG(ERROR) << "IOplusVibrator::linearMotorVibratorOn(" << waveformId << ", " << clamped
                       << ", " << isRtp << ") transact failed: " << st;
            if (out != nullptr) AParcel_delete(out);
            invalidateIfDead(ext);
            return false;
        }
        bool ok = checkReplyStatus(out, "linearMotorVibratorOn");
        AParcel_delete(out);
        return ok;
    }

    bool linearMotorVibratorOff() override {
        ndk::SpAIBinder ext = getExtBinder();
        if (ext.get() == nullptr) {
            return false;
        }
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext.get(), &in) != STATUS_OK) {
            return false;
        }
        binder_status_t st = AIBinder_transact(ext.get(), kTxLinearMotorOff, &in, &out, 0);
        if (st != STATUS_OK) {
            LOG(ERROR) << "IOplusVibrator::linearMotorVibratorOff transact failed: " << st;
            if (out != nullptr) AParcel_delete(out);
            invalidateIfDead(ext);
            return false;
        }
        bool ok = checkReplyStatus(out, "linearMotorVibratorOff");
        AParcel_delete(out);
        return ok;
    }

    bool setVmax(int32_t vmax) override {
        ndk::SpAIBinder ext = getExtBinder();
        if (ext.get() == nullptr) {
            return false;
        }
        int32_t rounded = WaveformTable::roundVmaxStep(vmax);
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext.get(), &in) != STATUS_OK) {
            return false;
        }
        if (AParcel_writeInt32(in, rounded) != STATUS_OK) {
            AParcel_delete(in);
            return false;
        }
        binder_status_t st = AIBinder_transact(ext.get(), kTxSetVmax, &in, &out, 0);
        if (st != STATUS_OK) {
            LOG(ERROR) << "IOplusVibrator::setVmax(" << rounded << ") transact failed: " << st;
            if (out != nullptr) AParcel_delete(out);
            invalidateIfDead(ext);
            return false;
        }
        bool ok = checkReplyStatus(out, "setVmax");
        AParcel_delete(out);
        return ok;
    }

    bool setTouchStyle(int32_t style) override {
        ndk::SpAIBinder ext = getExtBinder();
        if (ext.get() == nullptr) {
            return false;
        }
        return transactSetTouchStyle(ext.get(), style);
    }

    bool vendorOn(int32_t timeoutMs, const std::shared_ptr<IVibratorCallback>& cb) override {
        std::shared_ptr<IVibrator> vib = getVendorVibrator();
        if (vib == nullptr) {
            return false;
        }
        ndk::ScopedAStatus st = vib->on(timeoutMs, cb);
        if (!st.isOk()) {
            LOG(ERROR) << "Vendor IVibrator::on(" << timeoutMs
                       << ") failed: " << st.getDescription();
            if (st.getExceptionCode() == EX_TRANSACTION_FAILED) {
                resetConnection();
            }
            return false;
        }
        return true;
    }

    bool vendorOff() override {
        std::shared_ptr<IVibrator> vib = getVendorVibrator();
        if (vib == nullptr) {
            return false;
        }
        ndk::ScopedAStatus st = vib->off();
        if (!st.isOk()) {
            LOG(ERROR) << "Vendor IVibrator::off() failed: " << st.getDescription();
            if (st.getExceptionCode() == EX_TRANSACTION_FAILED) {
                resetConnection();
            }
            return false;
        }
        return true;
    }

    std::string describeStatus() const override {
        std::lock_guard lock(mMutex);
        std::ostringstream ss;
        ss << "vendorInstance=" << kVendorVibratorInstance
           << " connected=" << (mExtBinder.get() != nullptr && AIBinder_isAlive(mExtBinder.get()))
           << " oplusVersion=" << mInterfaceVersion << " oplusHash=" << mInterfaceHash
           << " features=[" << mSupportFeatures << "]";
        return ss.str();
    }

  private:
    static void onBinderDied(void* cookie) {
        auto* self = static_cast<BinderVendorVibratorBackend*>(cookie);
        if (self != nullptr) {
            LOG(WARNING) << "Vendor vibrator HAL died; resetting connection";
            self->resetConnection();
        }
    }

    static void onBinderUnlinked(void* cookie) {
        auto* self = static_cast<BinderVendorVibratorBackend*>(cookie);
        if (self != nullptr) {
            {
                std::lock_guard lock(self->mMutex);
                if (self->mLinkedCount > 0) {
                    --self->mLinkedCount;
                }
            }
            self->mDeathCv.notify_all();
        }
    }

    void resetConnection() {
        std::lock_guard lock(mMutex);
        mBaseBinder.set(nullptr);
        mExtBinder.set(nullptr);
        mVendorVibrator.reset();
        mInterfaceVersion = -1;
        mInterfaceHash.clear();
        mSupportFeatures.clear();
    }

    void invalidateIfDead(const ndk::SpAIBinder& binder) {
        if (binder.get() != nullptr && !AIBinder_isAlive(binder.get())) {
            resetConnection();
        }
    }

    ndk::SpAIBinder getExtBinder() {
        std::lock_guard lock(mMutex);
        ensureConnectedLocked();
        return mExtBinder;
    }

    std::shared_ptr<IVibrator> getVendorVibrator() {
        std::lock_guard lock(mMutex);
        ensureConnectedLocked();
        return mVendorVibrator;
    }

    static bool queryInterfaceVersion(AIBinder* ext, int32_t* versionOut) {
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext, &in) != STATUS_OK) {
            return false;
        }
        binder_status_t st = AIBinder_transact(ext, kTxGetInterfaceVersion, &in, &out, 0);
        if (st != STATUS_OK) {
            if (out != nullptr) AParcel_delete(out);
            return false;
        }
        bool ok = checkReplyStatus(out, "getInterfaceVersion") &&
                  AParcel_readInt32(out, versionOut) == STATUS_OK;
        AParcel_delete(out);
        return ok;
    }

    static bool queryInterfaceHash(AIBinder* ext, std::string* hashOut) {
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext, &in) != STATUS_OK) {
            return false;
        }
        binder_status_t st = AIBinder_transact(ext, kTxGetInterfaceHash, &in, &out, 0);
        if (st != STATUS_OK) {
            if (out != nullptr) AParcel_delete(out);
            return false;
        }
        bool ok = checkReplyStatus(out, "getInterfaceHash") && readAidlString(out, hashOut);
        AParcel_delete(out);
        return ok;
    }

    static std::string querySupportFeatures(AIBinder* ext) {
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext, &in) != STATUS_OK) {
            return {};
        }
        binder_status_t st = AIBinder_transact(ext, kTxGetSupportFeatures, &in, &out, 0);
        if (st != STATUS_OK) {
            if (out != nullptr) AParcel_delete(out);
            return {};
        }
        std::vector<uint8_t> bytes;
        bool ok = checkReplyStatus(out, "getSupportFeatures") && readAidlByteArray(out, &bytes);
        AParcel_delete(out);
        if (!ok || bytes.empty()) {
            return {};
        }
        std::string raw(reinterpret_cast<const char*>(bytes.data()), bytes.size());
        std::replace(raw.begin(), raw.end(), '\n', ',');
        while (!raw.empty() && (raw.back() == ',' || raw.back() == '\r')) {
            raw.pop_back();
        }
        return raw;
    }

    static bool transactSetTouchStyle(AIBinder* ext, int32_t style) {
        int32_t clamped = (style == 1) ? 1 : 0;
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext, &in) != STATUS_OK) {
            return false;
        }
        if (AParcel_writeInt32(in, clamped) != STATUS_OK) {
            AParcel_delete(in);
            return false;
        }
        binder_status_t st = AIBinder_transact(ext, kTxSetTouchStyle, &in, &out, 0);
        if (st != STATUS_OK) {
            if (out != nullptr) AParcel_delete(out);
            return false;
        }
        bool ok = checkReplyStatus(out, "setVibratorTouchStyle");
        AParcel_delete(out);
        return ok;
    }

    static bool transactSetPowerOnSwitch(AIBinder* ext, bool enabled) {
        AParcel* in = nullptr;
        AParcel* out = nullptr;
        if (AIBinder_prepareTransaction(ext, &in) != STATUS_OK) {
            return false;
        }
        const char* val = enabled ? "ON" : "OFF";
        if (AParcel_writeString(in, val, static_cast<int32_t>(std::char_traits<char>::length(val))) !=
            STATUS_OK) {
            AParcel_delete(in);
            return false;
        }
        binder_status_t st = AIBinder_transact(ext, kTxSetPowerOnSwitch, &in, &out, 0);
        if (st != STATUS_OK) {
            if (out != nullptr) AParcel_delete(out);
            return false;
        }
        bool ok = checkReplyStatus(out, "setPowerOnVibratorSwitch");
        AParcel_delete(out);
        return ok;
    }

    void ensureConnectedLocked() REQUIRES(mMutex) {
        if (mExtBinder.get() != nullptr && AIBinder_isAlive(mExtBinder.get()) &&
            mVendorVibrator != nullptr) {
            return;
        }

        mBaseBinder.set(nullptr);
        mExtBinder.set(nullptr);
        mVendorVibrator.reset();
        mInterfaceVersion = -1;
        mInterfaceHash.clear();
        mSupportFeatures.clear();

        ndk::SpAIBinder base(AServiceManager_checkService(kVendorVibratorInstance));
        if (base.get() == nullptr) {
            LOG(ERROR) << kVendorVibratorInstance << " is not yet registered";
            return;
        }

        std::shared_ptr<IVibrator> vib = IVibrator::fromBinder(base);
        if (vib == nullptr) {
            LOG(ERROR) << kVendorVibratorInstance << ": IVibrator::fromBinder returned null";
            return;
        }

        ndk::SpAIBinder ext;
        binder_status_t st = AIBinder_getExtension(base.get(), ext.getR());
        if (st != STATUS_OK || ext.get() == nullptr) {
            LOG(ERROR) << kVendorVibratorInstance << ": AIBinder_getExtension failed (" << st << ")";
            return;
        }

        if (!AIBinder_associateClass(ext.get(), getOplusBinderClass())) {
            LOG(ERROR) << kVendorVibratorInstance << ": extension descriptor mismatch (expected "
                       << kOplusDescriptor << ")";
            return;
        }

        int32_t version = -1;
        if (!queryInterfaceVersion(ext.get(), &version) || version < kOplusExpectedVersion) {
            LOG(ERROR) << kOplusDescriptor << ": version mismatch (got V" << version
                       << ", expected >= V" << kOplusExpectedVersion << ")";
            return;
        }

        std::string hash;
        if (!queryInterfaceHash(ext.get(), &hash)) {
            LOG(ERROR) << kOplusDescriptor << ": failed to query interface hash";
            return;
        }
        if (version == kOplusExpectedVersion && hash != kOplusExpectedHash) {
            LOG(ERROR) << kOplusDescriptor << ": hash mismatch (got " << hash << ", expected "
                       << kOplusExpectedHash << ")";
            return;
        }

        if (AIBinder_linkToDeath(ext.get(), mDeathRecipient.get(), this) == STATUS_OK) {
            ++mLinkedCount;
        } else {
            LOG(WARNING) << "Failed to linkToDeath on " << kOplusDescriptor;
        }

        mSupportFeatures = querySupportFeatures(ext.get());
        mInterfaceVersion = version;
        mInterfaceHash = std::move(hash);
        mBaseBinder = std::move(base);
        mExtBinder = std::move(ext);
        mVendorVibrator = std::move(vib);

        // Apply macan's crisp touch-style default and power-on switch.
        transactSetTouchStyle(mExtBinder.get(), /*style=*/0);
        transactSetPowerOnSwitch(mExtBinder.get(), /*enabled=*/true);

        LOG(INFO) << "Connected to " << kOplusDescriptor << " V" << mInterfaceVersion
                  << " (" << mSupportFeatures << ")";
    }

    mutable std::mutex mMutex;
    std::condition_variable mDeathCv;
    ndk::ScopedAIBinder_DeathRecipient mDeathRecipient;
    size_t mLinkedCount GUARDED_BY(mMutex) = 0;

    ndk::SpAIBinder mBaseBinder GUARDED_BY(mMutex);
    ndk::SpAIBinder mExtBinder GUARDED_BY(mMutex);
    std::shared_ptr<IVibrator> mVendorVibrator GUARDED_BY(mMutex);
    int32_t mInterfaceVersion GUARDED_BY(mMutex) = -1;
    std::string mInterfaceHash GUARDED_BY(mMutex);
    std::string mSupportFeatures GUARDED_BY(mMutex);
};

}  // namespace

std::shared_ptr<IVendorVibratorBackend> createBinderVendorVibratorBackend() {
    return std::make_shared<BinderVendorVibratorBackend>();
}

}  // namespace vibeos::macan::haptics
