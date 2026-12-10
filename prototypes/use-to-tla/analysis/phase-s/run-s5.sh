#!/usr/bin/env bash
# Phase S, unit S5: the model states TLC's VIEW, ACTION_CONSTRAINT and CHECK_DEADLOCK, and the
# angle form <<A>>_v, as @tla annotations. TLC alone judges them. For each key the generated spec
# and a hand-written spec (s5/Judge.tla, s5/JudgeFlip.tla) must give the same TLC verdict and the
# same number of states, and with a view on n and k the same states; two mutants of the
# translator and a broken judge must fail. A view next to an invariant is refused (#195).
# Usage: analysis/phase-s/run-s5.sh <out dir>
# USE_FORK, USE_RELEASE and TLA2TOOLS as for run-d2.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; fork="${USE_FORK:?set USE_FORK}"; rel="${USE_RELEASE:?set USE_RELEASE}"; tla="${TLA2TOOLS:?set TLA2TOOLS}"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }

echo "== 0. build the fork, USE homes with its jars, and the translator against them"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
cp -r "$rel" "$out/use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$out/use/lib/"
cp "$fork/use-gui/target/use-gui.jar" "$out/use/lib/use-gui.jar"
rm -f "$out/use/lib/plugins"/ModelValidatorPlugin*.jar "$out/use/lib/plugins"/use2tla*.jar
cp -r "$out/use" "$out/use-mutdl"; cp -r "$out/use" "$out/use-mutang"
"$tr/build.sh" "$out/use" >"$out/build.txt" 2>&1
cp "$tr/build/use2tla.jar" "$out/use/lib/plugins/"
# The broken variants are copies of the translator source, patched here and built into their own
# USE homes. The source under $tr is not touched.
mutant() { # <name> <USE home>; then the caller patches $out/mut-<name>/.../Ops.java before build_mutant
  mkdir "$out/mut-$1"; cp -r "$tr/build.sh" "$tr/plugin" "$out/mut-$1/"
}
build_mutant() { "$out/mut-$1/build.sh" "$out/use-mut$1" >"$out/build-mut$1.txt" 2>&1; cp "$out/mut-$1/build/use2tla.jar" "$out/use-mut$1/lib/plugins/"; }
mutant dl; ops="$out/mut-dl/plugin/src/org/tzi/use/plugin/tla/Ops.java"
grep -qF 'c.append(set.checkDeadlock ? "CHECK_DEADLOCK TRUE\n" : "CHECK_DEADLOCK FALSE\n");' "$ops" || fail "the mutation site of CHECK_DEADLOCK is missing from Ops.java"
sed -i 's|c.append(set.checkDeadlock ? "CHECK_DEADLOCK TRUE\\n" : "CHECK_DEADLOCK FALSE\\n");|c.append("CHECK_DEADLOCK FALSE\\n"); // mutant: fixed|' "$ops"
grep -qF 'c.append("CHECK_DEADLOCK FALSE\n"); // mutant' "$ops" || fail "the CHECK_DEADLOCK mutation did not apply"
build_mutant dl
mutant ang; ops="$out/mut-ang/plugin/src/org/tzi/use/plugin/tla/Ops.java"
grep -qF ')>>_st\n\n")' "$ops" || fail "the mutation site of the angle form is missing from Ops.java"
sed -i 's|)>>_st\\n\\n")|)>>_vars\\n\\n")|' "$ops"
build_mutant ang
mkdir "$out/w"; cp "$here"/s5/* "$out/w/"; cd "$out/w"

usecmd() { # <model> <cmd file> [USE home]
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$out/use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlaops() { # <model> <name> [USE home]: writes $out/w/<name>
  printf 'tlaops model %s\nexit\n' "$out/w/$2" >"gen-$2.cmd"
  usecmd "$1" "gen-$2.cmd" "${3:-$out/use}" | grep 'tlaops:' | sed "s|$out/||g" || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
states() { grep -E 'distinct states found' "$1" | sed -E 's/.* ([0-9]+) distinct states found.*/\1/'; }
sany() { # <dir> <module>
  (cd "$1" && java -cp "$tla" tla2sany.SANY "$2.tla" >sany.txt 2>&1) || { tail -20 "$1/sany.txt"; fail "SANY rejects $1/$2.tla"; }
  ! grep -qE 'rror' "$1/sany.txt" || { tail -20 "$1/sany.txt"; fail "SANY reports an error in $1/$2.tla"; }
}
mk() { # <name> <keys>: s5.use with the keys added to its model annotation (raw text, no escaping layer)
  KEYS="$2" perl -pe 's/\@tla\(init="C::setup"\)/\@tla(init="C::setup", $ENV{KEYS})/' s5.use >"$1.use"
  cmp -s s5.use "$1.use" && fail "the variant $1 changed nothing" || true
}
variant() { # <name> [USE home]: translates <name>.use, checks no refusal and SANY
  tlaops "$1.use" "$1" "${2:-$out/use}" | sed 's/^/  /'
  [ "$(grep -cE '	refused' "$1/ops.tsv" || true)" = 0 ] || { cat "$1/ops.tsv"; fail "$1 has refused rows"; }
  sany "$1" UseOps
}
VIEWN='view="<<st.att[\"C::n\"]>>"'
VIEWNK='view="<<st.att[\"C::n\"], st.att[\"C::k\"]>>"'
ACK='actionConstraint="st'"'"'.att[\"C::k\"][O_C1] <= 1"'
judgecfg() { printf 'SPECIFICATION Spec\n%sCHECK_DEADLOCK %s\n' "$2" "$3" >"j/$1.cfg"; }
mkdir j; cp Judge.tla JudgeFlip.tla j/

echo "== 1. USE: the dead end of s5.use and the values of flip.use"
reach='!create c1 : C\n!c1.setup()\n!c1.inc()\n!c1.inc()\n!c1.tick()\n!c1.tick()\n'
printf "$reach"'?c1.n\n?c1.k\n!c1.inc()\nexit\n' >use.cmd
printf "$reach"'!c1.tick()\nexit\n' >use2.cmd
usecmd s5.use use.cmd >use.txt; usecmd s5.use use2.cmd >use2.txt
[ "$(grep -E '^-> [0-9]+ : Integer' use.txt | tr -d '\n')" = '-> 2 : Integer-> 2 : Integer' ] || { cat use.txt; fail "USE gives other values for n and k"; }
grep -q 'precondition in operation call `C::inc(self:c1)'"'"' does not hold' use.txt || { cat use.txt; fail "USE enables inc in the dead end"; }
grep -q 'precondition in operation call `C::tick(self:c1)'"'"' does not hold' use2.txt || { cat use2.txt; fail "USE enables tick in the dead end"; }
echo "  after two inc and two tick, n = k = 2 and USE refuses a third inc and a third tick (the dead end)"
printf '!create c1 : C\n!c1.setup()\n!c1.flip()\n?c1.b\n!c1.noop()\n?c1.b\n!c1.flip()\n?c1.b\nexit\n' >useflip.cmd
usecmd flip.use useflip.cmd >useflip.txt
[ "$(grep -E '^-> (true|false) : Boolean' useflip.txt | sed -E 's/-> ([a-z]+).*/\1/' | tr '\n' ' ')" = 'true true false ' ] || { cat useflip.txt; fail "USE gives other values for b"; }
echo "  flip: b = true, noop: b = true, flip: b = false"

echo "== 2. CHECK_DEADLOCK: the dead end is reported with the key, and not without it"
cp s5.use base.use; variant base
grep -q '^CHECK_DEADLOCK FALSE$' base/UseOps.cfg || fail "base: the cfg changed without a key"
tlc base UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' base/tlc.txt || { tail -20 base/tlc.txt; fail "base: TLC finds an error"; }
mk dl 'checkDeadlock="true"'; variant dl
grep -q '^CHECK_DEADLOCK TRUE$' dl/UseOps.cfg || fail "dl: the cfg has no CHECK_DEADLOCK TRUE"
tlc dl UseOps UseOps.cfg tlc.txt
grep -q 'Deadlock reached' dl/tlc.txt || { tail -20 dl/tlc.txt; fail "dl: TLC reports no deadlock"; }
judgecfg JudgeBase '' FALSE; judgecfg JudgeDL '' TRUE
tlc j Judge JudgeBase.cfg judge-base.txt; tlc j Judge JudgeDL.cfg judge-dl.txt
grep -q 'No error has been found' j/judge-base.txt || { tail -20 j/judge-base.txt; fail "the judge reports an error without the key"; }
grep -q 'Deadlock reached' j/judge-dl.txt || { tail -20 j/judge-dl.txt; fail "the judge reports no deadlock"; }
echo "  generated and judge: no error without the key, 'Deadlock reached' with CHECK_DEADLOCK TRUE"
echo "  the dead end in the generated trace:"; grep -E 'att|^State' dl/tlc.txt | tail -3 | cut -c1-160 | sed 's/^/    /' || true

echo "== 3. VIEW: k lies outside the view, so TLC counts the values of n"
mk view "$VIEWN"; variant view
grep -q '^VIEW View$' view/UseOps.cfg || fail "view: the cfg has no VIEW"
grep -q '^View == <<st.att\["C::n"\]>>$' view/UseOps.tla || { grep -n View view/UseOps.tla; fail "view: the operator is not the text of the annotation"; }
tlc view UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' view/tlc.txt || { tail -20 view/tlc.txt; fail "view: TLC finds an error"; }
tlc base UseOps UseOps.cfg tlc-nov.txt
vs=$(states view/tlc.txt); bs=$(states base/tlc-nov.txt)
judgecfg JudgeView 'VIEW ViewN
' FALSE; tlc j Judge JudgeView.cfg judge-view.txt
grep -q 'No error has been found' j/judge-view.txt || { tail -20 j/judge-view.txt; fail "the judge with a view reports an error"; }
js=$(states j/judge-view.txt); echo "  generated with the view: $vs states, without it: $bs, judge with ViewN: $js"
[ -n "$vs" ] && [ "$vs" = "$js" ] || fail "view: state counts differ, generated '$vs', judge '$js'"
[ "$bs" -gt "$vs" ] || fail "view: the view does not reduce the count"
# The count under a view on n cannot see tick (#197). With a view that drops only the log
# variable last, the states on (n, k) of the generated spec must be the judge's states, and a
# broken judge whose tick adds 7 must differ.
nk() { # <state graph dump>: the distinct (n, k) of its states, generated or judge
  python3 -I -c 'import re, sys
t = open(sys.argv[1]).read(); out = set()
for b in re.split(r"\nState \d+[^\n]*\n", "\n" + t)[1:]:
    st = re.search(r"^/\\ st = (.*)$", b, re.M)
    if st: v = [re.search(r"\"C::%s\" :> \(O_C1 :> (-?\d+)\)" % a, st.group(1)) for a in "nk"]
    else: v = [re.search(r"^/\\ %s = (-?\d+)" % a, b, re.M) for a in "nk"]
    if None not in v: out.add(tuple(int(m.group(1)) for m in v))
print(" ".join("%d,%d" % x for x in sorted(out)))' "$1"
}
mk vnk "$VIEWNK"; variant vnk
(cd vnk && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-tlc -dump graph -config UseOps.cfg UseOps </dev/null >tlc.txt 2>&1 || true)
judgecfg JudgeNK 'VIEW ViewNK
' FALSE
(cd j && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-nk -dump nk -config JudgeNK.cfg Judge </dev/null >judge-nk.txt 2>&1 || true)
gnk=$(nk vnk/graph.dump); jnk=$(nk j/nk.dump)
[ -n "$gnk" ] && [ "$gnk" = "$jnk" ] || fail "view: the states on (n, k) differ, generated {$gnk}, judge {$jnk}"
echo "  generated and judge, with a view on n and k: the same $(echo "$gnk" | wc -w) states {$gnk}"
mkdir jbad; sed "s/k' = k + 1/k' = k + 7/" Judge.tla >jbad/Judge.tla; cmp -s Judge.tla jbad/Judge.tla && fail "the broken judge changed nothing"
cp j/JudgeView.cfg j/JudgeNK.cfg jbad/
(cd jbad && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-v -config JudgeView.cfg Judge </dev/null >judge-view.txt 2>&1 || true)
(cd jbad && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir st-nk -dump nk -config JudgeNK.cfg Judge </dev/null >judge-nk.txt 2>&1 || true)
bv=$(states jbad/judge-view.txt); bnk=$(nk jbad/nk.dump)
[ "$bv" = "$vs" ] || fail "the broken judge gives another count under the view on n: '$bv', expected the blind '$vs'"
[ -n "$bnk" ] && [ "$bnk" != "$gnk" ] || fail "the broken judge with k' = k + 7 reaches the generated states on (n, k): {$bnk}"
echo "  broken judge, k' = k + 7: the count under the view on n is still $bv, but its states on (n, k) are {$bnk}. Caught"

echo "== 4. ACTION_CONSTRAINT: tick stops after k = 1 (with a view on n and k, to compare counts)"
mk ac "$ACK, $VIEWNK"; variant ac
grep -q '^ACTION_CONSTRAINT ActionConstraint$' ac/UseOps.cfg || fail "ac: the cfg has no ACTION_CONSTRAINT"
grep -q "^ActionConstraint == st'.att\[\"C::k\"\]\[O_C1\] <= 1$" ac/UseOps.tla || { grep -n ActionC ac/UseOps.tla; fail "ac: the operator is not the text of the annotation"; }
tlc ac UseOps UseOps.cfg tlc.txt
grep -q 'No error has been found' ac/tlc.txt || { tail -20 ac/tlc.txt; fail "ac: TLC finds an error"; }
as=$(states ac/tlc.txt); ns=$(states vnk/tlc.txt)
judgecfg JudgeAC 'VIEW ViewNK
ACTION_CONSTRAINT AC
' FALSE; tlc j Judge JudgeAC.cfg judge-ac.txt
grep -q 'No error has been found' j/judge-ac.txt || { tail -20 j/judge-ac.txt; fail "the judge with a constraint reports an error"; }
js=$(states j/judge-ac.txt); echo "  generated with the constraint: $as states, without it: $ns, judge: $js"
[ -n "$as" ] && [ "$as" = "$js" ] || fail "ac: state counts differ, generated '$as', judge '$js'"
[ "$ns" -gt "$as" ] || fail "ac: the constraint does not reduce the count"

echo "== 5. the angle form: a step that changes the variables happens infinitely often"
sed 's/fair="weak")$/fair="weak", angle="true")/' s5.use >tickangle.use; variant tickangle
grep -q '^Prop_C_tick_angle == \[\]<><<(' tickangle/UseOps.tla || fail "tickangle: no angle property"
grep -q '^PROPERTY Prop_C_tick_angle$' tickangle/UseOps.cfg || fail "tickangle: the cfg has no PROPERTY"
tlc tickangle UseOps UseOps.cfg tlc.txt
judgecfg JudgeAngle 'PROPERTY PropTick
' FALSE; tlc j Judge JudgeAngle.cfg judge-angle.txt
grep -Eq 'Temporal propert(y|ies) .*(was|were) violated' tickangle/tlc.txt || { tail -20 tickangle/tlc.txt; fail "tickangle: TLC does not violate it (tick dies at k = 2)"; }
grep -Eq 'Temporal propert(y|ies) .*(was|were) violated' j/judge-angle.txt || { tail -20 j/judge-angle.txt; fail "the judge does not violate PropTick"; }
echo "  tick, enabled only while k < 2: violated in the generated spec and in the judge"
flipangle() { # <op>: the model flip.use with angle on <op>
  perl -0pe "s/(fair=\"weak\")(\)\n  $1\()/\$1, angle=\"true\"\$2/" flip.use >"flip-$1.use"
  cmp -s flip.use "flip-$1.use" && fail "flip-$1: no annotation was added"
  tlaops "flip-$1.use" "flip-$1" "${2:-$out/use}" | sed 's/^/  /'
  [ "$(grep -cE '	refused' "flip-$1/ops.tsv" || true)" = 0 ] || { cat "flip-$1/ops.tsv"; fail "flip-$1 has refused rows"; }
  sany "flip-$1" UseOps; tlc "flip-$1" UseOps UseOps.cfg tlc.txt
}
flipangle flip; flipangle noop
judgecfg JudgeFlip 'PROPERTY PropFlip
' FALSE; judgecfg JudgeNoopP 'PROPERTY PropNoop
' FALSE
tlc j JudgeFlip JudgeFlip.cfg judge-flip.txt; tlc j JudgeFlip JudgeNoopP.cfg judge-noop.txt
grep -q 'No error has been found' flip-flip/tlc.txt || { tail -20 flip-flip/tlc.txt; fail "flip: TLC does not hold <<flip>>_st infinitely often"; }
grep -q 'No error has been found' j/judge-flip.txt || { tail -20 j/judge-flip.txt; fail "the judge does not hold PropFlip"; }
grep -Eq 'Temporal propert(y|ies) .*(was|were) violated' flip-noop/tlc.txt || { tail -20 flip-noop/tlc.txt; fail "noop: TLC holds <<noop>>_st, which never changes a variable"; }
grep -Eq 'Temporal propert(y|ies) .*(was|were) violated' j/judge-noop.txt || { tail -20 j/judge-noop.txt; fail "the judge holds PropNoop"; }
echo "  flip holds and noop is violated, in the generated spec and in the judge"

echo "== 6. liveness with a view or a constraint is refused, never run unsound"
sed 's|fair="weak")|fair="weak", angle="true")|;s|@tla(init="C::setup")|@tla(init="C::setup", view="<<st.objs>>")|' s5.use >refuse.use
tlaops refuse.use refuse | sed 's/^/  /'
grep -qE '^property	view	refused' refuse/ops.tsv || { cat refuse/ops.tsv; fail "a view next to a liveness property is not refused"; }
! grep -q '^VIEW' refuse/UseOps.cfg || fail "the refused view reached the cfg"

echo "== 6b. a view next to an invariant is refused (#195): TLC would skip the invariant on a state whose view it saw"
mk vinv "invariants=\"every-state\", $VIEWN"
printf '\nconstraints\ncontext C\n  inv kSmall: self.k < 2\n' >>vinv.use
tlaops vinv.use vinv | sed 's/^/  /'
grep -qE '^property	view	refused	.*Inv_C_kSmall' vinv/ops.tsv || { cat vinv/ops.tsv; fail "a view next to an invariant is not refused with the invariant's name"; }
grep -q '^INVARIANT Inv_C_kSmall$' vinv/UseOps.cfg || fail "vinv: the cfg does not check kSmall"
! grep -q '^VIEW' vinv/UseOps.cfg || fail "vinv: the refused view reached the cfg"
sany vinv UseOps; tlc vinv UseOps UseOps.cfg tlc.txt
grep -q 'Invariant Inv_C_kSmall is violated' vinv/tlc.txt || { tail -20 vinv/tlc.txt; fail "vinv: TLC does not report the violation of kSmall"; }
echo "  $(grep -E '^property	view	refused' vinv/ops.tsv | cut -f5 | cut -c1-150)..."
echo "  TLC: $(grep -m1 'Invariant Inv_C_kSmall is violated' vinv/tlc.txt)"

echo "== 7. the broken variants"
mk dlmut 'checkDeadlock="true"'; variant dlmut "$out/use-mutdl"
tlc dlmut UseOps UseOps.cfg tlc.txt
if grep -q 'Deadlock reached' dlmut/tlc.txt; then fail "the CHECK_DEADLOCK mutant still reports the deadlock"; fi
grep -q 'No error has been found' dlmut/tlc.txt || { tail -20 dlmut/tlc.txt; fail "dlmut: unexpected TLC output"; }
echo "  CHECK_DEADLOCK fixed at FALSE: TLC finds no error, the judge reports 'Deadlock reached': caught"
flipangle noop "$out/use-mutang"
grep -q 'No error has been found' flip-noop/tlc.txt || { tail -20 flip-noop/tlc.txt; fail "the angle mutant is not run"; }
echo "  subscript vars (which holds the log variable last) in place of st: noop holds, the judge violates PropNoop: caught"
echo "== S5 verdicts: all present"
