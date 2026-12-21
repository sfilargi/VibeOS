#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JUnit tests for devices/macan/charging plain-Java hardware config logic (../core).
# Run in the build container or directly on host:
#   ./vos shell vendor/vibeos/devices/macan/charging/tests/run.sh
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests
