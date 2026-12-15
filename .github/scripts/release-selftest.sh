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

./gradlew --quiet releaseManifest -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseManifestFile="$work/manifest.json" \
  -Pmodl.releaseCommit="$(git rev-parse HEAD)" -Pmodl.releasePublishedAt=2026-01-01T00:00:00Z \
  -Pmodl.releaseImageRepository=ghcr.io/modl-gg/modl -Pmodl.releaseImageDigest="$digest"

signing_step="$(.github/scripts/workflow-step.sh .github/workflows/release.yml "Sign the manifest")"

sign() {
  local step="$work/signing-step"
  mkdir -p "$step/runner-temp"
  cp "$1" "$step/manifest.json"
  (cd "$step" && SIGNING_KEY="$(cat "$work/key.pem")" MANIFEST_SHA256="$(sha256sum manifest.json | cut -d' ' -f1)" \
    RUNNER_TEMP="$step/runner-temp" bash --noprofile --norc -eo pipefail -c "$signing_step")
  cp "$step/modl-release.json" "$2"
}

verify() {
  ./gradlew --quiet verifyReleaseEnvelope -Pmodl.releaseEnvelope="$1" -Pmodl.releaseManifestFile="$2" \
    -Pmodl.releaseArtifacts="$DIST_DIR" -Pmodl.releaseKeysFile="$work/keys.txt" -Pmodl.releaseImageDigest="$digest"
}

sign "$work/manifest.json" "$work/modl-release.json"
verify "$work/modl-release.json" "$work/manifest.json" || { echo "::error::A freshly signed manifest does not verify"; exit 1; }

jq -c '.version = "9.9.9"' "$work/manifest.json" | tr -d '\n' > "$work/tampered.json"
jq --arg payload "$(base64 -w0 "$work/tampered.json")" '.payload = $payload' "$work/modl-release.json" > "$work/tampered-release.json"
if verify "$work/tampered-release.json" "$work/tampered.json" > "$work/tampered.log" 2>&1; then
  echo "::error::A tampered manifest verified"
  exit 1
fi
grep -q "The release signature is not valid" "$work/tampered.log" || { cat "$work/tampered.log"; echo "::error::A tampered manifest failed for another reason"; exit 1; }
echo "releaseManifest writes a manifest that the release workflow's signing step signs and verifyReleaseEnvelope verifies, and a tampered one is refused"
