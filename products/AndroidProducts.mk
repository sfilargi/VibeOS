#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#

PRODUCT_MAKEFILES := \
    vibeos_cf_x86_64_phone:$(LOCAL_DIR)/vibeos_cf_x86_64_phone.mk \
    vibeos_gsi_arm64:$(LOCAL_DIR)/vibeos_gsi_arm64.mk

COMMON_LUNCH_CHOICES := \
    vibeos_cf_x86_64_phone-cp4a-userdebug \
    vibeos_cf_x86_64_phone-cp4a-eng \
    vibeos_gsi_arm64-cp4a-userdebug
