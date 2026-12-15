#!/usr/bin/env bash
set -euo pipefail

list="${1:-.github/frozen-surfaces.txt}"
scripts="$(dirname "$0")"
version="$(sed -n 's/^modl\.version=//p' gradle.properties)"
[ -n "$version" ] || { echo "::error::gradle.properties has no modl.version" >&2; exit 1; }
missing=0
while read -r fixture; do
  if [ -n "$fixture" ] && [ ! -f "$fixture" ]; then
    echo "::error::$list lists $fixture, which does not exist" >&2
    missing=$((missing + 1))
  fi
done < "$list"
[ "$missing" = 0 ] || exit 1

previous="$("$scripts/previous-line-tag.sh" "$version")"
if [ -z "$previous" ]; then
  echo "No earlier release of the line of $version, so no surface is frozen yet"
  exit 0
fi

failures=0
while read -r fixture; do
  [ -n "$fixture" ] || continue
  if ! git cat-file -e "$previous:$fixture" 2> /dev/null; then
    echo "::notice::$fixture did not exist in $previous, so nothing in it is frozen yet"
    continue
  fi
  removed="$(LC_ALL=C comm -23 <(git show "$previous:$fixture" | grep -v '^[[:space:]]*$' | LC_ALL=C sort -u) \
    <(grep -v '^[[:space:]]*$' "$fixture" | LC_ALL=C sort -u))"
  if [ -n "$removed" ]; then
    echo "::error::$fixture removes or changes lines frozen in $previous; within a MAJOR.MINOR a surface only gains lines:" >&2
    sed 's/^/  /' <<< "$removed" >&2
    failures=$((failures + 1))
  fi
done < "$list"

[ "$failures" = 0 ] || exit 1
echo "Every frozen surface keeps the lines it had in $previous"
