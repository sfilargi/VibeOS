# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Plus key (OnePlus action button) on OnePlus 15R (macan). See pluskey/README.
# Ships:
# - VibeOSMacanPlusKey (system_ext app: action runner, pocket guard, VibeOS v5 hint overlay,
#   and Settings entry)
# - VibeOSMacanPlusKeyFrameworkRes (product RRO enabling PhoneWindowManager's action-key
#   timing from frameworks/base patch 0054)
# - VibeOSMacanGpioKeys (/product/usr/keylayout/gpio-keys.kl mapping scan code 735 to
#   MACRO_1 while keeping volume-down 114 and volume-up 115 identical to Generic.kl)
# Does nothing until the user picks an action in Settings (default: nothing).

PRODUCT_PACKAGES += \
    VibeOSMacanPlusKey
