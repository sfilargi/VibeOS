#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Performance and battery configuration on OnePlus 15R (macan):
# - W7.12: Enable AOSP auto power modes (Light Doze, Deep Doze, App Standby
#   Buckets) matching stock's framework-res.apk (VibeOSMacanPerfBatteryFrameworkRes),
#   and enable property-gated screen-off alarm alignment (5-min grid, 15-min
#   ACME no-network escalation) and non-system FLAG_WAKE_FROM_IDLE downgrade.
# - W7.9: Configure AOSP mmd ZRAM (12 GiB zstdn, priority 32758) and per-boot
#   encrypted 2 GiB ZRAM writeback in /data/per_boot/zram, matching stock
#   /odm/etc/init.oplus.mm-sys.sh sizing without writing plaintext swap to
#   /dev/block/by-name/hybridswap.
# - W7.18: Enable property-gated lockscreen 15 s screen-off cap, Battery Saver
#   15 s screen-off timeout backup/restore, and 5-min screen-off partial
#   wakelock policing.
# - W7.5: Keep AOSP CachedAppOptimizer defaults (use_freezer=true, 10 s
#   debounce, 1024 max cached processes) which match stock US EX01 (where
#   HANS is disabled at runtime).
# See perf-battery/README for details, deviations, and on-phone checks.

PRODUCT_PACKAGES += \
    VibeOSMacanPerfBatteryFrameworkRes

# AOSP mmd ZRAM + encrypted per-boot writeback (W7.9).
# Stock vendor_dlkm/zram.ko + oplus_bsp_zstdn.ko provide zstdn, backing_dev,
# and writeback_limit sysfs nodes; vendor init skips zram setup on macan.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    mmd.zram.enabled=true \
    mmd.zram.size=12884901888 \
    mmd.zram.comp_algorithm=zstdn \
    mmd.zram.device_priority=32758 \
    mmd.zram.writeback.enabled=true \
    mmd.zram.writeback.device_size=2147483648 \
    mmd.zram.writeback.min_free_space_mib=7168 \
    mmd.zram.writeback.max_bytes_per_day=2147483648

# Property gates for the macan perf-battery framework patches (off on other devices).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.perf.alarm_align=true \
    ro.vibeos.perf.wakelock_screenoff=true
