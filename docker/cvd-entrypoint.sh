#!/bin/bash
# Root part: bring up cuttlefish host networking (and the WebRTC operator)
# inside this container's network namespace, then drop to the invoking
# user's UID:GID for the actual device.
set -euo pipefail

: "${VIBEOS_UID:?}" "${VIBEOS_GID:?}" "${KVM_GID:?}"

for svc in cuttlefish-host-resources cuttlefish-operator; do
  if [ -x "/etc/init.d/$svc" ]; then
    "/etc/init.d/$svc" start
  fi
done

cvdnet_gid="$(getent group cvdnetwork | cut -d: -f3)"
export HOME=/home/builder USER=builder LANG=C.UTF-8
export ANDROID_HOST_OUT="${ANDROID_HOST_OUT:-/src/out/host/linux-x86}"
export ANDROID_PRODUCT_OUT="${ANDROID_PRODUCT_OUT:?set by vos}"
export PATH="$ANDROID_HOST_OUT/bin:$PATH"

exec setpriv --reuid="$VIBEOS_UID" --regid="$VIBEOS_GID" \
  --groups="$KVM_GID,$cvdnet_gid" --inh-caps=-all --no-new-privs \
  -- "$@"
