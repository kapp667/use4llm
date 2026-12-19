#!/usr/bin/env bash
# Phase S, the minimal await slice: the SOIL statement await c, written by Split as PlusCal's await.
# The await starts a segment and c is a precondition of that segment's step, so a call whose c is
# false cannot take it. On the producer and consumer toy await/toy.use, USE, the generated spec and
# the hand-written PlusCal judge await/Judge.tla must reach the same states (n, started, got). USE
# runs every schedule of LEN actions (put, take, resume K) in one batch. With the producer deleted,
# TLC reports a deadlock in the generated spec and in the judge, and USE keeps both consumers
# blocked. A mutant translator, patched in a copy of the source in the out dir, that drops the
# await's precondition must reach a state the judge forbids: a consumer takes from an empty buffer.
# Usage: analysis/phase-s/run-await.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; inv="$here/../tla-inventory"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"; LEN=8 # the depth of the judge's complete state graph
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }
proj() { python3 -I "$here/await/project.py" "$@"; }

echo "== 1. the probe: tlaops, SANY, TLC (probe.sh builds the USE home and the translator, and checks every inventory row)"
"$inv/probe.sh" "$out/probe" >"$out/probe.txt" 2>&1 || { tail -20 "$out/probe.txt"; fail "probe.sh"; }
use="$out/probe/use"
grep -q ' 0 refused' "$out/probe/work/await/msg.txt" || fail "the await probe has refusals"
grep -q 'No error has been found' "$out/probe/gen/await/tlc.txt" || fail "TLC on the generated await probe"
for s in Wait Await2; do grep -q "pre when$s: self.target.n > 0" "$out/probe/gen/await/await.segments.use" || fail "segment $s has no await guard"; done
echo "  await probe: $(sed "s|$out/||g" "$out/probe/work/await/msg.txt" | head -1); TLC: no error"

# The mutant: a copy of the translator source that drops the precondition of each await.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Split.java" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
old = "if (!s.body().isEmpty() && s.body().get(0) instanceof Guard g)"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, old + " if (false)")) # mutant: the await guards nothing
PY
cp -r "$use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1 || { tail "$out/mut-build.txt"; fail "the mutant does not build"; }
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"

usecmd() { # <model> <cmd file> <USE home>
  timeout 600 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>: TLC with the state graph dumped to <dir>/graph.dump
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -dump graph -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
# One case: <name> <keep producer: yes|no>. tlaops and TLC with the translator and the mutant, then the judge.
case_dir() {
  local d="$out/w/$1" del='/-- producer begin/,/-- producer end/d'; mkdir -p "$d"
  if [ "$2" = yes ]; then cp "$here/await/toy.use" "$d/toy.use"; else sed "$del" "$here/await/toy.use" >"$d/toy.use"; fi
  for h in "" mut; do
    local g="gen${h:+-$h}"
    printf 'tlaops model %s\nexit\n' "$d/$g" >"$d/$g.cmd"
    (cd "$d" && usecmd toy.use "$g.cmd" "${h:+$out/mut-use}") | grep 'tlaops:' | sed "s|$out/||g" >"$d/$g-msg.txt" || true
    [ "$2" = yes ] || sed -i 's/^CHECK_DEADLOCK FALSE$/CHECK_DEADLOCK TRUE/' "$d/$g/UseOps.cfg"
    tlc "$d/$g" UseOps UseOps.cfg tlc.txt
  done
  local j="$d/judge"; mkdir -p "$j"
  if [ "$2" = yes ]; then cp "$here/await/Judge.tla" "$j/"; cp "$here/await/Judge.cfg" "$j/"
  else sed '/\\\* producer begin/,/\\\* producer end/d' "$here/await/Judge.tla" >"$j/Judge.tla"; sed 's/FALSE/TRUE/' "$here/await/Judge.cfg" >"$j/Judge.cfg"; fi
  (cd "$j" && java -cp "$tla" pcal.trans -nocfg Judge.tla >pcal.txt 2>&1) || { cat "$j/pcal.txt"; fail "pcal.trans"; }
  tlc "$j" Judge Judge.cfg tlc.txt
}
case_dir toy yes; case_dir noprod no

echo "== 2. USE, the generated spec and the judge reach the same states (n, started, got)"
w="$out/w/toy"
grep -q ' 0 refused' "$w/gen-msg.txt" || { cat "$w/gen-msg.txt"; fail "the toy has refused rows"; }
grep -q 'No error has been found' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC reports an error on the generated spec"; }
grep -q 'No error has been found' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC reports an error on the judge"; }
depth="$(sed -n 's/.*depth of the complete state graph search is \([0-9]*\).*/\1/p' "$w/judge/tlc.txt")"
[ "$depth" -le "$LEN" ] || fail "the judge's graph has depth $depth, the schedules only $LEN actions"
nsched="$(proj cmds "$LEN" "$w/schedules.cmd")"
(cd "$w" && usecmd toy.use schedules.cmd) >"$w/use.txt"
uv="$(proj use "$w/use.txt")"; gv="$(proj tlc "$w/gen/graph.dump")"; jv="$(proj tlc "$w/judge/graph.dump")"
[ "$(grep -c 'blocked at await' "$w/use.txt")" -gt 0 ] || fail "no USE schedule blocks a call"
[ "$(echo "$jv" | wc -w)" = 12 ] || fail "the judge reaches $(echo "$jv" | wc -w) states, not 12: {$jv}"
[ "$gv" = "$jv" ] || fail "the generated spec reaches {$gv}, the judge {$jv}"
[ "$uv" = "$jv" ] || fail "USE reaches {$uv}, the judge {$jv}"
echo "  $nsched schedules of $LEN actions in one USE run, $(grep -c 'blocked at await' "$w/use.txt") blocks, $(grep -c 'is still blocked' "$w/use.txt") refused resumes"
echo "  USE, generated spec and judge (graph depth $depth): the same $(echo "$jv" | wc -w) states {$jv}"

echo "== 3. without the producer: TLC reports a deadlock in both specs, USE keeps both consumers blocked"
w="$out/w/noprod"
grep -q ' 0 refused' "$w/gen-msg.txt" || { cat "$w/gen-msg.txt"; fail "the toy without producer has refused rows"; }
grep -q 'Deadlock reached' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC finds no deadlock in the generated spec"; }
grep -q 'Deadlock reached' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC finds no deadlock in the judge"; }
printf '!create b : Buffer\n!b.take()\n!b.take()\nresume 1\nresume 2\nresume\n%s\n' '?Sequence{b.n, b.started, b.got}' >"$w/use.cmd"
(cd "$w" && usecmd toy.use use.cmd) >"$w/use.txt"
[ "$(grep -c '^Call [12] !b.take() blocked at await (self.n > 0).$' "$w/use.txt")" = 4 ] || { cat "$w/use.txt"; fail "USE does not block and list both calls"; }
[ "$(grep -c 'is still blocked' "$w/use.txt")" = 2 ] || { cat "$w/use.txt"; fail "USE resumes a call whose await is false"; }
[ "$(proj use "$w/use.txt")" = "0,2,0" ] || { cat "$w/use.txt"; fail "USE state after the blocks"; }
echo "  generated: $(grep -m1 'Deadlock reached' "$w/gen/tlc.txt"); judge: $(grep -m1 'Deadlock reached' "$w/judge/tlc.txt")"
echo "  USE: calls 1 and 2 blocked, both resumes refused, (n, started, got) = (0,2,0)"

echo "== 4. the broken variant: a translator that drops the await's guard lets a consumer take from an empty buffer"
w="$out/w/toy"
grep -q ' 0 refused' "$w/gen-mut-msg.txt" || { cat "$w/gen-mut-msg.txt"; fail "the mutant refuses the toy"; }
grep -q 'pre whenWait' "$w/gen-mut/toy.segments.use" && fail "the mutant keeps the await guard"
mv="$(proj tlc "$w/gen-mut/graph.dump")"
[ "$mv" != "$jv" ] || fail "the mutant reaches the judge's states: {$mv}"
echo " $mv " | grep -q ' -1,' || fail "the mutant reaches no state with n < 0: {$mv}"
echo "  mutant: {$mv}; judge: {$jv}. The comparison fails: n goes below 0"
echo "AWAIT OK"
