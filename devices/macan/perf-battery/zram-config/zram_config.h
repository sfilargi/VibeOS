/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#ifndef VIBEOS_MACAN_ZRAM_CONFIG_H_
#define VIBEOS_MACAN_ZRAM_CONFIG_H_

#include <algorithm>
#include <array>
#include <cerrno>
#include <climits>
#include <cstdint>
#include <cstdlib>
#include <string>

namespace vibeos::zram {

constexpr uint64_t kKiB = 1024ULL;
constexpr uint64_t kMiB = 1024ULL * 1024ULL;
constexpr uint64_t kGiB = 1024ULL * 1024ULL * 1024ULL;

// Stock /odm/etc/init.oplus.mm-sys.sh constants.
constexpr uint64_t kZramIncreaseLimitMb = 2048ULL;
constexpr int kHybErrUnset = 1009;
constexpr int kNandswapErrNoSpace = -6;

// Stock /product/bin/init.oplus.nandswap.sh file-backed /data swapfile ratio.
constexpr uint64_t kNandswapFileRatio = 2ULL;

// Daily writeback wear cap (2 GiB/day).
constexpr uint64_t kDefaultMaxWritebackPerDayBytes = 2ULL * kGiB;

struct NandswapTableEntry {
    uint64_t rom_gb;
    int ram_gb;
    int default_lvl;
    std::array<int, 3> options_gb;
};

// Stock /product/bin/nandswap_tool V_NEW_DEF_CFG (.rodata 0x141c, first_api_level >= 35).
constexpr std::array<NandswapTableEntry, 12> kVNewDefCfg = {{
    {64, 3, 0, {1, 2, 4}},
    {64, 4, 0, {1, 2, 4}},
    {128, 4, 2, {1, 2, 4}},
    {128, 6, 1, {2, 4, 6}},
    {128, 8, 2, {4, 6, 8}},
    {256, 8, 2, {4, 6, 8}},
    {256, 12, 2, {4, 8, 12}},
    {512, 12, 2, {4, 8, 12}},
    {256, 16, 2, {4, 8, 12}},
    {512, 16, 2, {4, 8, 12}},
    {256, 24, 2, {4, 8, 12}},
    {512, 24, 2, {4, 8, 12}},
}};

struct ZramPlan {
    int ram_gb = 12;
    uint64_t rom_gb = 256;
    std::string comp_algorithm = "zstdn";
    uint64_t zram_size_bytes = 12ULL * kGiB;

    std::array<int, 3> cfg_options_gb = {4, 8, 12};
    int default_lvl = 2;
    int selected_lvl = 2;
    int swapsize_gb = 12;
    int swapsize_curr_gb = 12;
    int margin_gb = 7;
    int storage_min_gb = 19;
    bool condition = true;
    int err_code = 0;

    bool writeback_enabled = true;
    uint64_t writeback_device_size_bytes = 6ULL * kGiB;
    uint64_t writeback_min_free_space_mib = 7168ULL;
    uint64_t writeback_max_bytes_per_day = kDefaultMaxWritebackPerDayBytes;
};

// Parses a base-10 integer string with overflow/range checking, returning fallback on any error.
inline int parse_int_or_default(const std::string& s, int fallback) {
    if (s.empty()) return fallback;
    errno = 0;
    char* end = nullptr;
    long v = std::strtol(s.c_str(), &end, 10);
    if (errno == ERANGE || end == s.c_str() || *end != '\0' || v < INT_MIN || v > INT_MAX) {
        return fallback;
    }
    return static_cast<int>(v);
}

// Maps MemTotal (KiB) to marketed RAM tier in GiB, matching stock nandswap_tool.
inline int classify_ram_gb(uint64_t mem_total_kib) {
    if (mem_total_kib <= 3145728ULL) return 3;
    if (mem_total_kib <= 4194304ULL) return 4;
    if (mem_total_kib <= 6291456ULL) return 6;
    if (mem_total_kib <= 8388608ULL) return 8;
    if (mem_total_kib <= 12582912ULL) return 12;
    if (mem_total_kib <= 16777216ULL) return 16;
    return 24;
}

// Maps /data total bytes to marketed ROM tier in GiB, matching nandswap_tool (0x466c..0x46c0).
inline uint64_t classify_rom_gb(uint64_t data_total_bytes) {
    const uint64_t total_kib = data_total_bytes / kKiB;
    if ((total_kib >> 26) == 0) return 64;
    if ((total_kib >> 27) == 0) return 128;
    if ((total_kib >> 28) == 0) return 256;
    if ((total_kib >> 29) == 0) return 512;
    return 1024;
}

inline NandswapTableEntry lookup_nandswap_entry(uint64_t rom_gb, int ram_gb) {
    // Match stock nandswap_tool: pick rows matching ram_gb (falling back to highest ram <= ram_gb),
    // then exact rom_gb match or last row for that RAM tier.
    int matched_ram = 0;
    for (const auto& e : kVNewDefCfg) {
        if (e.ram_gb <= ram_gb && e.ram_gb >= matched_ram) {
            matched_ram = e.ram_gb;
        }
    }
    if (matched_ram == 0) {
        matched_ram = kVNewDefCfg.front().ram_gb;
    }

    const NandswapTableEntry* best = nullptr;
    for (const auto& e : kVNewDefCfg) {
        if (e.ram_gb == matched_ram) {
            best = &e;
            if (e.rom_gb == rom_gb) {
                return e;
            }
        }
    }
    return best ? *best : kVNewDefCfg.back();
}

// Computes stock per-SKU ZRAM parameters (/odm/etc/init.oplus.mm-sys.sh) and RAM Expansion
// writeback parameters (/product/bin/nandswap_tool + init.oplus.nandswap.sh) for AOSP mmd.
inline ZramPlan compute_zram_plan(
        uint64_t mem_total_kib,
        uint64_t data_total_bytes,
        uint64_t data_avail_bytes,
        bool user_enabled,
        int user_lvl) {
    ZramPlan plan;
    plan.ram_gb = classify_ram_gb(mem_total_kib);
    plan.rom_gb = classify_rom_gb(data_total_bytes);

    // 1. Per-RAM-size ZRAM base size and compression algorithm from /odm/etc/init.oplus.mm-sys.sh.
    uint64_t swap_size_mb = 10240ULL;
    plan.comp_algorithm = "lz4";
    if (mem_total_kib <= 524288ULL) {
        swap_size_mb = 384ULL;
    } else if (mem_total_kib <= 1048576ULL) {
        swap_size_mb = 768ULL;
    } else if (mem_total_kib <= 2097152ULL) {
        swap_size_mb = 1280ULL;
    } else if (mem_total_kib <= 3145728ULL) {
        swap_size_mb = 1536ULL;
    } else if (mem_total_kib <= 4194304ULL) {
        swap_size_mb = 2560ULL;
    } else if (mem_total_kib <= 6291456ULL) {
        swap_size_mb = 3072ULL;
    } else if (mem_total_kib <= 8388608ULL) {
        plan.comp_algorithm = "zstdn";
        swap_size_mb = 5632ULL;
    } else if (mem_total_kib <= 12582912ULL) {
        // 12 GB macan SKU: zstdn, 10240 MiB base + 2048 MiB increase = 12288 MiB (12 GiB).
        plan.comp_algorithm = "zstdn";
        swap_size_mb = 10240ULL;
    } else {
        // 16 GB+ macan SKU: lz4, 10240 MiB base + 2048 MiB increase = 12288 MiB (12 GiB).
        plan.comp_algorithm = "lz4";
        swap_size_mb = 10240ULL;
    }

    // Stock init.oplus.mm-sys.sh sets force_enable="true", always adding zram_increase_limit
    // (2048 MiB) to zram0 disksize (12288 MiB = 12 GiB on 12 GB and 16 GB macan SKUs).
    plan.zram_size_bytes = (swap_size_mb + kZramIncreaseLimitMb) * kMiB;

    // 2. Stock nandswap_tool V_NEW_DEF_CFG lookup and storage-space check.
    const NandswapTableEntry entry = lookup_nandswap_entry(plan.rom_gb, plan.ram_gb);
    plan.cfg_options_gb = entry.options_gb;
    plan.default_lvl = entry.default_lvl;
    plan.selected_lvl = (user_lvl >= 0 && user_lvl < 3) ? user_lvl : entry.default_lvl;
    plan.swapsize_gb = entry.options_gb[plan.selected_lvl];
    plan.margin_gb = (plan.rom_gb == 64) ? 5 : 7;
    plan.storage_min_gb = entry.options_gb[2] + plan.margin_gb;

    const uint64_t required_avail_bytes = static_cast<uint64_t>(plan.storage_min_gb) * kGiB;
    const bool storage_ok = (data_avail_bytes >= required_avail_bytes);

    if (!user_enabled) {
        plan.condition = false;
        plan.swapsize_curr_gb = 0;
        plan.err_code = kHybErrUnset;
    } else if (!storage_ok) {
        plan.condition = false;
        plan.swapsize_curr_gb = 0;
        plan.err_code = kNandswapErrNoSpace;
    } else {
        plan.condition = true;
        plan.swapsize_curr_gb = plan.swapsize_gb;
        plan.err_code = 0;
    }

    // 3. Map active RAM Expansion setting to AOSP mmd encrypted /data/per_boot/zram writeback,
    // using stock init.oplus.nandswap.sh's NANDSWAP_SZ_RATIO=2 (4/8/12 GB -> 2/4/6 GiB).
    plan.writeback_min_free_space_mib = static_cast<uint64_t>(plan.margin_gb) * 1024ULL;
    plan.writeback_max_bytes_per_day = kDefaultMaxWritebackPerDayBytes;
    if (plan.condition && plan.swapsize_curr_gb > 0) {
        plan.writeback_enabled = true;
        plan.writeback_device_size_bytes =
                (static_cast<uint64_t>(plan.swapsize_curr_gb) * kGiB) / kNandswapFileRatio;
    } else {
        plan.writeback_enabled = false;
        plan.writeback_device_size_bytes = 0ULL;
    }

    return plan;
}

}  // namespace vibeos::zram

#endif  // VIBEOS_MACAN_ZRAM_CONFIG_H_
