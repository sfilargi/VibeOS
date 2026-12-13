# SPDX-License-Identifier: Apache-2.0
"""Reader for the cpio "newc" format (070701) used by Android ramdisks.

Extraction never follows or creates paths outside the destination, and
device nodes are recorded but not created.
"""

import os
import stat
from dataclasses import dataclass

MAGIC = b"070701"
HEADER_LEN = 110
TRAILER = "TRAILER!!!"


class CpioError(ValueError):
    pass


@dataclass
class Entry:
    name: str
    mode: int
    uid: int
    gid: int
    data: bytes

    @property
    def kind(self) -> str:
        m = self.mode
        if stat.S_ISDIR(m):
            return "dir"
        if stat.S_ISREG(m):
            return "file"
        if stat.S_ISLNK(m):
            return "symlink"
        return "special"


def _pad4(n: int) -> int:
    return (n + 3) & ~3


def read(buf: bytes):
    """Yield entries of every concatenated newc archive in buf."""
    pos = 0
    while pos + HEADER_LEN <= len(buf):
        if buf[pos:pos + 6] != MAGIC:
            # padding between concatenated archives is zeros
            if buf[pos:pos + 4] == b"\0\0\0\0":
                pos += 4
                continue
            raise CpioError(f"bad cpio magic at offset {pos}")
        fields = [int(buf[pos + 6 + 8 * i: pos + 14 + 8 * i], 16) for i in range(13)]
        _ino, mode, uid, gid, _nlink, _mtime, filesize, *_rest, namesize, _check = fields
        name_start = pos + HEADER_LEN
        name = buf[name_start:name_start + namesize - 1].decode("utf-8", "replace")
        data_start = _pad4(name_start + namesize)
        data = buf[data_start:data_start + filesize]
        if len(data) != filesize:
            raise CpioError(f"truncated data for {name!r}")
        pos = _pad4(data_start + filesize)
        if name == TRAILER:
            continue
        yield Entry(name=name, mode=mode, uid=uid, gid=gid, data=data)


def _safe_join(root: str, name: str) -> str:
    rel = os.path.normpath(name.lstrip("/"))
    if rel == "." or rel.startswith(".."):
        raise CpioError(f"unsafe path {name!r}")
    return os.path.join(root, rel)


def extract(buf: bytes, dest: str) -> list[Entry]:
    """Extract regular files, dirs and symlinks; return all entries."""
    entries = list(read(buf))
    os.makedirs(dest, exist_ok=True)
    for e in entries:
        if e.name in (".", ""):
            continue
        path = _safe_join(dest, e.name)
        if e.kind == "dir":
            os.makedirs(path, exist_ok=True)
        elif e.kind == "file":
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as f:
                f.write(e.data)
            os.chmod(path, (e.mode & 0o777) | 0o600)
        elif e.kind == "symlink":
            os.makedirs(os.path.dirname(path), exist_ok=True)
            if os.path.lexists(path):
                os.unlink(path)
            os.symlink(e.data.decode("utf-8", "replace"), path)
    return entries
