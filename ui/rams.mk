#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# RamsOS UI product wiring (ui/README.md).
# Inherited by products shipping the RamsOS interface.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.ui.rams=true

# Phase 1: Paper framework/dialog theme, SystemUI clipboard/Monet suppression,
# SettingsProvider defaults, and system_ext sysconfig skeleton.
# Host/test-only modules (RamsDesignSystemRoboTests, RamsStorybookCatalog,
# RamsScreenshotRuleLib, RamsScreenshotStubApp, RamsDesignControlsRoboTests)
# must never be listed here.
PRODUCT_PACKAGES += \
    VibeOSRamsFrameworkRes \
    VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes \
    sysconfig-vibeos-rams.xml
