#!/usr/bin/env bash
set -euo pipefail

buf="${BUF:-proto/node_modules/.bin/buf}"
version="$(sed -n 's/^modl\.version=//p' gradle.properties)"
previous="$("$(dirname "$0")/previous-line-tag.sh" "$version")"
if [ -z "$previous" ]; then
  echo "No earlier release of the line of $version, so the wire contract is not frozen yet"
  exit 0
fi
[ -x "$buf" ] || { echo "::error::$buf is missing; run npm ci in proto/" >&2; exit 1; }
repository="$(cd "$(git rev-parse --git-common-dir)" && pwd)"
"$buf" breaking proto --against "$repository#tag=$previous,subdir=proto" \
  || { echo "::error::proto/ breaks the wire or JSON contract of $previous; that needs a new MAJOR.MINOR" >&2; exit 1; }
echo "proto/ keeps the wire and JSON contract of $previous"
