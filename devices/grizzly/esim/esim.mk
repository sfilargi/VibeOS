#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Embedded SIM (eUICC + MEP) support on Google Pixel 11 Pro (grizzly):
# - US SKUs (G7SWN, GBC0H, GPQQ7) are eSIM-only (ro.telephony.sim_slots.count=1,
#   vendor/etc/init/hw/init.malibu.rc:972-979) with a soldered ST54 MEP eUICC
#   (non_removable_euicc_slots=[0] in vendor/overlay/framework-res, 2 logical
#   modems DSDS via MEP).
# - android.hardware.telephony.euicc.xml and android.hardware.telephony.euicc.mep.xml
#   installed into /product/etc/permissions/ (matching stock CP4A.261205.008.B2
#   product/etc/permissions/, byte-identical to AOSP frameworks/native/data/etc/).
# - OpenEUICC privileged LPA (packages/apps/OpenEUICC, already in tree) replaces
#   GMS-dependent stock EuiccGoogle. No GPIO esim-switch shim is needed on Pixel.
#
# Modelled on vendor/vibeos/devices/macan/esim/esim.mk.

PRODUCT_PACKAGES += \
    OpenEUICC \
    privapp_whitelist_im.angry.openeuicc.xml \
    vibeos-grizzly-euicc-feature.xml \
    vibeos-grizzly-euicc-mep-feature.xml \
    vibeos-grizzly-default-permissions-openeuicc.xml \
    vibeos-grizzly-sysconfig-openeuicc.xml

# Retain eSIM profiles across factory data reset when user opts in
# (stock CP4A.261205.008.B2 product/etc/build.prop:247).
PRODUCT_PRODUCT_PROPERTIES += \
    masterclear.allow_retain_esim_profiles_after_fdr=true
