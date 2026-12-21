#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Runs the built VibeDesignControlsRoboTests suite on the host using Robolectric
# Native Graphics (SDK 36 / Baklava). Build first with:
#   flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} \
#     ./vos build VibeDesignControlsRoboTests
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
tc="$top/out/host/linux-x86/testcases/VibeDesignControlsRoboTests"
android_all=$(ls "$top/out/host/linux-x86/testcases/android-all"/android-all-16-robolectric-*.jar 2>/dev/null | head -n 1 || true)

if [ ! -f "$tc/VibeDesignControlsRoboTests.jar" ] || [ -z "$android_all" ]; then
  echo "VibeDesignControlsRoboTests is not built yet. Run:" >&2
  echo "  flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=\${VIBEOS_LUNCH:-vibeos_<device>-cp4a-userdebug} ./vos build VibeDesignControlsRoboTests" >&2
  exit 1
fi

jdk="$top/prebuilts/jdk/jdk25/linux-x86/bin/java"
[ -x "$jdk" ] || jdk="$top/prebuilts/jdk/jdk21/linux-x86/bin/java"

tests=("$@")
if [ ${#tests[@]} -eq 0 ]; then
  tests=(
    org.vibeos.design.VibeDesignControlsTest
    org.vibeos.design.StorageMigrationsTest
    com.vibeos.ui.components.VibeDesignComponentsTest
    com.vibeos.ui.components.SwipeKnobHapticsTest
  )
fi

cd "$tc"
exec "$jdk" \
  -Drobolectric=true \
  -Drobolectric.offline=true \
  -Drobolectric.dependency.dir=../android-all \
  -Dnet.bytebuddy.experimental=true \
  --enable-native-access=ALL-UNNAMED \
  --add-modules=jdk.compiler \
  --add-opens=java.base/jdk.internal.ref=ALL-UNNAMED \
  --add-opens=java.base/java.lang=ALL-UNNAMED \
  --add-opens=java.base/java.lang.reflect=ALL-UNNAMED \
  --add-opens=java.base/jdk.internal.util.random=ALL-UNNAMED \
  --add-opens=java.base/java.io=ALL-UNNAMED \
  --add-opens=java.base/java.net=ALL-UNNAMED \
  --add-opens=java.base/java.nio=ALL-UNNAMED \
  --add-opens=java.base/java.security=ALL-UNNAMED \
  --add-opens=java.base/java.text=ALL-UNNAMED \
  --add-opens=java.base/java.util=ALL-UNNAMED \
  --add-opens=java.base/jdk.internal.access=ALL-UNNAMED \
  --add-opens=java.desktop/java.awt.font=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.main=ALL-UNNAMED \
  --add-opens=jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED \
  -cp "VibeDesignControlsRoboTests.jar:$android_all" \
  org.junit.runner.JUnitCore \
  "${tests[@]}"
