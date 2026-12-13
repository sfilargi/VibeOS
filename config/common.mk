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
