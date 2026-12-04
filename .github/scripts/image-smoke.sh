#!/usr/bin/env bash
set -euo pipefail

: "${IMAGE:?}"
port="${SMOKE_PORT:-18080}"
attempts="${SMOKE_ATTEMPTS:-90}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
repository="ghcr.io/modl-gg/modl"
tag="smoke-$$"
project="modl-image-smoke-$$"
work="$(mktemp -d)"
if [ -n "${SMOKE_PLATFORM:-}" ]; then
  export DOCKER_DEFAULT_PLATFORM="$SMOKE_PLATFORM"
fi

compose() {
  MODL_IMAGE_TAG="$tag" MODL_PORT="127.0.0.1:$port" docker compose -p "$project" --project-directory "$work" -f "$work/docker-compose.yml" "$@"
}

logs() {
  compose logs --no-color --tail 80 modl 2>&1 || true
}

cleanup() {
  compose down -v > /dev/null 2>&1 || true
  docker image rm "$repository:$tag" > /dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

docker compose --project-directory "$root" -f "$root/docker-compose.yml" config -q
docker compose --project-directory "$root" -f "$root/docker-compose.yml" -f "$root/docker-compose.build.yml" config -q

cp "$root/docker-compose.yml" "$work/docker-compose.yml"
if [ -n "${SMOKE_PLATFORM:-}" ] || ! docker image inspect "$IMAGE" > /dev/null 2>&1; then
  docker pull -q "$IMAGE" > /dev/null
fi
docker image tag "$IMAGE" "$repository:$tag"
compose up -d
container="$(compose ps -q modl)"
if [ -z "$container" ]; then
  logs
  echo "::error::docker-compose.yml did not start the modl service"
  exit 1
fi

for _ in $(seq 1 "$attempts"); do
  if [ "$(docker inspect -f '{{.State.Running}} {{.RestartCount}}' "$container")" != "true 0" ]; then
    logs
    echo "::error::The image exited before it answered /actuator/health"
    exit 1
  fi
  if curl -fs -o /dev/null "http://127.0.0.1:$port/actuator/health"; then
    echo "The image answers /actuator/health through docker-compose.yml"
    exit 0
  fi
  sleep 2
done
logs
echo "::error::The image did not answer /actuator/health in time"
exit 1
