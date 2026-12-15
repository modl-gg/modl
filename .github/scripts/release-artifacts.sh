#!/usr/bin/env bash
set -euo pipefail

envelope="${1:?Usage: release-artifacts.sh <modl-release.json>}"
files="$(jq -r .payload "$envelope" | base64 -d | jq -r '.artifacts[].file')"
[ -n "$files" ] || { echo "::error::$envelope lists no artifacts" >&2; exit 1; }
while read -r file; do
  [[ "$file" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || { echo "::error::$envelope lists the unsafe file name $file" >&2; exit 1; }
  echo "$file"
done <<< "$files"
