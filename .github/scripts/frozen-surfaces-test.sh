#!/usr/bin/env bash
set -euo pipefail

scripts="$(cd "$(dirname "$0")" && pwd)"
repo="$(mktemp -d)"
trap 'rm -rf "$repo"' EXIT
failures=0

git_quiet() {
  git -C "$repo" -c user.name=test -c user.email=test@example.invalid -c commit.gpgSign=false -c tag.gpgSign=false -c core.hooksPath=/dev/null "$@" > /dev/null
}

release() {
  printf 'modl.version=%s\n' "$1" > "$repo/gradle.properties"
}

commit() {
  git_quiet add -A
  git_quiet commit --allow-empty -m "$1"
}

expect() {
  local outcome="$1" name="$2" output
  if output="$(cd "$repo" && .github/scripts/frozen-surfaces.sh surfaces.txt 2>&1)"; then
    actual=pass
  else
    actual=fail
  fi
  if [ "$actual" = "$outcome" ]; then
    echo "ok: $name"
  else
    echo "FAILED: $name (expected $outcome, got $actual)"
    sed 's/^/  /' <<< "$output"
    failures=$((failures + 1))
  fi
}

git_quiet init -b main
mkdir -p "$repo/.github/scripts"
cp "$scripts/frozen-surfaces.sh" "$scripts/previous-line-tag.sh" "$repo/.github/scripts/"
printf 'contract.txt\nprotocol.txt\nstate.txt\n' > "$repo/surfaces.txt"
printf 'header 1\nkey a text\nkey b flag\n' > "$repo/contract.txt"
printf 'exit 75\n' > "$repo/protocol.txt"
printf 'state.json a text\nstate.json b flag\nstate.json requires a\n' > "$repo/state.txt"
release 3.0.0-rc.1
commit "first release"
expect pass "a line without an earlier release freezes nothing"

git_quiet tag v3.0.0-rc.1
expect pass "the release of the version being tagged is not its own previous release"

release 3.0.0-rc.2
printf 'header 1\nkey a text\nkey b flag\nkey c number\n' > "$repo/contract.txt"
printf 'added later\n' > "$repo/later.txt"
printf 'later.txt\n' >> "$repo/surfaces.txt"
commit "add lines"
expect pass "added lines and a new fixture pass"

printf 'key b flag\nkey c number\nheader 1\nkey a text\n\n' > "$repo/contract.txt"
expect pass "reordered lines and blank lines pass"

printf 'header 1\nkey b flag\n' > "$repo/contract.txt"
expect fail "a removed line fails"

printf 'header 1\nkey a number\nkey b flag\n' > "$repo/contract.txt"
expect fail "a changed line fails"

git -C "$repo" checkout -q -- contract.txt
printf 'state.json a text\nstate.json b flag\nstate.json requires a b\n' > "$repo/state.txt"
expect fail "an optional field that becomes required fails"

printf 'state.json a text\nstate.json b flag\nstate.json c text\nstate.json requires a c\n' > "$repo/state.txt"
expect fail "a new required field fails"

printf 'state.json a text\nstate.json b flag\nstate.json c text\nstate.json requires a\n' > "$repo/state.txt"
expect pass "a new optional field passes"

printf 'state.json a text\nstate.json b flag\nstate.json requires\n' > "$repo/state.txt"
expect pass "a required field that becomes optional passes"

printf 'state.json a text\nstate.json b flag\nother.json requires z\n' > "$repo/state.txt"
expect pass "a requires line of a new file passes"

git -C "$repo" checkout -q -- state.txt
rm "$repo/protocol.txt"
expect fail "a removed fixture fails"

git -C "$repo" checkout -q -- protocol.txt
printf 'missing.txt\n' >> "$repo/surfaces.txt"
expect fail "a listed fixture that does not exist fails"
git -C "$repo" checkout -q -- surfaces.txt

git -C "$repo" checkout -q -- protocol.txt
commit "keep everything"
git_quiet tag v3.0.0-rc.2
printf 'header 1\nkey a text\nkey b flag\n' > "$repo/contract.txt"
release 3.0.0
expect fail "the newest earlier release of the line is the reference"

release 3.1.0
printf 'header 2\n' > "$repo/contract.txt"
expect pass "a new MAJOR.MINOR may change every surface"

git -C "$repo" checkout -q -- .
git_quiet checkout -q -b side
release 3.0.5
printf 'side only\n' >> "$repo/contract.txt"
commit "side release"
git_quiet tag v3.0.5
git_quiet checkout -q main
printf 'header 1\nkey a text\nkey b flag\nkey c number\n' > "$repo/contract.txt"
release 3.0.6
expect pass "a release that is not an ancestor is not the reference"

[ "$failures" = 0 ] || { echo "$failures frozen surface case(s) failed"; exit 1; }
echo "frozen-surfaces.sh passes every case"
