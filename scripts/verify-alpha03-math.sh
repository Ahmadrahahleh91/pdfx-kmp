#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc $(find pdf-network/src/commonMain -name PdfContentRange.kt) $(find pdf-compose/src/commonMain -name PdfZoomMath.kt) scripts/Alpha03Smoke.kt -include-runtime -d "$tmp/smoke.jar"
java -jar "$tmp/smoke.jar"
