#!/bin/sh
# Rerun every TLA+ reference and compare it with expected.tsv. Exit 0 when all agree.
exec python3 -I "$(dirname "$0")/run_reference.py" "$@"
