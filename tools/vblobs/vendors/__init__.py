# SPDX-License-Identifier: Apache-2.0
"""Dynamic vendor-plugin discovery for vblobs.

Device-vendor-specific extractors and custom dynamic-partition builders live
under ``tools/vblobs/vendors/<vendor>/`` and are selected by ``vblobs_vendor``
(or ``oem``) in ``devices/<codename>/device.json``. Core vblobs stays vendor-
agnostic and carries no references to any specific OEM.
"""

from __future__ import annotations

import importlib
import os
from types import ModuleType
from typing import Callable

from ..config import Device

_VENDORS_DIR = os.path.dirname(__file__)


def _vendor_names() -> list[str]:
    if not os.path.isdir(_VENDORS_DIR):
        return []
    out = []
    for entry in sorted(os.listdir(_VENDORS_DIR)):
        p = os.path.join(_VENDORS_DIR, entry)
        if os.path.isdir(p) and os.path.isfile(os.path.join(p, "__init__.py")):
            out.append(entry)
    return out


def load_vendor_module(vendor: str) -> ModuleType | None:
    if not vendor or vendor not in _vendor_names():
        return None
    return importlib.import_module(f"{__name__}.{vendor}")


def vendor_for_device(dev: Device) -> ModuleType | None:
    name = dev.raw.get("vblobs_vendor") or dev.oem
    return load_vendor_module(name)


def step_for_device(dev: Device, name: str) -> Callable | None:
    """Return the vendor-specific step ``name`` for ``dev``, or None."""
    mod = vendor_for_device(dev)
    if mod is None:
        return None
    return getattr(mod, "STEPS", {}).get(name)


def all_steps() -> dict[str, Callable]:
    steps: dict[str, Callable] = {}
    for name in _vendor_names():
        mod = load_vendor_module(name)
        if mod is not None:
            steps.update(getattr(mod, "STEPS", {}))
    return steps


def partition_builder(dev: Device, partition_name: str):
    mod = vendor_for_device(dev)
    if mod is None:
        return None
    return getattr(mod, "PARTITION_BUILDERS", {}).get(partition_name)
