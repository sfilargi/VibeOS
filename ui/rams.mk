#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# RamsOS UI product wiring (ui/README.md).
# Inherited by products shipping the RamsOS interface.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.ui.rams=true

# Phase 1: Paper framework/dialog theme, SystemUI clipboard/Monet suppression,
# SettingsProvider defaults, and system_ext sysconfig.
# Phase 2: RamsKeyboard (overrides LatinIME), RamsLauncher (ROLE_HOME), and
# VibeOSRamsLauncher3Res (headless QuickStep / Paper Recents).
# Host/test-only modules (RamsDesignSystemRoboTests, RamsStorybookCatalog,
# RamsScreenshotRuleLib, RamsScreenshotStubApp, RamsDesignControlsRoboTests,
# RamsKeyboardRoboApp, RamsKeyboardRoboTests, RamsLauncherRoboApp,
# RamsLauncherRoboTests) must never be listed here.
PRODUCT_PACKAGES += \
    VibeOSRamsFrameworkRes \
    VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes \
    VibeOSRamsLauncher3Res \
    RamsKeyboard \
    RamsLauncher \
    sysconfig-vibeos-rams.xml
