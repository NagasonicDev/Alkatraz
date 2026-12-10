#!/usr/bin/env bash
# Boots a Minecraft server with the plugin installed and runs all
# runtime integration tests. Always exits 0 so the CI job continues
# to the report step — test failures are reported via artifacts.
#
# Usage: run-server-test.sh <server_jar> <plugin_jar> <loader> <mc_version>
set -uo pipefail

SERVER_JAR="$1"
PLUGIN_JAR="$2"
LOADER="$3"
VERSION="$4"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-helpers.sh"

WORKDIR=$(mktemp -d /tmp/mc-test-XXXXXX)
mkdir -p "${WORKDIR}/plugins"
cp "${SERVER_JAR}" "${WORKDIR}/server.jar"
echo "eula=true" > "${WORKDIR}/eula.txt"
cat > "${WORKDIR}/server.properties" <<EOF
online-mode=false
level-type=flat
generate-structures=false
max-players=1
EOF

LOG_FILE="${WORKDIR}/server.log"
RESULTS_FILE="${WORKDIR}/test-results.txt"

cleanup() {
    if kill -0 "${SERVER_PID:-}" 2>/dev/null; then
        echo "stop" >&3 2>/dev/null || true
        wait "${SERVER_PID}" 2>/dev/null || true
    fi
    exec 3>&- 2>/dev/null || true
}
trap cleanup EXIT

# Download PlaceholderAPI
echo "Downloading PlaceholderAPI..."
chmod +x "${SCRIPT_DIR}/download-placeholderapi.sh"
"${SCRIPT_DIR}/download-placeholderapi.sh" "${WORKDIR}/plugins"

cp "${PLUGIN_JAR}" "${WORKDIR}/plugins/"

# Copy recipe test fixtures into the plugin's recipe data folder (no-op when absent)
if [ -d "${SCRIPT_DIR}/test-fixtures/recipes" ]; then
    mkdir -p "${WORKDIR}/plugins/Alkatraz/magic/recipes"
    cp "${SCRIPT_DIR}/test-fixtures/recipes/"*.yml "${WORKDIR}/plugins/Alkatraz/magic/recipes/"
fi

# Copy brain test fixtures into the plugin's brain data folder (no-op when absent)
if [ -d "${SCRIPT_DIR}/test-fixtures/brains" ]; then
    mkdir -p "${WORKDIR}/plugins/Alkatraz/brains"
    cp "${SCRIPT_DIR}/test-fixtures/brains/"*.yml "${WORKDIR}/plugins/Alkatraz/brains/"
fi

# Seed config.yml from the shipped jar (fallback: source tree) so the tests run
# against the real defaults, then raise verbosity for the log assertions.
mkdir -p "${WORKDIR}/plugins/Alkatraz"
CONFIG_SRC="${WORKDIR}/shipped-config.yml"
if ! unzip -p "${PLUGIN_JAR}" config.yml > "$CONFIG_SRC" 2>/dev/null; then
    CONFIG_SRC="${SCRIPT_DIR}/../core/src/main/resources/config.yml"
fi
sed 's/^verbose:.*/verbose: high/' "$CONFIG_SRC" > "${WORKDIR}/plugins/Alkatraz/config.yml"

cd "${WORKDIR}"

mkfifo cmd_pipe
exec 3<>cmd_pipe

echo "Starting ${LOADER} ${VERSION} with plugin $(basename "${PLUGIN_JAR}")..."
timeout 600 java -jar server.jar --nogui <&3 > "$LOG_FILE" 2>&1 &
SERVER_PID=$!

if ! wait_for_server_ready 90; then
    echo "::error::${LOADER} ${VERSION} did not finish starting in time"
    {
        echo "LOADER=${LOADER}"
        echo "VERSION=${VERSION}"
        echo "PASS=0"
        echo "FAIL=1"
        echo "SECTIONS:"
        echo "server did not finish starting within 90s"
    } > "$RESULTS_FILE"
    exit 0
fi

echo "Server started. Running tests..."
sleep 3

# Run all test scripts, collecting results
TOTAL_PASS=0
TOTAL_FAIL=0
TEST_SECTIONS=""
FAILED_ASSERTIONS=""
LOG_SNAPSHOTS=""

for test_script in "${SCRIPT_DIR}"/test-*.sh; do
    [ -f "$test_script" ] || continue
    # Shared helper library, not a test.
    [ "$(basename "$test_script")" = "test-helpers.sh" ] && continue
    echo ""
    echo "Running $(basename "$test_script")..."
    chmod +x "$test_script"

    # Snapshot log line count before test
    LOG_BEFORE=$(wc -l < "$LOG_FILE" 2>/dev/null || echo 0)

    # Run test in subshell, capture output for result parsing
    OUTPUT=$(bash "$test_script" "$WORKDIR" "$LOG_FILE" "$LOADER" "$VERSION" 2>&1 || true)
    echo "$OUTPUT"

    # Parse RESULT:PASS:N and RESULT:FAIL:N lines from test output
    SCRIPT_PASS=$(echo "$OUTPUT" | grep -c "^RESULT:PASS:" || true)
    SCRIPT_FAIL=$(echo "$OUTPUT" | grep -c "^RESULT:FAIL:" || true)
    TOTAL_PASS=$((TOTAL_PASS + SCRIPT_PASS))
    TOTAL_FAIL=$((TOTAL_FAIL + SCRIPT_FAIL))
    TEST_SECTIONS="${TEST_SECTIONS}$(basename "$test_script"): ${SCRIPT_PASS} pass, ${SCRIPT_FAIL} fail\n"

    # If failures occurred, capture the log context around each failed assertion
    if [ "$SCRIPT_FAIL" -gt 0 ]; then
        FAILURES_FILE="${WORKDIR}/test-failures.txt"
        if [ -f "$FAILURES_FILE" ]; then
            while IFS=$'\t' read -r FAIL_NAME FAIL_LINE FAIL_REASON; do
                [ -n "$FAIL_NAME" ] || continue
                FAILED_ASSERTIONS="${FAILED_ASSERTIONS}$(basename "$test_script"): ${FAIL_NAME} (${FAIL_REASON})\n"
                SNAP_START=$(( FAIL_LINE > 25 ? FAIL_LINE - 25 : 1 ))
                SNAP_END=$(( FAIL_LINE + 15 ))
                SNAPSHOT=$(sed -n "${SNAP_START},${SNAP_END}p" "$LOG_FILE" 2>/dev/null \
                    | awk -v start="$SNAP_START" '{ printf "%5d| %s\n", start + NR - 1, $0 }')
                LOG_SNAPSHOTS="${LOG_SNAPSHOTS}=== $(basename "$test_script") :: ${FAIL_NAME} (failed at log line ${FAIL_LINE}) ===\n${SNAPSHOT}\n\n"
            done < "$FAILURES_FILE"
            rm -f "$FAILURES_FILE"
        else
            LOG_AFTER=$(wc -l < "$LOG_FILE" 2>/dev/null || echo 0)
            if [ "$LOG_AFTER" -gt "$LOG_BEFORE" ]; then
                SNAPSHOT=$(tail -n +"$((LOG_BEFORE + 1))" "$LOG_FILE" 2>/dev/null | tail -80)
                LOG_SNAPSHOTS="${LOG_SNAPSHOTS}=== $(basename "$test_script") ===\n${SNAPSHOT}\n\n"
            fi
        fi
    fi
done

# Check for plugin load failures
if grep -qiE "Could not load '.*${PLUGIN_JAR##*/}'|Error occurred while enabling Alkatraz" "$LOG_FILE"; then
    echo "::error::${LOADER} ${VERSION} - plugin failed to load cleanly"
    TOTAL_FAIL=$((TOTAL_FAIL + 1))
fi

# Check clean shutdown: stop the server now and grep the disable window for
# cleanup failures (the EXIT trap would otherwise stop it after the results
# file is written, so onDisable output was never asserted).
DISABLE_MARKER=$(wc -l < "$LOG_FILE" 2>/dev/null || echo 0)
if kill -0 "${SERVER_PID:-}" 2>/dev/null; then
    echo "stop" >&3 2>/dev/null || true
    for _ in $(seq 1 30); do
        kill -0 "${SERVER_PID}" 2>/dev/null || break
        sleep 1
    done
fi
if tail -n +"$((DISABLE_MARKER + 1))" "$LOG_FILE" 2>/dev/null | grep -qE "Failed to shut down .* on disable|Failed to clean up spell .* on disable"; then
    echo "::error::${LOADER} ${VERSION} - plugin cleanup failed on disable"
    TOTAL_FAIL=$((TOTAL_FAIL + 1))
    FAILED_ASSERTIONS="${FAILED_ASSERTIONS}run-server-test.sh: clean shutdown on disable (cleanup failure logged on disable)\n"
fi

# Write results file for CI artifact upload
echo "LOADER=${LOADER}" > "$RESULTS_FILE"
echo "VERSION=${VERSION}" >> "$RESULTS_FILE"
echo "PASS=${TOTAL_PASS}" >> "$RESULTS_FILE"
echo "FAIL=${TOTAL_FAIL}" >> "$RESULTS_FILE"
echo -e "SECTIONS:\n${TEST_SECTIONS}" >> "$RESULTS_FILE"
if [ -n "$FAILED_ASSERTIONS" ]; then
    echo -e "FAILED:\n${FAILED_ASSERTIONS}" >> "$RESULTS_FILE"
fi
if [ -n "$LOG_SNAPSHOTS" ]; then
    echo -e "LOG_SNAPSHOTS:\n${LOG_SNAPSHOTS}" >> "$RESULTS_FILE"
fi

echo ""
echo "========================================="
echo "  TEST RESULTS: ${LOADER} ${VERSION}"
echo "  PASS: ${TOTAL_PASS}  FAIL: ${TOTAL_FAIL}"
echo "========================================="

if [ "${TOTAL_FAIL}" -gt 0 ]; then
    echo "::warning::${TOTAL_FAIL} test(s) failed on ${LOADER} ${VERSION}"
fi

# Always exit 0 — failures are reported via the results artifact
exit 0
