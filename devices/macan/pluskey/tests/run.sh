#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests for the Plus key: PlusKeyLogic (the app's decisions) and ActionKeyGesture (the
# frameworks/base action-key patch's press timing, taken from the exported patch so the tree
# need not have it applied). Both have no Android dependencies. `./vos test` runs this; or:
#   ./vos shell vendor/vibeos/devices/macan/pluskey/tests/run.sh
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
patch=$(ls "$top"/vendor/vibeos/patches/frameworks/base/*-PhoneWindowManager-time-an-action-key-*.patch)
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/src/com/android/server/policy"
# The new file's added lines, from its diff header to the next one.
awk '/^diff --git .*ActionKeyGesture.java/ {f=1; next} /^diff --git/ {f=0}
     f && /^\+/ && !/^\+\+\+/ {print substr($0, 2)}' "$patch" \
    > "$out/src/com/android/server/policy/ActionKeyGesture.java"
[ -s "$out/src/com/android/server/policy/ActionKeyGesture.java" ] \
    || { echo "run.sh: no ActionKeyGesture.java in $patch" >&2; exit 1; }
"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$out/src/com/android/server/policy/ActionKeyGesture.java" \
    "$here/../src/org/vibeos/macan/pluskey/PlusKeyLogic.java" \
    $(find "$here/src" -name '*.java')
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore \
    com.android.server.policy.ActionKeyGestureTest org.vibeos.macan.pluskey.PlusKeyLogicTest
