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

# --- Console-reachable validation branches (no online player needed) ---------
run_command_and_expect "alkatraz boguscmd" "Alkatraz commands" "unknown subcommand shows help"
run_command_and_expect "alkatraz reload extra" "Usage:.*alkatraz reload" "reload with extra arg shows usage"

run_command_and_expect "alkatraz summon" "Usage:.*summon <mob>" "summon with no args shows usage"
run_command_and_expect "alkatraz summon zombie_mage 0 0,64,0" "Usage:.*summon <mob>" "summon count 0 rejected"
run_command_and_expect "alkatraz summon zombie_mage 101 0,64,0" "Usage:.*summon <mob>" "summon count 101 rejected"
run_command_and_expect "alkatraz summon zombie_mage 1 99999999,0,0" "Usage:.*summon <mob>" "summon out-of-range coords rejected"
for mob_type in cinderbound_hexer tideglass_acolyte runebound_warden galehook_marauder lanternless_penitent; do
    run_command_and_expect "alkatraz summon ${mob_type} 1 0,64,0" "Spawned 1 ${mob_type}" "summon ${mob_type} spawns from console"
done

run_command_and_expect "alkatraz give" "Usage:.*give <item>" "give with no args shows usage"
run_command_and_expect "alkatraz give wooden_wand 0" "Usage:.*give <item>" "give count 0 rejected"
run_command_and_expect "alkatraz give !!!" "There is no item named" "give unparseable item key rejected"
run_command_and_expect "alkatraz give wooden_wand nobody" "Couldn't find a player named" "give to offline player rejected"

run_command_and_expect "alkatraz arcaneknowledge set" "Usage:.*arcaneknowledge" "arcaneknowledge missing amount shows usage"
run_command_and_expect "alkatraz arcaneknowledge set 100 nobody" "Couldn't find a player named" "arcaneknowledge to offline player rejected"
run_command_and_expect "alkatraz circle set" "Usage:.*circle set" "circle missing amount shows usage"
run_command_and_expect "alkatraz circle set 5 nobody" "Couldn't find a player named" "circle to offline player rejected"

run_command_and_expect "alkatraz mastery fireball set" "Usage:.*mastery" "mastery missing amount shows usage"
run_command_and_expect "alkatraz mastery bogus_spell set 1" "There is no spell named" "mastery unknown spell rejected"
run_command_and_expect "alkatraz mastery fireball set 1" "must specify a player" "mastery requires player from console"
run_command_and_expect "alkatraz mastery fireball set 1 nobody" "Couldn't find a player named" "mastery to offline player rejected"

run_command_and_expect "alkatraz discoverspell" "Usage:.*discoverspell" "discoverspell with no args shows usage"
run_command_and_expect "alkatraz discoverspell bogus_spell" "There is no spell named" "discoverspell unknown spell rejected"
run_command_and_expect "alkatraz discoverspell fireball" "must specify a player" "discoverspell requires player from console"
run_command_and_expect "alkatraz discoverspell fireball nobody" "Couldn't find a player named" "discoverspell to offline player rejected"
run_command_and_expect "alkatraz undiscoverspell bogus_spell" "There is no spell named" "undiscoverspell unknown spell rejected"

run_command_and_expect "alkatraz convert" "must specify a player" "convert requires player from console"
run_command_and_expect "alkatraz convert nobody" "Couldn't find a player named" "convert offline player rejected"

run_command_and_expect "alkatraz castmode" "Only players can use this command" "castmode requires player"
run_command_and_expect "alkatraz teleportconsent" "Only players can use this command" "teleportconsent requires player"
run_command_and_expect "alkatraz eq" "Only players can use this command" "eq alias requires player"

run_command_and_expect "alkatraz profile a b c d" "Usage:.*profile" "profile with too many args shows usage"
run_command_and_expect "alkatraz profile 1" "must specify a player" "profile page requires player from console"
run_command_and_expect "alkatraz profile nobody" "Couldn't find a player named" "profile of offline player rejected"

run_command_and_expect "alkatraz modifier" "Usage:.*modifier" "modifier with no args shows usage"
run_command_and_expect "alkatraz modifier bogus" "Usage:.*modifier" "modifier unknown action shows usage"
run_command_and_expect "alkatraz modifier revoke not-a-uuid" "Usage:.*modifier" "modifier revoke bad UUID shows usage"
run_command_and_expect "alkatraz modifier revoke 00000000-0000-0000-0000-000000000001" "must specify a player" "modifier revoke requires player from console"
run_command_and_expect "alkatraz modifier revoke 00000000-0000-0000-0000-000000000001 nobody" "Couldn't find a player named" "modifier revoke offline player rejected"
run_command_and_expect "alkatraz modifier list" "must specify a player" "modifier list requires player from console"

run_command_and_expect "alkatraz effect" "must specify a player" "effect requires player from console"
run_command_and_expect "alkatraz effect list nobody" "Couldn't find a player named" "effect list offline player rejected"

assert_no_exceptions "No exceptions during command execution"

end_test_section
