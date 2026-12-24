#!/bin/bash
# run.sh <use-gui.jar> <model> <cmd>: runs USE on the model with setup.inc (or the file $SETUP names) before the command file.
D=$(cd "$(dirname "$0")" && pwd); J=$1; M=$2; C=$3
T=$(mktemp -d)/run; cat "${SETUP:-$D/setup.inc}" "$C" > "$T"
java -jar "$J" -H="${USE_HOME:?set USE_HOME to a USE 7.5.0 release}" -nogui -nr "$M" "$T" < /dev/null 2>&1 | grep -v '^Picked up'
rm -rf "$(dirname "$T")"
