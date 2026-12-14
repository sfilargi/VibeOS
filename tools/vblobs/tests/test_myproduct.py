# SPDX-License-Identifier: Apache-2.0
import os
import tempfile
import unittest

from vblobs import myproduct
from vblobs.release import add_partitions_to_meta


class _Dev:
    def __init__(self, d):
        self.dir = d


def _dev(listing, ctx="/my_product(/.*)? u:object_r:system_file:s0\n"):
    d = tempfile.mkdtemp()
    with open(os.path.join(d, "my_product.txt"), "w") as f:
        f.write(listing)
    os.makedirs(os.path.join(d, "sepolicy", "local", "private"))
    with open(os.path.join(d, "sepolicy", "local", "private", "file_contexts"), "w") as f:
        f.write("/system_ext/bin/x u:object_r:x_exec:s0\n" + ctx)
    return _Dev(d)


class MyProduct(unittest.TestCase):
    def test_list(self):
        dev = _dev("# c\nvendor/etc/a.xml " + "a" * 64 + "  # why\n/etc/b.cfg " + "b" * 64 + "\n")
        self.assertEqual(myproduct.file_list(dev), {"vendor/etc/a.xml": "a" * 64, "etc/b.cfg": "b" * 64})

    def test_bad_lines_refused(self):
        for bad in ("x.xml\n", "x.xml 1234\n", "../x " + "a" * 64 + "\n",
                    "x " + "a" * 64 + "\nx " + "b" * 64 + "\n"):
            with self.assertRaises(SystemExit):
                myproduct.file_list(_dev(bad))

    def test_contexts(self):
        self.assertEqual(myproduct.contexts(_dev("")), ["/my_product(/.*)? u:object_r:system_file:s0"])
        with self.assertRaises(SystemExit):
            myproduct.contexts(_dev("", ctx=""))

    def test_macan_list_parses(self):
        here = os.path.dirname(os.path.abspath(__file__))
        dev = _Dev(os.path.join(here, "..", "..", "..", "devices", "macan"))
        files = myproduct.file_list(dev)
        self.assertIn("vendor/etc/display_apollo_list_AA607_P_7_A0020_dsc_cmd_mode_panel.xml", files)
        self.assertTrue(all(p.startswith(("vendor/", "etc/")) for p in files))
        self.assertGreaterEqual(len(myproduct.contexts(dev)), 2)

    def test_meta(self):
        tf = tempfile.mkdtemp()
        os.makedirs(os.path.join(tf, "META"))
        with open(os.path.join(tf, "META", "ab_partitions.txt"), "w") as f:
            f.write("boot\nsystem\n")
        info = ("use_dynamic_partitions=true\ndynamic_partition_list=odm system\n"
                "super_g_partition_list=system odm\n")
        for fn in ("misc_info.txt", "dynamic_partitions_info.txt"):
            with open(os.path.join(tf, "META", fn), "w") as f:
                f.write(info)
        add_partitions_to_meta(tf, ["my_product"], "g")
        add_partitions_to_meta(tf, ["my_product"], "g")  # idempotent
        self.assertEqual(open(os.path.join(tf, "META", "ab_partitions.txt")).read(), "boot\nsystem\nmy_product\n")
        for fn in ("misc_info.txt", "dynamic_partitions_info.txt"):
            got = open(os.path.join(tf, "META", fn)).read()
            self.assertIn("dynamic_partition_list=my_product odm system\n", got)
            self.assertIn("super_g_partition_list=system odm my_product\n", got)
            self.assertIn("use_dynamic_partitions=true\n", got)
        before = open(os.path.join(tf, "META", "ab_partitions.txt")).read()
        with self.assertRaises(SystemExit):
            add_partitions_to_meta(tf, ["x"], "other")
        # A failure leaves META as it was.
        self.assertEqual(open(os.path.join(tf, "META", "ab_partitions.txt")).read(), before)


if __name__ == "__main__":
    unittest.main()
