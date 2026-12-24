#!/bin/bash
# run.sh <base|try> <model> <cmd>: runs USE without GUI with stdin closed, prints the transcript and the exit code
W=$SCRATCH/await/work
java -jar $W/$1/bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$MV_CACHE/use/use-7.5.0 -nogui -nr "$2" "$3" </dev/null 2>&1 | grep -v "^Picked up"
echo "exit=${PIPESTATUS[0]}"
