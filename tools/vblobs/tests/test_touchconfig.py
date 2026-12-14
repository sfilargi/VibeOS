# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.touchconfig import DESCRIPTOR, METHODS, contract, render
from vblobs.tests.test_rfconfig import _field, _proxy_method


def _dump(sig_override=None, oneway=(), version="2"):
    path = "L" + DESCRIPTOR.replace(".", "/")
    main = (f"Class #0 header:\n  Class descriptor  : '{path};'\n"
            + _field("HASH", "Ljava/lang/String;", '"' + "b" * 40 + '"')
            + _field("VERSION", "I", version)
            + f'const-string v0, "{DESCRIPTOR.replace(".", "$")}"\n')
    stub = f"Class #1 header:\n  Class descriptor  : '{path}$Stub;'\n"
    proxy = f"Class #2 header:\n  Class descriptor  : '{path}$Stub$Proxy;'\n"
    for code, (name, sig) in ((4, ("touchWriteNodeFile", METHODS["touchWriteNodeFile"])),
                              (3, ("touchReadNodeFile", METHODS["touchReadNodeFile"]))):
        stub += _field(f"TRANSACTION_{name}", "I", str(code))
        proxy += _proxy_method(f"{DESCRIPTOR}$Stub$Proxy", name, (sig_override or {}).get(name, sig),
                               code, name not in oneway)
    return main + stub + proxy


class TouchConfig(unittest.TestCase):
    def test_contract(self):
        c = contract(_dump())
        self.assertEqual((c["version"], c["hash"]), (2, "b" * 40))
        self.assertEqual(c["codes"], {"touchWriteNodeFile": 4, "touchReadNodeFile": 3})
        java = render("B", "0" * 64, c)
        self.assertIn("static final int TX_TOUCH_WRITE_NODE_FILE = 4;", java)
        self.assertIn('DESCRIPTOR = "vendor.oplus.hardware.touch.IOplusTouch"', java)

    def test_signature_change_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump({"touchWriteNodeFile": "(ILjava/lang/String;)I"}))

    def test_oneway_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump(oneway=("touchWriteNodeFile",)))

    def test_other_version_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump(version="3"))


if __name__ == "__main__":
    unittest.main()
