#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Generate Passwords' (Bitwarden) APK signing key inside the build container and
# print it as an OpenBao KV v2 create-only write ({"options":{"cas":0},"data":{...}}).
# `vos bitwarden key-init` pipes it straight into secret/vibeos/bitwarden-key.
# The key exists only in this container's /dev/shm; nothing touches disk.
#
#   bitwarden.pk8        RSA-4096 private key (PKCS#8 DER, base64)
#   bitwarden.x509.pem   its self-signed certificate
#   cert_sha256          sha256 of the certificate's DER (what apksigner prints)
set -euo pipefail
umask 077
k=$(mktemp -d /dev/shm/bitwarden-key.XXXXXX)
trap 'rm -rf "$k"' EXIT
cd "$k"
openssl genrsa -out bitwarden.pem 4096 2>/dev/null
openssl req -new -x509 -sha256 -key bitwarden.pem -out bitwarden.x509.pem -days 10950 \
  -subj "/C=US/O=VibeOS/OU=VibeOS Passwords/CN=VibeOS Passwords"
openssl pkcs8 -topk8 -inform PEM -outform DER -nocrypt -in bitwarden.pem -out bitwarden.pk8
rm bitwarden.pem
python3 -I - <<'PY'
import base64, datetime, hashlib, json
pem = open("bitwarden.x509.pem").read()
body = pem.split("-----BEGIN CERTIFICATE-----")[1].split("-----END CERTIFICATE-----")[0]
der = base64.b64decode("".join(body.split()))
data = {"bitwarden.pk8": base64.b64encode(open("bitwarden.pk8", "rb").read()).decode(),
        "bitwarden.x509.pem": pem,
        "cert_sha256": hashlib.sha256(der).hexdigest(),
        "created": datetime.datetime.now(datetime.timezone.utc).isoformat()}
print(json.dumps({"options": {"cas": 0}, "data": data}))
PY
