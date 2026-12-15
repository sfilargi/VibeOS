#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Location stack on OnePlus 15R (macan): AOSP GnssLocationProvider on the stock
# GNSS HAL (W6.5) and Qualcomm's IZat stack (W6.6). The stock APK and SDK jar
# come from ../ports.txt (staged by `vos blobs ports macan`). See README.

PRODUCT_PACKAGES += \
    com.qti.location.sdk.xml \
    com.qualcomm.location.xml \
    privapp-permissions-vibeos-location.xml \
    vibeos-location-sysconfig.xml \
    VibeOSMacanLocationFrameworkRes \
    VibeOSNetworkLocation

# Bounded one-shot GPS fallback in AOSP FusedLocation when NETWORK_PROVIDER is
# disabled or returns no fix (see patches/frameworks/base/0021-*).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.location.fused_gps_fallback=true
