#!/usr/bin/env bash
set -euo pipefail

version="${1:?Usage: previous-line-tag.sh <version>}"
line="$(cut -d. -f1-2 <<< "$version")"

git -c versionsort.suffix=- tag --list "v$line.*" --merged HEAD --sort=-v:refname \
  | grep -vxF -e "v$version" \
  | head -n 1 || true
