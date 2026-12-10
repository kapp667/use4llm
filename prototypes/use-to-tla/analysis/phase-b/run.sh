#!/usr/bin/env bash
# Phase B: rerun the segment-form probe. Usage: analysis/phase-b/run.sh <out dir>
# USE_HOME: an unpacked USE 7.5.0; TLA2TOOLS: tla2tools.jar. Builds the translator from translator/.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; use="${USE_HOME:?set USE_HOME}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
"$tr/build.sh" "$use" >/dev/null
rm -rf "$out"; mkdir -p "$out/use"; cp "$here"/*.use "$here"/*.settings "$here"/*.cmd "$here"/BirthPcal.* "$out/"
cp -r "$use/lib" "$use/etc" "$use/oclextensions" "$out/use/"
rm -f "$out/use/lib/plugins"/ModelValidatorPlugin*.jar "$out/use/lib/plugins"/use2tla*.jar
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"
cd "$out"
usecmd() { timeout 120 java -Djava.awt.headless=true -jar use/lib/use-gui.jar -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlc() { # <dir> <cfg> [-dump file]
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$2" -config "$2.cfg" "${@:3}" "${M:-UseOps}" </dev/null >"tlc-$2.txt" 2>&1 || true)
  grep -hE 'is violated|distinct states found|depth of the complete|No error has been found' "$1/tlc-$2.txt"
}
echo "== 1. USE 7.5, interleaved calls, then the serial control"
usecmd birth-segments.use scenario.cmd | grep -E "nameIsUnique|Bag"
usecmd birth-segments.use scenario-serial.cmd | grep -E "nameIsUnique|Bag|-> false|precondition in"
for r in seg:birth-segments:segments atom:birth-atomic:atomic tgt:birth-target:target; do
  IFS=: read -r d m s <<<"$r"
  printf 'tlaops %s %s\nexit\n' "$out/$s.settings" "$out/$d" >"gen-$d.cmd"
  usecmd "$m.use" "gen-$d.cmd" | grep 'tlaops:'
  grep -v '^INVARIANT' "$d/UseOps.cfg" >"$d/Full.cfg"
  echo "== 2. TLC, $d, invariant"; tlc "$d" UseOps
  echo "== 2. TLC, $d, full graph"; tlc "$d" Full -dump full-dump
  if grep -q 'is violated' "$d/tlc-UseOps.txt"; then
    echo "== 4. replay of the $d counterexample in USE"
    python3 -I "$tr/scripts/replay.py" commands "$d/tlc-UseOps.txt" "$out/$d" "$out/$d/dump.tsv" >"$d/replay.cmd"
    usecmd "$m.use" "$d/replay.cmd" >"$d/replay.txt"
    python3 -I "$tr/scripts/replay.py" header
    python3 -I "$tr/scripts/replay.py" compare "$d/tlc-UseOps.txt" "$out/$d" "$out/$d/dump.tsv" "$d/replay.txt" "$d/UseOps.cfg" "$d"
  fi
done
echo "== 3. PlusCal, two processes, labels check and write"
mkdir -p pcal; cp BirthPcal.tla BirthPcal.cfg pcal/
(cd pcal && java -cp "$tla" pcal.trans -nocfg BirthPcal.tla >/dev/null)
grep -v '^INVARIANT' pcal/BirthPcal.cfg >pcal/Full.cfg
M=BirthPcal tlc pcal BirthPcal; sed -n '/is violated/,/distinct states/p' pcal/tlc-BirthPcal.txt | grep -E '^State|names ='
M=BirthPcal tlc pcal Full -dump full-dump
echo "== 3. the two state graphs on one abstract state"
python3 -I "$here/project.py" seg/full-dump.dump pcal/full-dump.dump
