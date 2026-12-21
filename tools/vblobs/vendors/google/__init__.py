# SPDX-License-Identifier: Apache-2.0
"""Google Pixel vendor-specific vblobs extractors."""

from . import carrierconfig

STEPS = {
    "carrierconfig": carrierconfig.carrierconfig,
}
