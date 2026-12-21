# SPDX-License-Identifier: Apache-2.0
"""Paths and per-device configuration."""

import json
import os
from dataclasses import dataclass

# Inside the build container the tree is /src and the stock cache /stock.
SRC = os.environ.get("VBLOBS_SRC", "/src")
STOCK_ROOT = os.environ.get("VBLOBS_STOCK", "/stock")
HOST_TOOLS = os.environ.get("VBLOBS_HOST_TOOLS", os.path.join(SRC, "out/host/linux-x86/bin"))
VIBEOS = os.path.join(SRC, "vendor/vibeos")


@dataclass
class Device:
    raw: dict
    dir: str  # vendor/vibeos/devices/<codename>

    @property
    def codename(self) -> str:
        return self.raw["codename"]

    @property
    def oem(self) -> str:
        return self.raw["oem"]

    @property
    def build(self) -> str:
        return self.raw["stock"]["build"]

    @property
    def work(self) -> str:
        """Per-build working dir in the stock cache."""
        return os.path.join(STOCK_ROOT, self.raw["stock"].get("dir") or self.build)

    def path(self, *parts: str) -> str:
        return os.path.join(self.work, *parts)

    @property
    def out_dir(self) -> str:
        """Generated, local-only blob tree."""
        return os.path.join(SRC, "vendor", self.oem, self.codename)

    @property
    def stock_json(self) -> str:
        return os.path.join(self.dir, "stock.json")

    @property
    def inventory_file(self) -> str:
        return os.path.join(self.dir, "inventory", f"{self.build}.tsv.gz")

    @property
    def blobs_file(self) -> str:
        return os.path.join(self.dir, "blobs.txt")

    @property
    def report_file(self) -> str:
        return os.path.join(self.dir, "propose-report.txt")

    def __getattr__(self, key):
        try:
            return self.raw[key]
        except KeyError:
            raise AttributeError(key) from None


def load_device(codename: str) -> Device:
    d = os.path.join(VIBEOS, "devices", codename)
    with open(os.path.join(d, "device.json")) as f:
        return Device(json.load(f), d)


def tool(name: str) -> str:
    p = os.path.join(HOST_TOOLS, name)
    if not os.access(p, os.X_OK):
        raise SystemExit(f"vblobs: host tool {name} not built (./vos build {name})")
    return p
