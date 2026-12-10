#!/usr/bin/env bash
# PlaceholderAPI integration tests.
#
# The expansion itself needs an online player to resolve placeholders, which a
# console harness cannot do; what is testable headless is that the downloaded
# jar is present and the hook registers. A missing jar fails the test instead
# of silently skipping (download-placeholderapi.sh only warns on failure).
set -uo pipefail

WORKDIR="$1"
LOG_FILE="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

begin_test_section "PlaceholderAPI"

PAPI_JAR=$(ls "${WORKDIR}"/plugins/*[Pp]laceholder* 2>/dev/null | head -1)
if [ -n "$PAPI_JAR" ]; then
    assert_log_contains "PlaceholderAPI hook registered successfully" "PlaceholderAPI hook registered"
else
    echo "  FAIL: PlaceholderAPI jar present in plugins/ (download failed?)"
    echo "RESULT:FAIL:PlaceholderAPI jar present in plugins/"
    record_failure "PlaceholderAPI jar present in plugins/" "no PlaceholderAPI jar found under ${WORKDIR}/plugins"
    FAIL_COUNT=$((FAIL_COUNT + 1))
fi

assert_log_not_contains "Error.*PlaceholderAPI|Error.*placeholder|Error.*AlkatrazPlaceholder" "No PlaceholderAPI errors"

assert_no_exceptions "No exceptions from PlaceholderAPI system"

end_test_section
