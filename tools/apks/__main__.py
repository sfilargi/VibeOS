# SPDX-License-Identifier: Apache-2.0
"""apks: the prebuilt apps VibeOS ships (vendor/vibeos/prebuilts/apks.txt).

    python3 -m apks fetch    download what is missing into the cache, check every
                             file's sha256 and APK signer against the lock file,
                             and stage them with an Android.bp in vendor/vibeos-apks/
                             (outside the repo: no binaries in git)
    python3 -m apks index    check the lock file against the signed repository
                             indices:
                             - F-Droid's index-v1.jar (f-droid.org repo key)
                             - StavStore's index-v1.jar (the owner's F-Droid
                               repository, its own repo key)
                             - GrapheneOS's metadata.1.0.sjson (Signify Ed25519 key)

The apps keep their publishers' signatures: they are installed as user apps at
first boot by apps/Preinstall from /product/etc/preinstall, so F-Droid / Google
Play / StavStore can update them and the user can uninstall them.
"""

import base64
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

SRC = os.environ.get("VIBEOS_SRC", "/src")
LOCK = os.path.join(SRC, "vendor", "vibeos", "prebuilts", "apks.txt")
SRC_LOCK = os.path.join(SRC, "vendor", "vibeos", "tools", "release", "prebuilt-sources.txt")
CACHE = os.path.join(os.environ.get("HOME", "/home/builder"), "apks")
STAGE = os.path.join(SRC, "vendor", "vibeos-apks")
REPO = "https://f-droid.org/repo/"
REPO_KEY = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"
# StavStore (github.com/sfilargi/StavStore), the owner's self-hosted F-Droid repository:
# docs/DEPLOYMENT.md "Repo fingerprint" (key generated on apps1 2026-12-05), served under
# /fdroid/repo/ (docs/ARCHITECTURE.md). Same index-v1 format and check as f-droid.org.
STAVSTORE_REPO = "https://apk.lan.stavros.fi/fdroid/repo/"
STAVSTORE_REPO_KEY = "2f9c44a8723ffc0af49fadc2cd111746bdb9571a0fde05db0720d92af47225b4"
FDROID_REPOS = {"fdroid": (REPO, REPO_KEY), "stavstore": (STAVSTORE_REPO, STAVSTORE_REPO_KEY)}
# GrapheneOS app repository (Apps/app/build.gradle.kts REPO_BASE_URL & REPO_PUBLIC_KEY).
GRAPHENEOS_REPO = "https://apps.grapheneos.org"
GRAPHENEOS_META = GRAPHENEOS_REPO + "/metadata.1.0.sjson"
GRAPHENEOS_PUBKEY = "RWQtZwEu1br1lMh911L3yPOs97cQb9LOks/ALBbqGl21ul695ocWR/ir"
ED25519_SPKI_PREFIX = bytes.fromhex("302a300506032b6570032100")
JAVA = os.path.join(SRC, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
APKSIGNER = os.path.join(SRC, "out", "host", "linux-x86", "framework", "apksigner.jar")
ABIS = {"arm64": "arm64-v8a", "x86_64": "x86_64"}
SOURCES = {"fdroid", "grapheneos", "stavstore"}


def parse(text: str) -> list[dict]:
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        f = line.split()
        if len(f) not in (6, 7, 8) or not f[2].isdigit() or len(f[4]) != 64 or len(f[5]) != 64:
            raise SystemExit(f"apks: apks.txt:{n}: cannot read {line!r}")
        abi = None
        source = "fdroid"
        if len(f) >= 7:
            # "any": no ABI pin (an APK without native code, or one with every ABI).
            if f[6] != "any" and f[6] not in ABIS:
                raise SystemExit(f"apks: apks.txt:{n}: unknown abi {f[6]!r}")
            abi = None if f[6] == "any" else f[6]
        if len(f) == 8:
            if f[7] not in SOURCES:
                raise SystemExit(f"apks: apks.txt:{n}: unknown source {f[7]!r}")
            source = f[7]
        out.append({"module": f[0], "package": f[1], "versionCode": int(f[2]), "file": f[3],
                    "sha256": f[4], "signer": f[5], "abi": abi, "source": source})
    return out


def signers(path: str, *extra: str) -> list[str]:
    """Certificate sha256 digests of the APK signers apksigner verifies (excluding
    Source Stamp), or [] if verification fails."""
    r = subprocess.run([JAVA, "-jar", APKSIGNER, "verify", "--print-certs", *extra, path],
                       capture_output=True, text=True)
    if r.returncode != 0:
        return []
    return sorted({l.rsplit(" ", 1)[1] for l in r.stdout.splitlines()
                   if "certificate SHA-256 digest:" in l
                   and not l.startswith("Source Stamp Signer:")})


def verify_signify_ed25519(raw: bytes, pubkey_b64: str = GRAPHENEOS_PUBKEY) -> bytes:
    """Verify a GrapheneOS Signify-signed metadata blob (line 1 = JSON, line 2 = base64
    Signify Ed25519 signature) using openssl and return the verified payload bytes."""
    raw_pub = base64.b64decode(pubkey_b64)
    if len(raw_pub) != 42 or raw_pub[:2] != b"Ed":
        raise ValueError("invalid Signify Ed25519 public key")
    key_id, ed_pub = raw_pub[2:10], raw_pub[10:42]
    nl = raw.find(b"\n")
    if nl < 0:
        raise ValueError("missing signature line in metadata")
    msg, sig_b64 = raw[:nl], raw[nl + 1:].strip()
    raw_sig = base64.b64decode(sig_b64)
    if len(raw_sig) != 74 or raw_sig[:2] != b"Ed" or raw_sig[2:10] != key_id:
        raise ValueError("signature format or key id mismatch")
    ed_sig = raw_sig[10:74]
    with tempfile.TemporaryDirectory() as tmp:
        pub_p = os.path.join(tmp, "pub.der")
        msg_p = os.path.join(tmp, "msg")
        sig_p = os.path.join(tmp, "sig")
        with open(pub_p, "wb") as f:
            f.write(ED25519_SPKI_PREFIX + ed_pub)
        with open(msg_p, "wb") as f:
            f.write(msg)
        with open(sig_p, "wb") as f:
            f.write(ed_sig)
        r = subprocess.run(
            ["openssl", "pkeyutl", "-verify", "-pubin", "-keyform", "DER",
             "-inkey", pub_p, "-rawin", "-in", msg_p, "-sigfile", sig_p],
            capture_output=True, text=True,
        )
        if r.returncode != 0:
            raise ValueError(f"Ed25519 signature verification failed: {r.stderr.strip()}")
    return msg


def _sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def _download(url: str, dest: str) -> None:
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    tmp = dest + ".part"
    with urllib.request.urlopen(url, timeout=180) as r, open(tmp, "wb") as f:
        shutil.copyfileobj(r, f)
    os.replace(tmp, dest)


def _download_url(e: dict) -> str:
    if e["source"] == "grapheneos":
        return f"{GRAPHENEOS_REPO}/packages/{e['package']}/{e['versionCode']}/{e['file']}"
    return FDROID_REPOS[e["source"]][0] + e["file"]


def _cache_path(e: dict) -> str:
    if e["source"] == "grapheneos":
        return os.path.join(CACHE, "grapheneos", e["package"], str(e["versionCode"]), e["file"])
    if e["source"] == "stavstore":
        return os.path.join(CACHE, "stavstore", e["file"])
    return os.path.join(CACHE, e["file"])


def _stage_relpath(e: dict, is_bundle: bool) -> str:
    if is_bundle:
        return os.path.join(e["module"], e["file"])
    return e["file"]


def _sanitize_split_name(filename: str) -> str:
    stem = filename[:-4] if filename.endswith(".apk") else filename
    return re.sub(r"[^A-Za-z0-9_.-]", "_", stem)


def module(e: dict) -> str:
    """Single-APK module: goes to /product/etc/preinstall/<module>.preinstall,
    unchanged; VibeOSPreinstall installs it as a user app at first boot. Not *.apk:
    release signing refuses APKs it has no key entry for."""
    props = [f'    name: "preinstall_{e["module"]}",', "    product_specific: true,",
             f'    src: "{e["file"]}",', '    sub_dir: "preinstall",',
             f'    filename: "{e["module"]}.preinstall",']
    return "prebuilt_etc {\n" + "\n".join(props) + "\n}\n"


def bundle_modules(entries: list[dict]) -> str:
    """Split-APK bundle: all splits go to /product/etc/preinstall/<module>/<stem>.preinstall.
    base.apk is named preinstall_<module> and lists the remaining splits in required:,
    so PRODUCT_PACKAGES += preinstall_<module> pulls in the whole bundle."""
    mod = entries[0]["module"]
    bases = [e for e in entries if e["file"] == "base.apk"]
    if len(bases) != 1:
        raise SystemExit(f"apks: split bundle {mod} must contain exactly one base.apk")
    base = bases[0]
    splits = [e for e in entries if e["file"] != "base.apk"]
    blocks = []
    split_names = []
    for s in splits:
        stem = _sanitize_split_name(s["file"])
        sname = f"preinstall_{mod}__{stem}"
        split_names.append(sname)
        props = [
            f'    name: "{sname}",',
            "    product_specific: true,",
            f'    src: "{mod}/{s["file"]}",',
            f'    sub_dir: "preinstall/{mod}",',
            f'    filename: "{stem}.preinstall",',
        ]
        blocks.append("prebuilt_etc {\n" + "\n".join(props) + "\n}\n")
    req_lines = ",\n".join(f'        "{n}"' for n in split_names)
    base_props = [
        f'    name: "preinstall_{mod}",',
        "    product_specific: true,",
        f'    src: "{mod}/{base["file"]}",',
        f'    sub_dir: "preinstall/{mod}",',
        '    filename: "base.preinstall",',
        "    required: [\n" + req_lines + ",\n    ],",
    ]
    blocks.insert(0, "prebuilt_etc {\n" + "\n".join(base_props) + "\n}\n")
    return "\n".join(blocks)


def group_entries(entries: list[dict]) -> list[tuple[str, list[dict]]]:
    groups: dict[str, list[dict]] = {}
    for e in entries:
        g = groups.setdefault(e["module"], [])
        if g and (g[0]["package"] != e["package"] or g[0]["versionCode"] != e["versionCode"]
                  or g[0]["source"] != e["source"]):
            raise SystemExit(f"apks: module {e['module']} has mismatched package/version/source")
        g.append(e)
    return list(groups.items())


def fetch() -> bool:
    with open(LOCK) as f:
        entries = parse(f.read())
    os.makedirs(CACHE, exist_ok=True)
    ok = True
    for e in entries:
        path = _cache_path(e)
        if not os.path.exists(path) or _sha256(path) != e["sha256"]:
            print(f"apks: downloading {e['module']}/{e['file']}")
            _download(_download_url(e), path)
        got = _sha256(path)
        if got != e["sha256"]:
            print(f"apks: {e['module']}/{e['file']} is {got}, apks.txt says {e['sha256']}")
            ok = False
            continue
        s = signers(path)
        if s != [e["signer"]]:
            print(f"apks: {e['module']}/{e['file']} signed by {s}, apks.txt says {e['signer']}")
            ok = False
            continue
        print(f"apks: {e['module']}: {e['file']} sha256 and signer as pinned")
    if ok and os.path.exists(SRC_LOCK):
        with open(SRC_LOCK) as f:
            for raw in f.read().splitlines():
                line = raw.split("#", 1)[0].strip()
                if not line:
                    continue
                sf = line.split(None, 6)
                if len(sf) != 7:
                    continue
                mod, pkg, vc, sfile, ssha, surl = sf[0], sf[1], int(sf[2]), sf[3], sf[4], sf[5]
                matched = [e for e in entries if e["module"] == mod]
                if not matched:
                    continue
                if matched[0]["package"] != pkg or matched[0]["versionCode"] != vc:
                    print(f"apks: prebuilt-sources.txt {mod} ({pkg} {vc}) does not match apks.txt")
                    ok = False
                    continue
                spath = os.path.join(CACHE, sfile)
                if not os.path.exists(spath) or _sha256(spath) != ssha:
                    print(f"apks: downloading {sfile}")
                    _download(surl, spath)
                sgot = _sha256(spath)
                if sgot != ssha:
                    print(f"apks: {sfile} is {sgot}, prebuilt-sources.txt says {ssha}")
                    ok = False
                    continue
                print(f"apks: {mod}: source {sfile} sha256 as pinned")
    if not ok:
        return False
    if os.path.isdir(STAGE):
        shutil.rmtree(STAGE)
    os.makedirs(STAGE)
    groups = group_entries(entries)
    bp_blocks = []
    for mod, grp in groups:
        is_bundle = len(grp) > 1
        for e in grp:
            dst = os.path.join(STAGE, _stage_relpath(e, is_bundle))
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.copyfile(_cache_path(e), dst)
        bp_blocks.append(bundle_modules(grp) if is_bundle else module(grp[0]))
    with open(os.path.join(STAGE, "Android.bp"), "w") as f:
        f.write("// Generated by `vos apks fetch` from vendor/vibeos/prebuilts/apks.txt. Do not edit.\n\n"
                + "\n".join(bp_blocks))
    print(f"apks: {len(groups)} apps ({len(entries)} files) staged in {os.path.relpath(STAGE, SRC)}")
    return True


def _check_fdroid_index(entries: list[dict], source: str = "fdroid") -> bool:
    if not entries:
        return True
    repo, key = FDROID_REPOS[source]
    with tempfile.TemporaryDirectory() as tmp:
        jar = os.path.join(tmp, "index-v1.jar")
        _download(repo + "index-v1.jar", jar)
        # The index is v1-signed with SHA1withRSA: apksigner accepts that for API 21-23.
        s = signers(jar, "--min-sdk-version", "21", "--max-sdk-version", "23")
        if s != [key]:
            print(f"apks: {source} index-v1.jar signed by {s}, not the pinned {source} repo key")
            return False
        with zipfile.ZipFile(jar) as z:
            ix = json.loads(z.read("index-v1.json"))
    ok = True
    for e in entries:
        versions = ix["packages"].get(e["package"], [])
        pinned = [p for p in versions if p["versionCode"] == e["versionCode"]]
        if not pinned:
            print(f"apks: {e['module']}: {e['package']} {e['versionCode']} no longer in the index")
            ok = False
            continue
        p = pinned[0]
        same = (p["apkName"] == e["file"] and p["hashType"] == "sha256" and p["hash"] == e["sha256"]
                and p.get("signer") == e["signer"]
                and (e["abi"] is None or p.get("nativecode") == [ABIS[e["abi"]]]))
        print(f"apks: {e['module']}: {e['file']} {'matches the index' if same else 'DIFFERS from the index'}")
        ok &= same
        newer = sorted({(q["versionCode"], q["versionName"]) for q in versions
                        if q["versionCode"] > e["versionCode"] and q.get("signer") == e["signer"]
                        and (e["abi"] is None or q.get("nativecode") == [ABIS[e["abi"]]])})
        for vc, vn in newer:
            print(f"apks: {e['module']}: newer in the index: {vn} ({vc})")
    return ok


def _check_grapheneos_index(entries: list[dict]) -> bool:
    if not entries:
        return True
    with urllib.request.urlopen(GRAPHENEOS_META, timeout=60) as r:
        raw = r.read()
    try:
        payload = verify_signify_ed25519(raw, GRAPHENEOS_PUBKEY)
    except ValueError as e:
        print(f"apks: metadata.1.0.sjson verification failed: {e}")
        return False
    meta = json.loads(payload)
    ok = True
    for mod, grp in group_entries(entries):
        pkg = grp[0]["package"]
        vc = str(grp[0]["versionCode"])
        pinfo = meta.get("packages", {}).get(pkg)
        if not pinfo:
            print(f"apks: {mod}: {pkg} missing from GrapheneOS metadata")
            ok = False
            continue
        allowed_sigs = set(pinfo.get("signatures", []))
        v = pinfo.get("variants", {}).get(vc)
        if not v:
            print(f"apks: {mod}: {pkg} {vc} missing from GrapheneOS metadata")
            ok = False
            continue
        apk_hashes = dict(zip(v.get("apks", []), v.get("apkHashes", [])))
        v_abis = set(v.get("abis", []))
        all_match = True
        for e in grp:
            same = (
                apk_hashes.get(e["file"]) == e["sha256"]
                and e["signer"] in allowed_sigs
                and (e["abi"] is None or ABIS[e["abi"]] in v_abis)
            )
            if not same:
                print(f"apks: {mod}: {e['file']} DIFFERS from GrapheneOS metadata")
                all_match = False
        if all_match:
            print(f"apks: {mod}: {len(grp)} splits ({pkg} {vc}) match signed GrapheneOS metadata")
        ok &= all_match
        abi_needed = ABIS[grp[0]["abi"]] if grp[0]["abi"] else None
        newer = sorted(
            (int(qvc), q.get("versionName", qvc))
            for qvc, q in pinfo.get("variants", {}).items()
            if int(qvc) > grp[0]["versionCode"]
            and q.get("channel") == "stable"
            and (abi_needed is None or abi_needed in q.get("abis", []))
        )
        for qvc, qvn in newer:
            print(f"apks: {mod}: newer in GrapheneOS metadata: {qvn} ({qvc})")
    return ok


def index() -> bool:
    with open(LOCK) as f:
        entries = parse(f.read())
    ok = _check_fdroid_index([e for e in entries if e["source"] == "fdroid"])
    ok &= _check_fdroid_index([e for e in entries if e["source"] == "stavstore"], "stavstore")
    ok &= _check_grapheneos_index([e for e in entries if e["source"] == "grapheneos"])
    return ok


def main(argv=None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    steps = {"fetch": fetch, "index": index}
    if len(argv) != 1 or argv[0] not in steps:
        print(__doc__)
        return 2
    return 0 if steps[argv[0]]() else 1


if __name__ == "__main__":
    sys.exit(main())
