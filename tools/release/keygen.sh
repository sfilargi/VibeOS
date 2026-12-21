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
#   avb.pem   AVB key for vbmeta / vbmeta_system (algorithm from
#             devices/<dev>/device.json release.vbmeta.algorithm, default
#             SHA256_RSA4096; MLDSA65 uses AOSP's OpenSSL 3.6.1 per
#             external/avb/avbtool.py:56-70)
#   apex.pem  RSA-4096 APEX payload key
#
# Usage: keygen.sh [device]
set -euo pipefail
dev="${1:-}"
avb_alg="${AVB_ALGORITHM:-}"
if [ -z "$avb_alg" ]; then
  if [ -n "$dev" ]; then
    dev_json="${VIBEOS_DEVICES_DIR:-/src/vendor/vibeos/devices}/$dev/device.json"
    [ -f "$dev_json" ] || { echo "keygen: missing $dev_json" >&2; exit 1; }
    avb_alg=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1])).get("release",{}).get("vbmeta",{}).get("algorithm","SHA256_RSA4096"))' "$dev_json")
  else
    avb_alg=SHA256_RSA4096
  fi
fi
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
case "$avb_alg" in
  SHA256_RSA4096)
    openssl genrsa -out avb.pem 4096 2>/dev/null
    ;;
  MLDSA65)
    avb_openssl="${AVB_OPENSSL:-/src/prebuilts/build-tools/linux-x86/bin/openssl}"
    [ -x "$avb_openssl" ] || { echo "keygen: missing OpenSSL with ML-DSA-65 support at $avb_openssl" >&2; exit 1; }
    "$avb_openssl" genpkey -algorithm ML-DSA-65 -out avb.pem 2>/dev/null
    ;;
  *)
    echo "keygen: unsupported release.vbmeta.algorithm '$avb_alg'" >&2
    exit 1
    ;;
esac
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
