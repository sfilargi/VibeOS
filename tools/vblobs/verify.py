# SPDX-License-Identifier: Apache-2.0
"""verify: generated tree vs inventory, and vendor-side linkage.

* every generated file under proprietary/ hashes to its inventory SHA-256
  (and matches a sha256= pin in blobs.txt, if present);
* every arm/arm64 ELF taken for the vendor side has each DT_NEEDED
  provided by another taken file or by LLNDK;
* the radio images match the unpacked RADIO/ images.
"""

import hashlib
import os

from . import inventory
from .config import Device
from .generate import parse_blobs
from .propose import llndk_libs, radio_image


def _hash(p: str) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        while b := f.read(1 << 20):
            h.update(b)
    return h.hexdigest()


def verify(dev: Device) -> bool:
    rows = {r.key: r for r in inventory.load(dev)}
    entries = parse_blobs(dev.blobs_file)
    out = dev.out_dir
    errors, warnings = [], []
    llndk = llndk_libs()
    if llndk is None:
        warnings.append("LLNDK list not found; linkage check treats LLNDK libs as unresolved")
        llndk = set()

    taken = [e for e in entries if e.key in rows]
    provided = set()
    for e in taken:
        r = rows[e.key]
        if r.elf.endswith(":lib"):
            provided.add(r.soname or os.path.basename(e.path))
            provided.add(os.path.basename(e.path))

    for e in taken:
        r = rows[e.key]
        if r.type != "f":
            continue
        p = os.path.join(out, "proprietary", e.partition, e.path)
        alts = [os.path.join(out, "kernel", e.partition.replace(":", "/"), e.path),
                os.path.join(out, "kernel", e.partition, e.path.removeprefix("lib/modules/")),
                os.path.join(out, "kernel", e.partition, os.path.basename(e.path))]
        found = next((a for a in [p] + alts if os.path.exists(a)), None)
        if found:
            digest = _hash(found)
        else:
            if "/oat/" not in f"/{e.path}" and e.partition not in ("my_product", "my_engineering"):
                errors.append(f"missing in generated tree: {e.key}")
            continue
        if digest != r.sha256:
            errors.append(f"hash mismatch: {e.key}")
        pin = e.flags.get("sha256")
        if pin and pin != digest:
            errors.append(f"sha256 pin mismatch: {e.key}")
        if r.elf.split(":")[0] in ("arm", "arm64"):
            for lib in filter(None, r.needed.split(",")):
                if lib not in provided and lib not in llndk:
                    errors.append(f"unresolved: {e.key} needs {lib}")

    for e in entries:
        if e.partition == "radio":
            got = os.path.join(out, "radio", e.path)
            want = radio_image(dev, e.path[:-4])
            if not os.path.exists(got) or _hash(got) != _hash(want):
                errors.append(f"radio image differs or missing: {e.path}")

    for w in warnings:
        print(f"warning: {w}")
    for err in errors[:200]:
        print(f"error: {err}")
    if len(errors) > 200:
        print(f"... {len(errors) - 200} more errors")
    print(f"{'FAIL' if errors else 'ok'}: {len(taken)} entries checked, {len(errors)} errors, {len(warnings)} warnings")
    return not errors
