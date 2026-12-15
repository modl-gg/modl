#!/usr/bin/env bash
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/release-recovery-signature.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

public_key() {
  openssl pkey -in "$1" -pubout -outform DER | base64 | tr -d '\n'
}

key_id() {
  openssl pkey -in "$1" -pubout -outform DER | sha256sum | cut -c1-16
}

sign() {
  openssl pkeyutl -sign -rawin -inkey "$1" -in "$2" | base64 | tr -d '\n'
}

openssl genpkey -algorithm ed25519 -out "$work/signing.pem" 2> /dev/null
openssl genpkey -algorithm ed25519 -out "$work/recovery.pem" 2> /dev/null
openssl genpkey -algorithm ed25519 -out "$work/stranger.pem" 2> /dev/null
printf 'signing %s\nrecovery %s\n' "$(public_key "$work/signing.pem")" "$(public_key "$work/recovery.pem")" > "$work/keys.txt"
signing_id="$(key_id "$work/signing.pem")"
recovery_id="$(key_id "$work/recovery.pem")"
stolen_id="0123456789abcdef"

reset() {
  printf '%s\n' "$1" > "$work/manifest.json"
  jq -n --arg keyId "$2" '{format: 1, keyId: $keyId, payload: "e30=", signature: "c2ln"}' > "$work/modl-release.json"
  cp "$work/modl-release.json" "$work/before.json"
}

run() {
  ENVELOPE="$work/modl-release.json" MANIFEST="$work/manifest.json" KEYS_FILE="$work/keys.txt" RECOVERY_SIGNATURE="$1" \
    "$script" > "$work/out.log" 2>&1
}

check() {
  if [ "$1" = true ]; then
    echo "ok: $2"
  else
    echo "FAIL: $2"
    cat "$work/out.log"
    failures=$((failures + 1))
  fi
}

refuses() {
  local signature="$1" expected="$2" name="$3"
  if run "$signature"; then
    check false "$name"
  else
    check "$(grep -q -- "$expected" "$work/out.log" && cmp -s "$work/modl-release.json" "$work/before.json" && echo true || echo false)" "$name"
  fi
}

normal='{"version":"3.0.1"}'
recovering="{\"version\":\"3.0.1\",\"revokedKeys\":[\"$stolen_id\"]}"

reset "$normal" "$signing_id"
check "$(run "" && cmp -s "$work/modl-release.json" "$work/before.json" && echo true || echo false)" \
  "a release without revocations needs no recovery signature and keeps its envelope"

reset "$recovering" "$signing_id"
refuses "" "revokes $stolen_id, which counts only with a recovery signature" "a revoking release needs a recovery signature"

reset "$recovering" "$stolen_id"
refuses "" "signed by $stolen_id, which it revokes" "a release signed by the key it revokes is refused"

reset "$recovering" "$signing_id"
signature="$(sign "$work/recovery.pem" "$work/manifest.json")"
run "$recovery_id $signature" || true
check "$(jq -e --arg recovery "$recovery_id" --arg signing "$signing_id" --arg signature "$signature" \
  '.keyId == $recovery and .signature == $signature
   and .signatures == [{keyId: $signing, algorithm: "Ed25519", signature: "c2ln"}, {keyId: $recovery, algorithm: "Ed25519", signature: $signature}]' \
  "$work/modl-release.json" > /dev/null && echo true || echo false)" \
  "the recovery signature becomes the legacy pair and the signing signature joins the list"

printf '{"version":"3.0.0"}\n' > "$work/stale.json"
reset "$recovering" "$signing_id"
refuses "$recovery_id $(sign "$work/recovery.pem" "$work/stale.json")" "is not a signature of this release's manifest.json" \
  "a signature of another manifest is refused"

reset "$recovering" "$signing_id"
refuses "$(key_id "$work/stranger.pem") $(sign "$work/stranger.pem" "$work/manifest.json")" "is not a recovery key" \
  "a key that is not a listed recovery key is refused"

reset "$recovering" "$signing_id"
refuses "$signing_id $(sign "$work/signing.pem" "$work/manifest.json")" "is not a recovery key" "the signing key is not a recovery key"

for malformed in "$recovery_id" "ABCDEF0123456789 $signature" "$recovery_id $signature extra" "$recovery_id not*base64"; do
  reset "$recovering" "$signing_id"
  refuses "$malformed" "MODL_RELEASE_RECOVERY_SIGNATURE" "refuses \"${malformed:0:40}\""
done

[ "$failures" = 0 ] || { echo "$failures release recovery signature checks failed"; exit 1; }
