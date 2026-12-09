#!/usr/bin/env bash
# Command system runtime tests.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Commands"

assert_log_not_contains "Could not load '.*alkatraz.*\\.jar'" "Plugin JAR loaded without errors"
assert_log_not_contains "Error occurred while enabling Alkatraz" "Plugin onEnable() succeeded"
assert_no_exceptions "No exceptions during startup"
assert_log_contains "NMS version.*registered" "NMS version module registered"

send_command "alkatraz"
assert_log_not_contains "Unknown command.*alkatraz" "alkatraz command registered"

run_command_and_expect "alkatraz reload" "Reloaded" "alkatraz reload works"

run_command_and_expect "alkatraz summon zombie_mage" "must specify a location or player" "summon zombie_mage requires location or player from console"
run_command_and_expect "alkatraz summon zombie_fighter" "must specify a location or player" "summon zombie_fighter requires location or player from console"
run_command_and_expect "alkatraz summon skeletal_mage" "must specify a location or player" "summon skeletal_mage requires location or player from console"
run_command_and_expect "alkatraz summon zombie_mage 1 bogus_target" "Unknown location or player" "summon invalid location shows error"
run_command_and_expect "alkatraz summon nonexistent_mob" "Unknown magic mob" "summon invalid type shows error"

run_command_and_expect "alkatraz" "Alkatraz commands" "alkatraz no-args shows help"

run_command_and_expect "spells" "Only players can use this command" "/spells requires player"
run_command_and_expect "recipes" "Only players can use this command" "/recipes requires player"
run_command_and_expect "alkatraz stats" "Only players can use this command" "/alkatraz stats requires player"
run_command_and_expect "alkatraz equipment" "Only players can use this command" "/alkatraz equipment requires player"
run_command_and_expect "alkatraz editor" "Only players can use this command" "/alkatraz editor requires player"

run_command_and_expect "alkatraz give wooden_wand" "must specify a player" "give requires player from console"
run_command_and_expect "alkatraz arcaneknowledge set 100" "must specify a player" "arcaneknowledge requires player from console"
run_command_and_expect "alkatraz circle set 5" "must specify a player" "circle requires player from console"

assert_no_exceptions "No exceptions during command execution"

end_test_section
