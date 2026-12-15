#!/usr/bin/env bash
set -euo pipefail

version="${1:-$(sed -n 's/^modl\.version=//p' gradle.properties)}"
[ -n "$version" ] || { echo "::error::No modl version to check" >&2; exit 1; }
published="$(gh release list --limit 1000 --exclude-drafts --json tagName --jq '.[].tagName')"
if grep -qxF "v$version" <<< "$published"; then
  echo "::error::modl $version is already published; bump modl.version (and add releases/<version>.properties) before building more of it" >&2
  exit 1
fi
echo "modl $version is not published yet"
