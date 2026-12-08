#!/usr/bin/env bash
# Usage: runall.sh <tag> <use-gui.jar>. Runs every claim pair and writes out-<tag>-<model>-<cmd>.txt.
set -u; cd "$(dirname "$0")"; tag=$1; jar=$2
source $SCRATCH/s3env.sh
run() { timeout 120 java -Djava.awt.headless=true -jar "$jar" -H="$USE_RELEASE" -nogui -nr "$1.use" "$2.cmd" </dev/null 2>&1 | grep -v '^Picked up' | sed -E 's/ in [0-9.]+m?s/ in Ns/' > "out-$tag-$1-$2.txt"; }
run locked right; run wrong wrong; run annot right; run plain right; run locked env; run bad info; run noproc info; run noproc2 info; run race lost; run names names; run prepost info
