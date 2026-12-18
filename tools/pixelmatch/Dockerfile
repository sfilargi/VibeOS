# VibeOS v5 headless mockup renderer and pixelmatch scoring container.
# Separate from vendor/vibeos/docker/build.Dockerfile so scoring dependencies
# (Chromium + Pillow) never bloat or invalidate the AOSP build image.
# Runs strictly as non-root uid:gid 1000:1000 with --network=none at scoring time.
#
# Containerized headless Chromium setup follows standard Playwright/Puppeteer
# Docker non-root conventions (Debian Bookworm + system chromium + non-root uid 1000,
# launched with --headless=new --no-sandbox --disable-dev-shm-usage --disable-gpu
# and run with --init --ipc=host).
FROM debian:bookworm@sha256:1d04200c2ece1d4d75a2a6f8e11ebce7d86a2ae28b34bb2c9cbb3ee9f4953e75

ARG userid=1000
ARG groupid=1000
ARG username=scorer

RUN apt-get update && apt-get install -y --no-install-recommends \
      chromium \
      python3 \
      python3-pil \
      fontconfig \
      ca-certificates \
 && rm -rf /var/lib/apt/lists/*

RUN groupadd -g "$groupid" "$username" \
 && useradd -m -d /home/scorer -u "$userid" -g "$groupid" -s /bin/bash "$username"

USER ${userid}:${groupid}
ENV HOME=/home/scorer \
    USER=scorer \
    LANG=C.UTF-8 \
    CHROMIUM_BIN=/usr/bin/chromium
WORKDIR /work
