/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#pragma once

#include <aidl/android/hardware/vibrator/IVibratorCallback.h>

#include <cstdint>
#include <memory>
#include <string>

namespace vibeos::macan::haptics {

/**
 * Abstraction over macan's immutable stock vendor vibrator HAL
 * (android.hardware.vibrator.IVibrator/default + vendor.oplus.hardware.oplusvibrator.IOplusVibrator
 * V2 binder extension). Isolated behind an interface so host tests can inject a mock backend.
 */
class IVendorVibratorBackend {
  public:
    virtual ~IVendorVibratorBackend() = default;

    /** Triggers a RAM or RTP waveform via IOplusVibrator.linearMotorVibratorOn (TX 15). */
    virtual bool linearMotorVibratorOn(int32_t waveformId, int32_t vmax, bool isRtp) = 0;

    /** Stops linear-motor playback via IOplusVibrator.linearMotorVibratorOff (TX 14). */
    virtual bool linearMotorVibratorOff() = 0;

    /** Updates motor drive voltage via IOplusVibrator.setVmax (TX 19, 100-unit step). */
    virtual bool setVmax(int32_t vmax) = 0;

    /** Sets haptic touch style via IOplusVibrator.setVibratorTouchStyle (TX 26: 0=crisp, 1=soft). */
    virtual bool setTouchStyle(int32_t style) = 0;

    /** Forwards constant-duration vibration to vendor IVibrator.on(timeoutMs, callback). */
    virtual bool vendorOn(
            int32_t timeoutMs,
            const std::shared_ptr<aidl::android::hardware::vibrator::IVibratorCallback>& cb) = 0;

    /** Forwards off() to vendor IVibrator.off(). */
    virtual bool vendorOff() = 0;

    /** Human-readable backend status for dumpsys. */
    virtual std::string describeStatus() const = 0;
};

#ifdef __ANDROID__
/** Creates the live Binder backend wrapping stock vendor.oplus.hardware.vibrator-service. */
std::shared_ptr<IVendorVibratorBackend> createBinderVendorVibratorBackend();
#endif

}  // namespace vibeos::macan::haptics
