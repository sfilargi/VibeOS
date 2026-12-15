#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# 5G/NR (W1.13) and Dual-SIM (W1.14) controller and Settings UI for OnePlus 15R (macan).
# See nr-dualsim/README.

PRODUCT_PACKAGES += VibeOSMacanNrDualSim

# Enable the macan-gated NR icon override bridge in DisplayInfoController.
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.vibeos.telephony.oplus_nr_icon=true
