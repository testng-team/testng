#!/usr/bin/env bash
#
# Prints the SHA-256 of every artifact in a Maven Central bundle, sorted by path.
#
# Usage: scripts/bundle-checksums.sh <bundle.zip>
#
# Two builds of one commit must print the same lines. The signatures are left out, because each one
# holds the time when it was made. The checksum files are left out too: they repeat the artifacts.

set -euo pipefail

if [ $# -ne 1 ]; then
  echo "usage: $0 <bundle.zip>" >&2
  exit 2
fi

dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
unzip -q "$1" -d "$dir"
cd "$dir"

sums=$(find . -type f \
  ! -name '*.asc' ! -name '*.md5' ! -name '*.sha1' ! -name '*.sha256' ! -name '*.sha512' \
  ! -name '*.asc.*' -print0 | LC_ALL=C sort -z | xargs -0 -r sha256sum)

# An empty list equals another empty list, so a comparison would pass without a check.
if [ -z "$sums" ]; then
  echo "$1 has no artifact" >&2
  exit 1
fi
printf '%s\n' "$sums"
