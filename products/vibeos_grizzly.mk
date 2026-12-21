#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS for the Google Pixel 11 Pro (grizzly): the same system/system_ext/product
# stack as vibeos_macan, 64-bit only, on the stock CP4A.261205.008.B2 vendor side.
# Modelled on vendor/vibeos/products/vibeos_macan.mk:1-32.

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

$(call inherit-product, vendor/vibeos/devices/grizzly/device.mk)
$(call inherit-product, vendor/vibeos/config/common.mk)

PRODUCT_NAME := vibeos_grizzly
PRODUCT_DEVICE := grizzly
PRODUCT_BRAND := VibeOS
PRODUCT_MANUFACTURER := Google
PRODUCT_MODEL := Pixel 11 Pro
