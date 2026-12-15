/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "zram_config.h"

#include <cassert>
#include <iostream>

using vibeos::zram::ZramPlan;
using vibeos::zram::compute_zram_plan;
using vibeos::zram::kGiB;
using vibeos::zram::kMiB;

int main() {
    // 1. 12 GB macan SKU (256 GB UFS, ~11.2 GiB kernel MemTotal, 100 GiB free, default unset lvl)
    {
        const uint64_t mem_12g_kib = 11700000ULL;
        const uint64_t data_256g = 230ULL * kGiB;
        const uint64_t avail_100g = 100ULL * kGiB;
        ZramPlan p = compute_zram_plan(mem_12g_kib, data_256g, avail_100g, true, -1);
        assert(p.ram_gb == 12);
        assert(p.rom_gb == 256);
        assert(p.comp_algorithm == "zstdn");
        assert(p.zram_size_bytes == 12ULL * kGiB);
        assert(p.cfg_options_gb[0] == 4 && p.cfg_options_gb[1] == 8 && p.cfg_options_gb[2] == 12);
        assert(p.default_lvl == 2);
        assert(p.selected_lvl == 2);
        assert(p.swapsize_gb == 12);
        assert(p.swapsize_curr_gb == 12);
        assert(p.storage_min_gb == 19);
        assert(p.condition);
        assert(p.err_code == 0);
        assert(p.writeback_enabled);
        assert(p.writeback_device_size_bytes == 6ULL * kGiB);
        assert(p.writeback_min_free_space_mib == 7168ULL);
    }

    // 2. 16 GB macan SKU (512 GB UFS, ~15.1 GiB kernel MemTotal, 200 GiB free, default unset lvl)
    {
        const uint64_t mem_16g_kib = 15800000ULL;
        const uint64_t data_512g = 470ULL * kGiB;
        const uint64_t avail_200g = 200ULL * kGiB;
        ZramPlan p = compute_zram_plan(mem_16g_kib, data_512g, avail_200g, true, -1);
        assert(p.ram_gb == 16);
        assert(p.rom_gb == 512);
        assert(p.comp_algorithm == "lz4");
        assert(p.zram_size_bytes == 12ULL * kGiB);
        assert(p.cfg_options_gb[0] == 4 && p.cfg_options_gb[1] == 8 && p.cfg_options_gb[2] == 12);
        assert(p.selected_lvl == 2);
        assert(p.swapsize_curr_gb == 12);
        assert(p.storage_min_gb == 19);
        assert(p.condition);
        assert(p.writeback_enabled);
        assert(p.writeback_device_size_bytes == 6ULL * kGiB);
    }

    // 3. RAM Expansion level selection: 4 GB (lvl 0) -> 2 GiB, 8 GB (lvl 1) -> 4 GiB
    {
        ZramPlan p0 = compute_zram_plan(11700000ULL, 230ULL * kGiB, 100ULL * kGiB, true, 0);
        assert(p0.swapsize_gb == 4);
        assert(p0.swapsize_curr_gb == 4);
        assert(p0.writeback_enabled);
        assert(p0.writeback_device_size_bytes == 2ULL * kGiB);

        ZramPlan p1 = compute_zram_plan(15800000ULL, 470ULL * kGiB, 100ULL * kGiB, true, 1);
        assert(p1.comp_algorithm == "lz4");
        assert(p1.swapsize_gb == 8);
        assert(p1.swapsize_curr_gb == 8);
        assert(p1.writeback_enabled);
        assert(p1.writeback_device_size_bytes == 4ULL * kGiB);
    }

    // 4. User disables RAM Expansion -> ZRAM stays 12 GiB per-SKU, writeback off, err=1009
    {
        ZramPlan p = compute_zram_plan(15800000ULL, 470ULL * kGiB, 100ULL * kGiB, false, 1);
        assert(p.comp_algorithm == "lz4");
        assert(p.zram_size_bytes == 12ULL * kGiB);
        assert(p.swapsize_gb == 8);
        assert(p.swapsize_curr_gb == 0);
        assert(!p.condition);
        assert(p.err_code == 1009);
        assert(!p.writeback_enabled);
        assert(p.writeback_device_size_bytes == 0ULL);
    }

    // 5. Insufficient /data free space (< 19 GiB) -> writeback off, err=-6
    {
        ZramPlan p = compute_zram_plan(11700000ULL, 230ULL * kGiB, 18ULL * kGiB, true, 2);
        assert(p.comp_algorithm == "zstdn");
        assert(p.zram_size_bytes == 12ULL * kGiB);
        assert(p.storage_min_gb == 19);
        assert(!p.condition);
        assert(p.swapsize_curr_gb == 0);
        assert(p.err_code == -6);
        assert(!p.writeback_enabled);
        assert(p.writeback_device_size_bytes == 0ULL);

        // Exact boundary (19 GiB) succeeds.
        ZramPlan p_ok = compute_zram_plan(11700000ULL, 230ULL * kGiB, 19ULL * kGiB, true, 2);
        assert(p_ok.condition);
        assert(p_ok.swapsize_curr_gb == 12);
        assert(p_ok.writeback_enabled);
        assert(p_ok.writeback_device_size_bytes == 6ULL * kGiB);
    }

    // 6. Out-of-range level falls back to stock default_lvl (2)
    {
        ZramPlan p = compute_zram_plan(11700000ULL, 230ULL * kGiB, 100ULL * kGiB, true, 99);
        assert(p.selected_lvl == 2);
        assert(p.swapsize_gb == 12);
    }

    // 7. parse_int_or_default handles valid ints, trailing junk, and 64-bit / int overflow
    {
        assert(vibeos::zram::parse_int_or_default("0", -1) == 0);
        assert(vibeos::zram::parse_int_or_default("2", -1) == 2);
        assert(vibeos::zram::parse_int_or_default("", -1) == -1);
        assert(vibeos::zram::parse_int_or_default("2abc", -1) == -1);
        assert(vibeos::zram::parse_int_or_default("99999999999999999999999", -1) == -1);
        assert(vibeos::zram::parse_int_or_default("4294967296", -1) == -1);
        assert(vibeos::zram::parse_int_or_default("-4294967296", -1) == -1);
    }

    std::cout << "OK (7 zram_config tests)\n";
    return 0;
}
