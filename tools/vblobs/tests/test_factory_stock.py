# SPDX-License-Identifier: Apache-2.0
"""Unit tests for Google factory-zip unpacking, pure-Python Android sparse
image decoding, vendor_kernel_boot, and 16k-mode vendor_dlkm modules.

All tests use small synthetic fixtures (no real factory images required).
"""

import gzip
import hashlib
import json
import os
import stat
import struct
import subprocess
import tempfile
import unittest
import zipfile
import zlib

from vblobs import bootimg, generate, images, inventory, propose, sparse, stock, verify
from vblobs.config import HOST_TOOLS, SRC, Device
from vblobs.tests.test_formats import make_elf64, newc

MKFS = os.path.join(HOST_TOOLS, "mkfs.erofs")


def make_sparse(raw: bytes, blk_sz: int = 4096, *, include_crc: bool = True, fill_block: int | None = None) -> bytes:
    """Build a valid Android sparse image (system/core/libsparse/sparse_format.h:21-60).

    Emits RAW, optional FILL, DONT_CARE (for all-zero blocks), and optional CRC32 chunks.
    """
    assert len(raw) % blk_sz == 0
    total_blks = len(raw) // blk_sz
    chunks = []
    crc = 0
    zero_blk = b"\0" * blk_sz

    for i in range(total_blks):
        blk = raw[i * blk_sz:(i + 1) * blk_sz]
        if blk == zero_blk:
            chunks.append(struct.pack("<HHII", sparse.CHUNK_TYPE_DONT_CARE, 0, 1, 12))
            crc = zlib.crc32(zero_blk, crc) & 0xFFFFFFFF
        elif fill_block is not None and i == fill_block:
            word = blk[:4]
            assert word * (blk_sz // 4) == blk
            chunks.append(struct.pack("<HHII", sparse.CHUNK_TYPE_FILL, 0, 1, 16) + word)
            crc = zlib.crc32(blk, crc) & 0xFFFFFFFF
        else:
            chunks.append(struct.pack("<HHII", sparse.CHUNK_TYPE_RAW, 0, 1, 12 + blk_sz) + blk)
            crc = zlib.crc32(blk, crc) & 0xFFFFFFFF

    if include_crc:
        chunks.append(struct.pack("<HHII", sparse.CHUNK_TYPE_CRC32, 0, 0, 16) + struct.pack("<I", crc))

    hdr = struct.pack(
        "<IHHHHIIII",
        sparse.MAGIC,
        1,
        0,
        28,
        12,
        blk_sz,
        total_blks,
        len(chunks),
        crc if include_crc else 0,
    )
    return hdr + b"".join(chunks)


def make_vendor_boot_v4(dtb: bytes, ramdisks: list[tuple[str, int, bytes]]) -> bytes:
    page = 4096
    area = b""
    table = b""
    for name, rtype, data in ramdisks:
        off = len(area)
        area += data
        table += struct.pack("<III", len(data), off, rtype) + name.encode().ljust(32, b"\0") + b"\0" * 64
    hdr = bytearray(page)
    hdr[0:8] = bootimg.VENDOR_BOOT_MAGIC
    struct.pack_into("<II", hdr, 8, 4, page)
    struct.pack_into("<I", hdr, 24, len(area))
    struct.pack_into("<II", hdr, 2096, 2128, len(dtb))
    struct.pack_into("<IIII", hdr, 2112, len(table), len(ramdisks), 108, 0)
    pad = lambda b: b + b"\0" * (-len(b) % page)
    return bytes(hdr) + pad(area) + pad(dtb) + pad(table)


def make_boot_v4(kernel: bytes, ramdisk: bytes) -> bytes:
    hdr = bytearray(4096)
    hdr[0:8] = bootimg.BOOT_MAGIC
    struct.pack_into("<IIII", hdr, 8, len(kernel), len(ramdisk), 0x1700, 1584)
    struct.pack_into("<I", hdr, 40, 4)
    pad = lambda b: b + b"\0" * (-len(b) % 4096)
    return bytes(hdr) + pad(kernel) + pad(ramdisk)


def make_factory_zip(
    path: str,
    *,
    inner_images: dict[str, bytes],
    outer_firmware: dict[str, bytes],
    inner_compress: int = zipfile.ZIP_STORED,
    topdir: str = "testdev-cp4a.001",
    inner_name: str = "image-testdev-cp4a.001.zip",
) -> str:
    """Build a synthetic Google factory zip (outer zip -> inner image-*.zip + firmware + scripts)."""
    inner_path = path + ".inner.tmp"
    with zipfile.ZipFile(inner_path, "w", compression=zipfile.ZIP_DEFLATED) as iz:
        iz.writestr("android-info.txt", "require board=testdev\n")
        iz.writestr("fastboot-info.txt", "version 1\nflash boot\nflash vendor\n")
        iz.writestr("kernel_16k", b"16K-KERNEL")
        for name, data in inner_images.items():
            iz.writestr(name, data)

    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as oz:
        oz.writestr(f"{topdir}/flash-all.sh", "#!/bin/sh\necho never-extract\n")
        oz.writestr(f"{topdir}/flash-base.sh", "#!/bin/sh\necho never-extract\n")
        oz.writestr(f"{topdir}/flash-all.bat", "@echo off\n")
        for name, data in outer_firmware.items():
            oz.writestr(f"{topdir}/{name}", data)
        oz.write(inner_path, f"{topdir}/{inner_name}", compress_type=inner_compress)

    os.unlink(inner_path)
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


class SparseReaderTest(unittest.TestCase):
    def test_unsparse_raw_fill_dontcare_and_crc32(self):
        blk = 4096
        b0 = bytes(range(256)) * 16
        b1 = b"\0" * blk
        b2 = b"\xde\xad\xbe\xef" * (blk // 4)
        b3 = b"hello sparse world".ljust(blk, b"\x55")
        raw = b0 + b1 + b2 + b3
        sp = make_sparse(raw, blk_sz=blk, include_crc=True, fill_block=2)

        with tempfile.TemporaryDirectory() as d:
            sp_path = os.path.join(d, "in.simg")
            out_path = os.path.join(d, "out.img")
            with open(sp_path, "wb") as f:
                f.write(sp)
            self.assertTrue(sparse.is_sparse(sp[:16]))
            self.assertEqual(images.image_kind(sp_path), "sparse")
            hdr = sparse.unsparse(sp_path, out_path)
            self.assertEqual(hdr.total_blks, 4)
            self.assertEqual(hdr.output_size, len(raw))
            with open(out_path, "rb") as f:
                self.assertEqual(f.read(), raw)

    def test_unsparse_rejects_bad_crc32_and_truncation(self):
        raw = b"\xaa" * 4096 + b"\0" * 4096
        sp = bytearray(make_sparse(raw, include_crc=True))
        sp[-1] ^= 0xFF  # corrupt CRC32 chunk
        with tempfile.TemporaryDirectory() as d:
            p = os.path.join(d, "bad.simg")
            out = os.path.join(d, "out.img")
            with open(p, "wb") as f:
                f.write(sp)
            with self.assertRaises(sparse.SparseError):
                sparse.unsparse(p, out)

            with open(p, "wb") as f:
                f.write(sp[:32])
            with self.assertRaises(sparse.SparseError):
                sparse.unsparse(p, out)


class FactoryZipUnpackTest(unittest.TestCase):
    def _make_device(self, stock_root: str, dev_dir: str, zip_name: str, extra: dict | None = None) -> Device:
        raw = {
            "codename": "testdev",
            "oem": "google",
            "vendor_name": "Google",
            "name": "Test Pixel",
            "soc": "test",
            "arch": "arm64",
            "stock": {
                "source": "factory",
                "dir": "testdev-CP4A.001",
                "file": zip_name,
                "page": "https://developers.google.com/android/images#testdev",
                "build": "CP4A.001",
            },
            "vendor_partitions": ["vendor", "vendor_dlkm"],
            "system_partitions": ["system_ext"],
            "boot_images": ["boot", "vendor_boot", "vendor_kernel_boot"],
            "kernel_images": ["dtbo"],
            "ship_firmware": False,
            "aosp_partitions": [
                "boot", "vendor_boot", "vendor_kernel_boot", "dtbo",
                "vbmeta", "vendor", "vendor_dlkm", "system_ext",
            ],
            "aosp_partition_prefixes": [],
            "generated_paths": ["vendor/build.prop"],
        }
        if extra:
            raw.update(extra)
        return Device(raw, dev_dir)

    def test_unpack_stored_and_deflated_inner_zip_verifies_sha256_and_skips_scripts(self):
        for compress in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
            with self.subTest(compress=compress), tempfile.TemporaryDirectory() as tmp:
                stock_root = os.path.join(tmp, "stock")
                dev_dir = os.path.join(tmp, "dev")
                os.makedirs(os.path.join(stock_root, "testdev-CP4A.001"))
                os.makedirs(dev_dir)

                zip_name = "testdev-cp4a.001-factory-00000000.zip"
                zpath = os.path.join(stock_root, "testdev-CP4A.001", zip_name)
                digest = make_factory_zip(
                    zpath,
                    inner_images={
                        "vendor.img": b"V" * 4096,
                        "abl.img": b"ABL-FW",
                        "modem.img": b"MODEM-FW",
                        "super_empty.img": b"SUPER-EMPTY",
                        "system_other.img": b"SYS-OTHER",
                        "userdata_exp.ai.img": b"USERDATA-AI",
                        "ramdisk_16k.img": b"RD16K",
                    },
                    outer_firmware={
                        "bootloader-testdev-1.0.img": b"BOOTLOADER-BUNDLE",
                        "radio-testdev-1.0.img": b"RADIO-BUNDLE",
                        "gb00.ec.bin": b"EC-GB00",
                        "pi01.ec.bin": b"EC-PI01",
                    },
                    inner_compress=compress,
                )
                with open(os.path.join(dev_dir, "stock.json"), "w") as f:
                    json.dump({"file": zip_name, "build": "CP4A.001", "sha256": digest}, f)

                old_stock = stock.Device
                import vblobs.config as cfg
                prev_root = cfg.STOCK_ROOT
                cfg.STOCK_ROOT = stock_root
                try:
                    dev = self._make_device(stock_root, dev_dir, zip_name)
                    stock.unpack(dev)

                    # Inner images land in IMAGES/
                    self.assertTrue(os.path.isfile(dev.path("unpacked", "IMAGES", "vendor.img")))
                    self.assertTrue(os.path.isfile(dev.path("unpacked", "IMAGES", "abl.img")))
                    self.assertTrue(os.path.isfile(dev.path("unpacked", "IMAGES", "modem.img")))
                    # Outer firmware lands in RADIO/
                    for fw in ("bootloader-testdev-1.0.img", "radio-testdev-1.0.img", "gb00.ec.bin", "pi01.ec.bin"):
                        self.assertTrue(os.path.isfile(dev.path("unpacked", "RADIO", fw)), fw)
                    # Scripts are NEVER extracted
                    for root, _, files in os.walk(dev.path("unpacked")):
                        for fn in files:
                            self.assertFalse(fn.endswith((".sh", ".bat")), fn)
                    # ab_partitions.txt excludes super_empty, system_other, userdata_*, ramdisk_16k
                    with open(dev.path("unpacked", "META", "ab_partitions.txt")) as f:
                        ab = f.read().splitlines()
                    self.assertEqual(ab, ["abl", "modem", "vendor"])
                    # dump.json records hashes for every image and outer firmware
                    with open(dev.path("unpacked", "META", "dump.json")) as f:
                        meta = json.load(f)
                    self.assertEqual(meta["factory_sha256"], digest)
                    self.assertEqual(
                        meta["partitions"]["vendor"]["sha256"],
                        hashlib.sha256(b"V" * 4096).hexdigest(),
                    )
                    self.assertEqual(
                        meta["firmware"]["gb00.ec.bin"]["sha256"],
                        hashlib.sha256(b"EC-GB00").hexdigest(),
                    )
                    # Files are read-only
                    mode = stat.S_IMODE(os.lstat(dev.path("unpacked", "IMAGES", "vendor.img")).st_mode)
                    self.assertEqual(mode & 0o222, 0)
                finally:
                    cfg.STOCK_ROOT = prev_root

    def test_unpack_rejects_sha256_mismatch(self):
        with tempfile.TemporaryDirectory() as tmp:
            stock_root = os.path.join(tmp, "stock")
            dev_dir = os.path.join(tmp, "dev")
            os.makedirs(os.path.join(stock_root, "testdev-CP4A.001"))
            os.makedirs(dev_dir)

            zip_name = "testdev-cp4a.001-factory-deadbeef.zip"
            zpath = os.path.join(stock_root, "testdev-CP4A.001", zip_name)
            make_factory_zip(zpath, inner_images={"vendor.img": b"X" * 4096}, outer_firmware={})
            with open(os.path.join(dev_dir, "stock.json"), "w") as f:
                json.dump({"file": zip_name, "build": "CP4A.001", "sha256": "0" * 64}, f)

            import vblobs.config as cfg
            prev_root = cfg.STOCK_ROOT
            cfg.STOCK_ROOT = stock_root
            try:
                dev = self._make_device(stock_root, dev_dir, zip_name)
                with self.assertRaises(SystemExit) as ctx:
                    stock.unpack(dev)
                self.assertIn("SHA-256 mismatch", str(ctx.exception))
                self.assertFalse(os.path.exists(dev.path("unpacked")))
            finally:
                cfg.STOCK_ROOT = prev_root

    @unittest.skipUnless(os.access(MKFS, os.X_OK), "mkfs.erofs not built")
    def test_end_to_end_synthetic_factory_with_sparse_erofs_vendor_kernel_boot_and_16k_dlkm(self):
        """Full unpack -> expand (sparse EROFS) -> inventory -> propose -> generate -> verify."""
        with tempfile.TemporaryDirectory() as tmp:
            src_root = os.path.join(tmp, "src")
            stock_root = os.path.join(tmp, "stock")
            dev_dir = os.path.join(src_root, "vendor/vibeos/devices/testdev")
            os.makedirs(os.path.join(stock_root, "testdev-CP4A.001"))
            os.makedirs(dev_dir)

            # Build small EROFS images for vendor (sparse!), vendor_dlkm (with 4k + 16k-mode .ko), system_ext
            def build_erofs(name: str, files: dict[str, tuple[bytes, int]]) -> bytes:
                tree = os.path.join(tmp, f"tree_{name}")
                os.makedirs(tree, exist_ok=True)
                for rel, (data, mode) in files.items():
                    p = os.path.join(tree, rel)
                    os.makedirs(os.path.dirname(p), exist_ok=True)
                    with open(p, "wb") as f:
                        f.write(data)
                    os.chmod(p, mode)
                img = os.path.join(tmp, f"{name}.erofs.img")
                subprocess.run([MKFS, "--mount-point=/", img, tree], check=True, capture_output=True)
                with open(img, "rb") as f:
                    return f.read()

            libfoo = make_elf64(["libc.so"], "libfoo.so")
            tool_bin = make_elf64(["libfoo.so", "libc.so"], None, interp="/system/bin/linker64")
            vendor_raw = build_erofs("vendor", {
                "build.prop": (b"ro.vendor.build.id=CP4A.001\n", 0o644),
                "lib64/libfoo.so": (libfoo, 0o644),
                "bin/hw/test-hal": (tool_bin, 0o755),
            })
            # Wrap vendor.img as an Android sparse image!
            pad_len = (-len(vendor_raw)) % 4096
            vendor_sparse = make_sparse(vendor_raw + b"\0" * pad_len, include_crc=True)

            vdlkm_raw = build_erofs("vendor_dlkm", {
                "lib/modules/drv.ko": (b"KO-4K-MODULE", 0o644),
                "lib/modules/16k-mode/drv.ko": (b"KO-16K-MODULE", 0o644),
                "lib/modules/modules.load": (b"drv.ko\n", 0o644),
            })
            sysext_raw = build_erofs("system_ext", {
                "etc/test.conf": (b"ok=1\n", 0o644),
            })

            boot_img = make_boot_v4(b"KERNEL" * 200, gzip.compress(newc([("init", stat.S_IFREG | 0o755, b"init")])))
            vboot_img = make_vendor_boot_v4(b"", [("platform", 1, gzip.compress(newc([("fstab.test", stat.S_IFREG | 0o644, b"f")])))])
            vkboot_img = make_vendor_boot_v4(
                b"\xd0\x0d\xfe\xedDTB-PAYLOAD",
                [("", 1, gzip.compress(newc([
                    ("lib", stat.S_IFDIR | 0o755, b""),
                    ("lib/modules", stat.S_IFDIR | 0o755, b""),
                    ("lib/modules/early.ko", stat.S_IFREG | 0o644, b"EARLY-KO"),
                    ("lib/modules/modules.load", stat.S_IFREG | 0o644, b"early.ko\n"),
                ])))],
            )

            zip_name = "testdev-cp4a.001-factory-12345678.zip"
            zpath = os.path.join(stock_root, "testdev-CP4A.001", zip_name)
            digest = make_factory_zip(
                zpath,
                inner_images={
                    "vendor.img": vendor_sparse,
                    "vendor_dlkm.img": vdlkm_raw,
                    "system_ext.img": sysext_raw,
                    "boot.img": boot_img,
                    "vendor_boot.img": vboot_img,
                    "vendor_kernel_boot.img": vkboot_img,
                    "dtbo.img": b"\xd7\xb7\xab\x1eDTBO",
                    "abl.img": b"ABL-FW",
                },
                outer_firmware={
                    "bootloader-testdev-1.0.img": b"BL",
                    "radio-testdev-1.0.img": b"RD",
                    "gb00.ec.bin": b"EC",
                },
            )
            with open(os.path.join(dev_dir, "stock.json"), "w") as f:
                json.dump({"file": zip_name, "build": "CP4A.001", "sha256": digest}, f)
            llndk_file = os.path.join(tmp, "llndk.txt")
            with open(llndk_file, "w") as f:
                f.write("libc.so\n")

            import vblobs.config as cfg
            prev_root, prev_src, prev_gen_src = cfg.STOCK_ROOT, cfg.SRC, generate.SRC
            prev_env = os.environ.get("VBLOBS_LLNDK")
            cfg.STOCK_ROOT = stock_root
            cfg.SRC = src_root
            generate.SRC = src_root
            os.environ["VBLOBS_LLNDK"] = llndk_file
            try:
                dev = self._make_device(stock_root, dev_dir, zip_name)
                stock.unpack(dev)
                images.expand(dev)
                # Sparse vendor.img was decoded into raw/vendor.img by our sparse reader
                self.assertTrue(os.path.isfile(dev.path("raw", "vendor.img")))
                inventory.run(dev)
                propose.propose(dev)
                generate.generate(dev)
                self.assertTrue(verify.verify(dev))

                # 4k and 16k vendor_dlkm modules kept separate and intact
                with open(os.path.join(dev.out_dir, "kernel/vendor_dlkm/drv.ko"), "rb") as f:
                    self.assertEqual(f.read(), b"KO-4K-MODULE")
                with open(os.path.join(dev.out_dir, "kernel/vendor_dlkm/16k-mode/drv.ko"), "rb") as f:
                    self.assertEqual(f.read(), b"KO-16K-MODULE")
                # DTB and early module came from vendor_kernel_boot
                with open(os.path.join(dev.out_dir, "BoardConfigVendor.mk")) as f:
                    bc = f.read()
                self.assertIn("VIBEOS_PREBUILT_DTB := $(VBLOBS_DIR)/kernel/vendor_kernel_boot/dtb", bc)
                self.assertIn("early.ko", bc)
                # Firmware kept in radio/ but NOT shipped (ship_firmware=false)
                with open(os.path.join(dev.out_dir, "Android.mk")) as f:
                    amk = f.read()
                self.assertNotIn("add-radio-file", amk)
                self.assertTrue(os.path.isfile(os.path.join(dev.out_dir, "radio/abl.img")))
            finally:
                cfg.STOCK_ROOT = prev_root
                cfg.SRC = prev_src
                generate.SRC = prev_gen_src
                if prev_env is None:
                    os.environ.pop("VBLOBS_LLNDK", None)
                else:
                    os.environ["VBLOBS_LLNDK"] = prev_env


if __name__ == "__main__":
    unittest.main()
