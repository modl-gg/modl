#!/usr/bin/env bash
set -euo pipefail

: "${DIST_DIR:?}"
.github/scripts/release-version.sh --check-fixture
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
digest="sha256:$(printf '%064d' 0)"
umask 077

openssl genpkey -algorithm ed25519 -out "$work/key.pem"
openssl genpkey -algorithm ed25519 -out "$work/recovery.pem"
{
  echo "signing $(openssl pkey -in "$work/key.pem" -pubout -outform DER | base64 -w0)"
  echo "recovery $(openssl pkey -in "$work/recovery.pem" -pubout -outform DER | base64 -w0)"
} > "$work/keys.txt"

without_revocations() {
  sed '/^[[:space:]]*revokedKeys[[:space:]]*=/d' "$1"
}

written_lines() {
  grep '[^[:space:]]' "$1" || true
}

version="$(sed -n 's/^modl\.version=//p' gradle.properties)"
revoked="0123456789abcdef"
without_revocations "releases/$version.properties" > "$work/policy.properties"
{ cat "$work/policy.properties"; echo; echo "revokedKeys=$revoked"; } > "$work/recovery.properties"
without_revocations "$work/recovery.properties" > "$work/stripped-recovery.properties"
[ "$(written_lines "$work/stripped-recovery.properties")" = "$(written_lines "$work/policy.properties")" ] \
  || { echo "::error::Taking the revoked keys out of a release policy changes the rest of it"; exit 1; }

./gradlew --quiet releaseManifest -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseManifestFile="$work/manifest.json" \
  -Pmodl.releasePolicy="$work/policy.properties" -Pmodl.releaseCommit="$(git rev-parse HEAD)" -Pmodl.releasePublishedAt=2026-01-01T00:00:00Z \
  -Pmodl.releaseImageRepository=ghcr.io/modl-gg/modl -Pmodl.releaseImageDigest="$digest"

signing_step="$(.github/scripts/workflow-step.sh .github/workflows/release.yml "Sign the manifest")"
envelope_step="$(.github/scripts/workflow-step.sh .github/workflows/release.yml "Write the release envelope")"

sign() {
  local step="$work/signing-step"
  mkdir -p "$step/runner-temp"
  cp "$1" "$step/manifest.json"
  (cd "$step" && SIGNING_KEY="$(cat "$work/key.pem")" MANIFEST_SHA256="$(sha256sum manifest.json | cut -d' ' -f1)" \
    RUNNER_TEMP="$step/runner-temp" bash --noprofile --norc -eo pipefail -c "$signing_step")
  cp "$step/signatures.txt" "$2"
}

assemble() {
  MANIFEST="$1" SIGNATURES="$2" ENVELOPE="$3" KEYS_FILE="$work/keys.txt" bash --noprofile --norc -eo pipefail -c "$envelope_step"
}

verify() {
  ./gradlew --quiet verifyReleaseEnvelope -Pmodl.releaseEnvelope="$1" -Pmodl.releaseManifestFile="$2" \
    -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseTrustedKeys="$work/keys.txt" -Pmodl.releaseImageDigest="$digest"
}

sign "$work/manifest.json" "$work/signatures.txt"
assemble "$work/manifest.json" "$work/signatures.txt" "$work/modl-release.json"
verify "$work/modl-release.json" "$work/manifest.json" || { echo "::error::A freshly signed manifest does not verify"; exit 1; }

jq -c '.version = "9.9.9"' "$work/manifest.json" | tr -d '\n' > "$work/tampered.json"
jq --arg payload "$(base64 -w0 < "$work/tampered.json")" '.payload = $payload' "$work/modl-release.json" > "$work/tampered-release.json"
if verify "$work/tampered-release.json" "$work/tampered.json" > "$work/tampered.log" 2>&1; then
  echo "::error::A tampered manifest verified"
  exit 1
fi
grep -q "The release signature is not valid" "$work/tampered.log" || { cat "$work/tampered.log"; echo "::error::A tampered manifest failed for another reason"; exit 1; }

./gradlew --quiet releaseManifest -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseManifestFile="$work/recovery-manifest.json" \
  -Pmodl.releasePolicy="$work/recovery.properties" -Pmodl.releaseCommit="$(git rev-parse HEAD)" \
  -Pmodl.releasePublishedAt=2026-01-01T00:00:00Z -Pmodl.releaseImageRepository=ghcr.io/modl-gg/modl -Pmodl.releaseImageDigest="$digest"
sign "$work/recovery-manifest.json" "$work/recovery-signatures.txt"
recovery_step="$(.github/scripts/workflow-step.sh .github/workflows/release.yml "Add the recovery signature")"

add_recovery_signature() {
  local step="$work/recovery-step"
  mkdir -p "$step"
  ln -sfn "$PWD" "$step/source"
  cp "$work/recovery-manifest.json" "$step/manifest.json"
  cp "$work/recovery-signatures.txt" "$step/signatures.txt"
  (cd "$step" && SIGNATURES=signatures.txt MANIFEST=manifest.json KEYS_FILE="$work/keys.txt" RECOVERY_SIGNATURE="$1" \
    bash --noprofile --norc -eo pipefail -c "$recovery_step") || return 1
  cp "$step/signatures.txt" "$work/recovery-signatures.txt"
}

if add_recovery_signature "" > "$work/unsigned-recovery.log" 2>&1; then
  echo "::error::A release that revokes a key went out without a recovery signature"
  exit 1
fi
grep -q "counts only with a recovery signature" "$work/unsigned-recovery.log" \
  || { cat "$work/unsigned-recovery.log"; echo "::error::A release without its recovery signature failed for another reason"; exit 1; }
recovery_id="$(openssl pkey -in "$work/recovery.pem" -pubout -outform DER | sha256sum | cut -c1-16)"
recovery_signature="$(openssl pkeyutl -sign -rawin -inkey "$work/recovery.pem" -in "$work/recovery-manifest.json" | base64 -w0)"
add_recovery_signature "$recovery_id $recovery_signature"
assemble "$work/recovery-manifest.json" "$work/recovery-signatures.txt" "$work/recovery-release.json"
verify "$work/recovery-release.json" "$work/recovery-manifest.json" > "$work/recovery.log" \
  || { cat "$work/recovery.log"; echo "::error::A recovery release signed by the recovery key does not verify"; exit 1; }
grep -q "(recovery), revokes $revoked" "$work/recovery.log" \
  || { cat "$work/recovery.log"; echo "::error::verifyReleaseEnvelope did not report the recovery signature and the revocation"; exit 1; }
echo "releaseManifest writes a manifest that the release workflow's signing step signs, releaseEnvelope assembles, and verifyReleaseEnvelope verifies, a tampered one is refused, and a recovery release verifies only with its recovery signature"
