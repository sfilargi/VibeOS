# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.sepolicy import compat_lines, file_contexts, mapped_types, property_contexts, type_decls

VENDOR_PUB = """(type oem_file)
(typeattribute oem_file_202504)
(type oem_prop)
(typeattribute oem_prop_202504)
(typeattribute base_typeattr_7_202504)
"""

STOCK_MAP = """(typeattributeset oem_file_202504 (oem_file))
(expandtypeattribute (oem_file_202504) true)
(typeattribute oem_file_202504)
(typeattributeset oem_prop_202504 (oem_prop))
(typeattributeset oem_gone_202504 (oem_gone))
(typeattributeset base_typeattr_7_202504 (base_typeattr_7))
"""


class Sepolicy(unittest.TestCase):
    def test_compat_keeps_only_what_the_vendor_declares(self):
        lines = compat_lines(STOCK_MAP, VENDOR_PUB)
        self.assertEqual(lines, [
            "(typeattributeset oem_file_202504 (oem_file))",
            "(expandtypeattribute (oem_file_202504) true)",
            "(typeattribute oem_file_202504)",
            "(typeattributeset oem_prop_202504 (oem_prop))",
        ])
        self.assertEqual(mapped_types(lines), {"oem_file", "oem_prop"})

    def test_type_decls_keep_aosp_attributes_only(self):
        se = "(typeattributeset file_type (a oem_file b))\n(typeattributeset oem_attr (oem_file))\n" \
             "(typeattributeset dev_type (oem_file))\n(typeattributeset domain (oem_prop))\n"
        self.assertEqual(type_decls({"oem_file", "oem_prop"}, se, {"file_type", "dev_type", "domain"}),
                         ["type oem_file, dev_type, file_type;", "type oem_prop;"])

    def test_contexts(self):
        fc = "/dev/block/by-name/oemres.*  u:object_r:oem_file:s0\n" \
             "/system_ext/bin/x u:object_r:oem_file:s0\n/dev/other u:object_r:unknown_t:s0\n"
        self.assertEqual(file_contexts(fc, {"oem_file"}), ["/dev/block/by-name/oemres.*  u:object_r:oem_file:s0"])
        sysext = "ro.oem.x u:object_r:oem_prop:s0\nro.build.version.svn u:object_r:exported_default_prop:s0\n" \
                 "persist.sys.oplus.a u:object_r:exported_system_prop:s0\nro.aosp u:object_r:exported_system_prop:s0\n" \
                 "camera.oem.y u:object_r:exported_system_prop:s0\nro.gone u:object_r:stock_only_prop:s0\n"
        plat = "persist.sys.oplus.a u:object_r:system_prop:s0\nro.extra u:object_r:system_prop:s0\n"
        out, residue = property_contexts([sysext, plat], {"oem_prop"},
                                         {"exported_system_prop", "exported_default_prop", "system_prop"},
                                         ours={"ro.aosp", "ro.extra"})
        self.assertEqual(out, [
            "ro.oem.x u:object_r:oem_prop:s0",
            "ro.build.version.svn u:object_r:exported_default_prop:s0",
            "persist.sys.oplus.a u:object_r:exported_system_prop:s0",   # first stock file wins
            "camera.oem.y u:object_r:exported_system_prop:s0",          # no name-based filter
        ])
        self.assertEqual(residue, ["ro.gone: stock type stock_only_prop not in this policy"])

    def test_compat_refuses_what_it_does_not_understand(self):
        for line in ["(typeattributeset oem_file_202504 (oem_file oem_other))",
                     "(typeattributeset oem_file_202504 (and (a) (b)))"]:
            with self.assertRaises(SystemExit):
                compat_lines(line + "\n", VENDOR_PUB)
        # Attributes the vendor does not declare are skipped whatever their shape.
        self.assertEqual(compat_lines("(typeattributeset other_202504 (a b))\n", VENDOR_PUB), [])


if __name__ == "__main__":
    unittest.main()
