#!/bin/bash
# run.sh <jar> <model> <cmd>: runs USE on a model and a command file, stdin closed.
exec java -jar "$1" -H=$MV_CACHE/use/use-7.5.0 -nogui -nr "$2" "$3" </dev/null 2>&1 | grep -v "^Picked up "
