#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS generic system image (GSI) for arm64 Treble devices. It builds only
# system/system_ext/product and runs on a device's own vendor side (vendor,
# odm, kernel, firmware). First target: OnePlus 15R (macan) on its stock
# CPH2771_17.0.1.200 vendor.
#
# Mirrors build/make/target/product/aosp_arm64.mk. That file applies its GSI
# settings only when TARGET_PRODUCT is literally aosp_arm64, so we inherit
# gsi_release.mk ourselves.

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/generic_system.mk)
PRODUCT_ENFORCE_ARTIFACT_PATH_REQUIREMENTS := relaxed

$(call inherit-product, $(SRC_TARGET_DIR)/product/handheld_system_ext.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_system_ext.mk)
$(call inherit-product-if-exists, packages/modules/Virtualization/apex/product_packages.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/aosp_product.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/board/generic_arm64/device.mk)

AB_OTA_UPDATER := true
AB_OTA_PARTITIONS ?= system

MODULE_BUILD_FROM_SOURCE ?= true
$(call inherit-product, $(SRC_TARGET_DIR)/product/gsi_release.mk)

$(call inherit-product, vendor/vibeos/config/common.mk)

# Browser, VibeOS's web browser (prebuilts/browser.txt, staged by `vos browser stage`;
# arm64 only).
PRODUCT_PACKAGES += VibeOSBrowser

# Passwords (Bitwarden Android, GPL-3.0-only, prebuilts/bitwarden.txt; arm64 only).
$(call inherit-product, vendor/vibeos/bitwarden/bitwarden.mk)

PRODUCT_NAME := vibeos_gsi_arm64
PRODUCT_DEVICE := generic_arm64
PRODUCT_BRAND := VibeOS
PRODUCT_MANUFACTURER := VibeOS
PRODUCT_MODEL := VibeOS GSI arm64

PRODUCT_NO_BIONIC_PAGE_SIZE_MACRO := true
PRODUCT_ENABLE_UFFD_GC := true
