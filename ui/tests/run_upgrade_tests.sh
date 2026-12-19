#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for RamsImeDefaultUpgrade decision logic: compiles the production
# Java class directly from frameworks/base together with its JUnit 4 unit tests against
# the AOSP tree's JDK 21 and JUnit 4.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
ime_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/RamsImeDefaultUpgrade.java"
ime_test="$here/RamsImeDefaultUpgradeTest.java"
wp_prod="$top/frameworks/base/services/core/java/com/android/server/wallpaper/RamsDefaultWallpaperUpgrade.java"
wp_test="$here/RamsDefaultWallpaperUpgradeTest.java"
hu_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/RamsHeadsUpRestoreUpgrade.java"
hu_test="$here/RamsHeadsUpRestoreUpgradeTest.java"
snooze_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/RamsNotificationSnoozeUpgrade.java"
snooze_test="$here/RamsNotificationSnoozeUpgradeTest.java"

out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

jdk="$top/prebuilts/jdk/jdk21/linux-x86"
junit="$top/prebuilts/metalava/junit/junit/4.13.2/junit-4.13.2.jar"
hamcrest="$top/prebuilts/metalava/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"

cp="$junit:$hamcrest"

"$jdk/bin/javac" \
    --release 17 \
    -cp "$cp" \
    -d "$out" \
    "$ime_prod" \
    "$ime_test" \
    "$wp_prod" \
    "$wp_test" \
    "$hu_prod" \
    "$hu_test" \
    "$snooze_prod" \
    "$snooze_test"

"$jdk/bin/java" \
    -cp "$out:$cp" \
    org.junit.runner.JUnitCore \
    com.android.providers.settings.RamsImeDefaultUpgradeTest \
    com.android.providers.settings.RamsHeadsUpRestoreUpgradeTest \
    com.android.providers.settings.RamsNotificationSnoozeUpgradeTest \
    com.android.server.wallpaper.RamsDefaultWallpaperUpgradeTest
