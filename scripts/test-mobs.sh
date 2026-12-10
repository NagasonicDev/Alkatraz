#!/usr/bin/env bash
# Mob/entity system runtime tests.
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "Mobs"

assert_log_not_contains "Error.*magic.*mob|Error.*MobProfile|Error.*mob.*config" "Magic mob profiles loaded without errors"
assert_log_contains "Loaded [0-9]+ magic mob type\(s\) into registry" "magic mob type count logged"
assert_log_not_contains "No config found for magic mob" "every magic mob type has a config"

for mob_type in zombie_mage zombie_fighter skeletal_mage cinderbound_hexer tideglass_acolyte runebound_warden galehook_marauder lanternless_penitent; do
    assert_log_contains "Registered profile '${mob_type}'" "${mob_type} profile registered"
done

run_command_and_expect "alkatraz summon zombie_mage 3 0,64,0" "Spawned 3 zombie_mage" "summon count and location works"
run_command_and_expect "alkatraz summon fake_mob" "Unknown magic mob" "invalid mob type rejected"

assert_no_exceptions "No exceptions from mob system"

end_test_section
