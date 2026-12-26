#!/usr/bin/env bash
set -euo pipefail

: "${IMAGE:?}" "${DIGEST:?}" "${VERSION:?}" "${LINE:?}" "${MAJOR:?}"

channels="$("$(dirname "$0")/release-channels.sh" "$VERSION")"
moves() {
  grep -qxF "$1=true" <<< "$channels"
}

tags=(--tag "$IMAGE:$VERSION")
if moves move_minor; then tags+=(--tag "$IMAGE:$LINE"); fi
if moves move_major; then tags+=(--tag "$IMAGE:$MAJOR"); fi
if moves make_latest; then tags+=(--tag "$IMAGE:latest"); fi
docker buildx imagetools create "${tags[@]}" "$IMAGE@$DIGEST"
