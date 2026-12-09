#!/usr/bin/env bash
# Phase E, unit E2: the environment, bounds and constants written in the USE model as @tla
# annotations, so that "tlaops model" translates a model with no settings file.
# Usage: analysis/phase-e/run-e2.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 4 runs run-e1.sh into <out dir>/e1,
# which builds the fork's USE home and the translator that checks 1 to 3 use.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
pd="$here/../phase-d"; e2="$here/e2"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 4. run-e1.sh, unchanged; it builds the USE home the checks below use"
"$here/run-e1.sh" "$out/e1" >"$out/e1.txt" 2>&1 && echo "run-e1.sh exit 0" | tee "$out/e1-exit.txt" || { echo "run-e1.sh FAILED"; tail -20 "$out/e1.txt"; exit 1; }
grep -E '^(byte-identical|  byte-identical|refusals|distinct states|use\.txt|same\.txt)|: (No error|Temporal)' "$out/e1.txt" | sed 's/^/  /'
use="$out/e1/d4b/d4a/d3/d2/use"
cd "$out"
mkdir src; cp "$pd"/*.use "$pd"/*.settings "$here"/counter.use "$here"/counter.settings src/
mkdir ann; cp "$e2"/*.use ann/; cp "$e2"/civstat-sym.settings src/

usecmd() { # <model> <cmd file>: USE runs in the model's folder, since tlaops reads the model by its file name
  (cd "$(dirname "$1")" && timeout 300 java -Djava.awt.headless=true -jar "$use/lib/use-gui.jar" -nogui -nr "$(basename "$1")" "$out/$2" </dev/null 2>&1) | grep -v '^Picked up' || true
}
tlaops() { # <model> <settings file | model> <out dir>
  local s="$2"; [ "$s" = model ] || s="$out/$s"
  printf 'tlaops %s %s\nexit\n' "$s" "$out/$3" >"gen-$3.cmd"
  usecmd "$1" "gen-$3.cmd" | grep 'tlaops:' | sed "s|$out/||g"
}

echo "== civstat: civstat.use of USE 7.5.0, annotated by e2/annotate.py"
civ="$USE_RELEASE/examples/soil/civstat/civstat.use"
cp "$civ" src/civstat.use
cp "$here/../../ops-probe/settings/civstat.settings" src/
ann() { python3 -I "$e2/annotate.py" "$@"; }
ann "$civ" ann/civstat.use 'model CivilStatusWorld' "domain_String=\"'Ada' 'Bob'\", invariants=\"every-state\"" \
  'class Person' 'objects="3", domain="objects undefined"' 'birth(aName' 'step="new call"' \
  'marry(aSpouse' 'step="call"' 'divorce()' 'step="call"' 'death()' 'step="call"'
ann "$civ" ann/civstat-sym.use 'model CivilStatusWorld' \
  "domain_String=\"'Ada' 'Bob'\", invariants=\"after Person::birth Person::marry\", bound_String=\"'Ada' 'Bob'\"" \
  'enum Gender' 'domain="#female #male"' 'class Person' 'objects="5", domain="objects undefined", symmetry="true"' \
  'birth(aName' "step=\"new call\", param_aName=\"'Ada'\"" 'marry(aSpouse' 'step="call"' 'divorce()' 'step="call", contract="true"' \
  'death()' 'step="call"' 'inv nameIsUnique' 'skip="true"' 'post isMarried' 'skip="true"' 'Person [0..1] role wife' 'skip="true"'
grep -c '@tla(' ann/civstat.use ann/civstat-sym.use | sed 's/^/  @tla lines: /'

echo "== 1. each annotated model alone gives the spec its original model gives with its settings file"
same=0; diffs=0; : >pairs.txt
# <annotated model>:<original model>:<settings>
for p in birth-labelled:birth-labelled:birth-labelled birth-refines:birth-labelled:refines birth-fixed-refines:birth-fixed:refines \
         bump:bump:bump bump-once:bump:bump-once bump-reuse:bump:bump-reuse incby:incby:incby transfer:transfer:transfer \
         copy:copy:copy refuse-if:refuse-if:refuse-if counter:counter:counter civstat:civstat:civstat civstat-sym:civstat:civstat-sym; do
  IFS=: read -r a m s <<<"$p"
  echo "  $a: $(tlaops "ann/$a.use" model "A-$a")" | tee -a pairs.txt
  echo "  $m + $s.settings: $(tlaops "src/$m.use" "src/$s.settings" "S-$a")" | tee -a pairs.txt
  [ -f "S-$a/UseOps.tla" ] || { echo "  no spec from $m + $s.settings"; exit 1; }
  for f in UseOps.tla UseOps.cfg UseOpsAtomic.tla; do
    [ -f "A-$a/$f" ] || [ -f "S-$a/$f" ] || continue
    if cmp -s "A-$a/$f" "S-$a/$f"; then same=$((same+1)); else diffs=$((diffs+1)); echo "  $a $f DIFFERENT"; fi
  done
done
atomic=$(ls A-*/UseOpsAtomic.tla | wc -l)
echo "  byte-identical files: $same, different: $diffs, of which UseOpsAtomic.tla: $atomic" | tee same.txt

echo "== 2. the file and the annotations together: kept when they agree, refused when they disagree"
echo "  agree: $(tlaops ann/birth-labelled.use src/birth-labelled.settings both)"
cmp -s both/UseOps.tla S-birth-labelled/UseOps.tla && cmp -s both/UseOps.cfg S-birth-labelled/UseOps.cfg \
  && echo "  agree: identical to the settings version" | tee conflict.txt || { echo "  agree: DIFFERENT"; exit 1; }
sed 's/objects Counter 1/objects Counter 2/' src/counter.settings >src/counter-2.settings
printf 'objects Bank 1\ndomain Integer 1\nstep new Bank\ncalls Bank::move 2\ninvariants after-calls\n' >src/transfer-after.settings
for p in counter:counter-2 bump:bump-once transfer:transfer-after; do
  a=${p%%:*}; s=${p#*:}
  r="$(tlaops "ann/$a.use" "src/$s.settings" "C-$a")"; echo "  $a + $s.settings: $r"
  if [ -f "C-$a/UseOps.tla" ]; then echo "  a spec was written despite the conflict"; exit 1; fi
  grep -q 'disagree on' <<<"$r" && echo "refused $a" >>conflict.txt
done
echo "  conflicts refused: $(grep -c '^refused' conflict.txt) of 3" | tee -a conflict.txt

echo "== 3. the fork's USE gives the same answers with and without the annotations"
plain() { python3 -I -c 'import re,sys; s=open(sys.argv[1],newline="").read(); open(sys.argv[2],"w",newline="").write(re.sub(r"[ \t]*@tla\((?:[^)\"]|\"[^\"]*\")*\)[ \t]*\r?\n", "", s))' "$1" "$2"; }
ok=0; bad=0
for a in birth-labelled birth-fixed-refines bump incby transfer copy refuse-if counter civstat civstat-sym; do
  plain "ann/$a.use" "plain-$a.use"
  grep -q '@tla(' "plain-$a.use" && { echo "  plain-$a.use still has an annotation"; exit 1; }
  c=$(grep -m1 -oE '^class [A-Za-z]+' "ann/$a.use" | cut -d' ' -f2)
  printf '!create x : %s\n!create y : %s\ncheck\nexit\n' "$c" "$c" >"check-$a.cmd"
  usecmd "ann/$a.use" "check-$a.cmd" | sed -E "s|$a\.use|MODEL|g; s/ in [0-9.]+m?s/ in Ns/" >"use-ann-$a.txt"
  usecmd "plain-$a.use" "check-$a.cmd" | sed -E "s|plain-$a\.use|MODEL|g; s/ in [0-9.]+m?s/ in Ns/" >"use-plain-$a.txt"
  grep -q 'checking invariants\|Checking' "use-ann-$a.txt" || { echo "  $a: no check output"; exit 1; }
  if cmp -s "use-ann-$a.txt" "use-plain-$a.txt"; then ok=$((ok+1)); else bad=$((bad+1)); diff "use-ann-$a.txt" "use-plain-$a.txt" | head -5 | sed 's/^/  /'; fi
done
echo "  USE transcripts identical: $ok, different: $bad" | tee use.txt

echo "== verdicts"
want() { grep -q -- "$2" "$1" && echo "$1: $2" || { echo "$1: missing '$2'"; exit 1; }; }
want e1-exit.txt 'run-e1.sh exit 0'
want same.txt 'different: 0,'
[ "$same" -ge 27 ] && [ "$atomic" -ge 2 ] && echo "same.txt: $same files, $atomic atomic specs" || { echo "same.txt: too few files"; exit 1; }
want conflict.txt 'identical to the settings version'
want conflict.txt 'conflicts refused: 3 of 3'
want use.txt 'identical: 10, different: 0'
