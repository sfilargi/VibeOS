# SPDX-License-Identifier: Apache-2.0
import base64
import os
import subprocess
import tempfile
import unittest

from apks.__main__ import (
    ED25519_SPKI_PREFIX,
    FDROID_REPOS,
    _cache_path,
    _download_url,
    bundle_modules,
    group_entries,
    module,
    parse,
    verify_signify_ed25519,
)

H = "a" * 64
S = "b" * 64


class Apks(unittest.TestCase):
    def test_parse(self):
        e = parse(f"# c\nFennec org.mozilla.fennec_fdroid 1610020 f.apk {H} {H} arm64\n")[0]
        self.assertEqual((e["module"], e["versionCode"], e["abi"], e["source"]),
                         ("Fennec", 1610020, "arm64", "fdroid"))
        g = parse(f"GmsCore com.google.android.gms 264032035 base.apk {H} {S} arm64 grapheneos\n")[0]
        self.assertEqual((g["module"], g["versionCode"], g["abi"], g["source"]),
                         ("GmsCore", 264032035, "arm64", "grapheneos"))
        m = parse(f"StavMail com.stavmail.mail 11 com.stavmail.mail-1.apk {H} {S} any stavstore\n")[0]
        self.assertEqual((m["module"], m["abi"], m["source"]), ("StavMail", None, "stavstore"))
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} mips\n")
        with self.assertRaises(SystemExit):
            parse(f"X p 1 f.apk {H} {H} arm64 bogus\n")
        with self.assertRaises(SystemExit):
            parse("X p 1 f.apk short short\n")

    def test_stavstore_is_an_fdroid_repo_with_its_own_key(self):
        e = parse(f"StavMail com.stavmail.mail 11 com.stavmail.mail-1.apk {H} {S} any stavstore\n")[0]
        self.assertEqual(_download_url(e),
                         "https://apk.lan.stavros.fi/fdroid/repo/com.stavmail.mail-1.apk")
        self.assertTrue(_cache_path(e).endswith(os.path.join("stavstore", "com.stavmail.mail-1.apk")))
        repo, key = FDROID_REPOS["stavstore"]
        self.assertEqual(key, "2f9c44a8723ffc0af49fadc2cd111746bdb9571a0fde05db0720d92af47225b4")
        self.assertNotEqual(key, FDROID_REPOS["fdroid"][1])
        f = parse(f"FDroid org.fdroid.fdroid 1 org.fdroid.fdroid_1.apk {H} {S}\n")[0]
        self.assertEqual(_download_url(f), "https://f-droid.org/repo/org.fdroid.fdroid_1.apk")

    def test_module_is_a_preinstall_file_not_an_apk(self):
        bp = module(parse(f"FDroid org.fdroid.fdroid 1 o.apk {H} {H}\n")[0])
        self.assertIn('name: "preinstall_FDroid"', bp)
        self.assertIn('filename: "FDroid.preinstall"', bp)
        self.assertIn('sub_dir: "preinstall"', bp)
        self.assertNotIn(".apk\",\n    sub_dir", bp.replace('src: "o.apk"', ""))

    def test_split_bundle_modules(self):
        entries = parse(
            f"PlayStore com.android.vending 85354840 base.apk {H} {S} arm64 grapheneos\n"
            f"PlayStore com.android.vending 85354840 split_config.en.apk {H} {S} arm64 grapheneos\n"
            f"PlayStore com.android.vending 85354840 split_config.arm64_v8a.apk {H} {S} arm64 grapheneos\n"
        )
        groups = group_entries(entries)
        self.assertEqual(len(groups), 1)
        bp = bundle_modules(groups[0][1])
        self.assertIn('name: "preinstall_PlayStore"', bp)
        self.assertIn('sub_dir: "preinstall/PlayStore"', bp)
        self.assertIn('filename: "base.preinstall"', bp)
        self.assertIn('"preinstall_PlayStore__split_config.en"', bp)
        self.assertIn('"preinstall_PlayStore__split_config.arm64_v8a"', bp)
        self.assertIn('filename: "split_config.en.preinstall"', bp)
        self.assertNotIn('filename: "base.apk"', bp)

    def test_verify_signify_ed25519(self):
        # Generate an ephemeral Ed25519 key with openssl, sign a payload in Signify format,
        # and verify both valid signature acceptance and tampered-payload rejection.
        with tempfile.TemporaryDirectory() as tmp:
            priv_p = os.path.join(tmp, "priv.pem")
            pub_p = os.path.join(tmp, "pub.der")
            msg_p = os.path.join(tmp, "msg")
            sig_p = os.path.join(tmp, "sig")
            subprocess.run(["openssl", "genpkey", "-algorithm", "ED25519", "-out", priv_p],
                           check=True, capture_output=True)
            subprocess.run(["openssl", "pkey", "-in", priv_p, "-pubout", "-outform", "DER",
                            "-out", pub_p], check=True, capture_output=True)
            with open(pub_p, "rb") as f:
                der = f.read()
            self.assertTrue(der.startswith(ED25519_SPKI_PREFIX))
            raw_pub = der[len(ED25519_SPKI_PREFIX):]
            self.assertEqual(len(raw_pub), 32)
            payload = b'{"packages":{}}'
            with open(msg_p, "wb") as f:
                f.write(payload)
            subprocess.run(["openssl", "pkeyutl", "-sign", "-inkey", priv_p, "-rawin",
                            "-in", msg_p, "-out", sig_p], check=True, capture_output=True)
            with open(sig_p, "rb") as f:
                raw_sig = f.read()
            self.assertEqual(len(raw_sig), 64)
            key_id = b"\x01\x02\x03\x04\x05\x06\x07\x08"
            pub_b64 = base64.b64encode(b"Ed" + key_id + raw_pub).decode()
            sig_b64 = base64.b64encode(b"Ed" + key_id + raw_sig).decode()
            blob = payload + b"\n" + sig_b64.encode() + b"\n"
            self.assertEqual(verify_signify_ed25519(blob, pub_b64), payload)
            with self.assertRaises(ValueError):
                verify_signify_ed25519(b'{"packages":{"x":1}}\n' + sig_b64.encode() + b"\n", pub_b64)


if __name__ == "__main__":
    unittest.main()
