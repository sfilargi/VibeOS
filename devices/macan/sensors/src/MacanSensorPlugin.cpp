/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "macan_sensors/MacanSensorPlugin.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

#ifdef __ANDROID__
#include <android/log.h>
#include <log/log.h>
#define MS_LOGI(fmt, ...) ALOGI("MacanSensors: " fmt, ##__VA_ARGS__)
#define MS_LOGW(fmt, ...) ALOGW("MacanSensors: " fmt, ##__VA_ARGS__)
#define MS_LOGE(fmt, ...) ALOGE("MacanSensors: " fmt, ##__VA_ARGS__)
// Per-sample colour/light trace, off unless enabled the standard liblog way:
//   setprop persist.log.tag.MacanSensors D
// (__android_log_is_loggable reads log.tag.<TAG> / persist.log.tag.<TAG>,
// system/logging/liblog/properties.cpp).
#define MS_LOGD(fmt, ...)                                                               \
    do {                                                                                \
        if (__android_log_is_loggable(ANDROID_LOG_DEBUG, "MacanSensors", ANDROID_LOG_INFO)) { \
            __android_log_print(ANDROID_LOG_DEBUG, "MacanSensors", fmt, ##__VA_ARGS__); \
        }                                                                               \
    } while (0)
#else
#include <cstdio>
#define MS_LOGI(fmt, ...) ((void)0)
#define MS_LOGW(fmt, ...) std::fprintf(stderr, "W MacanSensors: " fmt "\n", ##__VA_ARGS__)
#define MS_LOGE(fmt, ...) std::fprintf(stderr, "E MacanSensors: " fmt "\n", ##__VA_ARGS__)
#define MS_LOGD(fmt, ...)                                       \
    do {                                                        \
        if (false) std::fprintf(stderr, fmt "\n", ##__VA_ARGS__); \
    } while (0)
#endif

namespace vibeos::macan::sensors {
namespace {

constexpr int64_t kDefaultSamplingPeriodNs = 200000000LL;  // 200 ms
constexpr int64_t kCwbFreshnessNs = 5000000000LL;        // 5 s max CWB cache age
constexpr int32_t kMinCwbPeriodMs = 50;
constexpr int32_t kMaxCwbPeriodMs = 2000;

int32_t okStatus() { return 0; }

// One trace line per ambient colour output: what was chosen, and the window averages it was
// chosen from (DualAmbientCctSelector, stock OplusColorAmbientAdapter::decisionDataUsage).
void logCctDecision(const char* input, const DualAmbientCctSelector::Decision& d) {
    MS_LOGD("cct out: %.0f K lux=%.1f from=%s (input %s) front avg lux=%.1f n=%zu, rear avg lux=%.1f n=%zu",
            d.selected.cct, d.selected.lux, d.fromRear ? "rear" : "front", input, d.frontAvgLux,
            d.frontCount, d.rearAvgLux, d.rearCount);
}
int32_t badValueStatus() { return -22; }  // -EINVAL

}  // namespace

MacanSensorPlugin::MacanSensorPlugin(const SensorHalBackend* backend,
                                     std::unique_ptr<CwbAndCalProvider> provider,
                                     const std::string& profileJsonText)
    : mBackend(*backend), mProvider(std::move(provider)) {
    std::string err;
    if (!profileJsonText.empty() && parseFusionLightProfileJson(profileJsonText, &mProfile, &err)) {
        mProfileLoaded = true;
        if (mProfile.medianFilteringSupported) {
            mMedianFilter.configure(
                    static_cast<size_t>(std::max<int32_t>(1, mProfile.luxFilterNum)),
                    mProfile.luxDeltaMax);
        }
        MS_LOGI("loaded profile (rect=%d,%d-%d,%d period=%dms)",
                mProfile.cwbRect.left, mProfile.cwbRect.top,
                mProfile.cwbRect.right, mProfile.cwbRect.bottom, mProfile.cwbPeriodMs);
    } else {
        MS_LOGE("failed to parse fusionlight profile: %s",
                profileJsonText.empty() ? "empty" : err.c_str());
    }

    if (mProvider) {
        mProvider->startCalibrationWatch(
                [this](const std::string& calJson) { onDeviceCalibrationJson(calJson); });
    }

    mCPlugin = SensorHalPlugin{
            .abiVersion = kSensorHalPluginAbiVersion,
            .ctx = this,
            .destroy = [](void* c) { delete static_cast<MacanSensorPlugin*>(c); },
            .connect = [](void* c) { return static_cast<MacanSensorPlugin*>(c)->connect(); },
            .prepareForReconnect =
                    [](void* c) { static_cast<MacanSensorPlugin*>(c)->prepareForReconnect(); },
            .supportsPolling =
                    [](void* c) { return static_cast<MacanSensorPlugin*>(c)->supportsPolling(); },
            .supportsMessageQueues =
                    [](void* c) {
                        return static_cast<MacanSensorPlugin*>(c)->supportsMessageQueues();
                    },
            .poll = [](void* c, sensors_event_t* b, size_t n) {
                return static_cast<MacanSensorPlugin*>(c)->poll(b, n);
            },
            .pollFmq = [](void* c, sensors_event_t* b, size_t n) {
                return static_cast<MacanSensorPlugin*>(c)->pollFmq(b, n);
            },
            .getSensorsList = [](void* c, sensor_t* l, size_t m) {
                return static_cast<MacanSensorPlugin*>(c)->getSensorsList(l, m);
            },
            .setOperationMode = [](void* c, uint32_t mode) {
                return static_cast<MacanSensorPlugin*>(c)->setOperationMode(mode);
            },
            .activate = [](void* c, int32_t h, bool en) {
                return static_cast<MacanSensorPlugin*>(c)->activate(h, en);
            },
            .batch = [](void* c, int32_t h, int64_t p, int64_t l) {
                return static_cast<MacanSensorPlugin*>(c)->batch(h, p, l);
            },
            .flush = [](void* c, int32_t h) {
                return static_cast<MacanSensorPlugin*>(c)->flush(h);
            },
            .injectSensorData = [](void* c, const sensors_event_t* e) {
                return static_cast<MacanSensorPlugin*>(c)->injectSensorData(e);
            },
            .registerDirectChannel = [](void* c, const sensors_direct_mem_t* m, int32_t* h) {
                return static_cast<MacanSensorPlugin*>(c)->registerDirectChannel(m, h);
            },
            .unregisterDirectChannel = [](void* c, int32_t h) {
                return static_cast<MacanSensorPlugin*>(c)->unregisterDirectChannel(h);
            },
            .configureDirectChannel = [](void* c, int32_t sh, int32_t ch,
                                         const struct sensors_direct_cfg_t* cfg) {
                return static_cast<MacanSensorPlugin*>(c)->configureDirectChannel(sh, ch, cfg);
            },
            .writeWakeLockHandled = [](void* c, uint32_t cnt) {
                static_cast<MacanSensorPlugin*>(c)->writeWakeLockHandled(cnt);
            },
            .needsDisplayState = [](void* c) {
                return static_cast<MacanSensorPlugin*>(c)->needsDisplayState();
            },
            .onDisplayStateChanged = [](void* c, int32_t id, int32_t st) {
                static_cast<MacanSensorPlugin*>(c)->onDisplayStateChanged(id, st);
            },
    };
}

MacanSensorPlugin::~MacanSensorPlugin() {
    if (mProvider) {
        mProvider->stopCalibrationWatch();
    }
    {
        std::lock_guard<std::mutex> lock(mLock);
        mShutdown = true;
    }
    mCwbCv.notify_all();
    if (mCwbThread.joinable()) {
        mCwbThread.join();
    }
}

SensorHalPlugin* MacanSensorPlugin::asCPlugin() { return &mCPlugin; }

void MacanSensorPlugin::onDeviceCalibrationJson(const std::string& jsonText) {
    std::lock_guard<std::mutex> lock(mLock);
    if (!mProfileLoaded) return;
    if (applyDeviceLeakCalibrationJson(jsonText, &mProfile)) {
        MS_LOGI("applied per-device leak calibration from ISensorFeature");
    }
}

bool MacanSensorPlugin::connect() {
    const bool ok = mBackend.connect(mBackend.ctx);
    if (ok) {
        std::lock_guard<std::mutex> lock(mLock);
        mSensorListLoaded = false;
        mBackendRawLightActive = false;
        mBackendRawCctActive = false;
        mBackendRearRgbActive = false;
    }
    return ok;
}

void MacanSensorPlugin::prepareForReconnect() {
    mBackend.prepareForReconnect(mBackend.ctx);
}

bool MacanSensorPlugin::supportsPolling() { return mBackend.supportsPolling(mBackend.ctx); }

bool MacanSensorPlugin::supportsMessageQueues() {
    return mBackend.supportsMessageQueues(mBackend.ctx);
}

void MacanSensorPlugin::rebuildSensorListLocked() {
    mSensors.clear();
    mRawLightHandle = -1;
    mRawCctHandle = -1;
    mRearRgbHandle = -1;
    mExposesVirtualLight = false;
    mExposesVirtualRgb = false;

    const size_t n = mBackend.getSensorsList(mBackend.ctx, nullptr, 0);
    mSensors.resize(n);
    if (n > 0) {
        const size_t copied = mBackend.getSensorsList(mBackend.ctx, mSensors.data(), mSensors.size());
        mSensors.resize(std::min(n, copied));
    }

    bool hasLight = false;
    bool hasAmbientRgb = false;
    const sensor_t* rawLight = nullptr;
    const sensor_t* rawCct = nullptr;

    for (const auto& s : mSensors) {
        if (s.type == SENSOR_TYPE_LIGHT) {
            hasLight = true;
        } else if (s.type == kSensorTypeHighPwmLight) {
            mRawLightHandle = s.handle;
            rawLight = &s;
        } else if (s.type == kSensorTypeHighPwmCct) {
            mRawCctHandle = s.handle;
            rawCct = &s;
        } else if (s.type == kSensorTypeRearRgb) {
            mRearRgbHandle = s.handle;
        } else if (s.type == kSensorTypeAmbientRgb) {
            hasAmbientRgb = true;
        }
    }

    if (!hasLight && rawLight != nullptr && mProfileLoaded) {
        sensor_t light{};
        light.name = kVirtualLightName;
        light.vendor = kVirtualVendor;
        light.version = 1;
        light.handle = kVirtualLightHandle;
        light.type = SENSOR_TYPE_LIGHT;
        light.maxRange = rawLight->maxRange > 0.0f ? rawLight->maxRange : 100000.0f;
        light.resolution = rawLight->resolution > 0.0f ? rawLight->resolution : 1.0f;
        light.power = rawLight->power > 0.0f ? rawLight->power : 0.1f;
        light.minDelay = rawLight->minDelay;
        light.fifoReservedEventCount = 0;
        light.fifoMaxEventCount = 0;
        light.stringType = SENSOR_STRING_TYPE_LIGHT;
        light.requiredPermission = "";
        light.maxDelay = rawLight->maxDelay;
        light.flags = SENSOR_FLAG_ON_CHANGE_MODE;
        mSensors.push_back(light);
        mExposesVirtualLight = true;
        MS_LOGI("synthesizing standard SENSOR_TYPE_LIGHT (handle=0x%x) from raw handle=0x%x",
                kVirtualLightHandle, mRawLightHandle);

        if (!hasAmbientRgb) {
            const sensor_t* ref = (rawCct != nullptr) ? rawCct : rawLight;
            sensor_t rgb{};
            rgb.name = kVirtualRgbName;
            rgb.vendor = kVirtualVendor;
            rgb.version = 1;
            rgb.handle = kVirtualRgbHandle;
            rgb.type = kSensorTypeAmbientRgb;
            rgb.maxRange = ref->maxRange > 0.0f ? ref->maxRange : 100000.0f;
            rgb.resolution = ref->resolution > 0.0f ? ref->resolution : 1.0f;
            rgb.power = ref->power > 0.0f ? ref->power : 0.1f;
            rgb.minDelay = ref->minDelay;
            rgb.fifoReservedEventCount = 0;
            rgb.fifoMaxEventCount = 0;
            rgb.stringType = kAmbientRgbStringType;
            rgb.requiredPermission = "";
            rgb.maxDelay = ref->maxDelay;
            rgb.flags = SENSOR_FLAG_ON_CHANGE_MODE;
            mSensors.push_back(rgb);
            mExposesVirtualRgb = true;
            MS_LOGI("synthesizing ambient colour sensor %s (handle=0x%x, rearHandle=0x%x)",
                    kAmbientRgbStringType, kVirtualRgbHandle, mRearRgbHandle);
        }
    }

    mSensorListLoaded = true;
}

size_t MacanSensorPlugin::getSensorsList(sensor_t* outList, size_t maxCount) {
    std::lock_guard<std::mutex> lock(mLock);
    if (!mSensorListLoaded) {
        rebuildSensorListLocked();
    }
    if (outList != nullptr && maxCount > 0) {
        const size_t n = std::min(mSensors.size(), maxCount);
        std::memcpy(outList, mSensors.data(), n * sizeof(sensor_t));
    }
    return mSensors.size();
}

int32_t MacanSensorPlugin::syncUnderlyingLocked() {
    int32_t rc = okStatus();

    const bool wantRawLight = mExtRawLightActive || mVirtualLightActive || mVirtualRgbActive;
    const bool wantRawCct = mExtRawCctActive || mVirtualRgbActive;
    const bool wantRearRgb = mExtRearRgbActive || mVirtualRgbActive;

    if (mRawLightHandle >= 0 && wantRawLight != mBackendRawLightActive) {
        if (wantRawLight) {
            int64_t period = kDefaultSamplingPeriodNs;
            if (mExtRawLightActive) period = std::min(period, mExtRawLightPeriodNs);
            if (mVirtualLightActive) period = std::min(period, mVirtualLightPeriodNs);
            if (mVirtualRgbActive) period = std::min(period, mVirtualRgbPeriodNs);
            mBackend.batch(mBackend.ctx, mRawLightHandle, period, 0);
        }
        int32_t err = mBackend.activate(mBackend.ctx, mRawLightHandle, wantRawLight);
        if (err == okStatus()) {
            mBackendRawLightActive = wantRawLight;
        } else {
            rc = err;
        }
    }

    if (mRawCctHandle >= 0 && wantRawCct != mBackendRawCctActive) {
        if (wantRawCct) {
            int64_t period = kDefaultSamplingPeriodNs;
            if (mExtRawCctActive) period = std::min(period, mExtRawCctPeriodNs);
            if (mVirtualRgbActive) period = std::min(period, mVirtualRgbPeriodNs);
            mBackend.batch(mBackend.ctx, mRawCctHandle, period, 0);
        }
        int32_t err = mBackend.activate(mBackend.ctx, mRawCctHandle, wantRawCct);
        if (err == okStatus()) {
            mBackendRawCctActive = wantRawCct;
        } else if (rc == okStatus()) {
            rc = err;
        }
    }

    if (mRearRgbHandle >= 0 && wantRearRgb != mBackendRearRgbActive) {
        if (wantRearRgb) {
            int64_t period = kDefaultSamplingPeriodNs;
            if (mExtRearRgbActive) period = std::min(period, mExtRearRgbPeriodNs);
            if (mVirtualRgbActive) period = std::min(period, mVirtualRgbPeriodNs);
            mBackend.batch(mBackend.ctx, mRearRgbHandle, period, 0);
        }
        int32_t err = mBackend.activate(mBackend.ctx, mRearRgbHandle, wantRearRgb);
        if (err == okStatus()) {
            mBackendRearRgbActive = wantRearRgb;
        } else if (rc == okStatus()) {
            rc = err;
        }
    }

    if (mVirtualLightActive || mVirtualRgbActive) {
        ensureCwbThreadStartedLocked();
        mCwbWakeRequested = true;
    }
    mCwbCv.notify_all();
    return rc;
}

int32_t MacanSensorPlugin::activate(int32_t sensorHandle, bool enabled) {
    std::lock_guard<std::mutex> lock(mLock);
    if (!mSensorListLoaded) {
        rebuildSensorListLocked();
    }

    if (mExposesVirtualLight && sensorHandle == kVirtualLightHandle) {
        mVirtualLightActive = enabled;
        if (!enabled) {
            mMedianFilter.reset();
            mHasLastValidLux = false;
        }
        return syncUnderlyingLocked();
    }
    if (mExposesVirtualRgb && sensorHandle == kVirtualRgbHandle) {
        mVirtualRgbActive = enabled;
        if (!enabled) {
            mDualCctSelector.reset();
        }
        return syncUnderlyingLocked();
    }
    if (sensorHandle == mRawLightHandle) {
        mExtRawLightActive = enabled;
        return syncUnderlyingLocked();
    }
    if (sensorHandle == mRawCctHandle) {
        mExtRawCctActive = enabled;
        return syncUnderlyingLocked();
    }
    if (sensorHandle == mRearRgbHandle) {
        mExtRearRgbActive = enabled;
        return syncUnderlyingLocked();
    }
    return mBackend.activate(mBackend.ctx, sensorHandle, enabled);
}

int32_t MacanSensorPlugin::batch(int32_t sensorHandle, int64_t samplingPeriodNs,
                                 int64_t maxReportLatencyNs) {
    std::lock_guard<std::mutex> lock(mLock);
    const int64_t clamped = std::max<int64_t>(samplingPeriodNs, 10000000LL);
    if (mExposesVirtualLight && sensorHandle == kVirtualLightHandle) {
        mVirtualLightPeriodNs = clamped;
        if (mBackendRawLightActive && mRawLightHandle >= 0) {
            int64_t period = mVirtualLightPeriodNs;
            if (mExtRawLightActive) period = std::min(period, mExtRawLightPeriodNs);
            if (mVirtualRgbActive) period = std::min(period, mVirtualRgbPeriodNs);
            return mBackend.batch(mBackend.ctx, mRawLightHandle, period, 0);
        }
        return okStatus();
    }
    if (mExposesVirtualRgb && sensorHandle == kVirtualRgbHandle) {
        mVirtualRgbPeriodNs = clamped;
        if (mBackendRawLightActive && mRawLightHandle >= 0) {
            int64_t period = mVirtualRgbPeriodNs;
            if (mExtRawLightActive) period = std::min(period, mExtRawLightPeriodNs);
            if (mVirtualLightActive) period = std::min(period, mVirtualLightPeriodNs);
            mBackend.batch(mBackend.ctx, mRawLightHandle, period, 0);
        }
        if (mBackendRawCctActive && mRawCctHandle >= 0) {
            int64_t period = mVirtualRgbPeriodNs;
            if (mExtRawCctActive) period = std::min(period, mExtRawCctPeriodNs);
            mBackend.batch(mBackend.ctx, mRawCctHandle, period, 0);
        }
        if (mBackendRearRgbActive && mRearRgbHandle >= 0) {
            int64_t period = mVirtualRgbPeriodNs;
            if (mExtRearRgbActive) period = std::min(period, mExtRearRgbPeriodNs);
            mBackend.batch(mBackend.ctx, mRearRgbHandle, period, 0);
        }
        return okStatus();
    }
    if (sensorHandle == mRawLightHandle) {
        mExtRawLightPeriodNs = clamped;
    } else if (sensorHandle == mRawCctHandle) {
        mExtRawCctPeriodNs = clamped;
    } else if (sensorHandle == mRearRgbHandle) {
        mExtRearRgbPeriodNs = clamped;
    }
    return mBackend.batch(mBackend.ctx, sensorHandle, samplingPeriodNs, maxReportLatencyNs);
}

int32_t MacanSensorPlugin::flush(int32_t sensorHandle) {
    std::lock_guard<std::mutex> lock(mLock);
    if ((mExposesVirtualLight && sensorHandle == kVirtualLightHandle) ||
        (mExposesVirtualRgb && sensorHandle == kVirtualRgbHandle)) {
        const bool active = (sensorHandle == kVirtualLightHandle) ? mVirtualLightActive
                                                                  : mVirtualRgbActive;
        if (!active) {
            return badValueStatus();
        }
        sensors_event_t meta{};
        meta.version = META_DATA_VERSION;
        meta.sensor = 0;
        meta.type = SENSOR_TYPE_META_DATA;
        meta.timestamp = mProvider ? mProvider->elapsedRealtimeNs() : 0;
        meta.meta_data.what = META_DATA_FLUSH_COMPLETE;
        meta.meta_data.sensor = sensorHandle;
        mPendingEvents.push_back(meta);
        return okStatus();
    }
    return mBackend.flush(mBackend.ctx, sensorHandle);
}

bool MacanSensorPlugin::getFreshCwbLocked(int outRgb[3]) const {
    if (mLastCwbNs < 0 || !mProvider) {
        return false;
    }
    const int64_t nowNs = mProvider->elapsedRealtimeNs();
    if (nowNs - mLastCwbNs > kCwbFreshnessNs) {
        return false;
    }
    outRgb[0] = mLastCwbRgb[0];
    outRgb[1] = mLastCwbRgb[1];
    outRgb[2] = mLastCwbRgb[2];
    return true;
}

void MacanSensorPlugin::handleRawLightEvent(std::unique_lock<std::mutex>& lock,
                                            const sensors_event_t& event,
                                            std::vector<sensors_event_t>* out) {
    const int bri = static_cast<int>(std::lround(event.data[3]));
    const double rawRgbc[4] = {
            static_cast<double>(event.data[4]),
            static_cast<double>(event.data[5]),
            static_cast<double>(event.data[6]),
            static_cast<double>(event.data[7]),
    };

    const int prevBri = mLastBri;
    mLastBri = bri;
    if (bri > 0 && prevBri <= 0 && isDisplayStateCwbAllowed(mDisplayState)) {
        mCwbWakeRequested = true;
        mCwbCv.notify_all();
    }

    int cwbRgb[3] = {0, 0, 0};
    bool cwbOk = true;
    if (bri > 0) {
        if (!isDisplayStateCwbAllowed(mDisplayState)) {
            cwbOk = false;
        } else {
            cwbOk = getFreshCwbLocked(cwbRgb);
            if (!cwbOk && mProvider && mProfileLoaded) {
                // Capture once with mLock unlocked if the worker thread hasn't yet
                // produced the initial sample while the display is ON.
                const FusionLightRect rect = mProfile.cwbRect;
                lock.unlock();
                int captured[3] = {0, 0, 0};
                const bool capturedOk = mProvider->captureCwbRgb(rect, captured);
                lock.lock();
                if (capturedOk && !mShutdown && isDisplayStateCwbAllowed(mDisplayState)) {
                    mLastCwbRgb[0] = captured[0];
                    mLastCwbRgb[1] = captured[1];
                    mLastCwbRgb[2] = captured[2];
                    mLastCwbNs = mProvider->elapsedRealtimeNs();
                    cwbRgb[0] = captured[0];
                    cwbRgb[1] = captured[1];
                    cwbRgb[2] = captured[2];
                    cwbOk = true;
                }
            }
        }
    }

    if (mVirtualLightActive) {
        if (bri > 0 && !cwbOk) {
            // Never fall back to raw screen-contaminated lux; log error and hold last valid lux.
            if (isDisplayStateCwbAllowed(mDisplayState)) {
                MS_LOGE("CWB unavailable with backlight=%d; holding last valid lux", bri);
            }
            if (mHasLastValidLux) {
                sensors_event_t ev{};
                ev.version = sizeof(sensors_event_t);
                ev.sensor = kVirtualLightHandle;
                ev.type = SENSOR_TYPE_LIGHT;
                ev.timestamp = event.timestamp;
                ev.light = mLastValidLux;
                out->push_back(ev);
            }
        } else {
            double compLux = computeCompensatedLux(mProfile, bri, rawRgbc, cwbRgb);
            float lux = static_cast<float>(compLux);
            if (mProfile.medianFilteringSupported) {
                lux = mMedianFilter.filter(lux, event.timestamp);
            }
            mLastValidLux = lux;
            mHasLastValidLux = true;

            sensors_event_t ev{};
            ev.version = sizeof(sensors_event_t);
            ev.sensor = kVirtualLightHandle;
            ev.type = SENSOR_TYPE_LIGHT;
            ev.timestamp = event.timestamp;
            ev.light = lux;
            out->push_back(ev);
        }
    }

    if (mVirtualRgbActive) {
        const int32_t mode = static_cast<int32_t>(std::lround(event.data[2]));
        const int32_t algo = static_cast<int32_t>(std::lround(event.data[8]));
        if (fusionRgbNeedsCwbPath(mode, algo) && bri > 0 && !cwbOk) {
            MS_LOGD("front cct: dropped, no CWB sample (backlight=%d mode=%d algo=%d)", bri, mode,
                    algo);
        }
        if (fusionRgbNeedsCwbPath(mode, algo) && (bri <= 0 || cwbOk)) {
            double compLux = 0.0;
            double compRgbc[4] = {};
            double compCct = computeCompensatedCct(mProfile, bri, rawRgbc, cwbRgb, &compLux,
                                                   compRgbc);
            MS_LOGD("front cct (CWB path): backlight=%d raw rgbc=%.0f/%.0f/%.0f/%.0f "
                    "cwb rgb=%d/%d/%d -> %.0f K lux=%.1f",
                    bri, rawRgbc[0], rawRgbc[1], rawRgbc[2], rawRgbc[3], cwbRgb[0], cwbRgb[1],
                    cwbRgb[2], compCct, compLux);
            DualAmbientCctSelector::Sample selected;
            if (compCct > 0.0 &&
                mDualCctSelector.onFrontSample(static_cast<float>(compCct),
                                               static_cast<float>(compLux), &selected)) {
                logCctDecision("front-cwb", mDualCctSelector.lastDecision());
                sensors_event_t ev{};
                ev.version = sizeof(sensors_event_t);
                ev.sensor = kVirtualRgbHandle;
                ev.type = kSensorTypeAmbientRgb;
                ev.timestamp = event.timestamp;
                ev.data[0] = selected.cct;
                ev.data[1] = static_cast<float>(compRgbc[0]);
                ev.data[2] = static_cast<float>(compRgbc[1]);
                ev.data[3] = static_cast<float>(compRgbc[2]);
                ev.data[4] = static_cast<float>(compRgbc[3]);
                ev.data[9] = selected.lux;
                out->push_back(ev);
            }
        }
    }
}

void MacanSensorPlugin::handleRawCctEvent(const sensors_event_t& event,
                                          std::vector<sensors_event_t>* out) {
    if (!mVirtualRgbActive) return;
    const int32_t mode = static_cast<int32_t>(std::lround(event.data[2]));
    const int32_t algo = static_cast<int32_t>(std::lround(event.data[8]));
    if (fusionRgbNeedsCwbPath(mode, algo)) {
        return;
    }
    const float cct = event.data[0];
    const float lux = std::max(0.0f, event.data[11]);
    MS_LOGD("front cct (sensor path): mode=%d algo=%d %.0f K lux=%.1f rgbc=%.0f/%.0f/%.0f/%.0f",
            mode, algo, cct, lux, event.data[4], event.data[5], event.data[6], event.data[7]);
    DualAmbientCctSelector::Sample selected;
    if (mDualCctSelector.onFrontSample(cct, lux, &selected)) {
        logCctDecision("front-sensor", mDualCctSelector.lastDecision());
        sensors_event_t ev{};
        ev.version = sizeof(sensors_event_t);
        ev.sensor = kVirtualRgbHandle;
        ev.type = kSensorTypeAmbientRgb;
        ev.timestamp = event.timestamp;
        ev.data[0] = selected.cct;
        ev.data[1] = event.data[4];
        ev.data[2] = event.data[5];
        ev.data[3] = event.data[6];
        ev.data[4] = event.data[7];
        ev.data[9] = selected.lux;
        out->push_back(ev);
    }
}

void MacanSensorPlugin::handleRearRgbEvent(const sensors_event_t& event,
                                           std::vector<sensors_event_t>* out) {
    if (!mVirtualRgbActive) return;
    const float cct = event.data[0];
    const float lux = std::max(0.0f, event.data[9]);
    MS_LOGD("rear cct: %.0f K lux=%.1f rgbc=%.0f/%.0f/%.0f/%.0f", cct, lux, event.data[1],
            event.data[2], event.data[3], event.data[4]);
    DualAmbientCctSelector::Sample selected;
    if (mDualCctSelector.onRearSample(cct, lux, &selected)) {
        logCctDecision("rear", mDualCctSelector.lastDecision());
        sensors_event_t ev{};
        ev.version = sizeof(sensors_event_t);
        ev.sensor = kVirtualRgbHandle;
        ev.type = kSensorTypeAmbientRgb;
        ev.timestamp = event.timestamp;
        ev.data[0] = selected.cct;
        ev.data[1] = event.data[1];
        ev.data[2] = event.data[2];
        ev.data[3] = event.data[3];
        ev.data[4] = event.data[4];
        ev.data[9] = selected.lux;
        out->push_back(ev);
    }
}

ssize_t MacanSensorPlugin::processIncomingEvents(sensors_event_t* buffer, size_t maxCount,
                                                 bool useFmq) {
    if (maxCount == 0) {
        return 0;
    }

    {
        std::lock_guard<std::mutex> lock(mLock);
        if (!mPendingEvents.empty()) {
            size_t emitted = 0;
            while (!mPendingEvents.empty() && emitted < maxCount) {
                buffer[emitted++] = mPendingEvents.front();
                mPendingEvents.pop_front();
            }
            return static_cast<ssize_t>(emitted);
        }
    }

    const ssize_t n = useFmq ? mBackend.pollFmq(mBackend.ctx, buffer, maxCount)
                             : mBackend.poll(mBackend.ctx, buffer, maxCount);
    if (n <= 0) {
        return n;
    }

    std::unique_lock<std::mutex> lock(mLock);
    if (!mExposesVirtualLight && !mExposesVirtualRgb) {
        return n;
    }

    std::vector<sensors_event_t> out;
    out.reserve(static_cast<size_t>(n) + 2);

    for (ssize_t i = 0; i < n; ++i) {
        const sensors_event_t ev = buffer[i];
        if (ev.sensor == mRawLightHandle && ev.type == kSensorTypeHighPwmLight) {
            if (mExtRawLightActive) {
                out.push_back(ev);
            }
            handleRawLightEvent(lock, ev, &out);
        } else if (ev.sensor == mRawCctHandle && ev.type == kSensorTypeHighPwmCct) {
            if (mExtRawCctActive) {
                out.push_back(ev);
            }
            handleRawCctEvent(ev, &out);
        } else if (ev.sensor == mRearRgbHandle && ev.type == kSensorTypeRearRgb) {
            if (mExtRearRgbActive) {
                out.push_back(ev);
            }
            handleRearRgbEvent(ev, &out);
        } else {
            out.push_back(ev);
        }
    }

    const size_t copyCount = std::min(out.size(), maxCount);
    for (size_t i = 0; i < copyCount; ++i) {
        buffer[i] = out[i];
    }
    for (size_t i = copyCount; i < out.size(); ++i) {
        mPendingEvents.push_back(out[i]);
    }
    return static_cast<ssize_t>(copyCount);
}

ssize_t MacanSensorPlugin::poll(sensors_event_t* buffer, size_t count) {
    return processIncomingEvents(buffer, count, /*useFmq=*/false);
}

ssize_t MacanSensorPlugin::pollFmq(sensors_event_t* buffer, size_t maxNumEventsToRead) {
    return processIncomingEvents(buffer, maxNumEventsToRead, /*useFmq=*/true);
}

int32_t MacanSensorPlugin::setOperationMode(uint32_t mode) {
    return mBackend.setOperationMode(mBackend.ctx, mode);
}

int32_t MacanSensorPlugin::injectSensorData(const sensors_event_t* event) {
    return mBackend.injectSensorData(mBackend.ctx, event);
}

int32_t MacanSensorPlugin::registerDirectChannel(const sensors_direct_mem_t* memory,
                                                 int32_t* channelHandle) {
    return mBackend.registerDirectChannel(mBackend.ctx, memory, channelHandle);
}

int32_t MacanSensorPlugin::unregisterDirectChannel(int32_t channelHandle) {
    return mBackend.unregisterDirectChannel(mBackend.ctx, channelHandle);
}

int32_t MacanSensorPlugin::configureDirectChannel(int32_t sensorHandle, int32_t channelHandle,
                                                  const struct sensors_direct_cfg_t* config) {
    if (sensorHandle == kVirtualLightHandle || sensorHandle == kVirtualRgbHandle) {
        return badValueStatus();
    }
    return mBackend.configureDirectChannel(mBackend.ctx, sensorHandle, channelHandle, config);
}

void MacanSensorPlugin::writeWakeLockHandled(uint32_t count) {
    mBackend.writeWakeLockHandled(mBackend.ctx, count);
}

bool MacanSensorPlugin::needsDisplayState() const { return true; }

void MacanSensorPlugin::onDisplayStateChanged(int32_t displayId, int32_t state) {
    if (displayId != 0) {
        return;
    }
    std::lock_guard<std::mutex> lock(mLock);
    if (state == mDisplayState) {
        return;
    }
    mDisplayState = state;
    if (!isDisplayStateCwbAllowed(state)) {
        mLastCwbNs = -1;
    } else if (mVirtualLightActive || mVirtualRgbActive) {
        mCwbWakeRequested = true;
    }
    mCwbCv.notify_all();
}

void MacanSensorPlugin::ensureCwbThreadStartedLocked() {
    if (mCwbThreadStarted || !mProvider) {
        return;
    }
    mCwbThreadStarted = true;
    mCwbThread = std::thread([this]() { cwbWorkerLoop(); });
}

void MacanSensorPlugin::cwbWorkerLoop() {
    std::unique_lock<std::mutex> lock(mLock);
    int lastCaptureOk = -1;  // -1 before the first capture, then 0 or 1
    while (!mShutdown) {
        const bool shouldPoll = (mVirtualLightActive || mVirtualRgbActive) && mLastBri > 0 &&
                                isDisplayStateCwbAllowed(mDisplayState) && mProfileLoaded;
        if (!shouldPoll) {
            mCwbWakeRequested = false;
            mCwbCv.wait(lock, [this]() {
                return mShutdown || ((mVirtualLightActive || mVirtualRgbActive) &&
                                     mLastBri > 0 && isDisplayStateCwbAllowed(mDisplayState) &&
                                     mProfileLoaded);
            });
            continue;
        }

        mCwbWakeRequested = false;
        const FusionLightRect rect = mProfile.cwbRect;
        const int32_t periodMs =
                std::clamp(mProfile.cwbPeriodMs, kMinCwbPeriodMs, kMaxCwbPeriodMs);
        lock.unlock();

        int rgb[3] = {0, 0, 0};
        const bool ok = mProvider->captureCwbRgb(rect, rgb);

        if (static_cast<int>(ok) != lastCaptureOk) {
            if (ok) {
                MS_LOGI("CWB capture working (rgb=%d/%d/%d)", rgb[0], rgb[1], rgb[2]);
            } else {
                MS_LOGW("CWB capture failing; front lux/CCT samples are dropped until it recovers");
            }
            lastCaptureOk = static_cast<int>(ok);
        }
        MS_LOGD("cwb capture: ok=%d rgb=%d/%d/%d", ok ? 1 : 0, rgb[0], rgb[1], rgb[2]);

        lock.lock();
        if (ok && isDisplayStateCwbAllowed(mDisplayState)) {
            mLastCwbRgb[0] = rgb[0];
            mLastCwbRgb[1] = rgb[1];
            mLastCwbRgb[2] = rgb[2];
            mLastCwbNs = mProvider->elapsedRealtimeNs();
        }
        if (!mShutdown && !mCwbWakeRequested) {
            mCwbCv.wait_for(lock, std::chrono::milliseconds(periodMs),
                            [this]() { return mShutdown || mCwbWakeRequested; });
        }
    }
}

}  // namespace vibeos::macan::sensors
