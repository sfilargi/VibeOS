# SPDX-License-Identifier: Apache-2.0
"""inventory: one deterministic row per file/dir/symlink of every expanded
partition and boot ramdisk. Metadata (owner, mode, SELinux label, caps)
comes from the filesystem image itself (EROFS or ext4); contents are hashed from the extracted
tree, and the two are cross-checked.
"""

import csv
import gzip
import hashlib
import io
import json
import os
import stat
from dataclasses import dataclass, asdict

from . import elf
from .config import Device
from .images import walk_metadata

COLUMNS = ["partition", "path", "type", "mode", "uid", "gid", "size", "sha256", "link",
           "selinux", "caps", "elf", "soname", "needed"]


@dataclass
class Row:
    partition: str
    path: str
    type: str  # f, d, l
    mode: str = ""
    uid: str = ""
    gid: str = ""
    size: str = ""
    sha256: str = ""
    link: str = ""
    selinux: str = ""
    caps: str = ""
    elf: str = ""
    soname: str = ""
    needed: str = ""

    @property
    def key(self) -> str:
        return f"{self.partition}/{self.path}"


def _hash(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while b := f.read(1 << 20):
            h.update(b)
    return h.hexdigest()


def _elf_fields(path: str, row: Row) -> None:
    if not elf.is_elf(path):
        return
    try:
        info = elf.parse_file(path)
    except (elf.ElfError, ValueError) as e:
        row.elf = f"bad:{e}"
        return
    kind = "exe" if info.is_executable else "lib" if info.is_shared_lib else f"t{info.type}"
    row.elf = f"{info.machine}:{kind}"
    row.soname = info.soname or ""
    row.needed = ",".join(info.needed)


def _fs_rows(dev: Device, part: str) -> list[Row]:
    root = dev.path("fs", part)
    rows = []
    seen = set()
    for m in walk_metadata(dev, part):
        t = "d" if stat.S_ISDIR(m.mode) else "l" if stat.S_ISLNK(m.mode) else "f" if stat.S_ISREG(m.mode) else "s"
        r = Row(part, m.path, t, mode=f"{stat.S_IMODE(m.mode):04o}", uid=str(m.uid), gid=str(m.gid),
                selinux=m.selinux or "", caps=f"{m.capabilities:#x}" if m.capabilities else "")
        local = os.path.join(root, m.path)
        if t == "f":
            if not os.path.isfile(local) or os.path.getsize(local) != m.size:
                raise SystemExit(f"vblobs: {part}/{m.path}: extracted file missing or size differs")
            r.size = str(m.size)
            r.sha256 = _hash(local)
            _elf_fields(local, r)
        elif t == "l":
            r.link = m.link or ""
        rows.append(r)
        seen.add(m.path)
    # cross-check: nothing extracted that the metadata walk didn't see
    for dirpath, dirs, files in os.walk(root):
        for n in dirs + files:
            rel = os.path.relpath(os.path.join(dirpath, n), root)
            if rel not in seen:
                raise SystemExit(f"vblobs: {part}/{rel}: extracted but not in EROFS metadata")
    return rows


def _boot_rows(dev: Device) -> list[Row]:
    rows = []
    for name in dev.boot_images:
        base = dev.path("boot", name)
        with open(os.path.join(base, "header.json")) as f:
            header = json.load(f)
        subs = [d["dir"] for d in header.get("ramdisks", [])] or (["ramdisk"] if os.path.isdir(os.path.join(base, "ramdisk")) else [])
        files = [("kernel", os.path.join(base, "kernel")), ("dtb", os.path.join(base, "dtb"))]
        for label, p in files:
            if os.path.isfile(p):
                rows.append(Row(name, label, "f", size=str(os.path.getsize(p)), sha256=_hash(p)))
        for sub in subs:
            root = os.path.join(base, sub)
            for dirpath, dirs, fnames in os.walk(root):
                dirs.sort()
                for n in sorted(fnames):
                    p = os.path.join(dirpath, n)
                    rel = os.path.relpath(p, root)
                    if os.path.islink(p):
                        rows.append(Row(f"{name}:{sub}", rel, "l", link=os.readlink(p)))
                        continue
                    r = Row(f"{name}:{sub}", rel, "f", size=str(os.path.getsize(p)), sha256=_hash(p))
                    _elf_fields(p, r)
                    rows.append(r)
    for name in dev.kernel_images:
        p = dev.path("boot", f"{name}.img")
        rows.append(Row(name, f"{name}.img", "f", size=str(os.path.getsize(p)), sha256=_hash(p)))
    return rows


def build(dev: Device) -> list[Row]:
    rows = []
    for part in dev.vendor_partitions + dev.system_partitions:
        part_rows = _fs_rows(dev, part)
        print(f"  {part}: {len(part_rows)} entries")
        rows += part_rows
    rows += _boot_rows(dev)
    rows.sort(key=lambda r: (r.partition, r.path))
    return rows


def write(dev: Device, rows: list[Row]) -> None:
    os.makedirs(os.path.dirname(dev.inventory_file), exist_ok=True)
    buf = io.StringIO()
    w = csv.writer(buf, delimiter="\t", lineterminator="\n")
    w.writerow(COLUMNS)
    for r in rows:
        w.writerow([asdict(r)[c] for c in COLUMNS])
    with open(dev.inventory_file, "wb") as raw:
        with gzip.GzipFile(filename="", mode="wb", fileobj=raw, mtime=0) as gz:
            gz.write(buf.getvalue().encode("utf-8"))
    print(f"ok: {len(rows)} rows -> {dev.inventory_file}")


def load(dev: Device) -> list[Row]:
    with gzip.open(dev.inventory_file, "rt", encoding="utf-8") as f:
        r = csv.DictReader(f, delimiter="\t")
        return [Row(**row) for row in r]


def run(dev: Device) -> None:
    write(dev, build(dev))
