#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Source this inside the container with the OpenBao KV v2 read response on
# stdin: writes the key set to a private /dev/shm dir and sets $KEYS.
umask 077
KEYS=$(mktemp -d /dev/shm/keys.XXXXXX)
trap 'rm -rf "$KEYS"' EXIT
python3 -I -c '
import base64, json, os, sys
d = json.load(sys.stdin)["data"]["data"]
out = sys.argv[1]
for name, v in d.items():
    if name == "created":
        continue
    raw = base64.b64decode(v) if name.endswith(".pk8") else v.encode()
    with open(os.path.join(out, name), "wb") as f:
        f.write(raw)
' "$KEYS"
