#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Location stack on OnePlus 15R (macan): AOSP GnssLocationProvider NTP config
# and Qualcomm's IZat stack. The stock APK and SDK jar come from ../ports.txt
# (staged by `vos blobs ports macan`). VibeOSNetworkLocation and
# ro.vibeos.location.fused_gps_fallback are wired in shared config/common.mk.

PRODUCT_PACKAGES += \
    com.qti.location.sdk.xml \
    com.qualcomm.location.xml \
    privapp-permissions-vibeos-location.xml \
    vibeos-location-sysconfig.xml \
    VibeOSMacanLocationFrameworkRes
