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
  [ "$(head -n 1 <<< "$pin")" = "modl-embedded-payload 1" ] || fail "$label has no embedded payload pin"
  [ "$(pin_field version)" = "$VERSION" ] && [ "$(pin_field sha256)" = "$(sha256sum "$embedded" | cut -d' ' -f1)" ] \
    && [ "$(pin_field size)" = "$(stat -c %s "$embedded")" ] \
    || fail "$label does not pin modl-embedded-$VERSION.zip, so its first embedded start would refuse the release"
}
artifacts="$("$(dirname "$0")/release-artifacts.sh" "$ENVELOPE")"
host_jars=()
while read -r file; do
  if [[ "$file" == *.jar && "$file" != modl-server-* ]]; then host_jars+=("$file"); fi
done <<< "$artifacts"
[ "${#host_jars[@]}" -gt 0 ] || fail "The signed release lists no plugin or mod jar"
for jar in "${host_jars[@]}"; do
  check_pin "$DIST_DIR/$jar" "$jar"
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
for jar in "${host_jars[@]}"; do
  [ "$(keys_in "$DIST_DIR/$jar" gg/modl/update/release-keys.txt)" = "$expected" ] || fail "$jar carries other keys"
done
server_keys="$(nested_keys "$DIST_DIR/modl-server-$VERSION.jar" '^BOOT-INF/lib/update-protocol-.*\.jar$')"
[ "$server_keys" = "$expected" ] || fail "The server jar carries other keys"
embedded_keys="$(nested_keys "$DIST_DIR/modl-embedded-$VERSION.zip" '^lib/update-protocol-.*\.jar$')"
[ "$embedded_keys" = "$expected" ] || fail "The embedded payload carries other keys"
echo "The release of modl $VERSION verifies, and every artifact pins its payload and carries the committed release keys"
