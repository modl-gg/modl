#!/usr/bin/env bash
set -euo pipefail

: "${COMMIT:?}" "${GH_REPO:?}"

run_every_check() {
  echo "::warning::$1, so every check runs now" >&2
  echo "tested=false"
  exit 0
}

runs="$(gh api "repos/$GH_REPO/actions/workflows/build.yml/runs?head_sha=$COMMIT&branch=main&status=success&per_page=100" \
  --jq '.workflow_runs[] | select(.event == "push" or .event == "workflow_dispatch") | .id')" \
  || run_every_check "The builds of $COMMIT could not be read"

for run in $runs; do
  skipped="$(gh api --paginate "repos/$GH_REPO/actions/runs/$run/jobs?per_page=100" --jq '.jobs[] | select(.conclusion == "skipped") | .name')" \
    || run_every_check "The jobs of build $run could not be read"
  if [ -z "$skipped" ]; then
    echo "Build $run passed every check on $COMMIT, so only the release artifacts are built" >&2
    echo "tested=true"
    exit 0
  fi
  echo "Build $run skipped checks: ${skipped//$'\n'/, }" >&2
done
run_every_check "No build on main ran every check on $COMMIT"
