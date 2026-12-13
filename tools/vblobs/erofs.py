# SPDX-License-Identifier: Apache-2.0
"""Read-only EROFS *metadata* reader (layout per linux/fs/erofs/erofs_fs.h).

Walks the directory tree and returns, per path: mode, uid, gid, size,
symlink target, SELinux label and file capabilities. File contents are
not decompressed here (fsck.erofs --extract does that); only directories
and symlinks are read, and those must use an uncompressed layout.
"""

import stat
import struct
from dataclasses import dataclass, field

SB_OFFSET = 1024
MAGIC = 0xE0F5E1E2

LAYOUT_FLAT_PLAIN, LAYOUT_COMPRESSED_FULL, LAYOUT_FLAT_INLINE = 0, 1, 2
LAYOUT_COMPRESSED_COMPACT, LAYOUT_CHUNK_BASED = 3, 4

XATTR_PREFIXES = {1: "user.", 2: "system.posix_acl_access", 3: "system.posix_acl_default",
                  4: "trusted.", 6: "security."}


class ErofsError(ValueError):
    pass


@dataclass
class Inode:
    nid: int
    mode: int
    uid: int
    gid: int
    size: int
    layout: int
    raw_blkaddr: int
    meta_end: int  # offset just past inode + inline xattrs
    xattrs: dict = field(default_factory=dict)


@dataclass
class Meta:
    path: str
    mode: int
    uid: int
    gid: int
    size: int
    link: str | None
    selinux: str | None
    capabilities: int | None  # permitted capability bitmask


def is_erofs(head: bytes) -> bool:
    return len(head) >= SB_OFFSET + 4 and struct.unpack_from("<I", head, SB_OFFSET)[0] == MAGIC


class Erofs:
    def __init__(self, f):
        self.f = f
        sb = self._read(SB_OFFSET, 128)
        magic, _csum, _compat, blkszbits, _ext, root_nid = struct.unpack_from("<IIIBBH", sb, 0)
        if magic != MAGIC:
            raise ErofsError("not an EROFS image")
        self.blksz = 1 << blkszbits
        self.meta_blkaddr, self.xattr_blkaddr = struct.unpack_from("<II", sb, 40)
        self.root_nid = root_nid

    def _read(self, off: int, n: int) -> bytes:
        self.f.seek(off)
        b = self.f.read(n)
        if len(b) != n:
            raise ErofsError(f"short read at {off}")
        return b

    def _xattr_entry(self, off: int):
        name_len, index, value_size = struct.unpack("<BBH", self._read(off, 4))
        name = self._read(off + 4, name_len).decode("utf-8", "replace")
        value = self._read(off + 4 + name_len, value_size)
        prefix = XATTR_PREFIXES.get(index & 0x7F, f"idx{index}.")
        end = off + 4 + name_len + value_size
        return prefix + name, value, (end + 3) & ~3

    def inode(self, nid: int) -> Inode:
        off = self.meta_blkaddr * self.blksz + nid * 32
        fmt, xcount = struct.unpack("<HH", self._read(off, 4))
        extended = fmt & 1
        layout = (fmt >> 1) & 0x7
        if extended:
            b = self._read(off, 64)
            mode = struct.unpack_from("<H", b, 4)[0]
            size = struct.unpack_from("<Q", b, 8)[0]
            raw = struct.unpack_from("<I", b, 16)[0]
            uid, gid = struct.unpack_from("<II", b, 24)
            isize = 64
        else:
            b = self._read(off, 32)
            mode = struct.unpack_from("<H", b, 4)[0]
            size = struct.unpack_from("<I", b, 8)[0]
            raw = struct.unpack_from("<I", b, 16)[0]
            uid, gid = struct.unpack_from("<HH", b, 24)
            isize = 32
        xattrs = {}
        xsize = 0
        if xcount:
            xsize = 12 + (xcount - 1) * 4
            xoff = off + isize
            shared_count = self._read(xoff + 4, 1)[0]
            for i in range(shared_count):
                (sid,) = struct.unpack("<I", self._read(xoff + 12 + 4 * i, 4))
                n, v, _ = self._xattr_entry(self.xattr_blkaddr * self.blksz + sid * 4)
                xattrs[n] = v
            p = xoff + 12 + 4 * shared_count
            while p < xoff + xsize:
                n, v, p = self._xattr_entry(p)
                xattrs[n] = v
        return Inode(nid, mode, uid, gid, size, layout, raw, off + isize + xsize, xattrs)

    def data(self, ino: Inode) -> bytes:
        """Contents of an uncompressed inode (directories, symlinks)."""
        if ino.layout == LAYOUT_FLAT_PLAIN:
            return self._read(ino.raw_blkaddr * self.blksz, ino.size) if ino.size else b""
        if ino.layout == LAYOUT_FLAT_INLINE:
            full = (ino.size // self.blksz) * self.blksz
            head = self._read(ino.raw_blkaddr * self.blksz, full) if full else b""
            return head + self._read(ino.meta_end, ino.size - full)
        raise ErofsError(f"nid {ino.nid}: layout {ino.layout} not supported for metadata reads")

    def readdir(self, ino: Inode):
        buf = self.data(ino)
        for blk in range(0, len(buf), self.blksz):
            block = buf[blk:blk + self.blksz]
            if len(block) < 12:
                break
            first_nameoff = struct.unpack_from("<H", block, 8)[0]
            count = first_nameoff // 12
            for i in range(count):
                nid, nameoff, ftype = struct.unpack_from("<QHB", block, i * 12)
                end = struct.unpack_from("<H", block, (i + 1) * 12 + 8)[0] if i + 1 < count else len(block)
                name = block[nameoff:end].split(b"\0", 1)[0].decode("utf-8", "replace")
                yield name, nid, ftype

    def walk(self):
        """Yield Meta for every entry below the root (paths without leading /)."""
        stack = [("", self.root_nid)]
        while stack:
            prefix, nid = stack.pop()
            for name, child, _ in sorted(self.readdir(self.inode(nid))):
                if name in (".", ".."):
                    continue
                path = f"{prefix}{name}"
                ino = self.inode(child)
                link = self.data(ino).decode("utf-8", "replace") if stat.S_ISLNK(ino.mode) else None
                yield Meta(path, ino.mode, ino.uid, ino.gid, ino.size, link,
                           _selinux(ino.xattrs), _caps(ino.xattrs))
                if stat.S_ISDIR(ino.mode):
                    stack.append((path + "/", child))


def _selinux(x: dict) -> str | None:
    v = x.get("security.selinux")
    return v.rstrip(b"\0").decode("utf-8", "replace") if v else None


def _caps(x: dict) -> int | None:
    v = x.get("security.capability")
    if not v or len(v) < 12:
        return None
    _magic, lo = struct.unpack_from("<II", v, 0)
    hi = struct.unpack_from("<I", v, 12)[0] if len(v) >= 16 else 0
    return lo | (hi << 32)


def walk_image(path: str):
    with open(path, "rb") as f:
        yield from Erofs(f).walk()
