#!/usr/bin/env bash
set -euo pipefail

migrations="backend/src/main/resources/db/migration"
excluded="${1:-}"

previous="$(git -c versionsort.suffix=- tag --list 'v*' --merged HEAD --sort=-v:refname | grep -vxF -e "$excluded" | head -n 1 || true)"
if [ -z "$previous" ]; then
  echo "No release precedes this commit, so no migration is released yet"
  exit 0
fi

changed="$(git diff --name-status "$previous" HEAD -- "$migrations" | grep -v '^A' | tr '\t' ' ' | paste -sd ',' - || true)"
if [ -n "$changed" ]; then
  echo "::error::Released migrations must never change. Changed since $previous: $changed" >&2
  exit 1
fi
echo "No migration released in $previous changed"
