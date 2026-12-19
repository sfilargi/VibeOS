#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Fail a release if a priv-app requests a signature|privileged permission that
# no etc/permissions allowlist grants it.
#
#   check_privapp_permissions.sh <unzipped target-files dir>
#
# With ro.control_privapp_permissions=enforce (set by the stock vendor
# build.prop) one such permission stops system_server at every boot:
# PermissionPolicy.kt collects it and throws "Signature|privileged permissions
# not in privileged permission allowlist" from PackageManagerService.systemReady
# (release 30, 2026121804, boot-looped on this: a stale allowlist in out/).
#
# The check is AOSP's own tool, development/tools/privapp_permissions, run on
# the release's images instead of a device: it prints, per partition, the
# privileged permissions each priv-app requests beyond the allowlists. It reads
# lowercase partition dirs under ANDROID_PRODUCT_OUT, so the target-files'
# SYSTEM/, SYSTEM_EXT/ and PRODUCT/ are hard-linked into that layout. Without
# -d/-s its only adb call is `adb start-server`; /bin/true stands in so no adb
# server starts in the release container.
# Runs in the build container (/src is the tree).

set -euo pipefail
tf=${1:?usage: check_privapp_permissions.sh <unzipped target-files dir>}
[ -d "$tf/SYSTEM/priv-app" ] || { echo "$tf: no SYSTEM/priv-app" >&2; exit 1; }

view=$(mktemp -d "${TMPDIR:-/tmp}/privapp-view.XXXXXX")
trap 'rm -rf "$view"' EXIT
for p in SYSTEM SYSTEM_EXT PRODUCT; do
  [ ! -d "$tf/$p" ] || cp -al "$tf/$p" "$view/${p,,}"
done

out=$(cd "$view" && ANDROID_PRODUCT_OUT=$view ANDROID_HOST_OUT=/src/out/host/linux-x86 \
  python3 -I /src/development/tools/privapp_permissions/privapp_permissions.py \
    --adb /bin/true --aapt /src/prebuilts/sdk/tools/linux/bin/aapt)

# One <permissions> block per partition examined; a <privapp-permissions>
# element inside any of them is a missing grant.
examined=$(grep -c '<!-- for the partition: ' <<<"$out" || true)
[ "$examined" -ge 1 ] || { printf '%s\n' "$out"; echo "privapp_permissions examined no partition" >&2; exit 1; }
if grep -q '<privapp-permissions' <<<"$out"; then
  printf '%s\n' "$out" | grep -v '^#'
  echo "privileged permissions requested but not allowlisted (above)" >&2
  exit 1
fi
echo "privapp allowlists cover every priv-app ($examined partitions)"
