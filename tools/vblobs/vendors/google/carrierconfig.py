# SPDX-License-Identifier: Apache-2.0
"""carrierconfig (Google Pixel): convert stock CarrierSettings/*.pb into an AOSP RRO.

AOSP's packages/apps/CarrierConfig (com.android.carrierconfig) ships unchanged
on every VibeOS device. On Pixel devices, stock ships Google's proprietary
CarrierSettings.apk reading binary protobufs under product/etc/CarrierSettings/.
Rather than shipping Google's closed CarrierSettings app, this extractor reads
those verified stock protobufs on the host and emits minimal AOSP-format delta
overrides into a standard static runtime_resource_overlay targeting
com.android.carrierconfig:

  devices/<dev>/carrierconfig/
    Android.bp                    runtime_resource_overlay (--keep-raw-values)
    AndroidManifest.xml           static RRO targeting com.android.carrierconfig
    res/xml/vendor_defaults.xml   global baseline from default.pb (before assets)
    res/xml/vendor.xml            per-carrier AOSP overrides (after assets)
    res/xml/vendor_no_sim.xml     no-SIM GPS/PSDS overrides (after no_sim asset)

Protobuf schema source (clean-room pure-Python wire decoder; zero Google code):
  - AOSP platform/tools/carrier_settings (Apache-2.0):
    https://android.googlesource.com/platform/tools/carrier_settings
      proto/carrier_list.proto      (CarrierList, CarrierMap)
      proto/carrier_id.proto        (CarrierId: mcc_mnc=1, spn=2, imsi=3, gid1=4)
      proto/carrier_settings.proto  (MultiCarrierSettings, CarrierSettings)
      proto/carrier_config.proto    (CarrierConfig, Config: key=1, text=2, int=3,
                                     long=4, bool=5, text_array=6, int_array=7,
                                     bundle=8)
  - GrapheneOS CarrierConfig2 (MIT / Apache-2.0):
    https://github.com/GrapheneOS/platform_packages_apps_CarrierConfig2
      CarrierId.iccid_prefix = 6, CarrierConfig.Config.double_value = 9

AOSP CarrierConfig runtime references:
  - packages/apps/CarrierConfig/src/com/android/carrierconfig/DefaultCarrierConfigService.java:46-54,200-231,320-386
  - packages/apps/CarrierConfig/Android.bp:13 (--keep-raw-values)
  - frameworks/base/core/java/android/os/PersistableBundle.java:58,338 (<pbundle_as_map>)
  - packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb

Steps:
  carrierconfig <dev>        verify stock sha256s, decode .pb files, write RRO
  carrierconfig <dev> list   rewrite devices/<dev>/carrierconfig.txt from stock
"""

from __future__ import annotations

import collections
import hashlib
import os
import posixpath
import re
import shutil
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape

from ...config import SRC, Device, tool

CARRIER_SETTINGS_DIR = "/etc/CarrierSettings"
IMAGES = ("product",)

# Unshipped Google / carrier / legacy-modem packages that must never leak into
# VibeOS CarrierConfig XMLs. Note that AOSP packages/services/Iwlan ships as
# com.google.android.iwlan and is intentionally allowed.
FORBIDDEN_PKG_SUBSTRINGS = (
    "com.google.android.ims",
    "com.google.android.carrier",
    "com.google.android.carriersetup",
    "com.google.android.wfcactivation",
    "com.google.android.gms",
    "com.google.omadm",
    "com.google.android.apps.stargate",
    "com.google.android.apps.scone",
    "com.google.android.satellite",
    "com.google.android.dialer",
    "com.google.android.apps.privacy.wildlife",
    "com.google.android.tetheringentitlement",
    "com.verizon.",
    "com.shannon.",
)

# Standard AOSP CarrierConfigManager defaults for VoLTE/VoWiFi/VoNR/NR keys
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


class ProtoError(ValueError):
    """Raised on malformed protobuf wire data."""


# ------------------------------------------------------------------ protobuf wire decoder

def _read_varint(buf: bytes, pos: int) -> tuple[int, int]:
    val = 0
    shift = 0
    n = len(buf)
    while pos < n:
        b = buf[pos]
        pos += 1
        val |= (b & 0x7F) << shift
        if not (b & 0x80):
            return val, pos
        shift += 7
        if shift > 70:
            raise ProtoError(f"varint overflow at offset {pos}")
    raise ProtoError("truncated varint")


def _decode_fields(buf: bytes) -> list[tuple[int, int, int | bytes]]:
    """Decode raw protobuf wire fields -> [(field_number, wire_type, value)]."""
    pos = 0
    n = len(buf)
    out: list[tuple[int, int, int | bytes]] = []
    while pos < n:
        tag, pos = _read_varint(buf, pos)
        field_num = tag >> 3
        wire_type = tag & 0x07
        if field_num == 0:
            raise ProtoError(f"invalid field number 0 at offset {pos}")
        if wire_type == 0:  # varint
            val, pos = _read_varint(buf, pos)
        elif wire_type == 1:  # 64-bit fixed
            if pos + 8 > n:
                raise ProtoError("truncated fixed64")
            val = buf[pos : pos + 8]
            pos += 8
        elif wire_type == 2:  # length-delimited
            length, pos = _read_varint(buf, pos)
            if pos + length > n:
                raise ProtoError("truncated length-delimited field")
            val = buf[pos : pos + length]
            pos += length
        elif wire_type == 5:  # 32-bit fixed
            if pos + 4 > n:
                raise ProtoError("truncated fixed32")
            val = buf[pos : pos + 4]
            pos += 4
        else:
            raise ProtoError(f"unsupported wire type {wire_type} at offset {pos}")
        out.append((field_num, wire_type, val))
    return out


def _signed64(v: int) -> int:
    v &= (1 << 64) - 1
    return v - (1 << 64) if v >= (1 << 63) else v


def _signed32(v: int) -> int:
    # Protobuf encodes negative int32 as a 10-byte 64-bit two's complement varint.
    s = _signed64(v) & 0xFFFFFFFF
    return s - (1 << 32) if s >= (1 << 31) else s


def decode_carrier_config(buf: bytes) -> dict[str, dict]:
    """Decode com.google.carrier.CarrierConfig -> {key: {t: type, v: value}}.

    Field numbers from AOSP platform/tools/carrier_settings/proto/carrier_config.proto
    plus double_value=9 (GrapheneOS CarrierConfig2):
      CarrierConfig.config = 2 (repeated Config)
      Config.key = 1, text_value = 2, int_value = 3, long_value = 4,
      bool_value = 5, text_array = 6 (item = 1), int_array = 7 (item = 1),
      bundle = 8 (CarrierConfig), double_value = 9 (fixed64 IEEE-754).
    """
    out: dict[str, dict] = {}
    for fn, wt, val in _decode_fields(buf):
        if fn != 2 or wt != 2:
            continue
        assert isinstance(val, bytes)
        key: str | None = None
        parsed: dict | None = None
        for cfn, cwt, cval in _decode_fields(val):
            if cfn == 1 and cwt == 2:
                assert isinstance(cval, bytes)
                key = cval.decode("utf-8")
            elif cfn == 2 and cwt == 2:
                assert isinstance(cval, bytes)
                parsed = {"t": "string", "v": cval.decode("utf-8")}
            elif cfn == 3 and cwt == 0:
                assert isinstance(cval, int)
                parsed = {"t": "int", "v": _signed32(cval)}
            elif cfn == 4 and cwt == 0:
                assert isinstance(cval, int)
                parsed = {"t": "long", "v": _signed64(cval)}
            elif cfn == 5 and cwt == 0:
                assert isinstance(cval, int)
                parsed = {"t": "boolean", "v": bool(cval)}
            elif cfn == 6 and cwt == 2:
                assert isinstance(cval, bytes)
                items = [
                    av.decode("utf-8")
                    for af, aw, av in _decode_fields(cval)
                    if af == 1 and aw == 2 and isinstance(av, bytes)
                ]
                parsed = {"t": "string-array", "v": items}
            elif cfn == 7 and cwt == 2:
                assert isinstance(cval, bytes)
                items_int: list[int] = []
                for af, aw, av in _decode_fields(cval):
                    if af != 1:
                        continue
                    if aw == 0 and isinstance(av, int):
                        items_int.append(_signed32(av))
                    elif aw == 2 and isinstance(av, bytes):
                        # Support packed repeated int32 defensively.
                        p = 0
                        while p < len(av):
                            iv, p = _read_varint(av, p)
                            items_int.append(_signed32(iv))
                parsed = {"t": "int-array", "v": items_int}
            elif cfn == 8 and cwt == 2:
                assert isinstance(cval, bytes)
                parsed = {"t": "bundle", "v": decode_carrier_config(cval)}
            elif cfn == 9 and cwt == 1:
                assert isinstance(cval, bytes)
                parsed = {"t": "double", "v": struct.unpack("<d", cval)[0]}
            else:
                raise ProtoError(f"unexpected Config field {cfn} (wire type {cwt}) for key {key!r}")
        if key is not None:
            out[key] = parsed if parsed is not None else {"t": "null", "v": None}
    return out


def decode_carrier_settings(buf: bytes) -> tuple[str, dict[str, dict]]:
    """Decode com.google.carrier.CarrierSettings -> (canonical_name, config_dict).

    Field numbers from AOSP platform/tools/carrier_settings/proto/carrier_settings.proto:
      canonical_name = 1, version = 2, apns = 3, configs = 4, last_modified = 8.
    """
    canonical_name = ""
    configs: dict[str, dict] = {}
    for fn, wt, val in _decode_fields(buf):
        if fn == 1 and wt == 2 and isinstance(val, bytes):
            canonical_name = val.decode("utf-8")
        elif fn == 4 and wt == 2 and isinstance(val, bytes):
            configs.update(decode_carrier_config(val))
    return canonical_name, configs


def decode_multi_carrier_settings(buf: bytes) -> dict[str, dict[str, dict]]:
    """Decode com.google.carrier.MultiCarrierSettings -> {canonical_name: config_dict}.

    Field numbers from AOSP platform/tools/carrier_settings/proto/carrier_settings.proto:
      version = 1, setting = 2 (repeated CarrierSettings).
    """
    out: dict[str, dict[str, dict]] = {}
    for fn, wt, val in _decode_fields(buf):
        if fn == 2 and wt == 2 and isinstance(val, bytes):
            cname, cfg = decode_carrier_settings(val)
            if cname:
                out[cname] = cfg
    return out


def decode_carrier_list(buf: bytes) -> list[tuple[str, list[dict[str, str]]]]:
    """Decode com.google.carrier.CarrierList -> [(canonical_name, [CarrierId dict])].

    Field numbers from AOSP platform/tools/carrier_settings/proto/carrier_list.proto
    and carrier_id.proto (plus iccid_prefix = 6 from GrapheneOS CarrierConfig2):
      CarrierList.entry = 1 (repeated CarrierMap), version = 2
      CarrierMap.canonical_name = 1, carrier_id = 2 (repeated CarrierId)
      CarrierId: mcc_mnc = 1, spn = 2, imsi = 3, gid1 = 4, iccid_prefix = 6.
    """
    id_names = {1: "mcc_mnc", 2: "spn", 3: "imsi", 4: "gid1", 6: "iccid_prefix"}
    out: list[tuple[str, list[dict[str, str]]]] = []
    for fn, wt, val in _decode_fields(buf):
        if fn != 1 or wt != 2 or not isinstance(val, bytes):
            continue
        cname = ""
        cids: list[dict[str, str]] = []
        for cfn, cwt, cval in _decode_fields(val):
            if cfn == 1 and cwt == 2 and isinstance(cval, bytes):
                cname = cval.decode("utf-8")
            elif cfn == 2 and cwt == 2 and isinstance(cval, bytes):
                cid: dict[str, str] = {}
                for idf, idw, idv in _decode_fields(cval):
                    if idf in id_names and idw == 2 and isinstance(idv, bytes):
                        cid[id_names[idf]] = idv.decode("utf-8")
                if cid:
                    cids.append(cid)
        if cname:
            out.append((cname, cids))
    return out


# ------------------------------------------------------------------ stock manifest & extraction

def module_name(codename: str) -> str:
    return f"VibeOS{codename.capitalize()}CarrierConfigRes"


def overlay_package(codename: str) -> str:
    return f"org.vibeos.overlay.{codename}.carrierconfig"


def split_source(src: str) -> tuple[str, str]:
    image, _, path = src.partition(":")
    return image, path


def parse_list(text: str) -> dict[str, str]:
    """devices/<dev>/carrierconfig.txt -> {source: sha256}."""
    out: dict[str, str] = {}
    for n, line in enumerate(text.splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.rsplit(None, 1)
        if len(parts) != 2 or not re.fullmatch(r"[0-9a-f]{64}", parts[1]):
            raise SystemExit(f"carrierconfig.txt:{n}: expected '<image>:<path> <sha256>'")
        src = parts[0]
        image, path = split_source(src)
        if image not in IMAGES or not path.startswith("/") or ".." in path.split("/"):
            raise SystemExit(f"carrierconfig.txt:{n}: bad source {src}")
        if src in out:
            raise SystemExit(f"carrierconfig.txt:{n}: {src} listed twice")
        out[src] = parts[1]
    return out


def render_list(build: str, files: dict[str, bytes]) -> str:
    lines = [
        f"# Stock CarrierSettings protobufs from {build}.",
        "# Verified by `vos blobs carrierconfig` and converted into an AOSP RRO",
        "# targeting com.android.carrierconfig. Regenerate after a stock update",
        "# with `vos blobs carrierconfig <dev> list`.",
        "# Format: <image>:<path> <sha256>",
    ]
    for src in sorted(files):
        lines.append(f"{src} {hashlib.sha256(files[src]).hexdigest()}")
    return "\n".join(lines) + "\n"


def check(files: dict[str, bytes], listed: dict[str, str]) -> list[str]:
    errs: list[str] = []
    for src in sorted(set(files) | set(listed)):
        if src not in listed:
            errs.append(f"{src}: in stock but not in carrierconfig.txt")
        elif src not in files:
            errs.append(f"{src}: in carrierconfig.txt but missing from stock")
        else:
            got = hashlib.sha256(files[src]).hexdigest()
            if got != listed[src]:
                errs.append(f"{src}: sha256 {got[:12]} != {listed[src][:12]}")
    return errs


def collect_from_tree(tree_fn) -> dict[str, bytes]:
    """Read all product:/etc/CarrierSettings/*.pb via tree_fn(image, dir_path)."""
    entries = tree_fn("product", CARRIER_SETTINGS_DIR)
    out: dict[str, bytes] = {}
    for rel, data in sorted(entries.items()):
        if not rel.endswith(".pb"):
            continue
        out[f"product:{CARRIER_SETTINGS_DIR}/{rel}"] = data
    if f"product:{CARRIER_SETTINGS_DIR}/carrier_list.pb" not in out:
        raise SystemExit("carrierconfig: stock product image missing /etc/CarrierSettings/carrier_list.pb")
    if f"product:{CARRIER_SETTINGS_DIR}/default.pb" not in out:
        raise SystemExit("carrierconfig: stock product image missing /etc/CarrierSettings/default.pb")
    return out


class Stock:
    """Read /etc/CarrierSettings from stock product.img via fsck.erofs."""

    def __init__(self, dev: Device, tmp: str):
        self.dev = dev
        self.tmp = tmp

    def tree(self, image: str, path: str) -> dict[str, bytes]:
        img = self.dev.path("unpacked", "IMAGES", f"{image}.img")
        if not os.path.exists(img):
            raise SystemExit(f"carrierconfig: missing stock image {img}")
        out_dir = os.path.join(self.tmp, image)
        os.makedirs(out_dir, exist_ok=True)
        r = subprocess.run(
            [tool("fsck.erofs"), f"--extract={out_dir}", f"--path={path}", "--no-preserve", img],
            capture_output=True,
            text=True,
        )
        if r.returncode != 0:
            raise SystemExit(f"carrierconfig: cannot extract {image}:{path}: {r.stderr.strip()}")
        root = out_dir
        found: dict[str, bytes] = {}
        if not os.path.isdir(root):
            return found
        for dp, _, fns in os.walk(root):
            for fn in sorted(fns):
                full = os.path.join(dp, fn)
                if not os.path.isfile(full):
                    continue
                rel = posixpath.normpath(os.path.relpath(full, root).replace(os.sep, "/"))
                with open(full, "rb") as f:
                    found[rel] = f.read()
        return found


# ------------------------------------------------------------------ AOSP CarrierConfig helpers

def _empty(s: str | None) -> bool:
    return s is None or s == ""


def _parse_xml_value(el: ET.Element) -> tuple[str, dict]:
    name = el.attrib["name"]
    tag = el.tag
    if tag == "null":
        return name, {"t": "null", "v": None}
    if tag == "boolean":
        return name, {"t": "boolean", "v": el.attrib["value"].lower() == "true"}
    if tag == "int":
        return name, {"t": "int", "v": int(el.attrib["value"])}
    if tag == "long":
        return name, {"t": "long", "v": int(el.attrib["value"])}
    if tag == "double":
        return name, {"t": "double", "v": float(el.attrib["value"])}
    if tag == "string":
        return name, {"t": "string", "v": el.attrib["value"] if "value" in el.attrib else (el.text or "")}
    if tag == "int-array":
        return name, {"t": "int-array", "v": [int(i.attrib["value"]) for i in el if i.tag == "item"]}
    if tag == "long-array":
        return name, {"t": "long-array", "v": [int(i.attrib["value"]) for i in el if i.tag == "item"]}
    if tag == "double-array":
        return name, {"t": "double-array", "v": [float(i.attrib["value"]) for i in el if i.tag == "item"]}
    if tag == "boolean-array":
        return name, {
            "t": "boolean-array",
            "v": [i.attrib["value"].lower() == "true" for i in el if i.tag == "item"],
        }
    if tag == "string-array":
        items = []
        for i in el:
            if i.tag == "item":
                if "value" in i.attrib:
                    items.append(i.attrib["value"])
                elif i.text is not None:
                    items.append(i.text)
                else:
                    items.append(None)
        return name, {"t": "string-array", "v": items}
    if tag == "pbundle_as_map":
        sub = {}
        for c in el:
            k, v = _parse_xml_value(c)
            sub[k] = v
        return name, {"t": "bundle", "v": sub}
    raise ValueError(f"unknown CarrierConfig XML tag <{tag}>")


def _parse_blocks_bytes(raw: bytes) -> list[tuple[list[tuple[str, str]], ET.Element]]:
    """[(attrs, element)] of <carrier_config> elements in an XML document."""
    p = ET.XMLPullParser(events=("start", "end"))
    p.feed(raw)
    out: list[tuple[list[tuple[str, str]], ET.Element]] = []
    try:
        for ev, el in p.read_events():
            if ev == "end" and el.tag == "carrier_config":
                out.append((list(el.attrib.items()), el))
        p.close()
    except ET.ParseError as e:
        if "no element found" not in str(e):
            raise
    for ev, el in p.read_events():
        if ev == "end" and el.tag == "carrier_config":
            out.append((list(el.attrib.items()), el))
    return out


class Sim:
    """Simulated SIM identity for AOSP carrier-ID resolution and filter evaluation."""

    def __init__(
        self,
        mccmnc: str,
        imsi: str | None = None,
        gid1: str | None = None,
        gid2: str | None = None,
        spn: str | None = None,
        iccid: str | None = None,
    ):
        self.mccmnc = mccmnc
        self.mcc = mccmnc[:3]
        self.mnc = mccmnc[3:]
        self.imsi = imsi
        self.gid1 = gid1
        self.gid2 = gid2
        self.spn = spn
        self.iccid = iccid
        self.cid = -1
        self.scid = -1
        self.mccmnc_cid = -1


def aosp_check_filters(attrs: list[tuple[str, str]], sim: Sim | None) -> bool:
    """Exact mirror of AOSP DefaultCarrierConfigService.checkFilters
    (packages/apps/CarrierConfig/src/com/android/carrierconfig/DefaultCarrierConfigService.java:320-386)."""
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


def read_aosp_xml_bytes(raw: bytes, sim: Sim | None) -> dict[str, dict]:
    out: dict[str, dict] = {}
    for attrs, el in _parse_blocks_bytes(raw):
        if not aosp_check_filters(attrs, sim):
            continue
        for c in el:
            k, v = _parse_xml_value(c)
            out[k] = v
    return out


class AospCarrierAssets:
    """Loader for unchanged AOSP packages/apps/CarrierConfig/assets/."""

    def __init__(self, assets_dir: str):
        self.assets_dir = assets_dir
        self.files = sorted(f for f in os.listdir(assets_dir) if f.endswith(".xml"))
        self.cid_map: dict[int, str] = {}
        for fn in self.files:
            m = re.match(r"carrier_config_carrierid_(\d+)_", fn)
            if m:
                self.cid_map.setdefault(int(m.group(1)), fn)
        self._cache: dict[str, list] = {}

    def _blocks(self, fn: str) -> list:
        if fn not in self._cache:
            with open(os.path.join(self.assets_dir, fn), "rb") as f:
                self._cache[fn] = _parse_blocks_bytes(f.read())
        return self._cache[fn]

    def _read(self, fn: str, sim: Sim | None) -> dict[str, dict]:
        out: dict[str, dict] = {}
        for attrs, el in self._blocks(fn):
            if not aosp_check_filters(attrs, sim):
                continue
            for c in el:
                k, v = _parse_xml_value(c)
                out[k] = v
        return out

    def load_no_sim(self) -> dict[str, dict]:
        if "carrier_config_no_sim.xml" in self.files:
            return self._read("carrier_config_no_sim.xml", None)
        return {}

    def load_sim(self, sim: Sim) -> dict[str, dict]:
        cfg: dict[str, dict] = {}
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
        ks: set[str] = set()
        for fn in self.files:
            for _, el in self._blocks(fn):
                for c in el:
                    if "name" in c.attrib:
                        ks.add(c.attrib["name"])
        return ks


def load_aosp_carrier_rules(textpb: str) -> list[dict]:
    """Parse TelephonyProvider assets/latest_carrier_id/carrier_list.textpb."""
    rules: list[dict] = []
    cid = parent = None
    in_attr = False
    cur: dict | None = None
    for line in textpb.splitlines():
        s = line.strip()
        if s == "carrier_id {":
            cid = parent = None
        elif s.startswith("canonical_id:"):
            cid = int(s.split(":", 1)[1].strip())
        elif s.startswith("parent_canonical_id:"):
            parent = int(s.split(":", 1)[1].strip())
        elif s == "carrier_attribute {":
            in_attr = True
            cur = {
                "cid": cid,
                "parent": parent if parent is not None else -1,
                "mccmnc": [],
                "imsi": [],
                "spn": [],
                "gid1": [],
                "gid2": [],
                "iccid": [],
                "plmn": [],
                "apn": [],
            }
        elif s == "}" and in_attr:
            in_attr = False
            if cur is not None:
                rules.append(cur)
        elif in_attr and cur is not None:
            m = re.match(r'(\w+):\s*"(.*)"$', s)
            if not m:
                continue
            k, v = m.group(1), m.group(2)
            v = v.encode("utf-8").decode("unicode_escape")
            if k == "mccmnc_tuple":
                cur["mccmnc"].append(v)
            elif k == "imsi_prefix_xpattern":
                cur["imsi"].append(v)
            elif k == "spn":
                cur["spn"].append(v)
            elif k == "gid1":
                cur["gid1"].append(v)
            elif k == "gid2":
                cur["gid2"].append(v)
            elif k == "iccid_prefix":
                cur["iccid"].append(v)
            elif k == "plmn":
                cur["plmn"].append(v)
            elif k == "preferred_apn":
                cur["apn"].append(v)
    return rules


def _xpattern_match(pat: str, val: str) -> bool:
    if len(val) < len(pat):
        return False
    for a, b in zip(pat.lower(), val.lower()):
        if a != "x" and a != b:
            return False
    return True


def _rule_score(rule: dict, sim: Sim) -> int:
    if sim.mccmnc not in rule["mccmnc"]:
        return 0
    if rule["plmn"] or rule["apn"]:
        return 0
    score = 256
    if rule["imsi"]:
        if sim.imsi is None or not any(_xpattern_match(p, sim.imsi) for p in rule["imsi"]):
            return 0
        score += 128
    if rule["iccid"]:
        if sim.iccid is None or not any(sim.iccid.lower().startswith(p.lower()) for p in rule["iccid"]):
            return 0
        score += 64
    if rule["gid1"]:
        if sim.gid1 is None or not any(sim.gid1.lower().startswith(g.lower()) for g in rule["gid1"]):
            return 0
        score += 32
    if rule["gid2"]:
        if sim.gid2 is None or not any(sim.gid2.lower().startswith(g.lower()) for g in rule["gid2"]):
            return 0
        score += 16
    if rule["spn"]:
        if sim.spn is None or not any(s.lower() == sim.spn.lower() for s in rule["spn"]):
            return 0
        score += 2
    return score


def index_aosp_carrier_rules(rules: list[dict]) -> dict[str, list[dict]]:
    by_mm: dict[str, list[dict]] = collections.defaultdict(list)
    for r in rules:
        for mm in r["mccmnc"]:
            by_mm[mm].append(r)
    return by_mm


def resolve_aosp_carrier_id(sim: Sim, rules_by_mm: dict[str, list[dict]]) -> None:
    best_score = 0
    best_rule = None
    mm_only = -1
    for r in rules_by_mm.get(sim.mccmnc, ()):
        if not any((r["imsi"], r["iccid"], r["gid1"], r["gid2"], r["spn"], r["plmn"], r["apn"])):
            mm_only = r["cid"]
        sc = _rule_score(r, sim)
        if sc > best_score:
            best_score = sc
            best_rule = r
    sim.mccmnc_cid = mm_only
    if best_rule is not None:
        sim.scid = best_rule["cid"]
        sim.cid = best_rule["parent"] if best_rule["parent"] != -1 else best_rule["cid"]
    else:
        sim.scid = sim.cid = -1


def extract_aosp_keys_from_java(path: str) -> set[str]:
    """Extract CarrierConfig key constants (including multiline PREFIX/KEY_PREFIX) from AOSP Java."""
    with open(path, encoding="utf-8", errors="ignore") as f:
        text = f.read()
    keys = set(re.findall(r'"([a-zA-Z0-9_.-]+)"', text))
    # Track per-class KEY_PREFIX / PREFIX constants across multi-line concatenations.
    parts = re.split(r'((?:KEY_)?PREFIX\s*=\s*"[a-z0-9_.]+")', text)
    prefix = ""
    for part in parts:
        pm = re.match(r'(?:KEY_)?PREFIX\s*=\s*"([a-z0-9_.]+)"', part)
        if pm:
            prefix = pm.group(1)
        elif prefix:
            for km in re.findall(r'(?:KEY_)?PREFIX\s*\+\s*"([^"]+)"', part):
                keys.add(prefix + km)
    return keys


def collect_aosp_allowed_keys(src_root: str, aosp_assets: AospCarrierAssets) -> set[str]:
    """Build the set of CarrierConfig keys consumed by shipped AOSP components."""
    keys = set(aosp_assets.all_keys())
    java_files = [
        os.path.join(src_root, "frameworks/base/telephony/java/android/telephony/CarrierConfigManager.java"),
        os.path.join(src_root, "frameworks/base/services/core/java/com/android/server/location/gnss/GnssConfiguration.java"),
    ]
    java_dirs = [
        os.path.join(src_root, "packages/services/Iwlan/src"),
        os.path.join(src_root, "packages/services/QualifiedNetworksService/src"),
        os.path.join(src_root, "packages/modules/ImsStack/java/src"),
        os.path.join(src_root, "packages/modules/GenericBootstrappingArchitecture/src"),
        os.path.join(src_root, "packages/apps/CellBroadcastReceiver/src"),
        os.path.join(src_root, "packages/modules/Wifi/service/java"),
    ]
    for p in java_files:
        if os.path.isfile(p):
            keys |= extract_aosp_keys_from_java(p)
    for d in java_dirs:
        if not os.path.isdir(d):
            continue
        for dp, _, fns in os.walk(d):
            for fn in fns:
                if fn.endswith(".java"):
                    keys |= extract_aosp_keys_from_java(os.path.join(dp, fn))
    # Drop Google-only / entitlement / RIL-ext / metadata keys even if referenced in comments/stubs.
    keys -= {"mccmnc", "mcc", "mnc"}
    return keys


# ------------------------------------------------------------------ filtering & conversion

def _contains_forbidden_pkg(s: str) -> bool:
    return any(sub in s for sub in FORBIDDEN_PKG_SUBSTRINGS)


def _filter_value(val: dict) -> dict | None:
    """Filter forbidden unshipped Google/carrier packages out of a value.

    Returns None when the entire key must be dropped.
    """
    t, v = val["t"], val["v"]
    if t == "string":
        if _contains_forbidden_pkg(v or ""):
            return None
        return val
    if t == "string-array":
        kept = [s for s in v if s is None or not _contains_forbidden_pkg(s)]
        if len(kept) != len(v) and not kept:
            return None
        return {"t": "string-array", "v": kept}
    if t == "bundle":
        sub = {}
        for ck, cv in v.items():
            fv = _filter_value(cv)
            if fv is not None:
                sub[ck] = fv
        return {"t": "bundle", "v": sub}
    return val


def filter_carrier_bundle(raw_cfg: dict[str, dict], allowed_keys: set[str]) -> dict[str, dict]:
    """Keep only known AOSP CarrierConfig keys without unshipped Google/carrier packages."""
    out: dict[str, dict] = {}
    for k, v in raw_cfg.items():
        if k not in allowed_keys:
            continue
        if k.startswith(("rilext.", "imsserviceentitlement.", "com.google.", "vendor.")):
            continue
        fv = _filter_value(v)
        if fv is not None:
            out[k] = fv
    return out


def imsi_prefix_to_regex(prefix: str) -> str:
    """Convert CarrierId IMSI x-pattern prefix (e.g. '302720x84') to AOSP full-match regex."""
    pat = "".join("[0-9]" if c in ("x", "X") else re.escape(c) for c in prefix)
    return pat + ".*"


def spn_to_regex(spn: str) -> str:
    """Convert CarrierId literal SPN to AOSP full-match regex (escaping control chars cleanly)."""
    parts = []
    for ch in spn:
        if ch == "\r":
            parts.append(r"\r")
        elif ch == "\n":
            parts.append(r"\n")
        elif ch == "\t":
            parts.append(r"\t")
        else:
            parts.append(re.escape(ch))
    return "".join(parts)


def sim_from_carrier_id(cid: dict[str, str]) -> Sim:
    mm = cid["mcc_mnc"]
    imsi = cid.get("imsi")
    if imsi:
        imsi_val = re.sub(r"[xX]", "0", imsi)
        imsi_val = imsi_val + "0" * max(0, 15 - len(imsi_val))
    else:
        imsi_val = mm + "0" * max(0, 15 - len(mm))
    iccid = cid.get("iccid_prefix")
    if iccid:
        iccid = iccid + "0" * max(0, 19 - len(iccid))
    return Sim(
        mccmnc=mm,
        imsi=imsi_val,
        gid1=cid.get("gid1"),
        spn=cid.get("spn"),
        iccid=iccid,
    )


def load_all_pb_files(
    pb_files: dict[str, bytes],
) -> tuple[list[tuple[str, list[dict[str, str]]]], dict[str, dict[str, dict]]]:
    """Decode all stock CarrierSettings/*.pb -> (carrier_list_entries, {canonical_name: cfg})."""
    cl_key = f"product:{CARRIER_SETTINGS_DIR}/carrier_list.pb"
    carrier_list = decode_carrier_list(pb_files[cl_key])

    settings: dict[str, dict[str, dict]] = {}
    for src, data in sorted(pb_files.items()):
        bn = posixpath.basename(src)
        if bn == "carrier_list.pb":
            continue
        if bn == "others.pb":
            settings.update(decode_multi_carrier_settings(data))
        else:
            cname, cfg = decode_carrier_settings(data)
            if cname:
                settings[cname] = cfg
    return carrier_list, settings


def convert_to_aosp_rro(
    pb_files: dict[str, bytes],
    aosp_assets: AospCarrierAssets,
    aosp_carrier_rules: list[dict],
    allowed_keys: set[str],
) -> tuple[dict[str, dict], list[tuple[list[tuple[str, str]], dict[str, dict]]], dict[str, dict]]:
    """Convert stock CarrierSettings/*.pb into (vendor_defaults, vendor_blocks, vendor_no_sim)."""
    carrier_list, settings = load_all_pb_files(pb_files)
    rules_by_mm = index_aosp_carrier_rules(aosp_carrier_rules)

    # 1. Global baseline from default.pb -> vendor_defaults.xml (loaded BEFORE AOSP assets).
    raw_default = settings.get("default", {})
    vendor_defaults = filter_carrier_bundle(raw_default, allowed_keys)

    # 2. No-SIM GPS/PSDS overrides -> vendor_no_sim.xml (loaded AFTER carrier_config_no_sim.xml).
    nosim_aosp = aosp_assets.load_no_sim()
    vendor_no_sim = {
        k: v
        for k, v in vendor_defaults.items()
        if k.startswith("gps.") and nosim_aosp.get(k) != v
    }

    # 3. Evaluate effective stock config for every non-test CarrierId entry in carrier_list.pb.
    records = []
    for cname, cids in carrier_list:
        if cname == "default":
            continue
        carrier_cfg = filter_carrier_bundle(settings.get(cname, {}), allowed_keys)
        target = dict(vendor_defaults)
        target.update(carrier_cfg)
        for cid in cids:
            mm = cid.get("mcc_mnc", "")
            if not mm or not mm.isdigit() or len(mm) not in (5, 6):
                continue
            if mm.startswith(("000", "001", "999")):
                continue
            sim = sim_from_carrier_id(cid)
            resolve_aosp_carrier_id(sim, rules_by_mm)
            aosp_b = aosp_assets.load_sim(sim)
            records.append((cname, sim, cid, target, aosp_b))

    # 4. Detect bare-mccmnc home MNOs and AOSP carrier-ID uniqueness.
    def _canonical(d: dict) -> tuple:
        return tuple(sorted((k, repr(v)) for k, v in d.items()))

    bare_mccmncs: set[str] = set()
    scid_targets: dict[int, set] = collections.defaultdict(set)
    scid_mm_targets: dict[tuple[int, str], set] = collections.defaultdict(set)
    iccid_only_counts: collections.Counter = collections.Counter()

    for cname, sim, cid, target, _ in records:
        has_mvno = any(cid.get(k) for k in ("imsi", "gid1", "spn", "iccid_prefix"))
        if not has_mvno:
            bare_mccmncs.add(cid["mcc_mnc"])
        elif cid.get("iccid_prefix") and not any(cid.get(k) for k in ("imsi", "gid1", "spn")):
            iccid_only_counts[(cid["mcc_mnc"], cname)] += 1
        if sim.scid != -1:
            ct = _canonical(target)
            scid_targets[sim.scid].add(ct)
            scid_mm_targets[(sim.scid, sim.mccmnc)].add(ct)

    primary_iccid_cname: dict[str, tuple[str, int]] = {}
    for (mm, cname), cnt in sorted(iccid_only_counts.items()):
        if mm in bare_mccmncs:
            continue
        if mm not in primary_iccid_cname or cnt > primary_iccid_cname[mm][1]:
            primary_iccid_cname[mm] = (cname, cnt)

    def _filters_for(cname: str, sim: Sim, cid: dict[str, str]) -> list[tuple[int, list[tuple[str, str]]]]:
        mm = cid["mcc_mnc"]
        mcc, mnc = mm[:3], mm[3:]
        has_mvno = any(cid.get(k) for k in ("imsi", "gid1", "spn", "iccid_prefix"))
        if not has_mvno:
            return [(0, [("mcc", mcc), ("mnc", mnc)])]
        # Prefer AOSP carrier ID when TelephonyProvider uniquely identifies this MVNO
        # (handles GID1 FF-padding and ICCID prefixes natively).
        if sim.scid != -1 and sim.scid != sim.mccmnc_cid:
            if len(scid_targets[sim.scid]) == 1:
                return [(1, [("cid", str(sim.scid)), ("name", cname)])]
            if len(scid_mm_targets[(sim.scid, mm)]) == 1:
                return [(1, [("cid", str(sim.scid)), ("mcc", mcc), ("mnc", mnc), ("name", cname)])]
        extra: list[tuple[str, str]] = []
        if cid.get("imsi"):
            extra.append(("imsi", imsi_prefix_to_regex(cid["imsi"])))
        if cid.get("spn"):
            extra.append(("spn", spn_to_regex(cid["spn"])))
        if cid.get("gid1"):
            extra.append(("gid1", cid["gid1"]))
        if extra:
            return [(2, [("mcc", mcc), ("mnc", mnc)] + extra)]
        # ICCID-only entry without a distinct AOSP carrier ID: promote to mcc+mnc ONLY
        # when no home MNO owns bare mcc+mnc (never overwrite a home MNO with a roaming SIM).
        if mm not in bare_mccmncs and primary_iccid_cname.get(mm, (None,))[0] == cname:
            return [(0, [("mcc", mcc), ("mnc", mnc)])]
        return []

    # 5. Order blocks by specificity tier and compute minimal deltas against AOSP runtime.
    items = []
    seen = set()
    for rec in records:
        cname, sim, cid, target, aosp_b = rec
        for tier, attrs in _filters_for(cname, sim, cid):
            key = tuple(a for a in attrs if a[0] != "name")
            if key in seen:
                continue
            seen.add(key)
            items.append((tier, attrs, rec))
    items.sort(key=lambda x: (x[0], tuple(a for a in x[1] if a[0] != "name")))

    vendor_blocks: list[tuple[list[tuple[str, str]], dict[str, dict]]] = []
    for _, attrs, rec in items:
        _, sim, _, target, aosp_b = rec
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
    blocks: list[tuple[list[tuple[str, str]], dict[str, dict]]], comment: str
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
        "// Static RRO delivering device carrier-config overrides decoded from stock\n"
        "// product/etc/CarrierSettings/*.pb to unchanged AOSP packages/apps/CarrierConfig.\n"
        "// References:\n"
        "// - AOSP platform/tools/carrier_settings/proto/ (Apache-2.0 protobuf schema)\n"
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
    vendor_defaults: dict[str, dict],
    vendor_blocks: list[tuple[list[tuple[str, str]], dict[str, dict]]],
    vendor_no_sim: dict[str, dict],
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
        files = collect_from_tree(st.tree)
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

        aosp_assets = AospCarrierAssets(os.path.join(SRC, "packages/apps/CarrierConfig/assets"))
        tp_path = os.path.join(
            SRC, "packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb"
        )
        with open(tp_path, encoding="utf-8") as f:
            aosp_rules = load_aosp_carrier_rules(f.read())
        allowed_keys = collect_aosp_allowed_keys(SRC, aosp_assets)

        vendor_defaults, vendor_blocks, vendor_no_sim = convert_to_aosp_rro(
            files, aosp_assets, aosp_rules, allowed_keys
        )

    out_dir = os.path.join(dev.dir, "carrierconfig")
    n_blocks, n_entries = write_rro(
        out_dir, dev.codename, dev.build, vendor_defaults, vendor_blocks, vendor_no_sim
    )
    legacy = os.path.join(SRC, "vendor", dev.oem, dev.codename, "carrierconfig")
    if os.path.isdir(legacy):
        shutil.rmtree(legacy)

    print(
        f"carrierconfig: {len(files)} stock files, sha256 checked; "
        f"{len(vendor_defaults)} defaults, {n_blocks} blocks ({n_entries} overrides), "
        f"{len(vendor_no_sim)} no-sim keys -> {os.path.relpath(out_dir, SRC)}"
    )
    return True
