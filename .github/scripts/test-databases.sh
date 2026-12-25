#!/usr/bin/env bash
set -euo pipefail

list="${1:-backend/src/test/resources/gg/modl/backend/support/sql/external-databases.txt}"
databases="$(jq -cRn '[inputs | select(test("\\S")) | [splits("\\s+")] | select(length == 3) // error("a line needs a name, a task suffix, and an image") | {name: .[0], suffix: .[1]}]' "$list")" \
  || { echo "::error::$list does not list the test databases" >&2; exit 1; }
[ "$databases" != "[]" ] || { echo "::error::$list names no test database" >&2; exit 1; }
echo "databases=$databases"
