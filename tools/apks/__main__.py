# SPDX-License-Identifier: Apache-2.0
"""apks: the prebuilt apps VibeOS ships (vendor/vibeos/prebuilts/apks.txt).

    python3 -m apks fetch    download what is missing into the cache, check every
                             file's sha256 and APK signer against the lock file,
                             and stage them with an Android.bp in vendor/vibeos-apks/
                             (outside the repo: no binaries in git)
    python3 -m apks index    check the lock file against F-Droid's signed index:
                             index-v1.jar must be signed by the f-droid.org repo
                             key, and list each pinned file with the same sha256
                             and signer; prints newer versions it offers

The apps keep their publishers' signatures: they are installed as user apps at
first boot by apps/Preinstall from /product/etc/preinstall, so the F-Droid client
can update them.
"""

import hashlib
import json
import os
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
JAVA = os.path.join(SRC, "prebuilts", "jdk", "jdk21", "linux-x86", "bin", "java")
APKSIGNER = os.path.join(SRC, "out", "host", "linux-x86", "framework", "apksigner.jar")
ABIS = {"arm64": "arm64-v8a", "x86_64": "x86_64"}


def parse(text: str) -> list[dict]:
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        f = line.split()
        if len(f) not in (6, 7) or not f[2].isdigit() or len(f[4]) != 64 or len(f[5]) != 64:
            raise SystemExit(f"apks: apks.txt:{n}: cannot read {line!r}")
        if len(f) == 7 and f[6] not in ABIS:
            raise SystemExit(f"apks: apks.txt:{n}: unknown abi {f[6]!r}")
        out.append({"module": f[0], "package": f[1], "versionCode": int(f[2]), "file": f[3],
                    "sha256": f[4], "signer": f[5], "abi": f[6] if len(f) == 7 else None})
    return out


def signers(path: str, *extra: str) -> list[str]:
    """Certificate sha256 digests of the signers apksigner verifies, or [] if it does not."""
    r = subprocess.run([JAVA, "-jar", APKSIGNER, "verify", "--print-certs", *extra, path],
                       capture_output=True, text=True)
    if r.returncode != 0:
        return []
    return sorted({l.rsplit(" ", 1)[1] for l in r.stdout.splitlines()
                   if "certificate SHA-256 digest:" in l})


def _sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def _download(url: str, dest: str) -> None:
    tmp = dest + ".part"
    with urllib.request.urlopen(url, timeout=120) as r, open(tmp, "wb") as f:
        shutil.copyfileobj(r, f)
    os.replace(tmp, dest)


def module(e: dict) -> str:
    """The file goes to /product/etc/preinstall/<module>.preinstall, unchanged; the
    VibeOSPreinstall app installs it as a user app at first boot. Not *.apk: release
    signing refuses APKs it has no key entry for. Not a system app: as user apps they
    unpack native libraries normally (Fennec needs that), F-Droid can update them
    and the user can uninstall them."""
    props = [f'    name: "preinstall_{e["module"]}",', "    product_specific: true,",
             f'    src: "{e["file"]}",', '    sub_dir: "preinstall",',
             f'    filename: "{e["module"]}.preinstall",']
    return "prebuilt_etc {\n" + "\n".join(props) + "\n}\n"


def fetch() -> bool:
    with open(LOCK) as f:
        entries = parse(f.read())
    os.makedirs(CACHE, exist_ok=True)
    ok = True
    for e in entries:
        path = os.path.join(CACHE, e["file"])
        if not os.path.exists(path) or _sha256(path) != e["sha256"]:
            print(f"apks: downloading {e['file']}")
            _download(REPO + e["file"], path)
        got = _sha256(path)
        if got != e["sha256"]:
            print(f"apks: {e['file']} is {got}, apks.txt says {e['sha256']}")
            ok = False
            continue
        s = signers(path)
        if s != [e["signer"]]:
            print(f"apks: {e['file']} signed by {s}, apks.txt says {e['signer']}")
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
    for e in entries:
        shutil.copyfile(os.path.join(CACHE, e["file"]), os.path.join(STAGE, e["file"]))
    with open(os.path.join(STAGE, "Android.bp"), "w") as f:
        f.write("// Generated by `vos apks fetch` from vendor/vibeos/prebuilts/apks.txt. Do not edit.\n\n"
                + "\n".join(module(e) for e in entries))
    print(f"apks: {len(entries)} apps staged in {os.path.relpath(STAGE, SRC)}")
    return True


def index() -> bool:
    with open(LOCK) as f:
        entries = parse(f.read())
    with tempfile.TemporaryDirectory() as tmp:
        jar = os.path.join(tmp, "index-v1.jar")
        _download(REPO + "index-v1.jar", jar)
        # The index is v1-signed with SHA1withRSA: apksigner accepts that for API 21-23.
        s = signers(jar, "--min-sdk-version", "21", "--max-sdk-version", "23")
        if s != [REPO_KEY]:
            print(f"apks: index-v1.jar signed by {s}, not the f-droid.org repo key")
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


def main(argv=None) -> int:
    argv = sys.argv[1:] if argv is None else argv
    steps = {"fetch": fetch, "index": index}
    if len(argv) != 1 or argv[0] not in steps:
        print(__doc__)
        return 2
    return 0 if steps[argv[0]]() else 1


if __name__ == "__main__":
    sys.exit(main())
