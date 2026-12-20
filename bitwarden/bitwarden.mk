#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Passwords (Bitwarden Android, GPL-3.0-only): built from pinned upstream source
# + VibeOS patches and staged by `vos bitwarden stage` into vendor/vibeos-bitwarden.
# Wired as the default password manager, passkey manager (primary Credential
# Manager provider alongside stavfido2), and Autofill service.
# See vendor/vibeos/bitwarden/README.md.

PRODUCT_PACKAGES += \
    VibeOSBitwarden \
    VibeOSBitwardenFrameworkRes \
    sysconfig-com.x8bit.bitwarden.xml

# Enable VibeOS's one-time per-user SettingsProvider migration (v1/v2/v3) so
# devices upgrading over OTA get Passwords as primary Credential Manager and
# Autofill service (with stavfido2 kept enabled) without overriding any
# existing or later user choice.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.credman.default_upgrade=true
