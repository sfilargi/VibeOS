#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# NFC vendor extensions (W6.14), Secure Element OMAPI access policy (W6.15),
# and NFC user features (W6.16) on OnePlus 15R (macan). See nfc-se/README.

PRODUCT_PACKAGES += \
    VibeOSMacanNfcSe \
    VibeOSMacanNfcSettingsRes \
    vibeos_nfcee_access.xml \
    com.oplus.nfc.hce_accesscard_region.xml

# Enable optional Oplus SecureElement compatibility layer in packages/apps/SecureElement
# (eSE allow-list + ACCESS_ESE + nfcee_access.xml fallback + eSIM app access + CPLC cache).
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.se.oplus_compat=true \
    persist.vibeos.se.ese_allowlist_enforce=true

# Stock NFC vendor extension and user-feature defaults on macan EX01 (SN220T).
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    persist.sys.oplus.nfc.antenna_area=top \
    persist.sys.oplus.nfc.always_enable=0 \
    ro.oplus.nfc.hce_accesscard=true \
    ro.oplus.nfc.gpfelica.support=false
