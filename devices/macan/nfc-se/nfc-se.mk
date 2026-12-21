#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# NFC hardware antenna overlay on OnePlus 15R (macan).
# Pure NXP libnfc_vendor_extn.so is staged via ports.txt; standard AOSP
# com.android.nfcservices and com.android.se handle NFC and OMAPI natively.

PRODUCT_PACKAGES += \
    VibeOSMacanNfcSettingsRes
