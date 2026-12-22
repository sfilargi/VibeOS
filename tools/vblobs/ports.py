# SPDX-License-Identifier: Apache-2.0
"""ports: stock system-side files VibeOS carries over.

The stock vendor side serves HALs whose stock clients live on stock's system,
system_ext and product partitions, which VibeOS replaces: the QTI IMS stack
(the platform-signed org.codeaurora.ims app and its libraries; without it no
ImsService, no VoLTE) and OEM thermal daemons whose output vendor charger,
touch, and display HALs read directly.

devices/<dev>/ports.txt lists each file: `<image>:<path> <sha256> <kind>
[key=value ...]`. This step reads them out of the verified stock images,
checks the sha256, copies them to vendor/<oem>/<dev>/ports/ (local only, like
the staged images) and writes the Android.bp there. Kinds:

  app  android_app_import, re-signed (certificate=, default platform: the stock
       seapp_contexts line needs seinfo=platform, and our framework only trusts
       our platform key); dex and every other entry stay byte-identical.
       certificate=PRESIGNED keeps the publisher's signature and the whole file
       byte-identical (presigned + preprocessed, as MindTheGapps imports Google's apps)
  apex prebuilt_apex, byte-identical and presigned (apps=<a,b> names the apps inside)
  lib  cc_prebuilt_library_shared (64-bit), opaque like the vendor prebuilts
  jar  dex_import (the stock dex, not recompiled)
  bin  cc_prebuilt_binary (64-bit), opaque
  etc  prebuilt_etc at <path> (under the partition's etc/)
  link install_symlink at <path> pointing to target=

Images: system (paths under /system inside the stock system-as-root image),
system_ext, product, and my_product (which must pass to=<partition> since
VibeOS replaces /my_product separately via myproduct.py). Options:
to=<partition> installs the file there instead of in its stock partition (the
generic system image takes no device files, so stock /system libraries and
/my_product configs go to system_ext); name=<module> names the module (a lib
keeps its stock file name as its stem).

Step:
  ports   needs the stock images (vos stock unpack)
"""

import hashlib
import os
import shutil
import subprocess
import tempfile

from .config import SRC, Device, tool
from .generate import OPAQUE_CC, _bp_module

FLAG = {"system": None, "system_ext": "system_ext_specific", "product": "product_specific"}
SRC_IMAGES = set(FLAG) | {"my_product", "my_stock"}
KINDS = ("app", "lib", "bin", "etc", "jar", "link", "apex")


def presigned(e: dict) -> bool:
    """An app that keeps its publisher's signature (and every byte)."""
    return e["kind"] == "app" and e.get("certificate") == "PRESIGNED"


def installed(e: dict) -> str:
    """The partition the entry is installed in."""
    return e.get("to", e["image"])


def installed_path(e: dict) -> str:
    """The entry's path inside its installed partition (as Soong installs it)."""
    base = os.path.basename(e.get("zip_entry") or e["path"])
    if e["kind"] == "jar":
        return f"/framework/{os.path.splitext(base)[0]}.jar"
    if e["kind"] == "apex":
        return f"/apex/{base}"
    if e["kind"] == "app" and e.get("name"):
        sub = "priv-app" if "/priv-app/" in e["path"] else "app"
        return f"/{sub}/{e['name']}/{e['name']}.apk"
    if e["kind"] == "lib" and e.get("zip_entry"):
        return f"/lib64/{base}"
    if e["kind"] == "etc" and "sub_dir" in e:
        sub_dir = e["sub_dir"].strip("/")
        return f"/etc/{sub_dir}/{base}" if sub_dir else f"/etc/{base}"
    return e["path"]


def staged_rel(e: dict) -> str:
    """Relative path under vendor/<oem>/<dev>/ports/."""
    if e.get("zip_entry"):
        return f"{e['image']}{installed_path(e)}"
    return f"{e['image']}{e['path']}"


def image_path(e: dict) -> str:
    """The entry's path inside the stock image (system.img is system-as-root)."""
    return ("/system" if e["image"] == "system" else "") + e["path"]


def parse(text: str) -> list[dict]:
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        src, sha, kind, *opts = line.split()
        image, _, path = src.partition(":")
        if image not in SRC_IMAGES or not path.startswith("/") or kind not in KINDS:
            raise SystemExit(f"vblobs: ports.txt:{n}: cannot read {line!r}")
        e = {"image": image, "path": path, "sha256": sha, "kind": kind}
        for o in opts:
            k, _, v = o.partition("=")
            e[k] = v
        if installed(e) not in FLAG:
            raise SystemExit(f"vblobs: ports.txt:{n}: unknown partition {installed(e)!r}")
        if "zip_entry" in e and (
            e["kind"] != "lib" or not e["zip_entry"] or e["zip_entry"].startswith("/")
        ):
            raise SystemExit(f"vblobs: ports.txt:{n}: invalid zip_entry {e['zip_entry']!r}")
        if "apps" in e and (e["kind"] != "apex" or not e["apps"]):
            raise SystemExit(f"vblobs: ports.txt:{n}: apps= is for apex entries")
        if e["kind"] == "apex" and not path.startswith("/apex/"):
            raise SystemExit(f"vblobs: ports.txt:{n}: apex files must be under /apex")
        if "sub_dir" in e and (
            e["kind"] != "etc" or not e["sub_dir"] or e["sub_dir"].startswith("/") or ".." in e["sub_dir"].split("/")
        ):
            raise SystemExit(f"vblobs: ports.txt:{n}: invalid sub_dir {e['sub_dir']!r}")
        out.append(e)
    return out


def module(e: dict) -> tuple[str, str]:
    """(module name, Android.bp text) for one entry."""
    rel = staged_rel(e)
    base = os.path.basename(e.get("zip_entry") or e["path"])
    part = installed(e)
    flag = {FLAG[part]: True} if FLAG[part] else {}
    if e["kind"] == "app":
        name = e.get("name") or os.path.splitext(base)[0]
        if presigned(e):
            props = {"name": name, **flag, "apk": rel, "presigned": True, "preprocessed": True,
                     "dex_preopt": {"enabled": False}}
        else:
            props = {"name": name, **flag, "apk": rel, "certificate": e.get("certificate", "platform"),
                     "dex_preopt": {"enabled": False}, "enforce_uses_libs": False}
        if "/priv-app/" in e["path"]:
            props["privileged"] = True
        return name, _bp_module("android_app_import", props)
    if e["kind"] == "lib":
        stem = os.path.splitext(base)[0]
        name = e.get("name") or stem
        props = {"name": name, **flag, **OPAQUE_CC, "target": {"android_arm64": {"srcs": [rel]}},
                 "compile_multilib": "64"}
        if name != stem:
            props["stem"] = stem
        return name, _bp_module("cc_prebuilt_library_shared", props)
    if e["kind"] == "bin":
        d = os.path.dirname(e["path"])
        if not (d == "/bin" or d.startswith("/bin/")):
            raise SystemExit(f"vblobs: ports.txt: {rel}: binaries must be under /bin")
        rel_dir = d[len("/bin/"):] if d != "/bin" else ""
        name = e.get("name") or base
        props = {"name": name, **flag, **OPAQUE_CC, "target": {"android_arm64": {"srcs": [rel]}},
                 "compile_multilib": "64"}
        if rel_dir:
            props["relative_install_path"] = rel_dir
        if name != base:
            props["stem"] = base
        return name, _bp_module("cc_prebuilt_binary", props)
    if e["kind"] == "etc":
        if "sub_dir" in e:
            sub_dir = e["sub_dir"].strip("/")
            inst_path = f"/etc/{sub_dir}/{base}" if sub_dir else f"/etc/{base}"
        else:
            sub = os.path.dirname(e["path"])
            if not (sub == "/etc" or sub.startswith("/etc/")):
                raise SystemExit(f"vblobs: ports.txt: {rel}: etc files must be under /etc")
            sub_dir = sub[len("/etc/"):] if sub != "/etc" else ""
            inst_path = e["path"]
        name = e.get("name") or ("port_" + inst_path.strip("/").replace("/", "_"))
        props = {"name": name, **flag, "src": rel, "filename": base}
        if sub_dir:
            props["sub_dir"] = sub_dir
        return name, _bp_module("prebuilt_etc", props)
    if e["kind"] == "jar":
        stem = os.path.splitext(base)[0]
        name = e.get("name") or stem
        props = {"name": name, **flag, "jars": [rel]}
        if name != stem:
            props["stem"] = stem
        return name, _bp_module("dex_import", props)
    if e["kind"] == "apex":
        name = e.get("name") or os.path.splitext(base)[0]
        props = {"name": name, **flag, "src": rel, "filename": base}
        if e.get("apps"):
            props["apps"] = e["apps"].split(",")
        return name, _bp_module("prebuilt_apex", props)
    name = "port_" + e["path"].strip("/").replace("/", "_")
    return name, _bp_module("install_symlink", {
        "name": name, **flag, "installed_location": e["path"].lstrip("/"), "symlink_target": e["target"]})


def ports_uses_namespace(dev: Device) -> bool:
    """Whether vendor/<oem>/<dev>/ports/ declares its own soong_namespace."""
    return bool((dev.raw.get("ports") or {}).get("namespace", False))


def ports(dev: Device) -> bool:
    with open(os.path.join(dev.dir, "ports.txt")) as f:
        entries = parse(f.read())
    return stage(entries, dev.path("unpacked", "IMAGES"),
                 os.path.join(SRC, "vendor", dev.oem, dev.codename, "ports"),
                 f"{dev.build} (devices/{dev.codename}/ports.txt)", "ports",
                 ports_uses_namespace(dev))


def stage(entries: list[dict], imgs: str, out: str, source: str, step: str, ns: bool) -> bool:
    """Read entries out of the stock images in imgs, check each sha256, copy them to
    out and write out/Android.bp and out/<step>.mk (PRODUCT_PACKAGES)."""
    if os.path.isdir(out):
        shutil.rmtree(out)
    mods, names = [], []
    with tempfile.TemporaryDirectory() as tmp:
        for e in entries:
            name, bp = module(e)
            mods.append(bp)
            names.append(name)
            if e["kind"] == "link":
                continue
            got = os.path.join(tmp, "f")
            subprocess.run([tool("fsck.erofs"), f"--extract={got}", f"--path={image_path(e)}", "--no-preserve",
                            os.path.join(imgs, f"{e['image']}.img")],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            if e.get("zip_entry"):
                import zipfile
                raw_zip = got + ".zip"
                os.replace(got, raw_zip)
                with zipfile.ZipFile(raw_zip) as zf, open(got, "wb") as out_f:
                    out_f.write(zf.read(e["zip_entry"]))
                os.unlink(raw_zip)
            with open(got, "rb") as f:
                digest = hashlib.sha256(f.read()).hexdigest()
            if digest != e["sha256"]:
                print(f"vblobs: {e['image']}:{e['path']} is {digest}, ports.txt says {e['sha256']}")
                return False
            dest = os.path.join(out, staged_rel(e))
            os.makedirs(os.path.dirname(dest), exist_ok=True)
            shutil.move(got, dest)
            os.chmod(dest, 0o444)
    os.makedirs(out, exist_ok=True)
    rel_out = os.path.relpath(out, SRC)
    with open(os.path.join(out, "Android.bp"), "w") as f:
        f.write(f"// Generated by vblobs {step} from {source}. Do not edit.\n\n"
                + ("soong_namespace {\n}\n\n" if ns else "")
                + "\n".join(mods))
    with open(os.path.join(out, f"{step}.mk"), "w") as f:
        f.write(f"# Generated by vblobs {step} from {source}. Do not edit.\n"
                + (f"PRODUCT_SOONG_NAMESPACES += {rel_out}\n" if ns else "")
                + "PRODUCT_PACKAGES += \\\n"
                + " \\\n".join(f"    {n}" for n in names) + "\n")
    print(f"{step}: {len(entries)} entries, sha256 checked, into {rel_out}")
    return True


TF_DIR = {"system": "SYSTEM", "system_ext": "SYSTEM_EXT", "product": "PRODUCT"}


def _entries(data: bytes, skip_signature: bool) -> dict:
    """{name: (compress_type, sha256 of the content)} of a zip held in memory."""
    import io
    import zipfile
    out = {}
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        for i in z.infolist():
            if skip_signature and i.filename.startswith("META-INF/"):
                continue
            out[i.filename] = (i.compress_type, hashlib.sha256(z.read(i)).hexdigest())
    return out


def compare(kind: str, stock: bytes, built: bytes) -> list[str]:
    """Differences between a stock file and the one in a build, as text lines.

    Shared objects, binaries and etc files must be byte-identical. Jars: the same dex entries (the
    build may rewrite the zip around them). APKs: the same entries, contents
    and compression, apart from the signature (META-INF and the signing block)."""
    if kind in ("lib", "bin", "etc", "apex", "presigned"):
        return [] if stock == built else ["content differs"]
    if kind == "jar":
        s = {n: v[1] for n, v in _entries(stock, False).items() if n.endswith(".dex")}
        b = {n: v[1] for n, v in _entries(built, False).items() if n.endswith(".dex")}
        return [] if s == b and s else [f"dex entries differ: stock {sorted(s)}, built {sorted(b)}"]
    s, b = _entries(stock, True), _entries(built, True)
    diff = [f"{n}: only in stock" for n in sorted(s.keys() - b.keys())]
    diff += [f"{n}: only in build" for n in sorted(b.keys() - s.keys())]
    diff += [f"{n}: {'compression' if s[n][0] != b[n][0] else 'content'} differs"
             for n in sorted(s.keys() & b.keys()) if s[n] != b[n]]
    return diff


def _read(tf: str, z, name: str) -> bytes:
    if z:
        return z.read(name)
    with open(os.path.join(tf, name), "rb") as f:
        return f.read()


def _signer(apk: bytes) -> bytes | None:
    """The signer certificate of an APK, read with tools/release/check_apk_certs.py."""
    import importlib.util
    path = os.path.join(SRC, "vendor", "vibeos", "tools", "release", "check_apk_certs.py")
    spec = importlib.util.spec_from_file_location("check_apk_certs", path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    with tempfile.NamedTemporaryFile(suffix=".apk") as f:
        f.write(apk)
        f.flush()
        return mod.signer_cert(f.name)


def ports_check(dev: Device, tf: str, mode: str = "", listing: str = "") -> bool:
    """The ported files in a target-files (directory or zip) are the stock ones.

    mode "if-present" (release signing) accepts a build with none of them, one
    made before they were added; `vos release build` checks without it. listing
    is the ports.txt the build was made from (the release's snapshot, taken when
    `vos release build` starts); default: the device's current one."""
    with open(listing or os.path.join(dev.dir, "ports.txt")) as f:
        entries = parse(f.read())
    return check(entries, os.path.join(SRC, "vendor", dev.oem, dev.codename, "ports"), tf, mode,
                 "ports-check", "vos blobs ports")


def check(entries: list[dict], staged: str, tf: str, mode: str, step: str, restage: str) -> bool:
    """The staged files of entries are in the target-files tf unchanged (see compare)."""
    import zipfile
    entries = [e for e in entries if e["kind"] != "link"]
    z = zipfile.ZipFile(tf) if os.path.isfile(tf) else None
    if mode == "-":
        mode = ""
    if mode not in ("", "if-present"):
        raise SystemExit(f"vblobs: {step}: unknown mode {mode!r}")
    if mode:
        def there(name):
            return name in z.namelist() if z else os.path.exists(os.path.join(tf, name))
        present = [e for e in entries if there(TF_DIR[installed(e)] + installed_path(e))]
        if not present:
            print(f"{step}: none of the {len(entries)} files is in this build (made before them)")
            return True
    bad = 0
    for e in entries:
        name = TF_DIR[installed(e)] + installed_path(e)
        with open(os.path.join(staged, staged_rel(e)), "rb") as f:
            stock = f.read()
        if hashlib.sha256(stock).hexdigest() != e["sha256"]:
            print(f"{step}: staged {e['image']}:{e['path']} is not the stock file; rerun {restage}")
            return False
        try:
            built = _read(tf, z, name)
        except (KeyError, FileNotFoundError):
            print(f"{step}: {name} missing from the build")
            bad += 1
            continue
        for d in compare("presigned" if presigned(e) else e["kind"], stock, built):
            print(f"{step}: {name}: {d}")
            bad += 1
        if e["kind"] == "app" and e.get("certificate", "platform") == "platform":  # not PRESIGNED
            platform = _signer(_read(tf, z, "SYSTEM/framework/framework-res.apk"))
            if platform is None or _signer(built) != platform:
                print(f"{step}: {name}: not signed with the platform certificate of framework-res.apk")
                bad += 1
    print(f"{step}: {len(entries)} files, {bad} differences")
    return bad == 0
