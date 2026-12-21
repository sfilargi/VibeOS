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
# Phase 2: RamsKeyboard (overrides LatinIME) and RamsLauncher (ROLE_HOME +
# unified QuickStep/Recents, overrides Launcher3QuickStep).
# Host/test-only modules (RamsDesignSystemRoboTests, RamsStorybookCatalog,
# RamsScreenshotRuleLib, RamsScreenshotStubApp, RamsDesignControlsRoboTests,
# RamsKeyboardRoboApp, RamsKeyboardRoboTests, RamsLauncherRoboApp,
# RamsLauncherRoboTests) must never be listed here.
PRODUCT_PACKAGES += \
    VibeOSRamsFrameworkRes \
    VibeOSRamsSystemUIRes \
    VibeOSRamsSettingsProviderRes \
    RamsKeyboard \
    RamsLauncher \
    sysconfig-vibeos-rams.xml

# VibeOS v5 system font (Inter 4.1 static TTFs + /product/etc/fonts_customization.xml;
# staged outside git by `vos fonts fetch` from prebuilts/fonts.txt).
$(call inherit-product, vendor/vibeos/ui/fonts/fonts.mk)

# Phase 5: Essential tools and local media (VibeOSCamera is shared across all
# devices via apps/Camera on AndroidX CameraX; DocumentsUI stays installed
# headless under VibeOSRamsDocumentsUIRes to preserve SAF pickers).
PRODUCT_PACKAGES += \
    VibeOSCamera \
    vibeos-camera-default-permissions.xml \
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

# Phase 4 (P4.7): RamsPhone privileged dialer and InCallService (overrides Dialer)
# plus Telecom RRO pinning system InCallService and dialer activity classes.
PRODUCT_PACKAGES += \
    RamsPhone \
    VibeOSRamsTelecomRes

# Phase 4 (P4.4, P4.5): RamsSetup offline first-boot wizard (overrides Provision)
# and RamsPeople privileged address book (overrides Contacts, ROLE_SYSTEM_CONTACTS).
PRODUCT_PACKAGES += \
    RamsSetup \
    RamsPeople

# Phase 6 (P6.1, P6.2, P6.3, P6.5): RamsAppStore (F-Droid Index v2), RamsListen
# (overrides Music), RamsMail (IMAP/SMTP TLS), and RamsMaps (offline OSM).
# VibeOSBrowser (P6.4, DECISION-5 Option A) is built out-of-tree on dev1.
PRODUCT_PACKAGES += \
    RamsAppStore \
    RamsListen \
    RamsMail \
    RamsMaps
