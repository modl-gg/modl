#!/usr/bin/env bash
set -euo pipefail

property() {
  sed -n "s/^$2=//p" "$1" | tr -d '[:space:]'
}

toolchain="$(property gradle.properties 'modl\.serverJava')"
gradle="$(property gradle/gradle-daemon-jvm.properties toolchainVersion)"
[[ "$toolchain" =~ ^[0-9]+$ ]] || { echo "::error::gradle.properties has no numeric modl.serverJava" >&2; exit 1; }
[[ "$gradle" =~ ^[0-9]+$ ]] || { echo "::error::gradle/gradle-daemon-jvm.properties has no numeric toolchainVersion" >&2; exit 1; }
echo "toolchain=$toolchain"
echo "gradle=$gradle"
