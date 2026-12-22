#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS UI product wiring (ui/README.md).
# Inherited by products shipping the VibeOS interface.

PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.ui.vibe=true

# Phase 1: Paper framework/dialog theme, SystemUI clipboard/Monet suppression,
# SettingsProvider defaults, and system_ext sysconfig.
# Phase 2: VibeKeyboard (overrides LatinIME) and VibeLauncher (ROLE_HOME +
# unified QuickStep/Recents, overrides Launcher3QuickStep).
# Host/test-only modules (VibeDesignSystemRoboTests, VibeStorybookCatalog,
# VibeScreenshotRuleLib, VibeScreenshotStubApp, VibeDesignControlsRoboTests,
# VibeKeyboardRoboApp, VibeKeyboardRoboTests, VibeLauncherRoboApp,
# VibeLauncherRoboTests) must never be listed here.
PRODUCT_PACKAGES += \
    VibeOSFrameworkRes \
    VibeOSSystemUIRes \
    VibeOSSettingsProviderRes \
    VibeKeyboard \
    VibeLauncher \
    sysconfig-vibeos-vibe.xml

# VibeOS v5 system font (Inter 4.1 static TTFs + /product/etc/fonts_customization.xml;
# staged outside git by `vos fonts fetch` from prebuilts/fonts.txt).
$(call inherit-product, vendor/vibeos/ui/fonts/fonts.mk)

# Phase 5: Essential tools and local media (VibeOSCamera is shared across all
# devices via apps/Camera on AndroidX CameraX; DocumentsUI stays installed
# headless under VibeOSDocumentsUIRes to preserve SAF pickers).
PRODUCT_PACKAGES += \
    VibeOSCamera \
    vibeos-camera-default-permissions.xml \
    VibeNotes \
    VibeCalculator \
    VibeClock \
    VibeCalendar \
    VibePhotos \
    VibeFiles \
    VibeOSDocumentsUIRes

# Phase 4: Communication and system-surface overlays (currently committed modules:
# VibeMessages, VibeOSOpenEuiccRes, VibeOSPermissionRes, VibeOSIntentResolverRes).
PRODUCT_PACKAGES += \
    VibeOSOpenEuiccRes \
    VibeOSPermissionRes \
    VibeOSPrivateSpaceRes \
    VibeOSIntentResolverRes \
    VibeOSSettingsIntelligenceRes \
    VibeMessages

# Phase 4 (P4.1): VibeSettings front-end and Paper RRO for headless AOSP Settings.
PRODUCT_PACKAGES += \
    VibeSettings \
    VibeOSSettingsRes

# Phase 4 (P4.7): VibePhone privileged dialer and InCallService (overrides Dialer)
# plus Telecom RRO pinning system InCallService and dialer activity classes.
PRODUCT_PACKAGES += \
    VibePhone \
    VibeOSTelecomRes

# Phase 4 (P4.4, P4.5): VibeSetup offline first-boot wizard (overrides Provision)
# and VibePeople privileged address book (overrides Contacts, ROLE_SYSTEM_CONTACTS).
PRODUCT_PACKAGES += \
    VibeSetup \
    VibePeople

# Phase 6 (P6.1, P6.2, P6.3, P6.5): VibeAppStore (F-Droid Index v2), VibeListen
# (overrides Music), VibeMail (IMAP/SMTP TLS), and VibeMaps (offline OSM).
# VibeOSBrowser (P6.4, DECISION-5 Option A) is built out-of-tree on dev1.
PRODUCT_PACKAGES += \
    VibeAppStore \
    VibeListen \
    VibeMail \
    VibeMaps
