#!/usr/bin/env bash
# Phase E, unit E3: the initial state written in the model. @tla(init="C::op") on the model, or
# "init C::op" in a settings file, makes Init the state after "new C" and then C::op on it.
# Usage: analysis/phase-e/run-e3.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Check 4 runs run-e2.sh into <out dir>/e2,
# which builds the fork's USE home and the translator that the other checks use.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"

echo "== 4a. run-e2.sh, unchanged; it builds the USE home the checks below use"
"$here/run-e2.sh" "$out/e2" >"$out/e2.txt" 2>&1 && echo "  run-e2.sh exit 0" || { echo "  run-e2.sh FAILED"; tail -20 "$out/e2.txt"; exit 1; }
grep -E '^  (byte-identical|conflicts refused|check transcripts|run-e1)' "$out/e2.txt" | sed 's/^/  /' || true
use="$out/e2/e1/d4b/d4a/d3/d2/use"
echo "== 4b. split-check.sh with 30 seeds"
"$here/../phase-f/split-check.sh" "$out/f" 30 >"$out/f.txt" 2>&1 && echo "  split-check.sh exit 0" || { echo "  split-check.sh FAILED"; tail -20 "$out/f.txt"; exit 1; }
tail -3 "$out/f.txt" | sed 's/^/  /'
echo "== part 1. no-silence.sh: tlaops writes a spec or refuses with a message"
"$here/no-silence.sh" "$use" "$out/ns" | sed 's/^/  /'
cd "$out"; mkdir m; cp "$here/e3/init.use" m/

usecmd() { # <model> <cmd file> [USE home]: USE starts in the model's folder
  (cd "$(dirname "$1")" && timeout 300 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$(basename "$1")" "$out/$2" </dev/null 2>&1) | grep -v '^Picked up' || true
}
tlaops() { # <model> <settings file | model> <out dir> [USE home]
  local s="$2"; [ "$s" = model ] || s="$out/$s"
  printf 'tlaops %s %s\nexit\n' "$s" "$out/$3" >"gen-$3.cmd"
  usecmd "$1" "gen-$3.cmd" "${4:-}" | grep 'tlaops:' | sed "s|$out/||g"
}
tlc() { # <dir> <module> <tag>: TLC with no deadlock check, since the probe's one step can run once
  (cd "$1" && java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -deadlock -metadir "st-$3" -config UseOps.cfg "$2" </dev/null >"tlc-$3.txt" 2>&1 || true)
}
variant() { # <name> <python replace pairs as old=>new;;...>: m/<name>.use from m/init.use
  python3 -I - m/init.use "m/$1.use" "$2" <<'PY'
import sys
s = open(sys.argv[1], newline='').read()
for pair in sys.argv[3].split(';;'):
    old, new = pair.split('=>')
    assert s.count(old) == 1, old
    s = s.replace(old, new)
open(sys.argv[2], 'w', newline='').write(s)
PY
}

echo "== 1. the probe: TLC finds 1 initial state, equal to USE's state after World::setup on an empty system"
echo "  $(tlaops m/init.use model gen)"
[ -f gen/UseOps.tla ] || { echo "  no spec"; exit 1; }
grep -E '^(EmptyState|InitObj|InitRun|ASSUME|InitState) ' gen/UseOps.tla | cut -c1-110 | sed 's/^/  /'
printf '!create w : World\n!w.setup()\ninfotla %s/use-state.txt s\ncheck\nexit\n' "$out" >use-init.cmd
usecmd m/init.use use-init.cmd >use-init.txt
# USE's object names become Obj("C"), the one live object of class C in InitState: each class has
# one object in the probe, and InitCheck asserts that InitState has one object of each class too.
mkcheck() { # <module name> <USE state line file> <python replace old=>new or empty>
  python3 -I - "$2" "gen/$1.tla" "$1" "$3" <<'PY'
import re, sys
line = open(sys.argv[1]).read().splitlines()[-1].split('\t')[1]
cls = re.findall(r'(O_\w+) :> "(\w+)"', line[line.index('cls |-> '):line.index(', att |-> ')])
names = [c for _, c in cls]
assert len(set(names)) == len(names), 'a class has two objects in USE'
for o, c in cls: line = re.sub(r'\b%s\b' % o, 'Obj("%s")' % c, line)
if sys.argv[4]:
    old, new = sys.argv[4].split('=>'); assert line.count(old) == 1; line = line.replace(old, new)
cs = '{' + ', '.join('"%s"' % c for c in names) + '}'
open(sys.argv[2], 'w').write(f'''---- MODULE {sys.argv[3]} ----
EXTENDS UseOps, FiniteSets
S == InitState
Obj(c) == CHOOSE o \\in S.objs : S.cls[o] = c
U == {line}
ASSUME \\A c \\in {cs} : Cardinality({{o \\in S.objs : S.cls[o] = c}}) = 1
ASSUME S.objs = U.objs
ASSUME \\A o \\in U.objs : S.cls[o] = U.cls[o]
ASSUME DOMAIN S.att = DOMAIN U.att
ASSUME \\A k \\in DOMAIN S.att : \\A o \\in S.objs \\cap DOMAIN S.att[k] :
         IF o \\in DOMAIN U.att[k] THEN S.att[k][o] = U.att[k][o] ELSE S.att[k][o] = Undef
ASSUME S.lnk = U.lnk
====
''')
PY
}
mkcheck InitCheck use-state.txt ''
mkcheck InitCheckWrong use-state.txt '"Account::balance" :> (Obj("Account") :> 7)=>"Account::balance" :> (Obj("Account") :> 8)'
tlc gen InitCheck ok; tlc gen InitCheckWrong wrong
init=$(grep -oE 'Finished computing initial states: [0-9]+ distinct' gen/tlc-ok.txt | grep -oE '[0-9]+' || echo none)
echo "  USE: $(grep -c 'O_' use-state.txt) state line, $(grep -oE 'checked [0-9]+ invariants?.*failures' use-init.txt)"
echo "  TLC on InitCheck: initial states $init; $(grep -cE 'Assumption .* is false' gen/tlc-ok.txt || true) false assumptions; $(grep -hE 'No error has been found|distinct states found' gen/tlc-ok.txt | head -2 | tr '\n' ' ')"
echo "  control, USE's balance changed to 8: $(grep -oE 'Assumption line [0-9]+.* of module InitCheckWrong is false' gen/tlc-wrong.txt || echo 'no assumption failed')"
[ "$init" = 1 ] && grep -q 'No error has been found' gen/tlc-ok.txt && ! grep -qE 'Assumption .* is false' gen/tlc-ok.txt \
  && grep -qE 'Assumption line [0-9]+.* of module InitCheckWrong is false' gen/tlc-wrong.txt || { echo "  check 1 FAILED"; exit 1; }
echo "check 1: 1 initial state, equal to USE's; the control is caught" | tee verdicts.txt

echo "== 2. an invariant that the initial state breaks: TLC reports it at state 1"
variant broken 'a.balance := 7=>a.balance := 0 - 7'
echo "  $(tlaops m/broken.use model broken)"
printf '!create w : World\n!w.setup()\ncheck\nexit\n' >use-broken.cmd
echo "  USE: $(usecmd m/broken.use use-broken.cmd | grep -E "notNegative|failures" | tr '\n' ' ')"
(cd broken && java -XX:+UseParallelGC -cp "$TLA2TOOLS" tlc2.TLC -workers 1 -deadlock -metadir st -config UseOps.cfg UseOps </dev/null >tlc.txt 2>&1 || true)
# TLC prints a trace of one state, the initial one, with no "State 1:" header.
trace=$(sed -n '/is violated/,$p' broken/tlc.txt | grep -c '^/\\ st = ' || true)
echo "  TLC: $(grep -hE 'is violated' broken/tlc.txt | head -1) trace states: $trace"
grep -qE 'Invariant .*notNegative.* is violated by the initial state' broken/tlc.txt && [ "$trace" = 1 ] || { echo "  check 2 FAILED"; exit 1; }
echo "check 2: violated at state 1" | tee -a verdicts.txt

echo "== 3. an init the translator cannot handle is refused, with a message and no spec"
variant named "p := new Person;=>p := new Person('ada');"
variant param 'setup()=>setup(n : Integer)'
variant nopool $'@tla(objects="1")\nclass World=>class World'
variant noop 'init="World::setup"=>init="World::build"'
refused=0
for v in named param nopool noop; do
  r="$(tlaops "m/$v.use" model "R-$v")"; echo "  $v: $r"
  [ ! -f "R-$v/UseOps.tla" ] && grep -q "init World::.* refused: " <<<"$r" && refused=$((refused+1))
done
echo "check 3: refused with a message and no spec: $refused of 4" | tee -a verdicts.txt
[ "$refused" = 4 ] || exit 1

echo "== the settings form: init in a file gives the same spec; a file and the model that disagree are refused"
variant noinit 'init="World::setup", =>'
printf 'init World::setup\n' >file.settings; printf 'init World::build\n' >other.settings
echo "  file: $(tlaops m/noinit.use file.settings file)"
for f in UseOps.tla UseOps.cfg; do cmp -s "file/$f" "gen/$f" || { echo "  file $f DIFFERENT"; exit 1; }; done
r="$(tlaops m/init.use other.settings conflict)"; echo "  conflict: $r"
[ ! -f conflict/UseOps.tla ] && grep -q 'disagree on init' <<<"$r" || { echo "  conflict not refused"; exit 1; }
echo "settings form: byte-identical spec, conflict refused" | tee -a verdicts.txt

echo "== USE gives the same answers with and without the annotations"
python3 -I -c 'import re,sys; s=open(sys.argv[1],newline="").read(); open(sys.argv[2],"w",newline="").write(re.sub(r"[ \t]*@tla\((?:[^)\"]|\"[^\"]*\")*\)[ \t]*\r?\n", "", s))' m/init.use m/plain.use
grep -c '@tla' m/plain.use >/dev/null && { echo "  @tla left in plain.use"; exit 1; } || true
printf '!create w : World\n!w.setup()\ncheck\ninfo state\nexit\n' >use-same.cmd
mask() { sed -E 's/[0-9]+(\.[0-9]+)?m?s\b/<t>/g; s/(init|plain)\.use/<model>/g'; }
usecmd m/init.use use-same.cmd | mask >use-annotated.txt; usecmd m/plain.use use-same.cmd | mask >use-plain.txt
cmp -s use-annotated.txt use-plain.txt && echo "USE: check and info state identical, $(wc -l <use-plain.txt) lines" | tee -a verdicts.txt \
  || { diff use-annotated.txt use-plain.txt | head; exit 1; }

echo "== 4c. models without init: the translator at 151cc6c and this one write the same files"
mkdir base-src
if [ -n "${E3_BASE_SRC:-}" ]; then # a folder with the translator of 151cc6c (the build downloads it: no .git needed)
	mkdir base-src/translator && cp -rL "$E3_BASE_SRC/." base-src/translator/
else
	git -C "$(git -C "$here" rev-parse --show-toplevel)" archive 151cc6c "$(git -C "$tr" rev-parse --show-prefix)" | tar -x -C base-src
fi
cp -r "$use" base-use
bt="$(find base-src -type d -name translator | head -1)"
"$bt/build.sh" base-use >base-build.txt 2>&1
cp "$bt/build/use2tla.jar" base-use/lib/plugins/
e2="$out/e2"; same=0; diffs=0
for p in birth-labelled:birth-labelled birth-refines:birth-labelled:refines birth-fixed-refines:birth-fixed:refines \
         bump:bump bump-once:bump:bump-once bump-reuse:bump:bump-reuse incby:incby transfer:transfer \
         copy:copy refuse-if:refuse-if counter:counter civstat:civstat civstat-sym:civstat:civstat-sym; do
  IFS=: read -r a m s <<<"$p"; s="${s:-$a}"
  for form in "$e2/ann/$a.use:model:A-$a" "$e2/src/$m.use:$e2/src/$s.settings:S-$a"; do
    IFS=: read -r mod set dir <<<"$form"
    for side in new old; do
      home="$use"; [ "$side" = old ] && home="$out/base-use"
      printf 'tlaops %s %s\nexit\n' "$set" "$out/$side-$dir" >"gen-$side-$dir.cmd"
      usecmd "$mod" "gen-$side-$dir.cmd" "$home" >/dev/null
    done
    [ -f "new-$dir/UseOps.tla" ] || { echo "  no spec for $dir"; exit 1; }
    for f in UseOps.tla UseOps.cfg UseOpsAtomic.tla; do
      [ -f "old-$dir/$f" ] || [ -f "new-$dir/$f" ] || continue
      if cmp -s "old-$dir/$f" "new-$dir/$f"; then same=$((same+1)); else diffs=$((diffs+1)); echo "  $dir $f DIFFERENT"; fi
    done
  done
done
echo "check 4: byte-identical files: $same, different: $diffs" | tee -a verdicts.txt
[ "$diffs" = 0 ] && [ "$same" -gt 0 ] || exit 1
echo "== all checks pass"
