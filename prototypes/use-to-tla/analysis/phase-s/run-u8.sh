#!/usr/bin/env bash
# Phase S, unit U8: SOIL's await at any depth of one operation body. A call runs through an await
# that holds, as USE does, and stops at the await only when it is false: Split writes each await
# as a segment for the blocked call, and runs its code in the same step where the call reaches it
# and the condition holds. On three toys, a consumer that loops on an await in a while body
# labelled Turn (u8/loop.use), an await in the then branch of an if (u8/if.use) and the busy repro
# of #196 (u8/busy.use), USE, the generated spec and the hand-written PlusCal judges u8/Loop.tla,
# u8/If.tla and u8/Busy.tla agree. Loop and if compare every state, projected onto the toy's
# attributes, with no state left out; USE runs every order of the toy's actions in one batch per
# toy. Busy compares the verdict on its invariant: USE's check, TLC on the generated spec and TLC
# on the judge find no violation. The loop toy without its label, which would loop inside one
# step, and an await inside a nested block are refused with a message. Three mutant translators,
# patched in copies of the source in the out dir, fail: one keeps a step boundary before an await
# that holds and violates busy's invariant, one runs through an await whose condition is false
# and takes from an empty buffer in the loop toy, and one whose await segment guards nothing
# takes from an empty buffer in the if toy.
# Usage: analysis/phase-s/run-u8.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u8/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutants"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
mutant() { # <name> <old> <new>: a copy of the translator source with old replaced by new, built into $out/<name>-use
  mkdir "$out/$1-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/$1-tr/"
  cp -r "$out/use" "$out/$1-use"; rm -f "$out/$1-use/lib/plugins"/use2tla*.jar
  python3 -I -c 'import sys
p, old, new = sys.argv[1:4]; s = open(p).read()
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, new))' "$out/$1-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" "$2" "$3"
  "$out/$1-tr/build.sh" "$out/$1-use" >"$out/$1-build.txt" 2>&1 || { tail "$out/$1-build.txt"; fail "the mutant $1 does not build"; }
  cp "$out/$1-tr/build/use2tla.jar" "$out/$1-use/lib/plugins/"
}
# The boundary mutant: no segment is run through, so every await keeps a step boundary before it.
mutant mut "run.put(e.getKey(), runThrough(e.getValue(), segs, path, c, op));" "run.put(e.getKey(), e.getValue());"
# The guard mutant: the run-through ignores the await's condition, so a call never stops at it.
mutant mutc "if (!t.isEmpty() && t.get(0) instanceof Guard g) out.add(" "if (false && t.get(0) instanceof Guard g) out.add("
# The segment guard mutant: an await segment that guards nothing, as in run-await.sh.
mutant mut2 "if (!s.body().isEmpty() && s.body().get(0) instanceof Guard g)" "if (!s.body().isEmpty() && s.body().get(0) instanceof Guard g) if (false)"

usecmd() { # <model> <cmd file> <USE home>
  timeout 600 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
gen() { # <dir> <model> <out name> [USE home]: tlaops and TLC
  printf 'tlaops model %s\nexit\n' "$1/$3" >"$1/$3.cmd"
  (cd "$1" && usecmd "$2" "$3.cmd" "${4:-}") | grep 'tlaops:' | sed "s|$out/||g" >"$1/$3-msg.txt" || true
  [ -f "$1/$3/UseOps.tla" ] && tlc "$1/$3" UseOps UseOps.cfg tlc.txt || true
}
judge() { # <dir> <module> [extra cfg line]: the PlusCal judge translated and run
  mkdir -p "$1"; cp "$here/u8/$2.tla" "$1/"; { cat "$here/u8/Judge.cfg"; printf '%s' "${3:-}"; } >"$1/$2.cfg"
  (cd "$1" && java -cp "$tla" pcal.trans -nocfg "$2.tla" >pcal.txt 2>&1) || { cat "$1/pcal.txt"; fail "$2: pcal.trans"; }
  tlc "$1" "$2" "$2.cfg" tlc.txt
  grep -q 'No error has been found' "$1/tlc.txt" || { tail -20 "$1/tlc.txt"; fail "$2: TLC on the judge"; }
}
# One toy: <case> <judge module>. The generated spec, the judge and USE's batch, every state compared.
toy() {
  local d="$out/w/$1" j="$out/w/$1/judge"; mkdir -p "$d"
  cp "$here/u8/$1.use" "$d/"; gen "$d" "$1.use" gen
  grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$1: the toy has refused rows"; }
  grep -q 'pre whenAwait1: self.target.n > 0' "$d/gen/$1.segments.use" || fail "$1: segment Await1 has no await guard"
  grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "$1: TLC on the generated spec"; }
  judge "$j" "$2"
  local n; n="$(proj cmds "$1" "$d/schedules.cmd")"
  (cd "$d" && usecmd "$1.use" schedules.cmd) >"$d/use.txt"
  [ "$(grep -c 'blocked at await' "$d/use.txt")" -gt 0 ] || fail "$1: no USE order blocks the call"
  grep -q 'is still blocked' "$d/use.txt" || fail "$1: USE never refuses a resume"
  jv="$(proj tlc "$1" "$j/graph.dump")"; gv="$(proj tlc "$1" "$d/gen/graph.dump")"; uv="$(proj use "$1" "$d/use.txt")"
  [ "$gv" = "$jv" ] || fail "$1: the generated spec reaches {$gv}, the judge {$jv}"
  [ "$uv" = "$jv" ] || fail "$1: USE reaches {$uv}, the judge {$jv}"
  echo "  $1: $(cat "$d/gen-msg.txt" | head -1)"
  echo "  $1: $n orders in one USE run, $(grep -c 'blocked at await' "$d/use.txt") blocks, $(grep -c 'is still blocked' "$d/use.txt") refused resumes"
  echo "  $1: USE, generated spec and judge reach the same $(echo "$jv" | wc -w) states {$jv}, every state of each counted"
}
# The segment of an operation in a segment model: <file> <segment>
segment() { sed -n "/^  $2(/,/^  end/p" "$1"; }

echo "== 2. the loop toy: an await in the while body labelled Turn; segments Turn and Await1"
toy loop Loop
seg="$out/w/loop/gen/loop.segments.use"
grep -q "consume_Turn()" "$seg" && grep -q "consume_Await1()" "$seg" || fail "loop: the segments Turn and Await1 are missing"
segment "$seg" consume_Turn | grep -q "if self.target.n > 0 then" || fail "loop: the turn does not run through the await when it holds"
segment "$seg" consume_Await1 | grep -q "self.pc := 'Turn'" || fail "loop: Await1 does not go back to the loop test"
loopv="$jv"

echo "== 3. the if toy: an await in a then branch, run through when it holds; no segment After1"
toy if If
seg="$out/w/if/gen/if.segments.use"
grep -q "guarded_After1()" "$seg" && fail "if: the statement after the if keeps a segment of its own"
segment "$seg" guarded_entry | grep -q "if target.n > 0 then" || fail "if: the entry does not run through the await when it holds"
ifv="$jv"

echo "== 4. the busy toy (#196): busy := true; await true; busy := false, with inv idle: not busy"
d="$out/w/busy"; mkdir -p "$d"; cp "$here/u8/busy.use" "$d/"
printf '!create b : B\n!b.take()\ncheck -d\n?b.busy\nexit\n' >"$d/use.cmd"
(cd "$d" && usecmd busy.use use.cmd) >"$d/use.txt"
grep -q 'checked 1 invariant.*0 failures' "$d/use.txt" || { cat "$d/use.txt"; fail "busy: USE's check finds a failure"; }
grep -q '^-> false : Boolean' "$d/use.txt" || { cat "$d/use.txt"; fail "busy: busy is not false after take() in USE"; }
gen "$d" busy.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "busy: the toy has refused rows"; }
grep -q '^INVARIANT Inv_B_idle$' "$d/gen/UseOps.cfg" || fail "busy: the cfg does not check idle"
grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "busy: TLC on the generated spec"; }
judge "$d/judge" Busy 'INVARIANT Idle
'
echo "  busy: USE's check has 0 failures and busy is false; TLC finds no violation of Inv_B_idle and of the judge's Idle"

echo "== 5. refused with a message: the loop toy without its label, an await inside a nested block"
d="$out/w/nolabel"; mkdir -p "$d"; sed 's/^    label Turn: while self.got/    while self.got/' "$here/u8/loop.use" >"$d/loop.use"
cmp -s "$d/loop.use" "$here/u8/loop.use" && fail "the unlabelled variant changed nothing"
gen "$d" loop.use gen
grep -q 'split refused Buf::consume: a while that holds an await must carry a label' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "nolabel: no refusal message"; }
[ ! -f "$d/gen/UseOps.tla" ] || fail "nolabel: a spec was written"
echo "  nolabel: $(head -1 "$d/gen-msg.txt")"
d="$out/w/block"; mkdir -p "$d"; cp "$here/u8/block.use" "$d/"
printf 'tlaops model %s\nexit\n' "$d/gen" >"$d/gen.cmd"
(cd "$d" && usecmd block.use gen.cmd) >"$d/use.txt"
grep -q 'split refused Buf::blockwait: an await inside a nested block is not handled' "$d/use.txt" || { cat "$d/use.txt"; fail "block: no refusal message"; }
echo "  block: $(grep -m1 'split refused' "$d/use.txt" | sed "s|$out/||g")"

echo "== 6. the broken variants"
d="$out/w/busy"; gen "$d" busy.use gen-mut "$out/mut-use"
grep -q ' 0 refused' "$d/gen-mut-msg.txt" || { cat "$d/gen-mut-msg.txt"; fail "the boundary mutant refuses the toy"; }
grep -q 'Invariant Inv_B_idle is violated' "$d/gen-mut/tlc.txt" || { tail -20 "$d/gen-mut/tlc.txt"; fail "the boundary mutant does not violate idle"; }
echo "  boundary mutant, a step boundary before an await that holds: TLC reports Inv_B_idle violated; USE and the judge hold it. Caught"
d="$out/w/loop"; gen "$d" loop.use gen-mutc "$out/mutc-use"
grep -q ' 0 refused' "$d/gen-mutc-msg.txt" || { cat "$d/gen-mutc-msg.txt"; fail "the guard mutant refuses the toy"; }
mv="$(proj tlc loop "$d/gen-mutc/graph.dump")"
[ "$mv" != "$loopv" ] || fail "the guard mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' -1,' || fail "the guard mutant reaches no state with n < 0: {$mv}"
echo "  guard mutant, the run-through ignores the condition: {$mv}; judge: {$loopv}. The comparison fails: n goes below 0"
d="$out/w/if"; gen "$d" if.use gen-mut2 "$out/mut2-use"
grep -q ' 0 refused' "$d/gen-mut2-msg.txt" || { cat "$d/gen-mut2-msg.txt"; fail "the segment guard mutant refuses the toy"; }
grep -q 'pre whenAwait1' "$d/gen-mut2/if.segments.use" && fail "the segment guard mutant keeps the await guard"
mv="$(proj tlc if "$d/gen-mut2/graph.dump")"
[ "$mv" != "$ifv" ] || fail "the segment guard mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' -1,' || fail "the segment guard mutant reaches no state with n < 0: {$mv}"
echo "  segment guard mutant, the await segment guards nothing: {$mv}; judge: {$ifv}. The comparison fails: n goes below 0"
echo "U8 OK"
