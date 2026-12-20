#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Publish the offline map packs built by `vos maps build` (/releases/maps) to
# https://apk.lan.stavros.fi/vibeos/maps/ with the same apps1 upload key as publish.sh
# (rrsync -wo -no-del into files/: it can add files, nothing else).
#   1. every file but index.json, renamed into place only once complete
#   2. each re-downloaded over HTTPS and checked against SHA256SUMS
#   3. index.json (RamsMaps reads it to find packs), then SHA256SUMS, each checked
set -euo pipefail
here=$(dirname "$(readlink -f "$0")")
URL=https://apk.lan.stavros.fi/vibeos/maps
HOST=localadmin@apps1.lan

umask 077
k=$(mktemp -d /dev/shm/upload.XXXXXX)
trap 'rm -rf "$k"' EXIT
python3 -I -c '
import json, sys
d = json.load(sys.stdin)["data"]["data"]
open(sys.argv[1], "w").write(d["private_key"])' "$k/id"
ssh_cmd="ssh -i $k/id -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile=$here/apps1_known_hosts -o BatchMode=yes"

cd /releases/maps
[ -s SHA256SUMS ] || { echo "no packs in $PWD (vos maps build)" >&2; exit 1; }
sha256sum -c --quiet SHA256SUMS
mapfile -t files < <(awk '$2 != "index.json" {print $2}' SHA256SUMS)

echo "== upload ${#files[@]} files"
rsync -e "$ssh_cmd" --partial --delay-updates --chmod=D755,F644 -t -v "${files[@]}" "$HOST:maps/"

verify() {  # name sha256
  got=$(curl -fsS --proto '=https' --tlsv1.3 "$URL/$1" | sha256sum | cut -d' ' -f1)
  [ "$got" = "$2" ] || { echo "MISMATCH $1: $got != $2" >&2; exit 1; }
  echo "ok $1"
}
echo "== verify over HTTPS"
while read -r sum name; do [ "$name" = index.json ] || verify "$name" "$sum"; done < SHA256SUMS

echo "== index.json"
rsync -e "$ssh_cmd" --chmod=F644 -t index.json "$HOST:maps/"
verify index.json "$(awk '$2 == "index.json" {print $1}' SHA256SUMS)"
rsync -e "$ssh_cmd" --chmod=F644 -t SHA256SUMS "$HOST:maps/"
verify SHA256SUMS "$(sha256sum < SHA256SUMS | cut -d' ' -f1)"
echo "published map packs: $URL/index.json"
