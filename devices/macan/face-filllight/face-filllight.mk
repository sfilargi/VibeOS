#
# Copyright (C) 2026 The VibeOS Project
# SPDX-License-Identifier: Apache-2.0
#
# Face-unlock screen fill light (follow-up to face-rotate) for OnePlus 15R (macan).
# See face-filllight/README.

# Enable macan-only SystemUI lockscreen fill-light overlay and Settings toggle
# (oplus_customize_face_unlock_screen_fill_light, default 0). Inert elsewhere.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.vibeos.face.fill_light=true
