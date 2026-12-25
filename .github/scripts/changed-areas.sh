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

shim_marker() {
  local name="$1" capitalized upper
  upper="$(printf '%s' "$name" | tr '[:lower:]' '[:upper:]')"
  capitalized="$(printf '%s' "${name:0:1}" | tr '[:lower:]' '[:upper:]')${name:1}"
  printf '%s' "(^|[^A-Za-z0-9])$name([^a-z0-9]|\$)|(^|[^A-Z])$capitalized([^a-z0-9]|\$)|(^|[^A-Za-z0-9])$upper([^a-z0-9]|\$)"
}

is_lockfile() {
  case "$1" in
    package-lock.json | */package-lock.json | *.lock) return 0 ;;
  esac
  return 1
}

is_binary() {
  local sniffed kept
  sniffed="$(head -c 8000 "$1" | wc -c)"
  kept="$(head -c 8000 "$1" | LC_ALL=C tr -d '\000' | wc -c)"
  (( sniffed != kept ))
}

mentions_marker() {
  local file="$1" pattern
  pattern="$(shim_marker "$2")"
  is_lockfile "$file" && return 1
  LC_ALL=C grep -qE -- "$pattern" <<< "$file" && return 0
  [ -f "$file" ] && ! is_binary "$file" && LC_ALL=C grep -aqE -- "$pattern" "$file"
}

is_listed_in() {
  local file="$1" list="$2" listed
  while read -r listed _ || [ -n "$listed" ]; do
    [ "$listed" = "$file" ] && return 0
  done < "$list"
  return 1
}

mentions() {
  local file="$1" glob="$2" prefix suffix list name
  prefix="${glob%%\**}"
  suffix="${glob#*\*}"
  for list in $glob; do
    [ -f "$list" ] || continue
    name="${list#"$prefix"}"
    name="${name%"$suffix"}"
    if is_listed_in "$file" "$list" || mentions_marker "$file" "$name"; then
      return 0
    fi
  done
  return 1
}

self_test() {
  local fixture="$1" kind sample name="" failures=0 sandbox
  sandbox="$(mktemp -d)"
  while IFS= read -r line || [ -n "$line" ]; do
    [ -n "$line" ] || continue
    kind="${line%% *}"
    sample="${line#* }"
    case "$kind" in
      marker)
        name="$sample"
        ;;
      match | miss)
        if LC_ALL=C grep -qE -- "$(shim_marker "$name")" <<< "$sample"; then
          [ "$kind" = match ] || { echo "the marker of $name finds '$sample'" >&2; failures=$((failures + 1)); }
        else
          [ "$kind" = miss ] || { echo "the marker of $name misses '$sample'" >&2; failures=$((failures + 1)); }
        fi
        ;;
      lockfile | searched)
        mkdir -p "$sandbox/$(dirname "$sample")"
        printf 'uses %s\n' "$name" > "$sandbox/$sample"
        if (cd "$sandbox" && mentions_marker "$sample" "$name"); then
          [ "$kind" = searched ] || { echo "$sample counts as mentioning $name" >&2; failures=$((failures + 1)); }
        else
          [ "$kind" = lockfile ] || { echo "$sample does not count as mentioning $name" >&2; failures=$((failures + 1)); }
        fi
        ;;
      *)
        echo "$fixture has the unknown kind '$kind'" >&2
        failures=$((failures + 1))
        ;;
    esac
  done < "$fixture"
  rm -rf "$sandbox"
  [ "$failures" -eq 0 ] || fail "$failures compatibility shim marker samples of $fixture do not hold"
  echo "the compatibility shim marker samples of $fixture hold"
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

if [ "${1:-}" = "--self-test" ]; then
  self_test "$(cd "$(dirname "$0")/.." && pwd)/compatibility-shim-markers.txt"
  exit 0
fi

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

changed_files="$(git -c core.quotePath=false diff --name-only --no-renames "$BASE_SHA" "$HEAD_SHA")"

while IFS= read -r file; do
  [ -n "$file" ] || continue
  selected_areas+="$(areas_of "$file") "
done <<< "$changed_files"

emit_selected
