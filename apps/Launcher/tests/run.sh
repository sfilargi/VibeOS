#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Pure-JVM host unit tests for RamsLauncher catalog mapping, monogram fallback,
# work-profile suffix, primary-tools persistence codec, and HOME intent layer reset.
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
    "$top/vendor/vibeos/ui/design/src/org/vibeos/rams/design/Spec.kt" \
    "$here/../src/org/vibeos/launcher/LauncherCatalogSpec.kt" \
    "$here/../src/org/vibeos/launcher/WallpaperContrastSpec.kt" \
    "$here/../src/org/vibeos/launcher/workspace/WorkspaceSpec.kt" \
    "$here/../src/org/vibeos/launcher/workspace/UninstallSpec.kt" \
    "$here/../src/org/vibeos/launcher/notifications/NotificationDotSpec.kt" \
    "$here/../src/org/vibeos/launcher/search/HomeSearchSpec.kt" \
    "$here/../src/org/vibeos/launcher/places/PlacesSpec.kt" \
    "$here/../src/org/vibeos/launcher/quickstep/GestureStateMachine.kt" \
    "$here/../src/org/vibeos/launcher/navbar/PhoneNavBarSpec.kt" \
    "$here/../src/org/vibeos/launcher/recents/RecentsModel.kt" \
    $(find "$here/src" -name '*.kt' | sort)

"$jdk/java" -cp "$out/classes:$runtime_cp" \
    org.junit.runner.JUnitCore \
    org.vibeos.launcher.LauncherCatalogSpecTest \
    org.vibeos.launcher.WallpaperContrastSpecTest \
    org.vibeos.launcher.WorkspaceSpecTest \
    org.vibeos.launcher.UninstallSpecTest \
    org.vibeos.launcher.NotificationDotSpecTest \
    org.vibeos.launcher.HomeSearchSpecTest \
    org.vibeos.launcher.PlacesSpecTest \
    org.vibeos.launcher.QuickStepAndRecentsSpecTest \
    org.vibeos.launcher.PhoneNavBarSpecTest
