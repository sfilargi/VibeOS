# SPDX-License-Identifier: Apache-2.0
"""overlays: the stock device configuration, as source overlays we build and sign.

Stock keeps the device's framework configuration (brightness curve, doze/AOD,
5G and Wi-Fi capability flags, NFC antenna, the IMS and IWLAN package names,
...) in static RRO packages on the product and my_product partitions, which
VibeOS replaces. Stock's overlay APKs are signed with OnePlus's platform key, so
we regenerate them as source: the values are read out of the verified stock
APKs with aapt2 and written as res/values XML, one overlay per target package,
built and signed like the rest of the system.

Which keys are carried is explicit: devices/<dev>/overlay-keys.txt lists every
stock key as `accept` or `deny <reason>`. The step fails when a listed key is
gone from stock or a stock key is in neither list, so a stock update cannot
change configuration unnoticed. Pseudo-locale values (en-XA, ar-XB) are
dropped; carrier-qualified (mcc/mnc) values are kept.

Step:
  overlays   write devices/<dev>/overlay/<Name>/ (Android.bp, manifest, res/)
"""

import os
import re
import shutil
import subprocess
import tempfile
from xml.sax.saxutils import escape

from .config import Device, tool

# (image, path in it). Later sources win for the same key (my_product is the
# project-specific layer on stock); conflicts are printed.
SOURCES = [
    ("product", "/overlay/FrameworksResCommon_Sys.apk"),
    ("product", "/overlay/FrameworksResNonModem_Sys.apk"),
    ("product", "/overlay/TelephonyResCommon_Sys.apk"),
    ("product", "/overlay/WifiResCommon_Sys.apk"),
    ("product", "/overlay/NfcResCommon_Sys.apk"),
    ("product", "/overlay/UwbResCommon_Sys.apk"),
    ("product", "/overlay/TelecommResCommon_Sys.apk"),
    ("product", "/overlay/SystemUIResCommon_Sys.apk"),
    ("product", "/overlay/NcmTetheringResCommon_Sys.apk"),
    ("my_product", "/overlay/android_framework_res_overlay.display.product.24851.apk"),
    ("my_product", "/overlay/framework_res_overlay.network.24877.apk"),
    ("my_product", "/overlay/android_framework_res_rro_export_oneplus.apk"),
    ("my_product", "/overlay/com.android.SystemUIResOverlay.24877.apk"),
]

# target package -> our overlay module name
NAMES = {
    "android": "VibeOSMacanFrameworkRes",
    "com.android.phone": "VibeOSMacanTeleServiceRes",
    "com.android.wifi.resources": "VibeOSMacanWifiRes",
    "com.android.nfc": "VibeOSMacanNfcRes",
    "com.android.uwb.resources": "VibeOSMacanUwbRes",
    "com.android.server.telecom.resources": "VibeOSMacanTelecomRes",
    "com.android.systemui": "VibeOSMacanSystemUIRes",
    "com.android.networkstack.tethering": "VibeOSMacanTetheringRes",
}

PSEUDO = re.compile(r"(^|-)(en-rXA|ar-rXB)(-|$)")
RES = re.compile(r"^\s+resource 0x[0-9a-f]+ (\w+)/(\S+)")
VAL = re.compile(r"^\s+\(([^)]*)\) (.*)$")


def _extract(img: str, path: str, dest: str) -> None:
    subprocess.run([tool("fsck.erofs"), f"--extract={dest}", f"--path={path}", "--no-preserve", img],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def parse_dump(text: str) -> dict[str, dict[str, str]]:
    """aapt2 `dump resources` -> {type/name: {config: raw value}}. Array values
    are joined into one string (the `[...]` block)."""
    out, cur, cfg = {}, None, None
    lines = text.splitlines()
    i = 0
    while i < len(lines):
        l = lines[i]
        m = RES.match(l)
        if m:
            cur = f"{m.group(1)}/{m.group(2)}"
            out[cur] = {}
            i += 1
            continue
        m = VAL.match(l)
        if m and cur:
            cfg, val = m.group(1), m.group(2)
            if val.startswith("(array)"):
                block = []
                i += 1
                while i < len(lines):
                    block.append(lines[i].strip())
                    i += 1
                    if block[-1].endswith("]"):
                        break
                out[cur][cfg] = " ".join(block)
                continue
            out[cur][cfg] = val
        i += 1
    return out


def _items(block: str) -> list[str]:
    """`[1, 2]` or `["a", "b"]` -> raw items (strings keep their quotes)."""
    inner = block.strip()[1:-1]
    items, cur, q = [], "", False
    for ch in inner:
        if ch == '"':
            q = not q
        if ch == "," and not q:
            items.append(cur.strip())
            cur = ""
        else:
            cur += ch
    if cur.strip():
        items.append(cur.strip())
    return items


def _str(raw: str) -> str:
    s = raw[1:-1] if raw.startswith('"') and raw.endswith('"') else raw
    # Android resource strings: a backslash escapes, quotes delimit.
    s = escape(s.replace("\\", "\\\\").replace('"', '\\"')).replace("'", "\\'")
    if s != s.strip() or s.startswith("@") or s.startswith("?"):
        s = '"' + s + '"'
    return s


def value_xml(rtype: str, name: str, raw: str) -> str:
    if rtype == "array":
        items = _items(raw)
        if items and all(i.startswith('"') for i in items):
            if not all(re.fullmatch(r'"[^"]*"', i) for i in items):
                raise SystemExit(f"vblobs: array {name} has a quote inside an item: {raw[:80]}")
            body = "".join(f"\n        <item>{_str(i)}</item>" for i in items)
            return f'    <string-array name="{name}" translatable="false">{body}\n    </string-array>'
        if items and not all(re.fullmatch(r"-?\d+", i) for i in items):
            raise SystemExit(f"vblobs: array {name} mixes item types: {raw[:80]}")
        body = "".join(f"\n        <item>{i}</item>" for i in items)
        return f'    <integer-array name="{name}">{body}\n    </integer-array>'
    if rtype == "string" and raw.startswith("@"):
        return f'    <string name="{name}" translatable="false">{raw}</string>'   # a reference
    if rtype == "string":
        return f'    <string name="{name}" translatable="false">{_str(raw)}</string>'
    if rtype in ("bool", "integer", "dimen", "fraction", "color"):
        return f'    <{rtype} name="{name}">{raw}</{rtype}>'
    raise SystemExit(f"vblobs: resource type {rtype} ({name}) not handled")


def read_keys(path: str) -> tuple[set[str], dict[str, str]]:
    accept, deny = set(), {}
    with open(path) as f:
        for line in f:
            line = line.split("#", 1)[0].strip()
            if not line:
                continue
            verb, key, *rest = line.split(None, 2)
            if verb == "accept":
                accept.add(key)
            elif verb == "deny":
                if not rest:
                    raise SystemExit(f"vblobs: {path}: deny {key} needs a reason")
                deny[key] = rest[0]
            else:
                raise SystemExit(f"vblobs: {path}: unknown verb {verb!r}")
    return accept, deny


def collect(dev: Device) -> tuple[dict, dict]:
    """{target: {type/name: {config: (value, source)}}}, {target: (targetName, priority)}."""
    imgs = dev.path("unpacked", "IMAGES")
    with open(dev.path("unpacked", "META", "props.txt")) as f:
        stock_props = dict(l.rstrip("\n").split("=", 1) for l in f if "=" in l)
    res, meta = {}, {}
    with tempfile.TemporaryDirectory() as tmp:
        for part, path in SOURCES:
            apk = os.path.join(tmp, os.path.basename(path))
            _extract(os.path.join(imgs, f"{part}.img"), path, apk)
            man = subprocess.run([tool("aapt2"), "dump", "xmltree", "--file", "AndroidManifest.xml", apk],
                                 check=True, capture_output=True, text=True).stdout
            target = re.search(r'targetPackage\([^)]*\)="([^"]+)"', man).group(1)
            # Conditional overlays (requiredSystemPropertyName/Value) apply only
            # where the stock phone's property matches: FrameworksResNonModem_Sys
            # (no voice, SMS or data) is for ro.baseband=apq, not this phone.
            cond = re.search(r'requiredSystemPropertyName\([^)]*\)="([^"]+)"', man)
            if cond:
                want = re.search(r'requiredSystemPropertyValue\([^)]*\)="([^"]*)"', man).group(1)
                have = stock_props.get(cond.group(1))
                if have != want:
                    print(f"overlays: skip {part}{path}: needs {cond.group(1)}={want}, stock has {have!r}")
                    continue
            tname = re.search(r'targetName\([^)]*\)="([^"]+)"', man)
            meta.setdefault(target, tname.group(1) if tname else None)
            dump = subprocess.run([tool("aapt2"), "dump", "resources", apk],
                                  check=True, capture_output=True, text=True).stdout
            src = f"{part}{path}"
            for key, cfgs in parse_dump(dump).items():
                for cfg, val in cfgs.items():
                    if PSEUDO.search(cfg) or val.startswith("(file)"):
                        continue
                    slot = res.setdefault(target, {}).setdefault(key, {})
                    if cfg in slot and slot[cfg][0] != val:
                        print(f"overlays: {target} {key} ({cfg or 'default'}): {slot[cfg][1]} {slot[cfg][0]!r} "
                              f"overridden by {src} {val!r}")
                    slot[cfg] = (val, src)
    return res, meta


def write(dev: Device, res: dict, meta: dict, accept: set[str]) -> list[str]:
    base = os.path.join(dev.dir, "overlay")
    if os.path.isdir(base):
        shutil.rmtree(base)
    modules = []
    for target, keys in sorted(res.items()):
        name = NAMES.get(target)
        if not name:
            raise SystemExit(f"vblobs: no overlay name for target {target}")
        chosen = {k: v for k, v in keys.items() if f"{target}:{k}" in accept}
        if not chosen:
            continue
        d = os.path.join(base, name)
        by_cfg = {}
        for key, cfgs in sorted(chosen.items()):
            rtype, rname = key.split("/", 1)
            for cfg, (val, src) in cfgs.items():
                by_cfg.setdefault(cfg, []).append(f"    <!-- {src} -->\n" + value_xml(rtype, rname, val))
        for cfg, entries in by_cfg.items():
            vd = os.path.join(d, "res", "values" + (f"-{cfg}" if cfg else ""))
            os.makedirs(vd, exist_ok=True)
            with open(os.path.join(vd, "config.xml"), "w") as f:
                f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                        f"<!-- Generated by vblobs overlays from {dev.build}. Do not edit. -->\n"
                        '<resources xmlns:xliff="urn:oasis:names:tc:xliff:document:1.2">\n'
                        + "\n".join(entries) + "\n</resources>\n")
        tname = meta.get(target)
        with open(os.path.join(d, "AndroidManifest.xml"), "w") as f:
            f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                    f"<!-- Generated by vblobs overlays from {dev.build}. Do not edit. -->\n"
                    '<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n'
                    f'    package="org.vibeos.overlay.{dev.codename}.{name[len("VibeOSMacan"):].lower()}">\n'
                    f'    <overlay android:targetPackage="{target}"'
                    + (f'\n        android:targetName="{tname}"' if tname else "")
                    + '\n        android:isStatic="true"\n        android:priority="900" />\n'
                    '    <application android:hasCode="false" />\n</manifest>\n')
        with open(os.path.join(d, "Android.bp"), "w") as f:
            f.write(f"// Generated by vblobs overlays from {dev.build}. Do not edit.\n"
                    "runtime_resource_overlay {\n"
                    f'    name: "{name}",\n'
                    "    product_specific: true,\n"
                    '    certificate: "platform",\n'
                    "}\n")
        modules.append(name)
    return modules


def overlays(dev: Device) -> bool:
    res, meta = collect(dev)
    keys_file = os.path.join(dev.dir, "overlay-keys.txt")
    accept, deny = read_keys(keys_file)
    stock = {f"{t}:{k}" for t, ks in res.items() for k in ks}
    ok = True
    for k in sorted((accept | set(deny)) - stock):
        print(f"overlays: listed in overlay-keys.txt but not in stock: {k}")
        ok = False
    for k in sorted(stock - accept - set(deny)):
        print(f"overlays: stock key in neither list: {k}")
        ok = False
    if not ok:
        return False
    modules = write(dev, res, meta, accept)
    print(f"overlays: {len(accept)} keys accepted, {len(deny)} denied; modules: {' '.join(modules)}")
    return True
