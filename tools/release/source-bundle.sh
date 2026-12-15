#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Corresponding-source bundle for a release (owner decision 2026-12-15): the
# copyleft trees listed in gpl-sources.txt exactly as built, every VibeOS patch
# to an upstream project, the pinned repo manifest, and a README that says
# where the rest comes from (AOSP at the manifest's revisions; the unmodified
# stock OnePlus kernel). Written to <device>-source-<build>.tar.gz in the
# release dir, so sign.sh lists it in SHA256SUMS and publish.sh uploads it.
#
#   source-bundle.sh <device> <build> <release dir>
set -euo pipefail
dev=$1 n=$2 dir=$3
here=$(dirname "$(readlink -f "$0")")
name=$dev-source-$n
w=$(mktemp -d "$dir/.tmp/src.XXXXXX")
mkdir -p "$w/$name/trees"
cd /src
repo manifest -r -o "$w/$name/manifest.xml" >/dev/null
cp -r vendor/vibeos/patches "$w/$name/patches"
{
  echo "VibeOS $dev release $n: corresponding source"
  echo
  echo "trees/ holds the copyleft components VibeOS builds from source, exactly as"
  echo "built for this release (VibeOS patches applied, submodules included):"
  echo
  grep -v '^#' "$here/gpl-sources.txt" | sed '/^$/d; s/^/  /'
  echo
  echo "patches/ holds every VibeOS change to an upstream project, applied on top"
  echo "of the revisions pinned in manifest.xml (AOSP and the other upstream"
  echo "projects listed there)."
  echo
  echo "The kernel and the vendor, odm and firmware images are OnePlus's"
  echo "unmodified stock binaries from CPH2771_17.0.1.200EX01. OnePlus publishes"
  echo "its kernel source at https://github.com/OnePlusOSS."
} > "$w/$name/README.txt"
if [ -f "$dir/images/boot.img" ]; then
  echo "Stock boot.img in this release: sha256 $(sha256sum < "$dir/images/boot.img" | cut -d' ' -f1)" >> "$w/$name/README.txt"
fi
grep -v '^#' "$here/gpl-sources.txt" | sed '/^$/d' | while read -r path _; do
  [ -d "/src/$path" ] || { echo "source-bundle: missing $path" >&2; exit 1; }
  mkdir -p "$w/$name/trees/$(dirname "$path")"
  tar -C "/src/$(dirname "$path")" --exclude=.git --exclude='.git/*' -cf - "$(basename "$path")" \
    | tar -C "$w/$name/trees/$(dirname "$path")" -xf -
done
tar -C "$w" --sort=name --owner=0 --group=0 --numeric-owner -czf "$dir/$name.tar.gz" "$name"
rm -rf "$w"
echo "source bundle: $name.tar.gz ($(du -h "$dir/$name.tar.gz" | cut -f1))"
