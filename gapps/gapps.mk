#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Google apps (gapps.txt), staged by `vos blobs gapps <device>` into
# vendor/vibeos-gapps (outside git), and their settings.

$(call inherit-product, vendor/vibeos-gapps/gapps.mk)

PRODUCT_PACKAGES += \
    VibeOSGappsFrameworkRes \
    VibeOSGappsSettingsProviderRes
