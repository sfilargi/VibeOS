#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Turn an unsigned vibeos_<device> target-files into a signed release:
#   sign_target_files_apks (VibeOS keys, otacerts, vbmeta keys)
#   -> vblobs assemble (stock images byte-identical, our vbmeta/vbmeta_system)
#   -> ota_from_target_files: full update + incrementals from the last two releases
#   -> <zip>.properties sidecars for the Updater
#   -> <device>-source-<build>.tar.gz (source-bundle.sh), SHA256SUMS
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
# The JDK the build itself uses (signapk, apksigner).
export PATH=$H/bin:/src/prebuilts/jdk/jdk21/linux-x86/bin:$PATH
rel=/releases/$dev
dir=$rel/$n
cd "$dir"
# The tools write several GB of temporaries (a whole target-files per OTA);
# keep them on the release disk, not the container's root filesystem.
export TMPDIR=$dir/.tmp
rm -rf "$TMPDIR" && mkdir -p "$TMPDIR"
trap 'rm -rf "$TMPDIR" "$KEYS"' EXIT   # also the keys (replaces load-keys.sh's trap)
[ -f unsigned-target_files.zip ] || { echo "no $dir/unsigned-target_files.zip" >&2; exit 1; }
rm -rf tf images signing-input.zip signed-target_files.zip target_files.zip ./*-ota_update-*.zip* ./*-incremental-*.zip* ./*-source-*.tar.gz SHA256SUMS

echo "== sign_target_files_apks"
sec=build/make/target/product/security
args=(-o -d "$KEYS")
# Key names as apkcerts.txt spells them: relative to the tree root (the signer
# runs there). An absolute path matches nothing: the apps keep the test key
# while mac_permissions.xml (rewritten from the cert files) gets ours, and
# zygote cannot label them (Bluetooth, NFC crash-loop).
for k in networkstack sdk_sandbox bluetooth nfc; do args+=(-k "$sec/$k=$KEYS/$k"); done
# The Bluetooth module ships its own copy of the bluetooth dev cert.
args+=(-k "packages/modules/Bluetooth/android/app/certs/com.android.bluetooth=$KEYS/bluetooth")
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
avb_alg=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1])).get("release",{}).get("vbmeta",{}).get("algorithm","SHA256_RSA4096"))' \
  "/src/vendor/vibeos/devices/$dev/device.json")
args+=(--avb_vbmeta_key "$KEYS/avb.pem" --avb_vbmeta_algorithm "$avb_alg"
       --avb_vbmeta_system_key "$KEYS/avb.pem" --avb_vbmeta_system_algorithm "$avb_alg")
# The signer drops IMAGES/ and rebuilds each image from its source dir; the
# stock dynamic images are prebuilt and have none. It carries RADIO/ through
# untouched, so they travel there; assemble puts the dump's copies back in
# IMAGES/ (and checks them) and the RADIO/ copies are removed.
mapfile -t stockdyn < <(python3 -I -c 'import json,sys; print("\n".join(json.load(open(sys.argv[1]))["release"]["stock_dynamic"]))' \
  "/src/vendor/vibeos/devices/$dev/device.json")
python3 -I - unsigned-target_files.zip signing-input.zip "${stockdyn[@]}" <<'PY'
import shutil, sys, zipfile
src, dst, names = sys.argv[1], sys.argv[2], {f"IMAGES/{n}.img" for n in sys.argv[3:]}
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w", allowZip64=True) as zo:
    for info in zi.infolist():
        out = zipfile.ZipInfo("RADIO/" + info.filename[7:] if info.filename in names else info.filename,
                              info.date_time)
        out.compress_type, out.external_attr = info.compress_type, info.external_attr
        with zi.open(info) as r, zo.open(out, "w", force_zip64=True) as w:
            shutil.copyfileobj(r, w, 1 << 20)
PY
# From the tree root: some apkcerts entries (AdServices) name their source-tree
# certificate by a path relative to it.
(cd /src && sign_target_files_apks "${args[@]}" "$dir/signing-input.zip" "$dir/signed-target_files.zip")
rm -f signing-input.zip

echo "== assemble (stock images + our vbmeta)"
mkdir tf && (cd tf && unzip -q ../signed-target_files.zip)
python3 -I -c 'import sys; sys.path.insert(0, "/src/vendor/vibeos/tools"); from vblobs.__main__ import main; sys.exit(main(sys.argv[1:]))' \
  assemble "$dev" "$dir/tf" "$KEYS/avb.pem"
for p in "${stockdyn[@]}"; do rm -f "tf/RADIO/$p.img"; done
echo "== no app left on an AOSP dev key"
python3 -I "$here/check_apk_certs.py" "$dir/tf" /src
echo "== every privileged permission a priv-app requests is allowlisted"
"$here/check_privapp_permissions.sh" "$dir/tf"
if [ -f "/src/vendor/vibeos/devices/$dev/ports.txt" ]; then
  echo "== ported stock files unchanged, platform apps on our platform key"
  # Against the ports.txt this build was made from (vos release build snapshots
  # it), not the current one, which may already list files for the next release.
  listing=; [ -f "$dir/ports.txt" ] && listing="$dir/ports.txt"
  python3 -I -c 'import sys; sys.path.insert(0, "/src/vendor/vibeos/tools"); from vblobs.__main__ import main; sys.exit(main(sys.argv[1:]))' \
    ports-check "$dev" "$dir/tf" if-present $listing
fi
echo "== Google apps unchanged (byte-identical, Google-signed)"
listing=; [ -f "$dir/gapps.txt" ] && listing="$dir/gapps.txt"
python3 -I -c 'import sys; sys.path.insert(0, "/src/vendor/vibeos/tools"); from vblobs.__main__ import main; sys.exit(main(sys.argv[1:]))' \
  gapps-check "$dev" "$dir/tf" if-present $listing
echo "== VINTF compatibility check (HAL + kernel + sepolicy)"
check_target_files_vintf -p "$H" "$dir/tf"
(cd tf && zip -q -0 -r -X ../target_files.zip .)
# The final images, for fastboot installs (devices/<device>/flash-vibeos.sh).
rm -rf images && mv tf/IMAGES images
rm -rf tf signed-target_files.zip

echo "== ota_from_target_files"
ota=(ota_from_target_files -p "$H" -k "$KEYS/releasekey")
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
echo "== corresponding source"
bash "$here/source-bundle.sh" "$dev" "$n" "$dir"
sha256sum ./*-ota_update-*.zip* ./*-incremental-*.zip* ./*-source-*.tar.gz 2>/dev/null | sed 's#  \./#  #' > SHA256SUMS
cat SHA256SUMS
