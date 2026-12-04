#!/usr/bin/env bash
set -euo pipefail

pattern='^(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})(-([0-9A-Za-z.]{1,32}))?$'
fixture="libs/update-protocol/src/test/resources/gg/modl/update/release-versions.txt"

parse() {
  [[ "$1" =~ $pattern ]] || return 1
  local major="${BASH_REMATCH[1]}" minor="${BASH_REMATCH[2]}" suffix="${BASH_REMATCH[4]}" prerelease="${BASH_REMATCH[5]}"
  if [ -n "$suffix" ] && grep -Eq '(^|\.)(\.|$)|(^|\.)0[0-9]+(\.|$)' <<< "$prerelease"; then
    return 1
  fi
  if [ -n "$suffix" ]; then
    echo "$major $major.$minor true"
  else
    echo "$major $major.$minor false"
  fi
}

check_fixture() {
  local expectation version outcome failures=0
  while read -r expectation version; do
    [ -n "$expectation" ] || continue
    if parse "$version" > /dev/null; then
      outcome=accept
    else
      outcome=refuse
    fi
    if [ "$outcome" != "$expectation" ]; then
      echo "::error::release-version.sh would $outcome $version, but $fixture expects $expectation" >&2
      failures=$((failures + 1))
    fi
  done < "$fixture"
  [ "$failures" = 0 ] || exit 1
  echo "release-version.sh follows $fixture"
}

case "${1:?Usage: release-version.sh <version> | --check-fixture}" in
  --check-fixture)
    check_fixture
    ;;
  *)
    parse "$1"
    ;;
esac
