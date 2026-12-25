#!/usr/bin/env bash
set -euo pipefail

: "${SCOPE:?}" "${SAVES:?}" "${VERSIONS:?}"
case "$SCOPE" in
  java | backend | mods) ;;
  *) echo "::error::The Gradle cache scope must be java, backend, or mods, not '$SCOPE'" >&2; exit 1 ;;
esac

prefix="gradle-downloads-$SCOPE-"
fallback="$prefix"
[ "$SAVES" != true ] || fallback=""

echo "saves=$SAVES"
echo "key=$prefix$VERSIONS"
echo "fallback=$fallback"
cat <<'PATHS'
paths<<END_OF_PATHS
~/.gradle/wrapper
~/.gradle/caches/modules-2
~/.gradle/caches/[0-9]*.*
~/.gradle/caches/jars-*
~/.gradle/caches/fabric-loom
~/.gradle/caches/neoformruntime/artifacts
~/.gradle/caches/neoformruntime/intermediate_results
END_OF_PATHS
PATHS
