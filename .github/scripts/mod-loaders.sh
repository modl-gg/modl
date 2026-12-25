#!/usr/bin/env bash
set -euo pipefail
shopt -s nullglob

root="${1:-.}"
loaders=()
for targets in "$root"/minecraft/platforms/*/targets.json; do
  loaders+=("$(basename "$(dirname "$targets")")")
done
[ "${#loaders[@]}" -gt 0 ] || { echo "::error::No mod loader under $root/minecraft/platforms has a targets.json" >&2; exit 1; }
echo "loaders=$(jq -cn '$ARGS.positional' --args "${loaders[@]}")"
