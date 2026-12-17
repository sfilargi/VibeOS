# SPDX-License-Identifier: Apache-2.0
"""Unit tests for vblobs.release with synthetic fixtures."""

import hashlib
import json
import os
import struct
import tempfile
import unittest
import zipfile

from vblobs import release
from vblobs.config import Device


def make_vbmeta(chains: list[tuple[str, int, bytes]] = (),
                hashtrees: list[tuple[str, bytes, bytes]] = ()) -> bytes:
    """A minimal unsigned vbmeta image with chain and/or hashtree descriptors."""
    desc = b""
    for name, loc, key in chains:
        body = struct.pack(">IIII", loc, len(name), len(key), 0) + b"\0" * 60
        body += name.encode() + key
        body += b"\0" * (-len(body) % 8)
        desc += struct.pack(">QQ", release.TAG_CHAIN_PARTITION, len(body)) + body
    for name, salt, digest in hashtrees:
        body = struct.pack(">IQQQIIIQQ32sIIII60s",
                           1, 4096, 4096, 4096, 4096, 4096, 0, 0, 0,
                           b"sha256".ljust(32, b"\0"),
                           len(name), len(salt), len(digest), 0, b"\0" * 60)
        body += name.encode() + salt + digest
        body += b"\0" * (-len(body) % 8)
        desc += struct.pack(">QQ", release.TAG_HASHTREE, len(body)) + body
    aux = desc + b"\0" * (-len(desc) % 64)
    hdr = bytearray(256)
    hdr[0:4] = b"AVB0"
    struct.pack_into(">QQ", hdr, 12, 0, len(aux))      # auth, aux block sizes
    struct.pack_into(">QQ", hdr, 96, 0, len(desc))     # descriptors offset, size
    return bytes(hdr) + aux


def make_footered_image(name: str, digest: bytes) -> bytes:
    """Minimal footered image carrying an embedded vbmeta with a hashtree descriptor."""
    payload = b"\0" * 4096
    vb = make_vbmeta(hashtrees=[(name, b"\xaa" * 16, digest)])
    footer = struct.pack(">4sIIQQQ28s", release.FOOTER_MAGIC, 1, 0,
                         len(payload), len(payload), len(vb), b"\0" * 28)
    return payload + vb + footer


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        root = self.tmp.name
        self.images = {"vendor": b"V" * 4096, "boot": b"B" * 2048, "init_boot": b"I" * 1024}
        meta = {"partitions": {n: {"sha256": hashlib.sha256(d).hexdigest()}
                               for n, d in self.images.items()}}
        meta["partitions"]["init_boot"]["sha256"] = "magisk-patched"
        os.makedirs(os.path.join(root, "B1", "unpacked", "META"))
        with open(os.path.join(root, "B1", "unpacked", "META", "dump.json"), "w") as f:
            json.dump(meta, f)
        with open(os.path.join(root, "B1", "unpacked", "META", "ab_partitions.txt"), "w") as f:
            f.write("boot\ninit_boot\nvendor\nsystem\nvbmeta\nmy_product\nxbl\nmodem\n")
        raw = {
            "codename": "test",
            "oem": "t",
            "stock": {"build": "B1", "init_boot_sha256": hashlib.sha256(self.images["init_boot"]).hexdigest()},
            "release": {"stock_dynamic": ["vendor"], "stock_static": ["boot", "init_boot"],
                        "dropped": ["my_product"]},
        }
        self.dev = Device(raw, root)
        self._work = Device.work
        Device.work = property(lambda d: os.path.join(root, d.build))

    def tearDown(self):
        Device.work = self._work
        self.tmp.cleanup()

    def test_firmware_is_what_the_release_leaves_alone(self):
        self.assertEqual(release.firmware_partitions(self.dev), ["xbl", "modem"])

    def test_init_boot_expected_hash_is_the_verified_stock_copy(self):
        self.assertEqual(release.expected_sha256(self.dev, "init_boot"),
                         hashlib.sha256(self.images["init_boot"]).hexdigest())

    def test_check_release_dir_and_zip(self):
        tf = os.path.join(self.tmp.name, "tf")
        os.makedirs(os.path.join(tf, "IMAGES"))
        for n, d in self.images.items():
            with open(os.path.join(tf, "IMAGES", f"{n}.img"), "wb") as f:
                f.write(d)
        self.assertTrue(release.check_release(self.dev, tf))
        zpath = os.path.join(self.tmp.name, "tf.zip")
        with zipfile.ZipFile(zpath, "w") as z:
            for n, d in self.images.items():
                z.writestr(f"IMAGES/{n}.img", d)
        self.assertTrue(release.check_release(self.dev, zpath))
        with open(os.path.join(tf, "IMAGES", "boot.img"), "ab") as f:
            f.write(b"x")
        self.assertFalse(release.check_release(self.dev, tf))
        os.unlink(os.path.join(tf, "IMAGES", "vendor.img"))
        self.assertFalse(release.check_release(self.dev, tf))

    def test_chain_keys(self):
        k1, k2 = b"\x01" * 1032, b"\x02" * 520
        vb = make_vbmeta([("boot", 4, k1), ("vbmeta_vendor", 5, k2)])
        self.assertEqual(release.chain_keys(vb), {"boot": (4, k1), "vbmeta_vendor": (5, k2)})
        with self.assertRaises(ValueError):
            release.chain_keys(b"nope" + vb[4:])

    def test_hashtree_digests_and_avb_coverage(self):
        digest = b"\xab" * 32
        self.dev.raw["release"]["ours_dynamic"] = ["my_product"]
        tf = os.path.join(self.tmp.name, "tf_avb")
        os.makedirs(os.path.join(tf, "IMAGES"))
        for n, d in self.images.items():
            with open(os.path.join(tf, "IMAGES", f"{n}.img"), "wb") as f:
                f.write(d)
        with open(os.path.join(tf, "IMAGES", "my_product.img"), "wb") as f:
            f.write(make_footered_image("my_product", digest))
        with open(os.path.join(tf, "IMAGES", "vbmeta.img"), "wb") as f:
            f.write(make_vbmeta())
        # Covered in vbmeta_system -> passes.
        with open(os.path.join(tf, "IMAGES", "vbmeta_system.img"), "wb") as f:
            f.write(make_vbmeta(hashtrees=[("my_product", b"\xaa" * 16, digest)]))
        self.assertTrue(release.check_release(self.dev, tf))
        # Missing from vbmeta_system -> fails.
        with open(os.path.join(tf, "IMAGES", "vbmeta_system.img"), "wb") as f:
            f.write(make_vbmeta(hashtrees=[("system", b"\xaa" * 16, b"\x01" * 32)]))
        self.assertFalse(release.check_release(self.dev, tf))
        # Mismatched root digest -> fails.
        with open(os.path.join(tf, "IMAGES", "vbmeta_system.img"), "wb") as f:
            f.write(make_vbmeta(hashtrees=[("my_product", b"\xaa" * 16, b"\xcd" * 32)]))
        self.assertFalse(release.check_release(self.dev, tf))

    def test_macan_device_json_covers_my_product_in_vbmeta_chain(self):
        here = os.path.dirname(os.path.abspath(__file__))
        with open(os.path.join(here, "..", "..", "..", "devices", "macan", "device.json")) as f:
            cfg = json.load(f)
        r = cfg["release"]
        included = set(r["vbmeta"]["include"]) | set(r["vbmeta_system"]["include"])
        for p in r.get("ours_dynamic", []):
            self.assertIn(p, included)

    def test_set_misc_info_prop(self):
        misc = os.path.join(self.tmp.name, "misc_info.txt")
        with open(misc, "w") as f:
            f.write("vintf_enforce=true\n")
        release._set_misc_info_prop(misc, "vintf_vendor_manifest_skus", "alor")
        self.assertEqual(open(misc).read(),
                         "vintf_enforce=true\nvintf_vendor_manifest_skus=alor\n")
        release._set_misc_info_prop(misc, "vintf_vendor_manifest_skus", "canoe")
        self.assertEqual(open(misc).read(),
                         "vintf_enforce=true\nvintf_vendor_manifest_skus=canoe\n")

    def test_macan_vintf_config_and_matrix(self):
        import xml.etree.ElementTree as ET
        here = os.path.dirname(os.path.abspath(__file__))
        macan = os.path.join(here, "..", "..", "..", "devices", "macan")
        with open(os.path.join(macan, "device.json")) as f:
            cfg = json.load(f)
        vintf = cfg["release"]["vintf"]
        self.assertEqual(vintf["vendor_sku"], "alor")
        self.assertEqual(vintf["odm_network_manifest"], "telephony_manifest_dsds.xml")
        root = ET.parse(os.path.join(macan, "vintf", "compatibility_matrix.xml")).getroot()
        self.assertEqual(root.tag, "compatibility-matrix")
        self.assertEqual(root.attrib["type"], "framework")
        hals = {h.findtext("name") for h in root.findall("hal")}
        self.assertIn("android.hardware.audio.core", hals)
        self.assertIn("vendor.oplus.hardware.touch", hals)
        self.assertIn("vendor.qti.hardware.radio.qtiradio", hals)


if __name__ == "__main__":
    unittest.main()
