#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Runs inside the VibeOS build container (vos sync-server): the tree's Go (prebuilts/go), modules pinned by
# go.sum (checked against sum.golang.org), nothing installed.
#   build.sh test     gofmt, go vet, go test
#   build.sh binary   static linux/amd64 binary into /src/out/vibepass-sync/image/
#   build.sh server F the same binary as file F only (VibePass's host tests run the client against it)
set -eu
cd "$(dirname "$0")"
export PATH=/src/prebuilts/go/linux-x86/bin:$PATH GOTOOLCHAIN=local GOFLAGS=-mod=readonly CGO_ENABLED=0
case "${1:-}" in
  test)
    bad=$(gofmt -l .); [ -z "$bad" ] || { echo "gofmt: $bad" >&2; exit 1; }
    go vet ./...
    go test -count=1 ./... ;;
  binary)
    out=/src/out/vibepass-sync/image
    rm -rf "$out"; mkdir -p "$out/data"
    GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false \
      -ldflags "-s -w -buildid= -X main.version=$(cat VERSION)" -o "$out/vibepass-sync" .
    cp Dockerfile "$out/"
    sha256sum "$out/vibepass-sync" ;;
  server)
    [ -n "${2:-}" ] || { echo "usage: build.sh server FILE" >&2; exit 2; }
    go build -trimpath -buildvcs=false -ldflags "-X main.version=$(cat VERSION)" -o "$2" . ;;
  *) echo "usage: build.sh test|binary|server FILE" >&2; exit 2 ;;
esac
