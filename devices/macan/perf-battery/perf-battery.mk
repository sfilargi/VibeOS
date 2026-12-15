#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Performance and battery configuration on OnePlus 15R (macan):
# - W7.12: Enable AOSP auto power modes (Light Doze, Deep Doze, App Standby
#   Buckets) matching stock's framework-res.apk (VibeOSMacanPerfBatteryFrameworkRes),
#   and enable property-gated screen-off alarm alignment (5-min grid, 15-min
#   ACME no-network escalation) and non-system FLAG_WAKE_FROM_IDLE downgrade.
# - W7.9: Configure AOSP mmd ZRAM dynamically per SKU via vibeos_zram_config
#   on early-boot (12 GB SKU: 12 GiB zstdn; 16 GB SKU: 12 GiB lz4; priority
#   32758) and user-configurable RAM Expansion (Settings > About phone > RAM,
#   4/8/12 GB default 12 GB, mapped to 2/4/6 GiB per-boot encrypted writeback
#   in /data/per_boot/zram with 7 GiB free margin and 19 GiB storage gate).
# - W7.18: Enable property-gated lockscreen 15 s screen-off cap, Battery Saver
#   15 s screen-off timeout backup/restore, 5-min screen-off partial wakelock
#   policing, and stock Battery Saver policy profile (GPS/vibration/firewall/
#   SoundTrigger/optional sensors/AOD/night mode/launch boost stay enabled,
#   brightness reduction per power_save_backlight_state + stock battery-level
#   curve, and touch haptic backup/disable/restore).
# - W7.5: Keep AOSP CachedAppOptimizer defaults (use_freezer=true, 10 s
#   debounce, 1024 max cached processes, use_compaction=false) which match
#   stock US EX01 (where HANS is disabled at runtime).
# See perf-battery/README for details, deviations, and on-phone checks.

PRODUCT_PACKAGES += \
    VibeOSMacanPerfBatteryFrameworkRes \
    VibeOSMacanRamExpand \
    vibeos_zram_config

# AOSP mmd ZRAM + encrypted per-boot writeback (W7.9).
# mmd.zram.enabled and device_priority are constant across all macan SKUs.
# The mutable size/comp_algorithm/writeback.* defaults below match the 12 GB
# SKU with default 12 GB RAM Expansion (6 GiB writeback) and are updated at
# early-boot by vibeos_zram_config + init.vibeos.macan.rc for the actual RAM
# SKU (12 GB zstdn vs 16 GB lz4) and user RAM Expansion setting.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    mmd.zram.enabled=true \
    mmd.zram.size=12884901888 \
    mmd.zram.comp_algorithm=zstdn \
    mmd.zram.device_priority=32758 \
    mmd.zram.writeback.enabled=true \
    mmd.zram.writeback.device_size=6442450944 \
    mmd.zram.writeback.min_free_space_mib=7168 \
    mmd.zram.writeback.max_bytes_per_day=2147483648

# Property gates for the macan perf-battery framework patches (off on other devices).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.perf.alarm_align=true \
    ro.vibeos.perf.wakelock_screenoff=true \
    ro.vibeos.perf.battery_saver_stock=true
