# SPDX-License-Identifier: Apache-2.0
"""Read-only ext4 reader: walk metadata and extract contents.

Supports what Android images use: extent-mapped files and directories
(linear and htree; htree index blocks are skipped as empty dirents),
fast and slow symlinks, in-inode and block xattrs, 32/64-bit group
descriptors. Anything else (block-mapped files, inline data) is rejected
with an error rather than guessed at.
"""

import os
import stat
import struct

from .erofs import Meta, _caps, _selinux  # same Meta shape for both filesystems

SB_OFFSET = 1024
MAGIC = 0xEF53
ROOT_INO = 2
EXTENTS_FL = 0x80000
INLINE_DATA_FL = 0x10000000
EXTENT_MAGIC = 0xF30A
XATTR_MAGIC = 0xEA020000
INCOMPAT_64BIT = 0x80
XATTR_PREFIXES = {1: "user.", 2: "system.posix_acl_access", 3: "system.posix_acl_default",
                  4: "trusted.", 6: "security.", 7: "system.", 8: "system.richacl"}


class Ext4Error(ValueError):
    pass


def is_ext4(head: bytes) -> bool:
    return len(head) >= SB_OFFSET + 58 and struct.unpack_from("<H", head, SB_OFFSET + 56)[0] == MAGIC


class Ext4:
    def __init__(self, f):
        self.f = f
        sb = self._read(SB_OFFSET, 1024)
        if struct.unpack_from("<H", sb, 56)[0] != MAGIC:
            raise Ext4Error("not an ext4 image")
        self.bs = 1024 << struct.unpack_from("<I", sb, 24)[0]
        self.first_data_block = struct.unpack_from("<I", sb, 20)[0]
        self.inodes_per_group = struct.unpack_from("<I", sb, 40)[0]
        rev = struct.unpack_from("<I", sb, 76)[0]
        self.inode_size = struct.unpack_from("<H", sb, 88)[0] if rev >= 1 else 128
        incompat = struct.unpack_from("<I", sb, 96)[0]
        self.desc_size = struct.unpack_from("<H", sb, 254)[0] if incompat & INCOMPAT_64BIT else 32
        self.desc_size = self.desc_size or 32
        self.gdt_offset = (self.first_data_block + 1) * self.bs

    def _read(self, off: int, n: int) -> bytes:
        self.f.seek(off)
        b = self.f.read(n)
        if len(b) != n:
            raise Ext4Error(f"short read at {off}")
        return b

    def _inode_table(self, group: int) -> int:
        d = self._read(self.gdt_offset + group * self.desc_size, self.desc_size)
        lo = struct.unpack_from("<I", d, 8)[0]
        hi = struct.unpack_from("<I", d, 0x28)[0] if self.desc_size >= 64 else 0
        return lo | (hi << 32)

    def inode(self, ino: int) -> bytes:
        group, index = divmod(ino - 1, self.inodes_per_group)
        return self._read(self._inode_table(group) * self.bs + index * self.inode_size, self.inode_size)

    @staticmethod
    def _fields(raw: bytes):
        mode, uid_lo, size_lo = struct.unpack_from("<HHI", raw, 0)
        gid_lo = struct.unpack_from("<H", raw, 24)[0]
        flags = struct.unpack_from("<I", raw, 32)[0]
        acl_lo = struct.unpack_from("<I", raw, 104)[0]
        size_hi = struct.unpack_from("<I", raw, 108)[0]
        acl_hi, uid_hi, gid_hi = struct.unpack_from("<HHH", raw, 118)
        return (mode, uid_lo | (uid_hi << 16), gid_lo | (gid_hi << 16),
                size_lo | (size_hi << 32), flags, acl_lo | (acl_hi << 32))

    # --- extents ---------------------------------------------------------
    def _extents(self, node: bytes):
        magic, entries, _max, depth = struct.unpack_from("<HHHH", node, 0)
        if magic != EXTENT_MAGIC:
            raise Ext4Error("bad extent header")
        for i in range(entries):
            e = node[12 + 12 * i: 24 + 12 * i]
            if depth == 0:
                lblk, length, start_hi, start_lo = struct.unpack("<IHHI", e)
                uninit = length > 32768
                yield lblk, (length - 32768) if uninit else length, start_lo | (start_hi << 32), uninit
            else:
                _lblk, leaf_lo, leaf_hi = struct.unpack_from("<IIH", e, 0)
                yield from self._extents(self._read((leaf_lo | (leaf_hi << 32)) * self.bs, self.bs))

    def _chunks(self, raw: bytes, size: int):
        """Yield (file_offset, bytes) for the stored data of an inode."""
        flags = self._fields(raw)[4]
        if flags & INLINE_DATA_FL:
            raise Ext4Error("inline data is not supported")
        if not flags & EXTENTS_FL:
            raise Ext4Error("block-mapped (non-extent) files are not supported")
        for lblk, length, pblk, uninit in self._extents(raw[40:100]):
            off = lblk * self.bs
            if off >= size:
                continue
            n = min(length * self.bs, size - off)
            yield off, (b"\0" * n if uninit else self._read(pblk * self.bs, n))

    def data(self, raw: bytes) -> bytes:
        size = self._fields(raw)[3]
        buf = bytearray(size)
        for off, chunk in self._chunks(raw, size):
            buf[off:off + len(chunk)] = chunk
        return bytes(buf)

    # --- xattrs ----------------------------------------------------------
    def _xattr_entries(self, buf: bytes, start: int, value_base: int) -> dict:
        out = {}
        p = start
        while p + 16 <= len(buf):
            name_len, index, value_offs, value_inum, value_size = struct.unpack_from("<BBHII", buf, p)
            if name_len == 0 and index == 0 and value_offs == 0 and value_inum == 0:
                break
            name = buf[p + 16:p + 16 + name_len].decode("utf-8", "replace")
            if value_inum:
                value = self.data(self.inode(value_inum))[:value_size]
            else:
                value = buf[value_base + value_offs:value_base + value_offs + value_size]
            out[XATTR_PREFIXES.get(index, f"idx{index}.") + name] = value
            p += (16 + name_len + 3) & ~3
        return out

    def xattrs(self, raw: bytes) -> dict:
        x = {}
        if self.inode_size > 128:
            extra = struct.unpack_from("<H", raw, 128)[0]
            ibody = 128 + extra
            if ibody + 4 <= len(raw) and struct.unpack_from("<I", raw, ibody)[0] == XATTR_MAGIC:
                x.update(self._xattr_entries(raw, ibody + 4, ibody + 4))
        acl = self._fields(raw)[5]
        if acl:
            blk = self._read(acl * self.bs, self.bs)
            if struct.unpack_from("<I", blk, 0)[0] == XATTR_MAGIC:
                x.update(self._xattr_entries(blk, 32, 0))
        return x

    # --- directories and walk -------------------------------------------
    def readdir(self, raw: bytes):
        buf = self.data(raw)
        for blk in range(0, len(buf), self.bs):
            p = blk
            end = min(blk + self.bs, len(buf))
            while p + 8 <= end:
                ino, rec_len, name_len, _ftype = struct.unpack_from("<IHBB", buf, p)
                if rec_len < 8:
                    raise Ext4Error("corrupt directory entry")
                if ino:
                    yield buf[p + 8:p + 8 + name_len].decode("utf-8", "replace"), ino
                p += rec_len

    def symlink_target(self, raw: bytes) -> str:
        size, flags = self._fields(raw)[3], self._fields(raw)[4]
        if size < 60 and not flags & (EXTENTS_FL | INLINE_DATA_FL):
            return raw[40:40 + size].decode("utf-8", "replace")
        return self.data(raw).decode("utf-8", "replace")

    def walk(self):
        stack = [("", ROOT_INO)]
        while stack:
            prefix, ino = stack.pop()
            for name, child in sorted(self.readdir(self.inode(ino))):
                if name in (".", "..", "lost+found") and (name != "lost+found" or prefix == ""):
                    continue
                raw = self.inode(child)
                mode, uid, gid, size, _flags, _acl = self._fields(raw)
                x = self.xattrs(raw)
                path = prefix + name
                link = self.symlink_target(raw) if stat.S_ISLNK(mode) else None
                yield Meta(path, mode, uid, gid, size, link, _selinux(x), _caps(x)), child, raw
                if stat.S_ISDIR(mode):
                    stack.append((path + "/", child))

    def extract(self, dest: str) -> int:
        count = 0
        for m, _ino, raw in self.walk():
            out = os.path.join(dest, m.path)
            if stat.S_ISDIR(m.mode):
                os.makedirs(out, exist_ok=True)
            elif stat.S_ISLNK(m.mode):
                os.makedirs(os.path.dirname(out), exist_ok=True)
                os.symlink(m.link, out)
            elif stat.S_ISREG(m.mode):
                os.makedirs(os.path.dirname(out), exist_ok=True)
                with open(out, "wb") as f:
                    f.truncate(m.size)
                    for off, chunk in self._chunks(raw, m.size):
                        f.seek(off)
                        f.write(chunk)
                os.chmod(out, (stat.S_IMODE(m.mode) & 0o755) | 0o644)
            count += 1
        return count


def walk_image(path: str):
    with open(path, "rb") as f:
        for m, _ino, _raw in Ext4(f).walk():
            yield m


def extract_image(path: str, dest: str) -> int:
    with open(path, "rb") as f:
        return Ext4(f).extract(dest)
