#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# OnePlus 15R (macan, CPH2771, SM8845 "canoe"): VibeOS system on the stock
# CPH2771_17.0.1.200(EX01) vendor side.
#
# We build system, system_ext and product. Everything below them ships
# byte-identical from the AVB-verified stock dump, staged by
# `vos blobs stage macan` into vendor/oneplus/macan/images/ (local only):
#   - vendor, odm, vendor_dlkm, system_dlkm: BOARD_PREBUILT_*IMAGE (copied as is)
#   - boot, init_boot, vendor_boot, dtbo, recovery, pvmfw, vbmeta_vendor:
#     radio-style files (Android.mk), so the build never re-footers them
# my_product is ours: built by stage from the stock files the vendor side
# reads (my_product.txt, tools/vblobs/myproduct.py). The AOSP build does not
# know it (Soong's super image takes only AOSP partitions): `vblobs assemble`
# signs it into IMAGES/ and adds it to the target-files' A/B and super
# partition lists, so the OTA creates and writes it. The stock fstab mounts it.
# vbmeta and vbmeta_system are rebuilt and signed with the VibeOS AVB key by
# `vblobs assemble` after signing (layout: device.json "release").
# Firmware is not shipped (device.json ship_firmware=false).

VIBEOS_MACAN_IMAGES := vendor/oneplus/macan/images

# --- CPU: 64-bit only, like stock (ro.zygote=zygote64, no 32-bit ABIs) -------
TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv8-a
TARGET_CPU_VARIANT := generic
TARGET_CPU_ABI := arm64-v8a
TARGET_SUPPORTS_64_BIT_APPS := true

TARGET_BOARD_PLATFORM := canoe
TARGET_BOOTLOADER_BOARD_NAME := canoe
TARGET_NO_BOOTLOADER := true
TARGET_NO_KERNEL := true
TARGET_NO_RECOVERY := true
BOARD_USES_RECOVERY_AS_BOOT :=

# --- Partitions ----------------------------------------------------------------
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_VENDOR := vendor
TARGET_COPY_OUT_ODM := odm
TARGET_COPY_OUT_VENDOR_DLKM := vendor_dlkm
TARGET_COPY_OUT_SYSTEM_DLKM := system_dlkm

BOARD_SYSTEMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_PRODUCTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDORIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_ODMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDOR_DLKMIMAGE_FILE_SYSTEM_TYPE := ext4
BOARD_SYSTEM_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs

BOARD_PREBUILT_VENDORIMAGE := $(VIBEOS_MACAN_IMAGES)/vendor.img
BOARD_PREBUILT_ODMIMAGE := $(VIBEOS_MACAN_IMAGES)/odm.img
BOARD_PREBUILT_VENDOR_DLKMIMAGE := $(VIBEOS_MACAN_IMAGES)/vendor_dlkm.img
BOARD_PREBUILT_SYSTEM_DLKMIMAGE := $(VIBEOS_MACAN_IMAGES)/system_dlkm.img
BOARD_USES_VENDORIMAGE := true
BOARD_USES_ODMIMAGE := true
BOARD_USES_VENDOR_DLKMIMAGE := true
BOARD_USES_SYSTEM_DLKMIMAGE := true

# Mount point for the stock fstab's /my_product (stock system has it too).
BOARD_ROOT_EXTRA_FOLDERS += my_product

TARGET_USERIMAGES_USE_F2FS := true
BOARD_USERDATAIMAGE_FILE_SYSTEM_TYPE := f2fs
BOARD_USES_METADATA_PARTITION := true

# super as on the phone (lpdump): one group, both slots via Virtual A/B.
BOARD_SUPER_PARTITION_SIZE := 16231956480
BOARD_SUPER_PARTITION_GROUPS := qti_dynamic_partitions
BOARD_QTI_DYNAMIC_PARTITIONS_SIZE := 16227762176
BOARD_QTI_DYNAMIC_PARTITIONS_PARTITION_LIST := \
    system system_ext product vendor odm vendor_dlkm system_dlkm

# --- A/B ---------------------------------------------------------------------
# Firmware partitions are deliberately absent: they stay as flashed.
AB_OTA_UPDATER := true
AB_OTA_PARTITIONS := \
    boot init_boot vendor_boot dtbo recovery pvmfw \
    vbmeta vbmeta_system vbmeta_vendor \
    system system_ext product \
    vendor odm vendor_dlkm system_dlkm

# --- AVB -----------------------------------------------------------------------
# Build-time keys are AOSP test keys; sign_target_files_apks and
# `vblobs assemble` replace vbmeta/vbmeta_system with the VibeOS AVB key.
BOARD_AVB_ENABLE := true
BOARD_AVB_ALGORITHM := SHA256_RSA4096
BOARD_AVB_KEY_PATH := external/avb/test/data/testkey_rsa4096.pem
BOARD_AVB_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_SYSTEM := system system_ext product
BOARD_AVB_VBMETA_SYSTEM_KEY_PATH := external/avb/test/data/testkey_rsa4096.pem
BOARD_AVB_VBMETA_SYSTEM_ALGORITHM := SHA256_RSA4096
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX_LOCATION := 2
BOARD_AVB_SYSTEM_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256
BOARD_AVB_SYSTEM_EXT_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256
BOARD_AVB_PRODUCT_ADD_HASHTREE_FOOTER_ARGS += --hash_algorithm sha256

# --- SELinux / VINTF ------------------------------------------------------------
# The vendor policy is the stock one in the prebuilt vendor/odm images
# (vendor sepolicy 202504; the system side carries the 202504 mapping).
# Ours: the updater's domain (vendor/vibeos/apps/Updater).
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/sepolicy/private
# What the stock vendor policy expects from the OnePlus system_ext, generated
# from the stock images by `vos blobs sepolicy macan`: the 202504 mapping (OEM
# types such as oppo_reserve_file reach vendor rules only through it), those
# types, and the stock labels for vendor-side paths and properties. Without the
# oplusreserve1 label subsys_daemon cannot verify the PCBA record and the modem
# reports Qualcomm's placeholder IMEI.
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/macan/sepolicy/private
# Hand-written device policy (the directory above is generated and rewritten).
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += vendor/vibeos/devices/macan/sepolicy/local/private

# OnePlus radio configuration from the stock my_* partitions (NV set id, eSIM
# mode, region) that the stock vendor daemons read; `vos blobs oemprops macan`.
TARGET_PRODUCT_PROP += vendor/vibeos/devices/macan/oem-radio.prop
