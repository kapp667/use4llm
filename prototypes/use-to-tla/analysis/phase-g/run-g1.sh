#!/usr/bin/env bash
# Phase G, unit G1: one concurrent model, a locked transfer between two accounts run by two
# callers, written once in USE with @tla annotations and no settings file. TLC judges the
# generated spec against the hand-written PlusCal specs Transfer.tla and TransferRacy.tla.
# Usage: analysis/phase-g/run-g1.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 0. build the fork, a USE home with its jars, and the translator against it"
(cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
cp -r "$rel" "$out/use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$out/use/lib/"
cp "$fork/use-gui/target/use-gui.jar" "$out/use/lib/use-gui.jar"
rm -f "$out/use/lib/plugins"/ModelValidatorPlugin*.jar "$out/use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$out/use" >"$out/build.txt" 2>&1
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"
cp "$here"/*.use "$here"/*.tla "$out/"
cd "$out"

usecmd() { timeout 120 java -Djava.awt.headless=true -jar "$out/use/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlaops() { # <model> <out dir>: the model alone, no settings file
  printf 'tlaops model %s\nexit\n' "$out/$2" >"gen-$2.cmd"
  usecmd "$1" "gen-$2.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir> <module> <cfg> <log> [TLC options]
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "${@:5}" "$2" </dev/null >"$4" 2>&1 || true)
  grep -hE 'is violated|was violated|distinct states found|No error has been found' "$1/$4" | sed 's/^/  /' | tee "$1/$4.verdict"
  echo "  trace states: $(grep -cE '^State [0-9]+:' "$1/$4" || true)" | tee -a "$1/$4.verdict"
}
fairpatch() { # <gen dir> <patched dir>: the workaround for gap 1, recorded in phase-g.md
  mkdir -p "$2"
  sed 's|^Spec == Init /\\ \[\]\[Next\]_vars$|Spec == Init /\\ [][Next]_vars /\\ WF_vars(Next)|' "$1/UseOps.tla" >"$2/UseOps.tla"
  { echo "SPECIFICATION Spec"; grep -vE '^(INIT|NEXT) ' "$1/UseOps.cfg"; } >"$2/UseOps.cfg"
  cp "$1/types.tsv" "$2/"
  diff "$1/UseOps.tla" "$2/UseOps.tla" | sed 's/^/  patch: /' || true
}

echo "== generate both models; locked-nofair.use is locked.use without its fair annotation"
sed 's/, fair="weak")/)/' locked.use >locked-nofair.use
sed 's/, fair="weak")/)/' racy.use >racy-nofair.use
tlaops locked.use locked; tlaops locked-nofair.use nofair; tlaops racy.use racy; tlaops racy-nofair.use racy-nofair
for d in locked racy; do
  grep -E '^(property|fairness)|refused' "$d/ops.tsv" | sed "s/^/  $d ops.tsv: /" || true
  grep -E '^(SPECIFICATION|INIT|NEXT|INVARIANT|PROPERTY)' "$d/UseOps.cfg" | sed "s/^/  $d cfg: /"
done
echo "-- gap 1: fair=\"weak\" on a labelled operation leaves no trace in the output"
same=0; for f in UseOps.tla UseOps.cfg ops.tsv; do cmp -s "locked/$f" "nofair/$f" && same=$((same+1)); cmp -s "racy/$f" "racy-nofair/$f" && same=$((same+1)); done
grep -cE 'WF_|SF_' locked/UseOps.tla racy/UseOps.tla | sed 's/^/  WF or SF in /' || true
echo "  files equal with and without fair: $same of 6" | tee gap1.txt

echo "== hand-written PlusCal specs, translated with pcal.trans"
mkdir hand; cp Transfer.tla TransferRacy.tla hand/
(cd hand && for m in Transfer TransferRacy; do java -cp "$tla" pcal.trans -nocfg "$m.tla" </dev/null 2>&1 | grep -E 'written|rror'; done)
printf 'SPECIFICATION Spec\nINVARIANT Total\nINVARIANT AtMostOne\nPROPERTY BusyLeadsToIdle\n' >hand/fair.cfg
printf 'SPECIFICATION UnfairSpec\nINVARIANT Total\nINVARIANT AtMostOne\nPROPERTY BusyLeadsToIdle\n' >hand/unfair.cfg
printf 'SPECIFICATION Spec\nINVARIANT Total\n' >hand/racy.cfg

echo "== 1. locked model, with fairness: no error on the invariants and the leadsTo property"
fairpatch locked fair
echo "-- generated, fair patched in"; tlc fair UseOps UseOps.cfg tlc.txt -dump gen
echo "-- hand-written Transfer.tla, Spec"; tlc hand Transfer fair.cfg tlc-fair.txt -dump pcal
echo "-- projection onto abstract states"
python3 -I "$here/project.py" fair/gen.dump hand/pcal.dump | sed 's/^/  /' | tee projection.txt

echo "== 3. locked model, without fairness: the leadsTo property is violated"
echo "-- generated, as tlaops writes it"; tlc locked UseOps UseOps.cfg tlc.txt
echo "-- hand-written Transfer.tla, UnfairSpec"; tlc hand Transfer unfair.cfg tlc-unfair.txt

echo "== 2. racy model: the conserved total is violated, and the trace replays in USE"
echo "-- generated"; tlc racy UseOps UseOps.cfg tlc-UseOps.txt
echo "-- hand-written TransferRacy.tla"; tlc hand TransferRacy racy.cfg tlc-racy.txt
python3 -I "$tr/scripts/replay.py" commands racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" >racy/replay.cmd
usecmd racy/racy.segments.use racy/replay.cmd >racy/replay.txt
python3 -I "$tr/scripts/replay.py" header | sed 's/^/  /'
python3 -I "$tr/scripts/replay.py" compare racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" racy/replay.txt racy/UseOps.cfg racy \
  | sed 's/^/  /' | tee replay.tsv
echo "-- gap 2: compare judges Bank::total in every state, though @tla(at=\"quiescent\") restricts it to idle callers"
awk -F'\t' '$3 == $4 && $5 == 0 && $6 ~ /Bank::total/ && $7 ~ /Bank::total/ {
  n = split($11, d, / \| /); ok = 1
  for (i = 1; i <= n; i++) if (d[i] !~ /^ *step [0-9]+: TLC: invariant Bank::total holds, USE: violated$/) ok = 0
  print (ok ? "  states equal: " $4 " of " $3 ", USE errors: 0, verdicts that differ: " ($8 - $9) ", each a mid-call Bank::total" : "  replay differs beyond gap 2") }' replay.tsv | tee replay.txt

echo "== 4. the fork's USE loads both models, and check fails nothing on the initial state"
printf 'check\n!create bank : Bank\ncheck\nexit\n' >check.cmd
: >use.txt
for m in locked racy; do
  usecmd "$m.use" check.cmd | sed -E 's/ in [0-9.]+m?s/ in Ns/' >"use-$m.txt"
  grep -E 'checking|FAILED|rror' "use-$m.txt" | sed "s/^/  $m: /"
  if grep -qiE 'error|failed' "use-$m.txt"; then echo "$m: error or failure" | tee -a use.txt
  else echo "$m: $(grep -c 'checking invariant (' "use-$m.txt") invariant checks, no failure" | tee -a use.txt; fi
done

echo "== verdicts"
want() { grep -qE -- "$2" "$1" && echo "$1: $2" || { echo "$1: missing '$2'"; exit 1; }; }
states() { grep -oE '[0-9]+ distinct states found' "$1" | head -1; }
want gap1.txt 'equal with and without fair: 6 of 6'
want fair/tlc.txt.verdict 'No error has been found'
want hand/tlc-fair.txt.verdict 'No error has been found'
want projection.txt 'same abstract states once the bank exists: True'
want projection.txt 'distinct st equal PlusCal states in every shared abstract state: True'
echo "distinct states: generated $(states fair/tlc.txt), hand-written $(states hand/tlc-fair.txt)"
want locked/tlc.txt.verdict 'Temporal property Prop_Bank_busy_leadsTo was violated'
want hand/tlc-unfair.txt.verdict 'Temporal property BusyLeadsToIdle was violated'
want racy/tlc-UseOps.txt.verdict 'Invariant Inv_Bank_total is violated'
want hand/tlc-racy.txt.verdict 'Invariant Total is violated'
want replay.txt 'states equal: ([0-9]+) of \1, USE errors: 0, verdicts that differ: 2, each a mid-call'
want use.txt '^locked: [0-9]+ invariant checks, no failure'
want use.txt '^racy: [0-9]+ invariant checks, no failure'
echo "run-g1.sh: all verdicts hold"
