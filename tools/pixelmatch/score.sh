#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# VibeOS v5 containerized offline pixelmatch scoring CLI.
#
# Runs headless Chromium + Pillow in the dedicated vibeos-pixelmatch container
# as uid:gid 1000:1000 with --network=none (zero network access; React, ReactDOM,
# and Babel are served locally from vendor/vibeos/tools/pixelmatch/vendor/).
#
# Usage:
#   # Score ONE screen from existing Robolectric captures:
#   vendor/vibeos/tools/pixelmatch/score.sh --app-dir <dir> --out <out-dir> <ScreenName>
#
#   # Score ALL screens present in <dir> (or a mockup group via --group <name>):
#   vendor/vibeos/tools/pixelmatch/score.sh --app-dir <dir> --out <out-dir>
#
#   # Capture via an app's Robolectric runner AND score in one command:
#   vendor/vibeos/tools/pixelmatch/score.sh \
#     --robo vendor/vibeos/apps/<App>/robotests/run.sh \
#     --test <FullyQualifiedTestClass> \
#     --out <out-dir> [ScreenName ...]
set -euo pipefail

SELF="$(readlink -f "${BASH_SOURCE[0]}")"
TOOL_DIR="$(dirname "$SELF")"
ROOT="$(readlink -f "$TOOL_DIR/../../../..")"
CACHE="${VIBEOS_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/vibeos}"
MOCKUPS="${VIBEOS_V5_MOCKUPS:-$CACHE/home/ui-v5.1/VibeOS-v5/design/mockups}"
UIDGID="${VIBEOS_SCORER_UIDGID:-1000:1000}"

die() { echo "pixelmatch-score: $*" >&2; exit 2; }

IMG_TAG="$(sha256sum "$TOOL_DIR/Dockerfile" | cut -c1-12)"
IMG="vibeos-pixelmatch:$IMG_TAG"

ensure_image() {
  if ! docker image inspect "$IMG" >/dev/null 2>&1; then
    local u="${UIDGID%%:*}" g="${UIDGID##*:}"
    echo "pixelmatch-score: building container image $IMG (uid:gid $u:$g)..." >&2
    docker build --build-arg "userid=$u" --build-arg "groupid=$g" \
      -t "$IMG" -f "$TOOL_DIR/Dockerfile" "$TOOL_DIR"
  fi
}

APP_DIR=""
OUT_DIR=""
ROBO_SCRIPT=""
ROBO_TEST=""
EXTRA_ARGS=()
SCREEN_NAMES=()

while [ $# -gt 0 ]; do
  case "$1" in
    --app-dir)    APP_DIR="${2:?missing --app-dir}"; shift 2 ;;
    --out)        OUT_DIR="${2:?missing --out}"; shift 2 ;;
    --mockups)    MOCKUPS="${2:?missing --mockups}"; shift 2 ;;
    --robo)       ROBO_SCRIPT="${2:?missing --robo}"; shift 2 ;;
    --test)       ROBO_TEST="${2:?missing --test}"; shift 2 ;;
    --group|--size|--dpr|--epoch|--timezone|--status-bar|--nav-bar)
                  EXTRA_ARGS+=("$1" "${2:?missing value for $1}"); shift 2 ;;
    --no-images)  EXTRA_ARGS+=("$1"); shift ;;
    --build-image) ensure_image; exit 0 ;;
    -h|--help)    sed -n '2,22p' "$SELF" | sed 's/^# \{0,1\}//'; exit 0 ;;
    --)           shift; SCREEN_NAMES+=("$@"); break ;;
    -*)           die "unknown option: $1" ;;
    *)            SCREEN_NAMES+=("$1"); shift ;;
  esac
done

[ -n "$OUT_DIR" ] || die "--out <out-dir> is required"
[ -d "$MOCKUPS" ] || die "mockups directory not found: $MOCKUPS (override with --mockups or VIBEOS_V5_MOCKUPS)"

mkdir -p "$OUT_DIR"
OUT_DIR="$(readlink -f "$OUT_DIR")"

if [ -n "$ROBO_SCRIPT" ]; then
  [ -n "$ROBO_TEST" ] || die "--test <TestClass> is required when using --robo"
  if [ -z "$APP_DIR" ]; then
    APP_DIR="$OUT_DIR/captures"
  fi
  mkdir -p "$APP_DIR"
  APP_DIR="$(readlink -f "$APP_DIR")"
  # Capture inside the build container using Robolectric RNG (SDK 36).
  # Map host APP_DIR under /src or /home/builder so the build container can write it.
  rel_capture=""
  case "$APP_DIR" in
    "$ROOT"/*) rel_capture="/src/${APP_DIR#"$ROOT"/}" ;;
    "$CACHE/home"/*) rel_capture="/home/builder/${APP_DIR#"$CACHE/home"/}" ;;
    *) die "when using --robo, --out/--app-dir must lie under $ROOT or $CACHE/home so the build container can write captures" ;;
  esac
  jvm_opts="-Dvibe.pixelmatch.captureDir=$rel_capture"
  if [ ${#SCREEN_NAMES[@]} -gt 0 ]; then
    joined="$(IFS=,; echo "${SCREEN_NAMES[*]}")"
    jvm_opts="$jvm_opts -Dvibe.pixelmatch.screens=$joined"
  fi
  "$ROOT/vos" shell env "RAMS_SCREENSHOT_JVM_OPTS=$jvm_opts" bash "$ROBO_SCRIPT" "$ROBO_TEST"
fi

[ -n "$APP_DIR" ] || die "specify --app-dir <dir> or --robo <run.sh> --test <TestClass>"
[ -d "$APP_DIR" ] || die "app capture directory not found: $APP_DIR"
APP_DIR="$(readlink -f "$APP_DIR")"
MOCKUPS="$(readlink -f "$MOCKUPS")"

ensure_image

exec docker run --rm --init --ipc=host --network=none \
  --user "$UIDGID" \
  -v "$ROOT:/src:ro" \
  -v "$MOCKUPS:/mockups:ro" \
  -v "$APP_DIR:/app_captures:ro" \
  -v "$OUT_DIR:/out:rw" \
  "$IMG" \
  python3 -I /src/vendor/vibeos/tools/pixelmatch/pixelmatch.py \
    --app-dir /app_captures \
    --out /out \
    --mockups /mockups \
    --fonts /src/vendor/vibeos/ui/design/res/font \
    "${EXTRA_ARGS[@]}" \
    "${SCREEN_NAMES[@]}"
