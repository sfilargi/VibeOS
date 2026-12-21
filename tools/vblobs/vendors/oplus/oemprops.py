# SPDX-License-Identifier: Apache-2.0
"""oemprops: the OEM radio properties the stock vendor side reads.

OnePlus keeps radio configuration in the my_* partitions (which VibeOS does
not ship), and the vendor/odm daemons read it: the eSIM HAL picks the SIM/eSIM
switch from ro.vendor.oplus.radio.esim.*, mdm_feature and the RIL use the NV
set id, region and carrier-detect mode. Without them the second slot never
becomes the eSIM slot (gsm.sim.state ABSENT,ABSENT instead of stock's
ABSENT,NOT_READY).

Beyond the radio set, EXTRA names single properties that stock vendor code
reads and only the stock system side defines (Bluetooth takes its address from
modem NV only with persist.vendor.bluetooth.modem_nv_support=true, mdm_feature
builds the modem feature map from ro.vendor.oplus.*, ...). Each is taken from
the stock partition named there; a key that disappears from stock fails the
step. Two come from odm's build.prop: AOSP init drops them there (vendor_init
may not set their labels) while OnePlus's init does not.

Step:
  oemprops   write devices/<dev>/oem-radio.prop from the verified stock images:
             the radio keys of my_manifest, my_product (+ its cust/<regionmark>
             overlay), my_region and my_stock, first definition wins (boot
             order), then EXTRA. BoardConfig adds it to TARGET_PRODUCT_PROP.
"""

import os
import re
import subprocess

from ...config import Device
from ...sepolicy import _read_from_image

KEYS = re.compile(r"(radio|esim|oplus_nv_id|regionmark|oplus\.region|telephony\.default_network)")
SOURCES = ["my_manifest", "my_product", "my_product/cust/{region}", "my_region", "my_stock"]

# key -> (stock image, directory of the build.prop inside it)
EXTRA = {
    # identity / selection
    "persist.vendor.bluetooth.modem_nv_support": ("system_ext", "/etc"),       # BT HAL: address from modem NV
    "persist.bluetooth.oplus.export.nv_overwrite_region": ("my_product", ""),  # BT HAL: regional NVM file
    "ro.oplus.image.system_ext.device_type": ("system_ext", "/etc"),           # init.qcom.usb.rc triggers
    "ro.oplus.image.my_engineering.type": ("my_engineering", ""),              # init.kernel.post_boot.sh
    "vendor.oplus.sap.interface": ("my_product", ""),                          # Wi-Fi HAL SoftAP interface
    "ro.config.vc_call_vol_steps": ("my_product", ""),                         # libopluspal, AudioService
    "ro.device.security.level": ("odm", ""),                                   # cryptoeng HAL
    "ro.product.oplus.cpuinfo": ("odm", ""),                                   # libaiboost_litert.so
    # stock modem, data and RIL behaviour
    "ro.vendor.oplus.nwopt": ("my_region", ""),                                # odm mdm_feature: modem feature map
    "persist.vendor.radio.poweron_opt": ("system_ext", "/etc"),                # qcrilNr
    "persist.vendor.cne.feature": ("system", "/system"),                       # cnd
    "persist.vendor.data.mode": ("system", "/system"),                         # init.class_main.sh
}


def parse(text: str) -> list[tuple[str, str]]:
    out = []
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = (s.strip() for s in line.split("=", 1))
        out.append((k, v))
    return out


def select(props_by_source: list[tuple[str, str]]) -> list[tuple[str, str, str]]:
    """(source, key, value) for radio keys, first definition of each key wins."""
    seen, out = set(), []
    for src, text in props_by_source:
        for k, v in parse(text):
            if KEYS.search(k) and k not in seen:
                seen.add(k)
                out.append((src, k, v))
    return out


def with_extra(chosen: list[tuple[str, str, str]], extra: dict[str, str | None]) -> list | None:
    """chosen plus the EXTRA keys it lacks; None (and a message) if stock lost one."""
    out, have = list(chosen), {k for _, k, _ in chosen}
    for key, val in extra.items():
        if val is None:
            print(f"vblobs: {key} ({'/'.join(EXTRA.get(key, ('?', '')))}) not in the stock build.prop")
            return None
        if key not in have:
            out.append(("extra", key, val))
    return out


def oemprops(dev: Device) -> bool:
    imgs = dev.path("unpacked", "IMAGES")

    def build_prop(part: str, sub: str = "") -> str:
        """The build.prop text, or "" when the image has no such file."""
        img, p = os.path.join(imgs, f"{part}.img"), f"{sub}/build.prop"
        if not os.path.exists(img):
            raise SystemExit(f"vblobs: stock image {img} missing")
        try:
            return _read_from_image(img, [p])[p]
        except subprocess.CalledProcessError:
            return ""

    region = dict(parse(build_prop("my_region"))).get("ro.vendor.oplus.regionmark", "")
    sources = []
    for s in SOURCES:
        s = s.format(region=region)
        part, _, sub = s.partition("/")
        if sub and not region:
            continue
        sources.append((s, build_prop(part, "/" + sub if sub else "")))
    chosen = select(sources)
    extra = with_extra(chosen, {k: dict(parse(build_prop(part, sub))).get(k) for k, (part, sub) in EXTRA.items()})
    if extra is None:
        return False
    chosen = extra
    path = os.path.join(dev.dir, "oem-radio.prop")
    with open(path, "w") as f:
        f.write(f"# Generated by vblobs oemprops from {dev.build}: stock my_* radio properties\n"
                f"# (region {region or 'none'}) and the EXTRA keys stock vendor code reads. Do not edit.\n")
        for src, k, v in chosen:
            f.write(f"{k}={v}\n")
    print(f"oem-radio.prop: {len(chosen)} properties (region {region or 'none'}, {len(EXTRA)} extra keys)")
    return bool(chosen)
