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
state() {
  printf '%s\n' "$@" > "$repo/state.txt"
}

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json . a' 'requires state.json c x'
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
state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json . a b' 'requires state.json c x'
expect fail "an optional field that becomes required fails"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' 'state.json d text' \
  'requires state.json . a d' 'requires state.json c x'
expect fail "a new required field fails"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' 'state.json d text' \
  'requires state.json . a' 'requires state.json c x'
expect pass "a new optional field passes"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json .' 'requires state.json c'
expect pass "a required field that becomes optional passes"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'state.json e object' 'state.json e.at text' 'requires state.json . a' 'requires state.json c x' 'requires state.json e at'
expect pass "a new optional object with required children passes"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json . a' 'requires state.json c x y'
expect fail "an optional child of an existing object that becomes required fails"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json . a c' 'requires state.json c x'
expect fail "an optional object that becomes required fails"

state 'state.json a text' 'state.json b flag' 'state.json c object' 'state.json c.x text' 'state.json c.y text' \
  'requires state.json . a' 'requires state.json c x' 'requires other.json . z'
expect pass "a requires line of a new file passes"

git -C "$repo" checkout -q -- state.txt
rm "$repo/protocol.txt"
expect fail "a removed fixture fails"

git -C "$repo" checkout -q -- protocol.txt
printf 'missing.txt\n' >> "$repo/surfaces.txt"
expect fail "a listed fixture that does not exist fails"
git -C "$repo" checkout -q -- surfaces.txt

printf 'contract.txt\nstate.txt\nlater.txt\n' > "$repo/surfaces.txt"
expect fail "a line removed from the list fails"
git -C "$repo" checkout -q -- surfaces.txt

rm "$repo/protocol.txt"
printf 'exit 76\n' > "$repo/moved.txt"
printf 'contract.txt\nmoved.txt\nstate.txt\nlater.txt\n' > "$repo/surfaces.txt"
expect fail "a renamed fixture with an updated line fails"
rm "$repo/moved.txt"
git -C "$repo" checkout -q -- surfaces.txt protocol.txt

printf 'contract.txt\nstate.txt\nlater.txt\nprotocol.txt' > "$repo/surfaces.txt"
expect pass "a last line without a newline is read"
printf 'exit 76\n' > "$repo/protocol.txt"
expect fail "a changed fixture on a last line without a newline fails"
git -C "$repo" checkout -q -- surfaces.txt protocol.txt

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

rm "$repo/surfaces.txt"
release 4.0.0
commit "a release without a list"
git_quiet tag v4.0.0
printf 'contract.txt\nprotocol.txt\nstate.txt\nlater.txt\n' > "$repo/surfaces.txt"
release 4.0.1
expect pass "a previous release without a list freezes nothing"

[ "$failures" = 0 ] || { echo "$failures frozen surface case(s) failed"; exit 1; }
echo "frozen-surfaces.sh passes every case"
