#!/usr/bin/env bash
# CI entry of verify-tla-plugin-pipeline: runs the whole scope of pipeline_check.py, with no agent.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '3p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
python3 -I "$here/pipeline_check.py" "$1" "$2"
