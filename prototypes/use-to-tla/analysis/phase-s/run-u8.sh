#!/usr/bin/env bash
# Phase S, unit U8: SOIL's await at any depth of one operation body. Split writes each await as a
# segment of its own, as PlusCal with a label right before it, and names the while and the
# statement after an if that PlusCal would need a label on. On two toys, a consumer that loops on
# an await in a while body (u8/loop.use) and an await in the then branch of an if (u8/if.use),
# USE, the generated spec and the hand-written PlusCal judges u8/Loop.tla and u8/If.tla reach
# the same states, projected onto the toy's attributes, counting a spec state only when the call
# is at its start, at an await or done (USE runs a call atomically through the rest). USE runs
# every order of the toy's actions in one batch per toy. The loop toy with its while labelled
# reaches the same states. An await inside a nested block is refused with a message. A mutant
# translator, patched in a copy of the source in the out dir, whose while body runs on to its
# first await instead of re-testing the loop condition takes a third item, and one whose await
# guards nothing takes from an empty buffer in the if toy: each comparison fails.
# Usage: analysis/phase-s/run-u8.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; fork="$USE_FORK"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/u8/project.py" "$@"; }

echo "== 1. build: the fork's USE home, the translator and the mutant"
if [ ! -f "$fork/use-core/target/use-core-7.5.0.jar" ] || [ ! -f "$fork/use-gui/target/use-gui.jar" ]; then
  (cd "$fork" && { mvn -q -B -o -pl use-core,use-gui -am package -DskipTests || mvn -q -B -pl use-core,use-gui -am package -DskipTests; } >"$out/mvn.txt" 2>&1)
fi
use="$out/use"; cp -r "$USE_RELEASE" "$use"
cp "$fork/use-core/target/use-core-7.5.0.jar" "$use/lib/"; cp "$fork/use-gui/target/use-gui.jar" "$use/lib/use-gui.jar"
rm -f "$use/lib/plugins"/ModelValidatorPlugin*.jar "$use/lib/plugins"/use2tla*.jar
cp -r "$use" "$out/mut-use"; cp -r "$use" "$out/mut2-use"
"$tr/build.sh" "$use" >"$out/build.txt" 2>&1 || { tail "$out/build.txt"; fail "the translator does not build"; }
cp "$tr/build/use2tla.jar" "$use/lib/plugins/"
# The mutant: a copy of the translator source whose while body ends by jumping to its first
# label, the await's segment, instead of the while's own segment that re-tests the condition.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "segments(w.body(), lb.name(), segs, c, op)"
new = "segments(w.body(), w.body().get(0) instanceof Lab x ? x.name() : lb.name(), segs, c, op)"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, new))
PY
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1 || { tail "$out/mut-build.txt"; fail "the mutant does not build"; }
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"
# The second mutant: an await that does nothing, its guard dropped, as in run-await.sh.
mkdir "$out/mut2-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut2-tr/"
python3 -I - "$out/mut2-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "if (!s.body().isEmpty() && s.body().get(0) instanceof Guard g)"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, old + " if (false)"))
PY
"$out/mut2-tr/build.sh" "$out/mut2-use" >"$out/mut2-build.txt" 2>&1 || { tail "$out/mut2-build.txt"; fail "the second mutant does not build"; }
cp "$out/mut2-tr/build/use2tla.jar" "$out/mut2-use/lib/plugins/"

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
# One toy: <case> <judge module>. The generated spec, the judge and USE's batch, compared.
toy() {
  local d="$out/w/$1" j="$out/w/$1/judge"; mkdir -p "$j"
  cp "$here/u8/$1.use" "$d/"; gen "$d" "$1.use" gen
  grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "$1: the toy has refused rows"; }
  grep -q 'pre whenAwait1: self.target.n > 0' "$d/gen/$1.segments.use" || fail "$1: segment Await1 has no await guard"
  grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "$1: TLC on the generated spec"; }
  cp "$here/u8/$2.tla" "$j/"; cp "$here/u8/Judge.cfg" "$j/$2.cfg"
  (cd "$j" && java -cp "$tla" pcal.trans -nocfg "$2.tla" >pcal.txt 2>&1) || { cat "$j/pcal.txt"; fail "$1: pcal.trans"; }
  tlc "$j" "$2" "$2.cfg" tlc.txt
  grep -q 'No error has been found' "$j/tlc.txt" || { tail -20 "$j/tlc.txt"; fail "$1: TLC on the judge"; }
  local n; n="$(proj cmds "$1" "$d/schedules.cmd")"
  (cd "$d" && usecmd "$1.use" schedules.cmd) >"$d/use.txt"
  [ "$(grep -c 'blocked at await' "$d/use.txt")" -gt 0 ] || fail "$1: no USE order blocks the call"
  grep -q 'is still blocked' "$d/use.txt" || fail "$1: USE never refuses a resume"
  jv="$(proj tlc "$1" "$j/graph.dump")"; gv="$(proj tlc "$1" "$d/gen/graph.dump")"; uv="$(proj use "$1" "$d/use.txt")"
  [ "$gv" = "$jv" ] || fail "$1: the generated spec reaches {$gv}, the judge {$jv}"
  [ "$uv" = "$jv" ] || fail "$1: USE reaches {$uv}, the judge {$jv}"
  echo "  $1: $(cat "$d/gen-msg.txt" | head -1)"
  echo "  $1: $n orders in one USE run, $(grep -c 'blocked at await' "$d/use.txt") blocks, $(grep -c 'is still blocked' "$d/use.txt") refused resumes"
  echo "  $1: USE, generated spec and judge reach the same $(echo "$jv" | wc -w) states {$jv}"
}

echo "== 2. the loop toy: an await in a while body; segments While1 and Await1, Await1 back to While1"
toy loop Loop
seg="$out/w/loop/gen/loop.segments.use"
grep -q "consume_While1()" "$seg" && grep -q "consume_Await1()" "$seg" || fail "loop: the segments While1 and Await1 are missing"
sed -n '/consume_Await1()/,/^  end/p' "$seg" | grep -q "self.pc := 'While1'" || fail "loop: Await1 does not go back to the loop test"
loopv="$jv"

echo "== 3. the if toy: an await in a then branch; segments Await1 and After1"
toy if If
grep -q "guarded_After1()" "$out/w/if/gen/if.segments.use" || fail "if: the segment After1 is missing"
ifv="$jv"

echo "== 4. the loop toy with a labelled while: 0 refused, segment Turn, the judge's states"
d="$out/w/turn"; mkdir -p "$d"; sed 's/^    while self.got/    label Turn: while self.got/' "$here/u8/loop.use" >"$d/loop.use"
grep -q 'label Turn: while' "$d/loop.use" || fail "the labelled variant does not apply"
gen "$d" loop.use gen
grep -q ' 0 refused' "$d/gen-msg.txt" || { cat "$d/gen-msg.txt"; fail "turn: the labelled while has refused rows"; }
grep -q "consume_Turn()" "$d/gen/loop.segments.use" || fail "turn: the segment Turn is missing"
grep -q "While1" "$d/gen/loop.segments.use" && fail "turn: the labelled while gets a second label"
grep -q 'No error has been found' "$d/gen/tlc.txt" || { tail -20 "$d/gen/tlc.txt"; fail "turn: TLC on the generated spec"; }
tv="$(proj tlc loop "$d/gen/graph.dump")"
[ "$tv" = "$loopv" ] || fail "turn: the generated spec reaches {$tv}, the judge {$loopv}"
echo "  turn: $(head -1 "$d/gen-msg.txt"); the judge's $(echo "$tv" | wc -w) states"

echo "== 5. an await inside a nested block is refused with a message"
d="$out/w/block"; mkdir -p "$d"; cp "$here/u8/block.use" "$d/"
printf 'tlaops model %s\nexit\n' "$d/gen" >"$d/gen.cmd"
(cd "$d" && usecmd block.use gen.cmd) >"$d/use.txt"
grep -q 'split refused Buf::blockwait: an await inside a nested block is not handled' "$d/use.txt" || { cat "$d/use.txt"; fail "block: no refusal message"; }
echo "  block: $(grep -m1 'split refused' "$d/use.txt" | sed "s|$out/||g")"

echo "== 6. the broken variants: a while body that does not re-test its condition, an await that guards nothing"
d="$out/w/loop"; gen "$d" loop.use gen-mut "$out/mut-use"
grep -q ' 0 refused' "$d/gen-mut-msg.txt" || { cat "$d/gen-mut-msg.txt"; fail "the mutant refuses the toy"; }
sed -n '/consume_Await1()/,/^  end/p' "$d/gen-mut/loop.segments.use" | grep -q "self.pc := 'Await1'" || fail "the mutant does not loop back to the await"
mv="$(proj tlc loop "$d/gen-mut/graph.dump")"
[ "$mv" != "$loopv" ] || fail "the mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' 0,3,3,1 ' || fail "the mutant reaches no state with got = 3: {$mv}"
echo "  mutant: {$mv}; judge: {$loopv}. The comparison fails: got reaches 3"
d="$out/w/if"; gen "$d" if.use gen-mut2 "$out/mut2-use"
grep -q ' 0 refused' "$d/gen-mut2-msg.txt" || { cat "$d/gen-mut2-msg.txt"; fail "the second mutant refuses the toy"; }
grep -q 'pre whenAwait1' "$d/gen-mut2/if.segments.use" && fail "the second mutant keeps the await guard"
mv="$(proj tlc if "$d/gen-mut2/graph.dump")"
[ "$mv" != "$ifv" ] || fail "the second mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' -1,' || fail "the second mutant reaches no state with n < 0: {$mv}"
echo "  mutant 2, the await guards nothing: {$mv}; judge: {$ifv}. The comparison fails: n goes below 0"
echo "U8 OK"
