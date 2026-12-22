#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Runs VibeLauncherRoboTests on the host using Robolectric Native Graphics (SDK 36).
# Build first with:
#   flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug \
#     ./vos build VibeLauncherRoboTests
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../../.." && pwd)
tc="$top/out/host/linux-x86/testcases/VibeLauncherRoboTests"
android_all=$(ls "$top/out/host/linux-x86/testcases/android-all"/android-all-16-robolectric-*.jar 2>/dev/null | head -n 1 || true)

if [ ! -f "$tc/VibeLauncherRoboTests.jar" ] || [ -z "$android_all" ]; then
  echo "VibeLauncherRoboTests is not built yet. Run:" >&2
  echo "  flock ~/.cache/vibeos/build.lock env VIBEOS_LUNCH=vibeos_<device>-cp4a-userdebug ./vos build VibeLauncherRoboTests" >&2
  exit 1
fi

jdk="$top/prebuilts/jdk/jdk25/linux-x86/bin/java"
[ -x "$jdk" ] || jdk="$top/prebuilts/jdk/jdk21/linux-x86/bin/java"

if [ "$#" -gt 0 ]; then
  classes=("$@")
else
  classes=(
    "org.vibeos.launcher.InstalledAppsRepositoryTest"
    "org.vibeos.launcher.HomeIntentResetTest"
    "org.vibeos.launcher.LauncherRootLayerResetTest"
    "org.vibeos.launcher.HomeWallpaperWindowTest"
    "org.vibeos.launcher.HomeWallpaperRenderingTest"
    "org.vibeos.launcher.HomeScreenScreenshotTest"
    "org.vibeos.launcher.WorkspaceRepositoryTest"
    "org.vibeos.launcher.FreeHomeInteractionTest"
    "org.vibeos.launcher.NotificationDotsRoboTest"
    "org.vibeos.launcher.AllAppsDrawerTest"
    "org.vibeos.launcher.ThemedIconsTest"
    "org.vibeos.launcher.RecentsOverlayTest"
    "org.vibeos.launcher.PhoneNavBarRoboTest"
    "org.vibeos.launcher.LauncherV5ScreenshotTest"
    "org.vibeos.launcher.HomeLaunchOptionsTest"
  )
fi

cd "$tc"
# shellcheck disable=SC2086
exec "$jdk" \
  -Xmx2g \
  -Drobolectric=true \
  -Drobolectric.offline=true \
  -Drobolectric.dependency.dir=../android-all \
  -Dnet.bytebuddy.experimental=true \
  -Dvibe.screenshot.outputDir="$top/out/host/linux-x86/vibe-screenshots/launcher" \
  ${VIBE_SCREENSHOT_JVM_OPTS:-} \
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
  -cp "VibeLauncherRoboTests.jar:$android_all" \
  org.junit.runner.JUnitCore \
  "${classes[@]}"
