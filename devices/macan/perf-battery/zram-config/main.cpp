/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#define LOG_TAG "vibeos_zram_config"

#include "zram_config.h"

#include <android-base/logging.h>
#include <android-base/properties.h>
#include <sys/statvfs.h>

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <string>

namespace {

using android::base::GetProperty;
using android::base::SetProperty;

uint64_t read_mem_total_kib() {
    std::ifstream in("/proc/meminfo");
    if (!in.is_open()) {
        LOG(ERROR) << "Failed to open /proc/meminfo";
        return 0;
    }
    std::string line;
    while (std::getline(in, line)) {
        if (line.rfind("MemTotal:", 0) == 0) {
            unsigned long long kb = 0;
            if (std::sscanf(line.c_str(), "MemTotal: %llu", &kb) == 1) {
                return static_cast<uint64_t>(kb);
            }
        }
    }
    LOG(ERROR) << "MemTotal not found in /proc/meminfo";
    return 0;
}

bool read_data_space(uint64_t* total_bytes, uint64_t* avail_bytes) {
    struct statvfs st {};
    if (statvfs("/data", &st) != 0) {
        LOG(ERROR) << "statvfs(/data) failed: " << std::strerror(errno);
        return false;
    }
    const uint64_t frsize = st.f_frsize ? static_cast<uint64_t>(st.f_frsize)
                                        : static_cast<uint64_t>(st.f_bsize);
    *total_bytes = static_cast<uint64_t>(st.f_blocks) * frsize;
    *avail_bytes = static_cast<uint64_t>(st.f_bavail) * frsize;
    return true;
}

bool set_prop_checked(const char* name, const std::string& value) {
    if (!SetProperty(name, value)) {
        LOG(ERROR) << "Failed to set property " << name << "=" << value;
        return false;
    }
    return true;
}

}  // namespace

int main() {
    android::base::InitLogging(nullptr, android::base::LogdLogger(android::base::SYSTEM));

    const uint64_t mem_total_kib = read_mem_total_kib();
    if (mem_total_kib == 0) {
        return 1;
    }

    uint64_t data_total_bytes = 0;
    uint64_t data_avail_bytes = 0;
    if (!read_data_space(&data_total_bytes, &data_avail_bytes)) {
        // Fallback: 256 GiB nominal, 0 avail so writeback stays safely disabled.
        data_total_bytes = 250ULL * vibeos::zram::kGiB;
        data_avail_bytes = 0ULL;
    }

    const vibeos::zram::ZramPlan plan = vibeos::zram::compute_zram_plan(
            mem_total_kib, data_total_bytes, data_avail_bytes, true, -1);

    // Publish mmd staging properties; init copies these into mmd.zram.* on ready=1.
    // Abort before setting ready=1 if any staging write fails so init never copies empty values.
    if (!set_prop_checked("sys.vibeos.zram.size", std::to_string(plan.zram_size_bytes)) ||
        !set_prop_checked("sys.vibeos.zram.comp_algorithm", plan.comp_algorithm) ||
        !set_prop_checked("sys.vibeos.zram.writeback.enabled",
                          plan.writeback_enabled ? "true" : "false") ||
        !set_prop_checked("sys.vibeos.zram.writeback.device_size",
                          std::to_string(plan.writeback_device_size_bytes)) ||
        !set_prop_checked("sys.vibeos.zram.writeback.min_free_space_mib",
                          std::to_string(plan.writeback_min_free_space_mib)) ||
        !set_prop_checked("sys.vibeos.zram.writeback.max_bytes_per_day",
                          std::to_string(plan.writeback_max_bytes_per_day)) ||
        !set_prop_checked("sys.vibeos.zram.ready", "1")) {
        return 1;
    }

    LOG(INFO) << "Configured ZRAM: ram=" << plan.ram_gb << "GB rom=" << plan.rom_gb
              << "GB algo=" << plan.comp_algorithm
              << " zram_bytes=" << plan.zram_size_bytes
              << " wb_enabled=" << (plan.writeback_enabled ? "true" : "false")
              << " wb_bytes=" << plan.writeback_device_size_bytes;
    return 0;
}
