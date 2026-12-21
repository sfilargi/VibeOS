# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.vendors.oplus.touchconfig import HALS, contract, render
from vblobs.tests.test_rfconfig import _field

TOUCH, PANEL = HALS["touch"], HALS["panel"]
CODES = {"isTouchNodeSupport": 2, "touchWriteNodeFile": 4, "touchReadNodeFile": 3,
         "getDisplayPanelFeatureValue": 1, "setDisplayPanelFeatureValue": 2}


def _proxy(cls, name, sig, code, flags, calls):
    body = [f"|0000: const/4 v3, #int {flags} // #{flags}",
            f"|0001: const/16 v4, #int {code} // #{code:x}"]
    pre = [c for c in calls if not c.startswith("read")]
    post = [c for c in calls if c.startswith("read")]
    body += [f"|0002: invoke-virtual {{v0}}, Landroid/os/Parcel;.{c}:()V // method@0050" for c in pre]
    body.append("|0006: invoke-interface {v1, v4, v0, v2, v3}, Landroid/os/IBinder;.transact:"
                "(ILandroid/os/Parcel;Landroid/os/Parcel;I)Z // method@003c")
    body += [f"|0009: invoke-virtual {{v2}}, Landroid/os/Parcel;.{c}:()V // method@0050" for c in post]
    body.append("|000c: invoke-virtual {v2}, Landroid/os/Parcel;.recycle:()V // method@0051")
    return f"0000:                                        |[000000] {cls}.{name}:{sig}\n" + "\n".join(body) + "\n\n"


def _dump(spec, sig=None, flags=None, calls=None, version=None, hsh="b" * 40, drop_code=None,
          descriptor=True):
    desc = spec["descriptor"]
    path = "L" + desc.replace(".", "/")
    main = (f"Class #0 header:\n  Class descriptor  : '{path};'\n"
            + _field("HASH", "Ljava/lang/String;", '"' + hsh + '"')
            + _field("VERSION", "I", str(version or spec["version"]))
            + (f'const-string v0, "{desc.replace(".", "$")}"\n' if descriptor else ""))
    stub = f"Class #1 header:\n  Class descriptor  : '{path}$Stub;'\n"
    proxy = f"Class #2 header:\n  Class descriptor  : '{path}$Stub$Proxy;'\n"
    for name, (s, c) in spec["methods"].items():
        if name != drop_code:
            stub += _field(f"TRANSACTION_{name}", "I", str(CODES[name]))
        proxy += _proxy(f"{desc}$Stub$Proxy", name, (sig or {}).get(name, s), CODES[name],
                        (flags or {}).get(name, 0), (calls or {}).get(name, c))
    return main + stub + proxy


class TouchConfig(unittest.TestCase):
    def test_contracts(self):
        for spec in (TOUCH, PANEL):
            c = contract(_dump(spec), spec)
            self.assertEqual((c["version"], c["hash"]), (spec["version"], "b" * 40))
            self.assertEqual(c["codes"], {m: CODES[m] for m in spec["methods"]})
        java = render("B", TOUCH, "0" * 64, contract(_dump(TOUCH), TOUCH))
        self.assertIn("static final int TX_TOUCH_WRITE_NODE_FILE = 4;", java)
        self.assertIn('DESCRIPTOR = "vendor.oplus.hardware.touch.IOplusTouch"', java)
        self.assertIn("final class TouchContract {", java)
        java = render("B", PANEL, "0" * 64, contract(_dump(PANEL), PANEL))
        self.assertIn("static final int TX_SET_DISPLAY_PANEL_FEATURE_VALUE = 2;", java)
        self.assertIn("final class PanelContract {", java)

    def _refused(self, spec, **kw):
        with self.assertRaises(SystemExit):
            contract(_dump(spec, **kw), spec)

    def test_signature_change_refused(self):
        self._refused(TOUCH, sig={"touchWriteNodeFile": "(ILjava/lang/String;)I"})

    def test_oneway_refused(self):
        # Only the transact flag changes; the Parcel calls stay those of a sync call.
        self._refused(TOUCH, flags={"touchWriteNodeFile": 1})

    def test_marshalling_change_refused(self):
        self._refused(PANEL, calls={"setDisplayPanelFeatureValue":
                                    ["writeInterfaceToken", "writeInt", "writeInt", "readException", "readInt"]})

    def test_other_version_refused(self):
        self._refused(TOUCH, version=3)

    def test_missing_code_refused(self):
        self._refused(PANEL, drop_code="getDisplayPanelFeatureValue")

    def test_bad_hash_refused(self):
        self._refused(TOUCH, hsh="notahash")

    def test_missing_descriptor_refused(self):
        self._refused(TOUCH, descriptor=False)


if __name__ == "__main__":
    unittest.main()
