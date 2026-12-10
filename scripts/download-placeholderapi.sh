#!/usr/bin/env bash
# Downloads the pinned PlaceholderAPI jar from GitHub releases.
# Version matches the compile dependency in core/pom.xml.
# Usage: download-placeholderapi.sh <output_directory>
set -uo pipefail

OUT_DIR="$1"
mkdir -p "$OUT_DIR"

# Pinned direct release URL: resolving "latest" via api.github.com is
# unauthenticated (60 req/hr per IP, shared across CI runners), which
# intermittently returned no download URL and dropped the jar.
PAPI_VERSION="2.12.3"
DOWNLOAD_URL="https://github.com/PlaceholderAPI/PlaceholderAPI/releases/download/${PAPI_VERSION}/PlaceholderAPI-${PAPI_VERSION}.jar"

echo "Downloading PlaceholderAPI ${PAPI_VERSION} from: $DOWNLOAD_URL"
HTTP_CODE=$(curl -sSL --retry 3 --retry-all-errors -w "%{http_code}" -o "$OUT_DIR/PlaceholderAPI.jar" "$DOWNLOAD_URL" 2>/dev/null || true)
if [ "$HTTP_CODE" = "200" ] && [ -s "$OUT_DIR/PlaceholderAPI.jar" ]; then
    FILESIZE=$(stat -c%s "$OUT_DIR/PlaceholderAPI.jar" 2>/dev/null || stat -f%z "$OUT_DIR/PlaceholderAPI.jar" 2>/dev/null || echo 0)
    if [ "$FILESIZE" -gt 10000 ]; then
        echo "Downloaded PlaceholderAPI (${FILESIZE} bytes)"
        exit 0
    fi
fi
echo "Download failed (HTTP $HTTP_CODE, size ${FILESIZE:-0})"

echo "::warning::Could not download PlaceholderAPI — PAPI tests will be skipped"
rm -f "$OUT_DIR/PlaceholderAPI.jar"
exit 0
