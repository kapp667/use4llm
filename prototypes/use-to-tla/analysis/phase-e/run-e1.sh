#!/usr/bin/env bash
# Phase E, unit E1: fairness and temporal properties written in the USE model as @tla annotations,
# judged by TLC on the generated spec and on the hand-written Counter.tla.
# Usage: analysis/phase-e/run-e1.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 6 runs run-d4b.sh into <out dir>/d4b,
# which runs run-d4a.sh, run-d3.sh and run-d2.sh and builds the fork, the USE home and the translator.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tr="$here/../../translator"; pd="$here/../phase-d"
out="${1:?out dir}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"; : "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 6a. run-d4b.sh, unchanged; it runs run-d4a.sh, run-d3.sh and run-d2.sh and builds what the checks below use"
"$pd/run-d4b.sh" "$out/d4b" >"$out/d4b.txt" 2>&1 && echo "run-d4b.sh exit 0" || { echo "run-d4b.sh FAILED"; exit 1; }
grep -E 'lines that differ|is violated|distinct states found|trace states|found verbatim|identical|DIFFERENT|tlaops:|exit 0|FAILED|last state|^(plain|quiescent|lost):|\.(txt|tsv): |agree' "$out/d4b.txt" | sed "s|$out/d4b/||g"
cd "$out"
cp "$here"/*.use "$here"/*.settings "$here"/Counter.tla "$pd"/*.use "$pd"/*.settings .
use=d4b/d4a/d3/d2/use

usecmd() { timeout 120 java -Djava.awt.headless=true -jar "$2/lib/use-gui.jar" -nogui -nr "$1" "$3" </dev/null 2>&1 | grep -v '^Picked up' || true; }
tlaops() { # <model> <settings> <out dir> [<USE home>]
  printf 'tlaops %s %s\nexit\n' "$out/$2" "$out/$3" >"gen-$3.cmd"
  usecmd "$1" "${4:-$use}" "gen-$3.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
  grep -hE 'violated|^[0-9]+ states generated|No error has been found|^Error' "$1/$4" | sed 's/^/  /'
  echo "  trace states: $(grep -cE '^State [0-9]+:' "$1/$4" || true), stuttering or loop: $(grep -cE 'Stuttering|Back to state' "$1/$4" || true)"
}
gen() { # <dir> <PROPERTY>: TLC on the generated spec, its cfg cut down to this one property
  { grep -v '^PROPERTY' "$1/UseOps.cfg"; echo "PROPERTY $2"; } >"$1/$2.cfg"
  echo "-- generated $1, $2"; tlc "$1" UseOps "$2.cfg" "tlc-$2.txt" | tee "$1-$2.txt"
}
hand() { # <SPECIFICATION> <PROPERTY>
  printf 'SPECIFICATION %s\nPROPERTY %s\nCHECK_DEADLOCK FALSE\n' "$1" "$2" >"hand-$1-$2.cfg"
  echo "-- hand-written Counter.tla, $1, $2"; tlc . Counter "hand-$1-$2.cfg" "tlc-hand-$1-$2.txt" | tee "hand-$1-$2.txt"
}

echo "== generate: counter.use (fair inc), without its fair annotation, and with a control property"
grep -v '@tla(fair' counter.use >unfair.use
sed 's/^  isThree()/  @tla(property="eventually")\n  isThree()/' counter.use >control.use
tlaops counter.use counter.settings fair
tlaops unfair.use counter.settings unfair
tlaops control.use counter.settings control
grep -E '^(SPECIFICATION|INIT|PROPERTY)' fair/UseOps.cfg | sed 's/^/  fair cfg: /'
grep -E '^Spec ==' -A1 fair/UseOps.tla | sed 's/^/  /'
grep -E '^Prop_' fair/UseOps.tla | sed 's/^/  /'

echo "== 1. eventually, without fairness: violated"
gen unfair Prop_Counter_isTwo_property; hand Spec Eventually
echo "== 2. eventually, with fair=\"weak\": holds"
gen fair Prop_Counter_isTwo_property; hand FairSpec Eventually
echo "== 3. leadsTo, without then with fairness"
gen unfair Prop_Counter_isZero_leadsTo; hand Spec LeadsTo
gen fair Prop_Counter_isZero_leadsTo; hand FairSpec LeadsTo
echo "-- always, with fairness"
gen fair Prop_Counter_inRange_property
echo "== 4. control: eventually isThree, with fairness: violated"
gen control Prop_Counter_isThree_property; hand FairSpec Control

echo "== refusals: each annotation the translator cannot honour is a refused row of ops.tsv"
tlaops refused.use refused.settings refused
grep -E '^(property|fairness)' refused/ops.tsv | sed 's/^/  /' | tee refusals.txt
if grep -qE '^PROPERTY|WF_|SF_' refused/UseOps.cfg refused/UseOps.tla; then echo "a refused annotation reached the spec"; exit 1; fi

echo "== 5. the fork's USE on the annotated model, against the same model without annotations"
grep -v '@tla(' counter.use >plain.use
printf '!create c : Counter\ncheck\n!c.inc()\n!c.inc()\n? c.isTwo()\n? c.isZero()\ncheck\nexit\n' >check.cmd
usecmd counter.use "$use" check.cmd | sed -E 's/counter\.use/MODEL/; s/ in [0-9.]+m?s/ in Ns/' >use-annotated.txt
usecmd plain.use "$use" check.cmd | sed -E 's/plain\.use/MODEL/; s/ in [0-9.]+m?s/ in Ns/' >use-plain.txt
grep -E 'checking|checked|FAILED|^-> ' use-annotated.txt | sed 's/^/  /'
if cmp -s use-annotated.txt use-plain.txt; then echo "  USE transcripts identical with and without the annotations" | tee use.txt
else diff use-annotated.txt use-plain.txt | sed 's/^/  /'; echo "  USE transcripts DIFFERENT" | tee use.txt; fi
grep -qiE 'error|failed|FAILED' use-annotated.txt && echo "  USE reports an error or a failure" | tee -a use.txt || echo "  no error, no failure" | tee -a use.txt

echo "== 6b. models without the new annotations: the translator at 472836e and this one write the same files"
mkdir base-src
if [ -n "${E1_BASE_SRC:-}" ]; then # a folder with the translator of 472836e (the build downloads it: no .git needed)
	mkdir base-src/translator && cp -rL "$E1_BASE_SRC/." base-src/translator/
else
	git -C "$(git -C "$here" rev-parse --show-toplevel)" archive 472836e "$(git -C "$tr" rev-parse --show-prefix)" | tar -x -C base-src
fi
cp -r "$use" base-use
bt="$(find base-src -type d -name translator | head -1)"
"$bt/build.sh" base-use >base-build.txt 2>&1
cp "$bt/build/use2tla.jar" base-use/lib/plugins/
same=0; diffs=0
for p in plain:counter bump:bump bump:bump-once bump:bump-reuse copy:copy incby:incby transfer:transfer refuse-if:refuse-if \
         refuse-while:refuse-while birth-labelled:birth-labelled birth-labelled:refines birth-fixed:refines; do
  m=${p%%:*}; s=${p#*:}
  tlaops "$m.use" "$s.settings" "new-$m-$s" >/dev/null; tlaops "$m.use" "$s.settings" "old-$m-$s" base-use >/dev/null
  for f in UseOps.tla UseOps.cfg UseOpsAtomic.tla; do
    [ -f "old-$m-$s/$f" ] || [ -f "new-$m-$s/$f" ] || continue
    if cmp -s "old-$m-$s/$f" "new-$m-$s/$f"; then same=$((same+1)); else diffs=$((diffs+1)); echo "  $m $s $f DIFFERENT"; fi
  done
done
echo "  byte-identical files: $same, different: $diffs" | tee same.txt

echo "== verdicts"
want() { grep -q -- "$2" "$1" && echo "$1: $2" || { echo "$1: missing '$2'"; exit 1; }; }
states() { grep -oE '[0-9]+ distinct states found' "$1" | head -1; }
want unfair-Prop_Counter_isTwo_property.txt 'Temporal propert.* violated'
want unfair-Prop_Counter_isTwo_property.txt 'stuttering or loop: [1-9]'
want hand-Spec-Eventually.txt 'Temporal propert.* violated'
want hand-Spec-Eventually.txt 'stuttering or loop: [1-9]'
want fair-Prop_Counter_isTwo_property.txt 'No error has been found'
want hand-FairSpec-Eventually.txt 'No error has been found'
[ "$(states fair-Prop_Counter_isTwo_property.txt)" = "$(states hand-FairSpec-Eventually.txt)" ] \
  && echo "distinct states, generated and hand-written: $(states hand-FairSpec-Eventually.txt)" || { echo "distinct states differ"; exit 1; }
want unfair-Prop_Counter_isZero_leadsTo.txt 'Temporal propert.* violated'
want hand-Spec-LeadsTo.txt 'Temporal propert.* violated'
want fair-Prop_Counter_isZero_leadsTo.txt 'No error has been found'
want hand-FairSpec-LeadsTo.txt 'No error has been found'
want fair-Prop_Counter_inRange_property.txt 'No error has been found'
want control-Prop_Counter_isThree_property.txt 'Temporal propert.* violated'
want hand-FairSpec-Control.txt 'Temporal propert.* violated'
[ "$(wc -l <refusals.txt)" -eq 7 ] && grep -c refused refusals.txt | grep -qx 7 && echo "refusals.txt: 7 refused rows" || { echo "refusals.txt: expected 7 refused rows"; exit 1; }
want use.txt 'identical'; want use.txt 'no error, no failure'
want same.txt 'different: 0'
