#!/usr/bin/env bash
set -euo pipefail

: "${ENVELOPE:?}" "${MANIFEST:?}" "${KEYS_FILE:?}" "${DIST_DIR:?}" "${VERSION:?}" "${IMAGE_JARS:?}" "${IMAGE_DIGEST:?}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

fail() {
  echo "::error::$1" >&2
  exit 1
}

./gradlew --quiet verifyReleaseEnvelope -Pmodl.releaseEnvelope="$ENVELOPE" -Pmodl.releaseManifestFile="$MANIFEST" -Pmodl.releaseTrustedKeys="$KEYS_FILE" \
  -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseImageJars="$IMAGE_JARS" -Pmodl.releaseImageDigest="$IMAGE_DIGEST" \
  || fail "The signed release does not verify against the release keys, the reviewed manifest, the artifacts, and the image"

embedded="$DIST_DIR/modl-embedded-$VERSION.zip"
check_pin() {
  local jar="$1" label="$2" pin
  pin="$(unzip -p "$jar" modl-server/payload.txt 2>/dev/null || true)"
  pin_field() {
    sed -n "s/^$1 //p" <<< "$pin"
  }
  [ "$(head -n 1 <<< "$pin")" = "modl-embedded-payload 1" ] || fail "The $label jar has no embedded payload pin"
  [ "$(pin_field version)" = "$VERSION" ] && [ "$(pin_field sha256)" = "$(sha256sum "$embedded" | cut -d' ' -f1)" ] \
    && [ "$(pin_field size)" = "$(stat -c %s "$embedded")" ] \
    || fail "The $label jar does not pin modl-embedded-$VERSION.zip, so its first embedded start would refuse the release"
}
check_pin "$DIST_DIR/modl-$VERSION.jar" plugin
mods=(fabric:Fabric neoforge:NeoForge forge:Forge)
for mod in "${mods[@]}"; do
  check_pin "$DIST_DIR/modl-${mod%%:*}-$VERSION.jar" "${mod#*:} mod"
done

keys_in() {
  unzip -p "$1" "$2" 2>/dev/null || true
}
nested_keys() {
  local archive="$1" pattern="$2" entry
  entry="$(unzip -Z1 "$archive" | grep -E "$pattern" | head -n 1)"
  [ -n "$entry" ] || fail "$archive has no update-protocol library"
  unzip -p "$archive" "$entry" > "$work/nested.jar"
  keys_in "$work/nested.jar" gg/modl/update/release-keys.txt
}
expected="$(cat "$KEYS_FILE")"
[ "$(keys_in "$DIST_DIR/modl-$VERSION.jar" gg/modl/update/release-keys.txt)" = "$expected" ] || fail "The plugin jar carries other keys"
for mod in "${mods[@]}"; do
  [ "$(keys_in "$DIST_DIR/modl-${mod%%:*}-$VERSION.jar" gg/modl/update/release-keys.txt)" = "$expected" ] || fail "The ${mod#*:} mod jar carries other keys"
done
server_keys="$(nested_keys "$DIST_DIR/modl-server-$VERSION.jar" '^BOOT-INF/lib/update-protocol-.*\.jar$')"
[ "$server_keys" = "$expected" ] || fail "The server jar carries other keys"
embedded_keys="$(nested_keys "$DIST_DIR/modl-embedded-$VERSION.zip" '^lib/update-protocol-.*\.jar$')"
[ "$embedded_keys" = "$expected" ] || fail "The embedded payload carries other keys"
echo "The release of modl $VERSION verifies, and every artifact pins its payload and carries the committed release keys"
