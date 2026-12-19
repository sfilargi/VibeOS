#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS on Cuttlefish (x86_64-only phone). Board config, kernel and device
# setup come from AOSP's cuttlefish product; VibeOS changes come from
# vendor/vibeos/config/common.mk.

$(call inherit-product, device/google/cuttlefish/vsoc_x86_64_only/phone/aosp_cf.mk)
$(call inherit-product, vendor/vibeos/config/common.mk)

PRODUCT_NAME := vibeos_cf_x86_64_phone
PRODUCT_BRAND := VibeOS
PRODUCT_MANUFACTURER := VibeOS
PRODUCT_MODEL := VibeOS Cuttlefish x86_64

# RamsOS UI, the same as macan (devices/macan/device.mk), so Cuttlefish boots
# the same SystemUI, launcher, apps and overlays as the phone.
$(call inherit-product, vendor/vibeos/ui/rams.mk)
