# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.vendors.oplus.chargerconfig import SPEC, contract, render
from vblobs.tests.test_rfconfig import _field
from vblobs.tests.test_touchconfig import _proxy

# The stock V12 codes (spec H.3), as FIRST_CALL_TRANSACTION + method index.
CODES = {"getBmsHeatingStatus": 16, "getChgConfig": 128, "getPsyBatteryNotify": 32,
         "getPsyOtgOnline": 43, "getPsyOtgSwitch": 44, "getUIsohValue": 58,
         "setChargerCycle": 84, "setChgConfig": 127, "setCustomSelectChgMode": 88,
         "setPsyOtgSwitch": 91, "setPsySlowChgEn": 119, "setSmartCoolDown": 95}


def _dump(sig=None, flags=None, calls=None, version=12, hsh="c" * 40, drop_code=None):
    desc = SPEC["descriptor"]
    path = "L" + desc.replace(".", "/")
    main = (f"Class #0 header:\n  Class descriptor  : '{path};'\n"
            + _field("HASH", "Ljava/lang/String;", '"' + hsh + '"')
            + _field("VERSION", "I", str(version))
            + f'const-string v0, "{desc.replace(".", "$")}"\n')
    stub = f"Class #1 header:\n  Class descriptor  : '{path}$Stub;'\n"
    proxy = f"Class #2 header:\n  Class descriptor  : '{path}$Stub$Proxy;'\n"
    for name, (s, c) in SPEC["methods"].items():
        if name != drop_code:
            stub += _field(f"TRANSACTION_{name}", "I", str(CODES[name]))
        proxy += _proxy(f"{desc}$Stub$Proxy", name, (sig or {}).get(name, s), CODES[name],
                        (flags or {}).get(name, 0), (calls or {}).get(name, c))
    return main + stub + proxy


class ChargerConfig(unittest.TestCase):
    def test_contract(self):
        c = contract(_dump())
        self.assertEqual((c["version"], c["hash"]), (12, "c" * 40))
        self.assertEqual(c["codes"], CODES)
        java = render("B", "0" * 64, c)
        self.assertIn("package org.vibeos.macan.charging;", java)
        self.assertIn("final class ChargerContract {", java)
        self.assertIn('DESCRIPTOR = "vendor.oplus.hardware.charger.ICharger"', java)
        self.assertIn("static final int TX_SET_CHG_CONFIG = 127;", java)
        self.assertIn("static final int TX_GET_CHG_CONFIG = 128;", java)
        self.assertIn("static final int TX_SET_PSY_OTG_SWITCH = 91;", java)
        self.assertIn("static final int TX_SET_SMART_COOL_DOWN = 95;", java)
        # Sorted by code, so a review of the generated file reads like the HAL's order.
        self.assertLess(java.index("= 16;"), java.index("= 128;"))

    def _refused(self, **kw):
        with self.assertRaises(SystemExit) as e:
            contract(_dump(**kw))
        self.assertIn("chargerconfig:", str(e.exception))

    def test_signature_change_refused(self):
        self._refused(sig={"setChgConfig": "(ILjava/lang/String;)I"})

    def test_boolean_as_int_refused(self):
        # An older AIDL compiler writes a boolean as writeInt; the app writes writeBoolean.
        self._refused(calls={"setCustomSelectChgMode": ["writeInterfaceToken", "writeInt", "writeInt",
                                                        "readException", "readInt"]})

    def test_oneway_refused(self):
        self._refused(flags={"setPsyOtgSwitch": 1})

    def test_other_version_refused(self):
        self._refused(version=11)

    def test_missing_code_refused(self):
        self._refused(drop_code="getChgConfig")

    def test_bad_hash_refused(self):
        self._refused(hsh="nothash")


if __name__ == "__main__":
    unittest.main()
