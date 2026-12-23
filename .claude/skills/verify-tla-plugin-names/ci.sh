#!/usr/bin/env bash
# Runs the verify-tla-plugin-names skill as CI does: the committed batch of names_check.py, then words_check.py.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
set -uo pipefail
[ "$#" -eq 4 ] || { echo "usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>" >&2; exit 2; }
for input in "$1" "$2" "$3"; do
	[ -e "$input" ] || { echo "missing input: $input" >&2; exit 2; }
done
here=$(cd "$(dirname "$0")" && pwd)
status=0
python3 -I "$here/names_check.py" "$1" "$2" "$3" --jobs "$(nproc)" --keep "$4/names" || status=$?
python3 -I "$here/words_check.py" "$1" "$2" "$3" --jobs "$(nproc)" --keep "$4/words" || status=$?
exit "$status"
