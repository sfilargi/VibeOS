#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Expected stock carrier-config bundles, for the CarrierConfig replay test.

An implementation of stock OxygenOS's carrier-config merge (macan,
17.0.1.200EX01) separate from the app's Java one, after the research simulator
telephony-re/tools/cc_eval.py, corrected where that simplified stock:

- values are read as XmlUtils does (Integer.parseInt, true/false in any case,
  <map> and <pbundle_as_map> as nested bundles);
- the Oplus carrier-id assets fall back to the mccmnc file only when no file
  name matched (OplusCarrierConfigService.onLoadCarrierIdConfig);
- oplusOperator="" passes (equalsIgnoreCase of the unset property);
- each SIM's Oplus carrier id is resolved as stock resolves it
  (OplusCarrierIdResolver over the OplusCarrierId.db rows, in the order SQLite
  returns them: this uses sqlite3 with the stock table and query), not taken
  from the carrier the SIM was made for;
- a carrier listed only by IMSI range gets an IMSI inside its first range.

It reads the data the app ships (vendor/<oem>/<dev>/carrierconfig/data) and
stock's AOSP carrier id list (../test/carrier_list.textpb), makes one SIM per Oplus carrier as
cc_eval does (its first non-test siminfo row), and writes JSON: per SIM its
identity and AOSP carrier ids (stock's list), the resolved Oplus carrier id, the
full stock bundle, and what stock reports for VoLTE/VoWiFi/VoNR. It also
reports the SIMs that VibeOS's own carrier id list (the tree's TelephonyProvider)
gives other ids, and whether that changes their bundle; and, with cc_rows.json
from the research, where the two simulators disagree.

  gen_expected.py <data dir> <stock carrier_list.textpb> <VibeOS carrier_list.textpb> <out.json> [cc_rows.json]
"""

import collections
import json
import os
import re
import sqlite3
import sys
import xml.etree.ElementTree as ET

# Stock values of the filter properties (stock Build.DEVICE/BOARD, my_region build.prop).
PROPS = {"device": "OP612DL1", "board": "canoe", "vendorSku": "alor", "hardwareSku": "15", "sku": "",
         "regionmark": "US", "config_for_opeartor": ""}


class XmlError(Exception):
    pass


# ------------------------------------------------------------------ values (XmlUtils)
def jint(s, bits=32):
    if s is None or not re.fullmatch(r"[+-]?[0-9]+", s):
        raise XmlError(f"bad int {s!r}")
    v = int(s)
    if not -(1 << (bits - 1)) <= v < (1 << (bits - 1)):
        raise XmlError(f"int out of range {s!r}")
    return v


def jbool(s):
    if s is not None and s.lower() in ("true", "false"):
        return s.lower() == "true"
    raise XmlError(f"bad boolean {s!r}")


def jdouble(s):
    try:
        return float(s)
    except (TypeError, ValueError):
        raise XmlError(f"bad double {s!r}")


def value(e):
    """(name, {"t": type, "v": value}) of one XmlUtils value element."""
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
        conv = {"int": jint, "long": lambda s: jint(s, 64), "double": jdouble, "boolean": jbool}[t]
        return name, {"t": t, "v": conv(a.get("value"))}
    if t in ("int-array", "long-array", "double-array", "string-array", "boolean-array"):
        num = jint(a.get("num"))
        items = list(e)
        if any(i.tag != "item" for i in items) or len(items) > num:
            raise XmlError(f"bad <{t}>")
        conv = {"int-array": jint, "long-array": lambda s: jint(s, 64), "double-array": jdouble,
                "string-array": lambda s: s, "boolean-array": jbool}[t]
        vals = [conv(i.attrib.get("value")) for i in items]
        if len(vals) < num:  # Java leaves the rest at the array default
            pad = {"int-array": 0, "long-array": 0, "double-array": 0.0, "string-array": None,
                   "boolean-array": False}[t]
            vals += [pad] * (num - len(vals))
        return name, {"t": t, "v": vals}
    if t in ("map", "pbundle_as_map"):
        return name, {"t": "bundle", "v": dict(value(c) for c in e)}
    raise XmlError(f"unsupported tag <{t}>")


def blocks(path):
    """[(attribute list, element)] of the <carrier_config> elements of a file, read
    as Android's KXmlParser reads it (an unclosed root at the end is accepted)."""
    p = ET.XMLPullParser(events=("start", "end"))
    with open(path, "rb") as f:
        p.feed(f.read())
    out = []
    try:
        for ev, el in p.read_events():
            if ev == "end" and el.tag == "carrier_config":
                out.append((list(el.attrib.items()), el))
        p.close()
    except ET.ParseError as e:
        if "no element found" not in str(e):
            raise XmlError(str(e))
    for ev, el in p.read_events():
        if ev == "end" and el.tag == "carrier_config":
            out.append((list(el.attrib.items()), el))
    return out


# ------------------------------------------------------------------ filters (stock checkFilters)
class Sim:
    def __init__(self, mccmnc, gid1=None, gid2=None, spn=None, imsi=None, iccid=None):
        self.mccmnc, self.mcc, self.mnc = mccmnc, mccmnc[:3], mccmnc[3:]
        self.gid1, self.gid2, self.spn, self.imsi, self.iccid = gid1, gid2, spn, imsi, iccid
        self.cid = self.scid = self.mccmnc_cid = -1


def empty(s):
    return s is None or s == ""


def check_filters(attrs, sim):
    for k, v in attrs:
        if k == "device":
            ok = v.lower() == PROPS["device"].lower()
        elif k == "vendorSku":
            ok = v.lower() == PROPS["vendorSku"].lower()
        elif k == "hardwareSku":
            ok = v.lower() == PROPS["hardwareSku"].lower()
        elif k == "board":
            ok = v.lower() == PROPS["board"].lower()
        elif k == "sku":
            ok = v.lower() == PROPS["sku"].lower()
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
                ok = empty(sim.spn)
            else:
                ok = sim.spn is not None and re.fullmatch(v, sim.spn, re.I | re.A) is not None
        elif k == "gid1":
            if v.lower() == "null":
                ok = empty(sim.gid1)
            else:
                ok = sim.gid1 is not None and any(sim.gid1.startswith(p) for p in jsplit(v))
        elif k == "gid2":
            ok = sim.gid2 is not None and v.lower() == sim.gid2.lower()
        elif k == "imsi":
            ok = sim.imsi is not None and not empty(v) and re.search("^" + v, sim.imsi, re.I | re.A) is not None
        elif k == "iccid":
            if v.lower() == "null":
                ok = empty(sim.iccid)
            else:
                ok = sim.iccid is not None and any(sim.iccid.startswith(p) for p in jsplit(v))
        elif k == "oplusOperator":
            prop = PROPS["config_for_opeartor"]
            ok = True if (v.lower() == "null" and empty(prop)) else v.lower() == prop.lower()
        elif k in ("oplus5gPrefDefault", "oplus4gPrefDefault", "operator", "oplus5gSupportRegion"):
            ok = True
        elif k == "oplusRegion":
            ok = not empty(v) and (PROPS["regionmark"] + "-") in v
        else:
            ok = False
        if not ok:
            return False
    return True


def jsplit(s):
    """Java String.split(","): "" gives [""], trailing empty strings are removed."""
    if s == "":
        return [""]
    parts = s.split(",")
    while parts and parts[-1] == "":
        parts.pop()
    return parts


def read_config(path, sim):
    """readConfigFromXml (stock): raises XmlError like the Java one throws."""
    out = {}
    for attrs, el in blocks(path):
        if not check_filters(attrs, sim):
            continue
        frag = dict(value(c) for c in el)
        if sim is None:
            out.update(frag)
            continue
        mm = frag.get("mccmnc")
        mm = mm["v"] if mm and mm["t"] == "string-array" else None
        mc = frag.get("mcc")
        mc = mc["v"] if mc and mc["t"] == "string-array" else None
        if (mm is None or sim.mccmnc in mm) and mc is None:
            out.update(frag)
        elif mc is not None and not empty(sim.mcc) and sim.mcc in mc:
            out.update(frag)
    return out


def read_or_empty(path, sim):
    if not os.path.exists(path):
        return {}
    try:
        return read_config(path, sim)
    except XmlError:
        return {}


# ------------------------------------------------------------------ Oplus carrier id (sqlite)
FIELDS = ["mccmnc", "imsi_prefix", "iccid_prefix", "gid1", "gid2", "spn", "imsi_range", "iccid_range",
          "carrier_id", "country_region_code"]


def carrier_db(list_path):
    db = sqlite3.connect(":memory:")
    db.execute("CREATE TABLE carrier_id(_id INTEGER PRIMARY KEY,mccmnc TEXT NOT NULL,imsi_prefix TEXT,"
               "iccid_prefix TEXT,gid1 TEXT,gid2 TEXT,spn TEXT,imsi_range TEXT,iccid_range TEXT,carrier_id TEXT,"
               "country_region_code TEXT,UNIQUE (%s));" % ", ".join(FIELDS))

    def clean(v):
        return v if empty(v) else v.replace('"', "").strip()
    for car in ET.parse(list_path).getroot().iter("carrier"):
        cid, reg = clean(car.get("carrier_id")), clean(car.get("country_region_code"))
        for si in car.iter("siminfo"):
            row = [clean(si.get(k)) for k in FIELDS[:8]] + [cid, reg]
            db.execute("INSERT OR IGNORE INTO carrier_id(%s) VALUES (%s)" % (",".join(FIELDS), ",".join("?" * 10)), row)
    return db


def _prefix(t, p):
    if empty(p):
        return True
    if empty(t) or len(t) < len(p):
        return False
    return all(c in "xX" or c == t[i] for i, c in enumerate(p))


def _range(t, r):
    if empty(r):
        return True
    if empty(t):
        return False
    s = r.split(",")
    if len(s) != 2:
        return False
    return int(s[0].replace('"', "").strip()) <= int(t) <= int(s[1].replace('"', "").strip())


def score(r, sim):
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
        elif not empty(sim.spn) and r["spn"] == "XXXXXX":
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


def resolve(db, sim):
    cur = db.execute("SELECT * FROM carrier_id WHERE mccmnc=?", (sim.mccmnc,))
    cols = [d[0] for d in cur.description]
    best, bs = None, -1
    for t in cur.fetchall():
        r = dict(zip(cols, t))
        s = score(r, sim)
        if s > bs:
            best, bs = r["carrier_id"], s
    return best if best is not None else "UNKNOWN"


def parent(cid):
    if empty(cid):
        return None
    s, u = cid.find("S"), cid.find("_")
    if s < 1 or u <= s or u == len(cid) - 1:
        return None
    return cid[:s] + cid[u:]


# ------------------------------------------------------------------ AOSP carrier id (as cc_eval)
def load_aosp_rules(path):
    txt = open(path, encoding="utf-8").read()
    rules = []
    for m in re.finditer(r"carrier_id \{(.*?)\n\}", txt, re.S):
        body = m.group(1)
        cid = int(re.search(r"canonical_id: (\d+)", body).group(1))
        pm = re.search(r"parent_canonical_id: (\d+)", body)
        par = int(pm.group(1)) if pm else -1
        for a in re.finditer(r"carrier_attribute \{(.*?)\n  \}", body, re.S):
            attr = collections.defaultdict(list)
            for k, v in re.findall(r'(\w+): "(.*?)"', a.group(1)):
                attr[k].append(v)
            for mm in attr.get("mccmnc_tuple", []):
                rules.append(dict(cid=cid, parent=par, mccmnc=mm, imsi=attr.get("imsi_prefix_xpattern"),
                                  iccid=attr.get("iccid_prefix"), gid1=attr.get("gid1"), gid2=attr.get("gid2"),
                                  plmn=attr.get("plmn"), spn=attr.get("spn"), priv=attr.get("privilege_access_rule"),
                                  apn=attr.get("apn")))
    return rules


def aosp_resolve(sim, rules):
    best, bs = None, -1
    for r in rules:
        if r["mccmnc"] != sim.mccmnc or r["plmn"] or r["priv"] or r["apn"]:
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
    only = [r for r in rules if r["mccmnc"] == sim.mccmnc and not any(
        r[k] for k in ("imsi", "iccid", "gid1", "gid2", "plmn", "spn", "priv", "apn"))]
    sim.mccmnc_cid = only[0]["cid"] if only else -1
    if best:
        sim.scid = best["cid"]
        sim.cid = best["parent"] if best["parent"] != -1 else best["cid"]


# ------------------------------------------------------------------ the stock merge
class Stock:
    def __init__(self, data):
        self.d = data
        self.res = {n: os.path.join(data, "res", n + ".xml") for n in
                    ("vendor", "vendor_no_sim", "vendor_oplus_common", "vendor_oplus_platform", "vendor_oplus")}
        self.levels = ["my_region/global", "my_product", "my_region"]

    def _list(self, d):
        return sorted(os.listdir(os.path.join(self.d, d)), key=lambda s: s.encode())

    def aosp_layer(self, sim):
        """DefaultCarrierConfigService.getMatchedCarrierConfig."""
        try:
            cfg = {}
            if sim.cid != -1:
                by_s = by_c = by_m = {}
                pre = "carrier_config_carrierid_"
                for f in self._list("aosp"):
                    p = os.path.join(self.d, "aosp", f)
                    if f.startswith(f"{pre}{sim.scid}_"):
                        by_s = read_config(p, None)
                        break
                    elif f.startswith(f"{pre}{sim.cid}_"):
                        by_c = read_config(p, None)
                    elif f.startswith(f"{pre}{sim.mccmnc_cid}_"):
                        by_m = read_config(p, None)
                cfg = by_s or by_c or by_m
            if not cfg:
                p = os.path.join(self.d, "aosp", f"carrier_config_mccmnc_{sim.mccmnc}.xml")
                if not os.path.exists(p):
                    return {}
                cfg = read_config(p, sim)
            return cfg
        except XmlError:
            return {}

    def oplus_asset_layer(self, sim):
        """OplusCarrierConfigService.onLoadCarrierIdConfig."""
        out = {}
        try:
            found = False
            if sim.cid != -1:
                b_s = b_c = b_m = {}
                pre = "oplus_carrier_config_carrierid_"
                for f in self._list("oplus"):
                    p = os.path.join(self.d, "oplus", f)
                    if f.startswith(f"{pre}{sim.scid}_"):
                        b_s = read_config(p, sim)
                        found = True
                        break
                    if f.startswith(f"{pre}{sim.cid}_"):
                        b_c = read_config(p, sim)
                        found = True
                    elif f.startswith(f"{pre}{sim.mccmnc_cid}_"):
                        b_m = read_config(p, sim)
                        found = True
                out.update(b_s or b_c or b_m)
            if not found:
                out.update(read_or_empty(os.path.join(self.d, "oplus", f"oplus_carrier_config_mccmnc_{sim.mccmnc}.xml"), sim))
        except XmlError:
            pass
        return out

    def system_layer(self, sim):
        out = {}
        out.update(read_or_empty(self.res["vendor_oplus_common"], sim))
        out.update(read_or_empty(os.path.join(self.d, "my_product/etc/vendor_oplus_carriername.xml"), sim))
        out.update(self.oplus_asset_layer(sim))
        out.update(read_or_empty(self.res["vendor_oplus_platform"], sim))
        return out

    def level_list(self, ocid):
        par = parent(ocid)
        out = []
        for root in self.levels:
            base = os.path.join(root, "etc/extension")
            if not os.path.isdir(os.path.join(self.d, base)):
                continue
            out.append(base)
            if not empty(ocid):
                for c in ([par] if par else []) + [ocid]:
                    if os.path.isdir(os.path.join(self.d, base, c, "carrierReady")):
                        out.append(f"{base}/{c}/carrierReady")
        return out

    def load(self, sim, ocid):
        if sim is None:
            out = {}
            try:
                out = read_config(os.path.join(self.d, "aosp/carrier_config_no_sim.xml"), None)
                out.update(read_config(self.res["vendor_no_sim"], None))
            except XmlError:
                pass
            for lv in self.level_list(None):
                out.update(read_or_empty(os.path.join(self.d, lv, "oplus_carrier_config_no_sim.xml"), None))
            return out
        out = {}
        out.update(self.aosp_layer(sim))
        out.update(read_or_empty(self.res["vendor"], sim))
        z = z2 = False
        for lv in self.level_list(ocid):
            f = f"{lv}/oplus_carrier_config.xml"
            if "my_region/global/" in f and not z:
                out.update(self.system_layer(sim))
                z = True
            elif "my_region/global/" not in f and z and not z2:
                out.update(read_or_empty(self.res["vendor_oplus"], sim))
                z2 = True
            out.update(read_or_empty(os.path.join(self.d, f), sim))
        if not z:
            out.update(self.system_layer(sim))
        if not z2:
            out.update(read_or_empty(self.res["vendor_oplus"], sim))
        return out


# ------------------------------------------------------------------ what stock does with it
def g(c, k, default):
    v = c.get(k)
    return default if v is None else v["v"]


def metrics_stock(c):
    """cc_eval.metrics_stock: the AOSP keys, with stock TeleService's Oplus keys on top."""
    nr = g(c, "carrier_nr_availabilities_int_array", [1, 2])
    return dict(
        volte_avail=g(c, "carrier_volte_available_bool", False),
        volte_on=g(c, "volte_status", 1) == 1,
        volte_visible=g(c, "volte_visible", 1) == 1,
        wfc_avail=g(c, "carrier_wfc_ims_available_bool", False),
        wfc_on=g(c, "vowifi_status", 1) == 1,
        wfc_mode=g(c, "vowifi_preferred_mode", 2),
        wfc_roam_mode=g(c, "vowifi_roaming_preferred_mode", 2),
        vt_avail=g(c, "carrier_vt_available_bool", False),
        vonr_enabled=g(c, "vonr_enabled_bool", False),
        nr_sa=2 in nr,
        vonr_visible=g(c, "vonr_setting_visibility_bool", True) and g(c, "vo5g_visible", 1) == 1,
    )


def eff(m):
    return dict(VoLTE=bool(m["volte_avail"] and m["volte_on"]), VoWiFi=bool(m["wfc_avail"] and m["wfc_on"]),
                VoNR=bool(m["vonr_enabled"] and m["nr_sa"]))


def stock_effective(c):
    """What stock's ImsManager (ims-common, the same code as AOSP's) reports for the SIM after
    stock TeleService has written its settings from the Oplus keys (no user change):
    setEnhanced4gLteModeSetting(volte_status==1), which keeps the carrier default when VoLTE is
    not editable or hidden; setWfcSetting(vowifi_status==1); setWfcMode(vowifi_[roaming_]
    preferred_mode), which getWfcMode ignores when the mode is not editable. The switches stock's
    UI shows: VoLTE for volte_visible==1, VoNR for vonr_setting_visibility_bool && vo5g_visible==1."""
    unedit = (not g(c, "editable_enhanced_4g_lte_bool", True)) or g(c, "hide_enhanced_4g_lte_bool", False)
    mode = g(c, "vowifi_preferred_mode", 2) if g(c, "editable_wfc_mode_bool", True) \
        else g(c, "carrier_default_wfc_ims_mode_int", 2)
    if g(c, "use_wfc_home_network_mode_in_roaming_network_bool", False):
        rmode = mode
    elif g(c, "editable_wfc_roaming_mode_bool", False):
        rmode = g(c, "vowifi_roaming_preferred_mode", 2)
    else:
        rmode = g(c, "carrier_default_wfc_ims_roaming_mode_int", 2)
    return dict(
        volte_avail=g(c, "carrier_volte_available_bool", False),
        volte_on=g(c, "enhanced_4g_lte_on_by_default_bool", True) if unedit else g(c, "volte_status", 1) == 1,
        volte_visible=g(c, "volte_visible", 1) == 1,
        wfc_avail=g(c, "carrier_wfc_ims_available_bool", False),
        wfc_on=g(c, "vowifi_status", 1) == 1,
        wfc_mode=mode,
        wfc_roam_mode=rmode,
        vonr_enabled=g(c, "vonr_enabled_bool", False),
        nr_sa=2 in g(c, "carrier_nr_availabilities_int_array", [1, 2]),
        vonr_visible=bool(g(c, "vonr_setting_visibility_bool", True) and g(c, "vo5g_visible", 1) == 1),
    )


def aosp_effective(c):
    """What AOSP's ImsManager reports from a bundle when no user setting was written."""
    mode = g(c, "carrier_default_wfc_ims_mode_int", 2)
    return dict(
        volte_avail=g(c, "carrier_volte_available_bool", False),
        volte_on=g(c, "enhanced_4g_lte_on_by_default_bool", True),
        volte_visible=not g(c, "hide_enhanced_4g_lte_bool", False),
        wfc_avail=g(c, "carrier_wfc_ims_available_bool", False),
        wfc_on=g(c, "carrier_default_wfc_ims_enabled_bool", False),
        wfc_mode=mode,
        wfc_roam_mode=mode if g(c, "use_wfc_home_network_mode_in_roaming_network_bool", False)
        else g(c, "carrier_default_wfc_ims_roaming_mode_int", 2),
        vonr_enabled=g(c, "vonr_enabled_bool", False),
        nr_sa=2 in g(c, "carrier_nr_availabilities_int_array", [1, 2]),
        vonr_visible=g(c, "vonr_setting_visibility_bool", True),
    )


def literal_translation(c):
    """Spec 6.5 step 4 as written: each AOSP key only where the bundle does not set it."""
    t = dict(c)

    def put(k, typ, v):
        if k not in t:
            t[k] = {"t": typ, "v": v}
    put("enhanced_4g_lte_on_by_default_bool", "boolean", g(c, "volte_status", 1) == 1)
    put("carrier_default_wfc_ims_enabled_bool", "boolean", g(c, "vowifi_status", 1) == 1)
    if g(c, "vowifi_preferred_mode", 2) in (0, 1, 2):
        put("carrier_default_wfc_ims_mode_int", "int", g(c, "vowifi_preferred_mode", 2))
    if g(c, "vowifi_roaming_preferred_mode", 2) in (0, 1, 2):
        put("carrier_default_wfc_ims_roaming_mode_int", "int", g(c, "vowifi_roaming_preferred_mode", 2))
    put("hide_enhanced_4g_lte_bool", "boolean", g(c, "volte_visible", 1) == 0)
    t["vonr_setting_visibility_bool"] = {"t": "boolean", "v": bool(
        g(c, "vonr_setting_visibility_bool", True) and g(c, "vo5g_visible", 1) == 1)}
    return t


def mode10_only(want, got):
    d = [k for k in want if want[k] != got[k]]
    return d and all(k in ("wfc_mode", "wfc_roam_mode") and want[k] not in (0, 1, 2) for k in d)


def representative_sim(car):
    sis = [x for x in car.iter("siminfo") if not x.attrib.get("mccmnc", "").startswith(("001", "999"))]
    if not sis:
        return None
    a = sis[0].attrib
    gid1 = a.get("gid1")
    gid1 = gid1.split(",")[0] if gid1 else None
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
    iccid = a.get("iccid_prefix")
    iccid = iccid.split(",")[0] if iccid else None
    return Sim(mm, gid1=gid1, gid2=a.get("gid2"), spn=spn, imsi=imsi, iccid=iccid)


def main(argv):
    data, stock_textpb, vibeos_textpb, out = argv[1:5]
    rows_path = argv[5] if len(argv) > 5 else None
    st = Stock(data)
    rules = load_aosp_rules(stock_textpb)
    vibeos_rules = load_aosp_rules(vibeos_textpb)
    other_ids = []
    list_path = os.path.join(data, "my_region/global/oplus_carrier_list.xml")
    db = carrier_db(list_path)
    res = []
    for car in ET.parse(list_path).getroot().iter("carrier"):
        sim = representative_sim(car)
        if sim is None:
            continue
        aosp_resolve(sim, rules)
        ocid = resolve(db, sim)
        b = st.load(sim, ocid)
        vsim = representative_sim(car)
        aosp_resolve(vsim, vibeos_rules)
        if (vsim.cid, vsim.scid, vsim.mccmnc_cid) != (sim.cid, sim.scid, sim.mccmnc_cid):
            same = st.load(vsim, ocid) == b
            other_ids.append(f"{car.get('carrier_id')} ({sim.scid}->{vsim.scid}"
                             f"{', bundle the same' if same else ', BUNDLE DIFFERS'})")
        m = metrics_stock(b)
        res.append(dict(carrier=car.get("carrier_id"), resolved=ocid,
                        sim=dict(mcc=sim.mcc, mnc=sim.mnc, spn=sim.spn, imsi=sim.imsi, gid1=sim.gid1,
                                 gid2=sim.gid2, iccid=sim.iccid, carrierId=sim.cid, specificCarrierId=sim.scid,
                                 mccmncCarrierId=sim.mccmnc_cid),
                        bundle=b, stock=m, eff=eff(m), effective=stock_effective(b)))
    nosim = st.load(None, None)
    json.dump(dict(carriers=res, nosim=nosim), open(out, "w"), indent=0, sort_keys=True)
    n = len(res)
    print(f"{n} carriers; {sum(r['carrier'] != r['resolved'] for r in res)} resolve to another Oplus carrier id")
    print(f"VibeOS's AOSP carrier id list gives {len(other_ids)} SIMs other ids: {' '.join(other_ids)}")
    for f in ("VoLTE", "VoWiFi", "VoNR"):
        print(f"  {f} on (stock): {sum(r['eff'][f] for r in res)}/{n}")
    lit = [r for r in res if aosp_effective(literal_translation(r["bundle"])) != r["effective"]]
    lit_other = [r["carrier"] for r in lit
                 if not mode10_only(r["effective"], aosp_effective(literal_translation(r["bundle"])))]
    print(f"spec 6.5 step 4 as written (only keys the bundle lacks): {len(res) - len(lit)}/{n} as stock; "
          f"{len(lit_other)} differ other than by Wi-Fi calling mode 10: {' '.join(lit_other)}")
    if rows_path:
        rows = {r["ocid"]: r for r in json.load(open(rows_path))}
        same = diff = 0
        for r in res:
            row = rows.get(r["carrier"])
            if row is None:
                print(f"  {r['carrier']}: not in cc_rows.json")
                continue
            if row["stock"] == r["stock"] and row["eff_stock"] == r["eff"]:
                same += 1
                continue
            diff += 1
            d = {k: (row["stock"][k], r["stock"][k]) for k in r["stock"] if row["stock"][k] != r["stock"][k]}
            print(f"  differs from cc_rows.json: {r['carrier']} (resolved {r['resolved']}): {d}")
        print(f"cc_rows.json: {same} carriers the same, {diff} differ")


if __name__ == "__main__":
    main(sys.argv)
