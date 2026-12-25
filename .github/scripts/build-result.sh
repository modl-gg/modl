#!/usr/bin/env bash
set -euo pipefail

: "${NEEDS:?}"
selected="${SELECTED:-null}"

problems="$(jq -rn --argjson needs "$NEEDS" --argjson selected "$selected" --arg not_blocking "${NOT_BLOCKING:-}" '
  ($not_blocking | split(" ")) as $not_blocking
  | ($selected | type == "array") as $listed
  | (if $listed then $selected else [] end) as $selected
  | (if $needs.changes.result != "success" then "changes ended as \($needs.changes.result // "missing"), so nothing says which jobs were needed"
      elif $listed | not then "changes passed without a list of the jobs it selected"
      else empty end),
    ($needs | del(.changes) | to_entries[]
      | .key as $job | .value.result as $result | any($selected[]; . == $job) as $needed
      | if $result == "success" then empty
        elif $result == "skipped" and ($needed | not) then empty
        elif $result == "skipped" then "\($job) was skipped although the changed areas need it"
        else "\($job) ended as \($result)" end),
    ($selected[] | select(. as $job | ($needs | has($job) | not) and ($not_blocking | index($job) == null))
      | "\(.) was selected, but build-result does not wait for it")
')"

if [ -n "$problems" ]; then
  while IFS= read -r problem; do
    echo "::error::$problem"
  done <<< "$problems"
  exit 1
fi
jq -rn --argjson needs "$NEEDS" --argjson selected "$selected" '
  [$selected[] | select(. as $job | $needs | has($job))]
  | "Every job the changed areas need passed: \(if . == [] then "none" else join(", ") end)"
'
