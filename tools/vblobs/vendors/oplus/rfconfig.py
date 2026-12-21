# SPDX-License-Identifier: Apache-2.0
"""rfconfig: the stock RF-exposure (SAR) contract for devices/<dev>/rfexposure.

On stock, OnePlus's subsystem service (system_ext/framework/
vendor-subsystem-service.jar, hosted by the SubsystemApp) tells the modem the
SAR state over the vendor's stable-AIDL HALs
vendor.oplus.hardware.subsys_interface.subsys_radio.ISubsysRadio/slot1|2 and
...subsys.ISubsys/default. VibeOS talks to the same HALs from its own app with
hand-written marshalling. This step writes the facts that marshalling relies
on, read from the stock jar's generated AIDL stubs, into a Java file:
descriptors, frozen versions and hashes, transaction codes, and it refuses to
write anything if a method's signature or the SubsysResponseInfo layout is not
the one the app's code assumes.

Step:
  rfconfig   needs the stock images (vos stock unpack) and dexdump (built)
"""

import hashlib
import os
import re
import subprocess
import tempfile

from ...config import Device, tool

JAR = "/framework/vendor-subsystem-service.jar"
PKG = "vendor.oplus.hardware.subsys_interface"
OUT = ("rfexposure", "src", "org", "vibeos", "rfexposure", "SubsysContract.java")

# interface -> {method: the proxy signature the app's marshalling assumes}
INFO = f"L{PKG.replace('.', '/')}/subsys/SubsysResponseInfo;"
MCC_INFO = f"L{PKG.replace('.', '/')}/subsys_radio/MccChangeIndInfo;"
RADIO = f"L{PKG.replace('.', '/')}/subsys_radio/"
SUBSYS = f"L{PKG.replace('.', '/')}/subsys/"
METHODS = {
    "subsys_radio.ISubsysRadio": {
        "setCallback": f"({RADIO}ISubsysRadioResponse;{RADIO}ISubsysRadioIndication;)V",
        "getMsimSubModeState": "(I)V",
        "getSarDsiState": "(I)V",
        "getSarRegionCode": "(I)V",
        "getSimCardType": "(I)V",
        "setRtSarMode": "(II)V",
        "setSarControlState": "(II)V",
        "setSarState": "(III)V",
    },
    "subsys_radio.ISubsysRadioResponse": {
        "getMsimSubModeStateResponse": f"({INFO}II)V",
        "getSarDsiStateResponse": f"({INFO}I)V",
        "getSarRegionCodeResponse": f"({INFO}I)V",
        "getSimCardTypeResponse": f"({INFO}B)V",
        "setRtSarModeResponse": f"({INFO})V",
        "setSarControlStateResponse": f"({INFO})V",
        "setSarStateResponse": f"({INFO})V",
    },
    "subsys_radio.ISubsysRadioIndication": {
        "radioStateChanged": "(II)V",
        "radioMsimSubModeInd": "(III)V",
        "radioMccChangeInd": f"(I{MCC_INFO})V",
    },
    "subsys.ISubsys": {
        "setCallback": f"({SUBSYS}ISubsysResponse;{SUBSYS}ISubsysIndication;)V",
        "getSwtpStatus": "(I)V",
    },
    "subsys.ISubsysResponse": {
        "getSwtpStatusResponse": f"({INFO}B)V",
    },
    "subsys.ISubsysIndication": {
        "swtpStatusChanged": "(IB)V",
    },
}
# Synchronous calls (flags 0, a reply parcel); every other method above is oneway.
SYNC = {("subsys_radio.ISubsysRadio", "setCallback"), ("subsys.ISubsys", "setCallback")}


def _classes(dump: str) -> dict[str, str]:
    """dexdump text -> {class descriptor: its block}."""
    out = {}
    for blk in dump.split("Class #")[1:]:
        m = re.search(r"Class descriptor\s*: '([^']+)'", blk)
        if m:
            out[m.group(1)] = blk
    return out


def _static(blk: str, name: str) -> str | None:
    m = re.search(rf"name\s*: '{name}'\s*\n\s*type\s*: '[^']+'\s*\n\s*access[^\n]*\n\s*value\s*: ([^\n]+)", blk)
    return m.group(1).strip() if m else None


def _codes(blk: str) -> dict[str, int]:
    return {n: int(v) for n, v in re.findall(
        r"name\s*: 'TRANSACTION_(\w+)'\s*\n\s*type\s*: 'I'\s*\n\s*access[^\n]*\n\s*value\s*: (\d+)", blk)}


def _method(blk: str, cls: str, name: str) -> tuple[str, str] | None:
    """(signature, disassembly) of cls.name from a -d dump block."""
    pat = re.escape(cls) + r"\." + re.escape(name) + r":(\([^)]*\)\S+)"
    m = re.search(r"\|\[[0-9a-f]+\] " + pat + r"\n(.*?)(?:\n\s*\n|\Z)", blk, re.S)
    return (m.group(1), m.group(2)) if m else None


def _flags(dis: str) -> int | None:
    """The flags argument of the proxy's IBinder.transact: the value last loaded into
    its last register before the call."""
    m = re.search(r"invoke-interface \{[^}]*?(v\d+)\}, Landroid/os/IBinder;\.transact:", dis)
    if not m:
        return None
    loads = re.findall(rf"const(?:/4|/16)? {m.group(1)}, #int (-?\d+)", dis[:m.start()])
    return int(loads[-1]) if loads else None


def contract(dump: str) -> dict:
    """Parse a `dexdump -d` of the stock jar into the contract, or raise SystemExit."""
    cls = _classes(dump)
    out = {}
    for iface, methods in METHODS.items():
        dotted = f"{PKG}.{iface}"
        path = "L" + dotted.replace(".", "/")
        main, stub, proxy = cls.get(path + ";"), cls.get(path + "$Stub;"), cls.get(path + "$Stub$Proxy;")
        if not (main and stub and proxy):
            raise SystemExit(f"rfconfig: {dotted}: stub classes not in the jar")
        if '"' + dotted.replace(".", "$") + '"' not in dump:
            raise SystemExit(f"rfconfig: {dotted}: descriptor string not found")
        version, hsh = _static(main, "VERSION"), _static(main, "HASH")
        if version is None or hsh is None or not re.fullmatch(r'"[0-9a-f]{40}"', hsh):
            raise SystemExit(f"rfconfig: {dotted}: no frozen VERSION/HASH")
        codes = _codes(stub)
        entry = {"descriptor": dotted, "version": int(version), "hash": hsh.strip('"'), "codes": {}}
        for name, want in methods.items():
            if name not in codes:
                raise SystemExit(f"rfconfig: {dotted}.{name}: no transaction code")
            got = _method(proxy, dotted + "$Stub$Proxy", name)
            if got is None or got[0] != want:
                raise SystemExit(f"rfconfig: {dotted}.{name}: signature {got and got[0]}, expected {want}")
            oneway = _flags(got[1]) == 1
            sync = (iface, name) in SYNC
            if oneway == sync or ("readException" in got[1]) != sync:
                raise SystemExit(f"rfconfig: {dotted}.{name}: expected {'sync' if sync else 'oneway'}")
            entry["codes"][name] = codes[name]
        out[iface] = entry
    info = cls.get(INFO)
    rd = info and _method(info, f"{PKG}.subsys.SubsysResponseInfo", "readFromParcel")
    order = re.findall(r"iput v\d+, v\d+, L[^;]+/SubsysResponseInfo;\.(\w+):I", rd[1]) if rd else []
    if order != ["type", "serial", "error"]:
        raise SystemExit(f"rfconfig: SubsysResponseInfo field order {order}, expected type, serial, error")
    mcc = cls.get(MCC_INFO)
    mrd = mcc and _method(mcc, f"{PKG}.subsys_radio.MccChangeIndInfo", "readFromParcel")
    morder = re.findall(r"iput v\d+, v\d+, L[^;]+/MccChangeIndInfo;\.(\w+):I", mrd[1]) if mrd else []
    if morder != ["mcc", "roaming"]:
        raise SystemExit(f"rfconfig: MccChangeIndInfo field order {morder}, expected mcc, roaming")
    return out


def render(build: str, jar_sha: str, c: dict) -> str:
    L = ["// SPDX-License-Identifier: Apache-2.0",
         f"// Generated by vblobs rfconfig from {build}, {JAR.lstrip('/')}",
         f"// (system_ext, sha256 {jar_sha}). Do not edit.",
         "// The stock AIDL stubs' facts this app's hand-written marshalling relies on;",
         "// the generator checked the method signatures, the oneway/sync split and the",
         "// SubsysResponseInfo layout (size, type, serial, error) it assumes.",
         "package org.vibeos.rfexposure;",
         "",
         "final class SubsysContract {",
         "    private SubsysContract() {}",
         ""]
    for iface, e in c.items():
        name = iface.split(".")[-1]
        L.append(f"    static final class {name} {{")
        L.append(f'        static final String DESCRIPTOR = "{e["descriptor"]}";')
        L.append(f"        static final int VERSION = {e['version']};")
        L.append(f'        static final String HASH = "{e["hash"]}";')
        for m, code in e["codes"].items():
            L.append(f"        static final int {_const(m)} = {code};")
        L.append("    }")
        L.append("")
    L[-1:] = ["}"]
    return "\n".join(L) + "\n"


def _const(m: str) -> str:
    return "TX_" + re.sub(r"(?<!^)(?=[A-Z])", "_", m).upper()


def rfconfig(dev: Device) -> bool:
    img = dev.path("unpacked", "IMAGES", "system_ext.img")
    with tempfile.TemporaryDirectory() as tmp:
        jar = os.path.join(tmp, "s.jar")
        r = subprocess.run([tool("fsck.erofs"), f"--extract={jar}", f"--path={JAR}", "--no-preserve", img],
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if r.returncode != 0 or not os.path.isfile(jar):
            print(f"rfconfig: cannot read {JAR} from stock system_ext.img")
            return False
        with open(jar, "rb") as f:
            sha = hashlib.sha256(f.read()).hexdigest()
        dump = subprocess.run([tool("dexdump"), "-d", jar], check=True, capture_output=True,
                              text=True, errors="replace").stdout
    c = contract(dump)
    # The vendor side must serve the same frozen versions: its NDK libraries carry the hashes.
    with tempfile.TemporaryDirectory() as tmp:
        for iface, part in (("subsys_radio.ISubsysRadio", "odm"), ("subsys.ISubsys", "odm")):
            e = c[iface]
            lib = f"/lib64/vendor.oplus.hardware.{iface.split('.')[0]}-V{e['version']}-ndk.so"
            got = os.path.join(tmp, os.path.basename(lib))
            subprocess.run([tool("fsck.erofs"), f"--extract={got}", f"--path={lib}", "--no-preserve",
                            dev.path("unpacked", "IMAGES", f"{part}.img")],
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            if not os.path.isfile(got) or e["hash"].encode() not in open(got, "rb").read():
                print(f"rfconfig: {part}{lib} missing or without hash {e['hash']}")
                return False
    out = os.path.join(dev.dir, *OUT)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w") as f:
        f.write(render(dev.build, sha, c))
    for iface, e in c.items():
        print(f"rfconfig: {e['descriptor']} V{e['version']} {e['hash'][:12]}... {e['codes']}")
    print(f"rfconfig: wrote {os.path.relpath(out, dev.dir)}")
    return True
