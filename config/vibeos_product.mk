#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS /product partition base for phone products shipping VibeOS apps
# (ui/vibe.mk). Mirrors build/make/target/product/aosp_product.mk and
# build/make/target/product/handheld_product.mk while omitting Camera2,
# Gallery2, and LatinIME (replaced by VibeOSCamera, VibePhotos, and
# VibeKeyboard) so Soong does not install their 6 orphan JNI .so symlinks
# under /product/app/{Camera2,Gallery2,LatinIME}/lib/arm64/.
#
# AOSP reference:
# - device/google/cuttlefish/vsoc_arm64_only/slim/aosp_cf.mk:34
#   (inherits media_product.mk directly instead of handheld_product.mk)
# - build/make/target/product/aosp_product.mk:18-41
# - build/make/target/product/handheld_product.mk:21-38

$(call inherit-product, $(SRC_TARGET_DIR)/product/media_product.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_product.mk)

# Phone sounds: the owner's Samsung sounds and sound themes, AOSP alarms (sounds/sounds.mk,
# in place of frameworks/base/data/sounds/AllAudio.mk; it sets the default ringtone and
# notification sound that aosp_product.mk:26-27 would).
$(call inherit-product, vendor/vibeos/sounds/sounds.mk)

# Additional settings used in AOSP phone products (aosp_product.mk:25-28)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.com.android.dataroaming?=true

# Retained non-overridden /product packages from handheld_product.mk and
# aosp_product.mk. Camera2, Gallery2, and LatinIME (plus Browser2, Calendar,
# Contacts, DeskClock, Music, QuickSearchBox, messaging, PhotoTable, and
# ThemePicker) are intentionally omitted rather than relying solely on Soong
# `overrides`, which leaves orphan JNI .so symlinks behind.
PRODUCT_PACKAGES += \
    frameworks-base-overlays \
    initial-package-stopped-states-aosp.xml \
    preinstalled-packages-platform-aosp-product.xml \
    preinstalled-packages-platform-handheld-product.xml \
    SettingsIntelligence

PRODUCT_PACKAGES_DEBUG += \
    frameworks-base-overlays-debug

# APN configuration (aosp_product.mk:40-41)
PRODUCT_COPY_FILES += \
    device/sample/etc/apns-full-conf.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/apns-conf.xml
