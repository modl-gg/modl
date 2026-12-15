#!/usr/bin/env bash
set -euo pipefail

: "${PLATFORMS:?}"
IFS=',' read -r -a platforms <<< "$PLATFORMS"
include=()
for platform in "${platforms[@]}"; do
  case "$platform" in
    linux/amd64) runner=ubuntu-latest ;;
    linux/arm64) runner=ubuntu-24.04-arm ;;
    *)
      echo "::error::No GitHub-hosted runner boots $platform natively; add one to $0" >&2
      exit 1
      ;;
  esac
  include+=("$(jq -cn --arg platform "$platform" --arg runner "$runner" '{platform: $platform, runner: $runner}')")
done
[ "${#include[@]}" -gt 0 ] || { echo "::error::PLATFORMS names no platform" >&2; exit 1; }
echo "matrix=$(printf '%s\n' "${include[@]}" | jq -cs .)"
