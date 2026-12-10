#!/usr/bin/env bash
# Magic item system runtime tests.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Magic Items"

# Startup registration anchors (shipped definitions loaded from the jar).
assert_log_contains "Loaded [0-9]+ item definitions, [0-9]+ recipes, [0-9]+ engravings\." "item/recipe/engraving definition counts logged"
assert_log_contains "Registered [0-9]+ recipes and [0-9]+ imbuing recipes\." "native and imbuing recipes registered at startup"
assert_log_contains "Loaded [0-9]+ material type mappings\." "material type mappings loaded"
assert_log_contains "Loaded [0-9]+ set bonus definitions\." "set bonus definitions loaded"
assert_log_contains "Bound-trigger index built for [0-9]+ trigger type\(s\)\." "bound-trigger index built"
assert_log_not_contains "Skipping invalid item definition|Skipping invalid engraving definition" "no shipped item/engraving definition skipped"

# Malformed item definition is skipped with a warning, not fatal.
BAD_ITEM="${WORKDIR}/plugins/Alkatraz/magic/items/ci_bad_item.yml"
mkdir -p "$(dirname "$BAD_ITEM")"
printf 'material: STONE\n' > "$BAD_ITEM"
MARKER=$(wc -l < "$LOG_FILE")
send_command "recipes reload"
wait_for_new_log_match $((MARKER + 1)) "Skipping invalid item definition" "bad item definition skipped on reload"
rm -f "$BAD_ITEM"
run_command_and_expect "recipes reload" "Registered [0-9]+ recipes\." "recipes reload clean after bad item removal"

assert_no_exceptions "No exceptions from magic item system"

end_test_section
