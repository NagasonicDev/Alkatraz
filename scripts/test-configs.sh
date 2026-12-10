#!/usr/bin/env bash
# Config / booster / diagnostics runtime tests.
#
# Everything here is console-reachable: booster lifecycle, the config and
# diagnostics subcommands, language-file reload, and the keep-previous guards
# for empty progression/research configs. Fixture edits are always restored
# (and reloaded) before the section ends.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Configs"

# --- Booster lifecycle -------------------------------------------------------
run_command_and_expect "alkatraz booster list" "No active boosters" "booster list starts empty"
run_command_and_expect "alkatraz booster" "Usage:.*booster start" "booster with no args shows usage"
run_command_and_expect "alkatraz booster bogus" "Usage:.*booster start" "booster unknown action shows usage"
run_command_and_expect "alkatraz booster start world" "Usage:.*booster start" "booster start without target shows usage from console"
run_command_and_expect "alkatraz booster start world world abc" "Usage:.*booster start" "booster start with bad multiplier shows usage"
run_command_and_expect "alkatraz booster start world world 0" "Usage:.*booster start" "booster start with multiplier 0 rejected"
run_command_and_expect "alkatraz booster start world world 2.0" "Started booster for" "booster start succeeds"
run_command_and_expect "alkatraz booster start world world 2.0" "Failed to start booster for" "duplicate booster start rejected"
run_command_and_expect "alkatraz booster list" "world.*x2\.0" "booster list shows active booster"
run_command_and_expect "alkatraz booster stop world world" "Stopped booster for" "booster stop succeeds"
run_command_and_expect "alkatraz booster stop world world" "No active booster for" "booster stop when inactive reported"
run_command_and_expect "alkatraz booster list" "No active boosters" "booster list empty after stop"

# --- Config command ----------------------------------------------------------
run_command_and_expect "alkatraz config" "Usage:.*config show" "config with no args shows usage"
run_command_and_expect "alkatraz config bogus" "Usage:.*config show" "config unknown action shows usage"
run_command_and_expect "alkatraz config show" "Config files" "config show lists config files"

MARKER=$(wc -l < "$LOG_FILE")
send_command "alkatraz config show config.yml"
sleep 1
assert_window_contains $((MARKER + 1)) "config\.yml" "config show names the file"
assert_window_contains $((MARKER + 1)) "top-level keys:" "config show reports top-level key count"

run_command_and_expect "alkatraz config show ../x" "Could not load" "config show invalid name rejected"
run_command_and_expect "alkatraz config validate config.yml" "config\.yml.*OK" "config validate seeded config.yml passes"
run_command_and_expect "alkatraz config validate all" "Validation complete:" "config validate all completes"

# --- Diagnostics -------------------------------------------------------------
MARKER=$(wc -l < "$LOG_FILE")
send_command "alkatraz diagnostics"
sleep 2
assert_window_contains $((MARKER + 1)) "Alkatraz diagnostics" "diagnostics header printed"
assert_window_contains $((MARKER + 1)) "Plugin version:" "diagnostics shows plugin version"
assert_window_contains $((MARKER + 1)) "Spells registered: [1-9]" "diagnostics shows spell count"
assert_window_contains $((MARKER + 1)) "Spell codes: unique=[0-9]+, duplicates=0, prefix conflicts=0" "spell codes are unique with no prefix conflicts"
assert_window_contains $((MARKER + 1)) "online players:" "diagnostics shows online player count"

run_command_and_expect "alkatraz config diagnose" "Alkatraz diagnostics" "config diagnose routes to diagnostics"

# --- Language reload ---------------------------------------------------------
LANG_FILE="${WORKDIR}/plugins/Alkatraz/lang/english.lang"
if [ -f "$LANG_FILE" ]; then
    cp "$LANG_FILE" "${LANG_FILE}.ci-bak"
    sed -i 's/Alkatraz commands/CI_LANG_MARKER/' "$LANG_FILE"
    run_command_and_expect "alkatraz reload" "Reloaded" "reload after lang edit"
    run_command_and_expect "alkatraz" "CI_LANG_MARKER" "edited lang file applies on reload"
    cp "${LANG_FILE}.ci-bak" "$LANG_FILE"
    rm -f "${LANG_FILE}.ci-bak"
    run_command_and_expect "alkatraz reload" "Reloaded" "reload after lang restore"
else
    echo "  FAIL: lang file extracted to data folder (missing: $LANG_FILE)"
    echo "RESULT:FAIL:lang file extracted to data folder"
    record_failure "lang file extracted to data folder" "missing file: $LANG_FILE"
    FAIL_COUNT=$((FAIL_COUNT + 1))
fi

# --- Empty progression config keeps previous state ---------------------------
PROG_FILE="${WORKDIR}/plugins/Alkatraz/progression.yml"
cp "$PROG_FILE" "${PROG_FILE}.ci-bak"
: > "$PROG_FILE"
MARKER=$(wc -l < "$LOG_FILE")
send_command "alkatraz reload"
wait_for_new_log_match $((MARKER + 1)) "Progression config loaded empty; keeping previous multipliers" "empty progression.yml keeps previous multipliers"
assert_window_contains $((MARKER + 1)) "Progression config loaded no circles; keeping previous circles" "empty progression.yml keeps previous circles"
cp "${PROG_FILE}.ci-bak" "$PROG_FILE"
rm -f "${PROG_FILE}.ci-bak"
run_command_and_expect "alkatraz reload" "Reloaded" "reload after progression restore"

# --- Empty research config keeps previous graph ------------------------------
RESEARCH_FILE="${WORKDIR}/plugins/Alkatraz/research.yml"
cp "$RESEARCH_FILE" "${RESEARCH_FILE}.ci-bak"
: > "$RESEARCH_FILE"
MARKER=$(wc -l < "$LOG_FILE")
send_command "alkatraz reload"
wait_for_new_log_match $((MARKER + 1)) "Research config loaded no nodes; keeping previous graph" "empty research.yml keeps previous graph"
cp "${RESEARCH_FILE}.ci-bak" "$RESEARCH_FILE"
rm -f "${RESEARCH_FILE}.ci-bak"
run_command_and_expect "alkatraz reload" "Reloaded" "reload after research restore"

assert_no_exceptions "No exceptions during config tests"

end_test_section
