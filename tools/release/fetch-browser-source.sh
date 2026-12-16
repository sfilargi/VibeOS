#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Fetch VibeOSBrowser's corresponding source package from the browser build
# host (default: dev1) into ~/.cache/vibeos/home/browser/source-<ver>-<sha12>.tar.gz.
# Includes:
#   - METADATA.txt (exact upstream Chromium version, commit SHA, URL, APK sha256)
#   - config/ (args/android-release.gn, chromium_version.txt, src-overlay, branding, scripts)
#   - patches/ (browser repo patches/ + full git format-patch series on top of upstream Chromium)
#   - third_party/ (shipped LGPL/MPL sources as built: ffmpeg, hunspell, rust symphonia crates)
#
#   fetch-browser-source.sh <browser.txt> <out_cache_dir>
set -euo pipefail
lock=$1
cache_dir=$2
host="${VIBEOS_BROWSER_HOST:-dev1}"
repo_dir="${VIBEOS_BROWSER_REPO_DIR:-/home/localadmin/scratch/idium}"
chromium_dir="${VIBEOS_BROWSER_CHROMIUM_DIR:-/scratch/idium/chromium/src}"

line=$(grep -v '^[[:space:]]*#' "$lock" | grep -v '^[[:space:]]*$' || true)
[ -n "$line" ] || { echo "fetch-browser-source: no build pinned in $lock" >&2; exit 1; }
read -r ver code dev1_path apk_sha _ <<<"$line"
mkdir -p "$cache_dir"
out="$cache_dir/source-${ver}-${apk_sha:0:12}.tar.gz"
if [ -f "$out" ] && [ "${VIBEOS_BROWSER_SOURCE_REFRESH:-0}" != "1" ]; then
  echo "vos: Browser $ver corresponding source already cached ($out)"
  exit 0
fi

tmp="$out.part.$$"
trap 'rm -f "$tmp"' EXIT

echo "vos: fetching Browser $ver corresponding source from $host..."
ssh -o BatchMode=yes "$host" bash -s "$ver" "$code" "$apk_sha" "$repo_dir" "$chromium_dir" <<'REMOTE' > "$tmp"
set -euo pipefail
ver=$1 code=$2 apk_sha=$3 repo_dir=$4 chromium_dir=$5

if [ ! -d "$repo_dir" ]; then
  repo_dir="/home/localadmin/scratch/idium"
fi
[ -d "$repo_dir" ] || { echo "remote missing browser repo $repo_dir" >&2; exit 1; }
[ -d "$chromium_dir" ] || { echo "remote missing chromium checkout $chromium_dir" >&2; exit 1; }

repo_ver=$(tr -d '[:space:]' < "$repo_dir/chromium_version.txt")
if [ "$repo_ver" != "$ver" ]; then
  echo "remote chromium_version.txt ($repo_ver) != pinned ($ver)" >&2
  exit 1
fi

upstream_sha=$(git -C "$chromium_dir" log --grep="^Incrementing VERSION to ${ver}$" --format=%H -n 1 HEAD)
if [ -z "$upstream_sha" ]; then
  echo "cannot find upstream Chromium commit for version $ver in $chromium_dir" >&2
  exit 1
fi
repo_sha=$(git -C "$repo_dir" rev-parse HEAD 2>/dev/null || echo "unknown")

w=$(mktemp -d)
trap 'rm -rf "$w"' EXIT
mkdir -p "$w/config" "$w/patches/chromium-commits" "$w/third_party/rust/chromium_crates_io/vendor"

# Browser repo config, overlay, branding, scripts, and hand-authored patches.
cp "$repo_dir/chromium_version.txt" "$w/config/"
cp -r "$repo_dir/args" "$w/config/args"
for d in src-overlay branding scripts; do
  if [ -d "$repo_dir/$d" ]; then
    cp -r "$repo_dir/$d" "$w/config/$d"
  fi
done
if [ -d "$repo_dir/patches" ]; then
  cp -r "$repo_dir/patches" "$w/patches/repo-patches"
fi

# Exact commit series applied on top of upstream Chromium (including generated string rebranding).
git -C "$chromium_dir" format-patch --zero-commit -o "$w/patches/chromium-commits" "${upstream_sha}..HEAD" >/dev/null

# Shipped LGPL/MPL third_party sources as built in out/android-release.
tar -C "$chromium_dir" --exclude=.git --exclude='.git/*' -cf - \
  third_party/ffmpeg \
  third_party/hunspell \
  | tar -C "$w" -xf -

for d in "$chromium_dir"/third_party/rust/symphonia*; do
  [ -d "$d" ] || continue
  tar -C "$chromium_dir/third_party/rust" --exclude=.git -cf - "$(basename "$d")" \
    | tar -C "$w/third_party/rust" -xf -
done
for d in "$chromium_dir"/third_party/rust/chromium_crates_io/vendor/symphonia*; do
  [ -d "$d" ] || continue
  tar -C "$chromium_dir/third_party/rust/chromium_crates_io/vendor" --exclude=.git -cf - "$(basename "$d")" \
    | tar -C "$w/third_party/rust/chromium_crates_io/vendor" -xf -
done

cat > "$w/METADATA.txt" <<EOF
Upstream Chromium version: $ver
Upstream Chromium commit:  $upstream_sha
Upstream Chromium source:  https://chromium.googlesource.com/chromium/src.git/+/$upstream_sha
VibeOSBrowser repo commit: $repo_sha
VibeOSBrowser versionCode: $code
VibeOSBrowser APK sha256:  $apk_sha
Build config:              browser/config/args/android-release.gn
VibeOS patch set:          browser/patches/repo-patches/ and browser/patches/chromium-commits/
Bundled LGPL/MPL sources:
  - browser/third_party/ffmpeg (LGPL-2.1, BSD, ISC, MIT)
  - browser/third_party/hunspell (MPL-1.1)
  - browser/third_party/rust/symphonia* + chromium_crates_io/vendor/symphonia* (MPL-2.0)
Blink (third_party/blink, LGPL-2.0+/BSD) and remaining Chromium sources are at
the pinned upstream Chromium commit above, plus any diffs in browser/patches/.
EOF

tar -C "$w" --sort=name --owner=0 --group=0 --numeric-owner -czf - .
REMOTE

mv "$tmp" "$out"
echo "vos: Browser $ver corresponding source cached at $out ($(du -h "$out" | cut -f1))"
