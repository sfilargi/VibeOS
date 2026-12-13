# VibeOS Cuttlefish runtime. The container is privileged only so that the
# cuttlefish host networking (bridges/taps) can be created inside its own
# network namespace; launch_cvd itself runs as the invoking user's UID:GID.
# launch_cvd and friends come from the build's out/host, not from this image.
FROM debian:bookworm@sha256:1d04200c2ece1d4d75a2a6f8e11ebce7d86a2ae28b34bb2c9cbb3ee9f4953e75

ARG userid=1000
ARG groupid=1000
ARG username=builder
ARG CF_CHANNEL=android-cuttlefish
ARG CF_VERSION=1.57.15

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl \
 && install -m 0755 -d /etc/apt/keyrings \
 && curl -fsSL https://us-apt.pkg.dev/doc/repo-signing-key.gpg -o /etc/apt/keyrings/android-cuttlefish.asc \
 && echo "deb [signed-by=/etc/apt/keyrings/android-cuttlefish.asc] https://us-apt.pkg.dev/projects/android-cuttlefish-artifacts ${CF_CHANNEL} main" \
      > /etc/apt/sources.list.d/android-cuttlefish.list \
 && apt-get update && apt-get install -y --no-install-recommends \
      cuttlefish-base=${CF_VERSION} cuttlefish-user=${CF_VERSION} \
      procps iproute2 util-linux python3 \
 && rm -rf /var/lib/apt/lists/*

RUN groupadd -g "$groupid" "$username" \
 && useradd -M -d /home/builder -u "$userid" -g "$groupid" -s /bin/bash "$username" \
 && usermod -aG cvdnetwork "$username"

COPY cvd-entrypoint.sh /usr/local/bin/vibeos-cvd-entrypoint
RUN chmod 0755 /usr/local/bin/vibeos-cvd-entrypoint

ENV LANG=C.UTF-8
ENTRYPOINT ["/usr/local/bin/vibeos-cvd-entrypoint"]
