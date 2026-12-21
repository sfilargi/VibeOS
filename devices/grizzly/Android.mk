#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Stock boot-chain images for grizzly (Pixel 11 Pro), shipped byte-identical as
# radio-style files: the build copies them into target-files RADIO/ and never
# re-footers them (BOARD_PREBUILT_* for boot images would). Staged by
# `vos blobs stage grizzly`; checked by `vblobs check-release`.
# Modelled on vendor/vibeos/devices/macan/Android.mk:1-18.

ifeq ($(TARGET_DEVICE),grizzly)
LOCAL_PATH := vendor/google/grizzly/images

VIBEOS_GRIZZLY_RADIO := boot init_boot vendor_boot vendor_kernel_boot dtbo pvmfw vbmeta_vendor
$(foreach i,$(VIBEOS_GRIZZLY_RADIO),\
  $(if $(wildcard $(LOCAL_PATH)/$(i).img),,\
    $(error $(LOCAL_PATH)/$(i).img missing: run ./vos blobs stage grizzly)))
$(foreach i,$(VIBEOS_GRIZZLY_RADIO),$(call add-radio-file,$(i).img))
endif
