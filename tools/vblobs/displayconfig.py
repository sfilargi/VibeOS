# SPDX-License-Identifier: Apache-2.0
"""displayconfig: the AOSP display config for the built-in panel, from stock data.

Stock OnePlus drives brightness with its own framework: the slider is linear in
a panel "level" 2..4095 (manual max, 784 nit), auto-brightness follows a lux ->
nit curve ("expressiveness") up to the HBM levels 4096..4675, and the composer
maps the 0..1 float it receives to a level and the level to the panel through
the Apollo table in /my_product (display_apollo_list_<panel>.xml: level, DBV,
nit). VibeOS ships that table in its own /my_product (myproduct.py), so the
composer maps exactly as on stock; this step tells AOSP's DisplayManager what
the floats mean, from the same table:

  - screenBrightnessMap: float -> nit. The composer's level for float b is
    int(1 + (4675 + (4094 - 4095) - 1) * b) (libsdmcore ApolloService, see the
    display RE notes), so level L is b = (L - 1) / 4673.
  - highBrightnessMode: transition at level 4095 (the stock manual max), allowed
    above the lux where the stock curve passes 784 nit, without a time limit
    (stock has none).
  - autoBrightness: the stock lux -> nit curve, as lux -> float.
  - thermalThrottling: stock horae.conf thermal_hal_status_trip -> odm
    sys_thermal_control_config.xml <globalPolicy> -> system_ext
    display_brightness_config_common.xml <temperature_limit_nit>, mapped to
    Apollo floats for AOSP BrightnessThermalModifier.
  - lightSensor: the vendor's ambient light sensor (stock reads it through its
    own sensorservice extension; AOSP DPC reads it directly).

device.json "display" can turn two stock behaviours off for now: "hbm": false
keeps every brightness at or below the manual maximum (no boost above 784 nit,
for auto-brightness or HDR), and "auto_brightness": false disables
auto-brightness (and hides its switch).

Writes devices/<dev>/display/display_port_<port>.xml (installed to
/product/etc/displayconfig/) and display/framework-res/res/values/brightness.xml,
the framework's brightness floats, from the same numbers: AOSP refuses to start
the display service if the minimum float is below the map's first value.
"""

import bisect
import os
import re
import subprocess
import tempfile

from .config import Device, tool

LEVEL_MIN = 2          # stock slider minimum (display_brightness_config: min=2)
LEVEL_MANUAL_MAX = 4095  # stock slider maximum (784 nit)
THERMAL_STATUSES = ("none", "light", "moderate", "severe", "critical", "emergency", "shutdown")
# Stock Battery.apk ThermalControlUtils.P1(int) mapping of sys_thermal_control_config.xml
# <globalPolicy> refreshRate gear -> Hz cap (0 = uncapped).
THERMAL_REFRESH_RATE_HZ = {1: 60, 2: 72, 3: 90, 4: 120}


def parse_thermal_nit_table(text: str) -> list[float]:
    """<temperature_limit_nit> gear index -> nit cap from display_brightness_config_common.xml."""
    m = re.search(r"<temperature_limit_nit>(.*?)</temperature_limit_nit>", text, re.S)
    if not m:
        raise SystemExit("displayconfig: no <temperature_limit_nit> block")
    nits = [float(x) for x in re.findall(r"<nits>\s*([\d.]+)\s*</nits>", m.group(1))]
    if not nits:
        raise SystemExit("displayconfig: empty <temperature_limit_nit>")
    return nits


def parse_thermal_policy(text: str) -> dict[int, int]:
    """<globalPolicy> tempGear -> brightness gear from sys_thermal_control_config.xml."""
    m = re.search(r"<globalPolicy>(.*)</globalPolicy>", text, re.S)
    if not m:
        raise SystemExit("displayconfig: no <globalPolicy> block")
    policy = {}
    for gm in re.finditer(r"<gear_config\b([^>]*)/>", m.group(1)):
        attrs = dict(re.findall(r'(\w+)\s*=\s*"([^"]*)"', gm.group(1)))
        if "tempGear" in attrs and "brightness" in attrs:
            policy[int(attrs["tempGear"])] = int(attrs["brightness"])
    if not policy:
        raise SystemExit("displayconfig: no gear_config brightness entries in <globalPolicy>")
    return policy


def parse_thermal_refresh_rate_policy(text: str) -> dict[int, int]:
    """<globalPolicy> tempGear -> refreshRate gear from sys_thermal_control_config.xml."""
    m = re.search(r"<globalPolicy>(.*)</globalPolicy>", text, re.S)
    if not m:
        raise SystemExit("displayconfig: no <globalPolicy> block")
    policy = {}
    for gm in re.finditer(r"<gear_config\b([^>]*)/>", m.group(1)):
        attrs = dict(re.findall(r'(\w+)\s*=\s*"([^"]*)"', gm.group(1)))
        if "tempGear" in attrs and "refreshRate" in attrs:
            policy[int(attrs["tempGear"])] = int(attrs["refreshRate"])
    return policy


def thermal_refresh_rate_points(status_gears: dict[str, int],
                                rr_policy: dict[int, int]) -> list[tuple[str, int]]:
    """Map AOSP thermal statuses to strictly decreasing refresh-rate caps (Hz)."""
    if not rr_policy:
        return []
    max_gear = max(rr_policy)
    out = []
    for status in THERMAL_STATUSES:
        if status not in status_gears:
            continue
        gear = min(int(status_gears[status]), max_gear)
        rr_gear = rr_policy.get(gear, 0)
        if rr_gear == 0:
            continue
        if rr_gear not in THERMAL_REFRESH_RATE_HZ:
            raise SystemExit(f"displayconfig: unknown thermal refreshRate gear {rr_gear}")
        hz = THERMAL_REFRESH_RATE_HZ[rr_gear]
        if out and hz >= out[-1][1]:
            continue
        out.append((status, hz))
    return out


def thermal_throttling_points(points, status_gears: dict[str, int], policy: dict[int, int],
                              nit_table: list[float], max_float: float) -> list[tuple[str, float]]:
    """Map AOSP thermal statuses to strictly decreasing brightness floats.

    AOSP's ThermalBrightnessThrottlingData.create rejects non-decreasing caps,
    and BrightnessThermalModifier applies the highest status <= current status,
    so omitting equal-cap tail statuses (e.g. emergency/shutdown == critical)
    preserves the exact cap at every status.
    """
    max_gear = max(policy)
    out = []
    for status in THERMAL_STATUSES:
        if status not in status_gears:
            continue
        gear = min(int(status_gears[status]), max_gear)
        if gear not in policy:
            raise SystemExit(f"displayconfig: thermal tempGear {gear} missing from <globalPolicy>")
        b_gear = policy[gear]
        if not (0 <= b_gear < len(nit_table)):
            raise SystemExit(f"displayconfig: brightness gear {b_gear} out of range")
        nit = nit_table[b_gear]
        b = nit_to_float(points, nit)
        if b >= max_float:
            continue
        if out and b >= out[-1][1]:
            continue
        out.append((status, b))
    return out


def parse_apollo(text: str) -> list[tuple[int, float]]:
    """(level, nit) rows of a display_apollo_list XML."""
    rows = []
    for m in re.finditer(r"<Level>([^<]*)</Level>", text):
        f = [x.strip() for x in m.group(1).split(",")]
        if len(f) != 10:
            raise SystemExit(f"displayconfig: unexpected Apollo row {m.group(1)!r}")
        rows.append((int(f[0]), float(f[9])))
    if not rows or [r[0] for r in rows] != list(range(len(rows))):
        raise SystemExit("displayconfig: Apollo levels are not 0..N in order")
    return rows


def parse_lux_curve(text: str, name: str) -> list[tuple[float, float]]:
    m = re.search(r'<lux_table name="%s">(.*?)</lux_table>' % re.escape(name), text, re.S)
    if not m:
        raise SystemExit(f"displayconfig: no lux_table {name}")
    pts = [(float(a), float(b)) for a, b in re.findall(r"<lux>\s*([\d.]+)\s*,\s*([\d.]+)\s*</lux>", m.group(1))]
    if len(pts) < 2 or any(b[0] <= a[0] for a, b in zip(pts, pts[1:])):
        raise SystemExit(f"displayconfig: lux_table {name} not increasing in lux")
    return pts


def level_to_float(level: int, top: int) -> float:
    # ApolloService: max = apolloMax + (hwPanelMax - apolloMaxPanel); level = int(1 + (max - 1) * b)
    return (level - 1) / (top - 1)


def brightness_map(rows, top, levels) -> list[tuple[float, float]]:
    """(float, nit) points at the given levels, strictly increasing in both."""
    out = []
    for lv in levels:
        b, nit = level_to_float(lv, top), rows[lv][1]
        if out and (b <= out[-1][0] or nit <= out[-1][1]):
            continue
        out.append((b, nit))
    return out


def nit_to_float(points, nit: float) -> float:
    """Inverse of the (linear) brightness map; clamped to its ends."""
    nits = [p[1] for p in points]
    if nit <= nits[0]:
        return points[0][0]
    if nit >= nits[-1]:
        return points[-1][0]
    i = bisect.bisect_right(nits, nit)
    (b0, n0), (b1, n1) = points[i - 1], points[i]
    return b0 + (b1 - b0) * (nit - n0) / (n1 - n0)


def sample_levels(lo: int, hi: int, manual_max: int) -> list[int]:
    """Dense at the bottom (the curve is steep in nits there), every level the
    composer can be asked for at the ends, the manual max exactly."""
    lv = set(range(lo, 64)) | set(range(64, 512, 16)) | set(range(512, hi, 64))
    lv |= {manual_max, manual_max + 1, hi}
    return sorted(x for x in lv if lo <= x <= hi)


def fmt(b: float) -> str:
    """Every float written, in the map and in the overlay alike."""
    return f"{b:.6f}"


def render(dev_name: str, points, transition: float, hbm_lux: float, auto, sensor: dict, source: str,
           hbm: bool = True, auto_on: bool = True, thermal=None, thermal_rr=None) -> str:
    L = ['<?xml version="1.0" encoding="utf-8"?>',
         "<!-- SPDX-License-Identifier: Apache-2.0 -->",
         f"<!-- Generated by vblobs displayconfig from {source}. Do not edit. -->",
         "<displayConfiguration>",
         f"    <name>{dev_name}</name>",
         '    <screenBrightnessMap interpolation="linear">']
    for b, nit in points:
        L += ["        <point>", f"            <value>{fmt(b)}</value>", f"            <nits>{nit:.4f}</nits>",
              "        </point>"]
    L += ["    </screenBrightnessMap>"]
    if thermal or thermal_rr:
        L += ["    <thermalThrottling>"]
        if thermal:
            L += ['        <brightnessThrottlingMap id="default">']
            for status, b in thermal:
                L += ["            <brightnessThrottlingPoint>",
                      f"                <thermalStatus>{status}</thermalStatus>",
                      f"                <brightness>{fmt(b)}</brightness>",
                      "            </brightnessThrottlingPoint>"]
            L += ["        </brightnessThrottlingMap>"]
        if thermal_rr:
            L += ['        <refreshRateThrottlingMap id="default">']
            for status, hz in thermal_rr:
                L += ["            <refreshRateThrottlingPoint>",
                      f"                <thermalStatus>{status}</thermalStatus>",
                      "                <refreshRateRange>",
                      "                    <minimum>0</minimum>",
                      f"                    <maximum>{hz}</maximum>",
                      "                </refreshRateRange>",
                      "            </refreshRateThrottlingPoint>"]
            L += ["        </refreshRateThrottlingMap>"]
        L += ["    </thermalThrottling>"]
    if hbm:
        L += ['    <highBrightnessMode enabled="true">',
              f"        <transitionPoint>{fmt(transition)}</transitionPoint>",
              f"        <minimumLux>{hbm_lux:.0f}</minimumLux>",
              "        <timing>",
              "            <timeWindowSecs>1800</timeWindowSecs>",
              "            <timeMaxSecs>1800</timeMaxSecs>",
              "            <timeMinSecs>0</timeMinSecs>",
              "        </timing>",
              "        <allowInLowPowerMode>true</allowInLowPowerMode>",
              "    </highBrightnessMode>"]
    L += [f'    <autoBrightness enabled="{"true" if auto_on else "false"}">',
          "        <luxToBrightnessMapping>",
          "            <mode>default</mode>",
          "            <setting>normal</setting>",
          "            <map>"]
    for lux, b in auto:
        L += ["                <point>", f"                    <first>{lux:g}</first>",
              f"                    <second>{fmt(b)}</second>", "                </point>"]
    L += ["            </map>",
          "        </luxToBrightnessMapping>",
          "    </autoBrightness>",
          "    <lightSensor>",
          f"        <type>{sensor['type']}</type>",
          f"        <name>{sensor['name']}</name>",
          "    </lightSensor>",
          "</displayConfiguration>"]
    return "\n".join(L) + "\n"


def build(cfg: dict, apollo_text: str, curve_text: str, source: str,
          thermal_policy_text: str | None = None, thermal_nit_text: str | None = None) -> tuple[str, dict]:
    rows = parse_apollo(apollo_text)
    top = rows[-1][0] + (cfg["panel_max"] - cfg["apollo_max_dbv"])
    points = brightness_map(rows, top, sample_levels(LEVEL_MIN, top, LEVEL_MANUAL_MAX))
    transition = level_to_float(LEVEL_MANUAL_MAX, top)
    manual_max_nit = rows[LEVEL_MANUAL_MAX][1]
    curve = parse_lux_curve(curve_text, cfg["curve"])
    # HBM is allowed from the lux where the stock curve first exceeds the manual max.
    hbm_lux = next(lux for lux, nit in curve if nit > manual_max_nit)
    auto = []
    for lux, nit in curve:
        b = nit_to_float(points, nit)
        if auto and b <= auto[-1][1]:
            continue
        auto.append((lux, b))
        if b >= points[-1][0]:
            break
    hbm, auto_on = cfg.get("hbm", True), cfg.get("auto_brightness", True)
    if not hbm:
        # Auto-brightness may not go past the manual maximum either.
        auto = [(lux, min(b, transition)) for lux, b in auto]
        auto = [p for i, p in enumerate(auto) if i == 0 or p[1] > auto[i - 1][1]]
    max_float = 1.0 if hbm else transition
    thermal = []
    thermal_rr = []
    if "thermal_throttling" in cfg:
        if thermal_policy_text is None or thermal_nit_text is None:
            raise SystemExit("displayconfig: thermal_throttling configured without stock policy/nit XML")
        policy = parse_thermal_policy(thermal_policy_text)
        nit_table = parse_thermal_nit_table(thermal_nit_text)
        thermal = thermal_throttling_points(points, cfg["thermal_throttling"]["status_gears"],
                                            policy, nit_table, max_float)
        rr_policy = parse_thermal_refresh_rate_policy(thermal_policy_text)
        thermal_rr = thermal_refresh_rate_points(cfg["thermal_throttling"]["status_gears"],
                                                 rr_policy)
    xml = render(cfg["name"], points, transition, hbm_lux, auto, cfg["light_sensor"], source,
                 hbm, auto_on, thermal, thermal_rr)
    overlay = {"min_float": points[0][0], "max_float": max_float,
               "default_float": DEFAULT_FLOAT, "transition": transition,
               "manual_max_nit": manual_max_nit, "hbm": hbm, "auto": auto_on,
               "thermal": thermal, "thermal_rr": thermal_rr}
    return xml, overlay


# AOSP's own default (config_screenBrightnessSettingDefault 102 as a float); stock's is not known.
DEFAULT_FLOAT = (102 - 1) / 254


def render_overlay(ov: dict, source: str) -> str:
    def item(name, v):
        return f'    <item name="{name}" format="float" type="dimen">{fmt(v)}</item>'
    L = ['<?xml version="1.0" encoding="utf-8"?>',
         "<!-- SPDX-License-Identifier: Apache-2.0 -->",
         f"<!-- Generated by vblobs displayconfig from {source}. Do not edit. -->",
         "<resources>",
         "    <!-- Brightness floats on the composer's Apollo scale (level = 1 + 4673 * float):",
         "         minimum = the stock slider's (level 2) and the map's first value; maximum = the",
         "         whole range with HBM, else the manual maximum (level 4095, 784 nit); default =",
         "         AOSP's. AOSP uses the floats only when all three are set. -->",
         item("config_screenBrightnessSettingMinimumFloat", ov["min_float"]),
         item("config_screenBrightnessSettingMaximumFloat", ov["max_float"]),
         item("config_screenBrightnessSettingDefaultFloat", ov["default_float"]),
         f'    <bool name="config_automatic_brightness_available">{"true" if ov["auto"] else "false"}</bool>',
         "</resources>"]
    return "\n".join(L) + "\n"


def _read(img: str, path: str) -> str:
    with tempfile.TemporaryDirectory() as tmp:
        out = os.path.join(tmp, "f")
        r = subprocess.run([tool("fsck.erofs"), f"--extract={out}", f"--path={path}", "--no-preserve", img],
                           capture_output=True, text=True)
        if r.returncode != 0:
            raise SystemExit(f"displayconfig: cannot read {path}: {r.stderr.strip()}")
        return open(out, encoding="utf-8").read()


def displayconfig(dev: Device) -> bool:
    cfg = dev.raw["display"]
    img = dev.path("unpacked", "IMAGES", "my_product.img")
    apollo = _read(img, cfg["apollo"])
    curve = _read(img, cfg["curve_file"])
    thermal_policy = thermal_nit = None
    source = f"{dev.build} my_product{cfg['apollo']} and {cfg['curve_file']}"
    if "thermal_throttling" in cfg:
        tt = cfg["thermal_throttling"]
        thermal_policy = _read(dev.path("unpacked", "IMAGES", tt["policy_image"]), tt["policy_file"])
        thermal_nit = _read(dev.path("unpacked", "IMAGES", tt["nit_image"]), tt["nit_file"])
        source += f", {tt['policy_image']}:{tt['policy_file']} and {tt['nit_image']}:{tt['nit_file']}"
    xml, ov = build(cfg, apollo, curve, source, thermal_policy, thermal_nit)
    out = os.path.join(dev.dir, "display", f"display_port_{cfg['port']}.xml")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w") as f:
        f.write(xml)
    print(f"displayconfig: wrote {os.path.relpath(out, dev.dir)}")
    res = os.path.join(dev.dir, "display", "framework-res", "res", "values", "brightness.xml")
    os.makedirs(os.path.dirname(res), exist_ok=True)
    with open(res, "w") as f:
        f.write(render_overlay(ov, f"{dev.build} my_product{cfg['apollo']}"))
    print(f"displayconfig: wrote {os.path.relpath(res, dev.dir)}")
    print(f"displayconfig: min float {fmt(ov['min_float'])}, max {fmt(ov['max_float'])}, manual max "
          f"{fmt(ov['transition'])} ({ov['manual_max_nit']:.1f} nit), hbm {ov['hbm']}, auto {ov['auto']}")
    if ov["thermal"]:
        pts = ", ".join(f"{s}={fmt(b)}" for s, b in ov["thermal"])
        print(f"displayconfig: thermal throttling {pts}")
    return True
