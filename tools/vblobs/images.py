# SPDX-License-Identifier: Apache-2.0
"""expand: turn the unpacked images into file trees.

    fs/<partition>/...          EROFS contents (fsck.erofs --extract)
    raw/<partition>.img         de-sparsed image (only when the input was sparse)
    boot/<image>/kernel, dtb, ramdisk*/..., header.json
"""

import gzip
import json
import os
import shutil
import struct
import subprocess

from . import bootimg, cpio, erofs, ext4
from .config import Device, tool

SPARSE_MAGIC = 0xED26FF3A


def image_kind(path: str) -> str:
    with open(path, "rb") as f:
        head = f.read(4096)
    if len(head) >= 4 and struct.unpack_from("<I", head, 0)[0] == SPARSE_MAGIC:
        return "sparse"
    if erofs.is_erofs(head):
        return "erofs"
    if ext4.is_ext4(head):
        return "ext4"
    if head[:8] == bootimg.BOOT_MAGIC:
        return "boot"
    if head[:8] == bootimg.VENDOR_BOOT_MAGIC:
        return "vendor_boot"
    return "unknown"


def _fresh_dir(path: str) -> None:
    if os.path.isdir(path):
        shutil.rmtree(path)
    os.makedirs(path)


def raw_image(dev: Device, part: str) -> str:
    """Path to a raw (non-sparse) image of a partition."""
    src = dev.path("unpacked", "IMAGES", f"{part}.img")
    if not os.path.exists(src):
        raise FileNotFoundError(src)
    if image_kind(src) != "sparse":
        return src
    out = dev.path("raw", f"{part}.img")
    if not os.path.exists(out) or os.path.getmtime(out) < os.path.getmtime(src):
        os.makedirs(os.path.dirname(out), exist_ok=True)
        subprocess.run([tool("simg2img"), src, out + ".tmp"], check=True)
        os.replace(out + ".tmp", out)
    return out


def expand_fs(dev: Device, part: str) -> None:
    img = raw_image(dev, part)
    kind = image_kind(img)
    dest = dev.path("fs", part)
    _fresh_dir(dest)
    if kind == "erofs":
        subprocess.run([tool("fsck.erofs"), f"--extract={dest}", "--overwrite", "--no-preserve", img],
                       check=True, stdout=subprocess.DEVNULL)
    elif kind == "ext4":
        ext4.extract_image(img, dest)
    else:
        raise SystemExit(f"vblobs: {part}: {kind} filesystems are not supported")
    print(f"  {part}: {kind} extracted to {dest}")


def walk_metadata(dev: Device, part: str):
    img = raw_image(dev, part)
    kind = image_kind(img)
    if kind == "erofs":
        return erofs.walk_image(img)
    if kind == "ext4":
        return ext4.walk_image(img)
    raise SystemExit(f"vblobs: {part}: {kind} filesystems are not supported")


def _decompress(buf: bytes) -> bytes:
    kind = bootimg.compression(buf)
    if kind == "none":
        return buf
    if kind == "gzip":
        return gzip.decompress(buf)
    if kind == "lz4":
        r = subprocess.run([tool("lz4"), "-d", "-c"], input=buf, capture_output=True, check=True)
        return r.stdout
    raise SystemExit("vblobs: unknown ramdisk compression")


def _write(path: str, data: bytes) -> None:
    with open(path, "wb") as f:
        f.write(data)


def expand_boot(dev: Device, name: str) -> None:
    src = dev.path("unpacked", "IMAGES", f"{name}.img")
    dest = dev.path("boot", name)
    _fresh_dir(dest)
    with open(src, "rb") as f:
        data = f.read()
    kind = image_kind(src)
    header = {"image": name, "kind": kind}
    if kind == "boot":
        b = bootimg.parse_boot(data)
        header.update(header_version=b.header_version, os_version=b.os_version, cmdline=b.cmdline)
        if b.kernel:
            _write(os.path.join(dest, "kernel"), b.kernel)
        if b.ramdisk:
            entries = cpio.extract(_decompress(b.ramdisk), os.path.join(dest, "ramdisk"))
            header["ramdisk_entries"] = len(entries)
    elif kind == "vendor_boot":
        v = bootimg.parse_vendor_boot(data)
        header.update(header_version=v.header_version, page_size=v.page_size, name=v.name,
                      cmdline=v.cmdline, ramdisks=[])
        if v.dtb:
            _write(os.path.join(dest, "dtb"), v.dtb)
        if v.bootconfig:
            _write(os.path.join(dest, "bootconfig"), v.bootconfig)
        for i, rd in enumerate(v.ramdisks):
            sub = f"ramdisk{i}" + (f"-{rd.name}" if rd.name else "")
            entries = cpio.extract(_decompress(rd.data), os.path.join(dest, sub))
            header["ramdisks"].append({"dir": sub, "name": rd.name, "type": rd.type,
                                       "entries": len(entries)})
    else:
        raise SystemExit(f"vblobs: {name}.img is {kind}, expected a boot image")
    with open(os.path.join(dest, "header.json"), "w") as f:
        json.dump(header, f, indent=2, sort_keys=True)
    print(f"  {name}: {kind} v{header['header_version']} -> {dest}")


def expand(dev: Device) -> None:
    for part in dev.vendor_partitions + dev.system_partitions:
        expand_fs(dev, part)
    for name in dev.boot_images:
        expand_boot(dev, name)
    for name in dev.kernel_images:
        out = dev.path("boot", f"{name}.img")
        os.makedirs(os.path.dirname(out), exist_ok=True)
        shutil.copyfile(dev.path("unpacked", "IMAGES", f"{name}.img"), out)
