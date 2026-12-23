#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibePass: NFC FIDO2 security-key Credential Manager provider (GPL-3.0-only),
# enabled by default on first boot and for new users. See apps/VibePass/README.md.

PRODUCT_PACKAGES += \
    VibePass \
    VibeOSVibePassFrameworkRes \
    sysconfig-org.vibeos.vibepass.xml

# Enable VibeOS's one-time per-user SettingsProvider migrations (frameworks/base
# patches 0048, 0051, 0093 and 0197): default providers for devices upgrading
# over OTA, and the stavfido2 -> VibePass rename of stored provider settings.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.credman.default_upgrade=true
