#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Corresponding-source bundle for a release (owner decisions 2026-12-15):
#   - manifest.xml with fetchable upstream revisions (before VibeOS patches)
#     and all VibeOS-added projects (OpenEUICC, StavFido2, zxing-android-embedded);
#   - patches/ holding every VibeOS change to upstream projects;
#   - trees/ holding every shipped GPL/LGPL/CC-BY-SA source tree derived from the
#     built partition NOTICE.xml.gz files, shipped APEX/CAPEX NOTICE.html.gz
#     files, and Soong meta_lic static-library dependencies (plus
#     gpl-sources.txt), failing if any shipped copyleft component's source
#     is missing;
#   - prebuilts/ holding exact upstream source for copyleft prebuilt APKs
#     (F-Droid GPL-3.0-or-later);
#   - browser/ holding VibeOSBrowser's patch set, build config, upstream
#     Chromium version/commit, and shipped LGPL/MPL third_party sources;
#   - README.txt documenting every component and upstream location.
#
# Written to <device>-source-<build>.tar.gz in the release dir (or optional
# 4th argument <out_tarball>), so sign.sh lists it in SHA256SUMS and
# publish.sh uploads it.
#
#   source-bundle.sh <device> <build> <release dir> [out_tarball]
set -euo pipefail
dev=$1 n=$2 dir=$3
here=$(dirname "$(readlink -f "$0")")
name=$dev-source-$n
out=${4:-"$dir/$name.tar.gz"}

# Guard against build-vs-sign tree skew when release build snapshotted HEAD.
if [ -f "$dir/source-rev.txt" ] && [ "${ALLOW_SOURCE_SKEW:-0}" != "1" ]; then
  built_rev=$(cat "$dir/source-rev.txt")
  cur_rev=$(git -C /src/vendor/vibeos rev-parse HEAD)
  if [ "$built_rev" != "$cur_rev" ]; then
    echo "source-bundle: vendor/vibeos HEAD ($cur_rev) differs from release build snapshot ($built_rev); set ALLOW_SOURCE_SKEW=1 to override" >&2
    exit 1
  fi
fi

tmpbase="$dir/.tmp"
mkdir -p "$tmpbase"
w=$(mktemp -d "$tmpbase/src.XXXXXX")
trap 'rm -rf "$w"; rmdir "$tmpbase" 2>/dev/null || true' EXIT
mkdir -p "$w/$name/trees"

cd /src

# 1. Generate pinned manifest.xml with fetchable upstream base revisions and
#    all VibeOS-added projects (OpenEUICC, zxing-android-embedded).
repo manifest -r -o "$w/raw-manifest.xml" >/dev/null
python3 -I "$here/source_bundle.py" fix-manifest \
  "$w/raw-manifest.xml" \
  /src/vendor/vibeos/vibeos.xml \
  /src \
  /src/vendor/vibeos/patches \
  "$w/$name/manifest.xml"

cp -r vendor/vibeos/patches "$w/$name/patches"

# 2. Derive every shipped GPL/LGPL source tree from the built partition
#    NOTICE.xml.gz files, APEX/CAPEX NOTICE.html.gz files, and meta_lic graph.
tf="-"
if [ -f "$dir/target_files.zip" ]; then
  tf="$dir/target_files.zip"
elif [ -f "$dir/unsigned-target_files.zip" ]; then
  tf="$dir/unsigned-target_files.zip"
fi
out_prod="/src/out/target/product/$dev"
python3 -I "$here/source_bundle.py" derive-trees \
  "$tf" "$out_prod" /src "$here/gpl-sources.txt" > "$w/derived-trees.tsv"

# 3. Verify copyleft prebuilts (F-Droid), VibeOSBrowser, and VibeOSBitwarden source archives.
apks_cache="${VIBEOS_APKS_CACHE:-$HOME/apks}"
browser_cache="${VIBEOS_BROWSER_CACHE:-$HOME/browser}"
bitwarden_cache="${VIBEOS_BITWARDEN_CACHE:-$HOME/bitwarden}"
python3 -I "$here/source_bundle.py" check-prebuilts \
  "$tf" \
  /src/vendor/vibeos/prebuilts/apks.txt \
  "$here/prebuilt-sources.txt" \
  /src/vendor/vibeos/prebuilts/browser.txt \
  "$apks_cache" \
  "$browser_cache" \
  /src/vendor/vibeos/prebuilts/bitwarden.txt \
  "$bitwarden_cache" > "$w/prebuilts.tsv"

# 4. Copy all derived source trees (excluding .git).
while IFS=$'\t' read -r path _; do
  [ -d "/src/$path" ] || { echo "source-bundle: missing $path" >&2; exit 1; }
  mkdir -p "$w/$name/trees/$(dirname "$path")"
  tar -C "/src/$(dirname "$path")" --exclude=.git --exclude='.git/*' -cf - "$(basename "$path")" \
    | tar -C "$w/$name/trees/$(dirname "$path")" -xf -
done < "$w/derived-trees.tsv"

# 5. Bundle copyleft prebuilts (F-Droid exact upstream tarball) and VibeOSBrowser
#    (patch set, build config, upstream commit metadata, and LGPL/MPL sources).
while IFS=$'\t' read -r kind mod src_path sha desc; do
  if [ "$kind" = "apk" ]; then
    mkdir -p "$w/$name/prebuilts/$mod"
    cp "$src_path" "$w/$name/prebuilts/$mod/$(basename "$src_path")"
  elif [ "$kind" = "browser" ]; then
    mkdir -p "$w/$name/browser"
    tar -C "$w/$name/browser" -xzf "$src_path"
  elif [ "$kind" = "bitwarden" ]; then
    mkdir -p "$w/$name/bitwarden"
    tar -C "$w/$name/bitwarden" -xzf "$src_path"
  fi
done < "$w/prebuilts.tsv"

# 6. Write README.txt summarizing every bundled source and upstream pointer.
{
  echo "VibeOS $dev release $n: corresponding source"
  echo
  echo "trees/ holds every shipped GPL/LGPL/CC-BY-SA source tree built from this tree"
  echo "(derived automatically from the release's partition NOTICE.xml.gz files,"
  echo "shipped APEX/CAPEX assets/NOTICE.html.gz files, Soong meta_lic static"
  echo "library dependencies, and tools/release/gpl-sources.txt, including"
  echo "OpenJDK GPL-2.0-with-classpath-exception trees in com.android.art,"
  echo "exactly as built with VibeOS patches and submodules included):"
  echo
  while IFS=$'\t' read -r path note; do
    echo "  $path  -- $note"
  done < "$w/derived-trees.tsv"
  echo
  if [ -s "$w/prebuilts.tsv" ]; then
    echo "Copyleft prebuilt apps and VibeOSBrowser corresponding source:"
    echo
    while IFS=$'\t' read -r kind mod src_path sha desc; do
      if [ "$kind" = "apk" ]; then
        echo "  prebuilts/$mod/$(basename "$src_path")"
        echo "    $desc"
        echo "    sha256: $sha"
      elif [ "$kind" = "browser" ]; then
        echo "  browser/"
        echo "    $desc"
        if [ -f "$w/$name/browser/METADATA.txt" ]; then
          sed 's/^/    /' "$w/$name/browser/METADATA.txt"
        fi
      elif [ "$kind" = "bitwarden" ]; then
        echo "  bitwarden/"
        echo "    $desc"
        if [ -f "$w/$name/bitwarden/METADATA.txt" ]; then
          sed 's/^/    /' "$w/$name/bitwarden/METADATA.txt"
        fi
      fi
    done < "$w/prebuilts.tsv"
    echo
  fi
  echo "patches/ holds every VibeOS change to an upstream project, applied on top"
  echo "of the fetchable upstream revisions pinned in manifest.xml (AOSP,"
  echo "OpenEUICC, StavFido2, and zxing-android-embedded)."
  echo
  dev_json="$src/vendor/vibeos/devices/$dev/device.json"
  if [ -f "$dev_json" ]; then
    readarray -t _meta < <(python3 -c '
import json, sys
d = json.load(open(sys.argv[1]))
oem = d.get("vendor_name") or d.get("oem", "").capitalize() or "the OEM"
build = (d.get("stock") or {}).get("build", "")
url = (d.get("stock") or {}).get("kernel_source_url", "")
print(oem)
print(build)
print(url)
' "$dev_json")
    _oem="${_meta[0]}"
    _stock_build="${_meta[1]}"
    _kernel_url="${_meta[2]}"
    if [ -n "$_stock_build" ]; then
      echo "The kernel and the vendor, odm and firmware images are ${_oem}'s"
      echo -n "unmodified stock binaries from ${_stock_build}."
    else
      echo -n "The kernel and the vendor, odm and firmware images are ${_oem}'s unmodified stock binaries."
    fi
    if [ -n "$_kernel_url" ]; then
      echo " ${_oem} publishes"
      echo "its kernel source at ${_kernel_url}."
    else
      echo
    fi
  fi
} > "$w/$name/README.txt"
if [ -f "$dir/images/boot.img" ]; then
  echo "Stock boot.img in this release: sha256 $(sha256sum < "$dir/images/boot.img" | cut -d' ' -f1)" >> "$w/$name/README.txt"
fi

tar -C "$w" --sort=name --owner=0 --group=0 --numeric-owner -czf "$out" "$name"
echo "source bundle: $(basename "$out") ($(du -h "$out" | cut -f1))"
