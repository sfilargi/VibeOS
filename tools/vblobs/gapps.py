# SPDX-License-Identifier: Apache-2.0
"""gapps: the Google apps every VibeOS phone ships (vendor/vibeos/gapps/gapps.txt).

LineageOS users add Google's apps with MindTheGapps, which copies them out of
Pixel factory images. We do the same from our verified Pixel stock dump: the
listing names files of SOURCE's stock images in ports.txt format (ports.py),
and this step reads them out with the ports machinery, checks every sha256
and stages them in vendor/vibeos-gapps/ (outside the repo: no binaries in
git) with an Android.bp and gapps.mk. config/common.mk includes gapps.mk.

Steps:
  gapps <device>                          stage (needs SOURCE's stock images)
  gapps-check <device> <target-files> [mode] [listing]
                                          the build has them byte-identical
"""

import os

from . import ports
from .config import SRC, Device, load_device

SOURCE = "grizzly"
LISTING = os.path.join(SRC, "vendor", "vibeos", "gapps", "gapps.txt")
OUT = os.path.join(SRC, "vendor", "vibeos-gapps")


def _entries(listing: str = "") -> list[dict]:
    with open(listing or LISTING) as f:
        return ports.parse(f.read())


def gapps(dev: Device) -> bool:
    src = load_device(SOURCE)
    return ports.stage(_entries(), src.path("unpacked", "IMAGES"), OUT,
                       f"{src.build} (vendor/vibeos/gapps/gapps.txt)", "gapps", False)


def gapps_check(dev: Device, tf: str, mode: str = "", listing: str = "") -> bool:
    return ports.check(_entries(listing), OUT, tf, mode, "gapps-check", "vos blobs gapps <device>")
