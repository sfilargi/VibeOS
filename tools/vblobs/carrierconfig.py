# SPDX-License-Identifier: Apache-2.0
"""carrierconfig: the stock carrier-config data for VibeOS's CarrierConfig app.

Stock OxygenOS builds each SIM's carrier-config bundle from AOSP-format assets in
its CarrierConfig.apk, the QTI vendor.xml (a resource overlay), and the Oplus
layers: resource-overlay XMLs, a carrier-name table, Oplus carrier-id assets and
the oplus_carrier_config.xml trees picked by the Oplus carrier id, which is
resolved from oplus_carrier_list.xml. The stock app cannot run on AOSP, so
VibeOS reimplements the merge (devices/<dev>/carrierconfig) and this step
supplies the stock data, unchanged. Data layout, under
vendor/<oem>/<dev>/carrierconfig/data/, which are the app's assets (as the stock
app's own are; stock file names have spaces, which Make cannot install one by
one):

  aosp/<asset>        every asset of the stock CarrierConfig.apk
  oplus/<asset>       every asset of the OplusCarrierConfig overlay (Oplus carrier-id files)
  res/<name>.xml      res/xml/<name>.xml as stock's app reads it: from the
                      highest-priority static overlay that has it, else the
                      app (RES_XML), decoded from binary XML to text (axml.py)
  my_region/global/oplus_carrier_list.xml, my_product/etc/vendor_oplus_carriername.xml
  <tree>/oplus_carrier_config.xml, <tree>/oplus_carrier_config_no_sim.xml and
  <tree>/<carrier id>/carrierReady/oplus_carrier_config.xml, for each
                      tree in TREES (the directories of stock's level list that
                      hold carrier config on this device)
and, next to data/ and not in the app,
  test/carrier_list.textpb   stock's AOSP carrier id list, for the host replay

devices/<dev>/carrierconfig.txt lists every stock file this reads,
`<image>:<path>[!<zip entry>] <sha256>`. The step reads them from the verified
stock images and checks each sha256. It fails when stock has an asset or tree
file the list lacks or the reverse, so a stock update cannot change the data
unnoticed. Text files are copied byte for byte; only the binary resource XMLs
are rewritten, as text a pull parser reads back as the same events.

Step:
  carrierconfig <dev>        extract, check, write vendor/<oem>/<dev>/carrierconfig
                             (Android.bp: the app, VibeOSCarrierConfig, with the
                             data as assets and the rest from the defaults in
                             devices/<dev>/carrierconfig/Android.bp)
  carrierconfig <dev> list   rewrite devices/<dev>/carrierconfig.txt from the
                             stock images (after a stock update; review the diff)
"""

import hashlib
import io
import os
import posixpath
import re
import shutil
import subprocess
import tempfile
import zipfile

from . import axml
from .config import SRC, Device, tool
from .generate import _bp_module

MODULE = "VibeOSCarrierConfig"
DEFAULTS = "VibeOSCarrierConfig-defaults"

APP = ("system_ext", "/priv-app/CarrierConfig/CarrierConfig.apk")
OPLUS_RRO = ("product", "/overlay/OplusCarrierConfig.apk")

# Every asset of these APKs, kept under the given directory.
ASSETS = {APP: "aosp", OPLUS_RRO: "oplus"}

# The res/xml files the stock app reads (R.xml.<name>), each from the APK that
# provides it on stock: the static overlays of com.android.carrierconfig, by
# priority, are the two my_product ones (200), CarrierConfigResCommon_Sys (100)
# and OplusCarrierConfig (50); a resource no overlay has comes from the app.
# (vendor_oplus_carriername is only read when my_product's file is missing.)
RES_XML = {
    "vendor": ("product", "/overlay/CarrierConfigResCommon_Sys.apk"),
    "vendor_no_sim": APP,
    "vendor_oplus_common": OPLUS_RRO,
    "vendor_oplus_platform": ("my_product", "/overlay/CarrierConfigOverlay.platform.8850C.apk"),
    "vendor_oplus": ("my_product", "/overlay/CarrierConfigOverlay.product.24855.C.apk"),
}

FILES = [("my_region", "/global/oplus_carrier_list.xml"),
         ("my_product", "/etc/vendor_oplus_carriername.xml")]

# The directories of stock's CUST_LEVEL_LIST that have etc/extension carrier
# config on this device, in level order (OplusCfgFilePolicy.getCfgLevelList).
TREES = [("my_region", "/global/etc/extension"),
         ("my_product", "/etc/extension"),
         ("my_region", "/etc/extension")]
TREE_FILE = re.compile(r"(?:[^/]+/carrierReady/oplus_carrier_config|oplus_carrier_config(?:_no_sim)?)\.xml")

# Read by the host replay test (devices/<dev>/carrierconfig/tests), not
# installed: the AOSP carrier id list of stock's TelephonyProvider, which gives
# each SIM the carrier ids stock's framework gives it.
TEST = {("system_ext", "/priv-app/TelephonyProvider/TelephonyProvider.apk"):
        ["assets/latest_carrier_id/carrier_list.textpb"]}

IMAGES = ("system_ext", "product", "my_product", "my_region")


def split_source(src: str) -> tuple[str, str, str]:
    """<image>:<path>[!<entry>] -> (image, path, entry). Only an APK has entries, so
    the separator is the first "!" after ".apk" (stock carrier ids may contain "!")."""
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
            raise SystemExit(f"carrierconfig.txt:{n}: expected '<image>:<path>[!<entry>] <sha256>'")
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


def dest(src: str) -> str:
    """Where a listed stock file goes in the data tree (None: read, not shipped)."""
    image, path, entry = split_source(src)
    if not entry:
        if (image, path) in ASSETS or (image, path) in RES_XML.values() or (image, path) in TEST:
            return None  # an APK: only entries of it are shipped
        return image + path
    apk = (image, path)
    if entry.startswith("assets/") and apk in ASSETS:
        return f"{ASSETS[apk]}/{entry[len('assets/'):]}"
    if entry in TEST.get(apk, ()):
        return "test/" + posixpath.basename(entry)
    m = re.fullmatch(r"res/xml/(\w+)\.xml", entry)
    if m and RES_XML.get(m.group(1)) == apk:
        return f"res/{m.group(1)}.xml"
    raise SystemExit(f"carrierconfig: no destination for {src}")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


class Stock:
    """Reads files out of the stock images (fsck.erofs), caching extracted trees."""

    def __init__(self, dev: Device, tmp: str):
        self.imgs = dev.path("unpacked", "IMAGES")
        self.tmp = tmp
        self.n = 0

    def _extract(self, image: str, path: str) -> str:
        self.n += 1
        out = os.path.join(self.tmp, str(self.n))
        r = subprocess.run([tool("fsck.erofs"), f"--extract={out}", f"--path={path}", "--no-preserve",
                            os.path.join(self.imgs, f"{image}.img")], capture_output=True, text=True)
        if r.returncode != 0:
            raise SystemExit(f"carrierconfig: cannot extract {image}:{path}: {r.stderr.strip()}")
        return out

    def read(self, image: str, path: str) -> bytes:
        with open(self._extract(image, path), "rb") as f:
            return f.read()

    def tree(self, image: str, path: str) -> dict[str, bytes]:
        """{relative path: content} of the files in a directory of an image."""
        root = self._extract(image, path)
        out = {}
        for d, _, files in os.walk(root):
            for fn in files:
                p = os.path.join(d, fn)
                with open(p, "rb") as f:
                    out[os.path.relpath(p, root)] = f.read()
        return out


def collect(read, tree) -> dict[str, bytes]:
    """{source: content} of every stock file the data is made of. read(image, path)
    and tree(image, path) give file contents (see Stock)."""
    out = {}
    apks = {}
    for apk in sorted(set(ASSETS) | set(RES_XML.values()) | set(TEST)):
        apks[apk] = out[source(apk)] = read(*apk)
    for apk, data in apks.items():
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            names = set(z.namelist())
            if apk in ASSETS:
                for n in sorted(names):
                    if n.startswith("assets/") and not n.endswith("/"):
                        out[source(apk, n)] = z.read(n)
            for entry in TEST.get(apk, ()):
                if entry not in names:
                    raise SystemExit(f"carrierconfig: {source(apk)} has no {entry}")
                out[source(apk, entry)] = z.read(entry)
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
                raise SystemExit(f"carrierconfig: {image}:{path}/{rel} is not a file stock reads; "
                                 "check OplusCarrierConfigService before shipping it")
    return out


def check(files: dict[str, bytes], listed: dict[str, str]) -> list[str]:
    """Differences between what stock has and carrierconfig.txt."""
    errs = [f"{s}: in the stock images, not in carrierconfig.txt" for s in sorted(files.keys() - listed.keys())]
    errs += [f"{s}: in carrierconfig.txt, not in the stock images" for s in sorted(listed.keys() - files.keys())]
    errs += [f"{s}: sha256 {sha256(files[s])}, carrierconfig.txt says {listed[s]}"
             for s in sorted(files.keys() & listed.keys()) if sha256(files[s]) != listed[s]]
    return errs


def render_list(build: str, files: dict[str, bytes]) -> str:
    lines = [f"# Stock files of VibeOS's CarrierConfig data, from {build}: `vos blobs carrierconfig <dev>`",
             "# checks them and `vos blobs carrierconfig <dev> list` rewrites this file (tools/vblobs/carrierconfig.py).",
             "# <image>:<path>[!<entry in the APK>] <sha256>"]
    lines += [f"{s} {sha256(d)}" for s, d in sorted(files.items())]
    return "\n".join(lines) + "\n"


def convert(src: str, data: bytes) -> bytes:
    """The shipped form of a stock file: binary resource XML decoded, the rest as is."""
    if dest(src).startswith("res/"):
        root = axml.parse(data)
        if axml.has_namespaces(root):
            raise SystemExit(f"carrierconfig: {src} uses XML namespaces; the text form would read differently")
        return axml.to_xml(root, f"Decoded by vblobs from {src} (sha256 {sha256(data)})").encode("utf-8")
    return data


def render_bp(build: str) -> str:
    return (f"// Generated by vblobs carrierconfig from {build} (devices/<dev>/carrierconfig.txt). Do not edit.\n"
            "// com.android.carrierconfig with stock's carrier-config data as its assets.\n\n"
            + _bp_module("android_app", {"name": MODULE, "defaults": [DEFAULTS], "asset_dirs": ["data"]}))


def write(out: str, build: str, files: dict[str, bytes]) -> int:
    if os.path.isdir(out):
        shutil.rmtree(out)
    dests = []
    for src, data in sorted(files.items()):
        d = dest(src)
        if d is None:
            continue
        p = os.path.join(out, d if d.startswith("test/") else os.path.join("data", d))
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "wb") as f:
            f.write(convert(src, data))
        os.chmod(p, 0o444)
        dests.append(d)
    dests.sort()
    with open(os.path.join(out, "Android.bp"), "w") as f:
        f.write(render_bp(build))
    return len(dests)


def carrierconfig(dev: Device, mode: str = "") -> bool:
    if mode not in ("", "list"):
        raise SystemExit(f"vblobs: carrierconfig: unknown mode {mode!r}")
    list_path = os.path.join(dev.dir, "carrierconfig.txt")
    with tempfile.TemporaryDirectory() as tmp:
        st = Stock(dev, tmp)
        files = collect(st.read, st.tree)
        if mode == "list":
            with open(list_path, "w") as f:
                f.write(render_list(dev.build, files))
            print(f"carrierconfig: wrote {os.path.relpath(list_path, SRC)} ({len(files)} files); review the diff")
            return True
        with open(list_path) as f:
            listed = parse_list(f.read())
        errs = check(files, listed)
        for e in errs:
            print(f"carrierconfig: {e}")
        if errs:
            return False
        out = os.path.join(SRC, "vendor", dev.oem, dev.codename, "carrierconfig")
        n = write(out, dev.build, files)
    print(f"carrierconfig: {len(files)} stock files, sha256 checked; {n} data files into "
          f"{os.path.relpath(out, SRC)}")
    return True
