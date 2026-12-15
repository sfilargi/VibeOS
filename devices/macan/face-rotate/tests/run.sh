#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host unit tests for OplusOrientationSolution (W6.23), compiling the real
# frameworks/base/core/java/android/view/OplusOrientationSolution.java against
# minimal Android API stubs with JDK 21, JUnit 4, and kxml2.
# `./vos test` invokes this via tools/vblobs/tests/test_face_rotate_host.py.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
cp=$cp:$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    "$top/frameworks/base/core/java/android/view/OplusOrientationSolution.java" \
    $(find "$here/stubs" "$here/src" -name '*.java' | sort)

tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" org.junit.runner.JUnitCore $tests
