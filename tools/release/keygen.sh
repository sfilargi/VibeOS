#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Generate a VibeOS release key set inside the build container and print it as
# an OpenBao KV v2 create-only write ({"options":{"cas":0},"data":{...}}).
# Keys exist only in this container's /dev/shm; `vos keys init` pipes the JSON
# straight into OpenBao. Nothing touches disk.
#
#   APK/APEX-container keys (RSA-4096, x509 + pk8): releasekey platform shared
#     media networkstack sdk_sandbox bluetooth nfc
#   avb.pem   RSA-4096 AVB key for vbmeta / vbmeta_system
#   apex.pem  RSA-4096 APEX payload key
set -euo pipefail
umask 077
k=$(mktemp -d /dev/shm/keys.XXXXXX)
trap 'rm -rf "$k"' EXIT
cd "$k"
for n in releasekey platform shared media networkstack sdk_sandbox bluetooth nfc; do
  openssl genrsa -out "$n.pem" 4096 2>/dev/null
  openssl req -new -x509 -sha256 -key "$n.pem" -out "$n.x509.pem" -days 10950 \
    -subj "/C=US/O=VibeOS/OU=VibeOS release keys/CN=VibeOS $n"
  openssl pkcs8 -topk8 -inform PEM -outform DER -nocrypt -in "$n.pem" -out "$n.pk8"
  rm "$n.pem"
done
openssl genrsa -out avb.pem 4096 2>/dev/null
openssl genrsa -out apex.pem 4096 2>/dev/null
python3 -I - <<'PY'
import base64, json, os
data = {}
for f in sorted(os.listdir(".")):
    raw = open(f, "rb").read()
    data[f] = base64.b64encode(raw).decode() if f.endswith(".pk8") else raw.decode()
data["created"] = __import__("datetime").datetime.now(__import__("datetime").timezone.utc).isoformat()
print(json.dumps({"options": {"cas": 0}, "data": data}))
PY
