#!/usr/bin/env bash
set -euo pipefail

table="$(cd "$(dirname "$0")/.." && pwd)/areas.txt"
known_areas=" wiki panel panel-source harness build-logic backend minecraft lib proto image sql java all compatibility-shims "
glob_characters='^[A-Za-z0-9._/*-]+$'
mention_glob='^([A-Za-z0-9._/-]*/)?[A-Za-z0-9._-]*[*][A-Za-z0-9._-]*$'

path_globs=()
path_areas=()
default_areas=""
mention_globs=()
mention_areas=()

fail() {
  echo "::error::$1" >&2
  exit 1
}

check_areas() {
  local area
  for area in $2; do
    [[ "$known_areas" == *" $area "* ]] || fail "$table line $1 names the unknown area '$area'"
  done
}

load_table() {
  local line kind rest glob areas number=0
  while IFS= read -r line || [ -n "$line" ]; do
    number=$((number + 1))
    [ -n "$line" ] || continue
    read -r kind rest <<< "$line"
    case "$kind" in
      path)
        read -r glob areas <<< "$rest"
        [[ "$glob" =~ $glob_characters ]] || fail "$table line $number has the invalid glob '$glob'"
        check_areas "$number" "$areas"
        path_globs+=("$glob")
        path_areas+=("$areas")
        ;;
      default)
        check_areas "$number" "$rest"
        default_areas="$rest"
        ;;
      mention)
        read -r glob areas <<< "$rest"
        [[ "$glob" =~ $mention_glob ]] || fail "$table line $number needs a glob with one * in its file name, not '$glob'"
        check_areas "$number" "$areas"
        mention_globs+=("$glob")
        mention_areas+=("$areas")
        ;;
      *)
        fail "$table line $number starts with '$kind', not path, default, or mention"
        ;;
    esac
  done < "$table"
}

mentions() {
  local file="$1" glob="$2" prefix suffix list name
  prefix="${glob%%\**}"
  suffix="${glob#*\*}"
  for list in $glob; do
    [ -f "$list" ] || continue
    name="${list#"$prefix"}"
    name="${name%"$suffix"}"
    if grep -qiF -- "$name" <<< "$file" || { [ -f "$file" ] && grep -qiF -- "$name" "$file"; }; then
      return 0
    fi
  done
  return 1
}

areas_of() {
  local file="$1" index matched=false selected=""
  for index in "${!path_globs[@]}"; do
    if [[ "$file" == ${path_globs[$index]} ]]; then
      matched=true
      selected+=" ${path_areas[$index]}"
    fi
  done
  [ "$matched" = true ] || selected+=" $default_areas"
  for index in "${!mention_globs[@]}"; do
    if mentions "$file" "${mention_globs[$index]}"; then
      selected+=" ${mention_areas[$index]}"
    fi
  done
  printf '%s\n' $selected | LC_ALL=C sort -u | paste -sd ' ' -
}

selected_areas=" "

select_any() {
  local area
  for area in "$@"; do
    if [[ "$selected_areas" == *" $area "* ]]; then
      echo true
      return
    fi
  done
  echo false
}

emit() {
  echo "java=$1 panel=$2 sql=$3 image=$4 harness=$5 wiki=$6 proto=$7"
  [ -n "${GITHUB_OUTPUT:-}" ] || return 0
  {
    echo "java=$1"
    echo "panel=$2"
    echo "sql=$3"
    echo "image=$4"
    echo "harness=$5"
    echo "wiki=$6"
    echo "proto=$7"
  } >> "$GITHUB_OUTPUT"
}

emit_selected() {
  local java panel image
  java="$(select_any java build-logic backend minecraft lib proto all compatibility-shims)"
  panel="$(select_any panel panel-source proto all)"
  image="$(select_any image all)"
  if [ "$java" = true ] || [ "$panel" = true ]; then
    image=true
  fi
  emit "$java" "$panel" "$(select_any sql all)" "$image" "$(select_any harness proto all)" "$(select_any wiki all)" "$(select_any proto all)"
}

load_table

if [ "${1:-}" = "--files" ]; then
  shift
  for file in "$@"; do
    areas="$(areas_of "$file")"
    printf '%s\t%s\n' "$file" "$areas"
    selected_areas+="$areas "
  done
  emit_selected
  exit 0
fi

: "${GITHUB_OUTPUT:?}"

if [ "${FORCE_ALL:-false}" = "true" ] || [ -z "${BASE_SHA:-}" ] || [ "$BASE_SHA" = "0000000000000000000000000000000000000000" ]; then
  emit true true true true true true true
  exit 0
fi

if ! git cat-file -e "$BASE_SHA^{commit}" 2> /dev/null; then
  git fetch --no-tags --depth=1 origin "$BASE_SHA" || true
fi
if ! git cat-file -e "$BASE_SHA^{commit}" 2> /dev/null; then
  emit true true true true true true true
  exit 0
fi

while IFS= read -r file; do
  [ -n "$file" ] || continue
  selected_areas+="$(areas_of "$file") "
done < <(git -c core.quotePath=false diff --name-only --no-renames "$BASE_SHA" "$HEAD_SHA")

emit_selected
