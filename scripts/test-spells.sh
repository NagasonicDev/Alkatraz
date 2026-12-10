#!/usr/bin/env bash
# Spell system runtime tests.
#
# Runs last (alphabetical) because the malformed-spell fixtures corrupt the
# shipped fireball.yml in the test data folder; each is restored and reloaded
# before the next, and these assertions run before any corruption is applied.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Spells"

assert_log_contains "Registered [0-9]+ spells\." "spell registration count logged at startup"
assert_log_not_contains "Failed to load spell|Spell id mismatch|has invalid click code|Spell code collision|Spell code prefix conflict" "no shipped spell failed to load"
assert_no_exceptions "No exceptions from spell system"

run_command_and_expect "alkatraz gencode" "[^A-Za-z][RLS]{5}$" "gencode prints a fresh 5-char R/L/S code"

# Malformed spell fixtures: corrupt fireball.yml, reload, expect the severe
# log line, then restore and reload clean.
FIREBALL="${WORKDIR}/plugins/Alkatraz/spells/fireball.yml"
if [ -f "$FIREBALL" ]; then
    cp "$FIREBALL" "${FIREBALL}.ci-bak"

    # Not anchored at line start: shipped spell YAMLs may carry a UTF-8 BOM
    # on line 1, which would defeat a ^id: match and leave the id unchanged.
    sed -i -E "s/id: 'fireball'/id: 'ci_bogus'/" "$FIREBALL"
    MARKER=$(wc -l < "$LOG_FILE")
    send_command "alkatraz reload"
    wait_for_new_log_match $((MARKER + 1)) "Spell id mismatch: expected 'fireball'" "spell id mismatch reported on reload"
    cp "${FIREBALL}.ci-bak" "$FIREBALL"
    run_command_and_expect "alkatraz reload" "Registered [0-9]+ spells\." "spells re-register clean after id restore"

    sed -i -E "s/^code:.*/code: 'XXXXX'/" "$FIREBALL"
    MARKER=$(wc -l < "$LOG_FILE")
    send_command "alkatraz reload"
    wait_for_new_log_match $((MARKER + 1)) "has invalid click code 'XXXXX'" "invalid spell click code reported on reload"
    cp "${FIREBALL}.ci-bak" "$FIREBALL"
    rm -f "${FIREBALL}.ci-bak"
    run_command_and_expect "alkatraz reload" "Registered [0-9]+ spells\." "spells re-register clean after code restore"
else
    echo "  FAIL: shipped fireball.yml extracted to data folder (missing: $FIREBALL)"
    echo "RESULT:FAIL:shipped fireball.yml extracted to data folder"
    record_failure "shipped fireball.yml extracted to data folder" "missing file: $FIREBALL"
    FAIL_COUNT=$((FAIL_COUNT + 1))
fi

assert_no_exceptions "No exceptions from spell corruption fixtures"

end_test_section
