#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Publish a signed release to https://apk.lan.stavros.fi/vibeos/ (apps1 vibeos-releases).
# The upload key (OpenBao secret/vibeos/apps1-upload-key, on stdin) is forced
# on apps1 to `rrsync -wo -no-del` into files/: it can add files, nothing else.
#   1. updates + .properties sidecars, renamed into place only once complete
#      (--delay-updates)
#   2. every file re-downloaded over HTTPS and checked against SHA256SUMS
#   3. the channel metadata <device>-<channel> last, then checked too
#
#   publish.sh <device> <build> [channel]
set -euo pipefail
dev=$1 n=$2 channel=${3:-stable}
here=$(dirname "$(readlink -f "$0")")
URL=https://apk.lan.stavros.fi/vibeos
HOST=localadmin@apps1.lan

umask 077
k=$(mktemp -d /dev/shm/upload.XXXXXX)
trap 'rm -rf "$k"' EXIT
python3 -I -c '
import json, sys
d = json.load(sys.stdin)["data"]["data"]
open(sys.argv[1], "w").write(d["private_key"])' "$k/id"
ssh_cmd="ssh -i $k/id -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile=$here/apps1_known_hosts -o BatchMode=yes"

cd "/releases/$dev/$n"
[ -s SHA256SUMS ] || { echo "no signed release in $PWD (vos release sign)" >&2; exit 1; }
mapfile -t files < <(awk '{print $2}' SHA256SUMS)

echo "== upload ${#files[@]} files"
rsync -e "$ssh_cmd" --partial --delay-updates --chmod=F644 -t -v "${files[@]}" "$HOST:"

echo "== verify over HTTPS"
verify() {  # name sha256
  got=$(curl -fsS --proto '=https' --tlsv1.3 "$URL/$1" | sha256sum | cut -d' ' -f1)
  [ "$got" = "$2" ] || { echo "MISMATCH $1: $got != $2" >&2; exit 1; }
  echo "ok $1"
}
while read -r sum name; do verify "$name" "$sum"; done < SHA256SUMS

echo "== channel $dev-$channel -> $n"
ts=$(unzip -p target_files.zip SYSTEM/build.prop | sed -n 's/^ro.build.date.utc=//p')
printf '%s %s %s %s\n' "$n" "$ts" "$dev" "$channel" > "$k/$dev-$channel"
chmod 644 "$k/$dev-$channel"
rsync -e "$ssh_cmd" --chmod=F644 -t "$k/$dev-$channel" "$HOST:"
verify "$dev-$channel" "$(sha256sum < "$k/$dev-$channel" | cut -d' ' -f1)"
echo "published $dev $n on $channel: $URL/$dev-$channel"
