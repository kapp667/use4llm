#!/usr/bin/env bash
# CI entry of verify-tla-plugin: runs the doctor, then every journey under journeys/, with no agent.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# Prints one PASS or FAIL line per journey. Exits 1 when the doctor or a journey fails.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '3p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
"$here/scripts/doctor.sh" "$1" "$2" "$3" >"$4/doctor.txt" 2>&1 || { echo "FAIL doctor"; cat "$4/doctor.txt"; exit 1; }
bad=0
for j in "$here"/journeys/*/; do
	"$here/scripts/drive.sh" "$1" "$2" "$j" "$4/evidence" "$3" || bad=1
done
exit "$bad"
