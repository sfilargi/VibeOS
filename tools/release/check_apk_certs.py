# SPDX-License-Identifier: Apache-2.0
"""Fail a release if any app it ships is still signed with an AOSP dev key.

  check_apk_certs.py <unzipped target-files dir> <tree root>

Walks SYSTEM/, SYSTEM_EXT/ and PRODUCT/ and the APKs inside every APEX there,
reads each APK's signer certificate from its APK Signing Block (v3, else v2),
and compares it with the dev certificates in build/make/target/product/security
and the Bluetooth module's copy of one. Those keys decide SELinux seinfo and
signature permissions: an app left on one of them while mac_permissions.xml
names our key cannot even be started (zygote aborts in setcontext).
Module-specific certs (com.android.wifi.resources, ...) are reported, not fatal.
"""

import glob
import hashlib
import os
import struct
import subprocess
import sys
import tempfile
import zipfile

V2, V3 = 0x7109871A, 0xF05368C0
# AOSP ships the CTS shim APEX presigned with the test key on purpose (CTS
# installs updates to it signed the same way).
PRESIGNED_APEXES = {"com.android.apex.cts.shim.apex"}
FATAL_CERT_GLOBS = ["build/make/target/product/security/*.x509.pem",
                    "packages/modules/Bluetooth/android/app/certs/*.x509.pem"]


def pem_der(path: str) -> bytes:
    import base64
    text = open(path).read()
    body = text.split("-----BEGIN CERTIFICATE-----")[1].split("-----END CERTIFICATE-----")[0]
    return base64.b64decode("".join(body.split()))


def _lp(buf: bytes, off: int) -> tuple[bytes, int]:
    n = struct.unpack_from("<I", buf, off)[0]
    return buf[off + 4:off + 4 + n], off + 4 + n


def signer_cert(apk: str) -> bytes | None:
    """DER of the first signer's first certificate, from the v3 or v2 block."""
    with open(apk, "rb") as f:
        data = f.read()
    eocd = data.rfind(b"PK\x05\x06")
    if eocd < 0:
        return None
    cd_off = struct.unpack_from("<I", data, eocd + 16)[0]
    if data[cd_off - 16:cd_off] != b"APK Sig Block 42":
        return None
    size = struct.unpack_from("<Q", data, cd_off - 24)[0]
    block = data[cd_off - size - 8:cd_off - 24]
    pairs, i = {}, 8  # skip the leading size field
    while i < len(block):
        n = struct.unpack_from("<Q", block, i)[0]
        pid = struct.unpack_from("<I", block, i + 8)[0]
        pairs[pid] = block[i + 12:i + 8 + n]
        i += 8 + n
    scheme = pairs.get(V3) or pairs.get(V2)
    if scheme is None:
        return None
    signers, _ = _lp(scheme, 0)
    signer, _ = _lp(signers, 0)
    signed_data, _ = _lp(signer, 0)
    _digests, off = _lp(signed_data, 0)
    certs, _ = _lp(signed_data, off)
    cert, _ = _lp(certs, 0)
    return cert


def apex_apks(apex: str, tmp: str, root: str) -> list[str]:
    host = os.path.join(root, "out/host/linux-x86/bin")
    if apex.endswith(".capex"):
        out = os.path.join(tmp, os.path.basename(apex) + ".apex")
        subprocess.run([f"{host}/deapexer", "decompress", "--input", apex, "--output", out],
                       check=True, capture_output=True)
        apex = out
    dest = tempfile.mkdtemp(dir=tmp)
    subprocess.run([f"{host}/deapexer", "--debugfs_path", f"{host}/debugfs_static",
                    "--fsckerofs_path", f"{host}/fsck.erofs", "extract", apex, dest],
                   check=True, capture_output=True)
    return glob.glob(os.path.join(dest, "**", "*.apk"), recursive=True)


def main(tf: str, root: str) -> int:
    fatal = {}
    for g in FATAL_CERT_GLOBS:
        for p in glob.glob(os.path.join(root, g)):
            fatal[hashlib.sha256(pem_der(p)).hexdigest()] = os.path.relpath(p, root)
    bad, unreadable, n = [], [], 0
    with tempfile.TemporaryDirectory() as tmp:
        for part in ("SYSTEM", "SYSTEM_EXT", "PRODUCT"):
            base = os.path.join(tf, part)
            files = glob.glob(os.path.join(base, "**", "*.apk"), recursive=True)
            for apex in glob.glob(os.path.join(base, "**", "*.apex"), recursive=True) + \
                    glob.glob(os.path.join(base, "**", "*.capex"), recursive=True):
                if os.path.basename(apex) in PRESIGNED_APEXES:
                    continue
                files += [(f, os.path.relpath(apex, tf)) for f in apex_apks(apex, tmp, root)]
            for f in files:
                apk, where = (f if isinstance(f, tuple) else (f, None))
                n += 1
                name = os.path.relpath(apk, tf) if where is None else f"{where}!{os.path.basename(apk)}"
                cert = signer_cert(apk)
                if cert is None:
                    unreadable.append(name)
                    continue
                d = hashlib.sha256(cert).hexdigest()
                if d in fatal:
                    bad.append(f"{name}: {fatal[d]}")
    for u in unreadable:
        print(f"check-apk-certs: no v2/v3 signature: {u}")
    for b in bad:
        print(f"check-apk-certs: DEV KEY: {b}")
    print(f"check-apk-certs: {n} APKs, {len(bad)} on AOSP dev keys, {len(unreadable)} unreadable")
    return 1 if bad or unreadable else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2]))
