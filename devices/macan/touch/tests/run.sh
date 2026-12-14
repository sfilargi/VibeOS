#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host tests of the touch app's plain-Java logic (../core): panel direction rotation
# mapping, smart touch 2-bit encoding, charger node mapping, reclining value formatting,
# 12 h timer helpers, and the XML-driven edge/effect touch parameter engine.
# Run in the build container:
#   ./vos shell vendor/vibeos/devices/macan/touch/tests/run.sh
# `./vos test` runs it too (tools/vblobs/tests/test_touch_host.py). With the stock odm
# tree unpacked (~/.cache/vibeos/home/stock-fs, /home/builder in the container), the
# param-config test also parses stock's vnd_edge_touch_config_main.xml and
# vnd_touch_scene_config_main.xml.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
jdk=$top/prebuilts/jdk/jdk21/linux-x86/bin
cp=$top/prebuilts/misc/common/kxml2/kxml2-2.3.0.jar
cp=$cp:$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar
cp=$cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
edge_xml=${EDGE_XML:-$HOME/stock-fs/CPH2771_17.0.1.200EX01/odm/firmware/tp/macan/vnd_edge_touch_config_main.xml}
effect_xml=${EFFECT_XML:-$HOME/stock-fs/CPH2771_17.0.1.200EX01/odm/firmware/tp/macan/vnd_touch_scene_config_main.xml}

"$jdk/javac" -Xlint:-options -d "$out/classes" -cp "$cp" \
    $(find "$here/../core" "$here/src" -name '*.java' | sort)
tests=$(cd "$here/src" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
"$jdk/java" -cp "$out/classes:$cp" \
    -Dedge.xml="$edge_xml" -Deffect.xml="$effect_xml" \
    org.junit.runner.JUnitCore $tests
