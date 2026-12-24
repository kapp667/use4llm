#!/usr/bin/env bash
# CI entry of verify-tla-plugin-refines. Runs every refinement map of the scope over the lock models through the shell and TLC.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# Exits 2 with "missing input: <path>" when the USE home, the plugin jar or tla2tools.jar is absent.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '3p' "$0" >&2; exit 2; }
for input in "$1" "$2" "$3"; do [ -e "$input" ] || { echo "missing input: $input" >&2; exit 2; }; done
here=$(cd "$(dirname "$0")" && pwd)
python3 -I "$here/refines_check.py" "$1" "$2" "$3" --jobs "$(nproc)" --keep "$4"
