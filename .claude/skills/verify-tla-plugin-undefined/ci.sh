#!/usr/bin/env bash
# Runs the verify-tla-plugin-undefined skill as CI does: the committed batch of undefined_check.py.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
set -uo pipefail
[ "$#" -eq 4 ] || { echo "usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>" >&2; exit 2; }
for input in "$1" "$2" "$3"; do
	[ -e "$input" ] || { echo "missing input: $input" >&2; exit 2; }
done
here=$(cd "$(dirname "$0")" && pwd)
python3 -I "$here/undefined_check.py" "$1" "$2" "$3" --jobs "$(nproc)" --keep "$4"
