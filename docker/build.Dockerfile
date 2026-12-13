# VibeOS build environment: repo, AOSP toolchain prerequisites, git.
# Runs as the invoking user's UID:GID (build args), never as root.
FROM debian:bookworm@sha256:1d04200c2ece1d4d75a2a6f8e11ebce7d86a2ae28b34bb2c9cbb3ee9f4953e75

ARG userid=1000
ARG groupid=1000
ARG username=builder
# git-repo launcher v2.71 (https://storage.googleapis.com/git-repo-downloads/repo)
ARG REPO_SHA256=05f571deafd6ed6da0d20fa707dde29aa5624dbf35553d697a40dbdd4c8d178a

RUN apt-get update && apt-get install -y --no-install-recommends \
      git git-lfs gnupg flex bison build-essential zip unzip curl ca-certificates \
      zlib1g-dev libc6-dev-i386 lib32z1-dev x11proto-core-dev libx11-dev \
      libgl1-mesa-dev libxml2-utils xsltproc fontconfig python3 python-is-python3 \
      openssh-client rsync ccache procps less file bc cpio \
 && rm -rf /var/lib/apt/lists/*

COPY repo /usr/local/bin/repo
RUN echo "${REPO_SHA256}  /usr/local/bin/repo" | sha256sum -c - && chmod 0755 /usr/local/bin/repo

COPY github_known_hosts /etc/ssh/ssh_known_hosts

RUN groupadd -g "$groupid" "$username" \
 && useradd -M -d /home/builder -u "$userid" -g "$groupid" -s /bin/bash "$username"

USER ${userid}:${groupid}
ENV HOME=/home/builder USER=builder LANG=C.UTF-8 \
    USE_CCACHE=1 CCACHE_DIR=/ccache CCACHE_EXEC=/usr/bin/ccache
WORKDIR /src
