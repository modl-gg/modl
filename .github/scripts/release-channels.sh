#!/usr/bin/env bash
set -euo pipefail

version="${1:?Usage: release-channels.sh <version>}"
parsed="$("$(dirname "$0")/release-version.sh" "$version")" \
  || { echo "::error::'$version' is not MAJOR.MINOR.PATCH[-pre]" >&2; exit 1; }
read -r major line prerelease <<< "$parsed"

published="$(gh release list --limit 1000 --json tagName,isDraft,isPrerelease --jq '.[] | select(.isDraft | not) | "\(.tagName | ltrimstr("v")) \(.isPrerelease)"')"
releases="$(awk '$2 == "false" { print $1 }' <<< "$published")"
prereleases="$(awk '$2 == "true" { print $1 }' <<< "$published")"

newest_of() {
  { printf '%s\n' "$1" | grep -E "$2" || true; echo "$version"; } | grep . | sort -V | tail -n 1
}

line_pattern="^${line//./\\.}\\.[0-9]+"
make_latest=false
move_minor=false
move_major=false
if [ "$prerelease" = false ]; then
  [ "$(newest_of "$releases" '^[0-9]+\.[0-9]+\.[0-9]+$')" = "$version" ] && make_latest=true
  [ "$(newest_of "$releases" "${line_pattern}$")" = "$version" ] && move_minor=true
  [ "$(newest_of "$releases" "^${major}\\.[0-9]+\\.[0-9]+$")" = "$version" ] && move_major=true
elif ! grep -qE "${line_pattern}$" <<< "$releases"; then
  [ "$(newest_of "$prereleases" "${line_pattern}-")" = "$version" ] && move_minor=true
fi

echo "make_latest=$make_latest"
echo "move_minor=$move_minor"
echo "move_major=$move_major"
