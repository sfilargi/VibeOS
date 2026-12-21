# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Build vibeos_cf_x86_64_phone's system image from its PRODUCT_PACKAGES (Kati),
# as VibeOS phone targets do, instead of AOSP's fixed aosp_shared_system_image that
# aosp_cf.mk selects. That image would not carry VibeOS's system changes, and
# config/Android.bp's vibeos-removed-apps overrides fail its file_list_diff
# check. aosp_cf.mk itself falls back to the Kati image for coverage builds.
# vibeos_cf_x86_64_phone.mk unsets PRODUCT_SOONG_DEFINED_SYSTEM_IMAGE; this one
# must go with it (build/soong/fsgen/filesystem_creator.go panics on
# USE_SOONG_DEFINED_SYSTEM_IMAGE without PRODUCT_SOONG_DEFINED_SYSTEM_IMAGE).
USE_SOONG_DEFINED_SYSTEM_IMAGE :=
