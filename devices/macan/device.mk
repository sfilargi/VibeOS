#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# OnePlus 15R (macan). Only system/system_ext/product are ours; the vendor
# side is the stock image set (see BoardConfig.mk).

# Dynamic partitions in super, Virtual A/B with compression, as stock
# (ro.boot.dynamic_partitions, ro.virtual_ab.* on the phone). Without the
# first, target-files has no META/dynamic_partitions_info.txt and
# ota_from_target_files cannot make an update.
PRODUCT_USE_DYNAMIC_PARTITIONS := true
# Virtual A/B with compression.
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/vabc_features.mk)
PRODUCT_VIRTUAL_AB_COMPRESSION_METHOD := lz4

PRODUCT_SHIPPING_API_LEVEL := 36
PRODUCT_MAX_PAGE_SIZE_SUPPORTED := 16384
PRODUCT_NO_BIONIC_PAGE_SIZE_MACRO := true
PRODUCT_ENABLE_UFFD_GC := true

PRODUCT_CHARACTERISTICS := nosdcard

# The device manifest and kernel requirements live in the stock images.
PRODUCT_OTA_ENFORCE_VINTF_KERNEL_REQUIREMENTS := false

# The stock vendor still serves HIDL HALs (cryptoeng@1.0, esim@1.0,
# fingerprint@2.1, ...). AOSP adds the HIDL framework services only for
# shipping API <= 34; the stock system_ext ships them, and so did the GSI.
# Props OnePlus's init sets on stock (serial for the radio, boot/FTM mode).
PRODUCT_COPY_FILES += \
    vendor/vibeos/devices/macan/init.vibeos.macan.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/init.vibeos.macan.rc

PRODUCT_PACKAGES += \
    hwservicemanager \
    android.hidl.allocator@1.0-service \
    android.hidl.memory@1.0-impl

# The update client and its server; see vendor/vibeos/apps/Updater.
PRODUCT_PACKAGES += VibeOSUpdater
PRODUCT_PRODUCT_PROPERTIES += ro.vibeos.device=macan
