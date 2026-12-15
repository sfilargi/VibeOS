#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# System-side support for stock vendor telephony/data apps on OnePlus 15R
# (macan): IWlanService (W1.9), CneApp/CACertService/TimeService/
# TrustZoneAccessService (W1.10), and TxPwrAdmin (W2.14).
# See telephony-basics/README.

PRODUCT_PACKAGES += \
    vibeos-vendor-data-sysconfig.xml

# Override AOSP aosp_product.mk (ro.com.android.dataroaming?=true) to match
# stock odm/build.prop and system_ext/etc/build.prop (false). Both AOSP
# DataSettingsManager and vendor CneApp (WwanInfoRelay) read this default.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.com.android.dataroaming=false

# Stock system_ext/etc/build.prop dual-SIM slot and active modem counts.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.telephony.sim_slots.count=2 \
    telephony.active_modems.max_count=2
