#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# stavfido2: NFC FIDO2 security-key Credential Manager provider (GPL-3.0-only),
# built from source in packages/apps/StavFido2 and enabled by default on first
# boot and for new users. See vendor/vibeos/stavfido2/README.md.

PRODUCT_PACKAGES += \
    StavFido2 \
    VibeOSStavFido2FrameworkRes \
    sysconfig-org.stavkey.fido2.xml
