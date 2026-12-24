# SPDX-License-Identifier: GPL-3.0-only
# VibePass sync server image: the static binary only (no shell, no package manager, no base image to pull).
# Built by `vos sync-server image` from out/vibepass-sync/image/.
FROM scratch
COPY vibepass-sync /vibepass-sync
COPY --chown=65532:65532 data/ /data/
USER 65532:65532
ENV VAULT_DB=/data/vault.db VAULT_LISTEN=:8080
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s CMD ["/vibepass-sync", "healthcheck"]
ENTRYPOINT ["/vibepass-sync"]
