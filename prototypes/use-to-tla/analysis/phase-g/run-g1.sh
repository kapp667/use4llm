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
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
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
probe() { # <gen dir> <spec> <log>: the per-caller probe, a hand-written property over the generated module
  printf -- '---- MODULE Probe ----\nEXTENDS UseOps\n\\* Once the bank exists (its step new is not fair), each call record runs its debit segment infinitely often.\nEachCallerRuns == [](Pool_Bank \\cap st.objs # {} => \\A o \\in Pool_BankTransferCall : []<>(o \\in st.objs /\\ st.att["BankTransferCall::pc"][o] = "debit"))\nWholeSF == Init /\\ [][Next]_vars /\\ SF_vars(Next)\n====\n' >"$1/Probe.tla"
  { grep -vE '^(SPECIFICATION|INIT|NEXT|INVARIANT|PROPERTY) ' "$1/UseOps.cfg"; echo "SPECIFICATION $2"; echo "PROPERTY EachCallerRuns"; } >"$1/probe-$2.cfg"
  tlc "$1" Probe "probe-$2.cfg" "$3"
}

echo "== generate the models; X-nofair.use is X.use without its fair annotation, locked-strong.use has fair=\"strong\""
sed 's/, fair="weak")/)/' locked.use >locked-nofair.use
sed 's/, fair="weak")/)/' racy.use >racy-nofair.use
sed 's/fair="weak"/fair="strong"/' locked.use >locked-strong.use
tlaops locked.use locked; tlaops locked-nofair.use nofair; tlaops racy.use racy; tlaops racy-nofair.use racy-nofair; tlaops locked-strong.use strong
for d in locked racy; do
  grep -E '^(property|fairness)|refused' "$d/ops.tsv" | sed "s/^/  $d ops.tsv: /" || true
  grep -E '^(SPECIFICATION|INIT|NEXT|INVARIANT|PROPERTY)' "$d/UseOps.cfg" | sed "s/^/  $d cfg: /"
done
grep -A1 '^Spec ==' locked/UseOps.tla | sed 's/^/  locked: /'
echo "-- fair=\"weak\" on a labelled operation reaches the spec, per call record"
fr=0; for d in locked racy strong; do
  grep -qE '^fairness	Bank::transfer	translated' "$d/ops.tsv" && grep -qE '^  /\\ \\A self \\in Pool_BankTransferCall : [WS]F_vars\(' "$d/UseOps.tla" \
    && grep -qx 'SPECIFICATION Spec' "$d/UseOps.cfg" && fr=$((fr+1))
done
nf=0; for d in nofair racy-nofair; do grep -qE 'WF_|SF_' "$d/UseOps.tla" || nf=$((nf+1)); done
echo "  per-caller fairness in $fr of 3 fair models, none in $nf of 2 models without fair" | tee gap1.txt

echo "== hand-written PlusCal specs, translated with pcal.trans"
mkdir hand; cp Transfer.tla TransferRacy.tla hand/
(cd hand && for m in Transfer TransferRacy; do java -cp "$tla" pcal.trans -nocfg "$m.tla" </dev/null 2>&1 | grep -E 'written|rror'; done)
printf 'SPECIFICATION Spec\nINVARIANT Total\nINVARIANT AtMostOne\nPROPERTY BusyLeadsToIdle\n' >hand/fair.cfg
printf 'SPECIFICATION UnfairSpec\nINVARIANT Total\nINVARIANT AtMostOne\nPROPERTY BusyLeadsToIdle\n' >hand/unfair.cfg
printf 'SPECIFICATION Spec\nINVARIANT Total\n' >hand/racy.cfg

echo "== 1. locked model, with fairness: no error on the invariants and the leadsTo property"
echo "-- generated, as tlaops writes it"; tlc locked UseOps UseOps.cfg tlc.txt -dump gen
echo "-- hand-written Transfer.tla, Spec"; tlc hand Transfer fair.cfg tlc-fair.txt -dump pcal
echo "-- projection onto abstract states"
python3 -I "$here/project.py" locked/gen.dump hand/pcal.dump | sed 's/^/  /' | tee projection.txt

echo "== 3. locked model, without fairness: the leadsTo property is violated"
echo "-- generated, as tlaops writes it"; tlc nofair UseOps UseOps.cfg tlc.txt
echo "-- hand-written Transfer.tla, UnfairSpec"; tlc hand Transfer unfair.cfg tlc-unfair.txt

echo "== 5. probe: per-caller fairness against fairness of the whole step, on EachCallerRuns"
echo "-- fair=\"strong\", generated: SF per call record"; probe strong Spec tlc-probe.txt
echo "-- SF_vars(Next), the whole step, over the same module"; probe strong WholeSF tlc-whole.txt
echo "-- fair=\"weak\", generated: WF per call record"; probe locked Spec tlc-probe.txt

echo "== 2. racy model: the conserved total is violated, and the trace replays in USE"
echo "-- generated"; tlc racy UseOps UseOps.cfg tlc-UseOps.txt
echo "-- hand-written TransferRacy.tla"; tlc hand TransferRacy racy.cfg tlc-racy.txt
python3 -I "$tr/scripts/replay.py" commands racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" >racy/replay.cmd
usecmd racy/racy.segments.use racy/replay.cmd >racy/replay.txt
python3 -I "$tr/scripts/replay.py" header | sed 's/^/  /'
python3 -I "$tr/scripts/replay.py" compare racy/tlc-UseOps.txt "$out/racy" "$out/racy/dump.tsv" racy/replay.txt racy/UseOps.cfg racy \
  | sed 's/^/  /' | tee replay.tsv
echo "-- compare judges Bank::total, marked @tla(at=\"quiescent\"), only where no call is open, as TLC does"
awk -F'\t' '$6 ~ /Bank::total/ && $7 ~ /Bank::total/ {
  print "  states equal: " $4 " of " $3 ", USE errors: " $5 ", verdicts that agree: " $9 " of " $8 }' replay.tsv | tee replay.txt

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
want gap1.txt 'per-caller fairness in 3 of 3 fair models, none in 2 of 2 models without fair'
want locked/tlc.txt.verdict 'No error has been found'
want hand/tlc-fair.txt.verdict 'No error has been found'
want projection.txt 'same abstract states once the bank exists: True'
want projection.txt 'distinct st equal PlusCal states in every shared abstract state: True'
echo "distinct states: generated $(states locked/tlc.txt), hand-written $(states hand/tlc-fair.txt)"
want nofair/tlc.txt.verdict 'Temporal property Prop_Bank_busy_leadsTo was violated'
want hand/tlc-unfair.txt.verdict 'Temporal property BusyLeadsToIdle was violated'
want strong/tlc-probe.txt.verdict 'No error has been found'
want strong/tlc-whole.txt.verdict 'Temporal property EachCallerRuns was violated'
want locked/tlc-probe.txt.verdict 'Temporal property EachCallerRuns was violated'
want racy/tlc-UseOps.txt.verdict 'Invariant Inv_Bank_total is violated'
want hand/tlc-racy.txt.verdict 'Invariant Total is violated'
want replay.txt 'states equal: ([0-9]+) of \1, USE errors: 0, verdicts that agree: ([0-9]+) of \2$'
want use.txt '^locked: [0-9]+ invariant checks, no failure'
want use.txt '^racy: [0-9]+ invariant checks, no failure'
echo "run-g1.sh: all verdicts hold"
