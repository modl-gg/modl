#!/usr/bin/env bash
set -euo pipefail

: "${IMAGE:?}" "${PLATFORMS:?}"
out="${1:?Usage: image-server-jars.sh <directory>}"
mkdir -p "$out"
IFS=',' read -r -a platforms <<< "$PLATFORMS"
for platform in "${platforms[@]}"; do
  container="$(docker create --platform "$platform" "$IMAGE")"
  docker cp "$container:/app/modl-server.jar" "$out/${platform//\//-}.jar"
  docker rm "$container" > /dev/null
done
echo "Took the server jar of ${platforms[*]} out of $IMAGE"
