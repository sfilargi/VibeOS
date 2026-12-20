/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Macan SensorHalPlugin wrapper: intercepts vendor ISensors/default to synthesize
 * standard SENSOR_TYPE_LIGHT (5) and fused ambient colour sensor qti.sensor.rgb
 * (33171001) from macan's under-display TCS3720 (33171070 / 33171074) and rear
 * STK37600 (33171052) using stock CWB screen-light compensation.
 */

#pragma once

#include <sensorservice/SensorHalPlugin.h>

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <deque>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "macan_sensors/FusionLightMath.h"

namespace vibeos::macan::sensors {

// Hardware sensor types exposed by macan's stock /vendor/lib64/sensors.qsh.so.
inline constexpr int32_t kSensorTypeHighPwmLight = 33171070;  // qti.sensor.high_pwm_rgb
inline constexpr int32_t kSensorTypeHighPwmCct = 33171074;    // qti.sensor.high_pwm_cct
inline constexpr int32_t kSensorTypeRearRgb = 33171052;       // qti.sensor.rgb_rear
inline constexpr int32_t kSensorTypeAmbientRgb = 33171001;    // qti.sensor.rgb

inline constexpr char kAmbientRgbStringType[] = "qti.sensor.rgb";
inline constexpr char kVirtualLightName[] = "Macan Fusion Light Sensor";
inline constexpr char kVirtualRgbName[] = "Macan Ambient Color Sensor";
inline constexpr char kVirtualVendor[] = "VibeOS";

// Synthetic handles in the unused top half of int32_t (vendor handles are small).
inline constexpr int32_t kVirtualLightHandle = 0x7f000001;
inline constexpr int32_t kVirtualRgbHandle = 0x7f000002;

/**
 * Injectable hardware client for stock ICwbService (CWB screen RGB capture) and
 * ISensorFeature (per-device factory leak calibration). Mocked in host unit tests.
 */
class CwbAndCalProvider {
public:
    virtual ~CwbAndCalProvider() = default;

    // Captures current OLED RGB [0..255] over |rect|. Returns true on success.
    virtual bool captureCwbRgb(const FusionLightRect& rect, int outRgb[3]) = 0;

    // Registers an asynchronous callback invoked when per-device factory leak
    // calibration JSON becomes available from ISensorFeature/default.
    virtual void startCalibrationWatch(std::function<void(const std::string&)> onCalJson) = 0;
    virtual void stopCalibrationWatch() = 0;

    // Monotonic clock in nanoseconds (CLOCK_BOOTTIME on device; controllable in tests).
    virtual int64_t elapsedRealtimeNs() const = 0;
};

class MacanSensorPlugin {
public:
    MacanSensorPlugin(const SensorHalBackend* backend, std::unique_ptr<CwbAndCalProvider> provider,
                      const std::string& profileJsonText);
    ~MacanSensorPlugin();

    // Fills a SensorHalPlugin C ABI struct pointing at this instance.
    SensorHalPlugin* asCPlugin();

    // Direct C++ entry points (used by both C thunks and unit tests).
    bool connect();
    void prepareForReconnect();
    bool supportsPolling();
    bool supportsMessageQueues();
    size_t getSensorsList(sensor_t* outList, size_t maxCount);
    ssize_t poll(sensors_event_t* buffer, size_t count);
    ssize_t pollFmq(sensors_event_t* buffer, size_t maxNumEventsToRead);
    int32_t setOperationMode(uint32_t mode);
    int32_t activate(int32_t sensorHandle, bool enabled);
    int32_t batch(int32_t sensorHandle, int64_t samplingPeriodNs, int64_t maxReportLatencyNs);
    int32_t flush(int32_t sensorHandle);
    int32_t injectSensorData(const sensors_event_t* event);
    int32_t registerDirectChannel(const sensors_direct_mem_t* memory, int32_t* channelHandle);
    int32_t unregisterDirectChannel(int32_t channelHandle);
    int32_t configureDirectChannel(int32_t sensorHandle, int32_t channelHandle,
                                   const struct sensors_direct_cfg_t* config);
    void writeWakeLockHandled(uint32_t count);
    bool needsDisplayState() const;
    void onDisplayStateChanged(int32_t displayId, int32_t state);

private:
    void rebuildSensorListLocked();
    int32_t syncUnderlyingLocked();
    ssize_t processIncomingEvents(sensors_event_t* buffer, size_t maxCount, bool useFmq);
    void handleRawLightEvent(std::unique_lock<std::mutex>& lock, const sensors_event_t& event,
                             std::vector<sensors_event_t>* out);
    void handleRawCctEvent(const sensors_event_t& event, std::vector<sensors_event_t>* out);
    void handleRearRgbEvent(const sensors_event_t& event, std::vector<sensors_event_t>* out);
    bool getFreshCwbLocked(int outRgb[3]) const;
    void ensureCwbThreadStartedLocked();
    void cwbWorkerLoop();
    void onDeviceCalibrationJson(const std::string& jsonText);

    SensorHalBackend mBackend;
    std::unique_ptr<CwbAndCalProvider> mProvider;
    SensorHalPlugin mCPlugin{};

    mutable std::mutex mLock;
    std::vector<sensor_t> mSensors;
    bool mSensorListLoaded = false;

    int32_t mRawLightHandle = -1;
    int32_t mRawCctHandle = -1;
    int32_t mRearRgbHandle = -1;
    bool mExposesVirtualLight = false;
    bool mExposesVirtualRgb = false;

    // Activation and batching state across external clients and virtual sensors.
    bool mExtRawLightActive = false;
    bool mExtRawCctActive = false;
    bool mExtRearRgbActive = false;
    bool mVirtualLightActive = false;
    bool mVirtualRgbActive = false;

    bool mBackendRawLightActive = false;
    bool mBackendRawCctActive = false;
    bool mBackendRearRgbActive = false;

    int64_t mExtRawLightPeriodNs = 200000000LL;
    int64_t mExtRawCctPeriodNs = 200000000LL;
    int64_t mExtRearRgbPeriodNs = 200000000LL;
    int64_t mVirtualLightPeriodNs = 200000000LL;
    int64_t mVirtualRgbPeriodNs = 200000000LL;

    // Calibration & filtering state.
    FusionLightProfile mProfile;
    bool mProfileLoaded = false;
    LuxMedianFilter mMedianFilter;
    DualAmbientCctSelector mDualCctSelector;

    // Display power state & CWB cache.
    int32_t mDisplayState = kDisplayStateOn;
    int32_t mLastBri = 0;
    int mLastCwbRgb[3] = {0, 0, 0};
    int64_t mLastCwbNs = -1;
    bool mHasLastValidLux = false;
    float mLastValidLux = 0.0f;

    // Pending synthetic events (flush META_DATA or overflow from poll).
    std::deque<sensors_event_t> mPendingEvents;

    // Lazily-started CWB capture thread (never joined inside activate()).
    std::condition_variable mCwbCv;
    std::thread mCwbThread;
    bool mCwbThreadStarted = false;
    bool mCwbWakeRequested = false;
    bool mShutdown = false;
};

}  // namespace vibeos::macan::sensors
