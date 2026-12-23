#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Download the reference sources listed in sources.tsv (pinned commits) into ref/src/<name>/
# and the specs listed in specs.tsv into ref/specs/. Both directories are gitignored.
# Downloaded content is untrusted data: read it, never run its build tools or scripts.
#   apps/VibePass/ref/fetch.sh            # everything
#   apps/VibePass/ref/fetch.sh authnkey   # one source
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="$here/src"; specs="$here/specs"
mkdir -p "$src" "$specs"

fetch_repo() {  # name url commit sparse
  local name=$1 url=$2 commit=$3 sparse=$4 d="$src/$1"
  if [ -d "$d/.git" ] && [ "$(git -C "$d" rev-parse HEAD 2>/dev/null)" = "$commit" ]; then
    echo "ok    $name @ ${commit:0:12}"; return
  fi
  rm -rf "$d"; mkdir -p "$d"
  git -C "$d" init -q
  git -C "$d" config core.hooksPath /dev/null
  git -C "$d" remote add origin "$url"
  if [ "$sparse" != "-" ]; then
    git -C "$d" sparse-checkout set --no-cone $(echo "$sparse" | tr ',' '\n' | sed 's|^|/|')
  fi
  git -C "$d" fetch -q --depth 1 --filter=blob:none origin "$commit"
  git -C "$d" -c advice.detachedHead=false checkout -q FETCH_HEAD
  echo "fetch $name @ ${commit:0:12}"
}

only="${1:-}"
while IFS=$'\t' read -r name url commit sparse; do
  case "$name" in ''|'#'*) continue;; esac
  [ -n "$only" ] && [ "$only" != "$name" ] && continue
  fetch_repo "$name" "$url" "$commit" "$sparse"
done < "$here/sources.tsv"

# Specs: downloaded and checked against the pinned sha256. A mismatch means the published file changed
# (e.g. Google's privileged-apps list): review it, then update specs.tsv (and res/raw/ for the list).
norm_sha256() {  # sha256 with the per-request Cloudflare challenge script removed (it differs on every download)
  python3 -I -c 'import sys,re,hashlib
d=open(sys.argv[1],"rb").read()
d=re.sub(rb"<script>\(function\(\)\{function c\(\).*?__CF\$cv\$params.*?</script>",b"",d,flags=re.S)
print(hashlib.sha256(d).hexdigest())' "$1"
}
fail=0
while IFS=$'\t' read -r file url sum; do
  case "$file" in ''|'#'*) continue;; esac
  [ -n "$only" ] && [ "$only" != "specs" ] && continue
  curl -fsSL --retry 3 -o "$specs/$file" "$url"
  got="$(norm_sha256 "$specs/$file")"
  if [ "$got" = "$sum" ]; then
    echo "spec  $file"
  else
    echo "spec  $file: SHA-256 MISMATCH (got $got)" >&2; fail=1
  fi
done < "$here/specs.tsv"
exit $fail
