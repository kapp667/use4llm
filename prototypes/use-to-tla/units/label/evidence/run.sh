#!/bin/bash
# Usage: bash run.sh model.use script.cmd   (runs the worktree's USE, no GUI)
W=$SCRATCH/d1/worktree
H=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0
java -jar $W/bazel-bin/use-assembly/use_home/lib/use-gui.jar -H=$H -nogui -nr "$1" "$2" 2>&1 | grep -v _JAVA_OPTIONS
echo "exit=${PIPESTATUS[0]}"
