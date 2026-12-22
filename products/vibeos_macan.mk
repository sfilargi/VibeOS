#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS for the OnePlus 15R (macan): the same system/system_ext/product stack
# as vibeos_gsi_arm64, 64-bit only, on the stock vendor side.

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/generic_system.mk)
PRODUCT_ENFORCE_ARTIFACT_PATH_REQUIREMENTS := strict
# The owner's Verdana is a system font family (vendor/vibeos/ui/fonts/Android.bp VibeOSVerdana);
# allowed the way gsi_release.mk:31 allows its system paths.
PRODUCT_ARTIFACT_PATH_REQUIREMENT_ALLOWED_LIST += \
    system/fonts/verdana.ttf \
    system/fonts/verdanai.ttf \
    system/fonts/verdanab.ttf \
    system/fonts/verdanaz.ttf

$(call inherit-product, $(SRC_TARGET_DIR)/product/handheld_system_ext.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_system_ext.mk)
$(call inherit-product, vendor/vibeos/config/vibeos_product.mk)

MODULE_BUILD_FROM_SOURCE ?= true

$(call inherit-product, vendor/vibeos/devices/macan/device.mk)
$(call inherit-product, vendor/vibeos/config/common.mk)

PRODUCT_NAME := vibeos_macan
PRODUCT_DEVICE := macan
PRODUCT_BRAND := OnePlus
PRODUCT_MANUFACTURER := OnePlus
PRODUCT_MODEL := CPH2771

# Stock identity in the build props, the way LineageOS does it for OnePlus phones
# (LineageOS/android_device_oneplus_waffle lineage-23.0 lineage_waffle.mk:24-30, applied by
# patches/build/soong/0001 and patches/build/make/0001). Google Play matches the device to
# its certified profile by these. Fingerprint: stock ro.build.fingerprint (devices/macan/
# device.json "stock.fingerprint"); description: the stock system build (ossi, incremental
# 1793803937232, stock system_ext/etc/build.prop), as LineageOS uses the qssi one.
PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildDesc="ossi-user 17 CP2A.260605.016 1793803937232 release-keys" \
    BuildFingerprint=OnePlus/CPH2771/OP612DL1:17/CP2A.260605.016/B.R4T3.219256d_53b128_505b2f:user/release-keys \
    DeviceName=OP612DL1 \
    DeviceProduct=CPH2771 \
    SystemDevice=OP612DL1 \
    SystemName=CPH2771
