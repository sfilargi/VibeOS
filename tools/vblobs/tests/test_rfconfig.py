# SPDX-License-Identifier: Apache-2.0
import unittest

from vblobs.vendors.oplus import rfconfig
from vblobs.vendors.oplus.rfconfig import METHODS, PKG, SYNC, _flags, contract, render


def _field(name, typ, value):
    return (f"    #0              : (in Lx;)\n      name          : '{name}'\n"
            f"      type          : '{typ}'\n      access        : 0x0019 (PUBLIC STATIC FINAL)\n"
            f"      value         : {value}\n")


def _proxy_method(cls, name, sig, code, sync):
    flags = 0 if sync else 1
    body = [f"|0000: invoke-virtual {{v0, v1}}, Landroid/os/Parcel;.writeInterfaceToken:(Ljava/lang/String;)V",
            f"|0003: const/4 v3, #int {flags} // #{flags}",
            f"|0004: const/16 v4, #int {code} // #{code:x}",
            "|0006: invoke-interface {v1, v4, v0, v2, v3}, Landroid/os/IBinder;.transact:(ILandroid/os/Parcel;Landroid/os/Parcel;I)Z // method@003c"]
    if sync:
        body.append("|0009: invoke-virtual {v2}, Landroid/os/Parcel;.readException:()V // method@0050")
    return f"0000:                                        |[000000] {cls}.{name}:{sig}\n" + "\n".join(body) + "\n\n"


def _dump(override=None, info_order=("type", "serial", "error"), mcc_order=("mcc", "roaming")):
    parts = []
    for iface, methods in METHODS.items():
        dotted = f"{PKG}.{iface}"
        path = "L" + dotted.replace(".", "/")
        parts.append(f"Class #0 header:\n  Class descriptor  : '{path};'\n"
                     + _field("HASH", "Ljava/lang/String;", '"' + "a" * 40 + '"')
                     + _field("VERSION", "I", "2")
                     + f'const-string v0, "{dotted.replace(".", "$")}"\n')
        stub = f"Class #1 header:\n  Class descriptor  : '{path}$Stub;'\n"
        proxy = f"Class #2 header:\n  Class descriptor  : '{path}$Stub$Proxy;'\n"
        for i, (name, sig) in enumerate(methods.items(), 1):
            code = 40 + i
            stub += _field(f"TRANSACTION_{name}", "I", str(code))
            sig = (override or {}).get((iface, name), sig)
            proxy += _proxy_method(f"{dotted}$Stub$Proxy", name, sig, code, (iface, name) in SYNC)
        parts += [stub, proxy]
    info = f"{PKG}.subsys.SubsysResponseInfo"
    lines = "\n".join(f"|00{i}0: iput v2, v6, L{info.replace('.', '/')};.{f}:I // field@049e"
                      for i, f in enumerate(info_order))
    parts.append(f"Class #3 header:\n  Class descriptor  : 'L{info.replace('.', '/')};'\n"
                 f"0000:                                        |[000000] {info}.readFromParcel:(Landroid/os/Parcel;)V\n"
                 f"{lines}\n\n")
    mcc = f"{PKG}.subsys_radio.MccChangeIndInfo"
    mlines = "\n".join(f"|00{i}0: iput v2, v6, L{mcc.replace('.', '/')};.{f}:I // field@09b4"
                       for i, f in enumerate(mcc_order))
    parts.append(f"Class #4 header:\n  Class descriptor  : 'L{mcc.replace('.', '/')};'\n"
                 f"0000:                                        |[000000] {mcc}.readFromParcel:(Landroid/os/Parcel;)V\n"
                 f"{mlines}\n\n")
    return "".join(parts)


class RfConfig(unittest.TestCase):
    def test_contract(self):
        c = contract(_dump())
        radio = c["subsys_radio.ISubsysRadio"]
        self.assertEqual(radio["descriptor"], f"{PKG}.subsys_radio.ISubsysRadio")
        self.assertEqual(radio["version"], 2)
        self.assertEqual(radio["codes"]["setCallback"], 41)
        self.assertEqual(radio["codes"]["getMsimSubModeState"], 42)
        self.assertEqual(radio["codes"]["getSarDsiState"], 43)
        self.assertIn("setSarState", radio["codes"])
        self.assertIn("setSarControlState", radio["codes"])
        self.assertIn("setRtSarMode", radio["codes"])
        resp = c["subsys_radio.ISubsysRadioResponse"]
        self.assertIn("getMsimSubModeStateResponse", resp["codes"])
        ind = c["subsys_radio.ISubsysRadioIndication"]
        self.assertIn("radioStateChanged", ind["codes"])
        self.assertIn("radioMsimSubModeInd", ind["codes"])
        self.assertIn("radioMccChangeInd", ind["codes"])
        java = render("B", "0" * 64, c)
        self.assertIn("static final int TX_GET_MSIM_SUB_MODE_STATE = 42;", java)
        self.assertIn("static final int TX_GET_SAR_DSI_STATE = 43;", java)
        self.assertIn("static final int TX_GET_MSIM_SUB_MODE_STATE_RESPONSE =", java)
        self.assertIn("static final int TX_RADIO_MSIM_SUB_MODE_IND =", java)
        self.assertIn("static final int TX_SET_SAR_STATE =", java)
        self.assertIn('DESCRIPTOR = "vendor.oplus.hardware.subsys_interface.subsys.ISubsys";', java)

    def test_signature_change_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump({("subsys_radio.ISubsysRadio", "getSarDsiState"): "(II)V"}))

    def test_info_layout_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump(info_order=("serial", "type", "error")))

    def test_mcc_info_layout_refused(self):
        with self.assertRaises(SystemExit):
            contract(_dump(mcc_order=("roaming", "mcc")))

    def test_flags(self):
        oneway = _proxy_method("C", "m", "(I)V", 1, False)
        self.assertEqual(_flags(oneway), 1)
        # code and flags in the same register (stock's getSwtpStatus: code 1, oneway)
        same = ("|0013: const/4 v3, #int 1 // #1\n"
                "|0014: invoke-interface {v1, v3, v0, v2, v3}, Landroid/os/IBinder;.transact:(ILandroid/os/Parcel;Landroid/os/Parcel;I)Z\n")
        self.assertEqual(_flags(same), 1)
        sync = _proxy_method("C", "m", "(I)V", 81, True)
        self.assertEqual(_flags(sync), 0)

    def test_const_names(self):
        self.assertEqual(rfconfig._const("getSarDsiStateResponse"), "TX_GET_SAR_DSI_STATE_RESPONSE")


if __name__ == "__main__":
    unittest.main()
