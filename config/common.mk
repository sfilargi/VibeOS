#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Configuration shared by every VibeOS product. Device products inherit this
# after their hardware product. Use list variables (+=) here; single-value
# variables such as PRODUCT_BRAND belong in each product makefile.

VIBEOS_VERSION := 0.1.0

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.version=$(VIBEOS_VERSION)

# AOSP apps VibeOS leaves out (config/removed-apps.txt).
PRODUCT_PACKAGES += vibeos-removed-apps

# Gesture navigation by default. OverlayManagerService enables this overlay at
# boot when no overlay of its category (com.android.internal.navigation_bar_mode)
# is enabled, so it applies to new and already set-up devices alike until the user
# picks a mode in Settings, and never overrides that choice. The overlay-config
# alternative (product/overlay/config/config.xml) would turn every static overlay
# in /product off unless listed there. Optional (?=): products with sound themes set
# the full list in vendor/vibeos/sounds/sounds.mk.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.boot.vendor.overlay.theme?=com.android.internal.systemui.navbar.gestural

# Bring-up: trust the developer machine's adb key on userdebug/eng builds, so a
# freshly wiped device is reachable over adb without an on-screen prompt.
# `vos build` sets VIBEOS_ADB_KEYS to the container user's public key; the key
# is never committed. AOSP ignores PRODUCT_ADB_KEYS on user builds.
ifneq ($(VIBEOS_ADB_KEYS),)
PRODUCT_ADB_KEYS := $(VIBEOS_ADB_KEYS)
endif

# VibePass: NFC FIDO2 security-key Credential Manager provider (apps/VibePass/README.md).
$(call inherit-product, vendor/vibeos/apps/VibePass/vibepass.mk)

# Google apps the way LineageOS users get them (MindTheGapps), see gapps/gapps.txt.
$(call inherit-product, vendor/vibeos/gapps/gapps.mk)

# Prebuilt user-app preinstaller infrastructure (apps/Preinstall) and shared user-app
# preinstalls (StavMail) installed as ordinary unprivileged user apps at first boot on
# every VibeOS device.
PRODUCT_PACKAGES += \
    VibeOSPreinstall \
    preinstall_StavMail

# BeaconDB network location provider (apps/NetworkLocation) and bounded AOSP
# FusedLocation GPS fallback (patches/frameworks/base/0021) for all VibeOS devices.
PRODUCT_PACKAGES += VibeOSNetworkLocation
PRODUCT_PRODUCT_PROPERTIES += ro.vibeos.location.fused_gps_fallback=true
