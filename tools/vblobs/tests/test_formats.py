# SPDX-License-Identifier: Apache-2.0
"""Unit tests for vblobs parsers, using small synthetic fixtures."""

import gzip
import os
import shutil
import stat
import struct
import subprocess
import tempfile
import unittest

from vblobs import bootimg, cpio, elf, erofs, images
from vblobs.config import HOST_TOOLS, SRC


def make_elf64(needed: list[str], soname: str | None, interp: str | None = None) -> bytes:
    """A minimal little-endian ELF64 aarch64 shared object/executable."""
    strtab = b"\0"
    offs = {}
    for s in needed + ([soname] if soname else []):
        offs[s] = len(strtab)
        strtab += s.encode() + b"\0"
    interp_b = interp.encode() + b"\0" if interp else b""
    ehdr, phent = 64, 56
    nph = 2 + (1 if interp else 0)
    ph_off = ehdr
    data_off = ph_off + nph * phent
    interp_off = data_off
    strtab_off = interp_off + len(interp_b)
    dyn = []
    for s in needed:
        dyn.append((elf.DT_NEEDED, offs[s]))
    if soname:
        dyn.append((elf.DT_SONAME, offs[soname]))
    vaddr = 0x1000
    dyn.append((elf.DT_STRTAB, vaddr + strtab_off))
    dyn.append((elf.DT_NULL, 0))
    dyn_off = strtab_off + len(strtab)
    dyn_b = b"".join(struct.pack("<qQ", t, v) for t, v in dyn)
    total = dyn_off + len(dyn_b)
    e_type = elf.ET_DYN
    hdr = b"\x7fELF" + bytes([2, 1, 1]) + b"\0" * 9
    hdr += struct.pack("<HHIQQQIHHHHHH", e_type, 183, 1, 0, ph_off, 0, 0, ehdr, phent, nph, 0, 0, 0)
    phs = b""
    if interp:
        phs += struct.pack("<IIQQQQQQ", elf.PT_INTERP, 4, interp_off, vaddr + interp_off, 0, len(interp_b), len(interp_b), 1)
    phs += struct.pack("<IIQQQQQQ", elf.PT_LOAD, 5, 0, vaddr, 0, total, total, 0x1000)
    phs += struct.pack("<IIQQQQQQ", elf.PT_DYNAMIC, 6, dyn_off, vaddr + dyn_off, 0, len(dyn_b), len(dyn_b), 8)
    return hdr + phs + interp_b + strtab + dyn_b


def newc(entries) -> bytes:
    """entries: (name, mode, data)."""
    out = b""

    def pad(b):
        return b + b"\0" * (-len(b) % 4)

    for i, (name, mode, data) in enumerate(list(entries) + [("TRAILER!!!", 0, b"")]):
        nb = name.encode() + b"\0"
        fields = [i + 1, mode, 0, 0, 1, 0, len(data), 0, 0, 0, 0, len(nb), 0]
        hdr = b"070701" + b"".join(b"%08X" % f for f in fields)
        out += pad(hdr + nb) + pad(data)
    return out


class ElfTest(unittest.TestCase):
    def test_shared_lib(self):
        info = elf.parse(make_elf64(["liblog.so", "libc.so"], "libfoo.so"))
        self.assertEqual(info.machine, "arm64")
        self.assertEqual(info.bits, 64)
        self.assertEqual(info.needed, ["liblog.so", "libc.so"])
        self.assertEqual(info.soname, "libfoo.so")
        self.assertTrue(info.is_shared_lib)

    def test_executable_has_interp(self):
        info = elf.parse(make_elf64(["libc.so"], None, interp="/system/bin/linker64"))
        self.assertEqual(info.interp, "/system/bin/linker64")
        self.assertTrue(info.is_executable)
        self.assertIsNone(info.soname)

    def test_rejects_non_elf(self):
        with self.assertRaises(elf.ElfError):
            elf.parse(b"not an elf at all, definitely not" * 3)


class CpioTest(unittest.TestCase):
    def test_extract(self):
        buf = newc([("lib", stat.S_IFDIR | 0o755, b""),
                    ("lib/modules", stat.S_IFDIR | 0o755, b""),
                    ("lib/modules/a.ko", stat.S_IFREG | 0o644, b"KO"),
                    ("lib/modules/modules.load", stat.S_IFREG | 0o644, b"a.ko\n"),
                    ("init", stat.S_IFLNK | 0o777, b"/system/bin/init")])
        with tempfile.TemporaryDirectory() as d:
            entries = cpio.extract(buf, d)
            self.assertEqual(len(entries), 5)
            with open(os.path.join(d, "lib/modules/a.ko"), "rb") as f:
                self.assertEqual(f.read(), b"KO")
            self.assertEqual(os.readlink(os.path.join(d, "init")), "/system/bin/init")

    def test_concatenated_archives(self):
        buf = newc([("a", stat.S_IFREG | 0o644, b"1")]) + b"\0" * 8 + newc([("b", stat.S_IFREG | 0o644, b"2")])
        self.assertEqual([e.name for e in cpio.read(buf)], ["a", "b"])

    def test_rejects_path_escape(self):
        with tempfile.TemporaryDirectory() as d, self.assertRaises(cpio.CpioError):
            cpio.extract(newc([("../evil", stat.S_IFREG | 0o644, b"x")]), d)


class BootImageTest(unittest.TestCase):
    def test_boot_v4(self):
        kernel, ramdisk = b"K" * 5000, gzip.compress(newc([("init", stat.S_IFREG | 0o755, b"x")]))
        hdr = bytearray(4096)
        hdr[0:8] = bootimg.BOOT_MAGIC
        struct.pack_into("<IIII", hdr, 8, len(kernel), len(ramdisk), 0x1234, 1584)
        struct.pack_into("<I", hdr, 40, 4)
        hdr[44:44 + 9] = b"console=x"
        page = lambda b: b + b"\0" * (-len(b) % 4096)
        img = bytes(hdr) + page(kernel) + page(ramdisk)
        b = bootimg.parse_boot(img)
        self.assertEqual((b.header_version, b.os_version, b.cmdline), (4, 0x1234, "console=x"))
        self.assertEqual(b.kernel, kernel)
        self.assertEqual(bootimg.compression(b.ramdisk), "gzip")

    def test_vendor_boot_v4_table(self):
        page = 4096
        rd1, rd2 = b"A" * 100, b"B" * 200
        area = rd1 + rd2
        dtb = b"\xd0\x0d\xfe\xed" + b"D" * 60
        entry = lambda size, off, typ, name: struct.pack("<III", size, off, typ) + name.ljust(32, b"\0") + b"\0" * 64
        table = entry(len(rd1), 0, 1, b"platform") + entry(len(rd2), len(rd1), 3, b"dlkm")
        hdr = bytearray(page)
        hdr[0:8] = bootimg.VENDOR_BOOT_MAGIC
        struct.pack_into("<II", hdr, 8, 4, page)
        struct.pack_into("<I", hdr, 24, len(area))
        hdr[2080:2084] = b"name"
        struct.pack_into("<II", hdr, 2096, 2128, len(dtb))
        struct.pack_into("<IIII", hdr, 2112, len(table), 2, 108, 0)
        pad = lambda b: b + b"\0" * (-len(b) % page)
        img = bytes(hdr) + pad(area) + pad(dtb) + pad(table)
        v = bootimg.parse_vendor_boot(img)
        self.assertEqual(v.name, "name")
        self.assertEqual(v.dtb, dtb)
        self.assertEqual([(r.name, r.type, r.data) for r in v.ramdisks],
                         [("platform", "platform", rd1), ("dlkm", "dlkm", rd2)])


class ImageKindTest(unittest.TestCase):
    def test_sparse_and_unknown(self):
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "x.img")
            with open(p, "wb") as f:
                f.write(struct.pack("<I", images.SPARSE_MAGIC) + b"\0" * 100)
            self.assertEqual(images.image_kind(p), "sparse")
            with open(p, "wb") as f:
                f.write(b"\0" * 5000)
            self.assertEqual(images.image_kind(p), "unknown")


class CleanPathTest(unittest.TestCase):
    def test_go_clean_semantics(self):
        from vblobs.generate import clean_path
        self.assertEqual(clean_path("//proc/oplusManifest/x"), "/proc/oplusManifest/x")
        self.assertEqual(clean_path("/vendor/./lib//a/../b.so"), "/vendor/lib/b.so")
        self.assertEqual(clean_path("../bin/tool"), "../bin/tool")


MKFS = os.path.join(HOST_TOOLS, "mkfs.erofs")


@unittest.skipUnless(os.access(MKFS, os.X_OK), "mkfs.erofs not built")
class ErofsTest(unittest.TestCase):
    def test_walk_matches_source_tree(self):
        with tempfile.TemporaryDirectory() as d:
            src = os.path.join(d, "src")
            os.makedirs(os.path.join(src, "bin"))
            os.makedirs(os.path.join(src, "etc/deep/er"))
            with open(os.path.join(src, "bin/tool"), "wb") as f:
                f.write(b"#!/bin/sh\n" * 1000)
            os.chmod(os.path.join(src, "bin/tool"), 0o755)
            for i in range(300):  # force multi-block directory
                with open(os.path.join(src, "etc", f"file_with_a_longish_name_{i:04d}.conf"), "w") as f:
                    f.write(str(i))
            os.symlink("../bin/tool", os.path.join(src, "etc/deep/er/link"))
            fc = os.path.join(d, "file_contexts")
            with open(fc, "w") as f:
                # last match wins, so the catch-all goes first
                f.write(".* u:object_r:vendor_file_test:s0\n/bin(/.*)? u:object_r:vendor_exec_test:s0\n")
            img = os.path.join(d, "test.img")
            subprocess.run([MKFS, "-zlz4hc", "--force-uid=1000", "--force-gid=2000",
                            f"--file-contexts={fc}", "--mount-point=/", img, src],
                           check=True, capture_output=True)
            metas = {m.path: m for m in erofs.walk_image(img)}
            expected = set()
            for root, dirs, files in os.walk(src):
                for n in dirs + files:
                    expected.add(os.path.relpath(os.path.join(root, n), src))
            self.assertEqual(set(metas), expected)
            tool = metas["bin/tool"]
            self.assertEqual(stat.S_IMODE(tool.mode), 0o755)
            self.assertEqual((tool.uid, tool.gid), (1000, 2000))
            self.assertEqual(tool.size, 10000)
            self.assertEqual(tool.selinux, "u:object_r:vendor_exec_test:s0")
            self.assertEqual(metas["etc/file_with_a_longish_name_0007.conf"].selinux,
                             "u:object_r:vendor_file_test:s0")
            self.assertEqual(metas["etc/deep/er/link"].link, "../bin/tool")


MKE2FS = os.path.join(HOST_TOOLS, "mke2fs")
E2FSDROID = os.path.join(HOST_TOOLS, "e2fsdroid")


@unittest.skipUnless(os.access(MKE2FS, os.X_OK) and os.access(E2FSDROID, os.X_OK), "mke2fs/e2fsdroid not built")
class Ext4Test(unittest.TestCase):
    def test_walk_and_extract_match_source_tree(self):
        from vblobs import ext4
        with tempfile.TemporaryDirectory() as d:
            src = os.path.join(d, "src")
            os.makedirs(os.path.join(src, "lib/modules"))
            os.makedirs(os.path.join(src, "etc"))
            big = os.urandom(3 * 4096 + 123)  # several blocks, partial tail
            with open(os.path.join(src, "lib/modules/big.ko"), "wb") as f:
                f.write(big)
            for i in range(400):  # multi-block (htree) directory
                with open(os.path.join(src, "etc", f"cfg_with_a_long_name_{i:04d}"), "w") as f:
                    f.write(str(i))
            os.symlink("/vendor/lib/modules/big.ko", os.path.join(src, "etc/fast_link"))
            long_target = "/a/" + "x" * 100  # slow symlink (> 60 bytes)
            os.symlink(long_target, os.path.join(src, "etc/slow_link"))
            fc = os.path.join(d, "file_contexts")
            with open(fc, "w") as f:
                f.write("/vendor_dlkm(/.*)? u:object_r:vendor_file_test:s0\n"
                        "/vendor_dlkm/lib/modules(/.*)? u:object_r:vendor_kernel_test:s0\n")
            # e2fsdroid's canned fs_config needs every path: root is "/",
            # the rest are keyed by mount point + relative path.
            fs_config = os.path.join(d, "fs_config")
            with open(fs_config, "w") as f:
                f.write("/ 0 0 0755\n")
                for root, dirs, files in os.walk(src):
                    for n in sorted(dirs + files):
                        rel = os.path.relpath(os.path.join(root, n), src)
                        if rel == "lib/modules/big.ko":
                            f.write(f"vendor_dlkm/{rel} 1000 2000 0640 capabilities=0x400\n")
                        else:
                            mode = "0755" if os.path.isdir(os.path.join(root, n)) else "0644"
                            f.write(f"vendor_dlkm/{rel} 0 0 {mode}\n")
            img = os.path.join(d, "test.img")
            conf = os.path.join(SRC, "system/extras/ext4_utils/mke2fs.conf")
            subprocess.run([MKE2FS, "-q", "-t", "ext4", "-b", "4096", "-I", "256", "-O", "^has_journal",
                            "-M", "/vendor_dlkm", "-m", "0", img, "4096"],
                           check=True, capture_output=True, env={**os.environ, "MKE2FS_CONFIG": conf})
            subprocess.run([E2FSDROID, "-e", "-f", src, "-S", fc, "-C", fs_config, "-a", "/vendor_dlkm", img],
                           check=True, capture_output=True)
            metas = {m.path: m for m in ext4.walk_image(img)}
            expected = set()
            for root, dirs, files in os.walk(src):
                for n in dirs + files:
                    expected.add(os.path.relpath(os.path.join(root, n), src))
            self.assertEqual(set(metas), expected)
            ko = metas["lib/modules/big.ko"]
            self.assertEqual((ko.uid, ko.gid, stat.S_IMODE(ko.mode)), (1000, 2000, 0o640))
            self.assertEqual(ko.capabilities, 0x400)
            self.assertEqual(ko.selinux, "u:object_r:vendor_kernel_test:s0")
            self.assertEqual(metas["etc/cfg_with_a_long_name_0001"].selinux, "u:object_r:vendor_file_test:s0")
            self.assertEqual(metas["etc/fast_link"].link, "/vendor/lib/modules/big.ko")
            self.assertEqual(metas["etc/slow_link"].link, long_target)
            out = os.path.join(d, "out")
            ext4.extract_image(img, out)
            with open(os.path.join(out, "lib/modules/big.ko"), "rb") as f:
                self.assertEqual(f.read(), big)
            with open(os.path.join(out, "etc/cfg_with_a_long_name_0399")) as f:
                self.assertEqual(f.read(), "399")


if __name__ == "__main__":
    unittest.main()
