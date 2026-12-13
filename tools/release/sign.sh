#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Turn an unsigned vibeos_<device> target-files into a signed release:
#   sign_target_files_apks (VibeOS keys, otacerts, vbmeta keys)
#   -> vblobs assemble (stock images byte-identical, our vbmeta/vbmeta_system)
#   -> ota_from_target_files: full update + incrementals from the last two releases
#   -> <zip>.properties sidecars for the Updater, SHA256SUMS
# Runs in the build container; the key set comes from OpenBao on stdin
# (load-keys.sh) and lives only in /dev/shm.
#
#   sign.sh <device> <build>     (release dir: /releases/<device>/<build>/)
set -euo pipefail
dev=$1 n=$2
here=$(dirname "$(readlink -f "$0")")
# shellcheck source=load-keys.sh
. "$here/load-keys.sh"

H=/src/out/host/linux-x86
export PATH=$H/bin:$PATH
rel=/releases/$dev
dir=$rel/$n
cd "$dir"
[ -f unsigned-target_files.zip ] || { echo "no $dir/unsigned-target_files.zip" >&2; exit 1; }
rm -rf tf images signed-target_files.zip target_files.zip ./*-ota_update-*.zip* ./*-incremental-*.zip* SHA256SUMS

echo "== sign_target_files_apks"
sec=/src/build/make/target/product/security
args=(-o -d "$KEYS")
for k in networkstack sdk_sandbox bluetooth nfc; do args+=(-k "$sec/$k=$KEYS/$k"); done
# Every APEX built from source: container cert = releasekey, payload = apex.pem.
mapfile -t apexes < <(unzip -p unsigned-target_files.zip META/apexkeys.txt \
  | python3 -I -c '
import re, sys
for l in sys.stdin:
    f = dict(re.findall(r"(\w+)=\"([^\"]*)\"", l))
    if f.get("name") and f.get("private_key") != "PRESIGNED":
        print(f["name"])')
if [ ${#apexes[@]} -gt 0 ]; then
  list=$(IFS=,; echo "${apexes[*]}")
  args+=(--extra_apks "$list=$KEYS/releasekey" --extra_apex_payload_key "$list=$KEYS/apex.pem")
fi
args+=(--avb_vbmeta_key "$KEYS/avb.pem" --avb_vbmeta_algorithm SHA256_RSA4096
       --avb_vbmeta_system_key "$KEYS/avb.pem" --avb_vbmeta_system_algorithm SHA256_RSA4096)
sign_target_files_apks "${args[@]}" unsigned-target_files.zip signed-target_files.zip

echo "== assemble (stock images + our vbmeta)"
mkdir tf && (cd tf && unzip -q ../signed-target_files.zip)
python3 -I -c 'import sys; sys.path.insert(0, "/src/vendor/vibeos/tools"); from vblobs.__main__ import main; sys.exit(main(sys.argv[1:]))' \
  assemble "$dev" "$dir/tf" "$KEYS/avb.pem"
(cd tf && zip -q -0 -r -X ../target_files.zip .)
# The final images, for fastboot installs (devices/<device>/flash-vibeos.sh).
rm -rf images && mv tf/IMAGES images
rm -rf tf signed-target_files.zip

echo "== ota_from_target_files"
ota=(ota_from_target_files -p "$H" -k "$KEYS/releasekey" --skip_compatibility_check)
"${ota[@]}" target_files.zip "$dev-ota_update-$n.zip"
for old in $(ls "$rel" | grep -E '^[0-9]{10}$' | sort -n | awk -v n="$n" '$1 < n' | tail -2); do
  if [ -f "$rel/$old/target_files.zip" ]; then
    echo "-- incremental $old -> $n"
    "${ota[@]}" -i "$rel/$old/target_files.zip" target_files.zip "$dev-incremental-$old-$n.zip"
  fi
done

echo "== payload properties"
for z in ./*.zip; do
  case "$z" in *target_files.zip) continue ;; esac
  python3 -I - "$z" <<'PY'
import sys, zipfile
z = sys.argv[1]
with zipfile.ZipFile(z) as f:
    info = f.getinfo("payload.bin")
    assert info.compress_type == zipfile.ZIP_STORED, "payload.bin must be stored"
    with open(z, "rb") as raw:
        raw.seek(info.header_offset)
        hdr = raw.read(30)
    name_len = int.from_bytes(hdr[26:28], "little")
    extra_len = int.from_bytes(hdr[28:30], "little")
    offset = info.header_offset + 30 + name_len + extra_len
    props = f.read("payload_properties.txt").decode()
with open(z + ".properties", "w") as out:
    out.write(f"PAYLOAD_OFFSET={offset}\nPAYLOAD_SIZE={info.file_size}\n{props}")
print(f"{z}: payload at {offset}, {info.file_size} bytes")
PY
done
sha256sum ./*-ota_update-*.zip* ./*-incremental-*.zip* 2>/dev/null | sed 's#  \./#  #' > SHA256SUMS
cat SHA256SUMS
