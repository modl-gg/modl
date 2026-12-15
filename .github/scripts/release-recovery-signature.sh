#!/usr/bin/env bash
set -euo pipefail

: "${ENVELOPE:?}" "${MANIFEST:?}" "${KEYS_FILE:?}"
recovery="${RECOVERY_SIGNATURE:-}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

fail() {
  echo "::error::$1" >&2
  exit 1
}

revoked="$(jq -r '(.revokedKeys // []) | join(", ")' "$MANIFEST")"
signer="$(jq -r '.keyId' "$ENVELOPE")"
if jq -e --arg signer "$signer" '(.revokedKeys // []) | index($signer)' "$MANIFEST" > /dev/null; then
  fail "This release is signed by $signer, which it revokes: put the new signing key into MODL_RELEASE_SIGNING_KEY and re-run the failed jobs"
fi
if [ -z "$recovery" ]; then
  [ -z "$revoked" ] || fail "This release revokes $revoked, which counts only with a recovery signature: sign manifest.json of the modl-manifest artifact with an offline recovery key, set the release-signing environment variable MODL_RELEASE_RECOVERY_SIGNATURE to \"<key id> <base64 signature>\", and re-run the failed jobs"
  exit 0
fi

read -r key_id signature extra <<< "$recovery"
[[ "$key_id" =~ ^[0-9a-f]{16}$ ]] && [ -n "${signature:-}" ] && [ -z "${extra:-}" ] \
  || fail "MODL_RELEASE_RECOVERY_SIGNATURE is not \"<key id> <base64 signature>\""
printf '%s' "$signature" | base64 -d > "$work/signature" 2>/dev/null \
  || fail "MODL_RELEASE_RECOVERY_SIGNATURE does not carry a base64 signature"

found=false
while read -r role key; do
  [ "$role" = recovery ] || continue
  printf '%s' "$key" | base64 -d > "$work/key.der"
  if [ "$(sha256sum "$work/key.der" | cut -c1-16)" = "$key_id" ]; then
    found=true
    break
  fi
done < "$KEYS_FILE"
[ "$found" = true ] || fail "$key_id is not a recovery key of $KEYS_FILE"
openssl pkeyutl -verify -pubin -keyform DER -inkey "$work/key.der" -rawin -in "$MANIFEST" -sigfile "$work/signature" > /dev/null 2>&1 \
  || fail "MODL_RELEASE_RECOVERY_SIGNATURE is not a signature of this release's manifest.json by $key_id; sign the manifest.json of this run and set the variable again, or delete the variable"

jq --arg keyId "$key_id" --arg signature "$signature" \
  '.signatures = ((.signatures // []) + [{keyId: .keyId, algorithm: "Ed25519", signature: .signature}, {keyId: $keyId, algorithm: "Ed25519", signature: $signature}])
   | .keyId = $keyId | .signature = $signature' "$ENVELOPE" > "$work/envelope.json"
cp "$work/envelope.json" "$ENVELOPE"
echo "Added the recovery signature of $key_id"
