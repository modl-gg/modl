#!/usr/bin/env bash
set -euo pipefail

: "${TAG:?}" "${GITHUB_OUTPUT:?}"
keys_file="libs/update-protocol/src/main/resources/gg/modl/update/release-keys.txt"

fail() {
  echo "::error::$1" >&2
  exit 1
}

version="$(sed -n 's/^modl\.version=//p' gradle.properties)"
parsed="$(.github/scripts/release-version.sh "$version")" || fail "modl.version '$version' is not MAJOR.MINOR.PATCH[-pre]"
read -r major line prerelease <<< "$parsed"
[ "$TAG" = "v$version" ] || fail "Tag $TAG does not match modl.version $version (expected v$version)"
[ -f "releases/$version.properties" ] || fail "releases/$version.properties is missing: every release states its policy there"

git merge-base --is-ancestor "$(git rev-parse HEAD)" origin/main || fail "The tagged commit is not on main"
main_version="$(git show origin/main:gradle.properties | sed -n 's/^modl\.version=//p')"
if [ "$main_version" != "$version" ]; then
  read -r _ _ main_prerelease <<< "$(.github/scripts/release-version.sh "$main_version")" \
    || fail "main carries modl.version '$main_version', which is not MAJOR.MINOR.PATCH[-pre]"
  [ "$main_prerelease" = true ] \
    || fail "main carries modl.version $main_version: main may only carry $version or a prerelease, so no build of main carries an unreleased stable version"
fi
.github/scripts/unpublished-version.sh "$version"

key_count="$(grep -v '^#' "$keys_file" | grep -c . || true)"
distinct="$(grep -v '^#' "$keys_file" | grep . | sort -u | wc -l | tr -d ' ')"
[ "$key_count" = 2 ] && [ "$distinct" = 2 ] || fail "$keys_file must list exactly two distinct release keys, found $key_count"
while read -r key; do
  printf '%s' "$key" | base64 -d > "$RUNNER_TEMP/key.der" 2>/dev/null || fail "A release key is not base64"
  openssl pkey -pubin -inform DER -in "$RUNNER_TEMP/key.der" -noout 2>/dev/null || fail "A release key is not a public key"
done < <(grep -v '^#' "$keys_file" | grep .)

compose_tag="$(sed -n 's/.*ghcr\.io\/modl-gg\/modl:\${MODL_IMAGE_TAG:-\([^}]*\)}.*/\1/p' docker-compose.yml)"
[ "$compose_tag" = "$line" ] || fail "docker-compose.yml defaults to image tag '$compose_tag'; it must be $line"

.github/scripts/released-migrations.sh "$TAG"
.github/scripts/frozen-surfaces.sh
.github/scripts/proto-breaking.sh

published="$(gh release list --limit 200 --json tagName,isDraft,isPrerelease --jq '.[] | select(.isDraft | not) | "\(.tagName | ltrimstr("v")) \(.isPrerelease)"')"
releases="$(awk '$2 == "false" { print $1 }' <<< "$published")"
prereleases="$(awk '$2 == "true" { print $1 }' <<< "$published")"
newest_of() {
  { printf '%s\n' "$1" | grep -E "$2" || true; echo "$version"; } | grep . | sort -V | tail -n 1
}
line_pattern="^${line//./\\.}\\.[0-9]+"
make_latest=false
move_minor=false
move_major=false
if [ "$prerelease" = false ]; then
  [ "$(newest_of "$releases" '^[0-9]+\.[0-9]+\.[0-9]+$')" = "$version" ] && make_latest=true
  [ "$(newest_of "$releases" "${line_pattern}$")" = "$version" ] && move_minor=true
  [ "$(newest_of "$releases" "^${major}\\.[0-9]+\\.[0-9]+$")" = "$version" ] && move_major=true
elif ! grep -qE "${line_pattern}$" <<< "$releases"; then
  [ "$(newest_of "$prereleases" "${line_pattern}-")" = "$version" ] && move_minor=true
fi

{
  echo "version=$version"
  echo "line=$line"
  echo "major=$major"
  echo "prerelease=$prerelease"
  echo "make_latest=$make_latest"
  echo "move_minor=$move_minor"
  echo "move_major=$move_major"
} >> "$GITHUB_OUTPUT"
