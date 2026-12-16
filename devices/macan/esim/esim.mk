#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Embedded SIM (eUICC) support on OnePlus 15R (macan):
# - android.hardware.telephony.euicc feature XML (matches stock
#   my_product/etc/permissions/com.oplus.android-features.xml)
# - OpenEUICC privileged LPA (packages/apps/OpenEUICC, built from source)
#   and its privapp-permissions allowlist
# - default runtime permissions and sysconfig (non-stopped initial state
#   and power-save allowlist)
# See esim/README.

PRODUCT_PACKAGES += \
    OpenEUICC \
    VibeOSMacanOpenEuiccRes \
    privapp_whitelist_im.angry.openeuicc.xml \
    vibeos-macan-euicc-feature.xml \
    default-permissions-im.angry.openeuicc.xml \
    sysconfig-im.angry.openeuicc.xml
