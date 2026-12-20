#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Compare stock OxygenOS carrier config against unchanged AOSP CarrierConfig + our RRO.

Reads the verified stock images listed in devices/macan/carrierconfig.txt, evaluates
every carrier in stock's oplus_carrier_list.xml (all 677 representative SIMs + no-SIM),
and compares VoLTE/VoWiFi/VoNR and all AOSP+QTI keys against what unchanged AOSP
packages/apps/CarrierConfig produces when overlaid with devices/macan/carrierconfig/res/xml/.
"""

import os
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

VIBEOS_TOOLS = os.path.abspath(os.path.join(os.path.dirname(__file__), "../../../../tools"))
sys.path.insert(0, VIBEOS_TOOLS)

from vblobs import carrierconfig as cc
from vblobs.config import SRC, load_device, tool

# Documented AOSP format limits (see ../README):
# - 3 CAF Wi-Fi calling mode-10 carriers (AOSP ImsMmTelManager supports 0..2 only)
EXPECTED_MODE10 = {
    "1031_Coriolis",
    "1397_T-Mobile-PL",
    "1397S1Heyah_T-Mobile-PL",
}
# - 3 ICCID-only roaming SIM entries sharing a home MNO's MCC-MNC without a distinct AOSP cid
EXPECTED_ICCID_ROAM = {
    "1043_JioRoam",
    "1161S1RakutenRoaming_Rakuten",
    "1403S1Roaming_1AND1",
}
EXPECTED_ICCID_GPS_ONLY = {
    "1447_Unefon-MX",
    "1447S1Unefon_Unefon-MX",
}


def mode10_only(want: dict, got: dict) -> bool:
    diffs = [k for k in want if want[k] != got[k]]
    return bool(diffs) and all(
        k in ("wfc_mode", "wfc_roam_mode") and want[k] not in (0, 1, 2) for k in diffs
    )


def main() -> int:
    dev = load_device("macan")
    rro_dir = os.path.join(dev.dir, "carrierconfig", "res", "xml")
    vdef_bytes = open(os.path.join(rro_dir, "vendor_defaults.xml"), "rb").read()
    vxml_bytes = open(os.path.join(rro_dir, "vendor.xml"), "rb").read()
    vnosim_bytes = open(os.path.join(rro_dir, "vendor_no_sim.xml"), "rb").read()

    # Load unchanged AOSP CarrierConfig assets + TelephonyProvider carrier_list.textpb
    aosp_assets = cc.AospCarrierAssets(os.path.join(SRC, "packages/apps/CarrierConfig/assets"))
    tp_path = os.path.join(
        SRC, "packages/providers/TelephonyProvider/assets/latest_carrier_id/carrier_list.textpb"
    )
    aosp_rules = cc.index_aosp_carrier_rules(
        cc.load_aosp_carrier_rules(open(tp_path, encoding="utf-8").read())
    )
    aosp_keys = cc.extract_aosp_manager_keys(
        os.path.join(SRC, "frameworks/base/telephony/java/android/telephony/CarrierConfigManager.java")
    )

    # Extract & verify stock images against carrierconfig.txt
    with tempfile.TemporaryDirectory() as tmp:
        st = cc.Stock(dev, tmp)
        files = cc.collect(st.read, st.tree)
        listed = cc.parse_list(open(os.path.join(dev.dir, "carrierconfig.txt"), encoding="utf-8").read())
        errs = cc.check(files, listed)
        if errs:
            for e in errs:
                print(f"FAIL sha256: {e}", file=sys.stderr)
            return 1
        decoded = cc.decode_stock_files(files)

    qti_keys = set()
    for _, el in cc.parse_blocks_bytes(decoded["res/vendor.xml"]):
        for c in el:
            if "name" in c.attrib:
                qti_keys.add(c.attrib["name"])
    allowed_keys = (aosp_keys | aosp_assets.all_keys() | qti_keys) - {"mccmnc", "mcc"}

    ev = cc.StockEvaluator(decoded, dev.raw.get("carrierconfig_stock_props", cc.DEFAULT_STOCK_PROPS))

    # 1. Verify no-SIM bundle
    stock_nosim = {
        k: v
        for k, v in ev.load(None, None).items()
        if k in allowed_keys and not cc._has_forbidden_pkg(v)
    }
    ours_nosim = aosp_assets.load_no_sim()
    ours_nosim.update(cc.read_aosp_xml_bytes(vnosim_bytes, None))
    nosim_diffs = [k for k in stock_nosim if ours_nosim.get(k) != stock_nosim[k]]
    if nosim_diffs:
        print(f"FAIL no-SIM diffs: {nosim_diffs}", file=sys.stderr)
        return 1
    print(f"No-SIM AOSP+QTI keys: {len(stock_nosim)}/{len(stock_nosim)} exact match")

    vdef_blocks = cc.parse_blocks_bytes(vdef_bytes)
    vxml_blocks = cc.parse_blocks_bytes(vxml_bytes)

    def eval_blocks(blocks, sim):
        out = {}
        for attrs, el in blocks:
            if not cc.aosp_check_filters(attrs, sim):
                continue
            for c in el:
                k, v = cc.parse_value(c)
                out[k] = v
        return out

    # 2. Verify all 677 representative carriers
    list_root = ET.fromstring(decoded["my_region/global/oplus_carrier_list.xml"])
    total = exact_eff = mode10_cnt = iccid_cnt = exact_all = 0
    unexpected_eff = []
    unexpected_keys = []
    volte_stock = volte_ours = vowifi_stock = vowifi_ours = vonr_stock = vonr_ours = 0

    sample_ids = {
        "1115_TMUS", "1118_ATT-US", "1134_Verizon", "1086_Telia-FI", "1098_Telia-SE",
        "1046_Orange-FR", "1050_TIM", "1165_Softbank", "1358_Telstra", "1145_Rogers",
        "1231_Airtel", "1001_CMCC",
    }
    sample_rows = []

    for car in list_root.iter("carrier"):
        ocid_decl = car.get("carrier_id", "")
        sis = [
            dict(x.attrib)
            for x in car.iter("siminfo")
            if not x.attrib.get("mccmnc", "").startswith(("001", "999"))
        ]
        if not sis:
            continue
        total += 1
        sim = cc.sim_from_siminfo(sis[0])
        cc.resolve_aosp_carrier_id(sim, aosp_rules)
        ocid = ev.resolve_ocid(sim)
        sb = ev.load(sim, ocid)
        target = cc.translate_stock_bundle(sb, allowed_keys)
        want_e = cc.stock_effective_voice(sb)

        ours = eval_blocks(vdef_blocks, sim)
        ours.update(aosp_assets.load_sim(sim))
        ours.update(eval_blocks(vxml_blocks, sim))
        got_e = cc.aosp_effective_voice(ours)

        sv = want_e["volte_avail"] and want_e["volte_on"]
        ov = got_e["volte_avail"] and got_e["volte_on"]
        sw = want_e["wfc_avail"] and want_e["wfc_on"]
        ow = got_e["wfc_avail"] and got_e["wfc_on"]
        sn = want_e["vonr_enabled"] and want_e["nr_sa"]
        on = got_e["vonr_enabled"] and got_e["nr_sa"]
        volte_stock += int(sv)
        volte_ours += int(ov)
        vowifi_stock += int(sw)
        vowifi_ours += int(ow)
        vonr_stock += int(sn)
        vonr_ours += int(on)

        if ocid_decl in sample_ids:
            sample_rows.append((ocid_decl, sim.mccmnc, sv, ov, sw, ow, sn, on))

        if sv != ov:
            unexpected_eff.append((ocid_decl, f"VoLTE mismatch stock={sv} ours={ov}"))

        if want_e == got_e:
            exact_eff += 1
        elif mode10_only(want_e, got_e) and ocid_decl in EXPECTED_MODE10:
            mode10_cnt += 1
        elif ocid_decl in EXPECTED_ICCID_ROAM:
            iccid_cnt += 1
        else:
            diff = {k: (want_e[k], got_e[k]) for k in want_e if want_e[k] != got_e[k]}
            unexpected_eff.append((ocid_decl, diff))

        kdiff = [k for k in target if ours.get(k) != target[k]]
        if not kdiff:
            exact_all += 1
        elif ocid_decl not in (EXPECTED_ICCID_ROAM | EXPECTED_ICCID_GPS_ONLY):
            unexpected_keys.append((ocid_decl, kdiff[:5]))

    print(f"Carriers verified: {total}")
    print(f"  VoLTE  enabled: stock={volte_stock}/{total}, ours={volte_ours}/{total}")
    print(f"  VoWiFi enabled: stock={vowifi_stock}/{total}, ours={vowifi_ours}/{total}")
    print(f"  VoNR   enabled: stock={vonr_stock}/{total}, ours={vonr_ours}/{total}")
    print(f"  Full voice parity: {exact_eff}/{total} exact, {mode10_cnt} CAF mode-10, {iccid_cnt} ICCID-roam")
    print(f"  All AOSP+QTI keys exact: {exact_all}/{total}")
    print("\nSample carrier comparison (stock vs unchanged AOSP + macan RRO):")
    for cid, mm, sv, ov, sw, ow, sn, on in sorted(sample_rows):
        print(
            f"  {cid:18s} ({mm}): "
            f"VoLTE={int(sv)}/{int(ov)} VoWiFi={int(sw)}/{int(ow)} VoNR={int(sn)}/{int(on)}"
        )

    # 3. If the RRO APK is built in out/, verify aapt2 kept raw leading-zero values (mnc="01")
    apk = os.path.join(
        SRC, "out/target/product/macan/product/overlay/VibeOSMacanCarrierConfigRes.apk"
    )
    if os.path.isfile(apk):
        r = subprocess.run(
            [tool("aapt2"), "dump", "xmltree", apk, "--file", "res/xml/vendor.xml"],
            capture_output=True, text=True, check=True,
        )
        if 'A: mnc=1 (Raw: "01")' not in r.stdout:
            print('FAIL: aapt2 binary res/xml/vendor.xml lost raw leading zero (expected A: mnc=1 (Raw: "01"))', file=sys.stderr)
            return 1
        print(f'\nVerified compiled RRO APK ({os.path.relpath(apk, SRC)}): aapt2 preserved Raw: "01" in binary XML')

    if unexpected_eff or unexpected_keys:
        print(f"FAIL unexpected voice diffs: {unexpected_eff[:10]}", file=sys.stderr)
        print(f"FAIL unexpected key diffs: {unexpected_keys[:10]}", file=sys.stderr)
        return 1
    print("\nPASS: unchanged AOSP CarrierConfig + VibeOSMacanCarrierConfigRes matches stock.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
