#!/bin/bash
# SPDX-License-Identifier: Apache-2.0
# Host JVM runner for VibeImeDefaultUpgrade decision logic: compiles the production
# Java class directly from frameworks/base together with its JUnit 4 unit tests against
# the AOSP tree's JDK 21 and JUnit 4.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
top=$(cd "$here/../../../.." && pwd)
ime_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/VibeImeDefaultUpgrade.java"
ime_test="$here/VibeImeDefaultUpgradeTest.java"
wp_prod="$top/frameworks/base/services/core/java/com/android/server/wallpaper/VibeDefaultWallpaperUpgrade.java"
wp_test="$here/VibeDefaultWallpaperUpgradeTest.java"
hu_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/VibeHeadsUpRestoreUpgrade.java"
hu_test="$here/VibeHeadsUpRestoreUpgradeTest.java"
snooze_prod="$top/frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/VibeNotificationSnoozeUpgrade.java"
snooze_test="$here/VibeNotificationSnoozeUpgradeTest.java"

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
    com.android.providers.settings.VibeImeDefaultUpgradeTest \
    com.android.providers.settings.VibeHeadsUpRestoreUpgradeTest \
    com.android.providers.settings.VibeNotificationSnoozeUpgradeTest \
    com.android.server.wallpaper.VibeDefaultWallpaperUpgradeTest
