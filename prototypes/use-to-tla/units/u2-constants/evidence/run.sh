#!/bin/bash
# run.sh <jar> <model> <cmd>: runs USE without GUI and prints the transcript and exit code
H=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0
java -jar "$1" -H=$H -nogui -nr "$2" "$3" 2>&1 | grep -v "^Picked up"
echo "exit=${PIPESTATUS[0]}"
