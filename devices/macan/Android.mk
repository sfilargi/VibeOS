#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock boot-chain images for macan, shipped byte-identical as radio-style
# files: the build copies them into target-files RADIO/ and never re-footers
# them (BOARD_PREBUILT_* for boot images would). Staged by
# `vos blobs stage macan`; checked by `vblobs check-release`.

ifeq ($(TARGET_DEVICE),macan)
LOCAL_PATH := vendor/oneplus/macan/images

VIBEOS_MACAN_RADIO := boot init_boot vendor_boot dtbo recovery pvmfw vbmeta_vendor
$(foreach i,$(VIBEOS_MACAN_RADIO),\
  $(if $(wildcard $(LOCAL_PATH)/$(i).img),,\
    $(error $(LOCAL_PATH)/$(i).img missing: run ./vos blobs stage macan)))
$(foreach i,$(VIBEOS_MACAN_RADIO),$(call add-radio-file,$(i).img))
endif
