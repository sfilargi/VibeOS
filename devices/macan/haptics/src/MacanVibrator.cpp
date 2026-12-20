/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_vibrator/MacanVibrator.h"

#include <aidl/android/hardware/vibrator/BnVibratorCallback.h>
#include <android-base/logging.h>

#include <cstdio>
#include <functional>
#include <utility>

namespace vibeos::macan::haptics {

namespace {

using aidl::android::hardware::vibrator::BnVibratorCallback;

class ForwardingCallback final : public BnVibratorCallback {
  public:
    explicit ForwardingCallback(std::function<void()> onDone) : mOnDone(std::move(onDone)) {}

    ndk::ScopedAStatus onComplete() override {
        if (mOnDone) {
            mOnDone();
        }
        return ndk::ScopedAStatus::ok();
    }

  private:
    std::function<void()> mOnDone;
};

bool isValidEffectStrength(EffectStrength strength) {
    return strength == EffectStrength::LIGHT || strength == EffectStrength::MEDIUM ||
           strength == EffectStrength::STRONG;
}

}  // namespace

void MacanVibrator::OneShotCallback::fire() {
    if (callback != nullptr && !fired.test_and_set()) {
        ndk::ScopedAStatus st = callback->onComplete();
        if (!st.isOk()) {
            LOG(WARNING) << "IVibratorCallback::onComplete failed: " << st.getDescription();
        }
    }
}

MacanVibrator::MacanVibrator(std::shared_ptr<WaveformTable> table,
                             std::shared_ptr<IVendorVibratorBackend> backend)
    : mTable(std::move(table)),
      mBackend(std::move(backend)),
      mWorkerThread(&MacanVibrator::workerLoop, this) {}

MacanVibrator::~MacanVibrator() {
    {
        std::lock_guard lock(mMutex);
        mShutdown = true;
        ++mGeneration;
        mPendingTask.reset();
        mActiveCallback.reset();
    }
    mCv.notify_all();
    if (mWorkerThread.joinable()) {
        mWorkerThread.join();
    }
}

void MacanVibrator::setCurrentUsage(VibrationUsage usage) {
    std::lock_guard lock(mMutex);
    mCurrentUsage = usage;
}

bool MacanVibrator::isImeUsageLocked() const {
    return mCurrentUsage == VibrationUsage::IME_FEEDBACK;
}

void MacanVibrator::workerLoop() {
    while (true) {
        WorkerTask task;
        {
            std::unique_lock lock(mMutex);
            mCv.wait(lock, [this] { return mShutdown || mPendingTask.has_value(); });
            if (mShutdown) {
                return;
            }
            task = std::move(*mPendingTask);
            mPendingTask.reset();
        }

        bool cancelled = false;
        for (const WorkerStep& step : task.steps) {
            if (step.delayMs > 0) {
                std::unique_lock lock(mMutex);
                if (mCv.wait_for(lock, std::chrono::milliseconds(step.delayMs), [this, &task] {
                        return mShutdown || mGeneration != task.generation;
                    })) {
                    cancelled = true;
                    break;
                }
            }

            if (step.triggerLinearMotor) {
                if (!mBackend->linearMotorVibratorOn(step.waveformId, step.vmax, step.isRtp)) {
                    LOG(ERROR) << "compose step linearMotorVibratorOn(" << step.waveformId
                               << ", " << step.vmax << ", " << step.isRtp << ") failed";
                }
            }

            if (step.durationMs > 0) {
                std::unique_lock lock(mMutex);
                if (mCv.wait_for(lock, std::chrono::milliseconds(step.durationMs), [this, &task] {
                        return mShutdown || mGeneration != task.generation;
                    })) {
                    cancelled = true;
                    break;
                }
            }
        }

        {
            std::lock_guard lock(mMutex);
            if (!cancelled && mGeneration == task.generation) {
                mActiveMode = ActiveMode::NONE;
                mActiveCallback.reset();
            }
        }

        if (task.callback != nullptr) {
            task.callback->fire();
        }
    }
}

ndk::ScopedAStatus MacanVibrator::getCapabilities(int32_t* _aidl_return) {
    int32_t caps = IVibrator::CAP_ON_CALLBACK | IVibrator::CAP_PERFORM_CALLBACK |
                   IVibrator::CAP_AMPLITUDE_CONTROL | IVibrator::CAP_GET_RESONANT_FREQUENCY;
    if (!mTable->getSupportedPrimitives().empty()) {
        caps |= IVibrator::CAP_COMPOSE_EFFECTS;
    }
    *_aidl_return = caps;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::off() {
    ActiveMode prevMode;
    bool shouldStopLinearMotor = false;
    std::shared_ptr<OneShotCallback> cbToFire;

    {
        std::lock_guard lock(mMutex);
        prevMode = mActiveMode;
        ++mGeneration;
        mPendingTask.reset();

        if (prevMode == ActiveMode::LINEAR_MOTOR) {
            // Preserve stock PrebakedCompleteEffectVibratorStep.java <= 66 ms completion rule
            // so short SRAM clicks finish crisply without hardware clipping; always stop RTP or
            // long waveforms immediately when cancelled early.
            auto elapsedMs = std::chrono::duration_cast<std::chrono::milliseconds>(
                                     std::chrono::steady_clock::now() - mActiveStart)
                                     .count();
            if (mActiveIsRtp || mActiveDurationMs > WaveformTable::kShortEffectCompleteThresholdMs ||
                elapsedMs >= mActiveDurationMs) {
                shouldStopLinearMotor = (mActiveIsRtp ||
                                         mActiveDurationMs >
                                                 WaveformTable::kShortEffectCompleteThresholdMs);
            }
        } else if (prevMode == ActiveMode::COMPOSE) {
            shouldStopLinearMotor = true;
        }

        cbToFire = std::move(mActiveCallback);
        mActiveMode = ActiveMode::NONE;
        mActiveIsRtp = false;
        mActiveDurationMs = 0;
        // Per IVibrator.aidl: off() clears any amplitude set by setAmplitude().
        mCurrentAmplitude = 1.0f;
    }
    mCv.notify_all();

    bool ok = true;
    if (prevMode == ActiveMode::VENDOR_ON) {
        ok = mBackend->vendorOff();
    } else if (shouldStopLinearMotor) {
        ok = mBackend->linearMotorVibratorOff();
    }

    if (cbToFire != nullptr) {
        cbToFire->fire();
    }

    return ok ? ndk::ScopedAStatus::ok()
              : ndk::ScopedAStatus::fromExceptionCode(EX_TRANSACTION_FAILED);
}

ndk::ScopedAStatus MacanVibrator::on(int32_t timeoutMs,
                                     const std::shared_ptr<IVibratorCallback>& callback) {
    if (timeoutMs <= 0) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    float amplitude;
    uint64_t gen;
    auto oneShot = std::make_shared<OneShotCallback>(callback);
    {
        std::lock_guard lock(mMutex);
        gen = ++mGeneration;
        mPendingTask.reset();
        amplitude = mCurrentAmplitude;
        mActiveMode = ActiveMode::VENDOR_ON;
        mActiveIsRtp = false;
        mActiveDurationMs = timeoutMs;
        mActiveStart = std::chrono::steady_clock::now();
        mActiveCallback = oneShot;
    }
    mCv.notify_all();

    // Apply current amplitude before turning on the motor via vendor IVibrator.on().
    mBackend->setVmax(WaveformTable::amplitudeToVmax(amplitude));

    std::shared_ptr<IVibratorCallback> wrapped;
    if (callback != nullptr) {
        auto weakSelf = std::weak_ptr<MacanVibrator>(this->ref<MacanVibrator>());
        wrapped = ndk::SharedRefBase::make<ForwardingCallback>([weakSelf, gen, oneShot]() {
            if (auto self = weakSelf.lock()) {
                std::lock_guard lock(self->mMutex);
                if (self->mGeneration == gen) {
                    self->mActiveMode = ActiveMode::NONE;
                    self->mActiveCallback.reset();
                }
            }
            oneShot->fire();
        });
    }

    if (!mBackend->vendorOn(timeoutMs, wrapped)) {
        std::lock_guard lock(mMutex);
        if (mGeneration == gen) {
            mActiveMode = ActiveMode::NONE;
            mActiveCallback.reset();
        }
        return ndk::ScopedAStatus::fromExceptionCode(EX_TRANSACTION_FAILED);
    }
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::perform(Effect effect, EffectStrength strength,
                                          const std::shared_ptr<IVibratorCallback>& callback,
                                          int32_t* _aidl_return) {
    if (!isValidEffectStrength(strength)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    bool isIme;
    {
        std::lock_guard lock(mMutex);
        isIme = isImeUsageLocked();
    }

    const WaveformEntry* entry = mTable->resolveEffect(effect, isIme);
    if (entry == nullptr) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }

    int32_t vmax = WaveformTable::effectStrengthToVmax(strength);
    if (!mBackend->linearMotorVibratorOn(entry->waveformId, vmax, entry->isRtp)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_TRANSACTION_FAILED);
    }

    auto oneShot = std::make_shared<OneShotCallback>(callback);
    {
        std::lock_guard lock(mMutex);
        uint64_t gen = ++mGeneration;
        mActiveMode = ActiveMode::LINEAR_MOTOR;
        mActiveIsRtp = entry->isRtp;
        mActiveDurationMs = entry->durationMs;
        mActiveStart = std::chrono::steady_clock::now();
        mActiveCallback = oneShot;

        WorkerStep waitStep;
        waitStep.durationMs = entry->durationMs;
        mPendingTask = WorkerTask{gen, {waitStep}, oneShot};
    }
    mCv.notify_all();

    *_aidl_return = entry->durationMs;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getSupportedEffects(std::vector<Effect>* _aidl_return) {
    *_aidl_return = mTable->getSupportedEffects();
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::setAmplitude(float amplitude) {
    if (!(amplitude > 0.0f && amplitude <= 1.0f)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }
    {
        std::lock_guard lock(mMutex);
        mCurrentAmplitude = amplitude;
    }
    int32_t vmax = WaveformTable::amplitudeToVmax(amplitude);
    if (!mBackend->setVmax(vmax)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_TRANSACTION_FAILED);
    }
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::setExternalControl(bool /*enabled*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getCompositionDelayMax(int32_t* maxDelayMs) {
    *maxDelayMs = kComposeDelayMaxMs;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getCompositionSizeMax(int32_t* maxSize) {
    *maxSize = kComposeSizeMax;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getSupportedPrimitives(
        std::vector<CompositePrimitive>* supported) {
    *supported = mTable->getSupportedPrimitives();
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getPrimitiveDuration(CompositePrimitive primitive,
                                                       int32_t* durationMs) {
    if (primitive == CompositePrimitive::NOOP) {
        if (mTable->getSupportedPrimitives().empty()) {
            return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
        }
        *durationMs = 0;
        return ndk::ScopedAStatus::ok();
    }
    const WaveformEntry* entry = mTable->resolvePrimitive(primitive, /*isIme=*/false);
    if (entry == nullptr) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }
    *durationMs = entry->durationMs;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::compose(const std::vector<CompositeEffect>& composite,
                                          const std::shared_ptr<IVibratorCallback>& callback) {
    if (mTable->getSupportedPrimitives().empty()) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
    }
    if (composite.size() > static_cast<size_t>(kComposeSizeMax)) {
        return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
    }

    bool isIme;
    {
        std::lock_guard lock(mMutex);
        isIme = isImeUsageLocked();
    }

    std::vector<WorkerStep> steps;
    steps.reserve(composite.size());
    int32_t totalDurationMs = 0;

    for (const CompositeEffect& e : composite) {
        if (e.delayMs < 0 || e.delayMs > kComposeDelayMaxMs) {
            return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }
        if (!(e.scale >= 0.0f && e.scale <= 1.0f)) {
            return ndk::ScopedAStatus::fromExceptionCode(EX_ILLEGAL_ARGUMENT);
        }

        WorkerStep step;
        step.delayMs = e.delayMs;
        totalDurationMs += e.delayMs;

        if (e.primitive != CompositePrimitive::NOOP) {
            const WaveformEntry* entry = mTable->resolvePrimitive(e.primitive, isIme);
            if (entry == nullptr) {
                return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
            }
            if (e.scale > 0.0f) {
                step.triggerLinearMotor = true;
                step.waveformId = entry->waveformId;
                step.vmax = WaveformTable::scaleToVmax(e.scale);
                step.isRtp = entry->isRtp;
            }
            step.durationMs = entry->durationMs;
            totalDurationMs += entry->durationMs;
        }
        steps.push_back(step);
    }

    auto oneShot = std::make_shared<OneShotCallback>(callback);
    {
        std::lock_guard lock(mMutex);
        uint64_t gen = ++mGeneration;
        mActiveMode = ActiveMode::COMPOSE;
        mActiveIsRtp = false;
        mActiveDurationMs = totalDurationMs;
        mActiveStart = std::chrono::steady_clock::now();
        mActiveCallback = oneShot;
        mPendingTask = WorkerTask{gen, std::move(steps), oneShot};
    }
    mCv.notify_all();

    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getSupportedAlwaysOnEffects(std::vector<Effect>* _aidl_return) {
    _aidl_return->clear();
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::alwaysOnEnable(int32_t /*id*/, Effect /*effect*/,
                                                 EffectStrength /*strength*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::alwaysOnDisable(int32_t /*id*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getResonantFrequency(float* resonantFreqHz) {
    *resonantFreqHz = WaveformTable::kResonantFrequencyHz;
    return ndk::ScopedAStatus::ok();
}

ndk::ScopedAStatus MacanVibrator::getQFactor(float* /*qFactor*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getFrequencyResolution(float* /*freqResolutionHz*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getFrequencyMinimum(float* /*freqMinimumHz*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getBandwidthAmplitudeMap(std::vector<float>* /*_aidl_return*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getPwlePrimitiveDurationMax(int32_t* /*durationMs*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getPwleCompositionSizeMax(int32_t* /*maxSize*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getSupportedBraking(std::vector<Braking>* /*supported*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::composePwle(const std::vector<PrimitivePwle>& /*composite*/,
                                              const std::shared_ptr<IVibratorCallback>& /*cb*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::performVendorEffect(
        const VendorEffect& /*effect*/, const std::shared_ptr<IVibratorCallback>& /*cb*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getFrequencyToOutputAccelerationMap(
        std::vector<FrequencyAccelerationMapEntry>* /*_aidl_return*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getPwleV2PrimitiveDurationMaxMillis(int32_t* /*maxDurationMs*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getPwleV2PrimitiveDurationMinMillis(int32_t* /*minDurationMs*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::getPwleV2CompositionSizeMax(int32_t* /*maxSize*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

ndk::ScopedAStatus MacanVibrator::composePwleV2(
        const CompositePwleV2& /*composite*/, const std::shared_ptr<IVibratorCallback>& /*cb*/) {
    return ndk::ScopedAStatus::fromExceptionCode(EX_UNSUPPORTED_OPERATION);
}

binder_status_t MacanVibrator::dump(int fd, const char** /*args*/, uint32_t /*numArgs*/) {
    auto effects = mTable->getSupportedEffects();
    auto primitives = mTable->getSupportedPrimitives();
    std::string backendStatus = mBackend->describeStatus();
    dprintf(fd, "VibeOS MacanVibrator HAL:\n");
    dprintf(fd, "  waveformDir: %s (%zu entries)\n", mTable->loadedDir().c_str(), mTable->size());
    dprintf(fd, "  supportedEffects: %zu\n", effects.size());
    dprintf(fd, "  supportedPrimitives: %zu\n", primitives.size());
    dprintf(fd, "  resonantFrequencyHz: %.1f\n", WaveformTable::kResonantFrequencyHz);
    dprintf(fd, "  backend: %s\n", backendStatus.c_str());
    return STATUS_OK;
}

}  // namespace vibeos::macan::haptics
