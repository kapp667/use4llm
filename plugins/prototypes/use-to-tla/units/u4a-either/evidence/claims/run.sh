#!/bin/bash
# run.sh <jar> <model> <cmd> : runs USE on model with setup.inc then cmd
source $SCRATCH/s3env.sh
cd "$(dirname "$0")"; cat ${SETUP:-setup.inc} "$3" > $SCRATCH/u4a/work/in.cmd
java -jar "$1" -H=$USE_RELEASE -nogui -nr "$2" $SCRATCH/u4a/work/in.cmd < /dev/null 2>&1 | grep -v '^Picked up'
