#!/usr/bin/env bash
set -euo pipefail

directory="${1:?Usage: redact-backend-logs.sh <directory>}"
shopt -s nullglob
logs=("$directory"/backend*.log)
[ "${#logs[@]}" -gt 0 ] || exit 0

for log in "${logs[@]}"; do
  redacted="$(mktemp)"
  sed -E -e 's/([Cc]ode( for [^:]+)?: ).*/\1[redacted]/' \
    -e 's#(https?://[^ ]*/)[A-Za-z0-9_-]{16,}#\1[redacted]#g' \
    -e 's/(token=)[^& ]+/\1[redacted]/g' "$log" > "$redacted"
  mv "$redacted" "$log"
done
for log in "${logs[@]}"; do
  echo "::group::The end of $log"
  tail -n 200 "$log"
  echo "::endgroup::"
done
