#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# RamsOS UI product wiring (ui/README.md).
# Inherited by products shipping the RamsOS interface.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.ui.rams=true

# Expose RamsOS build flag to Soong select() expressions (e.g. Launcher3 headless manifest).
$(call soong_config_set_bool,vibeos,rams_ui,true)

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

# Phase 5: Essential tools and local media (VibeOSCamera is wired via
# devices/macan/camera-app-3b/camera-app-3b.mk; DocumentsUI stays installed
# headless under VibeOSRamsDocumentsUIRes to preserve SAF pickers).
PRODUCT_PACKAGES += \
    RamsNotes \
    RamsCalculator \
    RamsClock \
    RamsCalendar \
    RamsPhotos \
    RamsFiles \
    VibeOSRamsDocumentsUIRes

# Phase 4: Communication and system-surface overlays (currently committed modules:
# RamsMessages, VibeOSRamsOpenEuiccRes, VibeOSRamsPermissionRes, VibeOSRamsIntentResolverRes).
PRODUCT_PACKAGES += \
    VibeOSRamsOpenEuiccRes \
    VibeOSRamsPermissionRes \
    VibeOSRamsIntentResolverRes \
    RamsMessages

# Phase 4 (P4.1): RamsSettings front-end and Paper RRO for headless AOSP Settings.
PRODUCT_PACKAGES += \
    RamsSettings \
    VibeOSRamsSettingsRes

# Phase 4 (P4.7): RamsPhone privileged dialer and InCallService (overrides Dialer).
PRODUCT_PACKAGES += \
    RamsPhone

# Phase 6 (P6.2): RamsAppStore native privileged F-Droid Index v2 client.
PRODUCT_PACKAGES += \
    RamsAppStore
