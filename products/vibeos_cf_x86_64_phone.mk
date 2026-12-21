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

# RamsOS UI, the same as VibeOS phone products, so Cuttlefish boots
# the same SystemUI, launcher, apps and overlays as phone targets.
$(call inherit-product, vendor/vibeos/ui/rams.mk)

# The system image comes from this product's PRODUCT_PACKAGES (Kati), as on
# VibeOS phone targets, not from aosp_cf.mk's aosp_shared_system_image: see
# cf_kati_system_image.mk. The product variable is set here (a product's own
# PRODUCT_* value wins over inherited ones); the plain USE_ variable in that
# makefile, inherited last (inherited makefiles are read after this one).
PRODUCT_SOONG_DEFINED_SYSTEM_IMAGE :=

# No pvmfw (protected-VM firmware) image: Cuttlefish does not run protected VMs
# (shared/phone/device_vendor.mk), and with pvmfw chained in vbmeta first-stage
# init fails avb_slot_verify on the missing /dev/block/by-name/pvmfw_a
# (upstream b/536088107: the CF host package does not set the partition up yet).
PRODUCT_BUILD_PVMFW_IMAGE := false
$(call inherit-product, vendor/vibeos/products/cf_kati_system_image.mk)
