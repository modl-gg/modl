#!/usr/bin/env bash
set -euo pipefail

scripts="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0
image="ghcr.io/modl-gg/modl"
digest="sha256:0123456789abcdef"

mkdir "$work/bin"
cat > "$work/bin/gh" <<'STUB'
#!/usr/bin/env bash
[ -f "$STUB_DIR/releases.txt" ] || exit 1
cat "$STUB_DIR/releases.txt"
STUB
cat > "$work/bin/docker" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "$STUB_DIR/docker.log"
STUB
chmod +x "$work/bin/gh" "$work/bin/docker"

published() {
  : > "$work/releases.txt"
  local release
  for release in "$@"; do
    case "$release" in
      *-*) echo "$release true" ;;
      *) echo "$release false" ;;
    esac >> "$work/releases.txt"
  done
}

github_fails() {
  rm -f "$work/releases.txt"
}

channels() {
  STUB_DIR="$work" PATH="$work/bin:$PATH" "$scripts/release-channels.sh" "$1" > "$work/out.log" 2>&1
}

tags() {
  rm -f "$work/docker.log"
  STUB_DIR="$work" PATH="$work/bin:$PATH" IMAGE="$image" DIGEST="$digest" VERSION="$1" LINE="$2" MAJOR="$3" \
    "$scripts/release-tags.sh" > "$work/out.log" 2>&1
}

check() {
  if [ "$1" = true ]; then
    echo "ok: $2"
  else
    echo "FAIL: $2"
    cat "$work/out.log"
    [ ! -f "$work/docker.log" ] || cat "$work/docker.log"
    failures=$((failures + 1))
  fi
}

decides() {
  local version="$1" latest="$2" minor="$3" major="$4" name="$5" expected
  expected="$(printf 'make_latest=%s\nmove_minor=%s\nmove_major=%s' "$latest" "$minor" "$major")"
  if channels "$version" && [ "$(cat "$work/out.log")" = "$expected" ]; then
    check true "$name"
  else
    check false "$name"
  fi
}

tags_exactly() {
  local version="$1" line="$2" major="$3" expected="$4" name="$5"
  if tags "$version" "$line" "$major" && [ "$(cat "$work/docker.log")" = "buildx imagetools create $expected $image@$digest" ]; then
    check true "$name"
  else
    check false "$name"
  fi
}

published 3.0.0-rc.1 3.0.0-rc.2
decides 3.0.0 true true true "the first stable release takes every channel"

published 3.0.0 3.0.1
decides 3.0.1 true true true "a release that is already in the list keeps its channels"

published 3.0.0 3.0.2
decides 3.0.1 false false false "an older patch published after a newer one takes no channel"

published 3.0.9
decides 3.0.10 true true true "patch numbers are compared as numbers"

published 3.0.0 3.1.0
decides 3.0.1 false true false "a patch of an older minor takes only its minor"

published 3.1.0 4.0.0
decides 3.1.1 false true true "a patch of an older major takes its minor and its major"

published
decides 3.0.0-rc.1 false true false "a prerelease takes the minor before the first stable release of its line"

published 3.0.0-rc.2
decides 3.0.0-rc.1 false false false "an older prerelease takes no channel"

published 3.0.0
decides 3.0.1-rc.1 false false false "a prerelease takes no channel after the first stable release of its line"

published 3.0.0
decides 3.1.0-rc.1 false true false "a stable release of another line does not hold back a prerelease"

if channels 3.0; then refused=false; else refused=true; fi
check "$refused" "a version that is not a release version is refused"

published 3.0.0 3.1.0
tags_exactly 3.0.1 3.0 3 "--tag $image:3.0.1 --tag $image:3.0" "the image of an older minor gets its version and its minor"

published 3.0.0
tags_exactly 3.0.0 3.0 3 "--tag $image:3.0.0 --tag $image:3.0 --tag $image:3 --tag $image:latest" "the image of the newest release gets every tag"

published 3.0.0 3.0.2
tags_exactly 3.0.1 3.0 3 "--tag $image:3.0.1" "the image of an outdated release gets only its version"

github_fails
if channels 3.0.1; then refused=false; else refused=true; fi
check "$refused" "no channel is decided when GitHub does not answer"

if tags 3.0.1 3.0 3 || [ -f "$work/docker.log" ]; then refused=false; else refused=true; fi
check "$refused" "no image is tagged when GitHub does not answer"

[ "$failures" = 0 ] || exit 1
echo "The release channel decisions hold"
