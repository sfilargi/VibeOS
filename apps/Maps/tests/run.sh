#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for VibeMaps geodesy, PMTiles v3 / MVT v2.1 reader,
# VRG1 4-mode offline router, off-route no-auto-reroute invariant, and GPS privacy controller.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86/bin"
kotlinc_lib="$top/external/kotlinc/lib"
junit_cp="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
junit_cp="$junit_cp:$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
runtime_cp="$kotlinc_lib/kotlin-stdlib.jar:$junit_cp"

"$jdk/java" -Xmx512m \
    -cp "$kotlinc_lib/kotlin-compiler.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib \
    -jvm-target 21 \
    -cp "$runtime_cp" \
    -d "$out/classes" \
    "$here/../src/org/vibeos/maps/MapsModels.kt" \
    "$here/../src/org/vibeos/maps/GeoMath.kt" \
    "$here/../src/org/vibeos/maps/MvtDecoder.kt" \
    "$here/../src/org/vibeos/maps/PmTilesReader.kt" \
    "$here/../src/org/vibeos/maps/OfflineRouter.kt" \
    "$here/../src/org/vibeos/maps/GpsPrivacyController.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.maps.GeoMathAndRoutingTest \
    org.vibeos.maps.GpsPrivacyControllerTest
