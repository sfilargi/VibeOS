# SPDX-License-Identifier: Apache-2.0
"""touchconfig: the stock HAL contracts for devices/<dev>/touch (tap to wake, panel seed).

On stock, system_server (oplus-services.jar, ColorTouchNodeManagerService) turns
the panel's screen-off gesture mode on by writing node 1 (double_tap_enable) of
the vendor's stable-AIDL HAL vendor.oplus.hardware.touch.IOplusTouch/default with
touchWriteNodeFile(device, node, value), and stock SurfaceFlinger sets the panel's
colour register set ("seed", feature 4) for the colour mode through
vendor.oplus.hardware.displaypanelfeature.IDisplayPanelFeature/default. VibeOS
does both from its own app with hand-written marshalling. This step writes what
that marshalling relies on, read from the stock Java stubs (HALS below), into
Java files: descriptor, frozen version and hash, transaction codes. It refuses
to write anything if a method's signature, its Parcel calls or its sync/oneway
kind is not the one the app's code assumes, or if the vendor NDK library does
not carry the same hash.

Step:
  touchconfig   needs the stock images (vos stock unpack) and dexdump (built)
"""

import hashlib
import os
import re
import subprocess
import tempfile

from ...config import Device, tool
from .rfconfig import _classes, _codes, _flags, _method, _static

# The HALs devices/<dev>/touch talks to, each with what its hand-written marshalling
# relies on: the stock stub's jar (image, path), the vendor NDK library that must
# carry the same frozen hash, and per method the proxy signature and the Parcel
# calls the proxy makes, in order (all synchronous).
HALS = {
    "touch": {
        "descriptor": "vendor.oplus.hardware.touch.IOplusTouch",
        "version": 2,
        "jar": ("system_ext.img", "/framework/vendor.oplus.hardware.touch-V2-java.jar"),
        "ndk": ("odm.img", "/lib64/vendor.oplus.hardware.touch-V2-ndk.so"),
        "class": "TouchContract",
        "methods": {
            "isTouchNodeSupport": ("(II)I",
                                   ["writeInterfaceToken", "writeInt", "writeInt",
                                    "readException", "readInt"]),
            "touchWriteNodeFile": ("(IILjava/lang/String;)I",
                                   ["writeInterfaceToken", "writeInt", "writeInt", "writeString",
                                    "readException", "readInt"]),
            "touchReadNodeFile": ("(II)Ljava/lang/String;",
                                  ["writeInterfaceToken", "writeInt", "writeInt",
                                   "readException", "readString"]),
        },
    },
    # The panel's DDIC colour register set ("seed"), which stock SurfaceFlinger
    # sets per colour mode; the stub is in stock services.jar.
    "panel": {
        "descriptor": "vendor.oplus.hardware.displaypanelfeature.IDisplayPanelFeature",
        "version": 1,
        "jar": ("system.img", "/system/framework/services.jar"),
        "ndk": ("odm.img", "/lib64/vendor.oplus.hardware.displaypanelfeature-V1-ndk.so"),
        "class": "PanelContract",
        "methods": {
            "getDisplayPanelFeatureValue": ("(I[I)I",
                                            ["writeInterfaceToken", "writeInt", "writeInt",
                                             "readException", "readInt", "readIntArray"]),
            "setDisplayPanelFeatureValue": ("(I[I)I",
                                            ["writeInterfaceToken", "writeInt", "writeIntArray",
                                             "readException", "readInt"]),
        },
    },
}
PACKAGE = "org.vibeos.macan.touch"
OUT_DIR = ("touch", "src", "org", "vibeos", "macan", "touch")


def _parcel_calls(dis: str) -> list[str]:
    """The Parcel methods a proxy method calls, in order, without obtain/recycle."""
    return [m for m in re.findall(r"Landroid/os/Parcel;\.(\w+):", dis) if m not in ("obtain", "recycle")]


def contract(dump: str, spec: dict) -> dict:
    """Parse a `dexdump -d` of the stock stub jar into the contract, or raise SystemExit."""
    desc = spec["descriptor"]
    cls = _classes(dump)
    path = "L" + desc.replace(".", "/")
    main, stub, proxy = cls.get(path + ";"), cls.get(path + "$Stub;"), cls.get(path + "$Stub$Proxy;")
    if not (main and stub and proxy):
        raise SystemExit(f"touchconfig: {desc}: stub classes not in the jar")
    if '"' + desc.replace(".", "$") + '"' not in main:
        raise SystemExit(f"touchconfig: {desc}: descriptor string not found")
    version, hsh = _static(main, "VERSION"), _static(main, "HASH")
    if version is None or hsh is None or not re.fullmatch(r'"[0-9a-f]{40}"', hsh):
        raise SystemExit(f"touchconfig: {desc}: no frozen VERSION/HASH")
    if int(version) != spec["version"]:
        raise SystemExit(f"touchconfig: {desc}: VERSION {version}, expected {spec['version']}")
    codes = _codes(stub)
    out = {"descriptor": desc, "version": int(version), "hash": hsh.strip('"'), "codes": {}}
    for name, (want, calls) in spec["methods"].items():
        if name not in codes:
            raise SystemExit(f"touchconfig: {desc}.{name}: no transaction code")
        got = _method(proxy, desc + "$Stub$Proxy", name)
        if got is None or got[0] != want:
            raise SystemExit(f"touchconfig: {desc}.{name}: signature {got and got[0]}, expected {want}")
        if _flags(got[1]) != 0:
            raise SystemExit(f"touchconfig: {desc}.{name}: expected a synchronous call")
        if _parcel_calls(got[1]) != calls:
            raise SystemExit(f"touchconfig: {desc}.{name}: marshalling {_parcel_calls(got[1])}, expected {calls}")
        out["codes"][name] = codes[name]
    return out


def render(build: str, spec: dict, jar_sha: str, c: dict) -> str:
    img, jar = spec["jar"]
    L = ["// SPDX-License-Identifier: Apache-2.0",
         f"// Generated by vblobs touchconfig from {build}, {img}:{jar}",
         f"// (sha256 {jar_sha}). Do not edit.",
         "// The stock AIDL stub's facts this app's hand-written marshalling relies on; the",
         "// generator checked each method's signature, Parcel calls and that it is synchronous.",
         f"package {PACKAGE};",
         "",
         f"final class {spec['class']} {{",
         f"    private {spec['class']}() {{}}",
         "",
         f'    static final String DESCRIPTOR = "{c["descriptor"]}";',
         f"    static final int VERSION = {c['version']};",
         f'    static final String HASH = "{c["hash"]}";']
    for m, code in c["codes"].items():
        L.append(f"    static final int TX_{re.sub(r'(?<!^)(?=[A-Z])', '_', m).upper()} = {code};")
    L.append("}")
    return "\n".join(L) + "\n"


def _extract(img: str, path: str, dest: str) -> bool:
    r = subprocess.run([tool("fsck.erofs"), f"--extract={dest}", f"--path={path}", "--no-preserve", img],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return r.returncode == 0 and os.path.isfile(dest)


def touchconfig(dev: Device) -> bool:
    for key, spec in HALS.items():
        with tempfile.TemporaryDirectory() as tmp:
            img, path = spec["jar"]
            jar = os.path.join(tmp, "t.jar")
            if not _extract(dev.path("unpacked", "IMAGES", img), path, jar):
                print(f"touchconfig: cannot read {path} from stock {img}")
                return False
            with open(jar, "rb") as f:
                sha = hashlib.sha256(f.read()).hexdigest()
            dump = subprocess.run([tool("dexdump"), "-d", jar], check=True, capture_output=True,
                                  text=True, errors="replace").stdout
            c = contract(dump, spec)
            del dump
            # The vendor side must serve the same frozen version: its NDK library carries the hash.
            img, path = spec["ndk"]
            ndk = os.path.join(tmp, "ndk.so")
            if not _extract(dev.path("unpacked", "IMAGES", img), path, ndk) \
                    or c["hash"].encode() not in open(ndk, "rb").read():
                print(f"touchconfig: {img}:{path} missing or without hash {c['hash']}")
                return False
        out = os.path.join(dev.dir, *OUT_DIR, spec["class"] + ".java")
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with open(out, "w") as f:
            f.write(render(dev.build, spec, sha, c))
        print(f"touchconfig: {c['descriptor']} V{c['version']} {c['hash'][:12]}... {c['codes']}")
        print(f"touchconfig: wrote {os.path.relpath(out, dev.dir)}")
    return True
