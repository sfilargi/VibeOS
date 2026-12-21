#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Hardware per-SKU ZRAM configuration for AOSP mmd on OnePlus 15R (macan).
# Standard AOSP Doze (config_enableAutoPowerModes in shared ui/overlays/framework-res),
# AlarmManagerService, PowerManagerService, and BatterySaverPolicy run unmodified.

PRODUCT_PACKAGES += \
    vibeos_zram_config

# AOSP mmd ZRAM + encrypted per-boot writeback.
# Defaults match the 12 GB SKU (zstdn, 12 GiB ZRAM, 6 GiB writeback) and are
# updated at early-boot by vibeos_zram_config + init.vibeos.macan.rc for the
# detected RAM/UFS hardware SKU (12 GB zstdn vs 16 GB lz4).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    mmd.zram.enabled=true \
    mmd.zram.size=12884901888 \
    mmd.zram.comp_algorithm=zstdn \
    mmd.zram.device_priority=32758 \
    mmd.zram.writeback.enabled=true \
    mmd.zram.writeback.device_size=6442450944 \
    mmd.zram.writeback.min_free_space_mib=7168 \
    mmd.zram.writeback.max_bytes_per_day=2147483648
