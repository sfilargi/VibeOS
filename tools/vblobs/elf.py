# SPDX-License-Identifier: Apache-2.0
"""Minimal ELF reader: class, machine, type, SONAME and DT_NEEDED.

Only the program headers and the dynamic section are read; nothing is
executed or loaded. Works on 32/64-bit, little/big endian files.
"""

import struct
from dataclasses import dataclass, field

ELF_MAGIC = b"\x7fELF"

MACHINES = {
    3: "x86",
    40: "arm",
    62: "x86_64",
    164: "hexagon",
    183: "arm64",
    243: "riscv",
}

ET_EXEC, ET_DYN, ET_REL = 2, 3, 1
PT_LOAD, PT_DYNAMIC, PT_INTERP = 1, 2, 3
DT_NULL, DT_NEEDED, DT_STRTAB, DT_STRSZ, DT_SONAME = 0, 1, 5, 10, 14


class ElfError(ValueError):
    pass


@dataclass
class ElfInfo:
    bits: int
    machine: str
    type: int
    interp: str | None = None
    soname: str | None = None
    needed: list[str] = field(default_factory=list)

    @property
    def is_executable(self) -> bool:
        return self.type == ET_EXEC or (self.type == ET_DYN and self.interp is not None)

    @property
    def is_shared_lib(self) -> bool:
        return self.type == ET_DYN and self.interp is None


def is_elf(path: str) -> bool:
    try:
        with open(path, "rb") as f:
            return f.read(4) == ELF_MAGIC
    except OSError:
        return False


def parse(data: bytes) -> ElfInfo:
    if len(data) < 52 or data[:4] != ELF_MAGIC:
        raise ElfError("not an ELF file")
    ei_class, ei_data = data[4], data[5]
    if ei_class not in (1, 2) or ei_data not in (1, 2):
        raise ElfError("bad ELF class/encoding")
    e = "<" if ei_data == 1 else ">"
    bits = 32 if ei_class == 1 else 64
    if bits == 64:
        e_type, e_machine = struct.unpack_from(e + "HH", data, 16)
        (e_phoff,) = struct.unpack_from(e + "Q", data, 32)
        e_phentsize, e_phnum = struct.unpack_from(e + "HH", data, 54)
        ph_fmt, dyn_fmt = e + "IIQQQQQQ", e + "qQ"
    else:
        e_type, e_machine = struct.unpack_from(e + "HH", data, 16)
        (e_phoff,) = struct.unpack_from(e + "I", data, 28)
        e_phentsize, e_phnum = struct.unpack_from(e + "HH", data, 42)
        ph_fmt, dyn_fmt = e + "IIIIIIII", e + "iI"

    info = ElfInfo(bits=bits, machine=MACHINES.get(e_machine, f"em{e_machine}"), type=e_type)

    loads = []  # (vaddr, offset, filesz)
    dynamic = None
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        if off + struct.calcsize(ph_fmt) > len(data):
            raise ElfError("truncated program header table")
        f = struct.unpack_from(ph_fmt, data, off)
        if bits == 64:
            p_type, _flags, p_offset, p_vaddr, _paddr, p_filesz = f[:6]
        else:
            p_type, p_offset, p_vaddr, _paddr, p_filesz = f[:5]
        if p_type == PT_LOAD:
            loads.append((p_vaddr, p_offset, p_filesz))
        elif p_type == PT_DYNAMIC:
            dynamic = (p_offset, p_filesz)
        elif p_type == PT_INTERP:
            info.interp = data[p_offset:p_offset + p_filesz].split(b"\0", 1)[0].decode("utf-8", "replace")

    if dynamic is None:
        return info

    def vaddr_to_offset(vaddr: int) -> int:
        for v, o, sz in loads:
            if v <= vaddr < v + sz:
                return vaddr - v + o
        raise ElfError(f"address {vaddr:#x} not in any PT_LOAD segment")

    entsize = struct.calcsize(dyn_fmt)
    strtab = None
    needed_offs, soname_off = [], None
    d_off, d_size = dynamic
    for off in range(d_off, min(d_off + d_size, len(data) - entsize + 1), entsize):
        tag, val = struct.unpack_from(dyn_fmt, data, off)
        if tag == DT_NULL:
            break
        if tag == DT_NEEDED:
            needed_offs.append(val)
        elif tag == DT_SONAME:
            soname_off = val
        elif tag == DT_STRTAB:
            strtab = val
    if strtab is None:
        return info
    base = vaddr_to_offset(strtab)

    def string_at(o: int) -> str:
        start = base + o
        end = data.index(b"\0", start)
        return data[start:end].decode("utf-8", "replace")

    info.needed = [string_at(o) for o in needed_offs]
    if soname_off is not None:
        info.soname = string_at(soname_off)
    return info


def parse_file(path: str) -> ElfInfo:
    with open(path, "rb") as f:
        return parse(f.read())
