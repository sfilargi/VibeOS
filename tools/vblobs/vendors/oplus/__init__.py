# SPDX-License-Identifier: Apache-2.0
"""OnePlus / Oplus vendor-specific vblobs extractors and partition builders."""

from . import (
    carrierconfig,
    chargerconfig,
    displayconfig,
    myproduct,
    oemprops,
    rfconfig,
    touchconfig,
)

STEPS = {
    "carrierconfig": carrierconfig.carrierconfig,
    "chargerconfig": chargerconfig.chargerconfig,
    "displayconfig": displayconfig.displayconfig,
    "oemprops": oemprops.oemprops,
    "rfconfig": rfconfig.rfconfig,
    "touchconfig": touchconfig.touchconfig,
}

PARTITION_BUILDERS = {
    myproduct.NAME: myproduct,
}
