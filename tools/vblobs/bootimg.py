# SPDX-License-Identifier: Apache-2.0
"""Parsers for Android boot.img / init_boot.img (header v3, v4) and
vendor_boot.img (header v3, v4), per system/tools/mkbootimg/include/bootimg.
"""

import struct
from dataclasses import dataclass, field

BOOT_MAGIC = b"ANDROID!"
VENDOR_BOOT_MAGIC = b"VNDRBOOT"
BOOT_PAGE = 4096  # fixed for boot header v3+

VENDOR_RAMDISK_TYPES = {0: "none", 1: "platform", 2: "recovery", 3: "dlkm"}


class BootImageError(ValueError):
    pass


def _pages(size: int, page: int) -> int:
    return (size + page - 1) // page


@dataclass
class BootImage:
    header_version: int
    os_version: int
    cmdline: str
    kernel: bytes
    ramdisk: bytes
    signature_size: int = 0


@dataclass
class VendorRamdisk:
    name: str
    type: str
    data: bytes
    board_id: list[int] = field(default_factory=list)


@dataclass
class VendorBootImage:
    header_version: int
    page_size: int
    name: str
    cmdline: str
    dtb: bytes
    ramdisks: list[VendorRamdisk]
    bootconfig: bytes = b""


def _cstr(b: bytes) -> str:
    return b.split(b"\0", 1)[0].decode("utf-8", "replace")


def parse_boot(data: bytes) -> BootImage:
    if data[:8] != BOOT_MAGIC:
        raise BootImageError("not a boot image (bad magic)")
    (header_version,) = struct.unpack_from("<I", data, 40)
    if header_version not in (3, 4):
        raise BootImageError(f"unsupported boot header version {header_version}")
    kernel_size, ramdisk_size, os_version, header_size = struct.unpack_from("<IIII", data, 8)
    cmdline = _cstr(data[44:44 + 1536])
    sig = struct.unpack_from("<I", data, 1580)[0] if header_version == 4 else 0
    off = _pages(header_size, BOOT_PAGE) * BOOT_PAGE
    kernel = data[off:off + kernel_size]
    off += _pages(kernel_size, BOOT_PAGE) * BOOT_PAGE
    ramdisk = data[off:off + ramdisk_size]
    if len(kernel) != kernel_size or len(ramdisk) != ramdisk_size:
        raise BootImageError("truncated boot image")
    return BootImage(header_version, os_version, cmdline, kernel, ramdisk, sig)


def parse_vendor_boot(data: bytes) -> VendorBootImage:
    if data[:8] != VENDOR_BOOT_MAGIC:
        raise BootImageError("not a vendor_boot image (bad magic)")
    header_version, page_size = struct.unpack_from("<II", data, 8)
    if header_version not in (3, 4):
        raise BootImageError(f"unsupported vendor_boot header version {header_version}")
    (vendor_ramdisk_size,) = struct.unpack_from("<I", data, 24)
    cmdline = _cstr(data[28:28 + 2048])
    name = _cstr(data[2080:2096])
    header_size, dtb_size = struct.unpack_from("<II", data, 2096)
    table_size = entry_num = entry_size = bootconfig_size = 0
    if header_version == 4:
        table_size, entry_num, entry_size, bootconfig_size = struct.unpack_from("<IIII", data, 2112)

    off = _pages(header_size, page_size) * page_size
    ramdisk_area = data[off:off + vendor_ramdisk_size]
    off += _pages(vendor_ramdisk_size, page_size) * page_size
    dtb = data[off:off + dtb_size]
    off += _pages(dtb_size, page_size) * page_size
    table = data[off:off + table_size]
    off += _pages(table_size, page_size) * page_size
    bootconfig = data[off:off + bootconfig_size]
    if len(ramdisk_area) != vendor_ramdisk_size or len(dtb) != dtb_size:
        raise BootImageError("truncated vendor_boot image")

    ramdisks = []
    if header_version == 3 or entry_num == 0:
        ramdisks.append(VendorRamdisk("", "platform", ramdisk_area))
    else:
        for i in range(entry_num):
            e = table[i * entry_size:(i + 1) * entry_size]
            size, offset, rtype = struct.unpack_from("<III", e, 0)
            rname = _cstr(e[12:44])
            board = list(struct.unpack_from("<16I", e, 44))
            chunk = ramdisk_area[offset:offset + size]
            if len(chunk) != size:
                raise BootImageError(f"vendor ramdisk {rname!r} out of bounds")
            ramdisks.append(VendorRamdisk(rname, VENDOR_RAMDISK_TYPES.get(rtype, str(rtype)), chunk, board))
    return VendorBootImage(header_version, page_size, name, cmdline, dtb, ramdisks, bootconfig)


# Ramdisk compression detection
LZ4_LEGACY = b"\x02\x21\x4c\x18"
LZ4_FRAME = b"\x04\x22\x4d\x18"
GZIP = b"\x1f\x8b"


def compression(buf: bytes) -> str:
    if buf[:4] in (LZ4_LEGACY, LZ4_FRAME):
        return "lz4"
    if buf[:2] == GZIP:
        return "gzip"
    if buf[:6] == b"070701":
        return "none"
    return "unknown"
