#!/bin/bash
# runall.sh <tag> <use-gui.jar>: runs every U9b claim on one build, writes out-<tag>-<model>-<cmd>.txt here.
. "$SCRATCH/s3env.sh"
cd "$(dirname "$0")"
tag=$1; jar=$2
run() { java -jar "$jar" -H="$USE_RELEASE" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up ' > "out-$tag-${1%.use}-${2%.cmd}.txt"; }
rm -f written.soil
for p in $(ls *.cmd | grep -v -e setup -e replay); do
  m=$(head -1 "$p" | sed -n 's/^-- model: //p'); run "${m:-proc.use}" "$p"
done
[ -f written.soil ] && run proc.use replay.cmd
ls out-$tag-* | wc -l
