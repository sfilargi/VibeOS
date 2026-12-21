#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#

PRODUCT_MAKEFILES := \
    vibeos_cf_x86_64_phone:$(LOCAL_DIR)/vibeos_cf_x86_64_phone.mk \
    vibeos_grizzly:$(LOCAL_DIR)/vibeos_grizzly.mk \
    vibeos_gsi_arm64:$(LOCAL_DIR)/vibeos_gsi_arm64.mk \
    vibeos_macan:$(LOCAL_DIR)/vibeos_macan.mk

COMMON_LUNCH_CHOICES := \
    vibeos_cf_x86_64_phone-cp4a-userdebug \
    vibeos_cf_x86_64_phone-cp4a-eng \
    vibeos_grizzly-cp4a-userdebug \
    vibeos_gsi_arm64-cp4a-userdebug \
    vibeos_macan-cp4a-userdebug
