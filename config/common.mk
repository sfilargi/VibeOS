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

# Bring-up: trust the developer machine's adb key on userdebug/eng builds, so a
# freshly wiped device is reachable over adb without an on-screen prompt.
# `vos build` sets VIBEOS_ADB_KEYS to the container user's public key; the key
# is never committed. AOSP ignores PRODUCT_ADB_KEYS on user builds.
ifneq ($(VIBEOS_ADB_KEYS),)
PRODUCT_ADB_KEYS := $(VIBEOS_ADB_KEYS)
endif
