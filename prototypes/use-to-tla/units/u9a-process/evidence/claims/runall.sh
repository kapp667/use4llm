#!/bin/bash
# runall.sh <tag> <use-gui.jar>: runs every U9a claim on one build, writes out-<tag>-<model>-<cmd>.txt here.
. $SCRATCH/s3env.sh
cd "$(dirname "$0")"
tag=$1; jar=$2
run() { java -jar "$jar" -H="$USE_RELEASE" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up ' > "out-$tag-${1%.use}-${2%.cmd}.txt"; }
rm -f written.soil
run race.use race.cmd
run race.use serial.cmd
run race.use errors.cmd
run race.use write.cmd
[ -f written.soil ] && run race.use replay.cmd
run locked.use locked.cmd
run stuck.use stuck.cmd
run loop.use loop.cmd
run bad.use info.cmd
run names.use names.cmd
ls out-$tag-* | wc -l
