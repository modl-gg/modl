#!/usr/bin/env bash
set -euo pipefail

for name in JAVA PANEL SQL IMAGE HARNESS WIKI PROTO PULL_REQUEST IMAGE_CHECK TESTED; do
  case "${!name:-}" in
    true | false) ;;
    *) echo "::error::$name must be true or false, not '${!name:-}'" >&2; exit 1 ;;
  esac
done

if [ "$TESTED" = true ]; then
  echo 'jobs=["dist"]'
  exit 0
fi

any() {
  local value
  for value in "$@"; do
    [ "$value" != true ] || return 0
  done
  return 1
}

jobs=()
if any "$JAVA"; then jobs+=(java backend-tests mods); fi
if any "$PANEL" "$WIKI"; then jobs+=(panel); fi
if any "$PROTO"; then jobs+=(proto); fi
if any "$HARNESS" "$WIKI"; then jobs+=(harness); fi
if any "$IMAGE" && any "$IMAGE_CHECK"; then jobs+=(docker); fi

if [ "$PULL_REQUEST" = false ]; then
  if any "$SQL"; then jobs+=(dialects); fi
  if any "$JAVA"; then jobs+=(release-selftest); fi
  if any "$JAVA" "$HARNESS"; then jobs+=(fabric-loader); fi
  if any "$JAVA" "$PANEL" "$HARNESS"; then jobs+=(dist scenarios panel-e2e); fi
fi

if [ "${#jobs[@]}" -eq 0 ]; then
  echo "jobs=[]"
else
  echo "jobs=$(jq -cn '$ARGS.positional' --args "${jobs[@]}")"
fi
