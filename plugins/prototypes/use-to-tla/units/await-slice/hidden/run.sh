#!/bin/bash
# run.sh <worktree>: builds USE from the worktree (offline, no tests), runs four end-to-end cases, prints PASS/FAIL per case
WT=$(cd "$1" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
MV_CACHE=${MV_CACHE:-$HOME/.cache/use4llm-gate}
(cd "$WT" && (mvn -q -B -o -pl use-core,use-gui -am package -DskipTests > "$HERE/build.log" 2>&1 || mvn -q -B -pl use-core,use-gui -am package -DskipTests > "$HERE/build.log" 2>&1))
status=0
for c in h1 h2 h3 h4; do
  java -jar "$WT/use-gui/target/use-gui.jar" -H="$MV_CACHE/use/use-7.5.0" -nogui -nr "$HERE/cases/$c.use" "$HERE/cases/$c.cmd" </dev/null 2>&1 \
    | grep -v '^Picked up' | grep -v '^USE version' | grep -v '^use>' | sed 's/^h[0-9]\.cmd> //' | grep -v '^$' > "$HERE/$c.actual"
  if diff -q "$HERE/cases/$c.expected" "$HERE/$c.actual" > /dev/null; then echo "PASS $c"; else echo "FAIL $c"; status=1; fi
done
[ $status = 0 ] && echo "ALL PASS" || echo "SOME FAIL"
exit $status
