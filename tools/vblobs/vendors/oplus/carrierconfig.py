# SPDX-License-Identifier: Apache-2.0
"""carrierconfig: convert stock carrier-config XMLs into a standard AOSP RRO.

AOSP's packages/apps/CarrierConfig (com.android.carrierconfig) ships unchanged
on every VibeOS device. Device-specific modem/carrier overrides are delivered
through the standard AOSP extension point: a static runtime_resource_overlay
targeting com.android.carrierconfig that provides res/xml/vendor_defaults.xml,
res/xml/vendor.xml, and res/xml/vendor_no_sim.xml (see AOSP
packages/apps/CarrierConfig/src/com/android/carrierconfig/DefaultCarrierConfigService.java:200-231
and LineageOS device CarrierConfigOverlay RROs).

On macan, stock OxygenOS distributes carrier config across multiple OEM layers
(CarrierConfig.apk assets, QTI's CarrierConfigResCommon_Sys.apk vendor.xml,
OplusCarrierConfig.apk overlays/assets, my_region/global/oplus_carrier_list.xml,
my_product/etc/vendor_oplus_carriername.xml, and my_region/my_product
etc/extension/**/oplus_carrier_config.xml). Rather than shipping an OxygenOS
merge engine on the phone, this extractor evaluates those stock layers on the
host, translates the OxygenOS voice-default keys (volte_status, volte_visible,
vowifi_status, vowifi_[roaming_]preferred_mode, vo5g_visible) to standard AOSP
CarrierConfigManager keys, drops all Oplus-only/MTK-only keys and unshipped OEM
package names, and emits minimal AOSP-format delta blocks into
devices/<dev>/carrierconfig/:

  Android.bp                    runtime_resource_overlay (with --keep-raw-values)
  AndroidManifest.xml           static RRO targeting com.android.carrierconfig
  res/xml/vendor_defaults.xml   global device baseline (loaded before AOSP assets)
  res/xml/vendor.xml            per-carrier AOSP overrides (loaded after AOSP assets)
  res/xml/vendor_no_sim.xml     no-SIM overrides (loaded after carrier_config_no_sim.xml)

devices/<dev>/carrierconfig.txt lists every stock file this reads,
`<image>:<path>[!<zip entry>] <sha256>`. Every sha256 is verified against the
stock images so a stock update cannot change carrier data unnoticed.

Steps:
  carrierconfig <dev>        verify stock sha256s, convert, and write
                             devices/<dev>/carrierconfig/ (RRO module + XMLs)
  carrierconfig <dev> list   rewrite devices/<dev>/carrierconfig.txt from the
                             stock images (after a stock update; review the diff)
"""

import collections
import hashlib
import io
import os
import posixpath
import re
import shutil
import sqlite3
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile
from xml.sax.saxutils import escape

from ... import axml
from ...config import SRC, Device, tool

APP = ("system_ext", "/priv-app/CarrierConfig/CarrierConfig.apk")
OPLUS_RRO = ("product", "/overlay/OplusCarrierConfig.apk")

ASSETS = {APP: "aosp", OPLUS_RRO: "oplus"}

# Binary res/xml overlays read by stock's CarrierConfig (decoded via axml.py).
RES_XML = {
    "vendor": ("product", "/overlay/CarrierConfigResCommon_Sys.apk"),
    "vendor_no_sim": APP,
    "vendor_oplus_common": OPLUS_RRO,
    "vendor_oplus_platform": ("my_product", "/overlay/CarrierConfigOverlay.platform.8850C.apk"),
    "vendor_oplus": ("my_product", "/overlay/CarrierConfigOverlay.product.24855.C.apk"),
}

FILES = [
    ("my_region", "/global/oplus_carrier_list.xml"),
    ("my_product", "/etc/vendor_oplus_carriername.xml"),
]

# Stock CUST_LEVEL_LIST directories holding etc/extension carrier XMLs on macan.
TREES = [
    ("my_region", "/global/etc/extension"),
    ("my_product", "/etc/extension"),
    ("my_region", "/etc/extension"),
]
TREE_FILE = re.compile(
    r"(?:[^/]+/carrierReady/oplus_carrier_config|oplus_carrier_config(?:_no_sim)?)\.xml"
)

IMAGES = ("system_ext", "product", "my_product", "my_region")

# Stock build properties used to evaluate stock's OEM XML filter attributes
# (from stock Build.DEVICE/BOARD and my_region/vendor build.prop on CPH2771).
DEFAULT_STOCK_PROPS = {
    "device": "OP612DL1",
    "board": "canoe",
    "vendorSku": "alor",
    "hardwareSku": "15",
    "sku": "",
    "regionmark": "US",
    "config_for_opeartor": "",
}

# Standard AOSP CarrierConfigManager defaults for VoLTE/VoWiFi/VoNR keys
# (frameworks/base/telephony/java/android/telephony/CarrierConfigManager.java).
# Used when a more-specific block must reset a key that an earlier block set.
AOSP_VOICE_DEFAULTS = {
    "carrier_volte_available_bool": {"t": "boolean", "v": False},
    "enhanced_4g_lte_on_by_default_bool": {"t": "boolean", "v": True},
    "hide_enhanced_4g_lte_bool": {"t": "boolean", "v": False},
    "editable_enhanced_4g_lte_bool": {"t": "boolean", "v": True},
    "carrier_wfc_ims_available_bool": {"t": "boolean", "v": False},
    "carrier_default_wfc_ims_enabled_bool": {"t": "boolean", "v": False},
    "carrier_default_wfc_ims_mode_int": {"t": "int", "v": 2},
    "carrier_default_wfc_ims_roaming_mode_int": {"t": "int", "v": 2},
    "editable_wfc_mode_bool": {"t": "boolean", "v": True},
    "editable_wfc_roaming_mode_bool": {"t": "boolean", "v": False},
    "use_wfc_home_network_mode_in_roaming_network_bool": {"t": "boolean", "v": False},
    "carrier_vt_available_bool": {"t": "boolean", "v": False},
    "vonr_enabled_bool": {"t": "boolean", "v": False},
    "vonr_setting_visibility_bool": {"t": "boolean", "v": True},
    "carrier_nr_availabilities_int_array": {"t": "int-array", "v": [1, 2]},
}

# Unshipped OEM package prefixes that must never be emitted into VibeOS XMLs.
FORBIDDEN_PKG_PREFIXES = ("com.oplus.", "com.oneplus.", "com.coloros.")

# Filter attributes supported natively by AOSP DefaultCarrierConfigService.checkFilters
# (packages/apps/CarrierConfig/src/com/android/carrierconfig/DefaultCarrierConfigService.java:320-386).
AOSP_FILTER_ATTRS = frozenset({
    "mcc", "mnc", "gid1", "gid2", "spn", "imsi",
    "device", "vendorSku", "hardwareSku", "board", "cid", "name", "sku",
})

CARRIER_LIST_FIELDS = [
    "mccmnc", "imsi_prefix", "iccid_prefix", "gid1", "gid2", "spn",
    "imsi_range", "iccid_range", "carrier_id", "country_region_code",
]


class XmlError(Exception):
    pass


# ------------------------------------------------------------------ stock manifest / extraction

def module_name(codename: str) -> str:
    return f"VibeOS{codename.capitalize()}CarrierConfigRes"


def overlay_package(codename: str) -> str:
    return f"org.vibeos.overlay.{codename}.carrierconfig"


def split_source(src: str) -> tuple[str, str, str]:
    """<image>:<path>[!<entry>] -> (image, path, entry). Only an APK has entries, so
    the separator is the first '!' after '.apk' (stock carrier ids may contain '!')."""
    image, _, rest = src.partition(":")
    m = re.fullmatch(r"(/.*?\.apk)!(.+)", rest)
    return (image, m.group(1), m.group(2)) if m else (image, rest, "")


def parse_list(text: str) -> dict[str, str]:
    """carrierconfig.txt -> {source: sha256}. The sha256 is the last field; the
    source may contain spaces (stock carrier ids do)."""
    out = {}
    for n, line in enumerate(text.splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.rsplit(None, 1)
        if len(parts) != 2 or not re.fullmatch(r"[0-9a-f]{64}", parts[1]):
            raise SystemExit(
                f"carrierconfig.txt:{n}: expected '<image>:<path>[!<entry>] <sha256>'"
            )
        src = parts[0]
        image, path, entry = split_source(src)
        if image not in IMAGES or not path.startswith("/") or ".." in path.split("/") + entry.split("/"):
            raise SystemExit(f"carrierconfig.txt:{n}: bad source {src}")
        if src in out:
            raise SystemExit(f"carrierconfig.txt:{n}: {src} listed twice")
        out[src] = parts[1]
    return out


def source(apk: tuple, entry: str = "") -> str:
    return f"{apk[0]}:{apk[1]}" + (f"!{entry}" if entry else "")


def dest(src: str) -> str | None:
    """Relative path inside a decoded stock tree (None for container APKs)."""
    image, path, entry = split_source(src)
    if not entry:
        if (image, path) in ASSETS or (image, path) in RES_XML.values():
            return None
        return image + path
    apk = (image, path)
    if entry.startswith("assets/") and apk in ASSETS:
        return f"{ASSETS[apk]}/{entry[len('assets/'):]}"
    m = re.fullmatch(r"res/xml/(\w+)\.xml", entry)
    if m and RES_XML.get(m.group(1)) == apk:
        return f"res/{m.group(1)}.xml"
    raise SystemExit(f"carrierconfig: no destination for {src}")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


class Stock:
    """Reads files out of the verified stock images via fsck.erofs."""

    def __init__(self, dev: Device, tmp: str):
        self.imgs = dev.path("unpacked", "IMAGES")
        self.tmp = tmp
        self.n = 0

    def _extract(self, image: str, path: str) -> str:
        self.n += 1
        out = os.path.join(self.tmp, str(self.n))
        r = subprocess.run(
            [tool("fsck.erofs"), f"--extract={out}", f"--path={path}", "--no-preserve",
             os.path.join(self.imgs, f"{image}.img")],
            capture_output=True, text=True,
        )
        if r.returncode != 0:
            raise SystemExit(f"carrierconfig: cannot extract {image}:{path}: {r.stderr.strip()}")
        return out

    def read(self, image: str, path: str) -> bytes:
        with open(self._extract(image, path), "rb") as f:
            return f.read()

    def tree(self, image: str, path: str) -> dict[str, bytes]:
        """{relative path: content} of every file under a directory in an image."""
        root = self._extract(image, path)
        out = {}
        for d, _, files in os.walk(root):
            for fn in files:
                p = os.path.join(d, fn)
                with open(p, "rb") as f:
                    out[os.path.relpath(p, root)] = f.read()
        return out


def collect(read, tree) -> dict[str, bytes]:
    """{source: content} of every stock file the converter reads."""
    out = {}
    apks = {}
    for apk in sorted(set(ASSETS) | set(RES_XML.values())):
        apks[apk] = out[source(apk)] = read(*apk)
    for apk, data in apks.items():
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            names = set(z.namelist())
            if apk in ASSETS:
                for n in sorted(names):
                    if n.startswith("assets/") and not n.endswith("/"):
                        out[source(apk, n)] = z.read(n)
            for name, provider in RES_XML.items():
                if provider == apk:
                    entry = f"res/xml/{name}.xml"
                    if entry not in names:
                        raise SystemExit(f"carrierconfig: {source(apk)} has no {entry}")
                    out[source(apk, entry)] = z.read(entry)
    for image, path in FILES:
        out[f"{image}:{path}"] = read(image, path)
    for image, path in TREES:
        for rel, data in tree(image, path).items():
            if TREE_FILE.fullmatch(rel):
                out[f"{image}:{path}/{rel}"] = data
            elif "oplus_carrier_config" in os.path.basename(rel):
                raise SystemExit(
                    f"carrierconfig: {image}:{path}/{rel} is not a file stock reads; "
                    "check stock carrier-config layout before converting"
                )
    return out


def check(files: dict[str, bytes], listed: dict[str, str]) -> list[str]:
    """Differences between what stock has and carrierconfig.txt."""
    errs = [f"{s}: in the stock images, not in carrierconfig.txt" for s in sorted(files.keys() - listed.keys())]
    errs += [f"{s}: in carrierconfig.txt, not in the stock images" for s in sorted(listed.keys() - files.keys())]
    errs += [
        f"{s}: sha256 {sha256(files[s])}, carrierconfig.txt says {listed[s]}"
        for s in sorted(files.keys() & listed.keys())
        if sha256(files[s]) != listed[s]
    ]
    return errs


def render_list(build: str, files: dict[str, bytes]) -> str:
    lines = [
        f"# Stock carrier-config files from {build}: `vos blobs carrierconfig <dev>`",
        "# checks them and converts them into the AOSP CarrierConfig RRO (tools/vblobs/carrierconfig.py);",
        "# `vos blobs carrierconfig <dev> list` rewrites this file after a stock update.",
        "# <image>:<path>[!<entry in the APK>] <sha256>",
    ]
    lines += [f"{s} {sha256(d)}" for s, d in sorted(files.items())]
    return "\n".join(lines) + "\n"


def decode_stock_files(files: dict[str, bytes]) -> dict[str, bytes]:
    """{rel_path: bytes} with binary res/xml/*.xml decoded to UTF-8 text XML."""
    decoded = {}
    for src, data in sorted(files.items()):
        d = dest(src)
        if d is None:
            continue
        if d.startswith("res/"):
            root = axml.parse(data)
            if axml.has_namespaces(root):
                raise SystemExit(f"carrierconfig: {src} uses XML namespaces; text form would differ")
            data = axml.to_xml(root, f"Decoded from {src}").encode("utf-8")
        decoded[d] = data
    return decoded


# ------------------------------------------------------------------ XML parsing (Android XmlUtils)

def _empty(s: str | None) -> bool:
    return s is None or s == ""


def _jint(s: str | None, bits: int = 32) -> int:
    if s is None or not re.fullmatch(r"[+-]?[0-9]+", s):
        raise XmlError(f"bad int {s!r}")
    v = int(s)
    if not -(1 << (bits - 1)) <= v < (1 << (bits - 1)):
        raise XmlError(f"int out of range {s!r}")
    return v


def _jbool(s: str | None) -> bool:
    if s is not None and s.lower() in ("true", "false"):
        return s.lower() == "true"
    raise XmlError(f"bad boolean {s!r}")


def _jdouble(s: str | None) -> float:
    try:
        return float(s)
    except (TypeError, ValueError):
        raise XmlError(f"bad double {s!r}") from None


def parse_value(e: ET.Element) -> tuple[str | None, dict]:
    """(name, {'t': type, 'v': value}) of one Android XmlUtils value element."""
    t, a = e.tag, e.attrib
    name = a.get("name")
    if t == "null":
        return name, {"t": "null", "v": None}
    if t == "string":
        if len(e):
            raise XmlError("element in <string>")
        return name, {"t": "string", "v": e.text or ""}
    if t in ("int", "long", "double", "boolean"):
        if len(e) or (e.text or "") != "":
            raise XmlError(f"content in <{t}>")
        conv = {"int": _jint, "long": lambda s: _jint(s, 64), "double": _jdouble, "boolean": _jbool}[t]
        return name, {"t": t, "v": conv(a.get("value"))}
    if t in ("int-array", "long-array", "double-array", "string-array", "boolean-array"):
        num = _jint(a.get("num"))
        items = list(e)
        if any(i.tag != "item" for i in items) or len(items) > num:
            raise XmlError(f"bad <{t}>")
        conv = {
            "int-array": _jint,
            "long-array": lambda s: _jint(s, 64),
            "double-array": _jdouble,
            "string-array": lambda s: s,
            "boolean-array": _jbool,
        }[t]
        vals = [conv(i.attrib.get("value")) for i in items]
        if len(vals) < num:
            pad = {
                "int-array": 0,
                "long-array": 0,
                "double-array": 0.0,
                "string-array": None,
                "boolean-array": False,
            }[t]
            vals += [pad] * (num - len(vals))
        return name, {"t": t, "v": vals}
    if t in ("map", "pbundle_as_map"):
        return name, {"t": "bundle", "v": dict(parse_value(c) for c in e)}
    raise XmlError(f"unsupported tag <{t}>")


def parse_blocks_bytes(raw: bytes) -> list[tuple[list[tuple[str, str]], ET.Element]]:
    """[(attrs, element)] of <carrier_config> elements in an XML document."""
    p = ET.XMLPullParser(events=("start", "end"))
    p.feed(raw)
    out = []
    try:
        for ev, el in p.read_events():
            if ev == "end" and el.tag == "carrier_config":
                out.append((list(el.attrib.items()), el))
        p.close()
    except ET.ParseError as e:
        if "no element found" not in str(e):
            raise XmlError(str(e)) from None
    for ev, el in p.read_events():
        if ev == "end" and el.tag == "carrier_config":
            out.append((list(el.attrib.items()), el))
    return out


# ------------------------------------------------------------------ SIM identity & carrier IDs

class Sim:
    def __init__(self, mccmnc: str, gid1=None, gid2=None, spn=None, imsi=None, iccid=None):
        self.mccmnc, self.mcc, self.mnc = mccmnc, mccmnc[:3], mccmnc[3:]
        self.gid1, self.gid2, self.spn, self.imsi, self.iccid = gid1, gid2, spn, imsi, iccid
        self.cid = self.scid = self.mccmnc_cid = -1


def _prefix(t: str | None, p: str | None) -> bool:
    if _empty(p):
        return True
    if _empty(t) or len(t) < len(p):
        return False
    return all(c in "xX" or c == t[i] for i, c in enumerate(p))


def _range(t: str | None, r: str | None) -> bool:
    if _empty(r):
        return True
    if _empty(t):
        return False
    parts = r.split(",")
    if len(parts) != 2:
        return False
    return int(parts[0].replace('"', "").strip()) <= int(t) <= int(parts[1].replace('"', "").strip())


def _jsplit(s: str) -> list[str]:
    if s == "":
        return [""]
    parts = s.split(",")
    while parts and parts[-1] == "":
        parts.pop()
    return parts


def load_aosp_carrier_rules(textpb_text: str) -> list[dict]:
    """Parse TelephonyProvider's assets/latest_carrier_id/carrier_list.textpb."""
    rules = []
    for m in re.finditer(r"carrier_id \{(.*?)\n\}", textpb_text, re.S):
        body = m.group(1)
        cid = int(re.search(r"canonical_id: (\d+)", body).group(1))
        pm = re.search(r"parent_canonical_id: (\d+)", body)
        par = int(pm.group(1)) if pm else -1
        for a in re.finditer(r"carrier_attribute \{(.*?)\n  \}", body, re.S):
            attr = collections.defaultdict(list)
            for k, v in re.findall(r'(\w+): "(.*?)"', a.group(1)):
                attr[k].append(v)
            for mm in attr.get("mccmnc_tuple", []):
                rules.append(dict(
                    cid=cid, parent=par, mccmnc=mm,
                    imsi=attr.get("imsi_prefix_xpattern"),
                    iccid=attr.get("iccid_prefix"),
                    gid1=attr.get("gid1"), gid2=attr.get("gid2"),
                    plmn=attr.get("plmn"), spn=attr.get("spn"),
                    priv=attr.get("privilege_access_rule"),
                    apn=attr.get("apn"),
                ))
    return rules


def index_aosp_carrier_rules(rules: list[dict]) -> dict[str, list[dict]]:
    by_mm = collections.defaultdict(list)
    for r in rules:
        by_mm[r["mccmnc"]].append(r)
    return by_mm


def resolve_aosp_carrier_id(sim: Sim, rules_by_mm: dict[str, list[dict]]) -> None:
    """Resolve (cid, scid, mccmnc_cid) as AOSP CarrierResolver does."""
    best, bs = None, -1
    mm_rules = rules_by_mm.get(sim.mccmnc, ())
    for r in mm_rules:
        if r["plmn"] or r["priv"] or r["apn"]:
            continue
        s = 256
        if r["imsi"]:
            if not any(_prefix(sim.imsi, p) for p in r["imsi"]):
                continue
            s += 128
        if r["iccid"]:
            if not sim.iccid or not any(sim.iccid.startswith(p) for p in r["iccid"]):
                continue
            s += 64
        if r["gid1"]:
            if not sim.gid1 or not any(sim.gid1.lower().startswith(p.lower()) for p in r["gid1"]):
                continue
            s += 32
        if r["gid2"]:
            if not sim.gid2 or not any(sim.gid2.lower().startswith(p.lower()) for p in r["gid2"]):
                continue
            s += 16
        if r["spn"]:
            if not sim.spn or not any(sim.spn.lower() == p.lower() for p in r["spn"]):
                continue
            s += 2
        if s > bs:
            best, bs = r, s
    only = [
        r for r in mm_rules
        if not any(r[k] for k in ("imsi", "iccid", "gid1", "gid2", "plmn", "spn", "priv", "apn"))
    ]
    sim.mccmnc_cid = only[0]["cid"] if only else -1
    if best:
        sim.scid = best["cid"]
        sim.cid = best["parent"] if best["parent"] != -1 else best["cid"]


def sim_from_siminfo(a: dict[str, str]) -> Sim:
    """Synthesize a representative Sim matching a stock <siminfo> row."""
    gid1 = a["gid1"].split(",")[0].strip() if a.get("gid1") else None
    spn = a.get("spn")
    if spn and spn.upper() == "XXXXXX":
        spn = "X"
    mm = a["mccmnc"]
    imsi = a.get("imsi_prefix")
    if imsi:
        imsi = (imsi.replace("x", "0").replace("X", "0") + "0" * 15)[:15]
    elif a.get("imsi_range"):
        imsi = a["imsi_range"].replace('"', "").strip().split(",")[0].strip()
    else:
        imsi = mm + "0" * (15 - len(mm))
    iccid = a["iccid_prefix"].split(",")[0].strip() if a.get("iccid_prefix") else None
    return Sim(mm, gid1=gid1, gid2=a.get("gid2"), spn=spn, imsi=imsi, iccid=iccid)


# ------------------------------------------------------------------ stock evaluator (host-only)

def _stock_check_filters(attrs: list[tuple[str, str]], sim: Sim | None, props: dict[str, str]) -> bool:
    for k, v in attrs:
        if k == "device":
            ok = v.lower() == props["device"].lower()
        elif k == "vendorSku":
            ok = v.lower() == props["vendorSku"].lower()
        elif k == "hardwareSku":
            ok = v.lower() == props["hardwareSku"].lower()
        elif k == "board":
            ok = v.lower() == props["board"].lower()
        elif k == "sku":
            ok = v.lower() == props["sku"].lower()
        elif k == "name":
            ok = True
        elif k in ("cid", "mcc", "mnc", "spn", "gid1", "gid2", "imsi", "iccid") and sim is None:
            ok = True
        elif k == "cid":
            ok = int(v) in (sim.cid, sim.scid)
        elif k == "mcc":
            ok = v == sim.mcc
        elif k == "mnc":
            ok = v == sim.mnc
        elif k == "spn":
            if v.lower() == "null":
                ok = _empty(sim.spn)
            else:
                ok = sim.spn is not None and re.fullmatch(v, sim.spn, re.I | re.A) is not None
        elif k == "gid1":
            if v.lower() == "null":
                ok = _empty(sim.gid1)
            else:
                ok = sim.gid1 is not None and any(sim.gid1.startswith(p) for p in _jsplit(v))
        elif k == "gid2":
            ok = sim.gid2 is not None and v.lower() == sim.gid2.lower()
        elif k == "imsi":
            ok = sim.imsi is not None and not _empty(v) and re.search("^" + v, sim.imsi, re.I | re.A) is not None
        elif k == "iccid":
            if v.lower() == "null":
                ok = _empty(sim.iccid)
            else:
                ok = sim.iccid is not None and any(sim.iccid.startswith(p) for p in _jsplit(v))
        elif k == "oplusOperator":
            prop = props["config_for_opeartor"]
            ok = True if (v.lower() == "null" and _empty(prop)) else v.lower() == prop.lower()
        elif k in ("oplus5gPrefDefault", "oplus4gPrefDefault", "operator", "oplus5gSupportRegion"):
            ok = True
        elif k == "oplusRegion":
            ok = not _empty(v) and (props["regionmark"] + "-") in v
        else:
            ok = False
        if not ok:
            return False
    return True


def _parent_ocid(cid: str | None) -> str | None:
    if _empty(cid):
        return None
    s, u = cid.find("S"), cid.find("_")
    if s < 1 or u <= s or u == len(cid) - 1:
        return None
    return cid[:s] + cid[u:]


class StockEvaluator:
    """Host-only evaluator of stock's layered carrier XMLs (used during extraction)."""

    def __init__(self, decoded_files: dict[str, bytes], props: dict[str, str] | None = None):
        self.files = decoded_files
        self.props = props or DEFAULT_STOCK_PROPS
        self._blocks_cache: dict[str, list] = {}
        self.aosp_assets = sorted(
            k[len("aosp/"):] for k in decoded_files if k.startswith("aosp/") and "/" not in k[len("aosp/"):]
        )
        self.oplus_assets = sorted(
            k[len("oplus/"):] for k in decoded_files if k.startswith("oplus/") and "/" not in k[len("oplus/"):]
        )
        self.aosp_cid_map = self._cid_map(self.aosp_assets, "carrier_config_carrierid_")
        self.oplus_cid_map = self._cid_map(self.oplus_assets, "oplus_carrier_config_carrierid_")
        self._dirs = set()
        for k in decoded_files:
            d = posixpath.dirname(k)
            while d:
                self._dirs.add(d)
                d = posixpath.dirname(d)
        self.db = self._build_carrier_db()

    @staticmethod
    def _cid_map(names: list[str], prefix: str) -> dict[int, str]:
        out = {}
        for n in names:
            if n.startswith(prefix):
                rest = n[len(prefix):]
                head, sep, _ = rest.partition("_")
                if sep and head.isdigit():
                    out.setdefault(int(head), n)
        return out

    def _build_carrier_db(self) -> sqlite3.Connection:
        db = sqlite3.connect(":memory:")
        db.execute(
            "CREATE TABLE carrier_id(_id INTEGER PRIMARY KEY,mccmnc TEXT NOT NULL,imsi_prefix TEXT,"
            "iccid_prefix TEXT,gid1 TEXT,gid2 TEXT,spn TEXT,imsi_range TEXT,iccid_range TEXT,"
            "carrier_id TEXT,country_region_code TEXT,UNIQUE (%s));" % ", ".join(CARRIER_LIST_FIELDS)
        )
        raw = self.files.get("my_region/global/oplus_carrier_list.xml")
        if not raw:
            return db

        def clean(v):
            return v if _empty(v) else v.replace('"', "").strip()

        for car in ET.fromstring(raw).iter("carrier"):
            cid, reg = clean(car.get("carrier_id")), clean(car.get("country_region_code"))
            for si in car.iter("siminfo"):
                row = [clean(si.get(k)) for k in CARRIER_LIST_FIELDS[:8]] + [cid, reg]
                db.execute(
                    "INSERT OR IGNORE INTO carrier_id(%s) VALUES (%s)"
                    % (",".join(CARRIER_LIST_FIELDS), ",".join("?" * 10)),
                    row,
                )
        return db

    def resolve_ocid(self, sim: Sim) -> str:
        cur = self.db.execute("SELECT * FROM carrier_id WHERE mccmnc=?", (sim.mccmnc,))
        cols = [d[0] for d in cur.description]
        best, bs = None, -1
        for t in cur.fetchall():
            r = dict(zip(cols, t))
            s = self._score_row(r, sim)
            if s > bs:
                best, bs = r["carrier_id"], s
        return best if best is not None else "UNKNOWN"

    @staticmethod
    def _score_row(r: dict, sim: Sim) -> int:
        s = 0
        if r["mccmnc"] is not None:
            if sim.mccmnc != r["mccmnc"]:
                return -1
            s += 256
        if r["imsi_prefix"] is not None:
            if not _prefix(sim.imsi, r["imsi_prefix"]):
                return -1
            s += 128
        if r["iccid_prefix"] is not None:
            if not _prefix(sim.iccid, r["iccid_prefix"]):
                return -1
            s += 64
        for k, pts in (("gid1", 32), ("gid2", 16)):
            if r[k] is not None:
                g = getattr(sim, k)
                if not (g is not None and g.lower().startswith(r[k].lower())):
                    return -1
                s += pts
        if r["spn"] is not None:
            if sim.spn is not None and sim.spn.lower() == r["spn"].lower():
                s += 8
            elif not _empty(sim.spn) and r["spn"] == "XXXXXX":
                s += 1
            else:
                return -1
        if r["imsi_range"] is not None:
            if not _range(sim.imsi, r["imsi_range"]):
                return -1
            s += 4
        if r["iccid_range"] is not None:
            if not _range(sim.iccid, r["iccid_range"]):
                return -1
            s += 2
        return s

    def _blocks(self, rel: str) -> list:
        if rel not in self._blocks_cache:
            raw = self.files.get(rel)
            self._blocks_cache[rel] = parse_blocks_bytes(raw) if raw is not None else []
        return self._blocks_cache[rel]

    def _read(self, rel: str, sim: Sim | None) -> dict:
        if rel not in self.files:
            return {}
        out = {}
        try:
            for attrs, el in self._blocks(rel):
                if not _stock_check_filters(attrs, sim, self.props):
                    continue
                frag = dict(parse_value(c) for c in el)
                if sim is None:
                    out.update(frag)
                    continue
                mm = frag.get("mccmnc")
                mm = mm["v"] if mm and mm["t"] == "string-array" else None
                mc = frag.get("mcc")
                mc = mc["v"] if mc and mc["t"] == "string-array" else None
                if (mm is None or sim.mccmnc in mm) and mc is None:
                    out.update(frag)
                elif mc is not None and not _empty(sim.mcc) and sim.mcc in mc:
                    out.update(frag)
        except XmlError:
            return {}
        return out

    def _aosp_layer(self, sim: Sim) -> dict:
        cfg = {}
        if sim.cid != -1:
            for cid in (sim.scid, sim.cid, sim.mccmnc_cid):
                fn = self.aosp_cid_map.get(cid)
                if fn:
                    cfg = self._read(f"aosp/{fn}", None)
                    if cfg:
                        break
        if not cfg:
            cfg = self._read(f"aosp/carrier_config_mccmnc_{sim.mccmnc}.xml", sim)
        return cfg

    def _oplus_asset_layer(self, sim: Sim) -> dict:
        found = False
        out = {}
        if sim.cid != -1:
            for cid in (sim.scid, sim.cid, sim.mccmnc_cid):
                fn = self.oplus_cid_map.get(cid)
                if fn:
                    found = True
                    out = self._read(f"oplus/{fn}", sim)
                    if out:
                        break
        if not found:
            out = self._read(f"oplus/oplus_carrier_config_mccmnc_{sim.mccmnc}.xml", sim)
        return out

    def _system_layer(self, sim: Sim) -> dict:
        out = {}
        out.update(self._read("res/vendor_oplus_common.xml", sim))
        out.update(self._read("my_product/etc/vendor_oplus_carriername.xml", sim))
        out.update(self._oplus_asset_layer(sim))
        out.update(self._read("res/vendor_oplus_platform.xml", sim))
        return out

    def _level_list(self, ocid: str | None) -> list[str]:
        par = _parent_ocid(ocid)
        out = []
        for root in ("my_region/global", "my_product", "my_region"):
            base = f"{root}/etc/extension"
            if base not in self._dirs:
                continue
            out.append(base)
            if not _empty(ocid):
                for c in ([par] if par else []) + [ocid]:
                    ready = f"{base}/{c}/carrierReady"
                    if ready in self._dirs:
                        out.append(ready)
        return out

    def load(self, sim: Sim | None, ocid: str | None) -> dict:
        if sim is None:
            out = {}
            out.update(self._read("aosp/carrier_config_no_sim.xml", None))
            out.update(self._read("res/vendor_no_sim.xml", None))
            for lv in self._level_list(None):
                out.update(self._read(f"{lv}/oplus_carrier_config_no_sim.xml", None))
            return out
        out = {}
        out.update(self._aosp_layer(sim))
        out.update(self._read("res/vendor.xml", sim))
        sys_done = ven_done = False
        for lv in self._level_list(ocid):
            f = f"{lv}/oplus_carrier_config.xml"
            if "my_region/global/" in f and not sys_done:
                out.update(self._system_layer(sim))
                sys_done = True
            elif "my_region/global/" not in f and sys_done and not ven_done:
                out.update(self._read("res/vendor_oplus.xml", sim))
                ven_done = True
            out.update(self._read(f, sim))
        if not sys_done:
            out.update(self._system_layer(sim))
        if not ven_done:
            out.update(self._read("res/vendor_oplus.xml", sim))
        return out


# ------------------------------------------------------------------ AOSP translation & conversion

def _get(bundle: dict, key: str, default):
    v = bundle.get(key)
    return default if v is None else v["v"]


def _has_forbidden_pkg(val: dict) -> bool:
    t, v = val["t"], val["v"]
    if t == "string" and v:
        return any(p in v for p in FORBIDDEN_PKG_PREFIXES)
    if t == "string-array" and v:
        return any(x and any(p in x for p in FORBIDDEN_PKG_PREFIXES) for x in v)
    if t == "bundle" and v:
        return any(_has_forbidden_pkg(cv) for cv in v.values())
    return False


def translate_stock_bundle(bundle: dict, allowed_keys: set[str]) -> dict:
    """Translate stock OxygenOS voice keys to AOSP CarrierConfigManager keys and
    strip all non-AOSP/non-QTI keys and unshipped OEM package references.

    Matches stock's TeleService/ImsManager effective behavior:
    - enhanced_4g_lte_on_by_default_bool <- (volte_status == 1) when editable & visible
    - hide_enhanced_4g_lte_bool <- true when volte_visible == 0
    - carrier_default_wfc_ims_enabled_bool <- (vowifi_status == 1)
    - carrier_default_wfc_ims_[roaming_]mode_int <- vowifi_[roaming_]preferred_mode (0..2)
      when editable (CAF mode 10 is not a standard AOSP ImsMmTelManager mode)
    - vonr_setting_visibility_bool <- false when vo5g_visible != 1
    """
    b = dict(bundle)
    volte_unedit = (not _get(b, "editable_enhanced_4g_lte_bool", True)) or _get(
        b, "hide_enhanced_4g_lte_bool", False
    )
    wfc_edit = _get(b, "editable_wfc_mode_bool", True)
    wfc_roam_edit = (
        not _get(b, "use_wfc_home_network_mode_in_roaming_network_bool", False)
    ) and _get(b, "editable_wfc_roaming_mode_bool", False)

    volte_status = _get(b, "volte_status", 1)
    volte_visible = _get(b, "volte_visible", 1)
    vowifi_status = _get(b, "vowifi_status", 1)
    wfc_mode = _get(b, "vowifi_preferred_mode", 2)
    wfc_roam_mode = _get(b, "vowifi_roaming_preferred_mode", 2)
    vo5g_visible = _get(b, "vo5g_visible", 1)

    if not volte_unedit:
        b["enhanced_4g_lte_on_by_default_bool"] = {"t": "boolean", "v": volte_status == 1}
    if volte_visible == 0:
        b["hide_enhanced_4g_lte_bool"] = {"t": "boolean", "v": True}
    b["carrier_default_wfc_ims_enabled_bool"] = {"t": "boolean", "v": vowifi_status == 1}
    if wfc_edit and 0 <= wfc_mode <= 2:
        b["carrier_default_wfc_ims_mode_int"] = {"t": "int", "v": wfc_mode}
    if wfc_roam_edit and 0 <= wfc_roam_mode <= 2:
        b["carrier_default_wfc_ims_roaming_mode_int"] = {"t": "int", "v": wfc_roam_mode}
    if vo5g_visible != 1:
        b["vonr_setting_visibility_bool"] = {"t": "boolean", "v": False}

    return {
        k: v for k, v in b.items()
        if k in allowed_keys and not _has_forbidden_pkg(v)
    }


def stock_effective_voice(bundle: dict) -> dict:
    """Effective VoLTE/VoWiFi/VoNR state reported by stock's ImsManager."""
    unedit = (not _get(bundle, "editable_enhanced_4g_lte_bool", True)) or _get(
        bundle, "hide_enhanced_4g_lte_bool", False
    )
    mode = (
        _get(bundle, "vowifi_preferred_mode", 2)
        if _get(bundle, "editable_wfc_mode_bool", True)
        else _get(bundle, "carrier_default_wfc_ims_mode_int", 2)
    )
    if _get(bundle, "use_wfc_home_network_mode_in_roaming_network_bool", False):
        rmode = mode
    elif _get(bundle, "editable_wfc_roaming_mode_bool", False):
        rmode = _get(bundle, "vowifi_roaming_preferred_mode", 2)
    else:
        rmode = _get(bundle, "carrier_default_wfc_ims_roaming_mode_int", 2)
    return {
        "volte_avail": _get(bundle, "carrier_volte_available_bool", False),
        "volte_on": (
            _get(bundle, "enhanced_4g_lte_on_by_default_bool", True)
            if unedit
            else _get(bundle, "volte_status", 1) == 1
        ),
        "volte_visible": _get(bundle, "volte_visible", 1) == 1,
        "wfc_avail": _get(bundle, "carrier_wfc_ims_available_bool", False),
        "wfc_on": _get(bundle, "vowifi_status", 1) == 1,
        "wfc_mode": mode,
        "wfc_roam_mode": rmode,
        "vonr_enabled": _get(bundle, "vonr_enabled_bool", False),
        "nr_sa": 2 in _get(bundle, "carrier_nr_availabilities_int_array", [1, 2]),
        "vonr_visible": bool(
            _get(bundle, "vonr_setting_visibility_bool", True)
            and _get(bundle, "vo5g_visible", 1) == 1
        ),
    }


def aosp_effective_voice(bundle: dict) -> dict:
    """Effective VoLTE/VoWiFi/VoNR state reported by unchanged AOSP ImsManager."""
    mode = _get(bundle, "carrier_default_wfc_ims_mode_int", 2)
    return {
        "volte_avail": _get(bundle, "carrier_volte_available_bool", False),
        "volte_on": _get(bundle, "enhanced_4g_lte_on_by_default_bool", True),
        "volte_visible": not _get(bundle, "hide_enhanced_4g_lte_bool", False),
        "wfc_avail": _get(bundle, "carrier_wfc_ims_available_bool", False),
        "wfc_on": _get(bundle, "carrier_default_wfc_ims_enabled_bool", False),
        "wfc_mode": mode,
        "wfc_roam_mode": (
            mode
            if _get(bundle, "use_wfc_home_network_mode_in_roaming_network_bool", False)
            else _get(bundle, "carrier_default_wfc_ims_roaming_mode_int", 2)
        ),
        "vonr_enabled": _get(bundle, "vonr_enabled_bool", False),
        "nr_sa": 2 in _get(bundle, "carrier_nr_availabilities_int_array", [1, 2]),
        "vonr_visible": _get(bundle, "vonr_setting_visibility_bool", True),
    }


def imsi_prefix_to_regex(prefix: str) -> str:
    """Convert an x-wildcarded IMSI prefix into a full-match AOSP regex."""
    return "".join("." if c in "xX" else re.escape(c) for c in prefix) + ".*"


def range_to_regex(lo_s: str, hi_s: str) -> str:
    """Convert an inclusive fixed-width decimal IMSI range [lo_s, hi_s] into a regex."""
    lo, hi = int(lo_s), int(hi_s)
    width = len(lo_s)
    if lo > hi or len(hi_s) != width:
        raise ValueError(f"bad range {lo_s!r}..{hi_s!r}")
    parts = []
    cur = lo
    while cur <= hi:
        s = 1
        while cur % (s * 10) == 0 and cur + s * 10 - 1 <= hi:
            s *= 10
        while cur + s - 1 > hi:
            s //= 10
        hi_d = cur + s - 1
        cnt = 1
        while hi_d + s <= hi and (cur // s) % 10 + cnt < 10:
            hi_d += s
            cnt += 1
        k = len(str(s)) - 1
        pre = f"{cur:0{width}d}"[: width - k - 1]
        d0 = (cur // s) % 10
        d1 = d0 + cnt - 1
        dig = str(d0) if d0 == d1 else f"[{d0}-{d1}]"
        suf = f"[0-9]{{{k}}}" if k > 1 else ("[0-9]" if k == 1 else "")
        parts.append(pre + dig + suf)
        cur = hi_d + 1
    return "|".join(parts) if len(parts) > 1 else parts[0]


def aosp_check_filters(attrs: list[tuple[str, str]], sim: Sim | None) -> bool:
    """Exact mirror of AOSP DefaultCarrierConfigService.checkFilters."""
    for k, v in attrs:
        if k == "name":
            continue
        elif k == "mcc":
            if sim is not None and v != sim.mcc:
                return False
        elif k == "mnc":
            if sim is not None and v != sim.mnc:
                return False
        elif k == "gid1":
            if sim is not None and (sim.gid1 is None or v.lower() != sim.gid1.lower()):
                return False
        elif k == "gid2":
            if sim is not None and (sim.gid2 is None or v.lower() != sim.gid2.lower()):
                return False
        elif k == "spn":
            if sim is not None:
                if v.lower() == "null":
                    if not _empty(sim.spn):
                        return False
                elif sim.spn is None or re.fullmatch(v, sim.spn, re.I) is None:
                    return False
        elif k == "imsi":
            if sim is not None:
                if sim.imsi is None or re.fullmatch(v, sim.imsi, re.I) is None:
                    return False
        elif k == "cid":
            if sim is not None and int(v) not in (sim.cid, sim.scid):
                return False
        else:
            return False
    return True


def read_aosp_xml_bytes(raw: bytes, sim: Sim | None) -> dict:
    """Parse an AOSP CarrierConfig XML file using exact AOSP filter semantics."""
    out = {}
    for attrs, el in parse_blocks_bytes(raw):
        if not aosp_check_filters(attrs, sim):
            continue
        for c in el:
            k, v = parse_value(c)
            out[k] = v
    return out


class AospCarrierAssets:
    """Loader for unchanged AOSP packages/apps/CarrierConfig/assets/."""

    def __init__(self, assets_dir: str):
        self.assets_dir = assets_dir
        self.files = sorted(f for f in os.listdir(assets_dir) if f.endswith(".xml"))
        self.cid_map = {}
        for fn in self.files:
            m = re.match(r"carrier_config_carrierid_(\d+)_", fn)
            if m:
                self.cid_map.setdefault(int(m.group(1)), fn)
        self._cache: dict[str, list] = {}

    def _blocks(self, fn: str) -> list:
        if fn not in self._cache:
            with open(os.path.join(self.assets_dir, fn), "rb") as f:
                self._cache[fn] = parse_blocks_bytes(f.read())
        return self._cache[fn]

    def _read(self, fn: str, sim: Sim | None) -> dict:
        out = {}
        for attrs, el in self._blocks(fn):
            if not aosp_check_filters(attrs, sim):
                continue
            for c in el:
                k, v = parse_value(c)
                out[k] = v
        return out

    def load_no_sim(self) -> dict:
        if "carrier_config_no_sim.xml" in self.files:
            return self._read("carrier_config_no_sim.xml", None)
        return {}

    def load_sim(self, sim: Sim) -> dict:
        cfg = {}
        if sim.cid != -1:
            for cid in (sim.scid, sim.cid, sim.mccmnc_cid):
                fn = self.cid_map.get(cid)
                if fn:
                    cfg = self._read(fn, None)
                    if cfg:
                        break
        if not cfg:
            fn = f"carrier_config_mccmnc_{sim.mccmnc}.xml"
            if os.path.exists(os.path.join(self.assets_dir, fn)):
                cfg = self._read(fn, sim)
        return cfg

    def all_keys(self) -> set[str]:
        ks = set()
        for fn in self.files:
            for _, el in self._blocks(fn):
                for c in el:
                    if "name" in c.attrib:
                        ks.add(c.attrib["name"])
        return ks


def extract_aosp_manager_keys(ccm_java_path: str) -> set[str]:
    """Extract standard CarrierConfigManager key constants from AOSP source."""
    with open(ccm_java_path, encoding="utf-8") as f:
        text = f.read()
    keys = set(re.findall(r'"([a-zA-Z0-9_.-]+)"', text))
    cur_prefix = ""
    for line in text.splitlines():
        pm = re.search(r'KEY_PREFIX\s*=\s*"([a-z0-9_.]+)"', line)
        if pm:
            cur_prefix = pm.group(1)
        km = re.search(r'KEY_\w+\s*=\s*KEY_PREFIX\s*\+\s*"([^"]+)"', line)
        if km:
            keys.add(cur_prefix + km.group(1))
    return keys


def convert_to_aosp_rro(
    decoded_stock: dict[str, bytes],
    aosp_assets: AospCarrierAssets,
    aosp_carrier_rules: list[dict],
    aosp_manager_keys: set[str],
    props: dict[str, str] | None = None,
) -> tuple[dict, list[tuple[list[tuple[str, str]], dict]], dict]:
    """Convert stock carrier XMLs into (vendor_defaults_kv, vendor_blocks, vendor_no_sim_kv).

    Every returned block uses ONLY standard AOSP DefaultCarrierConfigService filter
    attributes and ONLY standard AOSP CarrierConfigManager + QTI vendor.xml keys.
    """
    ev = StockEvaluator(decoded_stock, props)
    rules_by_mm = index_aosp_carrier_rules(aosp_carrier_rules)

    # Allowed keys: standard AOSP keys + QTI vendor.xml keys (never Oplus-only keys).
    qti_keys = set()
    if "res/vendor.xml" in decoded_stock:
        for _, el in parse_blocks_bytes(decoded_stock["res/vendor.xml"]):
            for c in el:
                if "name" in c.attrib:
                    qti_keys.add(c.attrib["name"])
    allowed_keys = (aosp_manager_keys | aosp_assets.all_keys() | qti_keys) - {"mccmnc", "mcc"}

    # 1. No-SIM delta -> vendor_no_sim.xml
    nosim_aosp = aosp_assets.load_no_sim()
    nosim_stock = {
        k: v
        for k, v in ev.load(None, None).items()
        if k in allowed_keys and not _has_forbidden_pkg(v)
    }
    vendor_no_sim = {k: v for k, v in nosim_stock.items() if nosim_aosp.get(k) != v}

    # 2. Global device baseline -> vendor_defaults.xml (loaded BEFORE AOSP assets)
    vendor_defaults = translate_stock_bundle(ev.load(Sim("00000"), "UNKNOWN"), allowed_keys)

    # 3. Collect all non-test <siminfo> rows from stock's carrier list + extra QTI mcc/mnc blocks.
    records = []
    known_mm = set()
    list_raw = decoded_stock.get("my_region/global/oplus_carrier_list.xml")
    if list_raw:
        for car in ET.fromstring(list_raw).iter("carrier"):
            ocid_decl = car.get("carrier_id", "")
            for si in car.iter("siminfo"):
                mm = si.get("mccmnc", "")
                if not mm or mm.startswith(("001", "999")):
                    continue
                known_mm.add(mm)
                si_attr = dict(si.attrib)
                sim = sim_from_siminfo(si_attr)
                resolve_aosp_carrier_id(sim, rules_by_mm)
                ocid = ev.resolve_ocid(sim)
                sb = ev.load(sim, ocid)
                target = translate_stock_bundle(sb, allowed_keys)
                aosp_b = aosp_assets.load_sim(sim)
                records.append((ocid_decl, ocid, sim, si_attr, target, aosp_b))

    if "res/vendor.xml" in decoded_stock:
        seen_qti_mm = set()
        for attrs, _ in parse_blocks_bytes(decoded_stock["res/vendor.xml"]):
            ad = dict(attrs)
            if "mcc" not in ad or "mnc" not in ad:
                continue
            mm = ad["mcc"] + ad["mnc"]
            if mm.startswith(("001", "999")) or mm in known_mm or mm in seen_qti_mm:
                continue
            seen_qti_mm.add(mm)
            si_attr = {"mccmnc": mm}
            sim = Sim(mm, imsi=mm + "0" * (15 - len(mm)))
            resolve_aosp_carrier_id(sim, rules_by_mm)
            sb = ev.load(sim, "UNKNOWN")
            target = translate_stock_bundle(sb, allowed_keys)
            aosp_b = aosp_assets.load_sim(sim)
            records.append((f"qti_{mm}", "UNKNOWN", sim, si_attr, target, aosp_b))

    # 4. Detect bare-mccmnc home MNOs and AOSP carrier-ID uniqueness.
    def _canonical(d: dict) -> tuple:
        return tuple(sorted((k, repr(v)) for k, v in d.items()))

    bare_mccmncs = set()
    scid_targets = collections.defaultdict(set)
    scid_mm_targets = collections.defaultdict(set)
    iccid_only_counts = collections.Counter()

    for _, ocid, sim, si_attr, target, _ in records:
        has_mvno = any(
            si_attr.get(k) for k in ("imsi_prefix", "imsi_range", "gid1", "gid2", "spn", "iccid_prefix")
        )
        if not has_mvno:
            bare_mccmncs.add(si_attr["mccmnc"])
        elif si_attr.get("iccid_prefix") and not any(
            si_attr.get(k) for k in ("imsi_prefix", "imsi_range", "gid1", "gid2", "spn")
        ):
            iccid_only_counts[(si_attr["mccmnc"], ocid)] += 1
        if sim.scid != -1:
            ct = _canonical(target)
            scid_targets[sim.scid].add(ct)
            scid_mm_targets[(sim.scid, sim.mccmnc)].add(ct)

    primary_iccid_ocid = {}
    for (mm, oc), cnt in sorted(iccid_only_counts.items()):
        if mm in bare_mccmncs:
            continue
        if mm not in primary_iccid_ocid or cnt > primary_iccid_ocid[mm][1]:
            primary_iccid_ocid[mm] = (oc, cnt)

    def _filters_for(si_attr: dict, sim: Sim, ocid_decl: str, ocid: str) -> list[tuple[int, list]]:
        mm = si_attr["mccmnc"]
        mcc, mnc = mm[:3], mm[3:]
        has_mvno = any(
            si_attr.get(k) for k in ("imsi_prefix", "imsi_range", "gid1", "gid2", "spn", "iccid_prefix")
        )
        if not has_mvno:
            return [(0, [("mcc", mcc), ("mnc", mnc)])]
        # Prefer AOSP carrier ID when TelephonyProvider's CarrierResolver uniquely
        # identifies this MVNO (handles GID1 FF-padding and ICCID prefixes natively).
        if sim.scid != -1 and sim.scid != sim.mccmnc_cid:
            if len(scid_targets[sim.scid]) == 1:
                return [(1, [("cid", str(sim.scid)), ("name", ocid_decl)])]
            if len(scid_mm_targets[(sim.scid, mm)]) == 1:
                return [(1, [("cid", str(sim.scid)), ("mcc", mcc), ("mnc", mnc), ("name", ocid_decl)])]
        # Otherwise emit explicit AOSP DefaultCarrierConfigService filters.
        extra = []
        if si_attr.get("imsi_prefix"):
            extra.append(("imsi", imsi_prefix_to_regex(si_attr["imsi_prefix"])))
        elif si_attr.get("imsi_range"):
            lo, hi = [x.replace('"', "").strip() for x in si_attr["imsi_range"].split(",")]
            extra.append(("imsi", range_to_regex(lo, hi)))
        if si_attr.get("gid2"):
            extra.append(("gid2", si_attr["gid2"]))
        if si_attr.get("spn"):
            spn = si_attr["spn"]
            extra.append(("spn", ".+" if spn.upper() == "XXXXXX" else re.escape(spn)))
        gid1s = (
            [g.strip() for g in si_attr["gid1"].split(",") if g.strip()]
            if si_attr.get("gid1")
            else [None]
        )
        if extra or gid1s != [None]:
            out = []
            for g1 in gid1s:
                attrs = [("mcc", mcc), ("mnc", mnc)] + extra + ([("gid1", g1)] if g1 else [])
                out.append((2, attrs))
            return out
        # ICCID-only entry without a distinct AOSP carrier ID: promote to mcc+mnc ONLY
        # when no home MNO owns bare mcc+mnc (never overwrite a home MNO with a roaming SIM).
        if mm not in bare_mccmncs and primary_iccid_ocid.get(mm, (None,))[0] == ocid:
            return [(0, [("mcc", mcc), ("mnc", mnc)])]
        return []

    # 5. Order blocks by specificity tier and compute minimal deltas against AOSP runtime.
    items = []
    seen = set()
    for rec in records:
        ocid_decl, ocid, sim, si_attr, target, aosp_b = rec
        for tier, attrs in _filters_for(si_attr, sim, ocid_decl, ocid):
            key = tuple(a for a in attrs if a[0] != "name")
            if key in seen:
                continue
            seen.add(key)
            items.append((tier, attrs, rec))
    items.sort(key=lambda x: (x[0], tuple(a for a in x[1] if a[0] != "name")))

    vendor_blocks: list[tuple[list[tuple[str, str]], dict]] = []
    for _, attrs, rec in items:
        _, _, sim, _, target, aosp_b = rec
        cur = dict(vendor_defaults)
        cur.update(aosp_b)
        for b_attrs, b_kv in vendor_blocks:
            if aosp_check_filters(b_attrs, sim):
                cur.update(b_kv)
        delta = {k: v for k, v in target.items() if cur.get(k) != v}
        # Reset inherited voice/IMS keys to AOSP defaults when stock left them at default.
        for k, dval in AOSP_VOICE_DEFAULTS.items():
            if k not in target and k in cur and cur[k] != dval:
                delta[k] = dval
        if delta:
            vendor_blocks.append((attrs, delta))

    return vendor_defaults, vendor_blocks, vendor_no_sim


# ------------------------------------------------------------------ AOSP XML & RRO rendering

def _esc_attr(s: str) -> str:
    return (
        escape(s, {'"': "&quot;"})
        .replace("\r", "&#13;")
        .replace("\n", "&#10;")
        .replace("\t", "&#9;")
    )


def _render_value(name: str, val: dict, indent: str) -> list[str]:
    t, v = val["t"], val["v"]
    n_attr = f' name="{_esc_attr(name)}"'
    if t == "null":
        return [f"{indent}<null{n_attr} />"]
    if t == "boolean":
        return [f'{indent}<boolean{n_attr} value="{"true" if v else "false"}" />']
    if t in ("int", "long"):
        return [f'{indent}<{t}{n_attr} value="{v}" />']
    if t == "double":
        return [f'{indent}<double{n_attr} value="{repr(v)}" />']
    if t == "string":
        return [f"{indent}<string{n_attr}>{escape(v or '')}</string>"]
    if t in ("int-array", "long-array", "double-array", "boolean-array", "string-array"):
        lines = [f'{indent}<{t}{n_attr} num="{len(v)}">']
        for item in v:
            if t == "boolean-array":
                iv = "true" if item else "false"
                lines.append(f'{indent}    <item value="{iv}" />')
            elif t == "string-array":
                if item is None:
                    lines.append(f"{indent}    <item />")
                else:
                    lines.append(f'{indent}    <item value="{_esc_attr(item)}" />')
            elif t == "double-array":
                lines.append(f'{indent}    <item value="{repr(item)}" />')
            else:
                lines.append(f'{indent}    <item value="{item}" />')
        lines.append(f"{indent}</{t}>")
        return lines
    if t == "bundle":
        # PersistableBundle.restoreFromXml expects <pbundle_as_map>
        # (frameworks/base/core/java/android/os/PersistableBundle.java:58,338).
        lines = [f"{indent}<pbundle_as_map{n_attr}>"]
        for ck in sorted(v):
            lines.extend(_render_value(ck, v[ck], indent + "    "))
        lines.append(f"{indent}</pbundle_as_map>")
        return lines
    raise ValueError(f"unsupported value type {t!r}")


def render_carrier_config_xml(
    blocks: list[tuple[list[tuple[str, str]], dict]], comment: str
) -> str:
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- {comment} -->",
    ]
    if not blocks:
        lines.append("<carrier_config_list />")
        return "\n".join(lines) + "\n"
    lines.append("<carrier_config_list>")
    for attrs, kv in blocks:
        attr_str = "".join(f' {k}="{_esc_attr(v)}"' for k, v in attrs)
        lines.append(f"    <carrier_config{attr_str}>")
        for k in sorted(kv):
            lines.extend(_render_value(k, kv[k], "        "))
        lines.append("    </carrier_config>")
    lines.append("</carrier_config_list>")
    return "\n".join(lines) + "\n"


def render_bp(codename: str, build: str) -> str:
    name = module_name(codename)
    return (
        "// Copyright (C) 2026 The VibeOS Project\n"
        "// SPDX-License-Identifier: Apache-2.0\n"
        "//\n"
        f"// Generated by vblobs carrierconfig from {build} (devices/{codename}/carrierconfig.txt).\n"
        "// Static RRO delivering device carrier-config overrides to unchanged AOSP\n"
        "// packages/apps/CarrierConfig (com.android.carrierconfig).\n"
        "// References:\n"
        "// - packages/apps/CarrierConfig/src/com/android/carrierconfig/DefaultCarrierConfigService.java:200-231\n"
        "// - packages/apps/CarrierConfig/Android.bp:13 (--keep-raw-values keeps leading zeros in mcc/mnc)\n"
        "// - build/soong/java/rro_test.go:41 (aaptflags on runtime_resource_overlay)\n"
        "\n"
        "runtime_resource_overlay {\n"
        f'    name: "{name}",\n'
        "    product_specific: true,\n"
        '    certificate: "platform",\n'
        '    aaptflags: ["--keep-raw-values"],\n'
        "}\n"
    )


def render_manifest(codename: str, build: str) -> str:
    pkg = overlay_package(codename)
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        f"<!-- Generated by vblobs carrierconfig from {build}. Do not edit. -->\n"
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    package="{pkg}">\n'
        '    <overlay android:targetPackage="com.android.carrierconfig"\n'
        '        android:isStatic="true"\n'
        '        android:priority="900" />\n'
        '    <application android:hasCode="false" />\n'
        "</manifest>\n"
    )


def write_rro(
    out_dir: str,
    codename: str,
    build: str,
    vendor_defaults: dict,
    vendor_blocks: list[tuple[list[tuple[str, str]], dict]],
    vendor_no_sim: dict,
) -> tuple[int, int]:
    """Write the static AOSP CarrierConfig RRO into devices/<dev>/carrierconfig/."""
    res_xml = os.path.join(out_dir, "res", "xml")
    os.makedirs(res_xml, exist_ok=True)
    header = f"Generated by vblobs carrierconfig from {build}. Do not edit."

    with open(os.path.join(out_dir, "Android.bp"), "w", encoding="utf-8") as f:
        f.write(render_bp(codename, build))
    with open(os.path.join(out_dir, "AndroidManifest.xml"), "w", encoding="utf-8") as f:
        f.write(render_manifest(codename, build))

    defaults_blocks = [([], vendor_defaults)] if vendor_defaults else []
    with open(os.path.join(res_xml, "vendor_defaults.xml"), "w", encoding="utf-8") as f:
        f.write(render_carrier_config_xml(defaults_blocks, header))
    with open(os.path.join(res_xml, "vendor.xml"), "w", encoding="utf-8") as f:
        f.write(render_carrier_config_xml(vendor_blocks, header))
    nosim_blocks = [([], vendor_no_sim)] if vendor_no_sim else []
    with open(os.path.join(res_xml, "vendor_no_sim.xml"), "w", encoding="utf-8") as f:
        f.write(render_carrier_config_xml(nosim_blocks, header))

    return len(vendor_blocks), sum(len(kv) for _, kv in vendor_blocks)


# ------------------------------------------------------------------ CLI entry point

def carrierconfig(dev: Device, mode: str = "") -> bool:
    if mode not in ("", "list"):
        raise SystemExit(f"vblobs: carrierconfig: unknown mode {mode!r}")
    list_path = os.path.join(dev.dir, "carrierconfig.txt")
    with tempfile.TemporaryDirectory() as tmp:
        st = Stock(dev, tmp)
        files = collect(st.read, st.tree)
        if mode == "list":
            with open(list_path, "w", encoding="utf-8") as f:
                f.write(render_list(dev.build, files))
            print(
                f"carrierconfig: wrote {os.path.relpath(list_path, SRC)} "
                f"({len(files)} files); review the diff"
            )
            return True
        with open(list_path, encoding="utf-8") as f:
            listed = parse_list(f.read())
        errs = check(files, listed)
        for e in errs:
            print(f"carrierconfig: {e}")
        if errs:
            return False

        decoded = decode_stock_files(files)
        aosp_assets = AospCarrierAssets(os.path.join(SRC, "packages/apps/CarrierConfig/assets"))
        tp_path = os.path.join(
            SRC, "packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb"
        )
        with open(tp_path, encoding="utf-8") as f:
            aosp_rules = load_aosp_carrier_rules(f.read())
        ccm_path = os.path.join(
            SRC, "frameworks/base/telephony/java/android/telephony/CarrierConfigManager.java"
        )
        aosp_keys = extract_aosp_manager_keys(ccm_path)
        props = dev.raw.get("carrierconfig_stock_props", DEFAULT_STOCK_PROPS)

        vendor_defaults, vendor_blocks, vendor_no_sim = convert_to_aosp_rro(
            decoded, aosp_assets, aosp_rules, aosp_keys, props=props
        )

    out_dir = os.path.join(dev.dir, "carrierconfig")
    n_blocks, n_entries = write_rro(
        out_dir, dev.codename, dev.build, vendor_defaults, vendor_blocks, vendor_no_sim
    )
    # Remove any stale legacy VibeOSCarrierConfig directory staged under vendor/<oem>/<dev>/
    legacy = os.path.join(SRC, "vendor", dev.oem, dev.codename, "carrierconfig")
    if os.path.isdir(legacy):
        shutil.rmtree(legacy)

    print(
        f"carrierconfig: {len(files)} stock files, sha256 checked; "
        f"{len(vendor_defaults)} defaults, {n_blocks} blocks ({n_entries} overrides), "
        f"{len(vendor_no_sim)} no-sim keys -> {os.path.relpath(out_dir, SRC)}"
    )
    return True
