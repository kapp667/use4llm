#!/usr/bin/env bash
# CI entry of verify-tla-plugin-steps. Judges the first 40 bodies on every run, and every other chunk whose digest
# (generated spec, USE results, judge, TLC jar and JVM) is not in the store of chunks that passed in earlier runs.
# The store is $STEPS_STORE, by default ~/.cache/tla-plugin-steps/passed.txt. With no store, every chunk is judged.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '5p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
python3 -I "$here/steps_check.py" "$1" "$2" "$3" --jobs "$(nproc)" --always 40 \
	--store "${STEPS_STORE:-$HOME/.cache/tla-plugin-steps/passed.txt}"
