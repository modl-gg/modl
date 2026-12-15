#!/usr/bin/env bash
set -euo pipefail

workflow="${1:?Usage: workflow-step.sh <workflow file> <step name>}"
name="${2:?Usage: workflow-step.sh <workflow file> <step name>}"
script="$(awk -v name="$name" '
  !found && $0 ~ "^ *- name: " && substr($0, index($0, "- name: ") + 8) == name { found = 1; next }
  found && !running && $0 ~ "^ *- " { exit }
  found && !running && $0 ~ "^ *run: [|]$" { running = 1; match($0, "^ *"); indent = RLENGTH; next }
  running {
    if ($0 ~ "^ *$") { print ""; next }
    match($0, "^ *")
    if (RLENGTH <= indent) exit
    print substr($0, indent + 3)
  }
' "$workflow")"
[ -n "$script" ] || { echo "::error::$workflow has no step named '$name' with a run: | block" >&2; exit 1; }
if grep -qF '${{' <<< "$script"; then
  echo "::error::the step '$name' in $workflow expands \${{ }} inside run:, which only Actions can evaluate; pass the value through env: instead" >&2
  exit 1
fi
printf '%s\n' "$script"
