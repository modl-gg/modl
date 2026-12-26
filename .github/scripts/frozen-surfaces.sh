#!/usr/bin/env bash
set -euo pipefail

list="${1:-.github/frozen-surfaces.txt}"
scripts="$(dirname "$0")"
version="$(sed -n 's/^modl\.version=//p' gradle.properties)"
[ -n "$version" ] || { echo "::error::gradle.properties has no modl.version" >&2; exit 1; }
missing=0
while read -r fixture || [ -n "$fixture" ]; do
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

frozen_list() {
  git cat-file -e "$previous:$list" 2> /dev/null || return 0
  git show "$previous:$list"
}

failures=0
while read -r fixture || [ -n "$fixture" ]; do
  [ -n "$fixture" ] || continue
  if ! grep -Fxq -- "$fixture" "$list"; then
    echo "::error::$fixture was frozen in $previous; a surface keeps its path and its line in $list within a MAJOR.MINOR" >&2
    failures=$((failures + 1))
  fi
done < <(frozen_list)

requires_line='^requires[[:space:]]'

shape_lines() {
  grep -v '^[[:space:]]*$' | { grep -Ev "$requires_line" || true; } | LC_ALL=C sort -u
}

newly_required() {
  awk '
    NR == FNR { if ($1 == "requires") { known[$2 SUBSEP $3] = 1; for (i = 4; i <= NF; i++) before[$2 SUBSEP $3 SUBSEP $i] = 1 }; next }
    $1 == "requires" && (($2 SUBSEP $3) in known) {
      for (i = 4; i <= NF; i++) if (!(($2 SUBSEP $3 SUBSEP $i) in before)) print $2 " " $3 " now requires " $i
    }
  ' "$1" "$2"
}

while read -r fixture || [ -n "$fixture" ]; do
  [ -n "$fixture" ] || continue
  if ! git cat-file -e "$previous:$fixture" 2> /dev/null; then
    echo "::notice::$fixture did not exist in $previous, so nothing in it is frozen yet"
    continue
  fi
  frozen="$(mktemp)"
  git show "$previous:$fixture" > "$frozen"
  removed="$(LC_ALL=C comm -23 <(shape_lines < "$frozen") <(shape_lines < "$fixture"))"
  if [ -n "$removed" ]; then
    echo "::error::$fixture removes or changes lines frozen in $previous; within a MAJOR.MINOR a surface only gains lines:" >&2
    sed 's/^/  /' <<< "$removed" >&2
    failures=$((failures + 1))
  fi
  required="$(newly_required "$frozen" "$fixture")"
  if [ -n "$required" ]; then
    echo "::error::$fixture requires fields that $previous did not; within a MAJOR.MINOR a reader only accepts more:" >&2
    sed 's/^/  /' <<< "$required" >&2
    failures=$((failures + 1))
  fi
  rm -f "$frozen"
done < "$list"

[ "$failures" = 0 ] || exit 1
echo "Every frozen surface keeps the lines it had in $previous"
