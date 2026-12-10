#!/usr/bin/env bash
# Loot system runtime tests.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Loot"

assert_log_not_contains "Error.*loot|Error.*LootInjector|Error.*MobLoot|Error.*SpellbookLoot" "Loot system loaded without errors"

# Death-loot path: summon a magic mob and kill it. Loot injection, stone
# drops and death listeners are console-triggerable; assert only that the
# death is handled cleanly (no loot tables are logged on a successful roll).
run_command_and_expect "alkatraz summon zombie_mage 1 0,64,0" "Spawned 1 zombie_mage" "summon loot-test mob"
MARKER=$(wc -l < "$LOG_FILE")
send_command "kill @e[type=minecraft:zombie,limit=1]"
sleep 2
assert_window_not_contains $((MARKER + 1)) "Exception in thread|java\.lang\.\w+Exception" "no exceptions when summoned mob dies"
assert_window_not_contains $((MARKER + 1)) "Error.*[Ll]oot|Error occurred while handling" "no loot errors when summoned mob dies"

assert_no_exceptions "No exceptions from loot system"

end_test_section
