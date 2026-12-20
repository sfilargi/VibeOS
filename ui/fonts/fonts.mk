#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# VibeOS v5 system font wiring (Inter 4.1 static TTFs + /product/etc/fonts_customization.xml;
# Verdana as a /system/fonts family, see Android.bp VibeOSVerdana).
# Staged by `vos fonts fetch` from vendor/vibeos/prebuilts/fonts.txt into vendor/vibeos-fonts/.
# Inherited by vendor/vibeos/ui/rams.mk.

PRODUCT_PACKAGES += \
    fonts_customization.xml \
    Inter-Thin.ttf \
    Inter-ThinItalic.ttf \
    Inter-ExtraLight.ttf \
    Inter-ExtraLightItalic.ttf \
    Inter-Light.ttf \
    Inter-LightItalic.ttf \
    Inter-Regular.ttf \
    Inter-Italic.ttf \
    Inter-Medium.ttf \
    Inter-MediumItalic.ttf \
    Inter-SemiBold.ttf \
    Inter-SemiBoldItalic.ttf \
    Inter-Bold.ttf \
    Inter-BoldItalic.ttf \
    Inter-ExtraBold.ttf \
    Inter-ExtraBoldItalic.ttf \
    Inter-Black.ttf \
    Inter-BlackItalic.ttf \
    verdana.ttf \
    verdanai.ttf \
    verdanab.ttf \
    verdanaz.ttf
