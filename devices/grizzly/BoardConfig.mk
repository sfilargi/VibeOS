#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Google Pixel 11 Pro (grizzly, G7SWN, Tensor G6 "malibu"): VibeOS system on
# the stock CP4A.261205.008.B2 vendor side.
#
# Modelled on vendor/vibeos/devices/macan/BoardConfig.mk and cross-checked
# against AOSP Pixel references:
#   - ref-pixel/device_google_zumapro/BoardConfig-common.mk:29-32,66-76,89-116,173-194,239-257,364,400-407
#   - ref-pixel/device_google_caimito/caiman/BoardConfig.mk:18
#   - ref-pixel/device_google_zumapro-sepolicy/zumapro-sepolicy.mk:12-16
#
# We build system, system_ext and product. Everything below them ships
# byte-identical from the verified CP4A.261205.008.B2 factory image, staged by
# `vos blobs stage grizzly` into vendor/google/grizzly/images/ (local only):
#   - vendor, vendor_dlkm, system_dlkm: BOARD_PREBUILT_*IMAGE (copied as is;
#     system_dlkm must stay stock because its 81 GKI .ko modules match the
#     stock 4 KB GKI 6.12.81 kernel in boot.img)
#   - boot, init_boot, vendor_boot, vendor_kernel_boot, dtbo, pvmfw,
#     vbmeta_vendor: radio-style files (Android.mk), so the build never
#     re-footers them
# No odm partition and no standalone recovery partition (recovery lives in
# stock vendor_boot.img). vbmeta and vbmeta_system are rebuilt and signed with
# the VibeOS grizzly MLDSA65 AVB key by `vblobs assemble` (device.json "release").
# Firmware is not shipped (device.json ship_firmware=false).

VIBEOS_GRIZZLY_IMAGES := vendor/google/grizzly/images

# --- CPU: 64-bit only, like stock (vendor/build.prop:14,42-46,116) ------------
# Ref: device_google_zumapro/BoardConfig-common.mk:29-32
TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv8-2a
TARGET_CPU_VARIANT := cortex-a55
TARGET_CPU_ABI := arm64-v8a
TARGET_SUPPORTS_64_BIT_APPS := true

# Ref: device_google_caimito/caiman/BoardConfig.mk:18; vendor/build.prop:55-56
TARGET_BOARD_PLATFORM := malibu
TARGET_BOOTLOADER_BOARD_NAME := grizzly
# Ref: device_google_zumapro/BoardConfig-common.mk:66,70;
#      build/make/core/board_config.mk:534-544,1083-1086 (recovery lives in
#      stock vendor_boot.img, which is shipped byte-identical via Android.mk
#      with PRODUCT_BUILD_VENDOR_BOOT_IMAGE := false in device.mk)
TARGET_NO_BOOTLOADER := true
TARGET_NO_KERNEL := true
TARGET_NO_RECOVERY := true
BOARD_USES_RECOVERY_AS_BOOT :=

# --- Partitions (6 dynamic erofs partitions in super; no odm) ----------------
# Ref: device_google_zumapro/BoardConfig-common.mk:200,204,255-257;
#      lpdump super_empty.img; stock vendor/etc/fstab.malibu
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_VENDOR := vendor
TARGET_COPY_OUT_VENDOR_DLKM := vendor_dlkm
TARGET_COPY_OUT_SYSTEM_DLKM := system_dlkm

BOARD_SYSTEMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_PRODUCTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDORIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDOR_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEM_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs

BOARD_PREBUILT_VENDORIMAGE := $(VIBEOS_GRIZZLY_IMAGES)/vendor.img
BOARD_PREBUILT_VENDOR_DLKMIMAGE := $(VIBEOS_GRIZZLY_IMAGES)/vendor_dlkm.img
BOARD_PREBUILT_SYSTEM_DLKMIMAGE := $(VIBEOS_GRIZZLY_IMAGES)/system_dlkm.img
BOARD_USES_VENDORIMAGE := true
BOARD_USES_VENDOR_DLKMIMAGE := true
BOARD_USES_SYSTEM_DLKMIMAGE := true

# Ref: device_google_zumapro/BoardConfig-common.mk:190-194,364
TARGET_USERIMAGES_USE_F2FS := true
BOARD_USERDATAIMAGE_FILE_SYSTEM_TYPE := f2fs
BOARD_USES_METADATA_PARTITION := true
BOARD_FLASH_BLOCK_SIZE := 4096

# super as in stock super_empty.img (lpdump): 10 GiB, single group, Virtual A/B.
# Ref: device_google_zumapro/BoardConfig-common.mk:239-249
BOARD_SUPER_PARTITION_SIZE := 10737418240
BOARD_SUPER_PARTITION_GROUPS := google_dynamic_partitions
BOARD_GOOGLE_DYNAMIC_PARTITIONS_SIZE := 10733223936
BOARD_GOOGLE_DYNAMIC_PARTITIONS_PARTITION_LIST := \
    system system_dlkm system_ext product vendor vendor_dlkm

# --- A/B (15 non-firmware partitions; 25 firmware partitions excluded) -------
# Ref: device_google_zumapro/BoardConfig-common.mk:89-116
AB_OTA_UPDATER := true
AB_OTA_PARTITIONS := \
    boot init_boot vendor_boot vendor_kernel_boot dtbo pvmfw \
    vbmeta vbmeta_system vbmeta_vendor \
    system system_dlkm system_ext product \
    vendor vendor_dlkm

# --- Boot headers (stock unpack_bootimg: boot/init_boot/vendor_boot/vendor_kernel_boot v4)
# Ref: device_google_zumapro/BoardConfig-common.mk:400-404
BOARD_BOOT_HEADER_VERSION := 4
BOARD_INIT_BOOT_HEADER_VERSION := 4

# --- AVB (MLDSA65 matching stock spacecraft-17.4 bootloader) -----------------
# Build-time keys are AOSP MLDSA65 test keys; sign_target_files_apks and
# `vblobs assemble` replace vbmeta/vbmeta_system with the VibeOS grizzly AVB key
# (device.json release.vbmeta.algorithm = MLDSA65).
# Ref: device_google_zumapro/BoardConfig-common.mk:173-177,407;
#      stock avbtool info_image vbmeta.img (vbmeta_system at rollback slot 1)
BOARD_AVB_ENABLE := true
BOARD_AVB_ALGORITHM := MLDSA65
BOARD_AVB_KEY_PATH := external/avb/test/data/testkey_mldsa65.pem
BOARD_AVB_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_SYSTEM := system system_ext product
BOARD_AVB_VBMETA_SYSTEM_KEY_PATH := external/avb/test/data/testkey_mldsa65.pem
BOARD_AVB_VBMETA_SYSTEM_ALGORITHM := MLDSA65
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX_LOCATION := 1
BOARD_AVB_SYSTEM_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256
BOARD_AVB_SYSTEM_EXT_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256
BOARD_AVB_PRODUCT_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256

# --- SELinux -----------------------------------------------------------------
# Stock vendor plat_sepolicy_vers.txt = 202604 == PLATFORM_SEPOLICY_VERSION, so
# AOSP auto-generates /system_ext/etc/selinux/mapping/202604.cil from
# SYSTEM_EXT_PUBLIC_SEPOLICY_DIRS (system/sepolicy/Android.bp:381-390).
# Ref: device_google_zumapro-sepolicy/zumapro-sepolicy.mk:15-16
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/sepolicy/private
SYSTEM_EXT_PUBLIC_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/system_ext/public
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/grizzly/sepolicy/system_ext/private

# --- Product prop files (space-preserving LE Audio allowlists from stock) ----
# Ref: build/make/core/config.mk:1291, soong_config.mk:379;
#      stock product/etc/build.prop:63-79 (device/google/spacecraft/bluetooth/bluetooth.prop).
TARGET_PRODUCT_PROP += vendor/vibeos/devices/grizzly/connectivity/bluetooth.prop
