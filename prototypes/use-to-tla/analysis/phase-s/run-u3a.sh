#!/usr/bin/env bash
# Phase S, unit U3a: the SOIL statement assert, written by tlaops as TLC's Assert(FALSE, msg) on the
# failing branch of a step. USE stops the call on a false or undefined assert. TLC must stop on the
# same call, and must stay silent when the assert holds in every reachable state. The hand-written
# PlusCal judge u3a/Judge.tla says the same with a PlusCal assert. A mutant translator, patched in
# a copy of the source in the out dir, that drops the assert must make TLC miss the failure.
# Usage: analysis/phase-s/run-u3a.sh <out dir>
# Env: USE_FORK, USE_RELEASE, TLA2TOOLS as for analysis/tla-inventory/probe.sh. Exits 1 when a verdict is missing.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; tr="$here/../../translator"; inv="$here/../tla-inventory"
out="${1:?out dir}"; : "${TLA2TOOLS:?set TLA2TOOLS}" "${USE_FORK:?set USE_FORK}" "${USE_RELEASE:?set USE_RELEASE}"
tla="$TLA2TOOLS"
rm -rf "$out"; mkdir -p "$out"; out="$(cd "$out" && pwd)"
fail() { echo "FAIL: $*"; exit 1; }

echo "== 1. the probe: tlaops, SANY, TLC (probe.sh builds the USE home and the translator, and checks every inventory row)"
"$inv/probe.sh" "$out/probe" >"$out/probe.txt" 2>&1 || { tail -20 "$out/probe.txt"; fail "probe.sh"; }
use="$out/probe/use"
grep -q ' 0 refused' "$out/probe/work/assert/msg.txt" || fail "the assert probe has refusals"
grep -q 'No error has been found' "$out/probe/gen/assert/tlc.txt" || fail "TLC on the generated assert probe"
grep -q 'Assert(FALSE' "$out/probe/gen/assert/UseOps.tla" || fail "the generated spec holds no Assert"
echo "  assert probe: $(sed "s|$out/||g" "$out/probe/work/assert/msg.txt" | head -1); TLC: no error"

# The mutant: a copy of the translator source in which the assert statement translates to its input configuration.
mkdir "$out/mut-tr"; cp -r "$tr/plugin" "$tr/build.sh" "$out/mut-tr/"
python3 -I - "$out/mut-tr/plugin/src/org/tzi/use/plugin/tla/Ops.java" <<'EOF'
import sys
p = sys.argv[1]; s = open(p).read()
old = "if (s instanceof MAssertStatement as) {\n"
if s.count(old) != 1: sys.exit("the mutant does not apply")
open(p, "w").write(s.replace(old, old + "\t\t\tif (true) return ind + c; // mutant: the assert is dropped\n"))
EOF
cp -r "$use" "$out/mut-use"; rm -f "$out/mut-use/lib/plugins"/use2tla*.jar
"$out/mut-tr/build.sh" "$out/mut-use" >"$out/mut-build.txt" 2>&1
cp "$out/mut-tr/build/use2tla.jar" "$out/mut-use/lib/plugins/"

usecmd() { # <model> <cmd file> <USE home>
  timeout 300 java -Djava.awt.headless=true -jar "${3:-$use}/lib/use-gui.jar" -nogui -nr "$1" "$2" </dev/null 2>&1 | grep -v '^Picked up' || true
}
tlc() { # <dir> <module> <cfg> <log>
  (cd "$1" && timeout 300 java -XX:+UseParallelGC -cp "$tla" tlc2.TLC -workers 1 -metadir "st-$4" -config "$3" "$2" </dev/null >"$4" 2>&1 || true)
}
# Prepare one case: <name> <limit>. Writes w/<name>/assert.use and the USE transcript, for the release and the mutant home.
case_dir() {
  local d="$out/w/$1"; mkdir -p "$d"; sed "s/LIMIT/$2/" "$here/u3a/assert.use" >"$d/assert.use"
  printf '!create c : Counter\n!c.tick()\n!c.tick()\n!c.tick()\n?c.n\nexit\n' >"$d/use.cmd"
  (cd "$d" && usecmd assert.use use.cmd) >"$d/use.txt"
  for h in "" mut; do
    local g="gen${h:+-$h}"
    printf 'tlaops model %s\nexit\n' "$d/$g" >"$d/$g.cmd"
    (cd "$d" && usecmd assert.use "$g.cmd" "${h:+$out/mut-use}") | grep 'tlaops:' | sed "s|$out/||g" >"$d/$g-msg.txt" || true
    tlc "$d/$g" UseOps UseOps.cfg tlc.txt
  done
}
judge() { # <name> <limit>
  local d="$out/w/$1/judge"; mkdir -p "$d"; sed "s/LIMIT/$2/" "$here/u3a/Judge.tla" >"$d/Judge.tla"; cp "$here/u3a/Judge.cfg" "$d/"
  (cd "$d" && java -cp "$tla" pcal.trans -nocfg Judge.tla >pcal.txt 2>&1) || { cat "$d/pcal.txt"; fail "pcal.trans"; }
  tlc "$d" Judge Judge.cfg tlc.txt
}
case_dir hold 4; case_dir bad 3; judge hold 4; judge bad 3

echo "== 2. the assert holds in every reachable state (limit 4): USE, the generated spec and the judge pass"
w="$out/w/hold"
grep -q 'Error' "$w/use.txt" && { cat "$w/use.txt"; fail "USE reports an error"; }
grep -q -- '-> 3 : Integer' "$w/use.txt" || { cat "$w/use.txt"; fail "USE: n is not 3 after three ticks"; }
grep -q ' 0 refused' "$w/gen-msg.txt" || fail "the model has refused rows"
grep -q 'No error has been found' "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC reports an error on the generated spec"; }
grep -q 'No error has been found' "$w/judge/tlc.txt" || { tail -20 "$w/judge/tlc.txt"; fail "TLC reports an error on the judge"; }
echo "  USE: no error, n = 3. generated spec and judge: TLC finds no error"

echo "== 3. the assert fails on a reachable state (limit 3): TLC stops on the call USE stops on"
w="$out/w/bad"
grep -q "Error: Assertion \`(self.n < 3)' is false." "$w/use.txt" || { cat "$w/use.txt"; fail "USE does not stop on the assertion"; }
grep -q -- '-> 2 : Integer' "$w/use.txt" || { cat "$w/use.txt"; fail "USE: the failing tick is not undone"; }
grep -q "Assertion .(self.n < 3). is false or undefined. n stays below the limit" "$w/gen/tlc.txt" || { tail -30 "$w/gen/tlc.txt"; fail "TLC does not report the Assert"; }
grep -q 'Assertion failed\|assertion' "$w/judge/tlc.txt" || { tail -30 "$w/judge/tlc.txt"; fail "TLC does not report the judge assert"; }
# The trace ends on the state before the third tick: n is 2 in the generated spec, in the judge and in USE.
last() { awk '/^State [0-9]+:/{buf=""} {buf=buf $0 "\n"} END{printf "%s", buf}' "$1"; }
gn="$(grep -c '^State [0-9]*:' "$w/gen/tlc.txt")"; jn="$(grep -c '^State [0-9]*:' "$w/judge/tlc.txt")"
last "$w/gen/tlc.txt" | grep -q '"Counter::n" :> (O_Counter1 :> 2)' || fail "the generated trace does not end with n = 2"
last "$w/judge/tlc.txt" | grep -q '/\\ n = 2' || fail "the judge trace does not end with n = 2"
echo "  USE: Assertion ... is false on the third tick, n stays 2. TLC (generated spec): Assert error after $gn states with n = 2. judge: Assert error after $jn states with n = 2"

echo "== 4. the broken variant: a translator that drops the assert misses the failure"
w="$out/w/bad"
grep -q 'No error has been found' "$w/gen-mut/tlc.txt" || { tail -20 "$w/gen-mut/tlc.txt"; fail "the mutant spec reports an error"; }
grep -q 'Assert(FALSE' "$w/gen-mut/UseOps.tla" && fail "the mutant spec still holds an Assert"
grep -q 'Assert evaluated to FALSE' "$out/w/bad/judge/tlc.txt" || fail "the judge does not fail on the model USE stops on"
echo "  mutant: TLC finds no error on the model where USE and the judge stop, so the mutant fails the judge"
echo "== 5. an undefined condition fails, as in USE: the generated spec stops TLC on it"
w="$out/w/undef"; mkdir -p "$w"; cp "$here/u3a/undef.use" "$w/"
printf '!create c : Counter\n!c.probe()\nexit\n' >"$w/use.cmd"; (cd "$w" && usecmd undef.use use.cmd) >"$w/use.txt"
printf 'tlaops model %s\nexit\n' "$w/gen" >"$w/gen.cmd"; (cd "$w" && usecmd undef.use gen.cmd) >/dev/null
tlc "$w/gen" UseOps UseOps.cfg tlc.txt
grep -q "Error: Assertion \`(self.m > 0)' is undefined." "$w/use.txt" || { cat "$w/use.txt"; fail "USE does not report the undefined assertion"; }
grep -q "The first argument of Assert evaluated to FALSE" "$w/gen/tlc.txt" || { tail -20 "$w/gen/tlc.txt"; fail "TLC does not stop on the undefined condition"; }
echo "  USE: Assertion ... is undefined. TLC: Assert error on the same call"
echo "U3a OK"
